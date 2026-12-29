package kireii.launcher.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.os.Bundle
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.system.OutsideFont
import kireii.launcher.system.OutsideScreen
import kireii.launcher.system.OutsideTexts

/** All cards of the outside screen, own ones first. Ticked ones are favourites. */
class OutsideLibraryActivity : KeypadListActivity() {

    override val screenTitle: String
        get() = Cute.title(this, L.s(R.string.b_library), Cute.TODO)
    override val leftLabel: String get() = L.s(R.string.k_options)
    override fun okHint(row: Row?): String =
        if (row?.icon == null) "OK" else L.s(R.string.b_ok_favourite)

    override fun loadRows(): List<Row> {
        val big = prefs.outsideBig
        // The small card has no room for own text.
        val own = if (big) OutsideTexts.list(prefs) else emptyList()
        return listOfNotNull(
            Row("+ " + L.s(R.string.b_new_text), always = true) { edit("") }.takeIf { big }
        ) + own.map { text ->
            Row(
                text.left + " 18:08 " + text.right, icon = { tick(text.id) },
                options = { ownOptions(text) }
            ) { toggle(text.id) }
        } + OutsideScreen.available(prefs).map { emote ->
            Row(
                emote.id, icon = { tick(emote.id) }, picture = picture(emote, big),
                options = { presetOptions(emote) }
            ) { toggle(emote.id) }
        }
    }

    private fun tick(id: String): Drawable = InsetDrawable(
        SakuraArt.icon(
            if (id in prefs.outsideEmotes) SakuraArt.BOX_TICKED else SakuraArt.BOX
        ) { SymbianUi.sakura.petalDark }, dp(5)
    )

    private fun picture(emote: OutsideScreen.Emote, big: Boolean): Drawable {
        val bitmap = BitmapFactory.decodeResource(
            resources, if (big) emote.preview else emote.small,
            BitmapFactory.Options().apply { inScaled = false }
        )
        return BitmapDrawable(resources, bitmap).apply {
            isFilterBitmap = false
            if (!big) setTint(SymbianUi.TEXT)
            // Whole steps keep the pixels even.
            val room = resources.displayMetrics.widthPixels - dp(70)
            val scale = (room / bitmap.width).coerceIn(1, 3)
            setBounds(0, 0, bitmap.width * scale, bitmap.height * scale)
        }
    }

    private fun toggle(id: String) {
        val chosen = prefs.outsideEmotes
        prefs.outsideEmotes = if (id in chosen) chosen - id else chosen + id
        remind()
        refresh(keepQuery = true, keepPosition = true)
    }

    /** Favourites are only seen with the card set to them. */
    private fun remind() {
        if (prefs.outsideMode != OutsideScreen.FAVORITES) {
            Toast.makeText(this, L.s(R.string.b_library_mode), Toast.LENGTH_LONG).show()
        }
    }

    private fun edit(id: String, start: Pair<String, String>? = null) = startActivity(
        Intent(this, OutsideTextActivity::class.java)
            .putExtra(OutsideTextActivity.EXTRA_ID, id)
            .putExtra(OutsideTextActivity.EXTRA_LEFT, start?.first)
            .putExtra(OutsideTextActivity.EXTRA_RIGHT, start?.second)
    )

    private fun menu(title: String, vararg entries: Pair<String, () -> Unit>) {
        SymbianUi.alert(this).setTitle(title)
            .setItems(entries.map { it.first }.toTypedArray()) { _, which -> entries[which].second() }
            .show()
    }

    private fun tickLabel(id: String) =
        L.s(if (id in prefs.outsideEmotes) R.string.b_untick else R.string.b_tick)

    private fun ownOptions(text: OutsideTexts.Text) = menu(
        text.left + " 18:08 " + text.right,
        L.s(R.string.k_edit) to { edit(text.id) },
        tickLabel(text.id) to { toggle(text.id) },
        L.s(R.string.b_copy) to { edit("", text.left to text.right) },
        L.s(R.string.r_delete) to {
            confirmDelete(1) {
                OutsideTexts.delete(prefs, text.id)
                refresh(keepPosition = true)
            }
        }
    )

    private fun presetOptions(emote: OutsideScreen.Emote) {
        // Some faces have no sign that the outside screen knows as text.
        val text = OutsideScreen.FACE_TEXTS[emote.id]
            ?.takeIf { OutsideFont.clean(it.first + it.second).length > 1 }
        menu(
            L.s(R.string.k_options), tickLabel(emote.id) to { toggle(emote.id) },
            if (text != null && prefs.outsideBig) {
                L.s(R.string.b_edit_copy) to { edit("", text) }
            } else L.s(R.string.b_no_edit) to {}
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shown = true
    }

    private var shown = false

    override fun onResume() {
        super.onResume()
        // Back from the editor.
        if (!shown) refresh(keepPosition = true)
        shown = false
    }
}
