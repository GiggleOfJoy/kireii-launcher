package kireii.launcher.ui

import android.content.Intent
import android.os.Build
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.system.SystemScreens

/**
 * Opens Android's settings screens, also those the phone hides. The first
 * rows are the useful ones; the last row lists everything that was found.
 * It stays open behind the screen it launched: Back returns to the list.
 */
class SystemScreensActivity : KeypadListActivity() {

    private var showingAll = false
    private val everything by lazy { SystemScreens.discover(this) }

    /** Titles that the phone refused to open since this list was opened. */
    private val refused = mutableSetOf<String>()

    override val screenTitle: String get() = L.s(R.string.y_title)

    override fun loadRows(): List<Row> {
        if (showingAll) {
            return everything.map { (title, intent) ->
                Row(title, noteFor(title, true)) { launch(title, intent) }
            }
        }
        return SystemScreens.known(this).map { screen ->
            val title = L.s(screen.label)
            val about = screen.label == R.string.y_about
            Row(
                title,
                noteFor(title, SystemScreens.exists(this, screen))
                    .ifEmpty { if (about) "Android " + Build.VERSION.RELEASE else "" }
            ) { launch(title, *screen.intents) }
        } + Row(L.s(R.string.y_all), always = true) {
            if (everything.isEmpty()) {
                Toast.makeText(this, L.s(R.string.z_no_match), Toast.LENGTH_LONG).show()
            } else {
                showingAll = true
                refresh()
            }
        }
    }

    private fun noteFor(title: String, exists: Boolean): String = when {
        title in refused -> L.s(R.string.z_blocked)
        !exists -> L.s(R.string.y_missing)
        else -> ""
    }

    private fun launch(title: String, vararg intents: Intent) {
        if (SystemScreens.open(this, *intents)) return
        refused.add(title)
        Toast.makeText(
            this, title + ": " + L.s(R.string.y_cannot_open), Toast.LENGTH_LONG
        ).show()
    }

    override fun goBack() {
        if (showingAll) {
            showingAll = false
            refresh()
        } else {
            finish()
        }
    }
}
