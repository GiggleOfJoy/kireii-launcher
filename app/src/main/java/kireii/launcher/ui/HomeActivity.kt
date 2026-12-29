package kireii.launcher.ui

import kireii.launcher.L
import kireii.launcher.R

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import kireii.launcher.apps.ActionExecutor
import kireii.launcher.apps.AppEntry
import kireii.launcher.apps.AppRepository
import kireii.launcher.system.DeviceToggles
import kireii.launcher.system.HelperService
import kireii.launcher.system.SoundControl
import kireii.launcher.system.Notifs
import kireii.launcher.music.MusicController
import kireii.launcher.prefs.Prefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Écran d'accueil, entièrement pilotable au clavier physique.
 * Zones de focus : rangée de favoris (Active Standby) puis panneau musical.
 */
class HomeActivity : Activity() {

    private enum class Zone { NOTIFICATIONS, FAVORITES, TOGGLES, WIDGETS }

    private lateinit var prefs: Prefs
    private var appliedTheme: Int? = null
    private var appliedLanguage: String? = null
    private var appliedStyle: SymbianUi.Style? = null
    private var appliedContrast: String? = null
    private var appliedLook = ""
    private fun look() = "${prefs.seeThrough}/${prefs.accents}"
    private lateinit var repo: AppRepository
    private lateinit var music: MusicController

    private lateinit var wallpaper: ImageView
    private lateinit var signalView: SignalBarsView
    private lateinit var networkText: TextView
    private lateinit var networkTypeText: TextView
    private lateinit var notifButton: TextView
    private lateinit var batteryView: BatteryView
    private lateinit var batteryText: TextView
    private lateinit var clockText: TextView
    private lateinit var analogClock: AnalogClockView
    private lateinit var dateText: TextView
    private lateinit var floating: FloatingView
    private lateinit var weatherBlock: LinearLayout
    private lateinit var weatherTempText: TextView
    private lateinit var weatherLabelText: TextView
    private var weatherFetching = false
    private var weatherLastAttemptAt = 0L
    private var lastFavoritesSignature: String? = null
    private var phoneListener: NetworkPhoneListener? = null
    private lateinit var homeColumn: LinearLayout
    private lateinit var favoritesRow: LinearLayout
    private lateinit var spacer: View
    private lateinit var scroll: ScrollView
    private lateinit var togglesRow: LinearLayout
    private lateinit var toggles: QuickToggles
    private lateinit var strip: ToggleStrip
    private lateinit var widgets: HomeWidgets
    private val favoriteViews = mutableListOf<View>()
    private var toggleIndex = 0
    private var widgetIndex = 0
    private val keyRelease = KeyRelease(this)
    private lateinit var softBar: LinearLayout
    private lateinit var leftSoftText: TextView
    private lateinit var rightSoftText: TextView
    private lateinit var centerHintText: TextView

    private var favorites: List<AppEntry> = emptyList()
    private var zone = Zone.FAVORITES
    private var favIndex = 0
    private var batteryLevel = -1
    private var batteryCharging = false

    private val handler = Handler(Looper.getMainLooper())
    private var tickCount = 0
    private var lastClockMinute = -1
    private var cachedNetwork: NetworkStatus.Status? = null
    private var cachedNetworkAt = 0L
    private val clockFormat24 = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val clockFormat12 = SimpleDateFormat("h:mm a", Locale.getDefault())
    private fun dateFormat() = SimpleDateFormat(
        when (kireii.launcher.L.locale().language) {
            "en" -> "EEEE, d MMMM"
            // Ordre japonais : mois, jour, jour de semaine.
            "ja" -> "M月d日 EEEE"
            else -> "EEEE d MMMM"
        },
        kireii.launcher.L.locale()
    )
    private var lastBadgeCounts: Map<String, Int> = emptyMap()
    private var cachedAllApps: List<AppEntry> = emptyList()
    private val ticker = object : Runnable {
        override fun run() {
            tickCount++
            // Horloge sans secondes : seulement au changement de minute.
            val minute = (System.currentTimeMillis() / 60000L).toInt()
            if (minute != lastClockMinute) {
                lastClockMinute = minute
                if (SymbianUi.styleFor(prefs) != appliedStyle) {
                    // Sakura changes from day to night by itself.
                    recreate()
                    return
                }
                refreshClock()
                refreshStatus()
                widgets.refresh()
            }
            // Pastilles : comparaison de map, quasi gratuite, chaque seconde
            // pour rester réactif à l'arrivée d'un SMS.
            if (Notifs.badgeCounts != lastBadgeCounts) {
                lastBadgeCounts = Notifs.badgeCounts
                loadFavorites(cachedAllApps.ifEmpty { repo.loadApps() })
                updateFocusUi()
                refreshStatus()
            }
            handler.postDelayed(this, 1000L)
        }
    }

    private lateinit var soundView: View
    private val soundReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            showSoundMode()
            updateFocusUi()
        }
    }

    /** Bell, vibrating phone or crossed-out bell beside the battery. */
    private fun showSoundMode() {
        soundView.background = SakuraArt.icon(SoundControl.picture(this)) {
            batteryText.currentTextColor
        }
        soundView.contentDescription = SoundControl.label(this)
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            batteryLevel = if (level >= 0 && scale > 0) level * 100 / scale else -1
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            refreshStatus()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        SymbianUi.refreshTheme(this, prefs)
        appliedTheme = SymbianUi.currentThemeBase()
        appliedLanguage = kireii.launcher.L.locale().language
        appliedStyle = SymbianUi.style
        appliedContrast = SymbianUi.homeContrastKey
        appliedLook = look()
        repo = AppRepository(this)
        music = MusicController(this)
        buildUi()
        // Type de réseau (4G/3G) : sans READ_PHONE_STATE, Android
        // renvoie UNKNOWN en silence. On demande une fois, et une
        // seconde fois seulement si Android autorise de réexpliquer
        // (rationale) après un premier refus. Le drapeau n'est posé
        // qu'à la réponse : avant la 1.7.31 il était posé avant, donc
        // un dialogue manqué ou refusé bloquait le 4G pour toujours.
        // Avant Android 6, permission accordée à l'installation :
        // hasPhonePermission() répond oui et rien n'est demandé.
        if (!NetworkStatus.hasPhonePermission(this) &&
            (!prefs.phonePermissionAsked ||
                Compat.shouldShowRationale(
                    this, android.Manifest.permission.READ_PHONE_STATE
                ))
        ) {
            Compat.requestPermission(
                this, android.Manifest.permission.READ_PHONE_STATE, 92
            )
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        DrawerActivity.forgetPlace()
        zone = Zone.FAVORITES
        favIndex = 0
        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        SymbianUi.closeInternalScreens = false
        SymbianUi.applyBrightness(this, prefs)
        SymbianUi.refreshTheme(this, prefs)
        if (appliedTheme != SymbianUi.currentThemeBase() ||
            appliedLanguage != kireii.launcher.L.locale().language ||
            appliedStyle != SymbianUi.style ||
            appliedContrast != SymbianUi.homeContrastKey || appliedLook != look()
        ) {
            recreate()
            return
        }
        hideSystemBars()
        // Focus clavier garanti dès l'ouverture, même si le firmware
        // démarre en mode tactile/pointeur (Kyocera KYF42).
        window.decorView.isFocusable = true
        window.decorView.isFocusableInTouchMode = true
        window.decorView.requestFocus()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        registerReceiver(soundReceiver, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION))
        showSoundMode()
        registerPhoneListener()
        DeviceToggles.refreshCameraSupport(this)
        refreshAll()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        resumed = this
        if (prefs.helperWanted && !HelperService.isEnabled(this)) HelperService.enable(this)
        DeviceToggles.restoreMic(this)
        DrawerActivity.returnToPlace(this)
        PageActivity.showNews(this)
    }

    /** Action of a detected key, from this screen or the helper service. */
    fun runKeyAction(action: String) {
        ActionExecutor.execute(this, action)
        handler.postDelayed({ updateFocusUi() }, 500L)
    }

    override fun onPause() {
        super.onPause()
        if (resumed === this) resumed = null
        keyRelease.cancel()
        handler.removeCallbacks(ticker)
        unregisterPhoneListener()
        floating.stop()
        toggles.release()
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(soundReceiver) } catch (_: Exception) {}
    }

    private fun hideSystemBars() {
        Compat.hideSystemBars(window)
    }

    private fun buildUi() {
        val root = FrameLayout(this)
        wallpaper = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }
        root.addView(wallpaper)
        floating = FloatingView(this)
        root.addView(floating, FrameLayout.LayoutParams(-1, -1))

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }
        root.addView(column)
        toggles = QuickToggles(this, prefs) {
            if (!isFinishing && !isDestroyed) refreshToggles()
        }

        // Barre d'état Symbian : indicateurs dessinés (pas de glyphes
        // Unicode, mal rendus par certaines polices Keitai) et bouton
        // Notifications toujours visible, accessible avec la flèche haut.
        // Three layers, so that the button stays in the middle of the screen
        // whatever stands beside it.
        val statusBar = FrameLayout(this).apply {
            background = SymbianUi.barDrawable()
            setPadding(dp(6), dp(5), dp(6), dp(5))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        fun side() = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val statusLeft = side()
        val statusRight = side()
        signalView = SignalBarsView(this)
        // Opérateur tronquable, type réseau dans un slot fixe réservé
        // juste après : avant, le libellé unique « Opérateur · 4G »
        // était tronqué par la fin et c'est le 4G qui disparaissait.
        networkText = SymbianUi.text(this, "", 11f, bold = true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            maxWidth = dp(66)
        }
        networkTypeText = SymbianUi.text(this, "", 11f, bold = true).apply {
            maxLines = 1
            // 32 dp réservés : assez pour « · 4G », « · EDGE »
            // déborde le slot sans jamais être tronqué, et le bouton
            // Notif. ne saute pas quand le type change.
            minWidth = dp(32)
        }
        notifButton = SymbianUi.text(this, "Notif.", 12f, bold = true, gravity = Gravity.CENTER).apply {
            setPadding(dp(7), dp(6), dp(7), dp(6))
            background = SymbianUi.panelDrawable(false)
            setOnClickListener {
                zone = Zone.NOTIFICATIONS
                updateFocusUi()
                startActivity(Intent(this@HomeActivity, NotificationsActivity::class.java))
            }
        }
        batteryView = BatteryView(this)
        batteryText = SymbianUi.text(this, "", 12f, bold = true, gravity = Gravity.END)
        statusLeft.addView(signalView)
        statusLeft.addView(networkText, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(4) })
        statusLeft.addView(networkTypeText, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(2) })
        soundView = View(this)
        statusRight.addView(soundView, LinearLayout.LayoutParams(dp(15), dp(15)).apply { rightMargin = dp(6) })
        statusRight.addView(batteryView)
        statusRight.addView(batteryText, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(4) })
        statusBar.addView(
            statusLeft, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL)
        )
        statusBar.addView(
            statusRight, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL)
        )
        statusBar.addView(notifButton, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        SymbianUi.applyBar(statusBar)
        SymbianUi.applyPanel(notifButton, false)
        column.addView(statusBar)

        // Everything between the two bars scrolls when it does not fit.
        homeColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            isFocusable = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(homeColumn, FrameLayout.LayoutParams(-1, -2))
        }
        column.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // Heure et date à gauche, météo à droite (Open-Meteo)
        val clockRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(2))
            // Plaque seulement si le fond est hétérogène (voir
            // SymbianUi.computeHomeContrast) ; marges constantes
            // pour ne pas déplacer l'heure quand elle apparaît.
            background = SymbianUi.homeScrimDrawable()
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                leftMargin = dp(6); rightMargin = dp(6); topMargin = dp(4)
            }
        }
        val clockBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        clockText = SymbianUi.text(this, "--:--", 36f, SymbianUi.HOME_TEXT, bold = true).apply {
            textSize = 40f
        }
        // No empty lines around the time: the date sits right below it.
        clockText.includeFontPadding = false
        clockText.setLineSpacing(0f, 1f)
        clockText.setPadding(0, 0, 0, 0)
        // Horloge analogique (réglage) : même bloc, date conservée
        // dessous, météo à droite inchangée.
        analogClock = AnalogClockView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(96), dp(96))
            visibility = View.GONE
        }
        dateText = SymbianUi.text(this, "", 14f, SymbianUi.HOME_TEXT_DIM)
        dateText.includeFontPadding = false
        dateText.setLineSpacing(0f, 1f)
        dateText.setPadding(0, dp(2), 0, dp(2))
        clockBlock.addView(clockText)
        clockBlock.addView(analogClock)
        clockBlock.addView(dateText)
        clockRow.addView(clockBlock)

        weatherBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(-2, -2)
        }
        weatherTempText = SymbianUi.text(this, "", 28f, SymbianUi.HOME_TEXT, bold = true, gravity = Gravity.END).apply {
            textSize = 32f
        }
        weatherLabelText = SymbianUi.text(
            this, "", 12f, SymbianUi.HOME_TEXT_DIM, gravity = Gravity.END
        )
        weatherBlock.addView(weatherTempText)
        weatherBlock.addView(weatherLabelText)
        clockRow.addView(weatherBlock)
        homeColumn.addView(clockRow)

        // Rangée Active Standby (favoris)
        favoritesRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3), dp(4), dp(3), dp(4))
            background = SymbianUi.homeScrimDrawable()
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                leftMargin = dp(6); rightMargin = dp(6); topMargin = dp(4)
            }
        }
        homeColumn.addView(favoritesRow)

        // Boutons de raccourcis choisis dans les réglages (Wi-Fi,
        // Bluetooth, partage de connexion, torche…) : reconstruits
        // à chaque retour sur l'accueil si la sélection a changé.
        strip = ToggleStrip(this, prefs, toggles) { index ->
            zone = Zone.TOGGLES
            toggleIndex = index
            updateFocusUi()
            activateToggle(index)
        }
        togglesRow = strip.view
        togglesRow.layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = dp(6); rightMargin = dp(6); topMargin = dp(5)
        }
        homeColumn.addView(togglesRow)

        widgets = HomeWidgets(this, prefs) { index ->
            zone = Zone.WIDGETS
            widgetIndex = index
            updateFocusUi()
            widgets.activate(index)
        }
        widgets.view.layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = dp(6); rightMargin = dp(6)
        }
        homeColumn.addView(widgets.view)

        spacer = Space(this)
        homeColumn.addView(spacer, LinearLayout.LayoutParams(-1, 0, 1f))

        // Barre des touches programmables
        softBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = SymbianUi.barDrawable()
            setPadding(dp(8), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        leftSoftText = SymbianUi.text(this, L.s(R.string.app_label), 14f, bold = true)
        centerHintText = SymbianUi.text(this, "OK", 11f, SymbianUi.TEXT_DIM, gravity = Gravity.CENTER).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        rightSoftText = SymbianUi.text(this, "Contacts", 14f, bold = true, gravity = Gravity.END)
        leftSoftText.setOnClickListener { ActionExecutor.execute(this, prefs.leftAction) }
        rightSoftText.setOnClickListener { ActionExecutor.execute(this, prefs.rightAction) }
        softBar.addView(leftSoftText, LinearLayout.LayoutParams(0, -2, 1f))
        softBar.addView(centerHintText, LinearLayout.LayoutParams(0, -2, 1f))
        softBar.addView(rightSoftText, LinearLayout.LayoutParams(0, -2, 1f))
        SymbianUi.applyBar(softBar)
        column.addView(softBar)

        setContentView(root)
    }

    /** Quick options and widgets sit below the favourites or at the bottom. */
    private fun placeHomeBlock() {
        homeColumn.removeView(togglesRow)
        homeColumn.removeView(widgets.view)
        val anchor = homeColumn.indexOfChild(if (prefs.togglesAtBottom) spacer else favoritesRow)
        homeColumn.addView(togglesRow, anchor + 1)
        homeColumn.addView(widgets.view, anchor + 2)
    }

    private fun refreshAll() {
        SymbianUi.applyWallpaper(this, prefs, wallpaper)
        floating.start(prefs.motion)
        dateText.visibility = if (prefs.showDate) View.VISIBLE else View.GONE
        placeHomeBlock()
        strip.show(prefs.toggleShortcuts())
        toggleIndex = toggleIndex.coerceIn(0, (strip.ids.size - 1).coerceAtLeast(0))
        togglesRow.visibility =
            if (prefs.showToggles && strip.ids.isNotEmpty()) View.VISIBLE
            else View.GONE
        widgets.returned()
        widgets.show(prefs.homeWidgets())
        widgetIndex = widgetIndex.coerceIn(0, (widgets.ids.size - 1).coerceAtLeast(0))
        if (zone !in availableZones()) zone = Zone.FAVORITES
        leftSoftText.text = ActionExecutor.label(this, prefs.leftAction)
        rightSoftText.text = ActionExecutor.label(this, prefs.rightAction)
        val allApps = repo.loadApps()
        cachedAllApps = allApps
        loadFavorites(allApps)
        refreshClock()
        refreshStatus()
        refreshWeather()
        updateFocusUi()
    }

    private fun loadFavorites(all: List<AppEntry>) {
        val chosen = prefs.favorites().mapNotNull { repo.entryFor(it, all) }
        favorites = if (chosen.isNotEmpty()) {
            chosen.take(Prefs.MAX_FAVORITES)
        } else {
            defaultFavoriteComponents().mapNotNull { repo.entryFor(it, all) }.take(5)
        }
        if (favIndex >= favorites.size) favIndex = (favorites.size - 1).coerceAtLeast(0)
        // Reconstruction seulement si l'affichage change vraiment :
        // avant, chaque retour accueil et chaque pastille (même d'une
        // app non favorite) recréait toutes les vues.
        val signature = buildString {
            append(prefs.textSize).append('/').append(SymbianUi.style)
                .append('/').append(prefs.favoriteIcons).append('/').append(prefs.iconPack)
            for (entry in favorites) {
                append('|').append(entry.component).append('=')
                    .append(entry.label).append('#')
                    .append(Notifs.badgeCounts[entry.packageName] ?: 0)
            }
        }
        if (signature == lastFavoritesSignature &&
            favoriteViews.size == favorites.size
        ) return
        lastFavoritesSignature = signature
        favoritesRow.removeAllViews()
        favoriteViews.clear()
        val labelSp = when (prefs.textSize) { 0 -> 11f; 2 -> 14f; else -> 12f }
        favorites.forEachIndexed { index, entry ->
            val waiting = Notifs.badgeCounts[entry.packageName] ?: 0
            val name = if (waiting > 0) "${entry.label} ($waiting)" else entry.label
            val button = if (prefs.favoriteIcons) iconButton(entry, waiting)
                else nameButton(name, labelSp)
            button.contentDescription = name
            button.setOnClickListener {
                zone = Zone.FAVORITES
                favIndex = index
                updateFocusUi()
                repo.launch(entry)
            }
            if (index % favoriteColumns == 0) {
                // Names of a shorter last row share its width, icons stay in line.
                val row = LinearLayout(this)
                if (prefs.favoriteIcons) row.weightSum = favoriteColumns.toFloat()
                favoritesRow.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                    if (index > 0) topMargin = dp(4)
                })
            }
            (favoritesRow.getChildAt(favoritesRow.childCount - 1) as LinearLayout).addView(button)
            favoriteViews.add(button)
        }
    }

    private fun favoriteParams() = LinearLayout.LayoutParams(0, -2, 1f).apply {
        leftMargin = dp(2); rightMargin = dp(2)
    }

    private fun nameButton(name: String, labelSp: Float): View =
        SymbianUi.text(this, name, labelSp, bold = true, gravity = Gravity.CENTER).apply {
            setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(0f, 1f)
            setPadding(dp(5), dp(5), dp(5), dp(5))
            layoutParams = favoriteParams()
        }

    private fun iconButton(entry: AppEntry, waiting: Int): View = FrameLayout(this).apply {
        val size = dp(when (prefs.iconSize) { 0 -> 28; 2 -> 40; else -> 34 })
        // The flower stays at the icon, however wide the column is.
        addView(FrameLayout(context).apply {
            addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(repo.iconFor(entry))
            }, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
            addView(SymbianUi.badgeView(context, waiting))
        }, FrameLayout.LayoutParams(size + dp(12), size, Gravity.CENTER))
        setPadding(0, dp(3), 0, dp(3))
        layoutParams = favoriteParams()
    }

    /** Icons take less room than names; names fill the rows in threes or fours. */
    private val favoriteColumns: Int
        get() = if (prefs.favoriteIcons) when (favorites.size) {
            0 -> 1
            in 1..6 -> favorites.size
            else -> (favorites.size + 1) / 2
        } else when (favorites.size) {
            0 -> 1
            in 1..4 -> favorites.size
            5, 6, 9 -> 3
            else -> 4
        }

    private fun availableZones(): List<Zone> {
        val zones = mutableListOf(Zone.NOTIFICATIONS, Zone.FAVORITES)
        if (prefs.showToggles && strip.ids.isNotEmpty()) zones.add(Zone.TOGGLES)
        if (widgets.ids.isNotEmpty()) zones.add(Zone.WIDGETS)
        return zones
    }

    private fun defaultFavoriteComponents(): List<String> {
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://")),
            Intent(Intent.ACTION_VIEW, android.provider.ContactsContract.Contacts.CONTENT_URI)
        )
        return intents.mapNotNull { repo.resolveDefault(it) }.distinct()
    }

    private fun refreshToggles() =
        strip.refresh(if (zone == Zone.TOGGLES) toggleIndex else -1)

    private fun activateToggle(index: Int) {
        val id = strip.ids.getOrNull(index) ?: return
        toggles.activate(id)
        // The phone may just have refused a button for good.
        if (strip.ids != prefs.toggleShortcuts()) refreshAll()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        // Méthode Activity API 23 : jamais appelée sur Android 5,
        // et l'appel super reste gardé par précaution.
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            super.onRequestPermissionsResult(
                requestCode, permissions, grantResults
            )
        }
        if (requestCode == 92) {
            // Réponse reçue (accord ou refus) : ne plus redemander en
            // boucle, sauf rationale Android après un premier refus.
            prefs.phonePermissionAsked = true
            cachedNetwork = null
            registerPhoneListener()
            refreshStatus()
        }
        if (grantResults.firstOrNull() ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) toggles.onPermissionGranted(requestCode)
    }

    private fun refreshWeather() {
        weatherBlock.visibility = if (prefs.showWeather) View.VISIBLE else View.GONE
        if (!prefs.showWeather) return
        val hasPlace = !prefs.weatherLatitude.isNaN() && !prefs.weatherLongitude.isNaN()
        if (!hasPlace) {
            weatherTempText.text = "--°"
            weatherLabelText.text = L.s(R.string.s_meteo_choisir_une_ville_ndans_les_reglag)
            return
        }
        if (prefs.weatherTemperature != Int.MIN_VALUE) {
            weatherTempText.text = "${prefs.weatherTemperature}°"
            weatherLabelText.text =
                Cute.weather(
                    this, prefs.weatherCode, SymbianUi.style == SymbianUi.Style.SAKURA_NIGHT
                ) + kireii.launcher.weather.Weather.label(prefs.weatherCode) +
                    if (prefs.weatherCity.isNotEmpty()) "\n${prefs.weatherCityDisplay()}" else ""
        } else {
            weatherTempText.text = "--°"
            weatherLabelText.text = prefs.weatherCityDisplay()
        }
        val age = System.currentTimeMillis() - prefs.weatherUpdatedAt
        // age < 0 : horloge reculée, la valeur en cache ne doit pas
        // bloquer toute mise à jour jusqu'à rattraper l'ancien horaire.
        val stale = age < 0 || age > 30 * 60 * 1000L
        if (!stale || weatherFetching) return
        // Échec précédent (hors ligne…) : ne pas relancer une requête
        // réseau à chaque retour sur l'accueil, attendre 10 minutes.
        val nowMs = System.currentTimeMillis()
        if (weatherLastAttemptAt > 0 &&
            nowMs - weatherLastAttemptAt < 10 * 60 * 1000L &&
            prefs.weatherUpdatedAt < weatherLastAttemptAt
        ) return
        weatherLastAttemptAt = nowMs
        weatherFetching = true
        val lat = prefs.weatherLatitude
        val lon = prefs.weatherLongitude
        Thread {
            val now = kireii.launcher.weather.Weather.fetch(this@HomeActivity, lat, lon)
            handler.post {
                weatherFetching = false
                if (isFinishing || isDestroyed) return@post
                // Ville changée pendant la requête : ne pas écraser
                // avec la météo de l'ancienne ville.
                if (prefs.weatherLatitude != lat ||
                    prefs.weatherLongitude != lon
                ) {
                    refreshWeather()
                    return@post
                }
                if (now != null) {
                    prefs.weatherTemperature = now.temperatureC
                    prefs.weatherCode = now.code
                    prefs.weatherUpdatedAt = System.currentTimeMillis()
                    refreshWeather()
                }
            }
        }.start()
    }

    private fun refreshClock() {
        val now = Date()
        val time = (if (prefs.clock24) clockFormat24 else clockFormat12).format(now)
        if (clockText.text != time) clockText.text = time
        // Digitale ou analogique selon le réglage, bascule immédiate
        // au retour des réglages sans reconstruire l'accueil.
        val analog = prefs.clockAnalog
        clockText.visibility = if (analog) View.GONE else View.VISIBLE
        analogClock.visibility = if (analog) View.VISIBLE else View.GONE
        if (analog) {
            val cal = java.util.Calendar.getInstance()
            analogClock.setTime(
                cal.get(java.util.Calendar.HOUR_OF_DAY),
                cal.get(java.util.Calendar.MINUTE)
            )
            analogClock.contentDescription = time
        }
        val date = dateFormat().format(now)
            .replaceFirstChar { it.uppercase(kireii.launcher.L.locale()) }
            .let { Cute.title(this, it, Cute.DATE) }
        if (dateText.text != date) dateText.text = date
    }

    private fun refreshStatus() {
        val status = networkState()
        signalView.level = status.bars
        if (networkText.text != status.carrier) networkText.text = status.carrier
        val typeText = when {
            status.typeLabel.isEmpty() -> ""
            status.carrier.isNotEmpty() -> "· " + status.typeLabel
            else -> status.typeLabel
        }
        if (networkTypeText.text != typeText) networkTypeText.text = typeText
        val count = Notifs.count
        val notifLabel = if (count > 0) "Notif. ($count)" else "Notif."
        if (notifButton.text != notifLabel) notifButton.text = notifLabel
        batteryView.level = batteryLevel
        batteryView.charging = batteryCharging
        val battLabel = if (batteryLevel >= 0) "$batteryLevel%" else "--%"
        if (batteryText.text != battLabel) batteryText.text = battLabel
    }

    /** Opérateur + type réseau, en cache 30 s, invalidé par le listener. */
    private fun networkState(): NetworkStatus.Status {
        val nowMs = System.currentTimeMillis()
        cachedNetwork?.let { if (nowMs - cachedNetworkAt < 30000L) return it }
        val result = NetworkStatus.read(this)
        cachedNetwork = result
        cachedNetworkAt = nowMs
        return result
    }

    /**
     * Écoute téléphonie au premier plan seulement : un changement
     * d'enregistrement ou de type de données invalide le cache réseau
     * tout de suite, sans sondage. Sans permission, pas d'écoute.
     */
    private fun registerPhoneListener() {
        if (phoneListener != null || !NetworkStatus.hasPhonePermission(this)) return
        try {
            val tm = Compat.service<android.telephony.TelephonyManager>(
                this, Context.TELEPHONY_SERVICE
            ) ?: return
            val listener: NetworkPhoneListener =
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    DisplayInfoPhoneListener { onPhoneStateChanged() }
                } else {
                    NetworkPhoneListener { onPhoneStateChanged() }
                }
            var events = android.telephony.PhoneStateListener
                .LISTEN_DATA_CONNECTION_STATE or
                android.telephony.PhoneStateListener.LISTEN_SERVICE_STATE
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                events = events or android.telephony.PhoneStateListener
                    .LISTEN_DISPLAY_INFO_CHANGED
            }
            @Suppress("DEPRECATION")
            tm.listen(listener, events)
            phoneListener = listener
        } catch (_: Exception) {
            phoneListener = null
        }
    }

    private fun unregisterPhoneListener() {
        val listener = phoneListener ?: return
        phoneListener = null
        try {
            val tm = Compat.service<android.telephony.TelephonyManager>(
                this, Context.TELEPHONY_SERVICE
            )
            @Suppress("DEPRECATION")
            tm?.listen(
                listener,
                android.telephony.PhoneStateListener.LISTEN_NONE
            )
        } catch (_: Exception) {
        }
    }

    private fun onPhoneStateChanged() {
        handler.post {
            cachedNetwork = null
            if (!isFinishing && !isDestroyed) refreshStatus()
        }
    }

    private fun updateFocusUi() {
        favoriteViews.forEachIndexed { i, button ->
            val selected = zone == Zone.FAVORITES && i == favIndex
            if (button.tag == selected) return@forEachIndexed
            button.tag = selected
            // Icons stand on the background by themselves; only the cursor has a box.
            if (selected || !prefs.favoriteIcons) SymbianUi.applyPanel(button, selected)
            else button.background = null
            // A long name runs through while the cursor is on it.
            if (button is TextView) {
                button.ellipsize = if (selected) android.text.TextUtils.TruncateAt.MARQUEE
                    else android.text.TextUtils.TruncateAt.END
                button.marqueeRepeatLimit = -1
            }
            button.isSelected = selected
        }
        refreshToggles()
        widgets.highlight(if (zone == Zone.WIDGETS) widgetIndex else -1)
        val notifSig = if (zone == Zone.NOTIFICATIONS) 1 else 0
        if (notifButton.tag != notifSig) {
            notifButton.tag = notifSig
            SymbianUi.applyPanel(notifButton, zone == Zone.NOTIFICATIONS)
        }
        val hint = when (zone) {
            Zone.NOTIFICATIONS -> L.s(R.string.s_ok_notifications)
            // Icons have no name of their own, so the bar says what they are.
            Zone.FAVORITES -> favorites.getOrNull(favIndex)?.label
                .takeIf { prefs.favoriteIcons } ?: L.s(R.string.s_ok_ouvrir)
            Zone.TOGGLES -> strip.describe(toggleIndex).takeIf { prefs.toggleIcons } ?: L.s(
                if (toggles.isAction(strip.ids.getOrNull(toggleIndex) ?: "")) R.string.s_ok_ouvrir
                else R.string.s_ok_activer
            )
            Zone.WIDGETS -> L.s(R.string.s_ok_ouvrir)
        }
        if (centerHintText.text != hint) centerHintText.text = hint
        showFocused()
    }

    /** Scrolls just enough to see what is selected. */
    private fun showFocused() {
        val target: View? = when (zone) {
            Zone.NOTIFICATIONS -> null
            Zone.FAVORITES -> favoriteViews.getOrNull(favIndex)
                .takeIf { favIndex >= favoriteColumns }
            Zone.TOGGLES -> strip.buttons.getOrNull(toggleIndex)
            Zone.WIDGETS -> widgets.rows.getOrNull(widgetIndex)
        }
        if (target == null) {
            // Notifications and the first row: the clock stays in sight.
            scroll.scrollTo(0, 0)
            return
        }
        if (target.height == 0) return
        val box = android.graphics.Rect(0, 0, target.width, target.height)
        homeColumn.offsetDescendantRectToMyCoords(target, box)
        val margin = dp(6)
        when {
            box.top - margin < scroll.scrollY -> scroll.scrollTo(0, box.top - margin)
            box.bottom + margin > scroll.scrollY + scroll.height ->
                scroll.scrollTo(0, box.bottom + margin - scroll.height)
        }
    }

    /**
     * Up or down: first between the rows of the current zone, then to the
     * next zone, entering it on the side that was crossed.
     */
    private fun moveVertically(down: Boolean) {
        val step = if (down) 1 else -1
        fun rowMove(index: Int, count: Int, columns: Int): Int? {
            val row = index / columns + step
            if (row < 0 || row * columns >= count) return null
            return (row * columns + index % columns).coerceAtMost(count - 1)
        }
        val inside = when (zone) {
            Zone.FAVORITES -> rowMove(favIndex, favorites.size, favoriteColumns)
                ?.also { favIndex = it }
            Zone.TOGGLES -> rowMove(toggleIndex, strip.ids.size, strip.columns)
                ?.also { toggleIndex = it }
            Zone.WIDGETS -> widgets.vertical(widgetIndex, step)?.also { widgetIndex = it }
            else -> null
        }
        if (inside == null) {
            val zones = availableZones()
            zone = zones.getOrNull(zones.indexOf(zone) + step) ?: return
            fun enter(index: Int, count: Int, columns: Int): Int {
                val row = if (down || count == 0) 0 else (count - 1) / columns
                return (row * columns + index % columns).coerceIn(0, (count - 1).coerceAtLeast(0))
            }
            when (zone) {
                Zone.FAVORITES -> favIndex = enter(favIndex, favorites.size, favoriteColumns)
                Zone.TOGGLES -> toggleIndex = enter(toggleIndex, strip.ids.size, strip.columns)
                Zone.WIDGETS -> widgetIndex = widgets.first(down)
                else -> Unit
            }
        }
        updateFocusUi()
    }

    /** Back with nothing open: the cursor returns to the first favourite. */
    private fun backToTop() {
        zone = availableZones().firstOrNull { it == Zone.FAVORITES } ?: Zone.NOTIFICATIONS
        favIndex = 0
        updateFocusUi()
    }

    /**
     * Pointeur émulé (Kyocera « pointeur十字キー », Touch Cruiser
     * Sharp) : le D-pad déplace un curseur au lieu d'envoyer des
     * touches. La sélection suit alors le curseur, et OK clique la
     * vue sous le pointeur (favoris et interrupteurs sont cliquables).
     */
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        Keys.recordMotion(event)
        if (event.actionMasked == MotionEvent.ACTION_HOVER_MOVE ||
            event.actionMasked == MotionEvent.ACTION_HOVER_ENTER
        ) {
            pointerSelect(event.rawX, event.rawY)
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun pointerSelect(rawX: Float, rawY: Float) {
        fun hit(view: View): Boolean {
            if (view.visibility != View.VISIBLE || view.width == 0) return false
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            return rawX >= loc[0] && rawX < loc[0] + view.width &&
                rawY >= loc[1] && rawY < loc[1] + view.height
        }
        for (i in favoriteViews.indices) {
            if (hit(favoriteViews[i])) {
                if (zone != Zone.FAVORITES || favIndex != i) {
                    zone = Zone.FAVORITES; favIndex = i; updateFocusUi()
                }
                return
            }
        }
        widgets.rows.forEachIndexed { i, view ->
            if (hit(view)) {
                if (zone != Zone.WIDGETS || widgetIndex != i) {
                    zone = Zone.WIDGETS; widgetIndex = i; updateFocusUi()
                }
                return
            }
        }
        strip.buttons.forEachIndexed { i, view ->
            if (hit(view)) {
                if (zone != Zone.TOGGLES || toggleIndex != i) {
                    zone = Zone.TOGGLES; toggleIndex = i; updateFocusUi()
                }
                return
            }
        }
        if (::notifButton.isInitialized && hit(notifButton)) {
            if (zone != Zone.NOTIFICATIONS) {
                zone = Zone.NOTIFICATIONS; updateFocusUi()
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Keys.record(event)
        // Detected keys win over every built-in meaning of the same key.
        prefs.keyAction(event)?.let { action ->
            if (Prefs.repeats(action)) {
                if (event.action == KeyEvent.ACTION_DOWN) ActionExecutor.execute(this, action)
                return true
            }
            return keyRelease.handle(event) { runKeyAction(action) }
        }
        Keys.canonical(event)?.let { return dispatchKeyEvent(it) }
        // Phones like the emporia send the right soft key as Back: it does
        // what is written above it (see Keys.backIsRightKey). Only a press that started here counts, never the
        // release of the Back that closed another screen.
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            return keyRelease.handle(event) {
                if (Keys.backIsRightKey(prefs)) ActionExecutor.execute(this, prefs.rightAction)
                else backToTop()
            }
        }
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        floating.wake()
        // Touche maintenue : ne pas relancer l'action en rafale
        // (touches programmables, Menu, Appel, chiffres, média).
        // Les flèches et le volume gardent leur répétition.
        if (event.repeatCount > 0 && event.keyCode !in REPEAT_KEYS) return true
        when {
            prefs.isLeftSoftKey(event) -> {
                ActionExecutor.execute(this, prefs.leftAction); return true
            }
            prefs.isRightSoftKey(event) -> {
                ActionExecutor.execute(this, prefs.rightAction); return true
            }
            event.keyCode == KeyEvent.KEYCODE_MENU -> {
                startActivity(Intent(this, DrawerActivity::class.java)); return true
            }
            event.keyCode == KeyEvent.KEYCODE_CALL -> {
                ActionExecutor.execute(this, Prefs.ACTION_PHONE); return true
            }
            event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT -> {
                when (zone) {
                    Zone.TOGGLES -> if (toggleIndex > 0) {
                        toggleIndex--; updateFocusUi()
                    }
                    Zone.FAVORITES -> if (favIndex > 0) {
                        favIndex--; updateFocusUi()
                    }
                    Zone.WIDGETS -> widgets.sideways(widgetIndex, -1)?.let {
                        widgetIndex = it; updateFocusUi()
                    }
                    Zone.NOTIFICATIONS -> Unit
                }
                return true
            }
            event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                when (zone) {
                    Zone.TOGGLES -> if (toggleIndex < strip.ids.size - 1) {
                        toggleIndex++; updateFocusUi()
                    }
                    Zone.FAVORITES -> if (favIndex < favorites.size - 1) {
                        favIndex++; updateFocusUi()
                    }
                    Zone.WIDGETS -> widgets.sideways(widgetIndex, 1)?.let {
                        widgetIndex = it; updateFocusUi()
                    }
                    Zone.NOTIFICATIONS -> Unit
                }
                return true
            }
            event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN -> { moveVertically(true); return true }
            event.keyCode == KeyEvent.KEYCODE_DPAD_UP -> { moveVertically(false); return true }
            event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (event.repeatCount > 0) return true
                when (zone) {
                    Zone.NOTIFICATIONS ->
                        startActivity(Intent(this, NotificationsActivity::class.java))
                    Zone.TOGGLES -> activateToggle(toggleIndex)
                    Zone.WIDGETS -> widgets.activate(widgetIndex)
                    Zone.FAVORITES -> favorites.getOrNull(favIndex)?.let { repo.launch(it) }
                }
                return true
            }
            event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || event.keyCode == KeyEvent.KEYCODE_HEADSETHOOK -> {
                music.playPause()
                return true
            }
            event.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT -> {
                music.next(); return true
            }
            event.keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                music.previous(); return true
            }
            event.keyCode == KeyEvent.KEYCODE_POUND ||
                event.keyCode == KeyEvent.KEYCODE_STAR -> {
                ActionExecutor.execute(this, Prefs.ACTION_SEARCH); return true
            }
            event.keyCode == KeyEvent.KEYCODE_0 -> {
                // Diagnostic touches, accessible même D-pad inopérant.
                Keys.showDiagnostic(this); return true
            }
            event.keyCode in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> {
                if (prefs.numericShortcuts) {
                    val index = event.keyCode - KeyEvent.KEYCODE_1
                    favorites.getOrNull(index)?.let { repo.launch(it); return true }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun dp(value: Int): Int = SymbianUi.dp(this, value)

    companion object {
        /** The home screen while it is in front, for the helper service. */
        var resumed: HomeActivity? = null
            private set

        // Touches dont la répétition par maintien reste active.
        private val REPEAT_KEYS = intArrayOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE
        )
    }
}
