package kireii.launcher.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs

/**
 * A page to read: the welcome, the news of each version or the setup from a
 * computer. Its text marks headings with "# ", commands with "$ " and links
 * with "> target|label".
 */
class PageActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var scroll: ScrollView
    private val keyRelease = KeyRelease(this)
    private var leaving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        SymbianUi.refreshTheme(this, prefs)
        val (title, text) = when (intent.getStringExtra(EXTRA_PAGE)) {
            NEWS -> R.string.e_news to R.string.e_text_news
            ADB -> R.string.e_adb to R.string.e_text_adb
            else -> R.string.e_welcome to R.string.e_text_welcome
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SymbianUi.screenBackground())
        }
        val titleBar = bar()
        titleBar.addView(SymbianUi.text(this, Cute.title(this, L.s(title), Cute.APPS), 16f, bold = true))
        SymbianUi.applyBar(titleBar)
        column.addView(titleBar)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(14))
        }
        if (title == R.string.e_welcome) body.addView(flowers(), margins(0))
        L.s(text).split("\n").filter { it.isNotBlank() }.forEach { line -> add(body, line.trim()) }
        if (title != R.string.e_adb) body.addView(flowers(), margins(14))
        scroll = ScrollView(this).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            SymbianUi.scrollbar(this)
            addView(body)
        }
        column.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val softBar = bar()
        softBar.addView(
            SymbianUi.text(this, L.s(R.string.w_open), 14f, bold = true)
                .apply { setOnClickListener { currentLink()?.performClick() } },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        softBar.addView(
            SymbianUi.text(this, L.s(R.string.s_retour), 14f, bold = true, gravity = Gravity.END)
                .apply { setOnClickListener { finish() } },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        SymbianUi.applyBar(softBar)
        column.addView(softBar)
        setContentView(column)
        scroll.requestFocus()
    }

    private fun flowers() = SymbianUi.text(
        this, Cute.drawable("❀ ⋆ ˚ ｡ ✿ ｡ ˚ ⋆ ❀ ⋆ ˚ ｡ ✿"), 17f, gravity = Gravity.CENTER
    )

    private fun margins(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    private fun add(body: LinearLayout, line: String) = when {
        line.startsWith("# ") ->
            body.addView(SymbianUi.text(this, line.drop(2), 16f, bold = true), margins(14))
        line.startsWith("$ ") -> body.addView(
            SymbianUi.text(this, line.drop(2), 12f).apply {
                typeface = Typeface.MONOSPACE
                setPadding(dp(8), dp(6), dp(8), dp(6))
                SymbianUi.applyPanel(this, false)
            }, margins(6)
        )
        line.startsWith("> ") -> body.addView(link(line.drop(2)), margins(8))
        else -> body.addView(
            SymbianUi.text(this, line, 14f).apply { setLineSpacing(dp(2).toFloat(), 1f) }, margins(6)
        )
    }

    private fun link(text: String): TextView {
        val (target, label) = text.split("|", limit = 2)
        return SymbianUi.text(this, "$label ›", 14f, bold = true).apply {
            setPadding(dp(10), dp(9), dp(10), dp(9))
            isFocusable = true
            isFocusableInTouchMode = true
            tag = target
            SymbianUi.applyPanel(this, false)
            setOnFocusChangeListener { view, focused -> SymbianUi.applyPanel(view, focused) }
            setOnClickListener { follow(target) }
        }
    }

    private fun follow(target: String) {
        leaving = true
        when (target) {
            "default" -> HomeRole.request(this) {}
            WELCOME, NEWS, ADB -> open(this, target)
            else -> startActivity(
                Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_GROUP, target)
            )
        }
    }

    private fun currentLink(): View? = currentFocus?.takeIf { it.tag is String }

    private fun bar() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = SymbianUi.barDrawable()
        setPadding(dp(8), dp(7), dp(8), dp(7))
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

    override fun onResume() {
        super.onResume()
        leaving = false
        if (SymbianUi.closeInternalScreens) finish() else SymbianUi.applyBrightness(this, prefs)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!leaving) {
            SymbianUi.closeInternalScreens = true
            finish()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Keys.record(event)
        Keys.canonical(event)?.let { return dispatchKeyEvent(it) }
        if (prefs.isRightSoftKey(event)) return keyRelease.handle(event) { finish() }
        if (prefs.isLeftSoftKey(event) || event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            event.keyCode == KeyEvent.KEYCODE_ENTER
        ) return keyRelease.handle(event) { currentLink()?.performClick() }
        return super.dispatchKeyEvent(event)
    }

    private fun dp(value: Int): Int = SymbianUi.dp(this, value)

    companion object {
        const val EXTRA_PAGE = "page"
        const val WELCOME = "welcome"
        const val NEWS = "news"
        const val ADB = "adb"

        fun open(activity: Activity, page: String) =
            activity.startActivity(Intent(activity, PageActivity::class.java).putExtra(EXTRA_PAGE, page))

        private fun version(context: Context): Int = try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else info.versionCode
        } catch (_: Exception) {
            0
        }

        /** The welcome at the very first start, the news after an update, each only once. */
        fun showNews(activity: Activity) {
            val prefs = Prefs(activity)
            val seen = prefs.seenVersion
            val now = version(activity)
            if (seen >= now) return
            prefs.seenVersion = now
            open(activity, if (seen == 0) WELCOME else NEWS)
        }
    }
}
