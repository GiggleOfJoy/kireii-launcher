package kireii.launcher.ui

import kireii.launcher.L
import kireii.launcher.R

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * Ponts de compatibilité Android 5.0 (API 21) et 5.1 (API 22).
 *
 * Le launcher reste compilé contre l'API 34 pour l'A207SH, mais aucun
 * appel apparu après l'API 21 ne doit être atteint sans garde de
 * version : sur un vieux Keitai, une méthode absente lève
 * NoSuchMethodError et tue l'écran, ce n'est pas une Exception.
 */
object Compat {

    val sdk: Int get() = Build.VERSION.SDK_INT

    /** Hides the phone's own status and navigation bars. */
    @Suppress("DEPRECATION")
    fun hideSystemBars(window: android.view.Window) {
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    /**
     * Keeps [content] above the keyboard and above the navigation bar, which
     * Android always brings back while a keyboard is open. "adjustResize"
     * alone does nothing in a full screen window.
     */
    fun keepAboveKeyboard(window: android.view.Window, content: android.view.View) {
        if (sdk >= 30) window.setDecorFitsSystemWindows(false)
        content.setOnApplyWindowInsetsListener { view, insets ->
            @Suppress("DEPRECATION")
            val bottom = if (sdk >= 30) {
                insets.getInsets(
                    android.view.WindowInsets.Type.ime() or
                        android.view.WindowInsets.Type.navigationBars()
                ).bottom
            } else {
                insets.systemWindowInsetBottom
            }
            if (view.paddingBottom != bottom) view.setPadding(0, 0, 0, bottom)
            insets
        }
    }

    /**
     * Permission accordée ? Avant Android 6 (API 23), les permissions
     * dangereuses sont accordées à l'installation : il n'y a ni
     * checkSelfPermission (API 23) ni dialogue à afficher.
     */
    fun hasPermission(context: Context, permission: String): Boolean {
        if (sdk < 23) return true
        return try {
            context.checkSelfPermission(permission) ==
                PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    /** Demande runtime si l'API existe, sinon ne fait rien. */
    fun requestPermission(activity: Activity, permission: String, code: Int) {
        if (sdk >= 23) {
            try {
                activity.requestPermissions(arrayOf(permission), code)
            } catch (_: Exception) {
            }
        }
    }

    fun shouldShowRationale(activity: Activity, permission: String): Boolean {
        if (sdk < 23) return false
        return try {
            activity.shouldShowRequestPermissionRationale(permission)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * getSystemService(Class) n'existe qu'à partir de l'API 23 : on
     * passe par le nom historique du service, présent depuis toujours.
     */
    inline fun <reified T> service(context: Context, name: String): T? =
        try {
            context.getSystemService(name) as? T
        } catch (_: Exception) {
            null
        }

    /**
     * Modification des réglages système (luminosité). canWrite() et
     * l'écran d'autorisation datent de l'API 23 ; avant, la permission
     * WRITE_SETTINGS déclarée au manifeste suffit.
     */
    fun canWriteSettings(context: Context): Boolean {
        if (sdk < 23) return true
        return try {
            Settings.System.canWrite(context)
        } catch (_: Exception) {
            false
        }
    }

    /** Ouvre l'autorisation d'écriture système si elle existe. */
    fun openWriteSettings(activity: Activity): Boolean {
        if (sdk < 23) return false
        return try {
            activity.startActivity(
                Intent(
                    "android.settings.action.MANAGE_WRITE_SETTINGS",
                    android.net.Uri.parse("package:" + activity.packageName)
                ).addFlags(
                    Intent.FLAG_ACTIVITY_NO_HISTORY or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Diagnostic appareil pour Réglages > À propos. */
    fun deviceDiagnostic(): String {
        val abis = try {
            @Suppress("DEPRECATION")
            Build.SUPPORTED_ABIS?.joinToString(", ") ?: ""
        } catch (_: Exception) {
            ""
        }
        return L.s(R.string.s_appareil) + Build.MANUFACTURER + " " + Build.MODEL +
            L.s(R.string.s_nandroid) + Build.VERSION.RELEASE +
            " (API " + Build.VERSION.SDK_INT + ")" +
            L.s(R.string.s_nabi) + abis.ifEmpty { "inconnue" }
    }
}
