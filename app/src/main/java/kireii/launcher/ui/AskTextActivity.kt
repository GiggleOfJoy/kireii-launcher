package kireii.launcher.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs

/**
 * Asks for one line of text on a whole screen, because the keyboards of some
 * phones don't open for a small window. Returns it in [EXTRA_TEXT], or
 * [Activity.RESULT_FIRST_USER] for the other button.
 */
class AskTextActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var box: EditText
    private var other: TextView? = null
    private val keyRelease = KeyRelease(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        SymbianUi.refreshTheme(this, prefs)
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        )
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SymbianUi.screenBackground())
        }
        val titleBar = bar()
        titleBar.addView(SymbianUi.text(this, extra(EXTRA_TITLE), 16f, bold = true))
        SymbianUi.applyBar(titleBar)
        column.addView(titleBar)
        Compat.keepAboveKeyboard(window, column)

        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        box = SearchBox.create(this, extra(EXTRA_HINT)) {}
        if (intent.getBooleanExtra(EXTRA_PASSWORD, false)) {
            // Typed readably: on number keys it is easy to slip.
            box.inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        }
        box.setText(savedInstanceState?.getString(EXTRA_TEXT) ?: extra(EXTRA_TEXT))
        box.setSelection(box.text.length)
        box.setOnEditorActionListener { _, _, event -> if (event == null) done(); true }
        form.addView(box, LinearLayout.LayoutParams(-1, -2))
        extra(EXTRA_OTHER).takeIf { it.isNotEmpty() }?.let { label ->
            other = SymbianUi.text(this, label, 14f, bold = true, gravity = Gravity.CENTER).apply {
                setPadding(dp(4), dp(8), dp(4), dp(8))
                isFocusable = true
                SymbianUi.applyPanel(this, false)
                setOnFocusChangeListener { view, focused -> SymbianUi.applyPanel(view, focused) }
                setOnClickListener { setResult(RESULT_FIRST_USER); finish() }
            }
            form.addView(other, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        form.addView(
            SymbianUi.text(this, extra(EXTRA_HELP), 13f, SymbianUi.TEXT_DIM),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        )
        column.addView(
            ScrollView(this).apply { isFocusable = false; addView(form) },
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        val softBar = bar()
        softBar.addView(
            SymbianUi.text(this, extra(EXTRA_OK), 14f, bold = true)
                .apply { setOnClickListener { done() } },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        softBar.addView(
            SymbianUi.text(this, L.s(R.string.s_retour), 14f, bold = true, gravity = Gravity.END)
                .apply { setOnClickListener { finish() } },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        SymbianUi.applyBar(softBar)
        column.addView(softBar)
        setContentView(column)
        box.requestFocus()
    }

    private fun extra(name: String) = intent.getStringExtra(name).orEmpty()

    private fun bar() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = SymbianUi.barDrawable()
        setPadding(dp(8), dp(7), dp(8), dp(7))
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

    private fun done() {
        val text = box.text.toString().trim()
        if (text.isEmpty()) return
        setResult(RESULT_OK, Intent().putExtra(EXTRA_TEXT, text))
        finish()
    }

    override fun onResume() {
        super.onResume()
        SymbianUi.applyBrightness(this, prefs)
        SearchBox.open(box)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_TEXT, box.text.toString())
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Keys.record(event)
        if (prefs.isLeftSoftKey(event)) return keyRelease.handle(event) { done() }
        if (prefs.isRightSoftKey(event)) return keyRelease.handle(event) { finish() }
        val ok = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            event.keyCode == KeyEvent.KEYCODE_ENTER
        val button = other
        if (ok) return keyRelease.handle(event) {
            if (button?.isFocused == true) button.performClick() else done()
        }
        if (event.action == KeyEvent.ACTION_DOWN && button != null) {
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && box.isFocused) {
                button.isFocusableInTouchMode = true
                return button.requestFocus()
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP && button.isFocused) {
                return box.requestFocus()
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun dp(value: Int): Int = SymbianUi.dp(this, value)

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_HINT = "hint"
        const val EXTRA_HELP = "help"
        const val EXTRA_TEXT = "text"
        /** Label of the left soft key. */
        const val EXTRA_OK = "ok"
        /** Label of a second button. */
        const val EXTRA_OTHER = "other"
        const val EXTRA_PASSWORD = "password"
    }
}
