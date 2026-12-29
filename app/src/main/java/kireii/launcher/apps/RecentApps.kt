package kireii.launcher.apps

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.SystemClock
import kireii.launcher.ui.Compat
import org.json.JSONObject

/**
 * Apps used since the phone started. Android no longer tells an app which
 * other apps are running, so the launcher remembers what was opened: from
 * its own screens, and from anywhere while the helper service is on.
 */
object RecentApps {
    private const val FILE = "s60_recent"
    private const val MAX = 20

    private fun sp(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private val launchable = mutableSetOf<String>()

    fun isLaunchable(context: Context, packageName: String): Boolean {
        if (packageName in launchable) return true
        val value = try {
            context.packageManager.getLaunchIntentForPackage(packageName) != null
        } catch (_: Exception) {
            false
        }
        if (value) launchable.add(packageName)
        return value
    }

    private fun load(context: Context): MutableMap<String, Long> {
        val bootAt = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val json = try {
            JSONObject(sp(context).getString("apps", "{}") ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
        val out = mutableMapOf<String, Long>()
        for (key in json.keys()) {
            val at = json.optLong(key)
            if (at >= bootAt) out[key] = at
        }
        return out
    }

    private fun save(context: Context, map: Map<String, Long>) {
        val json = JSONObject()
        map.entries.sortedByDescending { it.value }.take(MAX)
            .forEach { json.put(it.key, it.value) }
        sp(context).edit().putString("apps", json.toString()).apply()
    }

    fun touch(context: Context, packageName: String) {
        if (packageName == context.packageName) return
        save(context, load(context).apply { put(packageName, System.currentTimeMillis()) })
    }

    /** Force-stopped, for example on Android's app info screen. */
    private fun isStopped(context: Context, packageName: String): Boolean = try {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        info.flags and ApplicationInfo.FLAG_STOPPED != 0
    } catch (_: Exception) {
        false
    }

    /** Most recently used first, only apps that are installed and not stopped. */
    fun list(context: Context): List<AppEntry> {
        val apps = AppRepository(context).loadApps().groupBy { it.packageName }
        return load(context).entries.sortedByDescending { it.value }
            .filterNot { isStopped(context, it.key) }
            .mapNotNull { apps[it.key]?.firstOrNull() }
    }

    /**
     * Android 14 ignores killBackgroundProcesses for other apps. Only the
     * user can end an app there, with "Force stop" on its app info screen.
     */
    val canClose: Boolean get() = Build.VERSION.SDK_INT < 34

    fun forget(context: Context, packageName: String) =
        save(context, load(context).apply { remove(packageName) })

    /**
     * Ends the app's background processes. Android refuses this for apps
     * doing visible work (music, navigation, a call), and never lets a
     * normal app force-stop another one.
     */
    fun close(context: Context, packageName: String) {
        try {
            Compat.service<ActivityManager>(context, Context.ACTIVITY_SERVICE)
                ?.killBackgroundProcesses(packageName)
        } catch (_: Exception) {
        }
        forget(context, packageName)
    }
}
