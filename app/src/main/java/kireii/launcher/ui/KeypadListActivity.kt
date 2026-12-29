package kireii.launcher.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs

/**
 * A list driven by the keypad: arrows move, OK opens, and the number keys
 * filter the rows (see [T9]). DEL or Back removes what was typed. Lists that
 * give their rows an id can tick several of them and delete them together.
 */
abstract class KeypadListActivity : Activity() {

    protected class Row(
        val title: String,
        val note: String = "",
        val icon: (() -> Drawable?)? = null,
        /** Shown whatever is typed (for example "show everything"). */
        val always: Boolean = false,
        /** Menu of this row, for lists whose left soft key is [leftLabel]. */
        val options: (() -> Unit)? = null,
        /** Needed to tick this row together with others. */
        val id: Long = 0,
        /** More words this row is found by, after those in its title. */
        val words: String = "",
        /** A wide picture instead of the title. */
        val picture: Drawable? = null,
        val action: () -> Unit
    )

    protected lateinit var prefs: Prefs
    private lateinit var list: ListView
    private lateinit var searchText: TextView
    private val adapter = Rows()
    private var all: List<Row> = emptyList()
    private var rows: List<Row> = emptyList()
    private var query = ""
    private var selectedPos = 0
    /** Ids of the ticked rows, or null while rows are opened one by one. */
    private var ticked: Set<Long>? = null
    private lateinit var leftText: TextView

    protected abstract val screenTitle: String

    /** With a hint, the list has a box to type into instead of the number keys. */
    protected open val typingHint: String? = null
    private var box: EditText? = null

    protected open val leftLabel: String get() = L.s(R.string.s_ouvrir)
    /** What OK does with this row, in the middle of the bottom bar. */
    protected open fun okHint(row: Row?): String = ""

    private lateinit var hintText: TextView
    private val keyRelease = KeyRelease(this)

    /** Removes the ticked rows after a confirmation. */
    protected open fun deleteRows(ids: Set<Long>) = Unit

    protected fun startTicking(id: Long) {
        ticked = setOf(id)
        refresh()
        selectedPos = rows.indexOfFirst { it.id == id }.coerceAtLeast(0)
        list.post { SymbianUi.moveSelection(list, selectedPos) }
    }

    /** Ticking from the start, with nothing ticked yet. */
    protected fun startTicking() {
        ticked = emptySet()
        refresh()
    }

    /** While a row is carried by the arrows: moves it by one place if it can. */
    private var moving: ((Int) -> Boolean)? = null

    /** The arrows carry this row until OK, a soft key or Back is pressed. */
    protected fun startMoving(id: Long, move: (Int) -> Boolean) {
        moving = move
        showRow(id)
    }

    /** Loads the rows again and puts the cursor on one of them. */
    protected fun showRow(id: Long) {
        refresh()
        selectedPos = rows.indexOfFirst { it.id == id }.coerceAtLeast(0)
        adapter.notifyDataSetChanged()
        list.post { SymbianUi.moveSelection(list, selectedPos) }
    }

    private fun carry(step: Int) {
        val id = rows.getOrNull(selectedPos)?.id ?: return
        if (moving?.invoke(step) == true) showRow(id)
    }

    private fun stopMoving() {
        moving = null
        refresh(keepPosition = true)
    }

    private fun stopTicking() {
        ticked = null
        refresh(keepPosition = true)
    }

    private fun tickAll() {
        val ids = all.map { it.id }.toSet()
        ticked = if (ticked == ids) emptySet() else ids
        showTicked()
    }

    private fun showTicked() {
        leftText.text = ticked?.let { L.s(R.string.r_delete_n, it.size) } ?: leftLabel
        adapter.notifyDataSetChanged()
    }

    /** "Delete?" for one or more rows; [then] runs after a yes. */
    protected fun confirmDelete(count: Int, then: () -> Unit) {
        SymbianUi.alert(this)
            .setTitle(
                if (count == 1) L.s(R.string.k_delete_entry) else L.s(R.string.r_delete_ask, count)
            )
            .setPositiveButton(L.s(R.string.r_delete)) { _, _ -> then() }
            .setNegativeButton(L.s(R.string.s_annuler), null)
            .show()
    }

    /** OK or a tap on a row. */
    private fun activate(position: Int) {
        if (moving != null) return stopMoving()
        val row = rows.getOrNull(position) ?: return
        val now = ticked ?: return row.action()
        selectedPos = position
        ticked = if (row.id in now) now - row.id else now + row.id
        showTicked()
    }

    private fun leftKey() {
        if (moving != null) return stopMoving()
        ticked?.let { ids ->
            if (ids.isNotEmpty()) confirmDelete(ids.size) { deleteRows(ids); stopTicking() }
            return
        }
        rows.getOrNull(selectedPos)?.let { (it.options ?: it.action)() }
    }

    /** Rows for the current state; called again after [refresh]. */
    protected abstract fun loadRows(): List<Row>

    /** Back with nothing typed. */
    protected open fun goBack() = finish()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        // The keyboard of an editor must not stay open over the list.
        window.setSoftInputMode(
            if (typingHint == null) WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            else WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        )
        SymbianUi.refreshTheme(this, prefs)
        buildUi()
        refresh()
    }

    override fun onResume() {
        super.onResume()
        SymbianUi.applyBrightness(this, prefs)
        box?.let { SearchBox.open(it) } ?: list.post { list.requestFocus() }
    }

    protected fun refresh(keepQuery: Boolean = false, keepPosition: Boolean = false) {
        val position = selectedPos
        all = loadRows().filter { ticked == null || it.id != 0L }
        showTicked()
        if (!keepQuery) clearQuery()
        applyQuery()
        if (keepPosition && rows.isNotEmpty()) {
            selectedPos = position.coerceAtMost(rows.size - 1)
            adapter.notifyDataSetChanged()
            list.post { SymbianUi.moveSelection(list, selectedPos) }
        }
    }

    private fun applyQuery() {
        rows = if (query.isEmpty()) all else {
            all.mapNotNull { row ->
                val rank = when {
                    row.always -> 9
                    box == null -> T9.rank(row.title, query)
                    else -> TextMatch.rank(row.title, query)
                        ?: 5.takeIf { query.length > 2 && TextMatch.rank(row.words, query) != null }
                }
                rank?.let { it to row }
            }.sortedBy { it.first }.map { it.second }
        }
        if (box != null) {
            searchText.text = L.s(R.string.z_no_match)
            searchText.visibility = if (rows.any { !it.always }) View.GONE else View.VISIBLE
        } else searchText.text = L.s(R.string.z_search) + ": " +
            if (query.isEmpty()) L.s(R.string.z_search_hint)
            else query + if (rows.none { !it.always }) "  –  " + L.s(R.string.z_no_match) else ""
        selectedPos = 0
        adapter.notifyDataSetChanged()
        if (rows.isNotEmpty()) list.setSelection(0)
    }

    private fun clearQuery() {
        query = ""
        box?.let { if (it.text.isNotEmpty()) it.setText("") }
    }

    private fun move(step: Int, event: KeyEvent) {
        if (rows.isEmpty()) return
        selectedPos = SymbianUi.nextRow(selectedPos, step, rows.size, event)
        adapter.notifyDataSetChanged()
        SymbianUi.moveSelection(list, selectedPos)
    }

    private fun backPressed() {
        when {
            moving != null -> stopMoving()
            query.isNotEmpty() -> { clearQuery(); applyQuery() }
            ticked != null -> stopTicking()
            else -> goBack()
        }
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
        titleBar.addView(SymbianUi.text(this, screenTitle, 16f, bold = true))
        SymbianUi.applyBar(titleBar)
        column.addView(titleBar)

        searchText = SymbianUi.text(this, "", 13f, SymbianUi.TEXT_DIM).apply {
            maxLines = 1
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        typingHint?.let { hint ->
            Compat.keepAboveKeyboard(window, column)
            box = SearchBox.create(this, hint) { typed ->
                if (typed != query) { query = typed; applyQuery() }
            }
            box?.setOnEditorActionListener { _, _, event ->
                // The keyboard's own OK; a key press is handled below.
                if (event == null) activate(selectedPos)
                true
            }
            column.addView(box, LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(dp(6), dp(6), dp(6), dp(2))
            })
        }
        column.addView(searchText)

        list = ListView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            divider = null
            selector = ColorDrawable(Color.TRANSPARENT)
            // The box keeps the cursor; the arrows move the list all the same.
            isFocusable = typingHint == null
            isFocusableInTouchMode = typingHint == null
            SymbianUi.scrollbar(this)
            setOnItemClickListener { _, _, position, _ -> activate(position) }
        }
        list.adapter = adapter
        column.addView(list)

        val softBar = bar()
        leftText = SymbianUi.text(this, leftLabel, 14f, bold = true)
        val back = SymbianUi.text(
            this, L.s(R.string.s_retour), 14f, bold = true, gravity = Gravity.END
        )
        leftText.setOnClickListener { leftKey() }
        back.setOnClickListener { backPressed() }
        softBar.addView(leftText, LinearLayout.LayoutParams(0, -2, 1f))
        hintText = SymbianUi.text(this, "", 12f, SymbianUi.TEXT_DIM, gravity = Gravity.CENTER)
            .apply { maxLines = 1 }
        softBar.addView(hintText, LinearLayout.LayoutParams(-2, -2))
        softBar.addView(back, LinearLayout.LayoutParams(0, -2, 1f))
        SymbianUi.applyBar(softBar)
        column.addView(softBar)
        setContentView(column)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Keys.record(event)
        Keys.canonical(event)?.let { return dispatchKeyEvent(it) }
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) backPressed()
            return true
        }
        // A menu opened before the key is let go would close again.
        if (prefs.isLeftSoftKey(event)) return keyRelease.handle(event) { leftKey() }
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val up = event.keyCode == KeyEvent.KEYCODE_DPAD_UP
        if (up || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (moving != null) carry(if (up) -1 else 1) else move(if (up) -1 else 1, event)
            return true
        }
        if (moving != null && event.keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) return true
        if (event.repeatCount > 0) {
            // Holding a key may mean something to the keyboard.
            return if (box == null) true else super.dispatchKeyEvent(event)
        }
        when {
            box == null && event.keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                if (query.length < 20) query += '0' + (event.keyCode - KeyEvent.KEYCODE_0)
                applyQuery()
            }
            box == null && event.keyCode == KeyEvent.KEYCODE_DEL -> {
                query = query.dropLast(1)
                applyQuery()
            }
            prefs.isRightSoftKey(event) -> backPressed()
            event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                event.keyCode == KeyEvent.KEYCODE_ENTER ||
                event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER ->
                activate(selectedPos)
            event.keyCode == KeyEvent.KEYCODE_POUND && ticked != null -> tickAll()
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    private inner class Rows : BaseAdapter() {
        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = (convertView as? LinearLayout) ?: LinearLayout(this@KeypadListActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(10), dp(10), dp(10))
                addView(ImageView(this@KeypadListActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                        rightMargin = dp(10)
                    }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                })
                addView(SymbianUi.text(this@KeypadListActivity, "", 15f).apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    maxLines = 2
                })
                addView(
                    SymbianUi.text(
                        this@KeypadListActivity, "", 12f, SymbianUi.TEXT_DIM,
                        gravity = Gravity.END
                    )
                )
            }
            val item = rows[position]
            (row.getChildAt(0) as ImageView).apply {
                val marks = ticked
                val icon = if (marks == null) item.icon?.invoke() else InsetDrawable(
                    SakuraArt.icon(
                        if (item.id in marks) SakuraArt.BOX_TICKED else SakuraArt.BOX
                    ) { SymbianUi.sakura.petalDark }, dp(5)
                )
                visibility = if (icon == null) View.GONE else View.VISIBLE
                setImageDrawable(icon)
            }
            (row.getChildAt(1) as TextView).apply {
                text = if (item.picture == null) item.title else ""
                setCompoundDrawables(item.picture, null, null, null)
            }
            (row.getChildAt(2) as TextView).text = item.note
            if (position == selectedPos) hintText.text =
                if (moving != null) L.s(R.string.d_move_hint)
                else if (ticked == null) okHint(item) else L.s(R.string.r_tick_hint)
            SymbianUi.highlightRow(row, position == selectedPos)
            return row
        }
    }

    protected fun dp(value: Int): Int = SymbianUi.dp(this, value)
}
