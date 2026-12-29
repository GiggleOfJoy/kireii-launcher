package kireii.launcher.ui

import android.content.Intent
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.apps.AppRepository
import kireii.launcher.system.SystemScreens

/** One search for apps and Android's settings screens. */
class SearchActivity : KeypadListActivity() {

    private val repo by lazy { AppRepository(this) }
    private var found: List<Pair<String, Intent>> = emptyList()
    private var searching = false

    override val screenTitle: String get() = L.s(R.string.z_search)
    override val typingHint: String get() = L.s(R.string.b_search_app)

    override fun loadRows(): List<Row> {
        if (!searching) {
            // Reading the names of every settings screen takes a moment.
            searching = true
            Thread {
                val result = SystemScreens.discover(this)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        found = result
                        refresh(keepQuery = true)
                    }
                }
            }.start()
        }
        val note = L.s(R.string.z_setting)
        return repo.loadApps().map { app ->
            Row(
                app.label, icon = { repo.iconFor(app) },
                // "camera" also finds an app whose name is in Japanese.
                words = app.packageName.split('.').drop(1).joinToString(" ")
            ) {
                if (!repo.launch(app)) fail(app.label)
            }
        } + SystemScreens.known(this).filter { SystemScreens.exists(this, it) }.map { screen ->
            val title = L.s(screen.label)
            Row(title, note) { open(title, *screen.intents) }
        } + found.map { (title, intent) ->
            Row(title, note) { open(title, intent) }
        }
    }

    private fun open(title: String, vararg intents: Intent) {
        if (!SystemScreens.open(this, *intents)) fail(title)
    }

    private fun fail(title: String) = Toast.makeText(
        this, title + ": " + L.s(R.string.y_cannot_open), Toast.LENGTH_LONG
    ).show()

    // Opening an app or pressing Home leaves only the home screen behind.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        finish()
    }
}
