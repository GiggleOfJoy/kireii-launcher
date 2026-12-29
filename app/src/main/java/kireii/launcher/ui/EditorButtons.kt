package kireii.launcher.ui

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import kireii.launcher.L
import kireii.launcher.R

/**
 * "Delete", the Japanese faces and "Save" at the top of a writing screen, where neither the
 * keyboard nor Android's own bar can cover them. The up arrow in the first
 * line of the text leads to them, the down arrow back to the text.
 */
class EditorButtons(
    private val activity: Activity, private val input: () -> EditText,
    delete: () -> Unit, save: () -> Unit, emojis: KaomojiPicker
) {
    private val deleteButton = button(L.s(R.string.r_delete), delete)
    private val saveButton = button(L.s(R.string.v_note_save), save)

    private val emojiButton = button("(^-^)") { emojis.show() }.apply {
        contentDescription = L.s(R.string.b_emojis)
        // Smaller, round and filled: it adds something, the others end the writing.
        textSize = 12f
        setPadding(dp(10), dp(4), dp(10), dp(4))
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
            leftMargin = dp(6); rightMargin = dp(6)
        }
        fun paint(focused: Boolean) {
            val colors = SymbianUi.sakura
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(if (focused) colors.petalDark else colors.off)
                setStroke(dp(if (focused) 2 else 1), if (focused) colors.focusLine else colors.petalDark)
            }
            setTextColor(if (focused) colors.screen else colors.text)
        }
        paint(false)
        setOnFocusChangeListener { _, focused -> paint(focused) }
    }
    private val row = listOf(deleteButton, emojiButton, saveButton)

    val view: LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4), dp(5), dp(4), 0)
        addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            row.forEach { addView(it) }
        })
        addView(
            SymbianUi.text(
                activity, L.s(R.string.r_editor_hint), 11f, SymbianUi.TEXT_DIM,
                gravity = Gravity.CENTER
            ), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) }
        )
    }

    private fun button(label: String, action: () -> Unit): TextView =
        SymbianUi.text(activity, label, 14f, bold = true, gravity = Gravity.CENTER).apply {
            setPadding(dp(6), dp(7), dp(6), dp(7))
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                leftMargin = dp(3); rightMargin = dp(3)
            }
            SymbianUi.applyPanel(this, false)
            setOnFocusChangeListener { view, focused -> SymbianUi.applyPanel(view, focused) }
            setOnClickListener { action() }
        }

    /** Moves between the text and the buttons; true when the key was used. */
    fun handle(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        val focused: View? = activity.currentFocus
        val at = row.indexOfFirst { it === focused }
        if (at >= 0) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> row[(at - 1).coerceAtLeast(0)].requestFocus()
                KeyEvent.KEYCODE_DPAD_RIGHT -> row[(at + 1).coerceAtMost(row.size - 1)].requestFocus()
                KeyEvent.KEYCODE_DPAD_DOWN -> input().requestFocus()
                KeyEvent.KEYCODE_DPAD_UP -> Unit
                else -> return false
            }
            return true
        }
        val text = input()
        if (event.keyCode != KeyEvent.KEYCODE_DPAD_UP || focused !== text) return false
        val line = text.layout?.getLineForOffset(text.selectionStart.coerceAtLeast(0)) ?: 0
        if (line > 0) return false
        return emojiButton.requestFocus()
    }

    private fun dp(value: Int): Int = SymbianUi.dp(activity, value)
}
