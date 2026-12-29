package kireii.launcher.prefs

import kireii.launcher.L
import kireii.launcher.R

import android.content.Context
import android.content.SharedPreferences
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject

/** Tous les réglages persistants du launcher (SharedPreferences, léger et fiable). */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Langue de l'interface : "system", "fr", "en" ou "ja". */
    var language: String
        get() = sp.getString("language", "system") ?: "system"
        set(v) = kireii.launcher.L.setPref(v)

    var clock24: Boolean
        get() = sp.getBoolean("clock24", true)
        set(v) = sp.edit().putBoolean("clock24", v).apply()

    /** Horloge analogique sur l'accueil ; digitale (historique) par défaut. */
    var clockAnalog: Boolean
        get() = sp.getBoolean("clockAnalog", false)
        set(v) = sp.edit().putBoolean("clockAnalog", v).apply()

    var showDate: Boolean
        get() = sp.getBoolean("showDate", true)
        set(v) = sp.edit().putBoolean("showDate", v).apply()



    /**
     * Permission READ_PHONE_STATE déjà demandée (type de réseau 4G/3G).
     * Nouvelle clé en 1.7.31 : l'ancienne était posée avant la réponse
     * de l'utilisateur, un dialogue manqué ou refusé bloquait donc le
     * signe 4G définitivement. On redemande une fois proprement.
     */
    var phonePermissionAsked: Boolean
        get() = sp.getBoolean("phonePermissionAskedV2", false)
        set(v) = sp.edit().putBoolean("phonePermissionAskedV2", v).apply()

    /**
     * Dernière route utilisée par le bouton Partage de connexion :
     * composant hotspot ouvert, ou repli réseau/général avec les
     * candidats rejetés. Affiché dans Réglages > À propos pour
     * diagnostiquer les Réglages constructeur sans ADB.
     */
    var hotspotRouteDiagnostic: String
        get() = sp.getString("hotspotRouteDiagnostic", "") ?: ""
        set(v) = sp.edit().putString("hotspotRouteDiagnostic", v).apply()

    /** Luminosité du launcher 10-255, -1 = suivre le système. */
    var brightness: Int
        get() = sp.getInt("brightness", -1).let {
            if (it < 0) -1 else it.coerceIn(10, 255)
        }
        set(v) = sp.edit()
            .putInt("brightness", if (v < 0) -1 else v.coerceIn(10, 255)).apply()

    /** One of the THEME_ values. Older versions had themes 0 to 4, now gone. */
    var themeStyle: Int
        get() = sp.getInt("themeStyle", THEME_SAKURA_AUTO)
            .let { if (it in THEME_SAKURA_DAY..THEME_SAKURA_AUTO) it else THEME_SAKURA_AUTO }
        set(v) = sp.edit().putInt("themeStyle", v).apply()

    /** Minutes after midnight when "Sakura (day and night)" turns light and dark. */
    var lightFrom: Int
        get() = sp.getInt("lightFrom", 7 * 60).coerceIn(0, 24 * 60 - 1)
        set(v) = sp.edit().putInt("lightFrom", v).apply()

    var darkFrom: Int
        get() = sp.getInt("darkFrom", 19 * 60).coerceIn(0, 24 * 60 - 1)
        set(v) = sp.edit().putInt("darkFrom", v).apply()

    var showToggles: Boolean
        get() = sp.getBoolean("showToggles", true)
        set(v) = sp.edit().putBoolean("showToggles", v).apply()

    /** Quick options and widgets at the bottom instead of below the favourites. */
    var togglesAtBottom: Boolean
        get() = sp.getBoolean("togglesAboveMusic", false)
        set(v) = sp.edit().putBoolean("togglesAboveMusic", v).apply()

    /** Quick options as pictures instead of names. */
    var toggleIcons: Boolean
        get() = sp.getBoolean("toggleIcons", true)
        set(v) = sp.edit().putBoolean("toggleIcons", v).apply()

    /** Favourites as icons instead of names. */
    var appNames: Boolean
        get() = sp.getBoolean("appNames", true)
        set(v) = sp.edit().putBoolean("appNames", v).apply()

    var favoriteIcons: Boolean
        get() = sp.getBoolean("favoriteIcons", true)
        set(v) = sp.edit().putBoolean("favoriteIcons", v).apply()

    /** Copies of notes, to-dos and calendar entries in a folder of the phone. */
    var keepFiles: Boolean
        get() = sp.getBoolean("keepFiles", true)
        set(v) = sp.edit().putBoolean("keepFiles", v).apply()

    /** Locks the copies when it is not empty; needed again for every change. */
    var filesPassword: String
        get() = sp.getString("filesPassword", "").orEmpty()
        set(v) = sp.edit().putString("filesPassword", v).apply()

    var filesAsked: Boolean
        get() = sp.getBoolean("filesAsked", false)
        set(v) = sp.edit().putBoolean("filesAsked", v).apply()

    /**
     * Boutons de raccourcis affichés sur l'accueil, dans l'ordre du
     * catalogue. Par défaut les quatre historiques, pour ne rien changer
     * après une mise à jour. Liste vide = rangée masquée.
     */
    private var toggleShortcutsCache: Pair<String?, List<String>>? = null

    fun toggleShortcuts(): List<String> {
        // Relu à chaque retour accueil et chaque navigation de zone :
        // cache invalidé dès que la valeur brute change.
        val raw = sp.getString("toggleShortcuts", null)
        toggleShortcutsCache?.let { if (it.first == raw) return usable(it.second) }
        val result = if (raw == null) {
            DEFAULT_TOGGLES
        } else {
            val chosen = raw.split(',').map { it.trim() }.toSet()
            TOGGLE_CATALOG.map { it.first }.filter { it in chosen }
                .take(MAX_TOGGLES)
        }
        toggleShortcutsCache = raw to result
        return usable(result)
    }

    /** Quick options of the notifications screen, chosen separately. */
    fun notificationToggles(): List<String> {
        val chosen = sp.getString("notificationToggles", null)?.split(',')
            ?: DEFAULT_NOTIFICATION_TOGGLES
        return usable(TOGGLE_CATALOG.map { it.first }.filter { it in chosen }.take(MAX_TOGGLES))
    }

    fun setNotificationToggles(list: List<String>) =
        sp.edit().putString("notificationToggles", list.joinToString(",")).apply()

    /** Widgets below the favourites, in catalogue order. */
    fun homeWidgets(): List<String> {
        val chosen = sp.getString("homeWidgets", null)?.split(',') ?: listOf(WIDGET_ALARM, WIDGET_TODO)
        return WIDGETS.map { it.first }.filter { it in chosen }
    }

    fun setHomeWidgets(list: List<String>) =
        sp.edit().putString("homeWidgets", list.joinToString(",")).apply()

    /** Heart, star and flower signs next to titles. */
    var accents: Boolean
        get() = sp.getBoolean("accents", true)
        set(v) = sp.edit().putBoolean("accents", v).apply()

    /** How much of the wallpaper shows through buttons, 0 (little) to 2 (a lot). */
    var seeThrough: Int
        get() = sp.getInt("seeThrough", 1).coerceIn(0, 2)
        set(v) = sp.edit().putInt("seeThrough", v).apply()

    /** What drifts over the wallpaper of the home screen. */
    var motion: String
        get() = sp.getString("motion", MOTION_PETALS) ?: MOTION_PETALS
        set(v) = sp.edit().putString("motion", v).apply()

    var openSound: String
        get() = sp.getString("openSound", "off") ?: "off"
        set(v) = sp.edit().putString("openSound", v).apply()

    /** Loudness of both chimes, 0 (very soft) to 4 (as loud as the phone's volume). */
    /** Loudness of one sound, 1 to 10. Up to V1.5 two of them shared five steps. */
    fun soundLevel(sound: String): Int = sp.getInt(
        "level_$sound", when (sound) {
            SOUND_OPEN, SOUND_CLOSE -> sp.getInt("chimeLoudness", 3) * 2 + 2
            SOUND_NOTIFICATION, SOUND_RINGTONE -> 8
            else -> 10
        }
    ).coerceIn(1, 10)

    fun setSoundLevel(sound: String, level: Int) =
        sp.edit().putInt("level_$sound", level.coerceIn(1, 10)).apply()

    var closeSound: String
        get() = sp.getString("closeSound", "off") ?: "off"
        set(v) = sp.edit().putString("closeSound", v).apply()

    /** Whether the card on the outside screen shows, and which emotes it takes. */
    var outsideMode: String
        get() = sp.getString("outsideMode", "time") ?: "time"
        set(v) = sp.edit().putString("outsideMode", v).apply()

    /** Big time with the emote around it, or a small card with one line of text. */
    var outsideBig: Boolean
        get() = sp.getBoolean("outsideBig", true)
        set(v) = sp.edit().putBoolean("outsideBig", v).apply()

    /** Own text beside the time. */
    var outsideLeft: String
        get() = sp.getString("outsideLeft", "") ?: ""
        set(v) = sp.edit().putString("outsideLeft", v).apply()

    var outsideRight: String
        get() = sp.getString("outsideRight", "") ?: ""
        set(v) = sp.edit().putString("outsideRight", v).apply()

    /** The user's own cards, see OutsideTexts; null before V1.5. */
    var outsideTexts: String?
        get() = sp.getString("outsideTexts", null)
        set(v) = sp.edit().putString("outsideTexts", v).apply()

    /** Sound of the calendar's reminders. */
    var reminderSound: String
        get() = sp.getString("reminderSound", "n_petal") ?: "n_petal"
        set(v) = sp.edit().putString("reminderSound", v).apply()

    /** The chimes also play while the phone is set to vibrate. */
    var chimeOnVibrate: Boolean
        get() = sp.getBoolean("chimeOnVibrate", true)
        set(v) = sp.edit().putBoolean("chimeOnVibrate", v).apply()

    /** A vibration of [kireii.launcher.system.Vibes] for one kind of event and mode. */
    fun vibe(kind: String, loud: Boolean): String {
        val usual = when {
            kind == "flip" -> "off"
            loud -> "tick"
            kind == "remind" -> "heart"
            else -> "taps"
        }
        return sp.getString("vibe_${kind}_$loud", usual) ?: usual
    }

    fun setVibe(kind: String, loud: Boolean, id: String) =
        sp.edit().putString("vibe_${kind}_$loud", id).apply()

    /** The launcher is to vibrate for notifications instead of the phone. */
    var vibeWanted: Boolean
        get() = sp.getBoolean("vibeWanted", false)
        set(v) = sp.edit().putBoolean("vibeWanted", v).apply()

    var ringtone: String
        get() = sp.getString("ringtone", "phone") ?: "phone"
        set(v) = sp.edit().putString("ringtone", v).apply()

    /** Version whose news were shown; 0 before the first start. */
    var seenVersion: Int
        get() = sp.getInt("seenVersion", 0)
        set(v) = sp.edit().putInt("seenVersion", v).apply()

    var notificationSound: String
        get() = sp.getString("notificationSound", "phone") ?: "phone"
        set(v) = sp.edit().putString("notificationSound", v).apply()

    /** Ids of the favourite emotes. */
    var outsideEmotes: Set<String>
        get() = sp.getStringSet("outsideEmotes", null)?.toSet() ?: setOf("petals", "love", "flower", "cat")
        set(v) = sp.edit().putStringSet("outsideEmotes", v).apply()

    /** What the Back key does on the home screen. */
    var backKey: String
        get() = sp.getString("backKey", BACK_AUTO) ?: BACK_AUTO
        set(v) = sp.edit().putString("backKey", v).apply()

    /** What the calendar widget shows. */
    var calendarView: String
        get() = sp.getString("calendarView", CALENDAR_WEEK) ?: CALENDAR_WEEK
        set(v) = sp.edit().putString("calendarView", v).apply()

    var calendarAsked: Boolean
        get() = sp.getBoolean("calendarAsked", false)
        set(v) = sp.edit().putBoolean("calendarAsked", v).apply()

    /** No switch on the home screen for something the phone refuses. */
    private fun usable(ids: List<String>) =
        if (cameraRefused.isEmpty() || cameraSystemSwitch) ids else ids - "camera"

    /** The camera button opens Android's own camera switch instead. */
    var cameraSystemSwitch: Boolean
        get() = sp.getBoolean("cameraSystemSwitch", false)
        set(v) = sp.edit().putBoolean("cameraSystemSwitch", v).apply()

    /** Why the phone refused to switch the camera off; empty = not refused. */
    var cameraRefused: String
        get() = sp.getString("cameraRefused", "") ?: ""
        set(v) = sp.edit().putString("cameraRefused", v).apply()

    fun setToggleShortcuts(list: List<String>) {
        val valid = TOGGLE_CATALOG.map { it.first }
            .filter { it in list.toSet() }.take(MAX_TOGGLES)
        sp.edit().putString("toggleShortcuts", valid.joinToString(","))
            .putBoolean("showToggles", valid.isNotEmpty()).apply()
    }

    var showWeather: Boolean
        get() = sp.getBoolean("showWeather", true)
        set(v) = sp.edit().putBoolean("showWeather", v).apply()

    var weatherCity: String
        get() = sp.getString("weatherCity", "") ?: ""
        set(v) = sp.edit().putString("weatherCity", v).apply()

    /**
     * Nom de ville affichable : « Ma position » / « My location » a pu
     * être stocké dans l'autre langue, on le réaffiche dans la langue
     * courante sans toucher à la valeur persistée.
     */
    fun weatherCityDisplay(): String =
        if (weatherCity == "Ma position" || weatherCity == "My location")
            kireii.launcher.L.s(kireii.launcher.R.string.s_ma_position)
        else weatherCity

    var weatherLatitude: Double
        get() = sp.getFloat("weatherLatitude", Float.NaN).toDouble().let {
            if (it.isFinite() && it in -90.0..90.0) it else Double.NaN
        }
        set(v) = sp.edit().putFloat("weatherLatitude", v.toFloat()).apply()

    var weatherLongitude: Double
        get() = sp.getFloat("weatherLongitude", Float.NaN).toDouble().let {
            if (it.isFinite() && it in -180.0..180.0) it else Double.NaN
        }
        set(v) = sp.edit().putFloat("weatherLongitude", v.toFloat()).apply()

    var weatherTemperature: Int
        get() = sp.getInt("weatherTemperature", Int.MIN_VALUE)
        set(v) = sp.edit().putInt("weatherTemperature", v).apply()

    var weatherCode: Int
        get() = sp.getInt("weatherCode", -1)
        set(v) = sp.edit().putInt("weatherCode", v).apply()

    var weatherUpdatedAt: Long
        get() = sp.getLong("weatherUpdatedAt", 0L)
        set(v) = sp.edit().putLong("weatherUpdatedAt", v).apply()

    var numericShortcuts: Boolean
        get() = sp.getBoolean("numericShortcuts", true)
        set(v) = sp.edit().putBoolean("numericShortcuts", v).apply()

    var columns: Int
        get() = sp.getInt("columns", 3).coerceIn(3, 5)
        set(v) = sp.edit().putInt("columns", v.coerceIn(3, 5)).apply()

    /** 0 = petit, 1 = normal, 2 = grand */
    var iconSize: Int
        get() = sp.getInt("iconSize", 1).coerceIn(0, 2)
        set(v) = sp.edit().putInt("iconSize", v.coerceIn(0, 2)).apply()

    /** 0 = petit, 1 = normal, 2 = grand */
    var textSize: Int
        get() = sp.getInt("textSize", 1).coerceIn(0, 2)
        set(v) = sp.edit().putInt("textSize", v.coerceIn(0, 2)).apply()

    var leftAction: String
        get() = sp.getString("leftAction", ACTION_MENU) ?: ACTION_MENU
        set(v) = sp.edit().putString("leftAction", v).apply()

    var rightAction: String
        get() = sp.getString("rightAction", ACTION_CONTACTS) ?: ACTION_CONTACTS
        set(v) = sp.edit().putString("rightAction", v).apply()

    /**
     * Codes physiques des touches programmables appris sur l'appareil
     * (0 = non appris). Les codes varient selon les modèles de Keitai :
     * certains envoient SOFT_LEFT/RIGHT ou F1/F2, d'autres des codes
     * constructeur, parfois KEYCODE_UNKNOWN avec seulement un scanCode.
     */
    var leftKeyCode: Int
        get() = sp.getInt("leftKeyCode", 0)
        set(v) = sp.edit().putInt("leftKeyCode", v).apply()

    var leftScanCode: Int
        get() = sp.getInt("leftScanCode", 0)
        set(v) = sp.edit().putInt("leftScanCode", v).apply()

    var rightKeyCode: Int
        get() = sp.getInt("rightKeyCode", 0)
        set(v) = sp.edit().putInt("rightKeyCode", v).apply()

    var rightScanCode: Int
        get() = sp.getInt("rightScanCode", 0)
        set(v) = sp.edit().putInt("rightScanCode", v).apply()

    /** One detected key and what it does. */
    data class KeyBinding(val keyCode: Int, val scanCode: Int, val action: String) {
        fun matches(event: KeyEvent): Boolean {
            if (keyCode == 0 || keyCode == KeyEvent.KEYCODE_UNKNOWN) {
                return scanCode != 0 && event.scanCode == scanCode
            }
            if (event.keyCode != keyCode) return false
            return scanCode == 0 || event.scanCode == 0 || event.scanCode == scanCode
        }

        fun sameKey(code: Int, scan: Int) = keyCode == code && scanCode == scan
    }

    private var bindingsCache: Pair<String, List<KeyBinding>>? = null

    fun keyBindings(): List<KeyBinding> {
        val raw = sp.getString("keyBindings", "[]") ?: "[]"
        bindingsCache?.let { if (it.first == raw) return it.second }
        val arr = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        val parsed = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val action = o.optString("action")
            if (action.isEmpty()) null
            else KeyBinding(o.optInt("key"), o.optInt("scan"), action)
        }
        bindingsCache = raw to parsed
        return parsed
    }

    private fun saveKeyBindings(list: List<KeyBinding>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("key", it.keyCode).put("scan", it.scanCode)
                    .put("action", it.action)
            )
        }
        sp.edit().putString("keyBindings", arr.toString()).apply()
    }

    fun setKeyBinding(keyCode: Int, scanCode: Int, action: String) = saveKeyBindings(
        keyBindings().filterNot { it.sameKey(keyCode, scanCode) } +
            KeyBinding(keyCode, scanCode, action)
    )

    fun removeKeyBinding(binding: KeyBinding) =
        saveKeyBindings(keyBindings().filterNot { it == binding })

    fun keyAction(event: KeyEvent): String? {
        if (isReservedKey(event.keyCode)) return null
        return keyBindings().firstOrNull { it.matches(event) }?.action
    }

    /** Detected keys also work inside other apps (needs the helper service). */
    var keysEverywhere: Boolean
        get() = sp.getBoolean("keysEverywhere", false)
        set(v) = sp.edit().putBoolean("keysEverywhere", v).apply()

    /** The user turned the helper service on: turn it back on if it stops. */
    var helperWanted: Boolean
        get() = sp.getBoolean("helperWanted", false)
        set(v) = sp.edit().putBoolean("helperWanted", v).apply()

    /** The user switched the microphone off: apply again after a reboot or call. */
    var micOff: Boolean
        get() = sp.getBoolean("micOff", false)
        set(v) = sp.edit().putBoolean("micOff", v).apply()

    fun clearLearnedSoftKeys() {
        sp.edit()
            .putInt("leftKeyCode", 0).putInt("leftScanCode", 0)
            .putInt("rightKeyCode", 0).putInt("rightScanCode", 0)
            .apply()
    }

    /**
     * Une fois apprises, les touches réelles font foi : les codes standards
     * ne sont plus consultés, sinon un code standard d'un côté (par exemple
     * F1 appris comme touche droite) serait capté par l'autre côté, vérifié
     * en premier dans les écrans.
     */
    fun isLeftSoftKey(event: KeyEvent): Boolean =
        if (leftKeyCode != 0 || leftScanCode != 0) {
            matchesLearned(event, leftKeyCode, leftScanCode)
        } else {
            event.keyCode == KeyEvent.KEYCODE_SOFT_LEFT ||
                event.keyCode == KeyEvent.KEYCODE_F1
        }

    fun isRightSoftKey(event: KeyEvent): Boolean =
        if (rightKeyCode != 0 || rightScanCode != 0) {
            matchesLearned(event, rightKeyCode, rightScanCode)
        } else {
            event.keyCode == KeyEvent.KEYCODE_SOFT_RIGHT ||
                event.keyCode == KeyEvent.KEYCODE_F2
        }

    private fun matchesLearned(event: KeyEvent, keyCode: Int, scanCode: Int): Boolean {
        // Une touche de navigation apprise par erreur bloquerait
        // l'interface : on l'ignore et on retombe sur le comportement sûr.
        if (keyCode in DANGEROUS_KEYS) return false
        if (keyCode == 0 || keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            return scanCode != 0 && event.scanCode == scanCode
        }
        if (event.keyCode != keyCode) return false
        // Deux touches physiques peuvent partager le même keyCode et ne se
        // distinguer que par leur scanCode : quand il a été appris, il doit
        // aussi correspondre, sinon la touche droite déclencherait
        // l'action de la gauche (vérifiée en premier).
        return scanCode == 0 || event.scanCode == 0 || event.scanCode == scanCode
    }

    /** "retro", "solid", "image" ou "system". Écriture synchrone :
     *  le choix doit survivre à un redémarrage immédiat du launcher. */
    var wallpaperMode: String
        get() = sp.getString("wallpaperMode", "retro") ?: "retro"
        set(v) { sp.edit().putString("wallpaperMode", v).commit() }

    /** "fill", "fit" ou "center" */
    var wallpaperFit: String
        get() = sp.getString("wallpaperFit", "fill") ?: "fill"
        set(v) = sp.edit().putString("wallpaperFit", v).apply()

    var wallpaperColor: Int
        get() = sp.getInt("wallpaperColor", 0xFF0B2A4A.toInt())
        set(v) = sp.edit().putInt("wallpaperColor", v).apply()

    /** Package du pack d'icônes, "" = icônes originales. */
    var iconPack: String
        get() = sp.getString("iconPack", "") ?: ""
        set(v) = sp.edit().putString("iconPack", v).apply()

    fun favorites(): List<String> = readList("favorites")
    fun setFavorites(list: List<String>) = writeList("favorites", list)


    /** Apps left out of the app menu; they keep working everywhere else. */
    fun hiddenApps(): List<String> = readList("hiddenApps")
    fun setHidden(component: String, hidden: Boolean) = writeList(
        "hiddenApps",
        if (hidden) (hiddenApps() + component).distinct() else hiddenApps() - component
    )

    fun appOrder(): List<String> = readList("appOrder")
    fun setAppOrder(list: List<String>) = writeList("appOrder", list)

    // Caches de lecture : iconFor() et les adaptateurs relisent ces
    // réglages à chaque icône/ligne ; sans cache, le JSON entier était
    // re-parsé à chaque affichage. Invalidés dès que la valeur brute
    // change (écriture par cette instance ou une autre).
    private val listCache = mutableMapOf<String, Pair<String, List<String>>>()
    private var customIconsCache: Pair<String, Map<String, String>>? = null
    private var folderMapCache: Pair<String, Map<String, String>>? = null

    /** component -> nom de fichier d'icône personnalisée (dans filesDir/custom_icons). */
    fun customIcon(component: String): String? {
        val raw = sp.getString("customIcons", "{}") ?: "{}"
        val cached = customIconsCache
        val map = if (cached != null && cached.first == raw) {
            cached.second
        } else {
            val obj = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
            val parsed = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                obj.optString(k).ifEmpty { null }?.let { parsed[k] = it }
            }
            customIconsCache = raw to parsed
            parsed
        }
        return map[component]
    }

    fun setCustomIcon(component: String, fileName: String?) {
        val obj = readObject("customIcons")
        if (fileName == null) obj.remove(component) else obj.put(component, fileName)
        sp.edit().putString("customIcons", obj.toString()).apply()
    }

    /**
     * Icône choisie manuellement dans un pack, par composant :
     * "packageDuPack|nomDuDrawable". Persistée avec le pack d'origine
     * pour rester stable si le pack sélectionné change ensuite.
     */
    fun packIconChoice(component: String): String? {
        val obj = readObject("packIconChoices")
        return if (obj.has(component)) obj.optString(component).ifEmpty { null } else null
    }

    fun setPackIconChoice(component: String, choice: String?) {
        val obj = readObject("packIconChoices")
        if (choice == null) obj.remove(component) else obj.put(component, choice)
        sp.edit().putString("packIconChoices", obj.toString()).apply()
    }

    data class Folder(val id: String, var name: String)

    fun folders(): MutableList<Folder> {
        val arr = readArray("folders")
        val out = mutableListOf<Folder>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isEmpty() || out.any { it.id == id }) continue
            out.add(Folder(id, o.optString("name", L.s(R.string.s_dossier)).take(60)))
        }
        return out
    }

    fun setFolders(folders: List<Folder>) {
        val arr = JSONArray()
        folders.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name)) }
        sp.edit().putString("folders", arr.toString()).apply()
    }

    /** component -> folderId */
    fun folderOf(component: String): String? {
        val obj = readObject("folderMap")
        return if (obj.has(component)) obj.optString(component).ifEmpty { null } else null
    }

    fun setFolderOf(component: String, folderId: String?) {
        val obj = readObject("folderMap")
        if (folderId == null) obj.remove(component) else obj.put(component, folderId)
        sp.edit().putString("folderMap", obj.toString()).apply()
    }

    /**
     * Oublie toutes les références à un package désinstallé : favoris,
     * ordre, dossier, icône personnalisée et touches programmables.
     * Retourne les fichiers d'icônes à supprimer par l'appelant.
     */
    fun forgetPackage(packageName: String): List<String> {
        val prefix = "$packageName/"
        setFavorites(favorites().filterNot { it.startsWith(prefix) })
        writeList("hiddenApps", hiddenApps().filterNot { it.startsWith(prefix) })
        setAppOrder(appOrder().filterNot { it.startsWith(prefix) })

        val foldersObj = readObject("folderMap")
        val folderKeys = mutableListOf<String>()
        val folderIterator = foldersObj.keys()
        while (folderIterator.hasNext()) {
            val key = folderIterator.next()
            if (key.startsWith(prefix)) folderKeys.add(key)
        }
        folderKeys.forEach { foldersObj.remove(it) }
        sp.edit().putString("folderMap", foldersObj.toString()).apply()

        val iconsObj = readObject("customIcons")
        val iconFiles = mutableListOf<String>()
        val iconKeys = mutableListOf<String>()
        val iconIterator = iconsObj.keys()
        while (iconIterator.hasNext()) {
            val key = iconIterator.next()
            if (key.startsWith(prefix)) {
                iconKeys.add(key)
                iconsObj.optString(key).ifEmpty { null }?.let { iconFiles.add(it) }
            }
        }
        iconKeys.forEach { iconsObj.remove(it) }
        sp.edit().putString("customIcons", iconsObj.toString()).apply()

        val choicesObj = readObject("packIconChoices")
        val choiceKeys = mutableListOf<String>()
        val choiceIterator = choicesObj.keys()
        while (choiceIterator.hasNext()) {
            val key = choiceIterator.next()
            if (key.startsWith(prefix)) choiceKeys.add(key)
        }
        choiceKeys.forEach { choicesObj.remove(it) }
        sp.edit().putString("packIconChoices", choicesObj.toString()).apply()

        if (leftAction.startsWith(ACTION_APP_PREFIX + prefix)) {
            leftAction = ACTION_MENU
        }
        if (rightAction.startsWith(ACTION_APP_PREFIX + prefix)) {
            rightAction = ACTION_CONTACTS
        }
        saveKeyBindings(
            keyBindings().filterNot { it.action.startsWith(ACTION_APP_PREFIX + prefix) }
        )
        return iconFiles
    }

    fun folderMap(): Map<String, String> {
        val raw = sp.getString("folderMap", "{}") ?: "{}"
        val cached = folderMapCache
        if (cached != null && cached.first == raw) return HashMap(cached.second)
        val obj = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
        val out = mutableMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.optString(k)
        }
        folderMapCache = raw to out
        return HashMap(out)
    }

    private fun readList(key: String): List<String> {
        val raw = sp.getString(key, "[]") ?: "[]"
        val cached = listCache[key]
        if (cached != null && cached.first == raw) return cached.second
        val arr = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        val parsed = (0 until arr.length())
            .mapNotNull { arr.optString(it).ifEmpty { null } }
        listCache[key] = raw to parsed
        return parsed
    }

    private fun writeList(key: String, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        sp.edit().putString(key, arr.toString()).apply()
    }

    private fun readArray(key: String): JSONArray =
        try { JSONArray(sp.getString(key, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }

    private fun readObject(key: String): JSONObject =
        try { JSONObject(sp.getString(key, "{}") ?: "{}") } catch (_: Exception) { JSONObject() }

    companion object {
        const val ACTION_MENU = "menu"
        const val ACTION_CONTACTS = "contacts"
        const val ACTION_SETTINGS = "settings"
        const val ACTION_PHONE = "phone"
        const val ACTION_MESSAGES = "messages"
        const val ACTION_CAMERA = "camera"
        const val ACTION_MUSIC = "music"
        const val ACTION_NOTIFICATIONS = "notifications"
        const val ACTION_RECENT_APPS = "recent_apps"
        const val ACTION_SYSTEM_RECENTS = "system_recents"
        const val ACTION_SEARCH = "search"
        const val ACTION_SYSTEM_SCREENS = "system_screens"
        const val ACTION_LOCATION = "toggle_location"
        const val ACTION_MIC = "toggle_mic"
        const val ACTION_CAMERA_SWITCH = "toggle_camera"
        const val ACTION_BATTERY_SAVER = "toggle_battery_saver"
        const val ACTION_NOTES = "notes"
        const val ACTION_TODO = "todo"
        const val ACTION_CALENDAR = "calendar"
        const val ACTION_VOLUME_UP = "volume_up"
        const val ACTION_VOLUME_DOWN = "volume_down"
        const val ACTION_SOUND_MODE = "sound_mode"
        const val ACTION_APP_PREFIX = "app:"

        const val THEME_SAKURA_DAY = 5
        const val THEME_SAKURA_NIGHT = 6
        const val THEME_SAKURA_AUTO = 7

        const val MAX_FAVORITES = 10

        const val WIDGET_ALARM = "alarm"
        const val WIDGET_CALENDAR = "calendar"
        const val WIDGET_NOTES = "notes"
        const val WIDGET_TODO = "todo"

        const val BACK_AUTO = "auto"
        const val BACK_ONLY = "back"
        const val BACK_IS_RIGHT = "right"
        val BACK_KEYS: List<Pair<String, Int>> = listOf(
            BACK_AUTO to R.string.k_back_auto,
            BACK_ONLY to R.string.k_back_only,
            BACK_IS_RIGHT to R.string.k_back_right
        )

        const val MOTION_OFF = "off"
        const val MOTION_PETALS = "petals"
        const val MOTION_STARS = "stars"
        const val MOTION_HEARTS = "hearts"
        val MOTIONS: List<Pair<String, Int>> = listOf(
            MOTION_OFF to R.string.k_sound_off,
            MOTION_PETALS to R.string.k_motion_petals,
            MOTION_STARS to R.string.k_motion_stars,
            MOTION_HEARTS to R.string.k_motion_hearts
        )
        const val SOUND_OPEN = "open"
        const val SOUND_CLOSE = "close"
        const val SOUND_NOTIFICATION = "notification"
        const val SOUND_REMINDER = "reminder"
        const val SOUND_RINGTONE = "ringtone"
        val SEE_THROUGH = listOf(R.string.k_see_little, R.string.k_see_medium, R.string.k_see_lot)
        const val CALENDAR_WEEK = "week"
        const val CALENDAR_MONTH = "month"
        const val CALENDAR_LINE = "line"
        val CALENDAR_VIEWS: List<Pair<String, Int>> = listOf(
            CALENDAR_WEEK to R.string.u_week,
            CALENDAR_MONTH to R.string.u_month,
            CALENDAR_LINE to R.string.u_next_event
        )
        val WIDGETS: List<Pair<String, Int>> = listOf(
            WIDGET_ALARM to R.string.v_alarm,
            WIDGET_CALENDAR to R.string.v_calendar,
            WIDGET_NOTES to R.string.v_notes,
            WIDGET_TODO to R.string.k_todo
        )

        /** Everything a key can do, besides opening an app. */
        val KEY_ACTIONS = listOf(
            ACTION_MENU, ACTION_CONTACTS, ACTION_PHONE, ACTION_MESSAGES,
            ACTION_CAMERA, ACTION_NOTIFICATIONS, ACTION_RECENT_APPS,
            ACTION_SYSTEM_RECENTS, ACTION_LOCATION, ACTION_MIC,
            ACTION_CAMERA_SWITCH, ACTION_SETTINGS, ACTION_SYSTEM_SCREENS,
            ACTION_SEARCH, ACTION_BATTERY_SAVER, ACTION_NOTES, ACTION_CALENDAR,
            ACTION_TODO, ACTION_VOLUME_UP, ACTION_VOLUME_DOWN, ACTION_SOUND_MODE
        )

        /** Goes on while the key is held down. */
        fun repeats(action: String) = action == ACTION_VOLUME_UP || action == ACTION_VOLUME_DOWN

        /** Keys needed to operate the phone: they can never be reassigned. */
        fun isReservedKey(keyCode: Int): Boolean = keyCode in setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_ENDCALL
        )

        /** Keys other apps need: only reassigned on the home screen. */
        fun isTypingKey(event: KeyEvent): Boolean = event.isPrintingKey ||
            event.keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_POUND ||
            event.keyCode in setOf(
                KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_TAB,
                KeyEvent.KEYCODE_CALL, KeyEvent.KEYCODE_MENU,
                KeyEvent.KEYCODE_SOFT_LEFT, KeyEvent.KEYCODE_SOFT_RIGHT,
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN
            )

        const val MAX_TOGGLES = 10

        /** Catalogue des raccourcis : identifiant -> ressource du libellé. */
        val TOGGLE_CATALOG: List<Pair<String, Int>> = listOf(
            "wifi" to kireii.launcher.R.string.toggle_wifi,
            "bluetooth" to kireii.launcher.R.string.toggle_bluetooth,
            "airplane" to kireii.launcher.R.string.toggle_airplane,
            "data" to kireii.launcher.R.string.toggle_data,
            "hotspot" to kireii.launcher.R.string.toggle_hotspot,
            "torch" to kireii.launcher.R.string.toggle_torch,
            "gps" to kireii.launcher.R.string.toggle_gps,
            "mic" to kireii.launcher.R.string.toggle_mic,
            "camera" to kireii.launcher.R.string.toggle_camera,
            "dnd" to kireii.launcher.R.string.toggle_dnd,
            "rotation" to kireii.launcher.R.string.toggle_rotation,
            "brightness" to kireii.launcher.R.string.toggle_brightness,
            "battery_saver" to R.string.v_battery_saver,
            "open_apps" to R.string.x_open_apps
        )

        val DEFAULT_TOGGLES: List<String> =
            listOf("wifi", "bluetooth", "gps", "mic", "camera")

        val DEFAULT_NOTIFICATION_TOGGLES: List<String> =
            listOf("wifi", "bluetooth", "hotspot", "battery_saver", "open_apps")

        fun toggleLabel(id: String): String =
            TOGGLE_CATALOG.firstOrNull { it.first == id }
                ?.let { kireii.launcher.L.s(it.second) } ?: id

        /** Touches qui ne doivent jamais devenir des touches programmables. */
        val DANGEROUS_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_CALL, KeyEvent.KEYCODE_ENDCALL,
            KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_APP_SWITCH,
            KeyEvent.KEYCODE_CAMERA, KeyEvent.KEYCODE_SEARCH
        )

        fun actionLabel(action: String): String = when {
            action == ACTION_MENU -> L.s(R.string.app_label)
            action == ACTION_CONTACTS -> "Contacts"
            action == ACTION_SETTINGS -> L.s(R.string.s_reglages)
            action == ACTION_PHONE -> L.s(R.string.s_telephone)
            action == ACTION_MESSAGES -> "Messages"
            action == ACTION_CAMERA -> L.s(R.string.photo_label)
            action == ACTION_MUSIC -> L.s(R.string.s_musique)
            action == ACTION_NOTIFICATIONS -> "Notifications"
            action == ACTION_RECENT_APPS -> L.s(R.string.x_open_apps)
            action == ACTION_SYSTEM_RECENTS -> L.s(R.string.x_system_recents)
            action == ACTION_SEARCH -> L.s(R.string.z_search)
            action == ACTION_SYSTEM_SCREENS -> L.s(R.string.y_title)
            action == ACTION_LOCATION -> L.s(R.string.x_switch_location)
            action == ACTION_MIC -> L.s(R.string.x_switch_mic)
            action == ACTION_CAMERA_SWITCH -> L.s(R.string.x_switch_camera)
            action == ACTION_BATTERY_SAVER -> L.s(R.string.v_battery_saver)
            action == ACTION_NOTES -> L.s(R.string.v_notes)
            action == ACTION_TODO -> L.s(R.string.k_todo)
            action == ACTION_CALENDAR -> L.s(R.string.v_calendar)
            action == ACTION_VOLUME_UP -> L.s(R.string.m_louder)
            action == ACTION_VOLUME_DOWN -> L.s(R.string.m_quieter)
            action == ACTION_SOUND_MODE -> L.s(R.string.m_sound_mode)
            action.startsWith(ACTION_APP_PREFIX) -> "Application"
            else -> L.s(R.string.app_label)
        }
    }
}
