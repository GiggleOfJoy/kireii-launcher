package kireii.launcher

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import kireii.launcher.prefs.FirstStart
import kireii.launcher.system.FileCopies
import kireii.launcher.system.MagicSounds
import kireii.launcher.system.OutsideScreen
import kireii.launcher.system.Reminders
import kireii.launcher.ui.BackGate
import kireii.launcher.ui.Compat
import java.util.Locale

/**
 * Langue de l'interface : français, anglais ou japonais, choisie
 * dans les réglages ou suivant le système. Toutes les chaînes
 * vivent dans res/values (français), res/values-en (anglais) et
 * res/values-ja (japonais) ; [s] les lit dans la locale choisie,
 * sans redémarrage ni réinstallation.
 */
object L {
    private var appContext: Context? = null
    private var localized: Context? = null
    private var localizedFor: String? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** Préférence brute : "system", "fr", "en" ou "ja". */
    fun pref(): String {
        val ctx = appContext ?: return "system"
        return ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getString("language", "system") ?: "system"
    }

    fun setPref(value: String) {
        val ctx = appContext ?: return
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit().putString("language", value).apply()
        localized = null
        localizedFor = null
    }

    /** Locale effective : choix explicite, sinon système (fr/ja, sinon en). */
    fun locale(): Locale = when (pref()) {
        "fr" -> Locale.FRENCH
        "en" -> Locale.ENGLISH
        "ja" -> Locale.JAPANESE
        else -> when (Locale.getDefault().language) {
            "fr" -> Locale.FRENCH
            "ja" -> Locale.JAPANESE
            else -> Locale.ENGLISH
        }
    }

    private fun ctx(): Context? {
        val base = appContext ?: return null
        val key = locale().language
        localized?.let { if (localizedFor == key) return it }
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale())
        val wrapped = base.createConfigurationContext(config)
        localized = wrapped
        localizedFor = key
        return wrapped
    }

    fun s(resId: Int, vararg args: Any?): String {
        val c = ctx() ?: return ""
        return try {
            if (args.isEmpty()) c.getString(resId)
            else c.getString(resId, *args)
        } catch (_: Exception) {
            try {
                c.resources.getString(resId)
            } catch (_: Exception) {
                ""
            }
        }
    }
}

/** Point d'entrée : initialise la langue avant tout écran. */
class KireiiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        L.init(this)
        FirstStart.prepare(this)
        registerActivityLifecycleCallbacks(FullScreen)
        MagicSounds.listen(this)
        OutsideScreen.listen(this)
        Reminders.check(this)
        FileCopies.update(this)
    }

    /**
     * The phone's bars stay hidden on every screen of the launcher, not only
     * on the home screen, and are hidden again when a dialog brings them back.
     * Every screen also goes back only one step for one press of Back.
     */
    private object FullScreen : ActivityLifecycleCallbacks {
        @Suppress("DEPRECATION")
        override fun onActivityResumed(activity: Activity) {
            val window = activity.window
            Compat.hideSystemBars(window)
            window.decorView.setOnSystemUiVisibilityChangeListener { visibility ->
                if (visibility and View.SYSTEM_UI_FLAG_FULLSCREEN == 0) {
                    Compat.hideSystemBars(window)
                }
            }
        }

        override fun onActivityCreated(activity: Activity, state: Bundle?) =
            BackGate.guard(activity.window)
        override fun onActivityStarted(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivityStopped(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }
}
