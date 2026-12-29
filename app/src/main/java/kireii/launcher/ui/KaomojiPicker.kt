package kireii.launcher.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.system.Kaomoji

/**
 * The library of Japanese faces: first the kinds, then the faces of one. The
 * chosen one goes where the cursor is, and to the clipboard for other places.
 */
class KaomojiPicker(
    private val activity: Activity, private val box: () -> EditText,
    private val fits: (String) -> Boolean = { true }
) {
    private fun recent() = activity.getSharedPreferences("kaomoji", Context.MODE_PRIVATE)

    private fun lastUsed(): List<String> =
        recent().getString("recent", "").orEmpty().split('\n').filter { it.isNotEmpty() && fits(it) }

    fun show() {
        val target = box()
        val groups = Kaomoji.groups(fits)
        val last = lastUsed()
        val folders = (if (last.isEmpty()) emptyList() else listOf(L.s(R.string.b_k_recent) to last)) +
            groups.map { L.s(it.title) to it.signs }
        SymbianUi.alert(activity).setTitle(L.s(R.string.c_choose_folder))
            .setAdapter(Folders(folders)) { _, which ->
                val group = groups.getOrNull(if (last.isEmpty()) which else which - 1)
                faces(target, group?.let { L.s(it.title) } ?: L.s(R.string.b_k_recent), group?.signs ?: last)
            }
            .show()
    }

    /** A folder with its name, a look at what is inside, and how much. */
    private inner class Folders(val folders: List<Pair<String, List<String>>>) : BaseAdapter() {
        override fun getCount() = folders.size
        override fun getItem(position: Int) = folders[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, old: View?, parent: ViewGroup?): View {
            val row = old as? LinearLayout ?: LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(7), dp(12), dp(7))
                addView(View(activity).apply {
                    background = SakuraArt.icon(SakuraArt.FOLDER) { SymbianUi.sakura.petalDark }
                }, LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(12) })
                addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(SymbianUi.text(activity, "", 16f, bold = true))
                    addView(SymbianUi.text(activity, "", 12f, SymbianUi.TEXT_DIM).apply {
                        setSingleLine(true)
                        ellipsize = TextUtils.TruncateAt.END
                    })
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(SymbianUi.text(activity, "", 14f, SymbianUi.TEXT_DIM))
            }
            val (name, signs) = folders[position]
            val texts = row.getChildAt(1) as ViewGroup
            (texts.getChildAt(0) as TextView).text = name
            (texts.getChildAt(1) as TextView).text = signs.take(4).joinToString("   ")
            (row.getChildAt(2) as TextView).text = "${signs.size}  ›"
            return row
        }
    }

    private fun dp(value: Int) = SymbianUi.dp(activity, value)

    private fun faces(target: EditText, title: String, signs: List<String>) {
        val narrow = signs.all { it.length < 3 }
        val grid = GridView(activity).apply {
            numColumns = if (narrow) 6 else 2
            selector = SymbianUi.panelDrawable(true)
            adapter = object : BaseAdapter() {
                override fun getCount() = signs.size
                override fun getItem(position: Int) = signs[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, old: View?, parent: ViewGroup?): View =
                    ((old as? TextView) ?: SymbianUi.text(
                        activity, "", if (narrow) 20f else 15f, gravity = Gravity.CENTER
                    ).apply {
                        setSingleLine(true)
                        ellipsize = TextUtils.TruncateAt.END
                        val above = SymbianUi.dp(activity, 9)
                        setPadding(2, above, 2, above)
                    }).apply { text = signs[position] }
            }
        }
        SymbianUi.scrollbar(grid)
        val dialog = SymbianUi.alert(activity).setTitle("‹  $title").setView(grid)
            // Back leads to the kinds again.
            .setOnCancelListener { if (!activity.isFinishing) show() }
            .show()
        grid.setOnItemClickListener { _, _, position, _ ->
            dialog.dismiss()
            use(target, signs[position])
        }
        grid.requestFocus()
    }

    private fun use(target: EditText, sign: String) {
        val a = target.selectionStart.coerceAtLeast(0)
        val b = target.selectionEnd.coerceAtLeast(0)
        target.text.replace(minOf(a, b), maxOf(a, b), sign)
        SearchBox.open(target)
        recent().edit()
            .putString("recent", (listOf(sign) + lastUsed()).distinct().take(20).joinToString("\n"))
            .apply()
        try {
            Compat.service<ClipboardManager>(activity, Context.CLIPBOARD_SERVICE)
                ?.setPrimaryClip(ClipData.newPlainText("kaomoji", sign))
            Toast.makeText(activity, L.s(R.string.b_copied, sign), Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            // It is in the text all the same.
        }
    }
}
