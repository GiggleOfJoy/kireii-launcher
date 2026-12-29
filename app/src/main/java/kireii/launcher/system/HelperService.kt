package kireii.launcher.system

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import kireii.launcher.apps.ActionExecutor
import kireii.launcher.apps.RecentApps
import kireii.launcher.prefs.Prefs
import kireii.launcher.ui.HomeActivity

/**
 * Accessibility service for phones that refuse notification access
 * (Android 8.1 Go ignores notification listeners entirely). It provides
 * three things: new notifications, keys that never reach an activity,
 * and which app is in front (for the open apps list).
 * It cannot read window content (canRetrieveWindowContent is false).
 */
class HelperService : AccessibilityService() {

    private lateinit var prefs: Prefs

    /** Keys whose DOWN was consumed: their UP must be consumed too. */
    private val consumed = mutableSetOf<Long>()
    private var frontPackage = ""

    override fun onServiceConnected() {
        prefs = Prefs(this)
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        stopRepeating()
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                // Toasts use the same event type, without a Notification.
                val notification = event.parcelableData as? Notification ?: return
                if (pkg != packageName) {
                    Notifs.add(this, pkg, notification)
                    Vibes.announced(this, notification)
                }
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg == packageName) {
                    frontPackage = pkg
                } else if (RecentApps.isLaunchable(this, pkg)) {
                    if (frontPackage != pkg) RecentApps.touch(this, pkg)
                    frontPackage = pkg
                    // The app is open: its notifications have been seen.
                    Notifs.removePackage(pkg)
                }
            }
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val id = (event.keyCode.toLong() shl 32) or event.scanCode.toLong()
        if (event.action == KeyEvent.ACTION_UP) {
            stopRepeating()
            return consumed.remove(id)
        }
        if (event.action != KeyEvent.ACTION_DOWN) return false

        learner?.let { learn ->
            if (Prefs.isReservedKey(event.keyCode)) return false
            if (event.repeatCount == 0) learn(event.keyCode, event.scanCode)
            consumed.add(id)
            return true
        }

        val action = prefs.keyAction(event) ?: return false
        val home = HomeActivity.resumed
        when {
            home != null -> {
                if (event.repeatCount == 0) {
                    if (Prefs.repeats(action)) run(home, action) else home.runKeyAction(action)
                }
            }
            Prefs.repeats(action) && frontPackage == packageName && !Prefs.isTypingKey(event) ->
                if (event.repeatCount == 0) run(this, action)
            // Other screens of the launcher handle their own keys.
            frontPackage == packageName -> return false
            prefs.keysEverywhere && !Prefs.isTypingKey(event) -> {
                if (event.repeatCount == 0) run(this, action)
            }
            else -> return false
        }
        consumed.add(id)
        return true
    }

    private val handler = Handler(Looper.getMainLooper())
    private var stepsLeft = 0

    /** Android repeats no key that a service took: volume steps repeat here. */
    private fun run(context: Context, action: String) {
        stopRepeating()
        ActionExecutor.execute(context, action)
        if (!Prefs.repeats(action)) return
        stepsLeft = MAX_STEPS
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (stepsLeft-- <= 0) return
                ActionExecutor.execute(context, action)
                handler.postDelayed(this, 150L)
            }
        }, 500L)
    }

    private fun stopRepeating() {
        stepsLeft = 0
        handler.removeCallbacksAndMessages(null)
    }

    companion object {
        /** In case the release of the key never arrives. */
        private const val MAX_STEPS = 20

        @Volatile var instance: HelperService? = null

        /** Set while the settings screen waits for a key to be pressed. */
        @Volatile var learner: ((Int, Int) -> Unit)? = null

        private fun component(context: Context) =
            ComponentName(context, HelperService::class.java)

        private fun enabledList(context: Context): List<String> =
            (Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: "").split(':').filter { it.isNotEmpty() }

        fun isEnabled(context: Context): Boolean = instance != null ||
            enabledList(context).any {
                ComponentName.unflattenFromString(it) == component(context)
            }

        fun canWriteSecure(context: Context): Boolean =
            context.checkCallingOrSelfPermission(
                Manifest.permission.WRITE_SECURE_SETTINGS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        /**
         * Turns the service on without the accessibility menu, which simple
         * phones often hide. Needs WRITE_SECURE_SETTINGS, granted by ADB.
         * Services that are already enabled stay enabled.
         */
        fun enable(context: Context): Boolean {
            if (!canWriteSecure(context)) return false
            return try {
                val others = enabledList(context).filter {
                    ComponentName.unflattenFromString(it) != component(context)
                }
                val value = (others + component(context).flattenToString())
                    .joinToString(":")
                Settings.Secure.putString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, value
                ) && Settings.Secure.putInt(
                    context.contentResolver,
                    Settings.Secure.ACCESSIBILITY_ENABLED, 1
                )
            } catch (_: Exception) {
                false
            }
        }

        /** Turns only this service off; others stay as they are. */
        fun disable(context: Context): Boolean {
            if (!canWriteSecure(context)) return false
            return try {
                val others = enabledList(context).filter {
                    ComponentName.unflattenFromString(it) != component(context)
                }
                Settings.Secure.putString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    others.joinToString(":")
                ) && (others.isNotEmpty() || Settings.Secure.putInt(
                    context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0
                ))
            } catch (_: Exception) {
                false
            }
        }

        fun openRecents(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_RECENTS) == true

    }
}
