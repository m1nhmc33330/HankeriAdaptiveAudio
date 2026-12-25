package com.hankeri.adaptiveaudio

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

@androidx.media3.common.util.UnstableApi
class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("audio_setup", MODE_PRIVATE) }
    private lateinit var blueLabel: TextView
    private lateinit var redLabel: TextView
    private lateinit var status: TextView

    private val pickBlue = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) saveTrack("blue_uri", uri)
    }
    private val pickRed = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) saveTrack("red_uri", uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermission()
        buildUi()
        refreshLabels()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 36, 24, 24)
            setBackgroundColor(0xFF10131B.toInt())
        }
        fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView = TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 8, 0, 8)
        }
        root.addView(text("HANKERI", 15f, 0xFF8B98AD.toInt(), true))
        root.addView(text("ADAPTIVE AUDIO", 29f, 0xFFFFFFFF.toInt(), true))
        root.addView(text("Two synchronized songs. One combat switch.", 14f, 0xFFADB7C8.toInt()))
        blueLabel = text("BLUE VERSION · not selected", 16f, 0xFF62B5FF.toInt(), true)
        root.addView(blueLabel)
        root.addView(button("Choose Blue MP3") { pickBlue.launch(arrayOf("audio/mpeg", "audio/*")) })
        redLabel = text("RED VERSION · not selected", 16f, 0xFFFF7777.toInt(), true)
        root.addView(redLabel)
        root.addView(button("Choose Red MP3") { pickRed.launch(arrayOf("audio/mpeg", "audio/*")) })
        root.addView(spacer())
        root.addView(button("START BOTH TRACKS") { startBoth() })
        root.addView(button("TOGGLE CALM / COMBAT") { sendAction(AudioPlaybackService.ACTION_TOGGLE) })
        root.addView(button("STOP PLAYBACK") { sendAction(AudioPlaybackService.ACTION_STOP) })
        root.addView(spacer())
        status = text("Mode: CALM", 18f, 0xFFFFFFFF.toInt(), true)
        root.addView(status)
        root.addView(text("Hardware shortcut", 18f, 0xFFFFFFFF.toInt(), true))
        root.addView(text("Enable the Hankeri volume-key service below. Either Volume Up or Volume Down toggles combat. When enabled, those buttons are reserved for music switching instead of changing media volume.", 13f, 0xFFADB7C8.toInt()))
        root.addView(button("ENABLE VOLUME BUTTON CONTROL") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        root.addView(text("Tip: after enabling the service, return here and start both tracks. Test screen-off behavior on your phone before relying on it.", 12f, 0xFF8995A8.toInt()))
        setContentView(root)
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8 }
    }

    private fun spacer() = TextView(this).apply { height = 12 }

    private fun saveTrack(key: String, uri: Uri) {
        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
        prefs.edit().putString(key, uri.toString()).apply()
        refreshLabels()
    }

    private fun refreshLabels() {
        val blue = prefs.getString("blue_uri", null)
        val red = prefs.getString("red_uri", null)
        blueLabel.text = "BLUE VERSION · ${displayName(blue)}"
        redLabel.text = "RED VERSION · ${displayName(red)}"
        status.text = if (prefs.getBoolean("combat", false)) "Mode: COMBAT" else "Mode: CALM"
    }

    private fun displayName(raw: String?): String {
        if (raw == null) return "not selected"
        return Uri.parse(raw).lastPathSegment?.substringAfterLast('/') ?: "selected"
    }

    private fun startBoth() {
        val blue = prefs.getString("blue_uri", null)
        val red = prefs.getString("red_uri", null)
        if (blue == null || red == null) {
            status.text = "Choose both MP3 files first."
            return
        }
        val intent = Intent(this, AudioPlaybackService::class.java).apply {
            action = AudioPlaybackService.ACTION_START
            putExtra(AudioPlaybackService.EXTRA_BLUE_URI, blue)
            putExtra(AudioPlaybackService.EXTRA_RED_URI, red)
        }
        ContextCompat.startForegroundService(this, intent)
        status.text = "Starting both tracks · CALM"
    }

    private fun sendAction(action: String) {
        val intent = Intent(this, AudioPlaybackService::class.java).setAction(action)
        startService(intent)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }
}
