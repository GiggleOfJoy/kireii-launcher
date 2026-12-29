package kireii.launcher.apps

import kireii.launcher.L
import kireii.launcher.R

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore
import android.widget.Toast
import kireii.launcher.music.MusicController
import kireii.launcher.prefs.Prefs
import kireii.launcher.ui.CalendarActivity
import kireii.launcher.ui.DrawerActivity
import kireii.launcher.ui.NotesActivity
import kireii.launcher.ui.NotificationsActivity
import kireii.launcher.ui.RecentAppsActivity
import kireii.launcher.ui.SearchActivity
import kireii.launcher.ui.SettingsActivity
import kireii.launcher.ui.SymbianUi
import kireii.launcher.ui.SystemScreensActivity
import kireii.launcher.ui.TodoActivity
import kireii.launcher.system.DeviceToggles
import kireii.launcher.system.HelperService
import kireii.launcher.system.SoundControl

/** Exécution des actions des touches programmables et des raccourcis système. */
object ActionExecutor {

    fun label(context: Context, action: String): String {
        if (action.startsWith(Prefs.ACTION_APP_PREFIX)) {
            val component = action.removePrefix(Prefs.ACTION_APP_PREFIX)
            return AppRepository(context).labelFor(component)
        }
        return Prefs.actionLabel(action)
    }

    fun execute(context: Context, action: String) {
        val ok = when {
            action == Prefs.ACTION_MENU -> start(context, Intent(context, DrawerActivity::class.java))
            action == Prefs.ACTION_SETTINGS -> start(context, Intent(context, SettingsActivity::class.java))
            action == Prefs.ACTION_NOTIFICATIONS -> start(context, Intent(context, NotificationsActivity::class.java))
            action == Prefs.ACTION_CONTACTS -> open(context, MainScreens.contacts(context)) || start(
                context,
                Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
            )
            action == Prefs.ACTION_PHONE -> start(context, Intent(Intent.ACTION_DIAL))
            action == Prefs.ACTION_MESSAGES -> open(context, MainScreens.messages(context)) || start(
                context,
                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
            )
            action == Prefs.ACTION_CAMERA -> start(
                context,
                Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            ) || start(context, Intent(MediaStore.ACTION_IMAGE_CAPTURE))
            action == Prefs.ACTION_MUSIC -> {
                val music = MusicController(context)
                music.refresh()
                music.openPlayer() || start(
                    context,
                    Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                ) || start(context, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC))
            }
            action == Prefs.ACTION_RECENT_APPS ->
                start(context, Intent(context, RecentAppsActivity::class.java))
            action == Prefs.ACTION_SEARCH ->
                start(context, Intent(context, SearchActivity::class.java))
            action == Prefs.ACTION_SYSTEM_SCREENS ->
                start(context, Intent(context, SystemScreensActivity::class.java))
            action == Prefs.ACTION_SYSTEM_RECENTS -> {
                if (!HelperService.openRecents()) {
                    Toast.makeText(
                        context, L.s(R.string.x_setup_needed), Toast.LENGTH_LONG
                    ).show()
                }
                true
            }
            action == Prefs.ACTION_LOCATION -> { DeviceToggles.toggleLocation(context); true }
            action == Prefs.ACTION_MIC -> { DeviceToggles.toggleMic(context); true }
            action == Prefs.ACTION_CAMERA_SWITCH -> { DeviceToggles.toggleCamera(context); true }
            action == Prefs.ACTION_BATTERY_SAVER -> {
                DeviceToggles.toggleBatterySaver(context); true
            }
            action == Prefs.ACTION_VOLUME_UP -> { SoundControl.step(context, true); true }
            action == Prefs.ACTION_VOLUME_DOWN -> { SoundControl.step(context, false); true }
            action == Prefs.ACTION_SOUND_MODE -> { SoundControl.next(context); true }
            action == Prefs.ACTION_NOTES ->
                start(context, Intent(context, NotesActivity::class.java))
            action == Prefs.ACTION_TODO ->
                start(context, Intent(context, TodoActivity::class.java))
            action == Prefs.ACTION_CALENDAR ->
                start(context, Intent(context, CalendarActivity::class.java))
            action.startsWith(Prefs.ACTION_APP_PREFIX) ->
                action.removePrefix(Prefs.ACTION_APP_PREFIX).let {
                    open(context, MainScreens.freshIfBasic(context, it)) ||
                        AppRepository(context).launchComponent(it)
                }
            else -> start(context, Intent(context, DrawerActivity::class.java))
        }
        if (!ok) {
            Toast.makeText(context, L.s(R.string.s_aucune_application_pour_cette_action), Toast.LENGTH_SHORT).show()
        }
    }

    private fun open(context: Context, intent: Intent?) = intent != null && start(context, intent)

    private fun start(context: Context, intent: Intent): Boolean = try {
        // Nos écrans restent dans la tâche de l'accueil ; les applications
        // externes partent dans leur propre tâche, sinon le Keitai affiche
        // « Another App is running. Display? » sur Home.
        val internal = intent.component?.packageName == context.packageName
        if (internal) {
            // Opened by a key from another app: the "go home" flag may still
            // be set and would close the screen at once.
            SymbianUi.closeInternalScreens = false
            // Réutiliser l'écran interne déjà ouvert au lieu d'en empiler
            // un second au-dessus de l'accueil.
            intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        if (!internal || context !is android.app.Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}
