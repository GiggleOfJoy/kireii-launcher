package kireii.launcher.ui

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kireii.launcher.prefs.Prefs
import kireii.launcher.system.SoundControl

/**
 * Low buttons for the quick options, with a picture or a name. The line at
 * the bottom of a button is lit while its option is on.
 */
class ToggleStrip(
    private val activity: Activity,
    private val prefs: Prefs,
    private val toggles: QuickToggles,
    private val onPick: (Int) -> Unit
) {
    private class Button(val view: LinearLayout, val face: View, val lamp: View)

    val view: LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(3), dp(2), dp(3), dp(2))
    }
    val buttons: List<LinearLayout> get() = parts.map { it.view }
    private val parts = mutableListOf<Button>()
    private var icons = false

    var ids: List<String> = emptyList()
        private set

    /** Buttons in one row. */
    val columns: Int
        get() = (if (ids.size <= rowMax()) ids.size else (ids.size + 1) / 2).coerceAtLeast(1)

    private fun rowMax() = if (icons) 7 else 5

    fun show(newIds: List<String>) {
        if (newIds == ids && parts.size == ids.size && icons == prefs.toggleIcons) return
        ids = newIds
        icons = prefs.toggleIcons
        parts.clear()
        view.removeAllViews()
        ids.forEachIndexed { index, id ->
            if (index % columns == 0) {
                // Every row is as wide as a full one; the last may stay shorter.
                val row = LinearLayout(activity).apply { weightSum = columns.toFloat() }
                view.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                    if (index > 0) topMargin = dp(3)
                })
            }
            val button = button(index, id)
            parts.add(button)
            (view.getChildAt(view.childCount - 1) as LinearLayout).addView(button.view)
        }
    }

    private fun button(index: Int, id: String): Button {
        val face = if (icons) View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
        } else SymbianUi.text(
            activity, toggles.label(id), if (columns >= 5) 10f else 11f,
            bold = true, gravity = Gravity.CENTER
        ).apply {
            // "Battery saver" takes two lines; then its neighbours reserve them too.
            setLines(if (ids.any { ' ' in toggles.label(it).trim() }) 2 else 1)
            setLineSpacing(0f, 1f)
            setPadding(0, 0, 0, 0)
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        val lamp = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(3)).apply { topMargin = dp(3) }
            visibility = if (toggles.isAction(id)) View.INVISIBLE else View.VISIBLE
        }
        val button = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(4), dp(2), dp(4))
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f).apply {
                leftMargin = dp(2); rightMargin = dp(2)
            }
            addView(face)
            addView(lamp)
            setOnClickListener { onPick(index) }
        }
        return Button(button, face, lamp)
    }

    /** Name and state of one button, for the bar at the bottom of the screen. */
    fun describe(index: Int): String? {
        val id = ids.getOrNull(index) ?: return null
        val name = toggles.label(id)
        return when {
            toggles.isAction(id) || id == SOUND -> name
            toggles.state(id) -> "$name: ON"
            else -> "$name: OFF"
        }
    }

    /** Redraws what changed; [selected] is the button under the cursor or -1. */
    fun refresh(selected: Int) {
        ids.forEachIndexed { i, id ->
            val on = toggles.state(id)
            val here = i == selected
            val part = parts[i]
            val name = toggles.label(id)
            (part.face as? TextView)?.let { if (it.text.toString() != name) it.text = name }
            // Only what changed is drawn again: this runs on every key press.
            val look = "$here/$on/$name"
            if (part.view.tag == look) return@forEachIndexed
            part.view.tag = look
            part.view.contentDescription = describe(i)
            SymbianUi.applyPanel(part.view, here)
            val palette = SymbianUi.sakura
            part.lamp.background = ColorDrawable(if (on) palette.petalDark else palette.off)
            if (icons) {
                val picture = if (id == SOUND) SoundControl.picture(activity)
                    else SakuraArt.TOGGLES.getValue(id)
                val color = when {
                    here -> SymbianUi.PANEL_FOCUSED_TEXT
                    on || toggles.isAction(id) -> SymbianUi.PANEL_TEXT
                    else -> SymbianUi.PANEL_TEXT_DIM
                }
                part.face.background = SakuraArt.icon(picture) { color }
            }
        }
    }

    private fun dp(value: Int): Int = SymbianUi.dp(activity, value)

    private companion object {
        const val SOUND = "dnd"
    }
}
