package com.hankeri.adaptiveaudio

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class VolumeKeyService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        val info = serviceInfo
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val isVolume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

        if (!isVolume) return false

        val enabled = getSharedPreferences("audio_setup", MODE_PRIVATE)
            .getBoolean("volume_control_enabled", true)

        if (!enabled) return false

        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val action = if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                AudioPlaybackService.ACTION_PHASE_UP
            } else {
                AudioPlaybackService.ACTION_PHASE_DOWN
            }

            val intent = Intent(this, AudioPlaybackService::class.java).setAction(action)
            startService(intent)
        }

        return true
    }
}
