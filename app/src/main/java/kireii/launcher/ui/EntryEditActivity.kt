package kireii.launcher.ui

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs
import kireii.launcher.system.CalendarStore
import kireii.launcher.system.OwnEvents
import kireii.launcher.system.Reminders
import kireii.launcher.system.Todos
import java.text.SimpleDateFormat
import java.util.Calendar

/**
 * One calendar entry (text, day, time) or one to-do (text only). Leaving the
 * screen saves it, except after "Delete" or with an empty text.
 */
class EntryEditActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var input: EditText
    /** More about an entry, such as an address. Not for to-dos. */
    private var details: EditText? = null
    /** The box that the Japanese faces go into. */
    private var last: EditText? = null
    private var dayRow: LinearLayout? = null
    private var timeRow: LinearLayout? = null
    private var remindRow: LinearLayout? = null
    private var remind = Reminders.NONE
    private var repeatRow: LinearLayout? = null
    private var repeat = 0
    private var todo = false
    private var entryId = 0L
    private var allDay = true
    private var deleted = false
    private var typed = ""
    private val at = CalendarStore.midnight(Calendar.getInstance())
    private val keyRelease = KeyRelease(this)
    private val buttons by lazy { EditorButtons(this, { input }, { delete() }, { done() }, KaomojiPicker(this, { last ?: input })) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        SymbianUi.refreshTheme(this, prefs)
        todo = intent.getBooleanExtra(EXTRA_TODO, false)
        entryId = savedInstanceState?.getLong(EXTRA_ID) ?: intent.getLongExtra(EXTRA_ID, 0)
        val event = if (todo) null else OwnEvents.find(this, entryId)
        val text = if (todo) Todos.find(this, entryId)?.text else event?.title
        at.timeInMillis = savedInstanceState?.getLong(EXTRA_DAY) ?: event?.begin
            ?: intent.getLongExtra(EXTRA_DAY, at.timeInMillis)
        allDay = savedInstanceState?.getBoolean("allDay") ?: event?.allDay ?: true
        remind = savedInstanceState?.getInt("remind") ?: event?.remind ?: Reminders.NONE
        repeat = savedInstanceState?.getInt("repeat") ?: event?.repeat ?: 0
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        )
        buildUi(text.orEmpty(), event?.details.orEmpty())
        refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(EXTRA_ID, entryId)
        outState.putLong(EXTRA_DAY, at.timeInMillis)
        outState.putBoolean("allDay", allDay)
        outState.putInt("remind", remind)
        outState.putInt("repeat", repeat)
    }

    override fun onResume() {
        super.onResume()
        SymbianUi.applyBrightness(this, prefs)
    }

    override fun onPause() {
        super.onPause()
        if (deleted) return
        // Details without a text are not thrown away.
        val text = input.text.toString().ifBlank {
            details?.text?.trim()?.lineSequence()?.first()?.take(80).orEmpty()
        }
        entryId = if (todo) Todos.save(this, entryId, text)
        else OwnEvents.save(this, entryId, text, at.timeInMillis, allDay, remind, details?.text.toString(), repeat)
    }

    private fun bar(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = SymbianUi.barDrawable()
        setPadding(dp(8), dp(7), dp(8), dp(7))
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

    private fun buildUi(text: String, more: String) {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SymbianUi.screenBackground())
        }
        val titleBar = bar()
        titleBar.addView(
            SymbianUi.text(
                this,
                if (todo) Cute.title(this, L.s(R.string.k_todo), Cute.TODO)
                else Cute.title(this, L.s(R.string.k_event), Cute.CALENDAR), 16f, bold = true
            )
        )
        SymbianUi.applyBar(titleBar)
        column.addView(titleBar)
        column.addView(buttons.view)
        Compat.keepAboveKeyboard(window, column)
        input = EditText(this).apply {
            id = View.generateViewId()
            background = SymbianUi.panelDrawable(false)
            setTextColor(SymbianUi.PANEL_TEXT)
            setHintTextColor(SymbianUi.PANEL_TEXT_DIM)
            hint = L.s(R.string.v_note_hint)
            textSize = 17f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = if (todo) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setText(text)
            setSelection(this.text.length)
            setOnEditorActionListener { _, _, event ->
                // OK on the keypad arrives here as press and release.
                if (event == null || event.action == KeyEvent.ACTION_DOWN) {
                    if (todo) finish() else dayRow?.requestFocus()
                }
                true
            }
        }
        column.addView(input, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(6), dp(6), dp(6), dp(6))
        })
        if (!todo) {
            dayRow = chooser({ step -> at.add(Calendar.DAY_OF_MONTH, step) }) {}
            timeRow = chooser({ step -> moveTime(step) }) { toggleAllDay() }
            val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            form.addView(dayRow)
            form.addView(timeRow)
            remindRow = chooser({ step -> moveReminder(step) }) { moveReminder(1) }
            form.addView(remindRow)
            repeatRow = chooser({ step -> moveRepeat(step) }) { moveRepeat(1) }
            form.addView(repeatRow)
            details = EditText(this).apply {
                id = View.generateViewId()
                background = SymbianUi.panelDrawable(false)
                setTextColor(SymbianUi.PANEL_TEXT)
                setHintTextColor(SymbianUi.PANEL_TEXT_DIM)
                hint = L.s(R.string.c_details_hint)
                textSize = 15f
                inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
                minLines = 3
                gravity = Gravity.TOP
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setText(more)
                setSelection(this.text.length)
                setOnFocusChangeListener { view, focused ->
                    if (focused) last = this
                    view.background = SymbianUi.panelDrawable(focused)
                }
            }
            form.addView(details, LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(dp(6), 0, dp(6), dp(6))
            })
            column.addView(
                ScrollView(this).apply { isFocusable = false; addView(form) },
                LinearLayout.LayoutParams(-1, 0, 1f)
            )
            form.addView(
                SymbianUi.text(this, L.s(R.string.k_event_hint), 12f, SymbianUi.TEXT_DIM),
                LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), dp(4), dp(12), 0) }
            )
        }
        if (todo) column.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))
        input.setOnFocusChangeListener { _, focused -> if (focused) last = input }
        setContentView(column)
        input.requestFocus()
    }

    /** "‹ value ›": left and right change it, OK or a tap on the value runs [ok]. */
    private fun chooser(change: (Int) -> Unit, ok: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        id = View.generateViewId()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(6), 0, dp(6), dp(6))
        }
        fun part(text: String, weight: Float, tap: () -> Unit) = addView(
            SymbianUi.text(this@EntryEditActivity, text, 16f, gravity = Gravity.CENTER).apply {
                setPadding(dp(6), dp(8), dp(6), dp(8))
                setOnClickListener { tap(); refresh() }
            }, LinearLayout.LayoutParams(0, -2, weight)
        )
        part("‹", 1f) { change(-1) }
        part("", 5f) { ok() }
        part("›", 1f) { change(1) }
        SymbianUi.applyPanel(this, false)
        setOnFocusChangeListener { view, focused ->
            typed = ""
            SymbianUi.applyPanel(view, focused)
        }
        setOnKeyListener { _, keyCode, event ->
            val down = event.action == KeyEvent.ACTION_DOWN
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> if (down) change(-1)
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) change(1)
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER -> if (down && event.repeatCount == 0) ok()
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                    if (this !== timeRow) return@setOnKeyListener false
                    if (down && event.repeatCount == 0) typeTime(keyCode - KeyEvent.KEYCODE_0)
                }
                else -> return@setOnKeyListener false
            }
            if (down) refresh()
            true
        }
    }

    private fun toggleAllDay() {
        typed = ""
        allDay = !allDay
        if (allDay) CalendarStore.midnight(at)
        else if (at.get(Calendar.HOUR_OF_DAY) == 0) at.set(Calendar.HOUR_OF_DAY, 12)
    }

    private fun reminders() = if (allDay) Reminders.ALL_DAY else Reminders.TIMED

    private fun moveReminder(step: Int) {
        val list = reminders()
        val now = list.indexOfFirst { it.first == remind }.coerceAtLeast(0)
        remind = list[Math.floorMod(now + step, list.size)].first
        // Also makes newer phones ask for the permission.
        if (remind != Reminders.NONE && !Reminders.allowed(this)) {
            Toast.makeText(this, L.s(R.string.b_r_blocked), Toast.LENGTH_LONG).show()
        }
    }

    private fun moveRepeat(step: Int) {
        repeat = Math.floorMod(repeat + step, OwnEvents.REPEATS.size)
    }

    private fun moveTime(step: Int) {
        typed = ""
        if (allDay) { toggleAllDay(); return }
        // The day stays the same past midnight.
        val minutes = at.get(Calendar.HOUR_OF_DAY) * 60 + at.get(Calendar.MINUTE)
        setTime(Math.floorMod(minutes + step * 15, 24 * 60))
    }

    private fun setTime(minutes: Int) {
        at.set(Calendar.HOUR_OF_DAY, minutes / 60)
        at.set(Calendar.MINUTE, minutes % 60)
    }

    /** Four digits: 1, 8, 3, 0 is half past six in the evening. */
    private fun typeTime(digit: Int) {
        typed += digit
        if (typed.length < 4) return
        val hour = typed.take(2).toInt()
        val minute = typed.drop(2).toInt()
        typed = ""
        if (hour < 24 && minute < 60) {
            allDay = false
            setTime(hour * 60 + minute)
        }
    }

    private fun refresh() {
        // With or without a time there are different reminders.
        if (reminders().none { it.first == remind }) remind = reminders()[1].first
        fun value(row: LinearLayout?) = row?.getChildAt(1) as? TextView
        value(dayRow)?.text = SimpleDateFormat(
            if (L.locale().language == "ja") "yyyy年M月d日(E)" else "EEE d MMM yyyy", L.locale()
        ).format(at.time)
        value(repeatRow)?.text = OwnEvents.repeatLabel(repeat)
        value(remindRow)?.text = "♪ " +
            L.s(reminders().first { it.first == remind }.second)
        value(timeRow)?.text = when {
            typed.isNotEmpty() -> typed.padEnd(4, '_').let { it.take(2) + ":" + it.drop(2) }
            allDay -> L.s(R.string.k_all_day)
            else -> SimpleDateFormat(
                if (prefs.clock24) "HH:mm" else "h:mm a", L.locale()
            ).format(at.time)
        }
    }

    private fun done() {
        if (input.text.isBlank() && !details?.text.isNullOrBlank()) {
            // The details would be lost without a text.
            Toast.makeText(this, L.s(R.string.k_needs_text), Toast.LENGTH_LONG).show()
            input.requestFocus()
            return
        }
        if (input.text.isBlank()) {
            Toast.makeText(this, L.s(R.string.k_needs_text), Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    private fun delete() {
        if (entryId == 0L && input.text.isBlank()) {
            finish()
            return
        }
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.k_delete_entry))
            .apply { if (repeat != 0) setMessage(L.s(R.string.e_rep_delete)) }
            .setPositiveButton(L.s(R.string.r_delete)) { _, _ ->
                deleted = true
                if (todo) Todos.delete(this, setOf(entryId))
                else OwnEvents.delete(this, setOf(entryId))
                finish()
            }
            .setNegativeButton(L.s(R.string.s_annuler), null)
            .show()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Keys.record(event)
        if (prefs.isLeftSoftKey(event)) return keyRelease.handle(event) { delete() }
        if (prefs.isRightSoftKey(event)) return keyRelease.handle(event) { done() }
        if (buttons.handle(event)) return true
        return super.dispatchKeyEvent(event)
    }

    private fun dp(value: Int): Int = SymbianUi.dp(this, value)

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_TODO = "todo"
        const val EXTRA_DAY = "day"
    }
}
