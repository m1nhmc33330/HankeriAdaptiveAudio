package com.hankeri.adaptiveaudio

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

@androidx.media3.common.util.UnstableApi
class VolumeKeyService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val isVolume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (!isVolume) return super.onKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val intent = Intent(this, AudioPlaybackService::class.java).setAction(AudioPlaybackService.ACTION_TOGGLE)
            try { startService(intent) } catch (_: Exception) { }
        }
        // Consume volume keys while this shortcut is enabled so they don't also change device volume.
        return true
    }
}
