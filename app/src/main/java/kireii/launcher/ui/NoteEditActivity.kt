package kireii.launcher.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs
import kireii.launcher.system.Notes

/** One note. It is saved while typing and whenever this screen is left. */
class NoteEditActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var input: EditText
    private var noteId = 0L
    private var deleted = false
    private val handler = Handler(Looper.getMainLooper())
    private val saver = Runnable { save() }
    private val keyRelease = KeyRelease(this)
    private val buttons by lazy { EditorButtons(this, { input }, { askDelete() }, { finish() }, KaomojiPicker(this, { input })) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        SymbianUi.refreshTheme(this, prefs)
        noteId = savedInstanceState?.getLong(EXTRA_ID) ?: intent.getLongExtra(EXTRA_ID, 0)
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        )
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SymbianUi.screenBackground())
        }
        val titleBar = bar()
        titleBar.addView(SymbianUi.text(this, Cute.title(this, L.s(R.string.v_notes), Cute.NOTES), 16f, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        titleBar.addView(SymbianUi.text(this, L.s(R.string.u_note_auto), 12f))
        SymbianUi.applyBar(titleBar)
        column.addView(titleBar)
        column.addView(buttons.view)
        Compat.keepAboveKeyboard(window, column)
        input = EditText(this).apply {
            background = SymbianUi.panelDrawable(false)
            setTextColor(SymbianUi.PANEL_TEXT)
            setHintTextColor(SymbianUi.PANEL_TEXT_DIM)
            hint = L.s(R.string.v_note_hint)
            textSize = 17f
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            // Some keyboards for number keys lie over the last lines without
            // telling the app, so the text stops above them.
            setPadding(dp(12), dp(10), dp(12), dp(56))
            setText(Notes.find(this@NoteEditActivity, noteId)?.text.orEmpty())
            setSelection(text.length)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    handler.removeCallbacks(saver)
                    handler.postDelayed(saver, SAVE_AFTER_MS)
                }
            })
        }
        column.addView(input, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            setMargins(dp(6), dp(6), dp(6), dp(6))
        })
        setContentView(column)
        input.requestFocus()
    }

    private fun bar(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = SymbianUi.barDrawable()
        setPadding(dp(8), dp(7), dp(8), dp(7))
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

    override fun onResume() {
        super.onResume()
        SymbianUi.applyBrightness(this, prefs)
    }

    override fun onPause() {
        super.onPause()
        save()
    }

    private fun save() {
        handler.removeCallbacks(saver)
        if (!deleted) noteId = Notes.save(this, noteId, input.text.toString())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(EXTRA_ID, noteId)
    }

    private fun askDelete() {
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.v_note_delete))
            .setPositiveButton(L.s(R.string.r_delete)) { _, _ ->
                deleted = true
                Notes.delete(this, setOf(noteId))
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
        private const val SAVE_AFTER_MS = 1000L
    }
}
