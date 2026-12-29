package kireii.launcher.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.apps.AppEntry
import kireii.launcher.apps.AppRepository
import kireii.launcher.apps.RecentApps
import kireii.launcher.prefs.Prefs

/**
 * Open apps: OK switches to the app, the left soft key closes it, and the
 * last row closes everything. From Android 14 on, the left soft key opens
 * the app info screen (Force stop) and the last row only clears the list. Entirely usable with the keypad.
 */
class RecentAppsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var repo: AppRepository
    private lateinit var list: ListView
    private lateinit var emptyText: TextView
    private val adapter = Rows()
    private var apps: List<AppEntry> = emptyList()
    private var selectedPos = 0
    private var showingAppInfo = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        SymbianUi.refreshTheme(this, prefs)
        repo = AppRepository(this)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        if (SymbianUi.closeInternalScreens) {
            finish()
            return
        }
        showingAppInfo = false
        SymbianUi.applyBrightness(this, prefs)
        reload()
    }

    // Home key or another app opened: leave only the home screen behind.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Back from the app info screen returns to this list.
        if (showingAppInfo) return
        SymbianUi.closeInternalScreens = true
        finish()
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
        titleBar.addView(SymbianUi.text(this, L.s(R.string.x_open_apps), 16f, bold = true))
        SymbianUi.applyBar(titleBar)
        column.addView(titleBar)

        emptyText = SymbianUi.text(
            this, L.s(R.string.x_apps_none), 15f, gravity = Gravity.CENTER
        ).apply { setPadding(dp(16), dp(24), dp(16), dp(16)) }
        column.addView(emptyText)

        list = ListView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            divider = null
            selector = ColorDrawable(Color.TRANSPARENT)
            isFocusable = true
            isFocusableInTouchMode = true
            setOnItemClickListener { _, _, position, _ -> open(position) }
        }
        list.adapter = adapter
        column.addView(list)

        val softBar = bar()
        val close = SymbianUi.text(this, L.s(closeLabel), 14f, bold = true)
        val hint = SymbianUi.text(
            this, L.s(R.string.s_ok_ouvrir), 11f, SymbianUi.TEXT_DIM, gravity = Gravity.CENTER
        )
        val back = SymbianUi.text(
            this, L.s(R.string.s_retour), 14f, bold = true, gravity = Gravity.END
        )
        close.setOnClickListener { closeSelected() }
        back.setOnClickListener { finish() }
        softBar.addView(close, LinearLayout.LayoutParams(0, -2, 1f))
        softBar.addView(hint, LinearLayout.LayoutParams(0, -2, 1f))
        softBar.addView(back, LinearLayout.LayoutParams(0, -2, 1f))
        SymbianUi.applyBar(softBar)
        column.addView(softBar)
        setContentView(column)
    }

    private val closeLabel
        get() = if (RecentApps.canClose) R.string.x_apps_close else R.string.w_apps_stop

    private fun openAppInfo(app: AppEntry) {
        showingAppInfo = true
        val message = try {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", app.packageName, null)
                )
            )
            R.string.w_apps_choose_stop
        } catch (_: Exception) {
            showingAppInfo = false
            R.string.w_apps_no_info
        }
        Toast.makeText(this, L.s(message), Toast.LENGTH_LONG).show()
    }

    private fun reload() {
        apps = RecentApps.list(this)
        selectedPos = selectedPos.coerceIn(0, (adapter.count - 1).coerceAtLeast(0))
        emptyText.visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
        list.post {
            list.requestFocus()
            if (adapter.count > 0) SymbianUi.moveSelection(list, selectedPos)
        }
    }

    private fun open(position: Int) {
        val app = apps.getOrNull(position)
        when {
            app != null -> repo.launch(app)
            apps.isNotEmpty() -> closeAll()
        }
    }

    private fun closeSelected() {
        val app = apps.getOrNull(selectedPos)
        if (app == null) {
            if (apps.isNotEmpty()) closeAll()
            return
        }
        if (!RecentApps.canClose) {
            openAppInfo(app)
            return
        }
        RecentApps.close(this, app.packageName)
        Toast.makeText(this, L.s(R.string.x_apps_closed, app.label), Toast.LENGTH_SHORT).show()
        reload()
    }

    private fun closeAll() {
        apps.forEach {
            if (RecentApps.canClose) RecentApps.close(this, it.packageName)
            else RecentApps.forget(this, it.packageName)
        }
        reload()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Keys.record(event)
        Keys.canonical(event)?.let { return dispatchKeyEvent(it) }
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val up = event.keyCode == KeyEvent.KEYCODE_DPAD_UP
        if (up || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (adapter.count > 0) {
                selectedPos = SymbianUi.nextRow(selectedPos, if (up) -1 else 1, adapter.count, event)
                adapter.notifyDataSetChanged()
                SymbianUi.moveSelection(list, selectedPos)
            }
            return true
        }
        if (event.repeatCount > 0) return true
        when {
            prefs.isLeftSoftKey(event) || event.keyCode == KeyEvent.KEYCODE_MENU ||
                event.keyCode == KeyEvent.KEYCODE_DEL -> closeSelected()
            prefs.isRightSoftKey(event) -> finish()
            event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                event.keyCode == KeyEvent.KEYCODE_ENTER ||
                event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER -> open(selectedPos)
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    private inner class Rows : BaseAdapter() {
        // One extra row at the end: close all.
        override fun getCount(): Int = if (apps.isEmpty()) 0 else apps.size + 1
        override fun getItem(position: Int): Any? = apps.getOrNull(position)
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = (convertView as? LinearLayout) ?: LinearLayout(this@RecentAppsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(5), dp(8), dp(5))
                addView(ImageView(this@RecentAppsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                })
                addView(SymbianUi.text(this@RecentAppsActivity, "", 15f).apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(10) }
                    maxLines = 1
                })
            }
            val app = apps.getOrNull(position)
            (row.getChildAt(0) as ImageView).setImageDrawable(app?.let { repo.iconFor(it) })
            (row.getChildAt(1) as TextView).text = app?.label ?: L.s(
                if (RecentApps.canClose) R.string.x_apps_close_all else R.string.w_apps_clear
            )
            SymbianUi.highlightRow(row, position == selectedPos)
            return row
        }
    }

    private fun dp(value: Int): Int = SymbianUi.dp(this, value)
}
