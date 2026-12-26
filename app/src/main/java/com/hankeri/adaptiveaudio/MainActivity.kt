package com.hankeri.adaptiveaudio

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

@androidx.media3.common.util.UnstableApi
class MainActivity : ComponentActivity() {

    private val prefs by lazy { getSharedPreferences("audio_setup", MODE_PRIVATE) }

    private lateinit var trackLabels: List<TextView>
    private lateinit var status: TextView
    private lateinit var volumeSwitch: Switch
    private lateinit var transitionGroup: RadioGroup

    private val phaseKeys = listOf(
        "phase1_uri", "phase2_uri", "phase3_uri", "chase_uri"
    )

    private val pickers = phaseKeys.mapIndexed { index, key ->
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) saveTrack(key, uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermission()
        buildUi()
        refreshLabels()
    }

    override fun onResume() {
        super.onResume()
        if (::trackLabels.isInitialized) refreshLabels()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFF10131B.toInt())
        }

        fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, 7, 0, 7)
            }

        fun addButton(label: String, action: () -> Unit) {
            root.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { action() }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 6 }
            })
        }

        root.addView(text("ADAPTIVE AUDIO", 28f, 0xFFFFFFFF.toInt(), true))
        root.addView(text("Four synchronized music phases.", 14f, 0xFFADB7C8.toInt()))

        val labels = mutableListOf<TextView>()
        val phaseNames = listOf("PHASE 1", "PHASE 2", "PHASE 3", "CHASE")

        phaseNames.forEachIndexed { index, name ->
            val label = text("$name · not selected", 15f, 0xFF8CCBFF.toInt(), true)
            labels.add(label)
            root.addView(label)
            addButton("Choose $name music") {
                pickers[index].launch(arrayOf("audio/*"))
            }
        }
        trackLabels = labels

        root.addView(text("TRANSITION", 18f, 0xFFFFFFFF.toInt(), true))

        transitionGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }

        val smooth = RadioButton(this).apply {
            id = 1
            text = "Smooth · 2-second crossfade"
            setTextColor(0xFFFFFFFF.toInt())
        }
        val instant = RadioButton(this).apply {
            id = 2
            text = "Instant · switch immediately"
            setTextColor(0xFFFFFFFF.toInt())
        }

        transitionGroup.addView(smooth)
        transitionGroup.addView(instant)
        transitionGroup.check(
            if (prefs.getString("transition_mode", "smooth") == "instant") 2 else 1
        )
        transitionGroup.setOnCheckedChangeListener { _, checkedId ->
            prefs.edit().putString(
                "transition_mode",
                if (checkedId == 2) "instant" else "smooth"
            ).apply()
        }
        root.addView(transitionGroup)

        root.addView(text("VOLUME BUTTON CONTROL", 18f, 0xFFFFFFFF.toInt(), true))

        volumeSwitch = Switch(this).apply {
            text = "Use volume buttons to change phases"
            setTextColor(0xFFFFFFFF.toInt())
            isChecked = prefs.getBoolean("volume_control_enabled", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("volume_control_enabled", checked).apply()
            }
        }
        root.addView(volumeSwitch)

        addButton("ENABLE ACCESSIBILITY SERVICE") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        root.addView(text("PHASE SELECT", 18f, 0xFFFFFFFF.toInt(), true))
        phaseNames.forEachIndexed { index, name ->
            addButton("Play $name") {
                sendPhase(index)
            }
        }

        addButton("START ALL FOUR TRACKS") { startPlayback() }
        addButton("STOP PLAYBACK") {
            sendAction(AudioPlaybackService.ACTION_STOP)
            status.text = "Playback stopped"
        }

        status = text("Ready · Select all four tracks", 16f, 0xFFFFFFFF.toInt(), true)
        root.addView(status)

        root.addView(text(
            "Volume Up: next phase. Volume Down: previous phase. " +
                "The wired headphone button advances phases and wraps from Chase to Phase 1.",
            12f,
            0xFFADB7C8.toInt()
        ))

        setContentView(root)
    }

    private fun saveTrack(key: String, uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }

        prefs.edit().putString(key, uri.toString()).apply()
        refreshLabels()
    }

    private fun refreshLabels() {
        phaseKeys.forEachIndexed { index, key ->
            val uri = prefs.getString(key, null)
            trackLabels[index].text =
                "${listOf("PHASE 1", "PHASE 2", "PHASE 3", "CHASE")[index]} · ${displayName(uri)}"
        }

        val phase = prefs.getInt("current_phase", 0).coerceIn(0, 3)
        status.text = "Current phase: ${listOf("PHASE 1", "PHASE 2", "PHASE 3", "CHASE")[phase]}"
    }

    private fun displayName(raw: String?): String {
        if (raw == null) return "not selected"
        return Uri.parse(raw).lastPathSegment?.substringAfterLast('/') ?: "selected"
    }

    private fun startPlayback() {
        val uris = phaseKeys.map { prefs.getString(it, null) }

        if (uris.any { it == null }) {
            status.text = "Choose all four music tracks first."
            return
        }

        val intent = Intent(this, AudioPlaybackService::class.java).apply {
            action = AudioPlaybackService.ACTION_START
            putExtra(AudioPlaybackService.EXTRA_PHASE1_URI, uris[0])
            putExtra(AudioPlaybackService.EXTRA_PHASE2_URI, uris[1])
            putExtra(AudioPlaybackService.EXTRA_PHASE3_URI, uris[2])
            putExtra(AudioPlaybackService.EXTRA_CHASE_URI, uris[3])
        }

        ContextCompat.startForegroundService(this, intent)
        status.text = "Starting · PHASE 1"
    }

    private fun sendPhase(index: Int) {
        val intent = Intent(this, AudioPlaybackService::class.java).apply {
            action = AudioPlaybackService.ACTION_SELECT_PHASE
            putExtra(AudioPlaybackService.EXTRA_PHASE_INDEX, index)
        }
        startService(intent)
        status.text = "Selected ${listOf("PHASE 1", "PHASE 2", "PHASE 3", "CHASE")[index]}"
    }

    private fun sendAction(action: String) {
        startService(Intent(this, AudioPlaybackService::class.java).setAction(action))
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }
}
