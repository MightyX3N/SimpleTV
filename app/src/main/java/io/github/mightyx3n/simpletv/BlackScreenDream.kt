package io.github.mightyx3n.simpletv

import android.service.dreams.DreamService
import android.view.View

/** Replaces Google's ambient-mode screensaver with a plain black screen. */
class BlackScreenDream : DreamService() {
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        setContentView(View(this).apply { setBackgroundColor(0xFF000000.toInt()) })
    }
}
