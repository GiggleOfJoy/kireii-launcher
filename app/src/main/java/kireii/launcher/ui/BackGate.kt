package kireii.launcher.ui

import android.os.SystemClock
import android.view.KeyEvent
import android.view.Window

/**
 * One press of the Back key goes back one step. Some keypads report the key
 * twice, or give its release to the screen below a dialog that has just
 * closed; both would go back a second time.
 */
object BackGate {
    private const val ECHO_MS = 120L
    private var lastBack = -ECHO_MS

    fun isBack(keyCode: Int) =
        keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_CLEAR

    /** A press of Back has just done its work. */
    fun used() {
        lastBack = SystemClock.uptimeMillis()
    }

    fun isEcho() = SystemClock.uptimeMillis() - lastBack < ECHO_MS

    fun guard(window: Window) {
        val callback = window.callback ?: return
        if (callback !is Guard) window.callback = Guard(callback)
    }

    private class Guard(private val screen: Window.Callback) : Window.Callback by screen {
        private var pressed = false

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (isBack(event.keyCode)) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    pressed = !isEcho()
                }
                // Repeats and releases belong to a press that started here.
                if (!pressed) return true
                if (event.action == KeyEvent.ACTION_UP) {
                    pressed = false
                    used()
                }
            }
            return screen.dispatchKeyEvent(event)
        }
    }
}
