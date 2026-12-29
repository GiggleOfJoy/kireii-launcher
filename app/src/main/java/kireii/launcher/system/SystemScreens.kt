package kireii.launcher.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import kireii.launcher.R

/**
 * Android's own settings screens. Simple phones hide the menu that leads to
 * them, but often keep the screens themselves, so they are opened directly.
 */
object SystemScreens {

    private const val AOSP = "com.android.settings"

    class Screen(val label: Int, vararg val intents: Intent)

    private fun aosp(name: String) = Intent().setComponent(ComponentName(AOSP, "$AOSP.$name"))

    /** For each screen: the ways to open it, best first. */
    fun known(context: Context): List<Screen> {
        val self = Uri.parse("package:" + context.packageName)
        return listOf(
            // The explicit name first: phones may answer the general action
            // with their own simplified menu.
            Screen(R.string.y_main, aosp("Settings"), Intent(Settings.ACTION_SETTINGS)),
            Screen(
                R.string.y_about, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS),
                aosp("Settings\$DeviceInfoSettingsActivity")
            ),
            Screen(
                R.string.y_developer,
                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                aosp("Settings\$DevelopmentSettingsActivity")
            ),
            Screen(
                R.string.y_location, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
                aosp("Settings\$LocationSettingsActivity")
            ),
            Screen(
                R.string.y_accessibility, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                aosp("Settings\$AccessibilitySettingsActivity")
            ),
            Screen(
                R.string.y_notification_access,
                Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"),
                aosp("Settings\$NotificationAccessSettingsActivity")
            ),
            Screen(
                R.string.y_apps, Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS),
                Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
                Intent(Settings.ACTION_APPLICATION_SETTINGS)
            ),
            Screen(
                R.string.y_this_app,
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self)
            ),
            Screen(
                R.string.y_unknown_sources,
                Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES"),
                Intent(Settings.ACTION_SECURITY_SETTINGS)
            ),
            Screen(
                R.string.y_default_apps,
                Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS")
            ),
            Screen(
                R.string.w_privacy_controls, Intent("android.settings.PRIVACY_CONTROLS"),
                aosp("Settings\$PrivacyControlsActivity")
            ),
            Screen(R.string.y_security, Intent(Settings.ACTION_SECURITY_SETTINGS)),
            Screen(R.string.y_network, Intent(Settings.ACTION_WIRELESS_SETTINGS)),
            Screen(R.string.y_battery, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)),
            Screen(R.string.y_display, Intent(Settings.ACTION_DISPLAY_SETTINGS)),
            Screen(R.string.y_sound, Intent(Settings.ACTION_SOUND_SETTINGS)),
            Screen(R.string.y_language, Intent(Settings.ACTION_LOCALE_SETTINGS)),
            Screen(R.string.y_date, Intent(Settings.ACTION_DATE_SETTINGS))
        )
    }

    fun exists(context: Context, screen: Screen): Boolean = screen.intents.any {
        try {
            it.resolveActivity(context.packageManager) != null
        } catch (_: Exception) {
            false
        }
    }

    fun open(context: Context, vararg intents: Intent): Boolean = intents.any {
        try {
            context.startActivity(Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            // Missing or protected screen: try the next way.
            false
        }
    }

    fun openLocation(context: Context): Boolean =
        known(context).first { it.label == R.string.y_location }
            .let { open(context, *it.intents) }

    fun openAccessibility(context: Context): Boolean =
        known(context).first { it.label == R.string.y_accessibility }
            .let { open(context, *it.intents) }

    /** Android's own camera and microphone switches (Android 12+). */
    fun hasPrivacyControls(context: Context): Boolean =
        exists(context, known(context).first { it.label == R.string.w_privacy_controls })

    fun openPrivacyControls(context: Context): Boolean =
        known(context).first { it.label == R.string.w_privacy_controls }
            .let { open(context, *it.intents) }

    /**
     * Every settings screen that other apps may open: from Android's settings
     * app, the app that answers the settings action, and any preinstalled app
     * with "settings" in its name (makers often ship their own).
     */
    fun discover(context: Context): List<Pair<String, Intent>> {
        val pm = context.packageManager
        val packages = linkedSetOf(AOSP)
        try {
            pm.queryIntentActivities(Intent(Settings.ACTION_SETTINGS), 0)
                .forEach { packages.add(it.activityInfo.packageName) }
            pm.getInstalledPackages(0).map { it.packageName }
                .filter { it.contains("setting", ignoreCase = true) }
                .forEach { packages.add(it) }
        } catch (_: Exception) {
        }
        packages.remove(context.packageName)
        return packages.flatMap { pkg ->
            val activities = try {
                pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES).activities
            } catch (_: Exception) {
                null
            } ?: emptyArray()
            activities.filter {
                it.exported && (it.permission == null ||
                    context.checkCallingOrSelfPermission(it.permission) ==
                    PackageManager.PERMISSION_GRANTED)
            }.map { info ->
                val short = info.name.substringAfterLast('.').substringAfterLast('$')
                val title = try { info.loadLabel(pm).toString() } catch (_: Exception) { "" }
                (if (title.isEmpty()) short else "$title ($short)") to
                    Intent().setComponent(ComponentName(info.packageName, info.name))
            }
        }.sortedBy { it.first.lowercase() }
    }
}
