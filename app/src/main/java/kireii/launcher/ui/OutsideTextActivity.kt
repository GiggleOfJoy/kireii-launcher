package kireii.launcher.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs
import kireii.launcher.system.OutsideFont
import kireii.launcher.system.OutsideTexts

/**
 * One own card for the outside screen: a box for the left and one for the
 * right side of the time. A whole screen, because the keyboards of some phones
 * don't open for a small window. Leaving it saves, like in the notes.
 */
class OutsideTextActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var left: EditText
    private lateinit var right: EditText
    private lateinit var preview: TextView
    /** The box that symbols go into. */
    private lateinit var last: EditText
    private var id = ""
    private var before = "" to ""
    private var deleted = false
    private val keyRelease = KeyRelease(this)
    private val buttons by lazy { EditorButtons(this, { left }, { askDelete() }, { finish() }, KaomojiPicker(this, { last }) {
            // Only what the outside screen can draw, and whole.
            OutsideFont.clean(it) == it
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        SymbianUi.refreshTheme(this, prefs)
        id = savedInstanceState?.getString(EXTRA_ID) ?: intent.getStringExtra(EXTRA_ID).orEmpty()
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        )
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SymbianUi.screenBackground())
        }
        val titleBar = LinearLayout(this).apply {
            background = SymbianUi.barDrawable()
            setPadding(dp(8), dp(7), dp(8), dp(7))
        }
        titleBar.addView(SymbianUi.text(this, L.s(R.string.o_own), 16f, bold = true))
        SymbianUi.applyBar(titleBar)
        column.addView(titleBar, LinearLayout.LayoutParams(-1, -2))
        column.addView(buttons.view)
        Compat.keepAboveKeyboard(window, column)

        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        preview = TextView(this).apply {
            setBackgroundColor(Color.BLACK)
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
            textSize = 17f
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        form.addView(preview, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        left = box()
        right = box()
        for ((label, box) in listOf(R.string.o_left to left, R.string.o_right to right)) {
            form.addView(
                SymbianUi.text(this, L.s(label), 13f, SymbianUi.TEXT_DIM),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
            )
            form.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        }
        fun row(vararg pairs: Pair<Int, () -> Unit>) = form.addView(
            LinearLayout(this).apply {
                pairs.forEach { (label, action) -> addView(button(L.s(label), action)) }
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        )
        row(R.string.o_ideas to { chooseIdea() }, R.string.b_keyboard to { chooseKeyboard() })
        form.addView(
            SymbianUi.text(this, L.s(R.string.o_own_help), 12f, SymbianUi.TEXT_DIM),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        )
        column.addView(
            ScrollView(this).apply { isFocusable = false; addView(form) },
            LinearLayout.LayoutParams(-1, 0, 1f)
        )
        setContentView(column)

        last = left
        val own = OutsideTexts.find(prefs, id)
        before = (own?.left ?: "") to (own?.right ?: "")
        fill(
            savedInstanceState?.getString("left") ?: intent.getStringExtra(EXTRA_LEFT) ?: before.first,
            savedInstanceState?.getString("right") ?: intent.getStringExtra(EXTRA_RIGHT) ?: before.second
        )
        left.requestFocus()
    }

    private fun box(): EditText = SearchBox.create(this, "") { showPreview() }.apply {
        background = SymbianUi.panelDrawable(false)
        setOnFocusChangeListener { _, focused ->
            if (focused) last = this
            background = SymbianUi.panelDrawable(focused)
        }
    }

    private fun button(label: String, action: () -> Unit): TextView =
        SymbianUi.text(this, label, 14f, bold = true, gravity = Gravity.CENTER).apply {
            setPadding(dp(4), dp(8), dp(4), dp(8))
            isFocusable = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                leftMargin = dp(2); rightMargin = dp(2)
            }
            SymbianUi.applyPanel(this, false)
            setOnFocusChangeListener { view, focused -> SymbianUi.applyPanel(view, focused) }
            setOnClickListener { action() }
        }

    private fun fill(leftText: String, rightText: String) {
        left.setText(leftText)
        right.setText(rightText)
        left.setSelection(left.text.length)
        right.setSelection(right.text.length)
        showPreview()
    }

    private fun showPreview() {
        if (!::right.isInitialized) return
        preview.text = OutsideFont.clean(left.text.toString()) + " 18:08 " +
            OutsideFont.clean(right.text.toString())
    }

    private fun chooseIdea() {
        val ideas = OutsideFont.IDEAS
        SymbianUi.alert(this).setTitle(L.s(R.string.o_ideas))
            .setItems(ideas.map { "${it.first} 18:08 ${it.second}" }.toTypedArray()) { _, which ->
                fill(ideas[which].first, ideas[which].second)
                left.requestFocus()
            }
            .show()
    }

    private fun chooseKeyboard() {
        last.requestFocus()
        Compat.service<InputMethodManager>(this, INPUT_METHOD_SERVICE)?.showInputMethodPicker()
    }

    override fun onResume() {
        super.onResume()
        SymbianUi.applyBrightness(this, prefs)
        SearchBox.open(last)
    }

    override fun onPause() {
        super.onPause()
        save()
    }

    private fun save() {
        if (deleted) return
        val new = OutsideFont.clean(left.text.toString()) to OutsideFont.clean(right.text.toString())
        if ((new.first + new.second).isEmpty() || id.isNotEmpty() && new == before) return
        id = OutsideTexts.save(prefs, id, new.first, new.second)
        before = new
        val missing = OutsideFont.missing(left.text.toString() + right.text.toString())
        if (missing.isNotEmpty()) {
            Toast.makeText(this, L.s(R.string.o_missing, missing), Toast.LENGTH_LONG).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_ID, id)
        outState.putString("left", left.text.toString())
        outState.putString("right", right.text.toString())
    }

    private fun askDelete() {
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.k_delete_entry))
            .setPositiveButton(L.s(R.string.r_delete)) { _, _ ->
                deleted = true
                if (id.isNotEmpty()) OutsideTexts.delete(prefs, id)
                finish()
            }
            .setNegativeButton(L.s(R.string.s_annuler), null)
            .show()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Keys.record(event)
        if (prefs.isLeftSoftKey(event)) return keyRelease.handle(event) { askDelete() }
        if (prefs.isRightSoftKey(event)) return keyRelease.handle(event) { finish() }
        if (buttons.handle(event)) return true
        return super.dispatchKeyEvent(event)
    }

    private fun dp(value: Int): Int = SymbianUi.dp(this, value)

    companion object {
        const val EXTRA_ID = "id"
        /** Text to start a new card from. */
        const val EXTRA_LEFT = "startLeft"
        const val EXTRA_RIGHT = "startRight"
    }
}
