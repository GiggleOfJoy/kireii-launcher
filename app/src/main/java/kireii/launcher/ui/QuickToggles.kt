package kireii.launcher.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.apps.ActionExecutor
import kireii.launcher.prefs.Prefs
import kireii.launcher.system.DeviceToggles
import kireii.launcher.system.SoundControl

/**
 * The quick options (Wi-Fi, hotspot, torch...): what they do and whether they
 * are on. Shared by the home screen and the notifications screen; [onChange]
 * runs when a button may have to be redrawn.
 */
class QuickToggles(
    private val activity: Activity,
    private val prefs: Prefs,
    private val onChange: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var hotspotCachedAt = -10000L
    private var hotspotCachedValue = false
    private var torchOn = false
    private var torchCallbackRegistered = false

    /** Opens a screen instead of switching something: has no on or off. */
    fun isAction(id: String) = id == "open_apps"

    /** The sound button is named after the current state. */
    fun label(id: String): String =
        if (id == "dnd") SoundControl.label(activity) else Prefs.toggleLabel(id)

    /** Never keep the camera open for the old torch in the background. */
    fun release() {
        if (legacyTorchCamera != null) toggleTorchLegacy(true)
    }

    fun onPermissionGranted(requestCode: Int) {
        if (requestCode == DeviceToggles.REQUEST_PHONE_FOR_MIC) {
            DeviceToggles.toggleMic(activity)
            onChange()
        }
        if (requestCode == 91) toggleBluetooth(state("bluetooth"))
    }

    /** État réel du raccourci quand Android permet de le lire. */
    fun state(id: String): Boolean = try {
        when (id) {
            "wifi" -> Compat.service<android.net.wifi.WifiManager>(
                activity.applicationContext, Context.WIFI_SERVICE
            )?.isWifiEnabled == true
            "bluetooth" ->
                android.bluetooth.BluetoothAdapter.getDefaultAdapter()?.isEnabled == true
            "airplane" -> android.provider.Settings.Global.getInt(
                activity.contentResolver,
                android.provider.Settings.Global.AIRPLANE_MODE_ON, 0
            ) == 1
            "data" -> dataEnabled()
            "hotspot" -> hotspotOn()
            "torch" -> torchOn
            "gps" -> android.provider.Settings.Secure.getInt(
                activity.contentResolver,
                android.provider.Settings.Secure.LOCATION_MODE,
                android.provider.Settings.Secure.LOCATION_MODE_OFF
            ) != android.provider.Settings.Secure.LOCATION_MODE_OFF
            "mic" -> DeviceToggles.micOn(activity)
            "camera" -> DeviceToggles.cameraOn(activity)
            "dnd" -> SoundControl.isLoud(activity)
            "rotation" -> android.provider.Settings.System.getInt(
                activity.contentResolver,
                android.provider.Settings.System.ACCELEROMETER_ROTATION, 0
            ) == 1
            "brightness" -> prefs.brightness >= 0
            "battery_saver" -> DeviceToggles.batterySaverOn(activity)
            else -> false
        }
    } catch (_: Exception) {
        false
    }

    /**
     * Point d'accès Wi-Fi actif ? L'API publique n'expose pas l'état :
     * on tente la méthode cachée du WifiManager, puis la présence d'une
     * interface réseau de partage active (ap0, swlan0…).
     */
    private fun hotspotOn(): Boolean {
        // Réflexion + énumération des interfaces réseau : trop cher
        // pour être refait à chaque touche de navigation (updateFocusUi
        // relit l'état de chaque raccourci). Cache de 5 s, invalidé à
        // l'activation d'un raccourci.
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (nowMs - hotspotCachedAt < 5000L) return hotspotCachedValue
        val value = hotspotOnUncached()
        hotspotCachedAt = nowMs
        hotspotCachedValue = value
        return value
    }

    private fun hotspotOnUncached(): Boolean {
        try {
            val wm = Compat.service<android.net.wifi.WifiManager>(
                activity.applicationContext, Context.WIFI_SERVICE
            )
            if (wm != null) {
                val method = wm.javaClass.getMethod("isWifiApEnabled")
                return method.invoke(wm) as? Boolean == true
            }
        } catch (_: Exception) {
            // Méthode cachée bloquée : repli sur les interfaces.
        }
        return try {
            val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
            var found = false
            while (!found && interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                val name = iface.name.lowercase(java.util.Locale.ROOT)
                if ((name.startsWith("ap") || name.startsWith("swlan") ||
                        name.contains("tether")) && iface.isUp
                ) found = true
            }
            found
        } catch (_: Exception) {
            false
        }
    }

    fun activate(id: String) {
        val on = state(id)
        when (id) {
            "wifi" -> {
                // Depuis Android 10, une application ne peut plus basculer
                // le Wi-Fi elle-même : Android impose son panneau système.
                // Panneau Wi-Fi système : Android 10+ seulement.
                // Avant, bascule directe possible (voir plus bas) ou
                // écran Wi-Fi des réglages.
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    try {
                        activity.startActivity(Intent("android.settings.panel.action.WIFI").addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS))
                    } catch (_: Exception) {
                        openSettings(android.provider.Settings.ACTION_WIFI_SETTINGS)
                    }
                } else {
                    toggleWifiLegacy(on)
                }
            }
            "bluetooth" -> toggleBluetooth(on)
            "airplane" ->
                openSettings(android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            "data" -> openSettings(android.provider.Settings.ACTION_DATA_ROAMING_SETTINGS)
            "hotspot" -> openHotspotSettings()
            "torch" -> toggleTorch(on)
            "gps" -> DeviceToggles.toggleLocation(activity)
            "mic" -> DeviceToggles.toggleMic(activity)
            "camera" -> DeviceToggles.toggleCamera(activity)
            "dnd" -> SoundControl.next(activity)
            "rotation" -> openSettings(android.provider.Settings.ACTION_DISPLAY_SETTINGS)
            "brightness" -> cycleBrightness()
            "battery_saver" -> DeviceToggles.toggleBatterySaver(activity)
            "open_apps" -> ActionExecutor.execute(activity, Prefs.ACTION_RECENT_APPS)
        }
        hotspotCachedAt = -10000L
        handler.postDelayed({ hotspotCachedAt = -10000L; onChange() }, 800)
    }

    /** Lampe torche : CameraManager (API 23+) ou ancienne Camera. */
    private fun toggleTorch(currentlyOn: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            toggleTorchModern(currentlyOn)
        } else {
            toggleTorchLegacy(currentlyOn)
        }
    }

    private fun toggleTorchModern(currentlyOn: Boolean) {
        try {
            val cm = Compat.service<android.hardware.camera2.CameraManager>(
                activity, Context.CAMERA_SERVICE
            )
            val cameraId = cm?.cameraIdList?.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(
                    android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE
                ) == true
            }
            if (cm == null || cameraId == null) {
                Toast.makeText(
                    activity, L.s(R.string.s_pas_de_flash_sur_cet_appareil), Toast.LENGTH_SHORT
                ).show()
                return
            }
            if (!torchCallbackRegistered) {
                torchCallbackRegistered = true
                registerTorchCallbackCompat(cm)
            }
            cm.setTorchMode(cameraId, !currentlyOn)
            torchOn = !currentlyOn
        } catch (_: Exception) {
            Toast.makeText(activity, L.s(R.string.s_torche_indisponible), Toast.LENGTH_SHORT).show()
        }
    }

    // TorchCallback date de l'API 23, comme setTorchMode : isolé ici
    // et appelé uniquement derrière le garde de toggleTorch().
    private fun registerTorchCallbackCompat(
        cm: android.hardware.camera2.CameraManager
    ) {
        cm.registerTorchCallback(
            object : android.hardware.camera2.CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, enabled: Boolean) {
                    if (torchOn == enabled) return
                    torchOn = enabled
                    handler.post { onChange() }
                }
            },
            handler
        )
    }

    // Android 5.0/5.1 : pas de setTorchMode, on garde l'ancienne
    // Camera ouverte avec le flash en mode torche, relâchée à
    // l'extinction. Permission CAMERA déclarée jusqu'à l'API 22.
    private var legacyTorchCamera: android.hardware.Camera? = null

    @Suppress("DEPRECATION")
    private fun toggleTorchLegacy(currentlyOn: Boolean) {
        try {
            if (currentlyOn) {
                legacyTorchCamera?.let { cam ->
                    try {
                        val params = cam.parameters
                        params.flashMode =
                            android.hardware.Camera.Parameters.FLASH_MODE_OFF
                        cam.parameters = params
                        cam.stopPreview()
                    } catch (_: Exception) {
                    }
                    cam.release()
                }
                legacyTorchCamera = null
                torchOn = false
                return
            }
            val cam = android.hardware.Camera.open()
            val params = cam.parameters
            val modes = params.supportedFlashModes
            if (modes == null || android.hardware.Camera.Parameters
                    .FLASH_MODE_TORCH !in modes
            ) {
                cam.release()
                Toast.makeText(
                    activity, L.s(R.string.s_pas_de_flash_sur_cet_appareil), Toast.LENGTH_SHORT
                ).show()
                return
            }
            params.flashMode =
                android.hardware.Camera.Parameters.FLASH_MODE_TORCH
            cam.parameters = params
            cam.startPreview()
            legacyTorchCamera = cam
            torchOn = true
        } catch (_: Exception) {
            try { legacyTorchCamera?.release() } catch (_: Exception) {}
            legacyTorchCamera = null
            torchOn = false
            Toast.makeText(activity, L.s(R.string.s_torche_indisponible), Toast.LENGTH_SHORT).show()
        }
    }

    /** Données mobiles actives, avec repli avant l'API 26. */
    private fun dataEnabled(): Boolean {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                Compat.service<android.telephony.TelephonyManager>(
                    activity, Context.TELEPHONY_SERVICE
                )?.isDataEnabled == true
            } else {
                // Réglage global historique, lu par les anciens Keitai.
                android.provider.Settings.Global.getInt(
                    activity.contentResolver, "mobile_data", 0
                ) == 1
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Bascule Wi-Fi directe, possible avant Android 10 avec la
     * permission CHANGE_WIFI_STATE. Repli sur l'écran système.
     */
    private fun toggleWifiLegacy(currentlyOn: Boolean) {
        val wm = Compat.service<android.net.wifi.WifiManager>(
            activity.applicationContext, Context.WIFI_SERVICE
        )
        val done = try {
            @Suppress("DEPRECATION")
            wm?.setWifiEnabled(!currentlyOn) == true
        } catch (_: Exception) {
            false
        }
        if (!done) openSettings(android.provider.Settings.ACTION_WIFI_SETTINGS)
    }

    /** Luminosité du launcher : cycle 25/50/75/100 % puis Auto. */
    private fun cycleBrightness() {
        val steps = intArrayOf(64, 128, 191, 255, -1)
        val current = prefs.brightness
        val next = when {
            current < 0 -> steps[0]
            current < 96 -> steps[1]
            current < 160 -> steps[2]
            current < 224 -> steps[3]
            else -> steps[4]
        }
        prefs.brightness = next
        SymbianUi.applyBrightness(activity, prefs)
        var systemApplied = false
        if (next >= 0 && Compat.canWriteSettings(activity)) {
            systemApplied = try {
                android.provider.Settings.System.putInt(
                    activity.contentResolver,
                    android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE,
                    android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                ) && android.provider.Settings.System.putInt(
                    activity.contentResolver,
                    android.provider.Settings.System.SCREEN_BRIGHTNESS, next
                )
            } catch (_: Exception) { false }
        }
        Toast.makeText(
            activity,
            when {
                next < 0 -> L.s(R.string.s_luminosite_auto)
                systemApplied -> L.s(R.string.s_luminosite, next * 100 / 255)
                else -> L.s(R.string.s_luminosite_du_launcher_seul, next * 100 / 255)
            },
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun toggleBluetooth(currentlyOn: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= 31 &&
            !Compat.hasPermission(
                activity, android.Manifest.permission.BLUETOOTH_CONNECT
            )
        ) {
            Compat.requestPermission(
                activity, android.Manifest.permission.BLUETOOTH_CONNECT, 91
            )
            return
        }
        try {
            val adapter = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
            if (adapter == null) {
                Toast.makeText(activity, L.s(R.string.s_pas_de_bluetooth_sur_cet_appareil), Toast.LENGTH_SHORT).show()
                return
            }
            @Suppress("DEPRECATION", "MissingPermission")
            val done = if (currentlyOn) adapter.disable() else adapter.enable()
            if (!done) openSettings(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
        } catch (_: Exception) {
            openSettings(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
        }
    }

    /**
     * Écran Partage de connexion / point d'accès.
     *
     * Bug A207SH : lancer l'action WIFI_AP_SETTINGS « réussissait »
     * mais les Réglages Sharp affichaient leur accueil général, donc
     * aucun repli ne se déclenchait. On ne lance donc plus une action
     * à l'aveugle : composants hotspot explicites vérifiés exportés,
     * découverte des activités exportées des Réglages constructeur,
     * actions résolues seulement si le composant parle bien de
     * tether/hotspot, puis SubSettings + fragment AOSP. Sans root,
     * Android réserve l'activation elle-même aux applications
     * système : ce bouton ouvre l'écran, le statut ON/OFF lu par
     * hotspotOn() est inchangé. Repli réseau puis général seulement
     * en dernier recours, avec diagnostic dans Réglages > À propos.
     */
    private fun openHotspotSettings() {
        val pm = activity.packageManager
        val rejected = mutableListOf<String>()
        val candidates = mutableListOf<Pair<String, Intent>>()
        val seen = mutableSetOf<String>()

        fun addCandidate(label: String, intent: Intent) {
            val key = intent.component?.flattenToString().orEmpty() +
                "|" + intent.getStringExtra(":settings:show_fragment").orEmpty()
            if (seen.add(key)) candidates.add(label to intent)
        }

        fun explicitIntent(packageName: String, className: String): Intent? {
            val component = android.content.ComponentName(packageName, className)
            val info = try {
                pm.getActivityInfo(component, 0)
            } catch (_: Exception) {
                null
            }
            if (info == null || !info.exported) return null
            return Intent(Intent.ACTION_MAIN).setComponent(component)
        }

        // 1. Composants AOSP connus, Android 5.1 à 10 et alias gardés
        //    pour compatibilité des raccourcis par les constructeurs.
        val knownClasses = listOf(
            "com.android.settings.Settings\$WifiTetherSettingsActivity",
            "com.android.settings.TetherSettings",
            "com.android.settings.Settings\$TetherSettingsActivity",
            "com.android.settings.Settings\$WifiApSettingsActivity",
            "com.android.settings.WifiApSettings",
            "com.android.settings.wifi.tether.WifiTetherSettings"
        )
        for (className in knownClasses) {
            explicitIntent("com.android.settings", className)?.let {
                addCandidate(L.s(R.string.s_composant, className), it)
            }
        }

        // 2. Découverte constructeur : activités exportées des Réglages
        //    dont le nom parle de partage. Couvre les renommages Sharp
        //    et autres sans deviner un package propriétaire.
        try {
            @Suppress("DEPRECATION")
            val activities = pm.getPackageInfo(
                "com.android.settings",
                android.content.pm.PackageManager.GET_ACTIVITIES
            ).activities.orEmpty()
            fun score(name: String): Int {
                val n = name.lowercase(java.util.Locale.ROOT)
                return when {
                    "wifitether" in n -> 0
                    "tether" in n -> 1
                    "hotspot" in n -> 2
                    "wifiap" in n -> 3
                    else -> 9
                }
            }
            activities
                .filter { it.exported && score(it.name) < 9 }
                .sortedBy { score(it.name) }
                .forEach { info ->
                    addCandidate(
                        L.s(R.string.s_decouverte, info.name),
                        Intent(Intent.ACTION_MAIN).setComponent(
                            android.content.ComponentName(info.packageName, info.name)
                        )
                    )
                }
        } catch (e: Exception) {
            rejected.add(L.s(R.string.s_decouverte_reglages, e.javaClass.simpleName))
        }

        // 3. Actions connues, seulement si la résolution tombe sur un
        //    composant hotspot. Une résolution vers l'accueil général
        //    des Réglages est rejetée et notée, pas lancée.
        val actions = listOf(
            "com.android.settings.WIFI_TETHER_SETTINGS",
            "android.settings.TETHER_SETTINGS",
            "android.settings.WIFI_AP_SETTINGS",
            "android.settings.WIFI_TETHER_SETTINGS",
            "com.android.settings.TETHER_SETTINGS"
        )
        for (action in actions) {
            val resolved = try {
                pm.resolveActivity(Intent(action), 0)?.activityInfo
            } catch (_: Exception) {
                null
            }
            if (resolved == null) {
                rejected.add(L.s(R.string.s_aucune_resolution, action))
                continue
            }
            val name = resolved.name.lowercase(java.util.Locale.ROOT)
            if ("tether" in name || "hotspot" in name || "wifiap" in name) {
                addCandidate(
                    "action $action → ${resolved.name}",
                    Intent(action).setComponent(
                        android.content.ComponentName(
                            resolved.packageName, resolved.name
                        )
                    )
                )
            } else {
                rejected.add(L.s(R.string.s_general_rejete, action, resolved.name))
            }
        }

        // 4. Conteneur SubSettings + fragment AOSP, si exporté.
        for (fragment in listOf(
            "com.android.settings.wifi.tether.WifiTetherSettings",
            "com.android.settings.TetherSettings"
        )) {
            for (host in listOf(
                "com.android.settings.SubSettings",
                "com.android.settings.Settings\$SubSettingsActivity"
            )) {
                explicitIntent("com.android.settings", host)?.let { intent ->
                    intent.putExtra(":settings:show_fragment", fragment)
                    addCandidate("SubSettings $fragment", intent)
                }
            }
        }

        for ((label, intent) in candidates) {
            try {
                activity.startActivity(
                    intent.addFlags(
                        Intent.FLAG_ACTIVITY_NO_HISTORY or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    )
                )
                prefs.hotspotRouteDiagnostic = L.s(R.string.s_ecran_hotspot_ouvert_via, label)
                return
            } catch (e: Exception) {
                rejected.add("$label: ${e.javaClass.simpleName}")
            }
        }

        // Dernier recours seulement : réglages réseau, puis généraux.
        // Le diagnostic dit pourquoi, pour trancher par une photo de
        // Réglages > À propos si un constructeur cache son écran.
        val detail = rejected.distinct().take(6).joinToString(" ; ")
            .ifEmpty { L.s(R.string.s_aucun_composant_hotspot_exporte_trouve) }
        for ((label, action) in listOf(
            L.s(R.string.s_reglages_reseau) to android.provider.Settings.ACTION_WIRELESS_SETTINGS,
            L.s(R.string.s_reglages_generaux) to android.provider.Settings.ACTION_SETTINGS
        )) {
            try {
                activity.startActivity(
                    Intent(action).addFlags(
                        Intent.FLAG_ACTIVITY_NO_HISTORY or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    )
                )
                prefs.hotspotRouteDiagnostic =
                    L.s(R.string.s_repli_ecran_hotspot_introuvable, label, detail)
                Toast.makeText(
                    activity,
                    L.s(R.string.s_ecran_partage_introuvable_repli, label) +
                        L.s(R.string.s_diagnostic_dans_reglages_s60_a_propos),
                    Toast.LENGTH_LONG
                ).show()
                return
            } catch (e: Exception) {
                rejected.add("$label: ${e.javaClass.simpleName}")
            }
        }
        prefs.hotspotRouteDiagnostic =
            L.s(R.string.s_aucun_ecran_de_reglages_ouvert) +
                rejected.distinct().take(6).joinToString(" ; ")
        Toast.makeText(activity, L.s(R.string.s_reglages_introuvables), Toast.LENGTH_SHORT).show()
    }

    private fun openSettings(action: String, vararg fallbacks: String) {
        for (candidate in listOf(action) + fallbacks +
            android.provider.Settings.ACTION_SETTINGS) {
            try {
                activity.startActivity(
                    Intent(candidate).addFlags(
                        Intent.FLAG_ACTIVITY_NO_HISTORY or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    )
                )
                return
            } catch (_: Exception) {
                // Écran suivant.
            }
        }
        Toast.makeText(activity, L.s(R.string.s_reglages_introuvables), Toast.LENGTH_SHORT).show()
    }
}
