package kireii.launcher.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import kireii.launcher.prefs.Prefs

/**
 * Runs what a key opens once the key is released. A menu opened on press
 * receives the repeats and the release of that same key, and on some phones
 * that closes it again.
 */
class KeyRelease(private val activity: Activity) {
    private val handler = Handler(Looper.getMainLooper())
    private var pending: (() -> Unit)? = null
    private val fire = Runnable {
        val action = pending
        pending = null
        if (!activity.isFinishing) action?.invoke()
    }

    /** Always consumes the event. */
    fun handle(event: KeyEvent, action: () -> Unit): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            pending = action
            handler.removeCallbacks(fire)
            // Some phones never report the release of a key.
            handler.postDelayed(fire, NO_RELEASE_MS)
        } else if (event.action == KeyEvent.ACTION_UP && pending != null) {
            handler.removeCallbacks(fire)
            handler.postDelayed(fire, SETTLE_MS)
        }
        return true
    }

    fun cancel() {
        pending = null
        handler.removeCallbacks(fire)
    }

    companion object {
        const val NO_RELEASE_MS = 1000L
        const val SETTLE_MS = 50L
    }
}

/**
 * Keypad handling shared by every dialog of the launcher: ignores the key
 * that opened it, scrolls long messages with the arrows, and gives the soft
 * keys their usual meaning (left = OK, right = close).
 */
class DialogKeys(private val prefs: Prefs) : DialogInterface.OnKeyListener {
    private var fresh = false

    override fun onKey(d: DialogInterface, keyCode: Int, event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            !(BackGate.isBack(keyCode) && BackGate.isEcho())
        ) fresh = true
        if (!fresh) return true
        val dialog = d as? AlertDialog ?: return false
        val typing = dialog.currentFocus is EditText
        return when {
            typing -> false
            BackGate.isBack(keyCode) -> {
                if (event.action == KeyEvent.ACTION_UP) {
                    BackGate.used()
                    dialog.cancel()
                }
                true
            }
            prefs.isRightSoftKey(event) -> {
                if (event.action == KeyEvent.ACTION_UP) dialog.cancel()
                true
            }
            prefs.isLeftSoftKey(event) || keyCode == KeyEvent.KEYCODE_MENU -> {
                if (event.repeatCount == 0) {
                    dialog.dispatchKeyEvent(
                        KeyEvent(event.action, KeyEvent.KEYCODE_DPAD_CENTER)
                    )
                }
                true
            }
            keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN ->
                event.action == KeyEvent.ACTION_DOWN &&
                    (goRound(dialog, event) ||
                        scroll(dialog, if (keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1))
            else -> false
        }
    }

    /** From the first choice to the last and back; buttons below stay reachable. */
    private fun goRound(dialog: AlertDialog, event: KeyEvent): Boolean {
        val list = dialog.listView ?: return false
        if (event.repeatCount > 0 || !list.isFocused || list.count < 2) return false
        val last = list.count - 1
        val target = when {
            event.keyCode == KeyEvent.KEYCODE_DPAD_UP && list.selectedItemPosition == 0 -> last
            event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && list.selectedItemPosition == last &&
                BUTTONS.none { dialog.getButton(it)?.isShown == true } -> 0
            else -> return false
        }
        list.setSelection(target)
        return true
    }

    /** False when the arrow should move between the buttons instead. */
    private fun scroll(dialog: AlertDialog, direction: Int): Boolean {
        val scroller = messageScroller(dialog) ?: return false
        val visible = scroller.height - scroller.paddingTop - scroller.paddingBottom
        val last = ((scroller.getChildAt(0)?.height ?: 0) - visible).coerceAtLeast(0)
        val step = (visible * 2 / 3).coerceAtLeast(1)
        val target = (scroller.scrollY + direction * step).coerceIn(0, last)
        if (target == scroller.scrollY) return false
        val side = if (direction < 0) View.FOCUS_UP else View.FOCUS_DOWN
        val focus = dialog.currentFocus
        if (direction < 0 && focus is Button && focus.focusSearch(side) is Button) return false
        scroller.scrollTo(0, target)
        return true
    }

    companion object {
        private val BUTTONS = listOf(
            DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE,
            DialogInterface.BUTTON_NEUTRAL
        )

        fun messageScroller(dialog: AlertDialog): ScrollView? {
            var view = dialog.findViewById<View>(android.R.id.message) ?: return null
            while (true) {
                if (view is ScrollView) return view
                view = view.parent as? View ?: return null
            }
        }
    }
}
