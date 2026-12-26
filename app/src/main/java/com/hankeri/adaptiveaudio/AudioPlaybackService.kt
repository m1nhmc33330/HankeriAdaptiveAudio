package com.hankeri.adaptiveaudio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@UnstableApi
class AudioPlaybackService : Service() {

    companion object {
        const val ACTION_START = "com.hankeri.adaptiveaudio.START"
        const val ACTION_STOP = "com.hankeri.adaptiveaudio.STOP"
        const val ACTION_PHASE_UP = "com.hankeri.adaptiveaudio.PHASE_UP"
        const val ACTION_PHASE_DOWN = "com.hankeri.adaptiveaudio.PHASE_DOWN"
        const val ACTION_NEXT_PHASE = "com.hankeri.adaptiveaudio.NEXT_PHASE"
        const val ACTION_SELECT_PHASE = "com.hankeri.adaptiveaudio.SELECT_PHASE"

        const val EXTRA_PHASE_URIS = "phase_uris"
        const val EXTRA_PHASE_COUNT = "phase_count"
        const val EXTRA_PHASE_INDEX = "phase_index"

        private const val CHANNEL_ID = "adaptive_audio_playback"
        private const val NOTIFICATION_ID = 42
        private const val FADE_DURATION = 2000L
        private val ALLOWED_PHASE_COUNTS = setOf(2, 4, 6, 8)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val players = mutableListOf<ExoPlayer>()

    private var mediaSession: MediaSession? = null
    private var fadeJob: Job? = null
    private var currentPhase = 0

    private fun phaseName(index: Int): String {
        val number = index + 1
        return if (index == players.lastIndex) {
            "PHASE $number (CHASE)"
        } else {
            "PHASE $number"
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundCompat()

                val uris = intent.getStringArrayListExtra(EXTRA_PHASE_URIS)
                val requestedCount = intent.getIntExtra(EXTRA_PHASE_COUNT, 4)

                if (
                    requestedCount in ALLOWED_PHASE_COUNTS &&
                    uris != null &&
                    uris.size == requestedCount &&
                    uris.all { it.isNotBlank() }
                ) {
                    configurePlayers(uris)
                } else {
                    updateNotification("Choose music for all selected phases")
                }
            }

            ACTION_PHASE_UP -> {
                selectPhase((currentPhase + 1).coerceAtMost(players.lastIndex))
            }

            ACTION_PHASE_DOWN -> {
                selectPhase((currentPhase - 1).coerceAtLeast(0))
            }

            ACTION_NEXT_PHASE -> {
                if (players.isNotEmpty()) {
                    selectPhase((currentPhase + 1) % players.size)
                }
            }

            ACTION_SELECT_PHASE -> {
                val index = intent.getIntExtra(EXTRA_PHASE_INDEX, 0)
                selectPhase(index)
            }

            ACTION_STOP -> stopPlayback()
        }

        return START_STICKY
    }

    private fun configurePlayers(uris: List<String>) {
        releasePlayers()

        currentPhase = 0

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        uris.forEachIndexed { index, uri ->
            val player = ExoPlayer.Builder(this).build().apply {
                setAudioAttributes(audioAttributes, index == 0)
                setMediaItem(MediaItem.fromUri(uri))
                repeatMode = Player.REPEAT_MODE_ONE
                volume = if (index == 0) 1f else 0f
                prepare()
                playWhenReady = true
            }

            players.add(player)
        }

        mediaSession = MediaSession.Builder(this, players[0])
            .setCallback(object : MediaSession.Callback {
                override fun onMediaButtonEvent(
                    session: MediaSession,
                    controllerInfo: MediaSession.ControllerInfo,
                    intent: Intent
                ): Boolean {
                    if (intent.action != Intent.ACTION_MEDIA_BUTTON) return false

                    @Suppress("DEPRECATION")
                    val event = intent.getParcelableExtra<KeyEvent>(
                        Intent.EXTRA_KEY_EVENT
                    ) ?: return false

                    val supportedKeys = setOf(
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                        KeyEvent.KEYCODE_MEDIA_PLAY,
                        KeyEvent.KEYCODE_MEDIA_PAUSE
                    )

                    if (event.keyCode !in supportedKeys) return false

                    if (
                        event.action == KeyEvent.ACTION_DOWN &&
                        event.repeatCount == 0 &&
                        players.isNotEmpty()
                    ) {
                        selectPhase((currentPhase + 1) % players.size)
                    }

                    return true
                }
            })
            .build()

        getSharedPreferences("audio_setup", MODE_PRIVATE)
            .edit()
            .putInt("current_phase", 0)
            .apply()

        updateNotification(
            "${phaseName(0)} active · ${players.size} phases looping"
        )
    }

    private fun selectPhase(target: Int) {
        if (
            players.isEmpty() ||
            target !in players.indices ||
            target == currentPhase
        ) return

        val prefs = getSharedPreferences("audio_setup", MODE_PRIVATE)
        val songStartMode = prefs.getString("song_start_mode", "same_second")
        val incomingPlayer = players[target]

        val incomingPosition = if (songStartMode == "starter") {
            0L
        } else {
            players[currentPhase].currentPosition.coerceAtLeast(0L)
        }

        incomingPlayer.seekTo(incomingPosition)

        fadeJob?.cancel()
        currentPhase = target

        getSharedPreferences("audio_setup", MODE_PRIVATE)
            .edit()
            .putInt("current_phase", currentPhase)
            .apply()

        val startVolumes = players.map { it.volume }

        val instant = getSharedPreferences("audio_setup", MODE_PRIVATE)
            .getString("transition_mode", "smooth") == "instant"

        if (instant) {
            players.forEachIndexed { index, player ->
                player.volume = if (index == target) 1f else 0f
            }

            updateNotification("${phaseName(target)} active")
            return
        }

        updateNotification("Transitioning to ${phaseName(target)}")

        fadeJob = scope.launch {
            val steps = 100

            for (step in 0..steps) {
                val progress = step.toFloat() / steps
                val eased = progress * progress * (3f - 2f * progress)

                players.forEachIndexed { index, player ->
                    val endVolume = if (index == target) 1f else 0f

                    player.volume = startVolumes[index] +
                        (endVolume - startVolumes[index]) * eased
                }

                delay(FADE_DURATION / steps)
            }

            players.forEachIndexed { index, player ->
                player.volume = if (index == target) 1f else 0f
            }

            updateNotification("${phaseName(target)} active")
        }
    }

    private fun startForegroundCompat() {
        val notification = buildNotification("Preparing music phases")

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Adaptive Audio playback",
                NotificationManager.IMPORTANCE_LOW
            )

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Adaptive Audio")
            .setContentText(message)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun stopPlayback() {
        fadeJob?.cancel()
        releasePlayers()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releasePlayers() {
        fadeJob?.cancel()
        mediaSession?.release()
        mediaSession = null

        players.forEach { it.release() }
        players.clear()
    }

    override fun onDestroy() {
        releasePlayers()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
