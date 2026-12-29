package kireii.launcher.ui

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.os.Bundle
import android.provider.CalendarContract
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs
import kireii.launcher.system.CalendarStore
import kireii.launcher.system.FileCopies
import kireii.launcher.system.OwnEvents
import kireii.launcher.system.FlowerDays
import java.text.SimpleDateFormat
import java.util.Calendar

/**
 * Month view for the arrow keys, with the events of the selected day. The
 * left soft key writes a new entry, OK shows what can be done with the day,
 * 1 and 3 turn the month, # marks the day with a flower and * goes to today.
 */
class CalendarActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var title: TextView
    private lateinit var month: CalendarGrid
    private lateinit var dayText: TextView
    private lateinit var eventsText: TextView
    private val day = CalendarStore.midnight(Calendar.getInstance())
    private var events: List<CalendarStore.Event> = emptyList()
    private var loadedMonth = ""
    private val keyRelease = KeyRelease(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        SymbianUi.refreshTheme(this, prefs)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        savedInstanceState?.getLong("day")?.let { day.timeInMillis = it }
        buildUi()
        if (!CalendarStore.allowed(this) && !prefs.calendarAsked) {
            prefs.calendarAsked = true
            Compat.requestPermission(this, Manifest.permission.READ_CALENDAR, REQUEST_CALENDAR)
        } else {
            FileCopies.askOnce(this)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong("day", day.timeInMillis)
    }

    override fun onResume() {
        super.onResume()
        SymbianUi.applyBrightness(this, prefs)
        FileCopies.update(this)
        loadedMonth = ""
        refresh()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        loadedMonth = ""
        refresh()
    }

    private fun bar(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = SymbianUi.barDrawable()
        setPadding(dp(8), dp(7), dp(8), dp(7))
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

    private fun buildUi() {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SymbianUi.screenBackground())
        }
        val titleBar = bar()
        title = SymbianUi.text(this, "", 16f, bold = true)
        titleBar.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        for ((label, step) in listOf("‹ 1" to -1, "3 ›" to 1)) titleBar.addView(
            SymbianUi.text(this, label, 13f, SymbianUi.TEXT_DIM).apply {
                setPadding(dp(8), 0, dp(4), 0)
                setOnClickListener { turnMonth(step) }
            }
        )
        SymbianUi.applyBar(titleBar)
        column.addView(titleBar)

        month = CalendarGrid(this)
        month.onPick = { picked -> day.timeInMillis = picked; refresh() }
        column.addView(month, LinearLayout.LayoutParams(-1, 0, 3f).apply {
            setMargins(dp(4), dp(4), dp(4), dp(4))
        })
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        dayText = SymbianUi.text(this, "", 14f, bold = true)
        eventsText = SymbianUi.text(this, "", 14f)
        box.addView(dayText)
        box.addView(eventsText)
        SymbianUi.applyPanel(box, false)
        val scroll = ScrollView(this).apply {
            isFocusable = false
            isFillViewport = true
            addView(box)
        }
        column.addView(scroll, LinearLayout.LayoutParams(-1, 0, 2f).apply {
            setMargins(dp(6), 0, dp(6), dp(6))
        })

        val softBar = bar()
        val open = SymbianUi.text(this, "+ " + L.s(R.string.k_new), 14f, bold = true)
        val back = SymbianUi.text(
            this, L.s(R.string.s_retour), 14f, bold = true, gravity = Gravity.END
        )
        open.setOnClickListener { edit(0) }
        back.setOnClickListener { finish() }
        softBar.addView(open, LinearLayout.LayoutParams(0, -2, 1f))
        softBar.addView(
            SymbianUi.text(
                this, L.s(R.string.c_ok_options), 12f, SymbianUi.TEXT_DIM, gravity = Gravity.CENTER
            ).apply { maxLines = 1; setOnClickListener { showDay() } },
            LinearLayout.LayoutParams(-2, -2)
        )
        softBar.addView(back, LinearLayout.LayoutParams(0, -2, 1f))
        SymbianUi.applyBar(softBar)
        column.addView(softBar)
        setContentView(column)
    }

    private fun refresh() {
        title.text = SimpleDateFormat("LLLL yyyy", L.locale()).format(day.time)
            .replaceFirstChar { it.uppercase(L.locale()) }
            .let { Cute.title(this, it, Cute.CALENDAR) }
        val key = "${day.get(Calendar.YEAR)}/${day.get(Calendar.MONTH)}"
        if (key != loadedMonth) {
            loadedMonth = key
            val first = (day.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
            val end = (first.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
            events = CalendarStore.events(this, first.timeInMillis, end.timeInMillis)
        }
        month.show(day, week = false, events = events)
        val pattern = if (L.locale().language == "ja") "M月d日 EEEE" else "EEEE, d MMMM"
        dayText.text = SimpleDateFormat(pattern, L.locale()).format(day.time)
            .replaceFirstChar { it.uppercase(L.locale()) }
        val today = events.filter { dayOf(it.begin) == day.get(Calendar.DAY_OF_MONTH) }
        val flower = FlowerDays.has(this, day.timeInMillis)
        eventsText.text = when {
            flower && today.isEmpty() -> flowerText()
            today.isEmpty() -> Cute.title(this, L.s(R.string.v_calendar_none), Cute.QUIET)
            else -> today.joinToString("\n") {
                val time = it.time(prefs.clock24)
                (if (time.isEmpty()) it.title else time + "  " + it.title) + (if (it.repeats) " ↻" else "") + shortDetails(it.details)
            } + if (flower) "\n" + flowerText() else ""
        }
    }

    /** The first line, below the entry it belongs to. */
    private fun shortDetails(details: String): String {
        if (details.isEmpty()) return ""
        val line = details.lineSequence().first()
        return "\n    " + line.take(60) + if (line.length > 60 || line != details) "…" else ""
    }

    private fun showDetails(event: CalendarStore.Event) {
        SymbianUi.alert(this)
            .setTitle(event.title)
            .setMessage(
                listOf(dayText.text, event.time(prefs.clock24)).filter { it.isNotEmpty() }
                    .joinToString("  ") + "\n\n" + event.details
            )
            .setPositiveButton("OK", null)
            .setNegativeButton(L.s(R.string.k_edit)) { _, _ -> edit(event.ownId) }
            .show()
    }

    private fun flowerText() = Cute.drawable("❀") + " " + L.s(R.string.p_flower)

    private fun toggleFlower() {
        FlowerDays.toggle(this, day.timeInMillis)
        month.invalidate()
        refresh()
    }

    private fun goToday() {
        day.timeInMillis = CalendarStore.midnight(Calendar.getInstance()).timeInMillis
        refresh()
    }

    private fun askDelete(event: CalendarStore.Event) {
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.k_delete_entry))
            .setMessage(event.title + if (event.repeats) "\n\n" + L.s(R.string.e_rep_delete) else "")
            .setPositiveButton(L.s(R.string.r_delete)) { _, _ ->
                OwnEvents.delete(this, setOf(event.ownId))
                loadedMonth = ""
                refresh()
            }
            .setNegativeButton(L.s(R.string.s_annuler), null)
            .show()
    }

    private fun dayOf(time: Long) =
        Calendar.getInstance().apply { timeInMillis = time }.get(Calendar.DAY_OF_MONTH)

    private fun move(days: Int) {
        day.add(Calendar.DAY_OF_MONTH, days)
        refresh()
    }

    /** The same day of another month, or its last one. */
    private fun turnMonth(step: Int) {
        day.add(Calendar.MONTH, step)
        refresh()
    }

    private fun chooseMonth() {
        val format = SimpleDateFormat(
            if (L.locale().language == "ja") "yyyy年M月" else "LLLL yyyy", L.locale()
        )
        val steps = (-MONTHS_BACK..MONTHS_AHEAD).toList()
        val labels = steps.map { step ->
            val first = (day.clone() as Calendar).apply {
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, step)
            }
            format.format(first.time).replaceFirstChar { it.uppercase(L.locale()) }
        }
        SymbianUi.alert(this).setTitle(L.s(R.string.d_go_month))
            .setSingleChoiceItems(labels.toTypedArray(), MONTHS_BACK) { dialog, which ->
                dialog.dismiss()
                turnMonth(steps[which])
            }
            .show()
    }

    private fun entries(extra: String?) = startActivity(
        Intent(this, EntriesActivity::class.java).apply { if (extra != null) putExtra(extra, true) }
    )

    private fun openApp() {
        val at = ContentUris.withAppendedId(
            CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build(), day.timeInMillis
        )
        try {
            startActivity(Intent(Intent.ACTION_VIEW, at).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(this, L.s(R.string.v_calendar_no_app), Toast.LENGTH_LONG).show()
        }
    }

    private fun edit(id: Long) = startActivity(
        Intent(this, EntryEditActivity::class.java)
            .putExtra(EntryEditActivity.EXTRA_ID, id)
            .putExtra(EntryEditActivity.EXTRA_DAY, day.timeInMillis)
    )

    private fun showDay() {
        val own = events.filter {
            it.ownId != 0L && dayOf(it.begin) == day.get(Calendar.DAY_OF_MONTH)
        }
        val at = day.timeInMillis
        val choices = mutableListOf<Pair<String, () -> Unit>>()
        own.filter { it.details.isNotEmpty() }.forEach {
            choices += L.s(R.string.c_details) + ": " + it.title to { showDetails(it) }
        }
        choices += "+ " + L.s(R.string.k_event_new) to { edit(0) }
        own.forEach {
            choices += L.s(R.string.k_edit) + ": " + it.title to { edit(it.ownId) }
            choices += L.s(R.string.r_delete) + ": " + it.title to { askDelete(it) }
        }
        choices += L.s(
            if (FlowerDays.has(this, at)) R.string.p_flower_remove else R.string.p_flower_add
        ) + " (#)" to { toggleFlower() }
        if (FlowerDays.canFill(this, at)) {
            choices += L.s(R.string.r_flower_until) to { FlowerDays.fill(this, at); refresh() }
        }
        if (FlowerDays.length(this, at) > 1) {
            choices += L.s(R.string.r_flower_clear) to { FlowerDays.clear(this, at); refresh() }
        }
        choices += L.s(R.string.d_go_month) + " (1, 3)" to { chooseMonth() }
        choices += L.s(R.string.r_go_today) + " (*)" to { goToday() }
        if (OwnEvents.list(this).isNotEmpty()) {
            choices += L.s(R.string.d_search_entries) to { entries(EntriesActivity.EXTRA_SEARCH) }
            choices += L.s(R.string.d_delete_entries) to { entries(EntriesActivity.EXTRA_TICK) }
        }
        choices += L.s(R.string.r_all_entries) to { entries(null) }
        choices += if (CalendarStore.allowed(this)) L.s(R.string.v_calendar_app) to { openApp() }
        else L.s(R.string.k_calendar_allow) to { askPermission() }
        SymbianUi.alert(this)
            .setTitle(dayText.text)
            .setItems(choices.map { it.first }.toTypedArray()) { _, which ->
                choices[which].second()
            }
            .show()
    }

    private fun askPermission() {
        // After a refusal Android may stay silent: its own screen always works.
        if (!prefs.calendarAsked ||
            Compat.shouldShowRationale(this, Manifest.permission.READ_CALENDAR)
        ) {
            prefs.calendarAsked = true
            Compat.requestPermission(this, Manifest.permission.READ_CALENDAR, REQUEST_CALENDAR)
            return
        }
        try {
            startActivity(
                Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", packageName, null)
                )
            )
        } catch (_: Exception) {
            Toast.makeText(this, L.s(R.string.y_cannot_open), Toast.LENGTH_LONG).show()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Keys.record(event)
        Keys.canonical(event)?.let { return dispatchKeyEvent(it) }
        if (prefs.isLeftSoftKey(event)) return keyRelease.handle(event) { edit(0) }
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            event.keyCode == KeyEvent.KEYCODE_ENTER
        ) return keyRelease.handle(event) { showDay() }
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> { move(-1); return true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { move(1); return true }
            KeyEvent.KEYCODE_DPAD_UP -> { move(-7); return true }
            KeyEvent.KEYCODE_DPAD_DOWN -> { move(7); return true }
        }
        if (event.repeatCount > 0) return super.dispatchKeyEvent(event)
        when {
            prefs.isRightSoftKey(event) -> finish()
            event.keyCode == KeyEvent.KEYCODE_POUND -> toggleFlower()
            event.keyCode == KeyEvent.KEYCODE_STAR -> goToday()
            event.keyCode == KeyEvent.KEYCODE_1 -> turnMonth(-1)
            event.keyCode == KeyEvent.KEYCODE_3 -> turnMonth(1)
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    private fun dp(value: Int): Int = SymbianUi.dp(this, value)

    private companion object {
        const val REQUEST_CALENDAR = 94
        const val MONTHS_BACK = 12
        const val MONTHS_AHEAD = 24
    }
}
