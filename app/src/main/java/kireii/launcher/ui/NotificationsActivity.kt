package kireii.launcher.ui

import kireii.launcher.L
import kireii.launcher.R

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import kireii.launcher.system.DeviceToggles
import kireii.launcher.system.Notifs
import kireii.launcher.music.NotifItem
import kireii.launcher.prefs.Prefs
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Écran Notifications façon Symbian : liste navigable aux flèches,
 * OK ouvre la notification, touche Menu pour effacer.
 */
class NotificationsActivity : Activity() {

    private lateinit var prefs: Prefs
    private var appliedTheme: Int? = null
    private var appliedStyle: SymbianUi.Style? = null
    private lateinit var list: ListView
    private lateinit var adapter: NotifAdapter
    private lateinit var emptyText: TextView
    private lateinit var leftSoftText: TextView
    private lateinit var buttonRow: LinearLayout
    private lateinit var toggles: QuickToggles
    private lateinit var strip: ToggleStrip
    private var toggleIndex = 0
    private var switching = false
    private lateinit var deleteAllButton: TextView
    private var items: List<NotifItem> = emptyList()
    private lateinit var volumeRow: LinearLayout
    private lateinit var brightnessRow: LinearLayout
    private lateinit var volumeSlider: ValueSliderView
    private lateinit var brightnessSlider: ValueSliderView
    private lateinit var volumeValue: TextView
    private lateinit var brightnessValue: TextView
    private lateinit var brightnessNote: TextView
    private lateinit var hintText: TextView
    private var brightnessWarned = false
    private lateinit var carrierText: TextView
    private lateinit var connectionText: TextView
    private var lastNetworkAt = 0L
    private var selectedPos = 0
    private val keyRelease = KeyRelease(this)
    private var hasAccess = false
    private var loadedOnce = false

    private val handler = Handler(Looper.getMainLooper())
    private val refresher = object : Runnable {
        override fun run() {
            reload()
            handler.postDelayed(this, 3000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        SymbianUi.refreshTheme(this, prefs)
        appliedTheme = SymbianUi.currentThemeBase()
        appliedStyle = SymbianUi.style
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        Notifs.reconnect(this)
        if (SymbianUi.closeInternalScreens) {
            finish()
            return
        }
        switching = false
        strip.show(prefs.notificationToggles())
        strip.view.visibility = if (strip.ids.isEmpty()) View.GONE else View.VISIBLE
        toggleIndex = toggleIndex.coerceIn(0, (strip.ids.size - 1).coerceAtLeast(0))
        refreshToggles()
        SymbianUi.applyBrightness(this, prefs)
        if (::list.isInitialized && currentFocus == null) list.post { list.requestFocus() }
        SymbianUi.refreshTheme(this, prefs)
        if (appliedTheme != SymbianUi.currentThemeBase() || appliedStyle != SymbianUi.style) {
            recreate()
            return
        }
        reload()
        handler.removeCallbacks(refresher)
        handler.postDelayed(refresher, 3000L)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresher)
        toggles.release()
    }

    // Touche Home ou ouverture d'une notification : fermer l'écran pour
    // ne laisser que l'accueil dans la tâche (dialogue Keitai sinon).
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // A quick option may open an Android screen; Back returns here.
        if (switching) return
        SymbianUi.closeInternalScreens = true
        finish()
    }

    private fun buildUi() {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SymbianUi.screenBackground())
        }

        val titleBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = SymbianUi.barDrawable()
            setPadding(dp(8), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        titleBar.addView(SymbianUi.text(this, Cute.title(this, "Notifications", Cute.NOTIFICATIONS), 16f, bold = true))
        SymbianUi.applyBar(titleBar)
        column.addView(titleBar)

        // Opérateur et mode de connexion, en plus de l'accueil qui les
        // conserve dans sa barre d'état. Ligne informative non focusable :
        // elle ne s'interpose pas dans la navigation D-pad (volume,
        // luminosité, liste). Opérateur tronquable, mode dans un slot
        // fixe à droite, jamais tronqué (« Wi-Fi · 4G » entier).
        val networkRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            background = SymbianUi.panelDrawable(false)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(dp(6), dp(6), dp(6), 0)
            }
        }
        // Libellé à largeur libre : une largeur fixe de 64 dp le
        // faisait déborder sur l'opérateur avec la grande police du
        // Keitai (« RéseBouygues »). Seul l'opérateur, en poids 1,
        // se tronque proprement.
        networkRow.addView(
            SymbianUi.text(this, L.s(R.string.s_reseau), 13f, SymbianUi.TEXT_DIM, bold = true).apply {
                maxLines = 1
            },
            LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }
        )
        carrierText = SymbianUi.text(this, "", 13f, bold = true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        networkRow.addView(
            carrierText,
            LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(8) }
        )
        connectionText = SymbianUi.text(
            this, "", 13f, bold = true, gravity = Gravity.END
        ).apply {
            maxLines = 1
            // Slot fixe réservé : le mode ne bouge pas et n'est jamais
            // tronqué, seul l'opérateur cède la place.
            minWidth = dp(96)
        }
        networkRow.addView(connectionText, LinearLayout.LayoutParams(-2, -2))
        SymbianUi.applyPanel(networkRow, false)
        column.addView(networkRow)

        toggles = QuickToggles(this, prefs) {
            if (!isFinishing && !isDestroyed) refreshToggles()
        }
        strip = ToggleStrip(this, prefs, toggles) { index ->
            toggleIndex = index
            strip.view.requestFocus()
            activateToggle()
        }
        strip.view.isFocusable = true
        strip.view.isFocusableInTouchMode = true
        strip.view.setOnFocusChangeListener { _, _ -> refreshToggles() }
        column.addView(strip.view, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(4), dp(4), dp(4), 0)
        })

        // Volume et luminosité, adaptés au thème, flèches gauche/droite
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(2))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        volumeSlider = ValueSliderView(this)
        volumeValue = SymbianUi.text(this, "", 13f, bold = true, gravity = Gravity.END)
        volumeRow = controlRow(SakuraArt.SPEAKER, R.string.b_volume, volumeSlider, volumeValue)
        brightnessSlider = ValueSliderView(this)
        brightnessValue = SymbianUi.text(this, "", 13f, bold = true, gravity = Gravity.END)
        brightnessRow = controlRow(SakuraArt.BRIGHTNESS, R.string.r_brightness_title, brightnessSlider, brightnessValue)
        SymbianUi.applyPanel(volumeRow, false)
        SymbianUi.applyPanel(brightnessRow, false)
        controls.addView(volumeRow)
        controls.addView(brightnessRow)
        // Without permission only the launcher itself gets brighter or darker.
        brightnessNote = actionButton(L.s(R.string.r_brightness_allow)) { allowBrightness() }
        brightnessNote.textSize = 12f
        brightnessNote.visibility = View.GONE
        controls.addView(brightnessNote)
        column.addView(controls)

        val content = android.widget.FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        list = ListView(this).apply {
            divider = null
            selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            isFocusable = true
            isFocusableInTouchMode = true
            SymbianUi.scrollbar(this)
            setOnItemClickListener { _, _, position, _ -> openItem(position) }
            // A finger held down; the OK key is handled in dispatchKeyEvent.
            setOnItemLongClickListener { _, _, position, _ ->
                selectedPos = position
                highlight()
                showOptions()
                true
            }
            setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long
                ) {
                    selectedPos = position
                    highlight()
                }

                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            })
        }
        adapter = NotifAdapter()
        list.adapter = adapter
        content.addView(list, android.widget.FrameLayout.LayoutParams(-1, -1))
        emptyText = SymbianUi.text(this, "", 15f, gravity = Gravity.CENTER).apply {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            visibility = View.GONE
        }
        content.addView(
            emptyText,
            android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)
        )
        column.addView(content)

        // Boutons de suppression, atteignables avec la flèche bas
        // depuis la dernière notification.
        buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        deleteAllButton = actionButton(L.s(R.string.s_tout_effacer)) { deleteAll() }
        SymbianUi.applyPanel(deleteAllButton, false)
        buttonRow.addView(deleteAllButton, LinearLayout.LayoutParams(0, -2, 1f))
        column.addView(buttonRow)

        val softBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = SymbianUi.barDrawable()
            setPadding(dp(8), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        leftSoftText = SymbianUi.text(this, L.s(R.string.s_ouvrir), 14f, bold = true)
        hintText = SymbianUi.text(
            this, L.s(R.string.c_ok_options), 11f, SymbianUi.TEXT_DIM, gravity = Gravity.CENTER
        ).apply { maxLines = 1 }
        val back = SymbianUi.text(this, L.s(R.string.s_retour), 14f, bold = true, gravity = Gravity.END)
        leftSoftText.setOnClickListener { onLeftSoft() }
        back.setOnClickListener { finish() }
        softBar.addView(leftSoftText, LinearLayout.LayoutParams(0, -2, 1f))
        softBar.addView(hintText, LinearLayout.LayoutParams(0, -2, 1f))
        softBar.addView(back, LinearLayout.LayoutParams(0, -2, 1f))
        SymbianUi.applyBar(softBar)
        column.addView(softBar)

        setContentView(column)
    }

    private fun controlRow(
        picture: Array<String>, label: Int, slider: ValueSliderView, value: TextView
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        isFocusableInTouchMode = true
        background = SymbianUi.panelDrawable(false)
        setPadding(dp(8), dp(6), dp(8), dp(6))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(4)
        }
        contentDescription = L.s(label)
        addView(
            View(this@NotificationsActivity).apply {
                background = SakuraArt.icon(picture) { SymbianUi.PANEL_TEXT }
            },
            LinearLayout.LayoutParams(dp(24), dp(24)).apply { rightMargin = dp(8) }
        )
        slider.layoutParams = LinearLayout.LayoutParams(0, dp(24), 1f)
        addView(slider)
        value.maxLines = 1
        value.layoutParams = LinearLayout.LayoutParams(dp(64), -2)
        addView(value)
        setOnFocusChangeListener { view, hasFocus ->
            SymbianUi.applyPanel(view, hasFocus)
            slider.highlighted = hasFocus
        }
    }

    private fun refreshToggles() {
        val here = strip.view.isFocused
        strip.refresh(if (here) toggleIndex else -1)
        // Pictures have no name of their own, so the bar says what they are.
        val hint = strip.describe(toggleIndex).takeIf { here && prefs.toggleIcons }
            ?: L.s(R.string.c_ok_options)
        if (::hintText.isInitialized && hintText.text != hint) hintText.text = hint
    }

    private fun activateToggle() {
        val id = strip.ids.getOrNull(toggleIndex) ?: return
        switching = true
        // Only for the screen this very press opens, not for a later Home key.
        handler.postDelayed({ switching = false }, 1500L)
        toggles.activate(id)
    }

    /** Arrow and OK keys while the quick options have the focus. */
    private fun toggleKey(keyCode: Int): Boolean {
        val columns = strip.columns
        val last = strip.ids.size - 1
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (toggleIndex > 0) toggleIndex--
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (toggleIndex < last) toggleIndex++
            KeyEvent.KEYCODE_DPAD_UP -> if (toggleIndex >= columns) toggleIndex -= columns
            KeyEvent.KEYCODE_DPAD_DOWN ->
                if (toggleIndex / columns < last / columns) {
                    toggleIndex = (toggleIndex + columns).coerceAtMost(last)
                } else {
                    volumeRow.requestFocus()
                }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> activateToggle()
            else -> return false
        }
        refreshToggles()
        return true
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.firstOrNull() ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) toggles.onPermissionGranted(requestCode)
    }

    private fun audioManager() =
        getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager

    private fun refreshControls() {
        if (!::volumeSlider.isInitialized) return
        val am = audioManager()
        val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
        val vol = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        volumeSlider.fraction = if (max > 0) vol.toFloat() / max else 0f
        val volText = "${if (max > 0) vol * 100 / max else 0} %"
        if (volumeValue.text != volText) volumeValue.text = volText
        val brightness = if (prefs.brightness >= 0) prefs.brightness else try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        } catch (_: Exception) { 128 }
        brightnessSlider.fraction = brightness / 255f
        // Le cran « Auto » doit rester affiché, pas être écrasé par le
        // pourcentage système au rafraîchissement suivant.
        val brightText = if (prefs.brightness < 0) {
            "Auto"
        } else {
            "${brightness * 100 / 255} %"
        }
        if (brightnessValue.text != brightText) {
            brightnessValue.text = brightText
        }
        if (::brightnessNote.isInitialized) {
            val systemAllowed = Compat.canWriteSettings(this)
            brightnessNote.visibility =
                if (systemAllowed) View.GONE else View.VISIBLE
        }
    }

    private fun adjustVolume(delta: Int) {
        try {
            val am = audioManager()
            val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
            val vol = (am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) + delta)
                .coerceIn(0, max)
            // Peut lever SecurityException (Ne pas déranger) : ne pas crasher.
            am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, vol, 0)
        } catch (_: Exception) {
        }
        refreshControls()
    }

    /** Android's own screen, or the command for phones that do not have it. */
    private fun allowBrightness() {
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.r_brightness_title))
            .setMessage(L.s(R.string.r_brightness_help, packageName))
            .setPositiveButton(L.s(R.string.w_open)) { _, _ ->
                switching = true
                handler.postDelayed({ switching = false }, 1500L)
                if (!Compat.openWriteSettings(this)) {
                    switching = false
                    Toast.makeText(this, L.s(R.string.r_screen_missing), Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(L.s(R.string.s_annuler), null)
            .show()
    }

    private fun adjustBrightness(delta: Int) {
        val current = if (prefs.brightness >= 0) prefs.brightness else try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        } catch (_: Exception) { 128 }
        if (delta < 0 && current <= 23) {
            // Cran sous le minimum : retour au réglage système.
            prefs.brightness = -1
            val attrs = window.attributes
            attrs.screenBrightness =
                android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = attrs
            // Curseur sur la valeur système réelle, pas à zéro :
            // « Auto » ne doit pas afficher une position fausse.
            val system = try {
                Settings.System.getInt(
                    contentResolver, Settings.System.SCREEN_BRIGHTNESS
                )
            } catch (_: Exception) { 128 }
            brightnessSlider.fraction = system / 255f
            brightnessValue.text = "Auto"
            refreshControls()
            return
        }
        val next = (current + delta * 13).coerceIn(10, 255)
        prefs.brightness = next
        // Effet immédiat et certain : la fenêtre du launcher. C'est
        // le repli quand l'écriture système est refusée, et il est
        // étiqueté comme tel (note sous le curseur + message).
        val attrs = window.attributes
        attrs.screenBrightness = next / 255f
        window.attributes = attrs
        var systemApplied = false
        if (Compat.canWriteSettings(this)) {
            systemApplied = try {
                Settings.System.putInt(
                    contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                ) && Settings.System.putInt(
                    contentResolver, Settings.System.SCREEN_BRIGHTNESS, next
                )
            } catch (_: Exception) { false }
        }
        if (!systemApplied && !brightnessWarned) {
            brightnessWarned = true
            Toast.makeText(
                this,
                L.s(R.string.s_luminosite_du_launcher_seul_reglage_syst),
                Toast.LENGTH_LONG
            ).show()
        }
        brightnessSlider.fraction = next / 255f
        brightnessValue.text = "${next * 100 / 255} %"
        refreshControls()
    }

    private fun actionButton(label: String, action: () -> Unit): TextView =
        SymbianUi.text(this, label, 14f, bold = true, gravity = Gravity.CENTER).apply {
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = SymbianUi.panelDrawable(false)
            isFocusable = true
            isFocusableInTouchMode = true
            setOnClickListener { action() }
            // A view that takes the focus on touch would spend the first tap on that.
            setOnTouchListener { view, event ->
                if (event.actionMasked == android.view.MotionEvent.ACTION_UP &&
                    event.x >= 0 && event.x < view.width && event.y >= 0 && event.y < view.height
                ) view.performClick()
                true
            }
            setOnFocusChangeListener { view, hasFocus ->
                SymbianUi.applyPanel(view, hasFocus)
            }
        }

    private fun deleteSelected() {
        val item = items.getOrNull(selectedPos) ?: return
        deleteItem(item)
    }

    private fun deleteItem(item: kireii.launcher.music.NotifItem) {
        if (!item.clearable) {
            Toast.makeText(this, L.s(R.string.s_cette_notification_ne_peut_pas_etre_effa), Toast.LENGTH_SHORT).show()
            return
        }
        Notifs.cancel(item)
        handler.postDelayed({ reload() }, 400L)
    }

    private fun deleteAll() {
        Notifs.cancelAll()
        handler.postDelayed({
            reload()
            if (items.any { !it.clearable }) {
                Toast.makeText(this, L.s(R.string.u_notifs_stay), Toast.LENGTH_LONG).show()
            }
        }, 400L)
    }

    /**
     * Opérateur + mode de connexion, relus au plus toutes les 10 s
     * (le sondage notifications tourne toutes les 3 s). Même source
     * que l'accueil, permission et diagnostic inchangés.
     */
    private fun refreshNetwork() {
        if (!::carrierText.isInitialized) return
        val nowMs = System.currentTimeMillis()
        if (lastNetworkAt != 0L && nowMs - lastNetworkAt < 10000L) return
        lastNetworkAt = nowMs
        val status = NetworkStatus.read(this)
        val carrier = status.carrier.ifEmpty { L.s(R.string.s_aucun_operateur) }
        if (carrierText.text != carrier) carrierText.text = carrier
        val connection = status.connectionLabel.ifEmpty { L.s(R.string.s_hors_ligne) }
        if (connectionText.text != connection) connectionText.text = connection
    }

    private fun reload() {
        refreshToggles()
        val focusedRow = when (currentFocus) {
            strip.view -> strip.view
            volumeRow -> volumeRow
            brightnessRow -> brightnessRow
            brightnessNote -> brightnessNote
            else -> null
        }
        refreshControls()
        refreshNetwork()
        val accessNow = Notifs.hasAccess(this)
        Notifs.refresh()
        // Sondage de 3 s : si ni l'accès ni la liste (même référence,
        // le service ne la remplace qu'en cas de vrai changement) n'ont
        // bougé, ne pas reconstruire l'adaptateur ni voler le focus.
        if (loadedOnce && accessNow == hasAccess &&
            Notifs.items === items
        ) return
        hasAccess = accessNow
        loadedOnce = true
        // Suivre la notification sélectionnée par sa clé : une arrivée
        // en tête de liste ne doit pas déplacer la sélection sur une
        // autre notification (risque d'ouvrir/effacer la mauvaise).
        val selectedKey = items.getOrNull(selectedPos)?.key
        items = if (hasAccess) Notifs.items else emptyList()
        val followed = if (selectedKey != null) {
            items.indexOfFirst { it.key == selectedKey }
        } else -1
        if (followed >= 0) selectedPos = followed
        if (selectedPos >= items.size) selectedPos = (items.size - 1).coerceAtLeast(0)
        adapter.notifyDataSetChanged()
        if (focusedRow != null && currentFocus != focusedRow) {
            focusedRow.requestFocus()
        }
        emptyText.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        emptyText.text = when {
            !hasAccess ->
                L.s(R.string.s_acces_aux_notifications_non_autorise_n_n) +
                    L.s(R.string.s_appuyez_sur_la_touche_programmable_gauch_2)
            !Notifs.connected ->
                L.s(R.string.s_service_de_notifications_en_cours_de_dem)
            else -> Cute.title(this, L.s(R.string.s_aucune_notification), Cute.QUIET)
        }
        leftSoftText.text = if (hasAccess) L.s(R.string.s_ouvrir) else L.s(R.string.s_autoriser)
        buttonRow.visibility =
            if (hasAccess && items.isNotEmpty()) View.VISIBLE else View.GONE
        val buttonFocused = currentFocus == deleteAllButton
        list.post {
            if (focusedRow == null && (!buttonFocused || items.isEmpty())) {
                list.requestFocus()
            }
            if (items.isNotEmpty()) SymbianUi.moveSelection(list, selectedPos)
            highlight()
        }
    }

    private fun highlight() {
        for (i in 0 until list.childCount) {
            val position = list.firstVisiblePosition + i
            mark(list.getChildAt(i), position == selectedPos)
        }
    }

    /** The cursor. A title that is too long moves along under it. */
    private fun mark(row: View, selected: Boolean) {
        SymbianUi.highlightRow(row, selected)
        val texts = (row as ViewGroup).getChildAt(1) as ViewGroup
        SymbianUi.oneLine(texts.getChildAt(0) as TextView, selected)
    }

    private fun onLeftSoft() {
        if (!hasAccess) {
            DeviceToggles.showSetup(this)
            handler.postDelayed({ reload() }, 1000L)
        } else {
            openItem(selectedPos)
        }
    }

    private fun openItem(position: Int) {
        val item = items.getOrNull(position) ?: return
        openItem(item)
    }

    private fun openItem(item: NotifItem) {
        val intent = item.contentIntent
        if (intent == null) {
            Toast.makeText(this, L.s(R.string.s_cette_notification_ne_s_ouvre_pas), Toast.LENGTH_SHORT).show()
            return
        }
        try {
            intent.send()
            Notifs.opened(item)
            finish()
        } catch (_: Exception) {
            Toast.makeText(this, L.s(R.string.s_impossible_d_ouvrir_cette_notification), Toast.LENGTH_SHORT).show()
        }
    }

    private fun showOptions() {
        val item = items.getOrNull(selectedPos) ?: return
        val labels = mutableListOf(L.s(R.string.s_ouvrir))
        labels.add(L.s(R.string.r_delete))
        labels.add(L.s(R.string.s_tout_effacer))
        SymbianUi.alert(this)
            .setTitle(item.title)
            .setItems(labels.toTypedArray()) { _, which ->
                when (labels[which]) {
                    // L'élément capturé à l'ouverture du menu, pas la
                    // position courante (la liste se rafraîchit toutes
                    // les 3 s, menu ouvert ou non).
                    L.s(R.string.s_ouvrir) -> openItem(item)
                    L.s(R.string.r_delete) -> deleteItem(item)
                    L.s(R.string.s_tout_effacer) -> deleteAll()
                }
            }
            .show()
    }

    /** Up at the very top goes to the bottom, down at the bottom to the top. */
    private fun goRound(keyCode: Int): Boolean {
        val toggles = strip.ids.isNotEmpty()
        val atTop = if (toggles) strip.view.isFocused && toggleIndex < strip.columns
            else currentFocus == volumeRow
        val bottom = when {
            items.isNotEmpty() -> deleteAllButton
            brightnessNote.visibility == View.VISIBLE -> brightnessNote
            else -> brightnessRow
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP && atTop) {
            bottom.requestFocus()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && currentFocus == bottom) {
            if (toggles) {
                toggleIndex = 0
                strip.view.requestFocus()
            } else volumeRow.requestFocus()
            return true
        }
        return false
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Keys.record(event)
        Keys.canonical(event)?.let { return dispatchKeyEvent(it) }
        // Touche maintenue : pas de rafale (ouvrir, effacer, options).
        // Les flèches gardent leur répétition (liste et sliders).
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount > 0 &&
            event.keyCode !in intArrayOf(
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_MUTE
            )
        ) return true
        if (prefs.isLeftSoftKey(event)) return keyRelease.handle(event) { onLeftSoft() }
        if (event.keyCode == KeyEvent.KEYCODE_MENU) {
            return keyRelease.handle(event) { showOptions() }
        }
        // OK on a notification opens its options, however long it is held. The
        // list's own long press gets lost whenever a notification arrives.
        if (event.keyCode in OK_KEYS && items.isNotEmpty() && onList()) {
            return keyRelease.handle(event) { showOptions() }
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            goRound(event.keyCode)
        ) return true
        if (event.action == KeyEvent.ACTION_DOWN && strip.view.isFocused &&
            toggleKey(event.keyCode)
        ) return true
        if (event.action == KeyEvent.ACTION_DOWN && currentFocus == volumeRow) {
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP && strip.ids.isNotEmpty()) {
                toggleIndex = (strip.ids.size - 1) / strip.columns * strip.columns
                strip.view.requestFocus()
                return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                brightnessRow.requestFocus()
                return true
            }
        }
        if (event.action == KeyEvent.ACTION_DOWN && currentFocus == brightnessRow &&
            event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN &&
            brightnessNote.visibility == View.VISIBLE
        ) {
            brightnessNote.requestFocus()
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && currentFocus == brightnessNote &&
            event.keyCode == KeyEvent.KEYCODE_DPAD_UP
        ) {
            brightnessRow.requestFocus()
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && currentFocus == brightnessRow &&
            event.keyCode == KeyEvent.KEYCODE_DPAD_UP
        ) {
            volumeRow.requestFocus()
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            when {
                prefs.isRightSoftKey(event) -> {
                    finish(); return true
                }
                event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN &&
                    currentFocus == list && items.isNotEmpty() &&
                    selectedPos >= items.size - 1 -> {
                    deleteAllButton.requestFocus(); return true
                }
                event.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
                    currentFocus == deleteAllButton -> {
                    list.requestFocus()
                    if (items.isNotEmpty()) SymbianUi.moveSelection(list, selectedPos)
                    return true
                }
                (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    event.keyCode == KeyEvent.KEYCODE_ENTER) &&
                    currentFocus == deleteAllButton -> {
                    currentFocus?.performClick(); return true
                }
                (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
                    event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) &&
                    (currentFocus == volumeRow || currentFocus == brightnessRow) -> {
                    val delta = if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                    if (currentFocus == volumeRow) adjustVolume(delta)
                    else adjustBrightness(delta)
                    return true
                }
                event.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
                    currentFocus == list && selectedPos <= 0 -> {
                    if (brightnessNote.visibility == View.VISIBLE) brightnessNote.requestFocus()
                    else brightnessRow.requestFocus()
                    return true
                }
                event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN &&
                    (currentFocus == brightnessRow || currentFocus == brightnessNote) -> {
                    list.requestFocus()
                    if (items.isNotEmpty()) SymbianUi.moveSelection(list, selectedPos)
                    return true
                }
                (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    event.keyCode == KeyEvent.KEYCODE_ENTER) &&
                    (currentFocus == brightnessNote ||
                        currentFocus == brightnessRow && !Compat.canWriteSettings(this)) -> {
                    allowBrightness()
                    return true
                }
                event.keyCode == KeyEvent.KEYCODE_DEL -> {
                    deleteSelected(); return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /** The cursor is on a notification, not on a button or a slider. */
    private fun onList() = currentFocus.let {
        it != strip.view && it != volumeRow && it != brightnessRow &&
            it != brightnessNote && it != deleteAllButton
    }

    private inner class NotifAdapter : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): NotifItem = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val item = items[position]
            val row = (convertView as? LinearLayout) ?: LinearLayout(this@NotificationsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(6), dp(8), dp(6))
                addView(ImageView(this@NotificationsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                })
                val texts = LinearLayout(this@NotificationsActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(10) }
                }
                texts.addView(SymbianUi.text(this@NotificationsActivity, "", 15f, bold = true).apply {
                    setSingleLine(true)
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
                texts.addView(
                    SymbianUi.text(this@NotificationsActivity, "", 12f, SymbianUi.TEXT_DIM).apply {
                        maxLines = 2
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    }
                )
                texts.addView(
                    SymbianUi.text(this@NotificationsActivity, "", 11f, SymbianUi.TEXT_DIM).apply {
                        maxLines = 1
                    }
                )
                addView(texts)
            }
            // Hauteur libre (minimum 80 dp) : avec l'interligne 1.3 et les
            // marges verticales, titre + texte sur 2 lignes + ligne
            // application/heure dépassent 80 dp et seraient rognés.
            row.minimumHeight = dp(80)
            row.layoutParams = AbsListView.LayoutParams(-1, -2)
            (row.getChildAt(0) as ImageView).setImageDrawable(item.icon)
            val texts = row.getChildAt(1) as LinearLayout
            (texts.getChildAt(0) as TextView).text = item.title
            (texts.getChildAt(1) as TextView).text = item.text
            (texts.getChildAt(2) as TextView).text =
                "${item.appLabel} — ${formatTime(item.postTime)}" +
                    if (item.clearable) "" else " · " + L.s(R.string.u_notif_fixed)
            mark(row, position == selectedPos)
            return row
        }
    }

    private fun formatTime(postTime: Long): String {
        val now = System.currentTimeMillis()
        val pattern = if (now - postTime < 24 * 60 * 60 * 1000L) "HH:mm" else "dd/MM HH:mm"
        return SimpleDateFormat(pattern, kireii.launcher.L.locale()).format(Date(postTime))
    }

    private fun dp(value: Int): Int = SymbianUi.dp(this, value)

    private companion object {
        val OK_KEYS = intArrayOf(
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER
        )
    }
}
