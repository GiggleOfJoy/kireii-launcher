package kireii.launcher.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Telephony

/**
 * Contacts and Messages as the app itself. "Show contacts" and "write to"
 * requests open one contact or a new message on some phones, so the icon of
 * the app that answers them is started instead.
 */
object MainScreens {

    fun contacts(context: Context): Intent? {
        val request = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
        return category(context, Intent.CATEGORY_APP_CONTACTS)
            ?: icon(context, answering(context, request), "contact", "people")
    }

    fun messages(context: Context): Intent? {
        val sms = try { Telephony.Sms.getDefaultSmsPackage(context) } catch (_: Exception) { null }
            ?: answering(context, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
        return icon(context, sms, "messag", "conversation")
            ?: category(context, Intent.CATEGORY_APP_MESSAGING)
    }

    /** The app starts at its first screen, not where it was left. */
    fun fresh(component: ComponentName): Intent = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    /** Same for these two apps when they were chosen from the list of apps. */
    fun freshIfBasic(context: Context, component: String): Intent? {
        val chosen = ComponentName.unflattenFromString(component) ?: return null
        val basic = listOf(contacts(context), messages(context))
            .mapNotNull { it?.component?.packageName }
        return if (chosen.packageName in basic) fresh(chosen) else null
    }

    private fun category(context: Context, name: String): Intent? {
        val found = try {
            context.packageManager.resolveActivity(
                Intent(Intent.ACTION_MAIN).addCategory(name), 0
            )?.activityInfo
        } catch (_: Exception) {
            null
        }
        // "android" is the question which app to use, not an app.
        if (found == null || !found.exported || found.packageName == "android") return null
        return fresh(ComponentName(found.packageName, found.name))
    }

    private fun answering(context: Context, request: Intent): String? = try {
        context.packageManager.resolveActivity(request, 0)?.activityInfo?.packageName
            ?.takeIf { it != "android" }
    } catch (_: Exception) {
        null
    }

    /** Icon of a package; one package may hold both Phone and Contacts. */
    private fun icon(context: Context, packageName: String?, vararg hints: String): Intent? {
        if (packageName == null) return null
        val icons = try {
            context.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setPackage(packageName), 0
            ).mapNotNull { it.activityInfo }
        } catch (_: Exception) {
            emptyList()
        }
        val best = icons.firstOrNull { info ->
            hints.any { it in info.name.substringAfterLast('.').lowercase() }
        } ?: icons.firstOrNull() ?: return null
        return fresh(ComponentName(best.packageName, best.name))
    }
}
