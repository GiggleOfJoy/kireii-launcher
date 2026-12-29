package kireii.launcher.ui

import android.content.Intent
import android.os.Bundle
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.system.CalendarStore
import kireii.launcher.system.OwnEvents
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

/** All calendar entries written in the launcher: coming ones first, then past ones. */
class EntriesActivity : KeypadListActivity() {

    override val screenTitle: String
        get() = Cute.title(this, L.s(R.string.r_all_entries), Cute.CALENDAR)
    override val typingHint: String?
        get() = if (intent.getBooleanExtra(EXTRA_SEARCH, false)) L.s(R.string.d_search_entries) else null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(EXTRA_TICK, false)) startTicking()
    }

    override val leftLabel: String get() = L.s(R.string.k_options)

    override fun okHint(row: Row?): String = "OK: " + L.s(R.string.k_edit)

    private fun today() = CalendarStore.midnight(Calendar.getInstance()).timeInMillis

    override fun loadRows(): List<Row> {
        val date = SimpleDateFormat("EEE d MMM yyyy", L.locale())
        // A repeating entry stands at its next time and is never past.
        val (coming, past) = OwnEvents.list(this).map { it to (it.times(today()).firstOrNull() ?: it.begin) }
            .sortedBy { it.second }.partition { it.second >= today() }
        return listOf(Row("+ " + L.s(R.string.k_event_new), always = true) { edit(0) }) +
            (coming + past.reversed()).map { (entry, begin) ->
                Row(
                    entry.title, (if (entry.repeats) "↻ " else "") + date.format(Date(begin)), id = entry.id,
                    options = { showOptions(entry) }, words = entry.details
                ) { edit(entry.id) }
            }
    }

    override fun onResume() {
        super.onResume()
        refresh(keepPosition = true)
    }

    override fun deleteRows(ids: Set<Long>) = OwnEvents.delete(this, ids)

    private fun edit(id: Long) = startActivity(
        Intent(this, EntryEditActivity::class.java).putExtra(EntryEditActivity.EXTRA_ID, id)
    )

    private fun showOptions(entry: OwnEvents.Entry) {
        val past = OwnEvents.list(this).filter { !it.repeats && it.begin < today() }.map { it.id }.toSet()
        val labels = listOf(
            L.s(R.string.k_edit), L.s(R.string.r_delete), L.s(R.string.r_select_several)
        ) + if (past.isEmpty()) emptyList() else listOf(L.s(R.string.r_delete_past, past.size))
        SymbianUi.alert(this).setTitle(entry.title).setItems(labels.toTypedArray()) { _, which ->
            when (which) {
                0 -> edit(entry.id)
                1 -> delete(setOf(entry.id))
                2 -> startTicking(entry.id)
                else -> delete(past)
            }
        }.show()
    }

    private fun delete(ids: Set<Long>) = confirmDelete(ids.size) {
        deleteRows(ids)
        refresh(keepPosition = true)
    }

    companion object {
        /** Starts with a box to type into. */
        const val EXTRA_SEARCH = "search"
        /** Starts with ticking entries to delete them. */
        const val EXTRA_TICK = "tick"
    }
}
