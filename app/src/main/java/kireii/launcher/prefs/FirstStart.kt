package kireii.launcher.prefs

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Telephony
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.system.CalendarStore
import kireii.launcher.system.Notes
import kireii.launcher.system.OutsideScreen
import kireii.launcher.system.OutsideTexts
import kireii.launcher.system.OwnEvents
import kireii.launcher.system.Todos
import java.util.Calendar

/** The look and the examples of a new installation. Nothing here runs a second time. */
object FirstStart {
    private const val STATE = "first_start"

    fun prepare(context: Context) {
        val app = context.applicationContext
        val state = app.getSharedPreferences(STATE, Context.MODE_PRIVATE)
        if (state.getBoolean("done", false)) return
        state.edit().putBoolean("done", true).commit()
        // An update of an older version, or lists that were here before.
        if (Prefs(app).seenVersion != 0 ||
            app.getSharedPreferences("settings", Context.MODE_PRIVATE).all.isNotEmpty() ||
            Notes.list(app).isNotEmpty() || Todos.list(app).isNotEmpty() ||
            OwnEvents.list(app).isNotEmpty()
        ) return
        look(Prefs(app))
        apps(app, Prefs(app))
        examples(app)
    }

    private fun look(prefs: Prefs) {
        prefs.themeStyle = Prefs.THEME_SAKURA_AUTO
        prefs.lightFrom = 8 * 60
        prefs.darkFrom = 21 * 60 + 30
        prefs.iconPack = "kireii:auto"
        prefs.seeThrough = 2
        prefs.columns = 4
        prefs.setHomeWidgets(Prefs.WIDGETS.map { it.first }.filter { it in WIDGETS })
        prefs.calendarView = Prefs.CALENDAR_MONTH
        prefs.setToggleShortcuts(listOf("wifi", "hotspot", "gps", "mic", "camera"))
        prefs.setNotificationToggles(
            listOf("bluetooth", "airplane", "data", "dnd", "rotation", "battery_saver", "open_apps")
        )
        prefs.openSound = "heart"
        prefs.closeSound = "heart"
        prefs.setSoundLevel(Prefs.SOUND_OPEN, 4)
        prefs.setSoundLevel(Prefs.SOUND_CLOSE, 4)
        prefs.setSoundLevel(Prefs.SOUND_NOTIFICATION, 3)
        prefs.setSoundLevel(Prefs.SOUND_REMINDER, 2)
        prefs.reminderSound = "n_petal"
        prefs.rightAction = "camera"
        prefs.outsideMode = OutsideScreen.FAVORITES
        // Saving a text ticks it too; the list below replaces that.
        OutsideTexts.save(prefs, "", "★☆", "☆★")
        prefs.outsideEmotes = setOf(
            "bear", "flower", "hearts", "joy", "love", "moonlight", "morning", "petals", "smile", "sparkles"
        )
    }

    private val WIDGETS = setOf("alarm", "calendar", "notes", "todo")

    /** Phone, messages and camera of this phone; and its keys, where they are known. */
    private fun apps(context: Context, prefs: Prefs) {
        val messages = try { Telephony.Sms.getDefaultSmsPackage(context) } catch (_: Exception) { null }
        prefs.setFavorites(
            listOfNotNull(
                start(context, first(context, Intent(Intent.ACTION_DIAL))),
                start(context, messages),
                start(context, first(context, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)))
            ).distinct()
        )
        if (!isKyoceraFlip(context)) return
        prefs.setKeyBinding(27, 254, "sound_mode")
        start(context, "com.android.email")?.let { prefs.setKeyBinding(133, 61, "app:$it") }
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        start(context, first(context, web))?.let { prefs.setKeyBinding(134, 62, "app:$it") }
    }

    /** Other phones, and Kyocera's phones without keys, use other codes. */
    private fun isKyoceraFlip(context: Context): Boolean {
        val model = Build.MODEL.uppercase()
        return Build.MANUFACTURER.equals("kyocera", ignoreCase = true) &&
            (model.startsWith("KY-42") || model.startsWith("KYF") ||
                context.resources.configuration.keyboard == Configuration.KEYBOARD_12KEY)
    }

    /** The app the phone uses for [intent], or the first one that can. */
    @Suppress("DEPRECATION")
    private fun first(context: Context, intent: Intent): String? = try {
        val pm = context.packageManager
        val all = pm.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }
        pm.resolveActivity(intent, 0)?.activityInfo?.packageName?.takeIf { it in all }
            ?: all.firstOrNull()
    } catch (_: Exception) {
        null
    }

    /** What the app menu opens for the app, written the way the settings keep it. */
    private fun start(context: Context, app: String?): String? = try {
        app?.let { context.packageManager.getLaunchIntentForPackage(it)?.component }
            ?.let { ComponentName(it.packageName, it.className).flattenToString() }
    } catch (_: Exception) {
        null
    }

    private fun examples(context: Context) {
        Notes.save(context, 0, L.s(R.string.f_note))
        Todos.save(context, 0, L.s(R.string.f_todo_1))
        Todos.save(context, 0, L.s(R.string.f_todo_2))
        val day = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, 3)
            set(Calendar.HOUR_OF_DAY, 14); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        OwnEvents.save(
            context, 0, L.s(R.string.f_event), day.timeInMillis, false,
            details = L.s(R.string.f_event_details)
        )
    }
}
