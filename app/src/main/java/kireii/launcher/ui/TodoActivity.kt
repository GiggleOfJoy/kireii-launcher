package kireii.launcher.ui

import android.content.Intent
import android.graphics.drawable.InsetDrawable
import android.os.Bundle
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.system.FileCopies
import kireii.launcher.system.Todos

/** To-do list: OK ticks an entry, the left soft key changes or removes it. */
class TodoActivity : KeypadListActivity() {

    override val screenTitle: String
        get() = Cute.title(this, L.s(R.string.k_todo), Cute.TODO)
    override val leftLabel: String get() = L.s(R.string.k_options)

    override fun okHint(row: Row?): String =
        if (row?.options == null) "" else "OK: " + L.s(R.string.k_done)

    override fun loadRows(): List<Row> {
        val shown = HomeWidgets.todosShown(prefs)
        return listOf(Row("+ " + L.s(R.string.k_todo_new), always = true) { edit(0) }) +
            Todos.list(this).mapIndexed { place, todo ->
                Row(
                    todo.text, when {
                        todo.done -> L.s(R.string.k_done)
                        place < shown -> L.s(R.string.d_on_home)
                        else -> ""
                    },
                    icon = { heart(todo.done) },
                    options = { showOptions(todo) }, id = todo.id
                ) { toggle(todo) }
            }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FileCopies.askOnce(this)
    }

    override fun deleteRows(ids: Set<Long>) = Todos.delete(this, ids)

    override fun onResume() {
        super.onResume()
        FileCopies.update(this)
        refresh(keepPosition = true)
    }

    /** Outline, or filled once it is done, in the pink of the theme. */
    private fun heart(done: Boolean) = InsetDrawable(
        SakuraArt.icon(if (done) SakuraArt.ICON_TODO else SakuraArt.ICON_HEART) {
            SymbianUi.sakura.petalDark
        }, dp(5)
    )

    private fun toggle(todo: Todos.Todo) {
        Todos.toggle(this, todo.id)
        refresh(keepQuery = true, keepPosition = true)
    }

    private fun edit(id: Long) = startActivity(
        Intent(this, EntryEditActivity::class.java)
            .putExtra(EntryEditActivity.EXTRA_TODO, true)
            .putExtra(EntryEditActivity.EXTRA_ID, id)
    )

    private fun showOptions(todo: Todos.Todo) {
        val labels = listOf(
            L.s(if (todo.done) R.string.m_mark_open else R.string.m_mark_done),
            L.s(R.string.k_edit), L.s(R.string.r_delete), L.s(R.string.k_todo_clear),
            L.s(R.string.r_select_several)
        ) + if (todo.done) emptyList() else listOf(L.s(R.string.d_move), L.s(R.string.d_move_top))
        SymbianUi.alert(this).setTitle(todo.text).setItems(labels.toTypedArray()) { _, which ->
            when (which) {
                0 -> toggle(todo)
                1 -> edit(todo.id)
                2 -> confirmDelete(1) {
                    deleteRows(setOf(todo.id))
                    refresh(keepPosition = true)
                }
                3 -> { Todos.clearDone(this); refresh() }
                4 -> startTicking(todo.id)
                5 -> startMoving(todo.id) { step -> Todos.move(this, todo.id, step) }
                else -> { Todos.move(this, todo.id, Todos.TOP); showRow(todo.id) }
            }
        }.show()
    }

    companion object {
        /** In front of what is left to do, for the home widget. */
        fun box(): String = Cute.drawable("♡").ifEmpty { "–" }
    }
}
