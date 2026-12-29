package kireii.launcher.ui

import android.content.Intent
import android.os.Bundle
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.system.FileCopies
import kireii.launcher.system.Notes
import java.text.SimpleDateFormat
import java.util.Date

/** List of notes; the first row writes a new one. */
class NotesActivity : KeypadListActivity() {

    override val screenTitle: String get() = Cute.title(this, L.s(R.string.v_notes), Cute.NOTES)

    override val leftLabel: String get() = L.s(R.string.k_options)

    override fun okHint(row: Row?): String = "OK: " + L.s(R.string.s_ouvrir)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FileCopies.askOnce(this)
    }

    override fun loadRows(): List<Row> {
        val date = SimpleDateFormat("d MMM", L.locale())
        return listOf(Row("+ " + L.s(R.string.v_note_new), always = true) { edit(0) }) +
            Notes.list(this).map { note ->
                Row(
                    note.title, date.format(Date(note.changed)), id = note.id,
                    options = { showOptions(note) }
                ) { edit(note.id) }
            }
    }

    override fun onResume() {
        super.onResume()
        FileCopies.update(this)
        refresh(keepPosition = true)
    }

    override fun deleteRows(ids: Set<Long>) = Notes.delete(this, ids)

    private fun showOptions(note: Notes.Note) {
        val labels = arrayOf(
            L.s(R.string.s_ouvrir), L.s(R.string.r_delete), L.s(R.string.r_select_several)
        )
        SymbianUi.alert(this).setTitle(note.title).setItems(labels) { _, which ->
            when (which) {
                0 -> edit(note.id)
                1 -> confirmDelete(1) { deleteRows(setOf(note.id)); refresh(keepPosition = true) }
                else -> startTicking(note.id)
            }
        }.show()
    }

    private fun edit(id: Long) = startActivity(
        Intent(this, NoteEditActivity::class.java).putExtra(NoteEditActivity.EXTRA_ID, id)
    )
}
