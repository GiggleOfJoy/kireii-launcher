package kireii.launcher.system

import android.Manifest
import android.app.Activity
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.SensorPrivacyManager
import android.media.AudioManager
import android.provider.Settings
import android.telephony.TelephonyManager
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs
import kireii.launcher.ui.Compat
import kireii.launcher.ui.SymbianUi

/** Location, microphone and camera switches. "On" always means usable. */
object DeviceToggles {

    const val REQUEST_PHONE_FOR_MIC = 93

    private fun toast(context: Context, res: Int) =
        Toast.makeText(context, L.s(res), Toast.LENGTH_LONG).show()

    // ---- Location ----

    @Suppress("DEPRECATION")
    fun locationOn(context: Context): Boolean = try {
        Settings.Secure.getInt(
            context.contentResolver, Settings.Secure.LOCATION_MODE,
            Settings.Secure.LOCATION_MODE_OFF
        ) != Settings.Secure.LOCATION_MODE_OFF
    } catch (_: Exception) {
        false
    }

    /** Direct switch, possible once ADB granted WRITE_SECURE_SETTINGS. */
    @Suppress("DEPRECATION")
    fun toggleLocation(context: Context) {
        if (!HelperService.canWriteSecure(context)) {
            // Without the ADB grant only the system's own screen can switch it.
            if (SystemScreens.openLocation(context)) return
            if (context is Activity) showSetup(context)
            else toast(context, R.string.x_setup_needed)
            return
        }
        val target = !locationOn(context)
        try {
            Settings.Secure.putInt(
                context.contentResolver, Settings.Secure.LOCATION_MODE,
                if (target) Settings.Secure.LOCATION_MODE_HIGH_ACCURACY
                else Settings.Secure.LOCATION_MODE_OFF
            )
        } catch (_: Exception) {
        }
        toast(
            context,
            when {
                locationOn(context) != target -> R.string.x_not_possible
                target -> R.string.x_location_on
                else -> R.string.x_location_off
            }
        )
    }

    // ---- Microphone ----

    private fun audio(context: Context): AudioManager? =
        Compat.service(context.applicationContext, Context.AUDIO_SERVICE)

    fun micOn(context: Context): Boolean = audio(context)?.isMicrophoneMute != true

    /**
     * System-wide mute. Calls must never be affected, so the microphone is
     * released while a call is active (see [CallReceiver]); that needs the
     * phone permission, hence the check before muting.
     */
    fun toggleMic(context: Context) {
        val am = audio(context) ?: return
        val target = !micOn(context)
        if (!target && !Compat.hasPermission(context, Manifest.permission.READ_PHONE_STATE)) {
            toast(context, R.string.x_mic_needs_phone)
            if (context is Activity) {
                Compat.requestPermission(
                    context, Manifest.permission.READ_PHONE_STATE, REQUEST_PHONE_FOR_MIC
                )
            }
            return
        }
        if (!target && inCall(context)) {
            toast(context, R.string.x_mic_in_call)
            return
        }
        try { am.isMicrophoneMute = !target } catch (_: Exception) {}
        val done = micOn(context) == target
        if (done) Prefs(context).micOff = !target
        toast(
            context,
            when {
                !done -> R.string.x_not_possible
                target -> R.string.x_mic_on
                else -> R.string.x_mic_off
            }
        )
    }

    /** Android forgets the mute on reboot and it is lifted during calls. */
    fun restoreMic(context: Context) {
        if (!Prefs(context).micOff || !micOn(context) || inCall(context)) return
        if (!Compat.hasPermission(context, Manifest.permission.READ_PHONE_STATE)) return
        try { audio(context)?.isMicrophoneMute = true } catch (_: Exception) {}
    }

    fun releaseMicForCall(context: Context) {
        if (!Prefs(context).micOff) return
        try { audio(context)?.isMicrophoneMute = false } catch (_: Exception) {}
    }

    @Suppress("DEPRECATION", "MissingPermission")
    private fun inCall(context: Context): Boolean {
        val mode = audio(context)?.mode ?: AudioManager.MODE_NORMAL
        if (mode != AudioManager.MODE_NORMAL) return true
        return try {
            Compat.service<TelephonyManager>(context, Context.TELEPHONY_SERVICE)
                ?.callState != TelephonyManager.CALL_STATE_IDLE
        } catch (_: Exception) {
            false
        }
    }

    // ---- Battery saver ----

    fun batterySaverOn(context: Context): Boolean =
        Compat.service<android.os.PowerManager>(context, Context.POWER_SERVICE)
            ?.isPowerSaveMode == true

    private fun charging(context: Context): Boolean = try {
        (context.applicationContext.registerReceiver(
            null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    } catch (_: Exception) {
        false
    }

    /** Android follows this setting; writing it needs the same ADB grant as location. */
    fun toggleBatterySaver(context: Context) {
        val target = !batterySaverOn(context)
        if (target && charging(context)) {
            // Android refuses it while the phone is plugged in.
            toast(context, R.string.v_saver_charging)
            return
        }
        val done = HelperService.canWriteSecure(context) && try {
            Settings.Global.putInt(context.contentResolver, "low_power", if (target) 1 else 0)
        } catch (_: Exception) {
            false
        }
        if (done) {
            toast(context, if (target) R.string.v_saver_on else R.string.v_saver_off)
            return
        }
        try {
            context.startActivity(
                Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            toast(context, R.string.x_setup_needed)
        }
    }

    // ---- Camera ----

    private fun dpm(context: Context): DevicePolicyManager? =
        Compat.service(context, Context.DEVICE_POLICY_SERVICE)

    fun cameraAdmin(context: Context) = ComponentName(context, CameraAdmin::class.java)

    fun cameraControlAllowed(context: Context): Boolean =
        dpm(context)?.isAdminActive(cameraAdmin(context)) == true

    private fun isDeviceOwner(context: Context): Boolean =
        dpm(context)?.isDeviceOwnerApp(context.packageName) == true

    /** Android refuses plain admins, but not a device owner set over ADB. */
    fun refreshCameraSupport(context: Context) {
        val prefs = Prefs(context)
        if (prefs.cameraRefused.isNotEmpty() && isDeviceOwner(context)) prefs.cameraRefused = ""
        val system = prefs.cameraRefused.isNotEmpty() && hasSystemCameraSwitch(context)
        if (prefs.cameraSystemSwitch != system) prefs.cameraSystemSwitch = system
    }

    /** Whether Android's privacy screen has a camera switch on this phone. */
    private fun hasSystemCameraSwitch(context: Context): Boolean =
        android.os.Build.VERSION.SDK_INT >= 31 && try {
            context.getSystemService(SensorPrivacyManager::class.java)
                ?.supportsSensorToggle(SensorPrivacyManager.Sensors.CAMERA) == true &&
                SystemScreens.hasPrivacyControls(context)
        } catch (_: Exception) {
            false
        }

    fun cameraOn(context: Context): Boolean =
        if (Prefs(context).cameraSystemSwitch) systemCameraOn(context)
        else dpm(context)?.getCameraDisabled(null) != true

    /**
     * Android's own switch cannot be read directly by an app. While it is
     * off, every camera operation is restricted for every app, and that is
     * visible. The phone call one does not depend on a camera permission.
     */
    private fun systemCameraOn(context: Context): Boolean = try {
        android.os.Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(android.app.AppOpsManager::class.java)
                ?.unsafeCheckOpNoThrow(
                    "android:phone_call_camera", android.os.Process.myUid(), context.packageName
                ) != android.app.AppOpsManager.MODE_IGNORED
    } catch (_: Exception) {
        true
    }

    fun toggleCamera(context: Context) {
        if (Prefs(context).cameraSystemSwitch) {
            toast(
                context,
                if (SystemScreens.openPrivacyControls(context)) R.string.w_camera_choose
                else R.string.y_cannot_open
            )
            return
        }
        val target = !cameraOn(context)
        if (!context.packageManager.hasSystemFeature(FEATURE_ADMIN)) {
            refuseCamera(context, "no device_admin feature")
            return
        }
        if (cameraControlAllowed(context)) {
            setCamera(context, target)
            return
        }
        // The confirmation screen refuses to open as a new task, so it can
        // only be started from an activity.
        if (context !is Activity) {
            toast(context, R.string.x_camera_from_home)
            return
        }
        try {
            pendingCameraOff = true
            context.startActivity(
                Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, cameraAdmin(context))
                    .putExtra(
                        DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        L.s(R.string.x_camera_admin_why)
                    )
            )
        } catch (_: Exception) {
            pendingCameraOff = false
            SymbianUi.alert(context)
                .setTitle(L.s(R.string.toggle_camera))
                .setMessage(
                    L.s(R.string.x_camera_adb) + "\n\nadb shell dpm set-active-admin " +
                        cameraAdmin(context).flattenToString()
                )
                .setPositiveButton("OK", null)
                .show()
        }
    }

    fun setCamera(context: Context, on: Boolean) {
        // Android 10+ refuses this to apps that target API 29 or later,
        // which is why this build targets API 28.
        val error = try {
            dpm(context)?.setCameraDisabled(cameraAdmin(context), !on)
            "no effect"
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
        if (cameraOn(context) != on) {
            refuseCamera(context, error)
            return
        }
        Prefs(context).cameraRefused = ""
        toast(context, if (on) R.string.x_camera_on else R.string.x_camera_off)
    }

    private const val FEATURE_ADMIN = "android.software.device_admin"

    /** Remembers the reason, which also takes the switch off the home screen. */
    private fun refuseCamera(context: Context, reason: String) {
        Prefs(context).cameraRefused =
            "Android " + android.os.Build.VERSION.RELEASE + ": " + reason
        refreshCameraSupport(context)
        try { dpm(context)?.removeActiveAdmin(cameraAdmin(context)) } catch (_: Exception) {}
        if (context is Activity) showCameraRefused(context)
        else toast(context, R.string.z_camera_refused)
    }

    fun showCameraRefused(activity: Activity) {
        val systemSwitch = hasSystemCameraSwitch(activity)
        SymbianUi.alert(activity)
            .setTitle(L.s(R.string.x_camera_control))
            .setMessage(
                L.s(
                    if (systemSwitch) R.string.w_camera_system_switch
                    else R.string.z_camera_refused
                ) + if (systemSwitch) "" else "\n\n" + Prefs(activity).cameraRefused
            )
            .setPositiveButton(
                if (systemSwitch) L.s(R.string.w_open) else "OK"
            ) { _, _ ->
                if (systemSwitch && !SystemScreens.openPrivacyControls(activity)) {
                    toast(activity, R.string.y_cannot_open)
                }
            }
            .setNegativeButton(L.s(R.string.z_retry)) { _, _ ->
                Prefs(activity).cameraRefused = ""
                toggleCamera(activity)
            }
            .show()
    }

    /** Unblocks the camera and gives the right back (needed to uninstall). */
    fun releaseCameraControl(context: Context) {
        val admin = cameraAdmin(context)
        try { dpm(context)?.setCameraDisabled(admin, false) } catch (_: Exception) {}
        // Only when the app was made device owner over ADB, the one way left
        // to block the camera on newer Android 14 builds.
        @Suppress("DEPRECATION")
        try {
            if (isDeviceOwner(context)) {
                dpm(context)?.clearDeviceOwnerApp(context.packageName)
            }
        } catch (_: Exception) {
        }
        try { dpm(context)?.removeActiveAdmin(admin) } catch (_: Exception) {}
        toast(context, R.string.x_camera_released)
    }

    @Volatile var pendingCameraOff = false

    // ---- One-time setup ----

    fun setupCommand(context: Context): String =
        "adb shell pm grant " + context.packageName +
            " android.permission.WRITE_SECURE_SETTINGS"

    /** The switch for the helper, without Android's accessibility screen. */
    private fun showHelperChoice(activity: Activity) {
        val on = HelperService.isEnabled(activity)
        SymbianUi.alert(activity)
            .setTitle(L.s(R.string.x_helper_label))
            .setMessage(
                L.s(R.string.x_helper_description) + "\n\n" +
                    L.s(if (on) R.string.z_helper_is_on else R.string.z_helper_is_off)
            )
            .setPositiveButton(L.s(if (on) R.string.z_turn_off else R.string.z_turn_on)) { _, _ ->
                val written =
                    if (on) HelperService.disable(activity) else HelperService.enable(activity)
                Prefs(activity).helperWanted = written && !on
                if (!written) {
                    toast(activity, R.string.x_not_possible)
                } else if (on) {
                    toast(activity, R.string.z_helper_is_off)
                } else {
                    // Android starts the service by itself: check that it did.
                    val app = activity.applicationContext
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        when {
                            HelperService.instance != null ->
                                toast(app, R.string.x_setup_done)
                            android.os.Build.VERSION.SDK_INT >= 33 &&
                                !activity.isFinishing && !activity.isDestroyed ->
                                showHelperRestricted(activity)
                            else -> toast(app, R.string.z_helper_not_started)
                        }
                    }, 2500L)
                }
            }
            .setNegativeButton(L.s(R.string.s_annuler), null)
            .show()
    }

    /**
     * Android 13+ removes accessibility services of apps installed from a
     * file, unless their "restricted settings" were allowed.
     */
    private fun showHelperRestricted(activity: Activity) {
        SymbianUi.alert(activity)
            .setTitle(L.s(R.string.x_helper_label))
            .setMessage(
                L.s(R.string.w_helper_restricted) + "\n\nadb shell appops set " +
                    activity.packageName + " ACCESS_RESTRICTED_SETTINGS allow"
            )
            .setPositiveButton("OK", null)
            .show()
    }

    /** Offers the helper when allowed, otherwise explains the command. */
    fun showSetup(activity: Activity) {
        val granted = HelperService.canWriteSecure(activity)
        if (granted) {
            showHelperChoice(activity)
            return
        }
        SymbianUi.alert(activity)
            .setTitle(L.s(R.string.x_setup_title))
            .setMessage(L.s(R.string.x_setup_text) + "\n\n" + setupCommand(activity))
            .setPositiveButton(L.s(R.string.y_accessibility)) { _, _ ->
                if (!SystemScreens.openAccessibility(activity)) {
                    toast(activity, R.string.y_cannot_open)
                }
            }
            .setNegativeButton(L.s(R.string.s_annuler), null)
            .show()
    }
}

class CameraAdmin : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        if (DeviceToggles.pendingCameraOff) {
            DeviceToggles.pendingCameraOff = false
            DeviceToggles.setCamera(context, false)
        }
    }
}

/** Gives the microphone back for the duration of a phone call. */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
            TelephonyManager.EXTRA_STATE_IDLE -> {
                // Let the phone app finish restoring its own audio state.
                val result = goAsync()
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    DeviceToggles.restoreMic(context)
                    result.finish()
                }, 1500L)
            }
            TelephonyManager.EXTRA_STATE_RINGING,
            TelephonyManager.EXTRA_STATE_OFFHOOK -> DeviceToggles.releaseMicForCall(context)
        }
    }
}
