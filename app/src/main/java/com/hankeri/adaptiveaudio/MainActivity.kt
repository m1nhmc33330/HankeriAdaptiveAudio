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
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

@androidx.media3.common.util.UnstableApi
class MainActivity : ComponentActivity() {

    private val prefs by lazy {
        getSharedPreferences("audio_setup", MODE_PRIVATE)
    }

    private val phaseKeys = (1..8).map { "phase${it}_uri" }

    private val pickers = phaseKeys.mapIndexed { index, key ->
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) saveTrack(key, uri)
        }
    }

    private lateinit var root: LinearLayout
    private lateinit var trackContainer: LinearLayout
    private lateinit var phaseButtonContainer: LinearLayout
    private lateinit var phaseCountGroup: RadioGroup
    private lateinit var trackLabels: MutableList<TextView>
    private lateinit var status: TextView
    private lateinit var volumeSwitch: Switch
    private lateinit var transitionGroup: RadioGroup
    private lateinit var songStartGroup: RadioGroup

    private val phaseCount: Int
        get() = prefs.getInt("phase_count", 4).let {
            if (it in listOf(2, 4, 6, 8)) it else 4
        }

    private fun phaseName(index: Int, count: Int = phaseCount): String {
        val number = index + 1
        return if (number == count) {
            "PHASE $number (CHASE)"
        } else {
            "PHASE $number"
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
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFF10131B.toInt())
        }

        fun text(
            value: String,
            size: Float,
            color: Int,
            bold: Boolean = false
        ) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) {
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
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
                ).apply {
                    bottomMargin = 6
                }
            })
        }

        root.addView(text("ADAPTIVE AUDIO", 28f, 0xFFFFFFFF.toInt(), true))
        root.addView(
            text(
                "Custom adaptive music phases.",
                14f,
                0xFFADB7C8.toInt()
            )
        )

        root.addView(
            text("PHASE COUNT", 18f, 0xFFFFFFFF.toInt(), true)
        )

        phaseCountGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }

        listOf(2, 4, 6, 8).forEach { count ->
            phaseCountGroup.addView(
                RadioButton(this).apply {
                    id = count
                    text = "$count"
                    textSize = 16f
                    setTextColor(0xFFFFFFFF.toInt())
                    setPadding(8, 8, 12, 8)
                }
            )
        }

        phaseCountGroup.check(phaseCount)

        root.addView(phaseCountGroup)

        root.addView(
            text("MUSIC TRACKS", 18f, 0xFFFFFFFF.toInt(), true)
        )

        trackContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(trackContainer)

        root.addView(
            text("TRANSITION", 18f, 0xFFFFFFFF.toInt(), true)
        )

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
            if (prefs.getString("transition_mode", "smooth") == "instant") {
                2
            } else {
                1
            }
        )

        transitionGroup.setOnCheckedChangeListener { _, checkedId ->
            prefs.edit().putString(
                "transition_mode",
                if (checkedId == 2) "instant" else "smooth"
            ).apply()
        }

        root.addView(transitionGroup)

        root.addView(
            text("SONG START MODE", 18f, 0xFFFFFFFF.toInt(), true)
        )

        songStartGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }

        val sameSecond = RadioButton(this).apply {
            id = 1
            text = "Same Second · continue at the same timestamp"
            setTextColor(0xFFFFFFFF.toInt())
        }

        val starter = RadioButton(this).apply {
            id = 2
            text = "Starter · start the switched song from 00:00"
            setTextColor(0xFFFFFFFF.toInt())
        }

        songStartGroup.addView(sameSecond)
        songStartGroup.addView(starter)

        songStartGroup.check(
            if (prefs.getString("song_start_mode", "same_second") == "starter") {
                2
            } else {
                1
            }
        )

        songStartGroup.setOnCheckedChangeListener { _, checkedId ->
            prefs.edit().putString(
                "song_start_mode",
                if (checkedId == 2) "starter" else "same_second"
            ).apply()
        }

        root.addView(songStartGroup)


        root.addView(
            text("VOLUME BUTTON CONTROL", 18f, 0xFFFFFFFF.toInt(), true)
        )

        volumeSwitch = Switch(this).apply {
            text = "Use volume buttons to change phases"
            setTextColor(0xFFFFFFFF.toInt())
            isChecked = prefs.getBoolean("volume_control_enabled", true)

            setOnCheckedChangeListener { _, checked ->
                prefs.edit()
                    .putBoolean("volume_control_enabled", checked)
                    .apply()
            }
        }

        root.addView(volumeSwitch)

        addButton("ENABLE ACCESSIBILITY SERVICE") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        root.addView(
            text("PHASE SELECT", 18f, 0xFFFFFFFF.toInt(), true)
        )

        phaseButtonContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(phaseButtonContainer)

        addButton("START SELECTED PHASES") {
            startPlayback()
        }

        addButton("STOP PLAYBACK") {
            sendAction(AudioPlaybackService.ACTION_STOP)
            status.text = "Playback stopped"
        }

        status = text("Ready · Select your music", 16f, 0xFFFFFFFF.toInt(), true)
        root.addView(status)

        root.addView(
            text(
                "Volume Up: next phase. Volume Down: previous phase. " +
                    "Wired headphone button: next phase, wrapping back to Phase 1.",
                12f,
                0xFFADB7C8.toInt()
            )
        )

        phaseCountGroup.setOnCheckedChangeListener { _, checkedId ->
            if (checkedId in listOf(2, 4, 6, 8)) {
                prefs.edit().putInt("phase_count", checkedId).apply()
                refreshLabels()
                status.text = "$checkedId phases selected · Press Start to apply"
            }
        }

        trackLabels = mutableListOf()

        val scrollView = ScrollView(this).apply {
            addView(root)
        }
        setContentView(scrollView)
        refreshPhaseControls()
    }

    private fun refreshPhaseControls() {
        if (!::trackContainer.isInitialized) return

        trackContainer.removeAllViews()
        phaseButtonContainer.removeAllViews()
        trackLabels.clear()

        val count = phaseCount

        for (index in 0 until count) {
            val name = phaseName(index, count)

            val label = TextView(this).apply {
                text = "$name · ${displayName(prefs.getString(phaseKeys[index], null))}"
                textSize = 15f
                setTextColor(0xFF8CCBFF.toInt())
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, 7, 0, 7)
            }

            trackLabels.add(label)
            trackContainer.addView(label)

            trackContainer.addView(Button(this).apply {
                text = "Choose $name music"
                isAllCaps = false
                setOnClickListener {
                    pickers[index].launch(arrayOf("audio/*"))
                }
            })

            phaseButtonContainer.addView(Button(this).apply {
                text = "Play $name"
                isAllCaps = false
                setOnClickListener {
                    sendPhase(index)
                }
            })
        }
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
        if (!::trackLabels.isInitialized) return

        refreshPhaseControls()

        val count = phaseCount
        val phase = prefs.getInt("current_phase", 0)
            .coerceIn(0, count - 1)

        status.text = "Current phase: ${phaseName(phase, count)}"
    }

    private fun displayName(raw: String?): String {
        if (raw == null) return "not selected"
        return Uri.parse(raw).lastPathSegment
            ?.substringAfterLast('/')
            ?: "selected"
    }

    private fun startPlayback() {
        val count = phaseCount
        val uris = phaseKeys.take(count).map {
            prefs.getString(it, null)
        }

        if (uris.any { it == null }) {
            status.text = "Choose all $count music tracks first."
            return
        }

        val intent = Intent(
            this,
            AudioPlaybackService::class.java
        ).apply {
            action = AudioPlaybackService.ACTION_START
            putExtra(AudioPlaybackService.EXTRA_PHASE_COUNT, count)
            putStringArrayListExtra(
                AudioPlaybackService.EXTRA_PHASE_URIS,
                ArrayList(uris.filterNotNull())
            )
        }

        ContextCompat.startForegroundService(this, intent)
        status.text = "Starting · ${phaseName(0, count)}"
    }

    private fun sendPhase(index: Int) {
        val intent = Intent(
            this,
            AudioPlaybackService::class.java
        ).apply {
            action = AudioPlaybackService.ACTION_SELECT_PHASE
            putExtra(AudioPlaybackService.EXTRA_PHASE_INDEX, index)
        }

        startService(intent)
        status.text = "Selected ${phaseName(index)}"
    }

    private fun sendAction(action: String) {
        startService(
            Intent(this, AudioPlaybackService::class.java)
                .setAction(action)
        )
    }

    private fun requestNotificationPermission() {
        if (
            Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                100
            )
        }
    }
}
