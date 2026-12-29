package kireii.launcher.system

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/** Settings screens only Kyocera phones have, such as the one for the keys 1 to 3. */
object PhoneScreens {
    /** Two screens of the same app; which one opens depends on the phone. */
    val CUSTOMIZE_KEYS = listOf(
        "jp.kyocera.customizekey/jp.kyocera.customizekey.afp.CustomizeKeyActivity",
        "jp.kyocera.customizekey/jp.kyocera.customizekey.CustomizeKeyActivity"
    )
    val KYOCERA_SETTINGS = listOf(
        "jp.kyocera.settings.nfp/jp.kyocera.settings.nfp.core.Settings\$MainSettingsActivity"
    )

    private fun intents(context: Context, names: List<String>): List<Intent> = names
        .map { Intent().setComponent(ComponentName.unflattenFromString(it)) }
        .filter {
            @Suppress("DEPRECATION")
            val info = context.packageManager.resolveActivity(it, 0)?.activityInfo
            info != null && info.exported
        }

    fun exists(context: Context, names: List<String>) = intents(context, names).isNotEmpty()

    /** Opens the first of [names] the phone allows; false when it allows none. */
    fun open(activity: Activity, names: List<String>): Boolean = intents(activity, names).any {
        try {
            activity.startActivity(it)
            true
        } catch (_: Exception) {
            false // Kept for the phone's own apps.
        }
    }
}
