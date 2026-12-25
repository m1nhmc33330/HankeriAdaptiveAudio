package com.hankeri.adaptiveaudio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

@UnstableApi
class AudioPlaybackService : Service() {
    companion object {
        const val ACTION_START = "com.hankeri.adaptiveaudio.START"
        const val ACTION_TOGGLE = "com.hankeri.adaptiveaudio.TOGGLE"
        const val ACTION_STOP = "com.hankeri.adaptiveaudio.STOP"
        const val EXTRA_BLUE_URI = "blue_uri"
        const val EXTRA_RED_URI = "red_uri"
        private const val CHANNEL_ID = "hankeri_playback"
        private const val NOTIFICATION_ID = 42
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var blue: ExoPlayer? = null
    private var red: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var fadeJob: Job? = null
    private var combat = false
    private var angle = 0f

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundCompat()
                val blueUri = intent.getStringExtra(EXTRA_BLUE_URI)
                val redUri = intent.getStringExtra(EXTRA_RED_URI)
                if (blueUri != null && redUri != null) configurePlayers(blueUri, redUri)
            }
            ACTION_TOGGLE -> if (blue != null && red != null) toggleCombat()
            ACTION_STOP -> stopPlayback()
        }
        return START_STICKY
    }

    private fun configurePlayers(blueUri: String, redUri: String) {
        releasePlayers()
        val audioAttrs = androidx.media3.common.AudioAttributes.Builder()
            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        blue = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(audioAttrs, true)
            setMediaItem(MediaItem.fromUri(blueUri))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 1f
            prepare()
            playWhenReady = true
        }
        red = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(audioAttrs, false)
            setMediaItem(MediaItem.fromUri(redUri))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            prepare()
            playWhenReady = true
        }
        mediaSession = MediaSession.Builder(this, blue!!)
            .setCallback(object : MediaSession.Callback {
                override fun onMediaButtonEvent(
                    session: MediaSession,
                    controllerInfo: MediaSession.ControllerInfo,
                    intent: Intent
                ): Boolean {
                    if (intent.action != Intent.ACTION_MEDIA_BUTTON) return false

                    @Suppress("DEPRECATION")
                    val keyEvent = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                        ?: return false

                    val toggleKeys = setOf(
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                        KeyEvent.KEYCODE_HEADSETPHOOK,
                        KeyEvent.KEYCODE_MEDIA_PLAY,
                        KeyEvent.KEYCODE_MEDIA_PAUSE
                    )

                    if (keyEvent.keyCode !in toggleKeys) return false

                    if (keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                        toggleCombat()
                    }
                    return true
                }
            })
            .build()

        combat = false
        angle = 0f
        updateNotification("CALM MODE · Blue active")
    }

    private fun toggleCombat() {
        combat = !combat
        val targetAngle = if (combat) (Math.PI / 2.0).toFloat() else 0f
        val startAngle = atan2(red?.volume ?: 0f, blue?.volume ?: 1f)
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val durationMs = 2000L
            val steps = 100
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                // Smoothstep makes the beginning and end of the crossfade gentle.
                val eased = t * t * (3f - 2f * t)
                val current = startAngle + (targetAngle - startAngle) * eased
                blue?.volume = cos(current).coerceIn(0f, 1f)
                red?.volume = sin(current).coerceIn(0f, 1f)
                delay(durationMs / steps)
            }
            blue?.volume = if (combat) 0f else 1f
            red?.volume = if (combat) 1f else 0f
            updateNotification(if (combat) "COMBAT MODE · Red active" else "CALM MODE · Blue active")
        }
        updateNotification(if (combat) "Switching to COMBAT" else "Returning to CALM")
    }

    private fun startForegroundCompat() {
        val notification = buildNotification("Preparing both tracks")
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Adaptive audio playback", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Hankeri Adaptive Audio")
            .setContentText(message)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun stopPlayback() {
        fadeJob?.cancel()
        releasePlayers()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releasePlayers() {
        mediaSession?.release(); mediaSession = null
        blue?.release(); blue = null
        red?.release(); red = null
    }

    override fun onDestroy() {
        releasePlayers()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
