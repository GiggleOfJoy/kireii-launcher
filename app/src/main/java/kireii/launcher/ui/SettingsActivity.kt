package kireii.launcher.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.apps.ActionExecutor
import kireii.launcher.apps.AppRepository
import kireii.launcher.apps.IconPackManager
import kireii.launcher.apps.KireiiIcons
import kireii.launcher.prefs.Prefs
import kireii.launcher.system.DeviceToggles
import kireii.launcher.system.Alarms
import kireii.launcher.system.Backup
import kireii.launcher.system.FileCopies
import kireii.launcher.system.HelperService
import kireii.launcher.system.MagicSounds
import kireii.launcher.system.NotificationSounds
import kireii.launcher.system.PhoneSound
import kireii.launcher.system.Ringtones
import kireii.launcher.system.Vibes
import kireii.launcher.system.OutsideScreen
import kireii.launcher.system.OutsideTexts
import kireii.launcher.system.PhoneScreens
import kireii.launcher.system.SoundControl
import kireii.launcher.system.SoundFiles

/** Settings of the launcher in groups, for the arrow keys and OK. */
class SettingsActivity : Activity() {

    private class Group(val title: Int, val hint: Int, val items: List<Item>)
    /** With a [sound], the row is a slider for how loud that one is. */
    private data class Item(
        val title: String, val value: String, val sound: String = "",
        /** A heading, or a line that only explains; the cursor passes over it. */
        val fixed: Fixed = Fixed.NO, val action: () -> Unit
    )
    private enum class Fixed { NO, HEADING, NOTE }

    private fun heading(title: Int) = Item(L.s(title), "", fixed = Fixed.HEADING) {}
    private fun note(text: Int) = Item(L.s(text), "", fixed = Fixed.NOTE) {}

    private lateinit var prefs: Prefs
    private var appliedTheme: Int? = null
    private var appliedStyle: SymbianUi.Style? = null
    private lateinit var list: ListView
    private lateinit var adapter: SettingsAdapter
    private lateinit var titleText: TextView
    /** The rows on screen: the groups, or the settings of the open group. */
    private var items: List<Item> = emptyList()
    private var selectedPos = 0
    /** Title of the open group, 0 on the first page. */
    private var openGroup = 0
    /** Where the cursor goes on the next page. */
    private var cursorOn: String? = null
    private var leavingForInternalScreen = false
    private var pendingSystemWallpaper = false
    private var searching = false
    private lateinit var searchBox: android.widget.EditText
    private val keyRelease = KeyRelease(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        SymbianUi.refreshTheme(this, prefs)
        appliedTheme = SymbianUi.currentThemeBase()
        appliedStyle = SymbianUi.style
        savedInstanceState?.let {
            // The number behind a title may be another one after an update.
            openGroup = resources.getIdentifier(
                it.getString("group", ""), "string",
                resources.getResourcePackageName(R.string.r_group_look)
            )
            selectedPos = it.getInt("position")
        } ?: run {
            openGroup = intent.getStringExtra(EXTRA_GROUP)?.let { name -> PAGES[name] } ?: 0
        }
        buildUi()
        savedInstanceState?.getString("search")?.let {
            val position = selectedPos
            searching = true
            searchBox.visibility = View.VISIBLE
            list.isFocusable = false
            searchBox.setText(it)
            selectedPos = position
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (openGroup != 0) {
            outState.putString("group", resources.getResourceEntryName(openGroup))
        }
        if (searching) outState.putString("search", searchBox.text.toString())
        outState.putInt("position", selectedPos)
    }

    private fun open(group: Group) {
        openPage(group.title)
    }

    private fun openPage(title: Int) {
        openGroup = title
        selectedPos = 0
        rebuildItems()
        list.setSelection(0)
    }

    /** One step back: from the settings of a group to the groups. */
    private fun goBack() {
        if (searching) {
            if (searchBox.text.isEmpty()) stopSearch() else searchBox.setText("")
            return
        }
        if (openGroup == 0) {
            finish()
            return
        }
        MagicSounds.hush()
        cursorOn = L.s(openGroup)
        openGroup = PARENTS[openGroup] ?: 0
        rebuildItems()
    }

    @Deprecated("The only way below Android 13")
    override fun onBackPressed() = goBack()

    override fun onResume() {
        super.onResume()
        leavingForInternalScreen = false
        if (SymbianUi.closeInternalScreens) {
            finish()
            return
        }
        SymbianUi.applyBrightness(this, prefs)
        SymbianUi.refreshTheme(this, prefs)
        if (appliedTheme != SymbianUi.currentThemeBase() || appliedStyle != SymbianUi.style) {
            recreate()
            return
        }
        rebuildItems()
        if (searching) SearchBox.open(searchBox)
        else if (::list.isInitialized) list.post { list.requestFocus() }
    }

    // Touche Home ou écran système : fermer les réglages pour ne laisser
    // que l'accueil dans la tâche, sinon le Keitai affiche « Another App
    // is running. Display? » à l'appui sur Home. En revanche, un écran
    // dont on attend un résultat (sélecteur interne, Datafolder/galerie,
    // permission, rôle Home) doit garder les réglages dessous : Android
    // appelle aussi onUserLeaveHint() au lancement de ces écrans, et
    // finish() ici perdait définitivement l'image choisie dans
    // Datafolder avant même son retour.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!leavingForInternalScreen) {
            SymbianUi.closeInternalScreens = true
            finish()
        }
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
        titleText = SymbianUi.text(this, "", 16f, bold = true)
        titleBar.addView(titleText)
        SymbianUi.applyBar(titleBar)
        column.addView(titleBar)

        searchBox = SearchBox.create(this, L.s(R.string.b_search_settings)) {
            if (searching) { selectedPos = 0; rebuildItems() }
        }
        searchBox.visibility = View.GONE
        searchBox.setOnEditorActionListener { _, _, event ->
            // The keyboard's own OK; a key press is handled below.
            if (event == null) items.getOrNull(selectedPos)?.action?.invoke()
            true
        }
        column.addView(searchBox, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(6), dp(6), dp(6), dp(2))
        })
        window.setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        )
        Compat.keepAboveKeyboard(window, column)

        list = ListView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            divider = null
            selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            isFocusable = true
            isFocusableInTouchMode = true
            SymbianUi.scrollbar(this)
            setOnItemClickListener { _, _, position, _ -> items.getOrNull(position)?.action?.invoke() }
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
        adapter = SettingsAdapter()
        list.adapter = adapter
        column.addView(list)

        val softBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = SymbianUi.barDrawable()
            setPadding(dp(8), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        val select = SymbianUi.text(this, L.s(R.string.s_choisir), 14f, bold = true)
        val hint = SymbianUi.text(this, "OK", 12f, SymbianUi.TEXT_DIM, gravity = Gravity.CENTER)
        val back = SymbianUi.text(this, L.s(R.string.s_retour), 14f, bold = true, gravity = Gravity.END)
        select.setOnClickListener { items.getOrNull(selectedPos)?.action?.invoke() }
        back.setOnClickListener { goBack() }
        softBar.addView(select, LinearLayout.LayoutParams(0, -2, 1f))
        softBar.addView(hint, LinearLayout.LayoutParams(0, -2, 1f))
        softBar.addView(back, LinearLayout.LayoutParams(0, -2, 1f))
        SymbianUi.applyBar(softBar)
        column.addView(softBar)

        setContentView(column)
    }

    private fun highlight() {
        for (i in 0 until list.childCount) {
            val position = list.firstVisiblePosition + i
            SymbianUi.highlightRow(list.getChildAt(i), position == selectedPos)
        }
    }

    private fun rebuildItems() {
        SymbianUi.refreshTheme(this, prefs)
        if (appliedTheme != SymbianUi.currentThemeBase() || appliedStyle != SymbianUi.style) {
            recreate()
            return
        }
        val groups = listOfNotNull(
            Group(R.string.r_group_look, R.string.r_group_look_hint, listOfNotNull(
                Item(L.s(R.string.s_theme), themeLabel()) { chooseTheme() },
                Item(L.s(R.string.u_light_from), timeLabel(prefs.lightFrom)) {
                    chooseTime(L.s(R.string.u_light_from), prefs.lightFrom, prefs.darkFrom) {
                        prefs.lightFrom = it
                    }
                }.takeIf { prefs.themeStyle == Prefs.THEME_SAKURA_AUTO },
                Item(L.s(R.string.u_dark_from), timeLabel(prefs.darkFrom)) {
                    chooseTime(L.s(R.string.u_dark_from), prefs.darkFrom, prefs.lightFrom) {
                        prefs.darkFrom = it
                    }
                }.takeIf { prefs.themeStyle == Prefs.THEME_SAKURA_AUTO },
                Item(L.s(R.string.s_fond_d_ecran), wallpaperModeLabel()) { chooseWallpaper() },
                Item(L.s(R.string.s_fond_depuis_la_galerie), L.s(R.string.s_choisir_une_image)) { pickWallpaperImage() },
                Item(L.s(R.string.s_cadrage_du_fond), wallpaperFitLabel()) { chooseWallpaperFit() },
                pick(R.string.k_motion, Prefs.MOTIONS, prefs.motion) { prefs.motion = it },
                pick(R.string.k_see_through, Prefs.SEE_THROUGH.mapIndexed { i, label -> "$i" to label },
                    prefs.seeThrough.toString()) { prefs.seeThrough = it.toInt() },
                Item(L.s(R.string.s_pack_d_icones), iconPackLabel()) { chooseIconPack() },
                Item(L.s(R.string.s_taille_des_icones), sizeLabel(prefs.iconSize)) {
                    chooseFrom(L.s(R.string.s_taille_des_icones), listOf(L.s(R.string.s_petite), L.s(R.string.s_normale), L.s(R.string.s_grande))) {
                        prefs.iconSize = listOf(L.s(R.string.s_petite), L.s(R.string.s_normale), L.s(R.string.s_grande)).indexOf(it); rebuildItems()
                    }
                },
                Item(L.s(R.string.s_taille_des_textes), sizeLabel(prefs.textSize)) {
                    chooseFrom(L.s(R.string.s_taille_des_textes), listOf(L.s(R.string.s_petite), L.s(R.string.s_normale), L.s(R.string.s_grande))) {
                        prefs.textSize = listOf(L.s(R.string.s_petite), L.s(R.string.s_normale), L.s(R.string.s_grande)).indexOf(it); rebuildItems()
                    }
                },
                Item(L.s(R.string.k_accents), yesNo(prefs.accents)) {
                    prefs.accents = !prefs.accents
                    recreate()
                }
            )),
            Group(R.string.r_group_home, R.string.r_group_home_hint, listOfNotNull(
                Item(L.s(R.string.s_applications_favorites), "${prefs.favorites().size} / ${Prefs.MAX_FAVORITES}") {
                    leavingForInternalScreen = true
                    startActivity(
                        Intent(this, AppPickerActivity::class.java)
                            .putExtra(AppPickerActivity.EXTRA_MODE, AppPickerActivity.MODE_FAVORITES)
                    )
                },
                pick(R.string.r_favorites_look, LOOKS, prefs.favoriteIcons.toString()) {
                    prefs.favoriteIcons = it.toBoolean()
                },
                Item(L.s(R.string.v_toggles_home), toggleShortcutsLabel()) {
                    chooseSeveral(
                        L.s(R.string.v_toggles_home), Prefs.TOGGLE_CATALOG,
                        if (prefs.showToggles) prefs.toggleShortcuts() else emptyList(), Prefs.MAX_TOGGLES
                    ) { prefs.setToggleShortcuts(it) }
                },
                Item(L.s(R.string.v_toggles_notif), chosenLabel(prefs.notificationToggles())) {
                    chooseSeveral(
                        L.s(R.string.v_toggles_notif), Prefs.TOGGLE_CATALOG,
                        prefs.notificationToggles(), Prefs.MAX_TOGGLES
                    ) { prefs.setNotificationToggles(it) }
                },
                pick(R.string.r_buttons_look, LOOKS, prefs.toggleIcons.toString()) {
                    prefs.toggleIcons = it.toBoolean()
                },
                Item(
                    L.s(R.string.r_buttons_place),
                    L.s(if (prefs.togglesAtBottom) R.string.r_place_bottom else R.string.s_sous_les_favoris)
                ) {
                    prefs.togglesAtBottom = !prefs.togglesAtBottom; rebuildItems()
                },
                Item(
                    L.s(R.string.v_widgets),
                    "${prefs.homeWidgets().size} / ${Prefs.WIDGETS.size}"
                ) {
                    chooseSeveral(
                        L.s(R.string.v_widgets), Prefs.WIDGETS, prefs.homeWidgets(), Prefs.WIDGETS.size
                    ) { prefs.setHomeWidgets(it) }
                },
                Item(
                    L.s(R.string.u_calendar_widget),
                    if (Prefs.WIDGET_CALENDAR in prefs.homeWidgets()) calendarViewLabel()
                    else L.s(R.string.s_masques)
                ) {
                    chooseFrom(
                        L.s(R.string.u_calendar_widget), Prefs.CALENDAR_VIEWS.map { L.s(it.second) }
                    ) { chosen ->
                        prefs.calendarView = Prefs.CALENDAR_VIEWS.first { L.s(it.second) == chosen }.first
                        // Choosing how it looks also means wanting to see it.
                        prefs.setHomeWidgets(prefs.homeWidgets() + Prefs.WIDGET_CALENDAR)
                        rebuildItems()
                    }
                },
                Item(
                    L.s(R.string.c_all_alarms),
                    yesNo(Alarms.canReadAll(this))
                ) {
                    SymbianUi.alert(this).setTitle(L.s(R.string.c_all_alarms))
                        .setMessage(L.s(R.string.c_all_alarms_help, packageName))
                        .setPositiveButton("OK", null).show()
                }.takeIf { Prefs.WIDGET_ALARM in prefs.homeWidgets() },
                Item(
                    L.s(R.string.clock_style_title),
                    if (prefs.clockAnalog) L.s(R.string.clock_analog)
                    else L.s(R.string.clock_digital)
                ) { chooseClockStyle() },
                Item(L.s(R.string.s_format_de_l_heure), if (prefs.clock24) L.s(R.string.s_24_h) else "12 h") {
                    chooseFrom(L.s(R.string.s_format_de_l_heure), listOf(L.s(R.string.s_24_h), "12 h")) {
                        prefs.clock24 = it == L.s(R.string.s_24_h); rebuildItems()
                    }
                },
                Item(L.s(R.string.s_afficher_la_date), yesNo(prefs.showDate)) {
                    prefs.showDate = !prefs.showDate; rebuildItems()
                },
                Item(L.s(R.string.s_afficher_la_meteo), yesNo(prefs.showWeather)) {
                    prefs.showWeather = !prefs.showWeather; rebuildItems()
                },
                Item(
                    L.s(R.string.s_ville_meteo_open_meteo),
                    prefs.weatherCityDisplay().ifEmpty { L.s(R.string.s_choisir_2) }
                ) { chooseWeatherCity() }
            )),
            Group(R.string.r_group_apps, R.string.r_group_apps_hint, listOfNotNull(
                Item(L.s(R.string.s_colonnes_du_menu), prefs.columns.toString()) {
                    chooseFrom(L.s(R.string.s_colonnes_du_menu), listOf("3", "4", "5")) {
                        prefs.columns = it.toInt(); rebuildItems()
                    }
                },
                pick(R.string.w_apps_look, APP_LOOKS, prefs.appNames.toString()) {
                    prefs.appNames = it.toBoolean()
                },
                Item(
                    L.s(R.string.u_all_apps),
                    prefs.hiddenApps().size.let { if (it > 0) L.s(R.string.u_n_hidden, it) else "" }
                ) {
                    leavingForInternalScreen = true
                    startActivity(
                        Intent(this, DrawerActivity::class.java)
                            .putExtra(DrawerActivity.EXTRA_ALL_APPS, true)
                    )
                },
                Item(L.s(R.string.x_open_apps), "") {
                    leavingForInternalScreen = true
                    startActivity(Intent(this, RecentAppsActivity::class.java))
                }
            )),
            Group(R.string.r_group_keys, R.string.r_group_keys_hint, listOfNotNull(
                Item(L.s(R.string.x_keys_title), prefs.keyBindings().size.toString()) { showKeyBindings() },
                Item(
                    L.s(R.string.x_keys_where),
                    if (prefs.keysEverywhere) L.s(R.string.x_keys_everywhere)
                    else L.s(R.string.x_keys_home)
                ) { toggleKeysEverywhere() },
                Item(L.s(R.string.s_touche_programmable_gauche), ActionExecutor.label(this, prefs.leftAction)) {
                    chooseSoftkeyAction(left = true)
                },
                Item(L.s(R.string.s_touche_programmable_droite), ActionExecutor.label(this, prefs.rightAction)) {
                    chooseSoftkeyAction(left = false)
                },
                pick(R.string.k_back_key, Prefs.BACK_KEYS, prefs.backKey) { prefs.backKey = it },
                Item(L.s(R.string.s_raccourcis_numeriques_1_9), yesNo(prefs.numericShortcuts)) {
                    prefs.numericShortcuts = !prefs.numericShortcuts; rebuildItems()
                },
                Item(L.s(R.string.s_codes_des_touches_programmables), softKeyCodesLabel()) {
                    chooseSoftKeyCodes()
                },
                Item(L.s(R.string.s_diag_touches_titre), L.s(R.string.s_diag_touches_valeur)) {
                    Keys.showDiagnostic(this)
                },
                Item(L.s(R.string.r_phone_keys), "") {
                    openPhoneScreen(PhoneScreens.CUSTOMIZE_KEYS)
                }.takeIf { PhoneScreens.exists(this, PhoneScreens.CUSTOMIZE_KEYS) },
                Item(L.s(R.string.r_phone_settings), "") {
                    openPhoneScreen(PhoneScreens.KYOCERA_SETTINGS)
                }.takeIf { PhoneScreens.exists(this, PhoneScreens.KYOCERA_SETTINGS) }
            )),
            *soundPages().toTypedArray(),
            Group(R.string.o_group, R.string.o_group_hint, listOfNotNull(
                pick(R.string.o_card, OutsideScreen.MODES, prefs.outsideMode) {
                    prefs.outsideMode = it
                },
                Item(
                    L.s(R.string.b_library),
                    (OutsideScreen.available(prefs).map { it.id } +
                        if (prefs.outsideBig) OutsideTexts.list(prefs).map { it.id } else emptyList())
                        .count { it in prefs.outsideEmotes }.let { "$it ♡" }
                ) {
                    leavingForInternalScreen = true
                    startActivity(Intent(this, OutsideLibraryActivity::class.java))
                }.takeIf { prefs.outsideMode != OutsideScreen.OFF },
                pick(
                    R.string.o_size, OutsideScreen.SIZES, if (prefs.outsideBig) "big" else "small"
                ) { prefs.outsideBig = it == "big" }.takeIf {
                    prefs.outsideMode != OutsideScreen.OFF
                },
                Item(L.s(R.string.o_check), "") { showOutsideCheck() }.takeIf {
                    prefs.outsideMode != OutsideScreen.OFF
                }
            )).takeIf { OutsideScreen.exists(this) },
            Group(R.string.r_group_notes, R.string.r_group_notes_hint, listOfNotNull(
                Item(
                    L.s(R.string.r_files),
                    when {
                        !prefs.keepFiles -> L.s(R.string.s_non)
                        FileCopies.allowed(this) -> L.s(R.string.s_oui)
                        else -> L.s(R.string.s_a_autoriser)
                    }
                ) { showFiles() },
                Item(
                    L.s(R.string.r_password),
                    L.s(if (prefs.filesPassword.isEmpty()) R.string.s_non else R.string.s_oui)
                ) { choosePassword() }.takeIf { prefs.keepFiles }
            )),
            Group(R.string.c_group_backup, R.string.c_group_backup_hint, listOf(
                Item(L.s(R.string.c_restore), "") { withFiles { restoreLists() } },
                Item(L.s(R.string.c_save_settings), "") { withFiles { saveSettings() } },
                Item(L.s(R.string.c_load_settings), "") { withFiles { chooseSettings() } }
            )),
            Group(R.string.r_group_phone, R.string.r_group_phone_hint, listOfNotNull(
                Item(L.s(R.string.y_title), "") {
                    leavingForInternalScreen = true
                    startActivity(Intent(this, SystemScreensActivity::class.java))
                },
                Item(
                    L.s(R.string.x_setup_title),
                    if (HelperService.isEnabled(this)) L.s(R.string.x_on) else L.s(R.string.x_setup_todo)
                ) {
                    DeviceToggles.showSetup(this)
                    list.postDelayed({ if (!isFinishing) rebuildItems() }, 1000L)
                },
                Item(
                    L.s(R.string.x_camera_control),
                    if (prefs.cameraSystemSwitch) L.s(R.string.w_open)
                    else if (prefs.cameraRefused.isNotEmpty()) L.s(R.string.z_camera_no)
                    else if (DeviceToggles.cameraControlAllowed(this)) L.s(R.string.s_autorise)
                    else L.s(R.string.s_a_autoriser)
                ) { changeCameraControl() },
                Item(
                    L.s(R.string.s_type_de_reseau_4g_3g),
                    if (NetworkStatus.hasPhonePermission(this)) {
                        L.s(R.string.s_autorise)
                    } else {
                        L.s(R.string.s_a_autoriser)
                    }
                ) { requestPhonePermission() },
                Item(L.s(R.string.s_launcher_par_defaut), L.s(R.string.s_definir)) { requestHomeRole() },
                Item(L.s(R.string.language_title), languageLabel()) { chooseLanguage() }
            )),
            Group(R.string.r_group_about, R.string.r_group_about_hint, listOfNotNull(
                page(R.string.e_welcome, PageActivity.WELCOME),
                page(R.string.e_news, PageActivity.NEWS),
                page(R.string.e_adb, PageActivity.ADB),
                Item(L.s(R.string.s_aide_touches_physiques), "") { showHelp() },
                Item(L.s(R.string.s_a_propos), L.s(R.string.app_name) + " " + appVersion()) { showAbout() },
                Item(L.s(R.string.s_licences_open_source), L.s(R.string.s_technologies_et_attributions)) { showLicenses() }
            ))
        )
        val group = groups.firstOrNull { it.title == openGroup }
        titleText.text = Cute.title(
            this, L.s(group?.title ?: R.string.s_reglages_s60), Cute.SETTINGS
        )
        items = when {
            searching -> found(groups)
            group != null -> group.items
            else -> listOf(Item(L.s(R.string.b_search_settings), "#") { startSearch() }) +
                groups.filter { it.title !in PARENTS }.map { Item(L.s(it.title), L.s(it.hint)) { open(it) } }
        }
        cursorOn?.let { title -> selectedPos = items.indexOfFirst { it.title == title } }
        cursorOn = null
        selectedPos = selectedPos.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        while (items.getOrNull(selectedPos)?.fixed.let { it != null && it != Fixed.NO } &&
            selectedPos < items.size - 1
        ) selectedPos++
        adapter.notifyDataSetChanged()
        list.post {
            if (!searching) list.requestFocus()
            if (items.isNotEmpty()) SymbianUi.moveSelection(list, selectedPos.coerceAtMost(items.size - 1))
            highlight()
        }
    }

    private fun toggleShortcutsLabel(): String {
        val chosen = prefs.toggleShortcuts()
        return chosenLabel(if (prefs.showToggles) chosen else emptyList())
    }

    private fun calendarViewLabel(): String =
        L.s((Prefs.CALENDAR_VIEWS.firstOrNull { it.first == prefs.calendarView }
            ?: Prefs.CALENDAR_VIEWS[0]).second)

    private fun chosenLabel(chosen: List<String>): String =
        if (chosen.isEmpty()) L.s(R.string.s_masques) else "${chosen.size} / ${Prefs.MAX_TOGGLES}"

    /** Tick list for the arrow keys and OK; nothing ticked hides the row. */
    private fun chooseSeveral(
        title: String, catalog: List<Pair<String, Int>>, chosen: List<String>, max: Int,
        save: (List<String>) -> Unit
    ) {
        val labels = catalog.map { L.s(it.second) }.toTypedArray()
        val checked = catalog.map { it.first in chosen }.toBooleanArray()
        var dialog: AlertDialog? = null
        dialog = SymbianUi.alert(this)
            .setTitle(if (max < catalog.size) "$title (max. $max)" else title)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
                if (isChecked && checked.count { it } > max) {
                    checked[which] = false
                    dialog?.listView?.setItemChecked(which, false)
                    Toast.makeText(
                        this,
                        L.s(R.string.s_boutons_maximum_decochez_en_un_d_abord, max),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setPositiveButton("OK") { _, _ ->
                save(catalog.filterIndexed { i, _ -> checked[i] }.map { it.first })
                rebuildItems()
            }
            .setNegativeButton(L.s(R.string.s_annuler), null)
            .show()
    }

    private fun chooseWeatherCity() = askText(
        REQUEST_CITY, R.string.s_ville_meteo, L.s(R.string.s_nom_de_la_ville),
        L.s(R.string.s_meteo_fournie_par_open_meteo_source_libr), prefs.weatherCity,
        R.string.s_rechercher, L.s(R.string.s_ma_position), false
    )

    private fun searchWeatherCity(query: String) {
        Toast.makeText(this, L.s(R.string.s_recherche_de, query), Toast.LENGTH_SHORT).show()
        Thread {
            val results = kireii.launcher.weather.Weather.searchCity(this@SettingsActivity, query)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (results.isEmpty()) {
                    Toast.makeText(
                        this, L.s(R.string.s_ville_introuvable_ou_pas_de_connexion),
                        Toast.LENGTH_LONG
                    ).show()
                    return@runOnUiThread
                }
                val labels = results.map {
                    if (it.detail.isEmpty()) it.name else "${it.name} (${it.detail})"
                }
                SymbianUi.alert(this)
                    .setTitle(L.s(R.string.s_choisir_la_ville))
                    .setItems(labels.toTypedArray()) { _, which ->
                        val city = results[which]
                        prefs.weatherCity = city.name
                        prefs.weatherLatitude = city.latitude
                        prefs.weatherLongitude = city.longitude
                        prefs.weatherUpdatedAt = 0L
                        prefs.showWeather = true
                        rebuildItems()
                        Toast.makeText(
                            this, L.s(R.string.s_meteo_2, city.name), Toast.LENGTH_SHORT
                        ).show()
                    }
                    .show()
            }
        }.start()
    }

    private fun useCurrentPosition() {
        if (!Compat.hasPermission(
                this, android.Manifest.permission.ACCESS_COARSE_LOCATION
            )
        ) {
            Compat.requestPermission(
                this,
                android.Manifest.permission.ACCESS_COARSE_LOCATION,
                REQUEST_LOCATION
            )
            return
        }
        try {
            val manager = Compat.service<android.location.LocationManager>(
                this, android.content.Context.LOCATION_SERVICE
            )
            val location = manager?.getProviders(true)?.firstNotNullOfOrNull { provider ->
                try {
                    @Suppress("MissingPermission")
                    manager.getLastKnownLocation(provider)
                } catch (_: Exception) {
                    null
                }
            }
            if (location == null) {
                Toast.makeText(
                    this,
                    L.s(R.string.s_position_introuvable_choisissez_une_vill),
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            prefs.weatherCity = L.s(R.string.s_ma_position)
            // Arrondi à ~1 km dès le stockage : la météo n'a pas
            // besoin de la position exacte.
            prefs.weatherLatitude =
                kotlin.math.round(location.latitude * 100) / 100.0
            prefs.weatherLongitude =
                kotlin.math.round(location.longitude * 100) / 100.0
            prefs.weatherUpdatedAt = 0L
            prefs.showWeather = true
            rebuildItems()
        } catch (_: Exception) {
            Toast.makeText(this, L.s(R.string.s_position_introuvable), Toast.LENGTH_LONG).show()
        }
    }

    private fun languageLabel(): String = when (prefs.language) {
        "fr" -> "Français"
        "en" -> "English"
        "ja" -> "日本語"
        else -> L.s(R.string.language_system)
    }

    private fun chooseLanguage() {
        val labels = arrayOf(
            L.s(R.string.language_system), "Français", "English", "日本語"
        )
        val values = arrayOf("system", "fr", "en", "ja")
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.language_title))
            .setSingleChoiceItems(labels, values.indexOf(prefs.language).coerceAtLeast(0)) { dialog, which ->
                prefs.language = values[which]
                dialog.dismiss()
                // Effet immédiat : tout l'écran des réglages est
                // reconstruit dans la nouvelle langue, sélection gardée.
                recreate()
            }
            .show()
    }

    /** Horloge digitale (défaut) ou analogique, effet au retour accueil. */
    private fun chooseClockStyle() {
        val labels = arrayOf(L.s(R.string.clock_digital), L.s(R.string.clock_analog))
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.clock_style_title))
            .setSingleChoiceItems(labels, if (prefs.clockAnalog) 1 else 0) { dialog, which ->
                prefs.clockAnalog = which == 1
                dialog.dismiss()
                rebuildItems()
            }
            .show()
    }

    private fun themeLabel(): String = when (prefs.themeStyle) {
        Prefs.THEME_SAKURA_DAY -> L.s(R.string.v_sakura_day)
        Prefs.THEME_SAKURA_NIGHT -> L.s(R.string.v_sakura_night)
        else -> L.s(R.string.v_sakura_auto)
    }

    private fun showFiles() {
        val on = prefs.keepFiles
        val dialog = SymbianUi.alert(this)
            .setTitle(L.s(R.string.r_files))
            .setMessage(L.s(R.string.r_files_help, FileCopies.folder().path))
            .setNegativeButton(L.s(if (on) R.string.r_turn_off else R.string.s_annuler)) { _, _ ->
                prefs.keepFiles = false
                rebuildItems()
            }
        if (!on || !FileCopies.allowed(this)) {
            dialog.setPositiveButton(L.s(R.string.r_turn_on)) { _, _ ->
                prefs.keepFiles = true
                if (FileCopies.allowed(this)) FileCopies.update(this) else allowFiles()
                rebuildItems()
            }
        } else dialog.setPositiveButton("OK", null)
        dialog.show()
    }

    // ---- Backup ----

    private var afterFiles: (() -> Unit)? = null
    /** Goes on with a locked file once its password was typed. */
    private var withPassword: ((String) -> Unit)? = null

    private fun withFiles(action: () -> Unit) {
        if (FileCopies.allowed(this)) return action()
        afterFiles = action
        leavingForInternalScreen = true
        Compat.requestPermission(
            this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE, REQUEST_BACKUP
        )
    }

    private fun message(title: Int, text: String) {
        SymbianUi.alert(this).setTitle(L.s(title)).setMessage(text).setPositiveButton("OK", null).show()
    }

    private fun chooseFile(title: Int, files: List<java.io.File>, then: (java.io.File) -> Unit) {
        if (files.isEmpty()) {
            message(title, L.s(R.string.c_restore_none, FileCopies.folder().path))
            return
        }
        val time = java.text.SimpleDateFormat("d MMM yyyy HH:mm", L.locale())
        val labels = files.map {
            it.nameWithoutExtension + "\n" + time.format(java.util.Date(it.lastModified())) +
                if (it.name == Backup.SETTINGS + ".zip") " · " + L.s(R.string.c_latest) else ""
        }
        SymbianUi.alert(this).setTitle(L.s(R.string.c_which_file))
            .setItems(labels.toTypedArray()) { _, which -> then(files[which]) }
            .show()
    }

    /**
     * Reads a file in the background and asks for its password when the
     * launcher's own does not open it.
     */
    private fun <T : Any> read(password: String, asked: Boolean, open: (String) -> T?, then: (T) -> Unit) {
        FileCopies.inTurn {
            var wrong = false
            val result = try {
                open(password)
            } catch (_: Backup.WrongPassword) {
                wrong = true
                null
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                when {
                    result != null -> then(result)
                    wrong -> {
                        if (asked) Toast.makeText(
                            this, L.s(R.string.c_wrong_password), Toast.LENGTH_LONG
                        ).show()
                        withPassword = { read(it, true, open, then) }
                        askText(
                            REQUEST_FILE_PASSWORD, R.string.c_file_password, "",
                            L.s(R.string.c_file_password_help), "", R.string.w_open, "", true
                        )
                    }
                    else -> Toast.makeText(
                        this, L.s(R.string.c_restore_failed), Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun askText(
        request: Int, title: Int, hint: String, help: String, text: String, ok: Int,
        other: String, password: Boolean
    ) {
        leavingForInternalScreen = true
        startActivityForResult(
            Intent(this, AskTextActivity::class.java)
                .putExtra(AskTextActivity.EXTRA_TITLE, L.s(title))
                .putExtra(AskTextActivity.EXTRA_HINT, hint)
                .putExtra(AskTextActivity.EXTRA_HELP, help)
                .putExtra(AskTextActivity.EXTRA_TEXT, text)
                .putExtra(AskTextActivity.EXTRA_OK, L.s(ok))
                .putExtra(AskTextActivity.EXTRA_OTHER, other)
                .putExtra(AskTextActivity.EXTRA_PASSWORD, password), request
        )
    }

    /** Shows what a file holds and adds what is missing on this phone. */
    private fun restoreLists() = chooseFile(R.string.c_restore, Backup.listFiles()) { file ->
        val app = applicationContext
        read(prefs.filesPassword, false, { password ->
            Backup.openLists(file, password)?.let { it to Backup.look(app, it) }
        }) { (data, found) ->
            val nothing = found.new.sum() == 0
            val dialog = SymbianUi.alert(this).setTitle(L.s(R.string.c_restore)).setMessage(
                L.s(R.string.c_restore_found, *found.all.toTypedArray()) + "\n\n" +
                    if (nothing) L.s(R.string.c_restore_same)
                    else L.s(R.string.c_restore_new, *found.new.toTypedArray())
            )
            if (nothing) dialog.setPositiveButton("OK", null)
            else dialog.setPositiveButton(L.s(R.string.c_add)) { _, _ ->
                Backup.add(this, data)
                Toast.makeText(this, L.s(R.string.c_restore_done), Toast.LENGTH_SHORT).show()
            }.setNegativeButton(L.s(R.string.s_annuler), null)
            dialog.show()
        }
    }

    private fun keepSettings(name: String): java.io.File? = try {
        Backup.saveSettings(this, name)
    } catch (_: Exception) {
        Toast.makeText(this, L.s(R.string.c_save_failed), Toast.LENGTH_LONG).show()
        null
    }

    private fun saveSettings() {
        keepSettings("My settings")?.let {
            message(R.string.c_save_settings, L.s(R.string.c_settings_saved, it.path))
        }
    }

    private fun chooseSettings() = chooseFile(
        R.string.c_load_settings, Backup.settingsFiles()
    ) { file ->
        read(prefs.filesPassword, false, { Backup.openSettings(file, it) }) { files ->
            SymbianUi.alert(this).setTitle(L.s(R.string.c_load_settings))
                .setMessage(L.s(R.string.c_load_settings_ask))
                .setPositiveButton(L.s(R.string.c_load)) { _, _ -> loadSettings(files) }
                .setNegativeButton(L.s(R.string.s_annuler), null)
                .show()
        }
    }

    private fun loadSettings(files: Map<String, ByteArray>) {
        keepSettings("Before loading") ?: return
        try {
            Backup.loadSettings(this, files)
        } catch (_: Exception) {
            Toast.makeText(this, L.s(R.string.c_restore_failed), Toast.LENGTH_LONG).show()
            return
        }
        L.setPref(prefs.language)
        AppRepository(this).clearIconCache()
        SymbianUi.invalidateWallpaperCache()
        Toast.makeText(this, L.s(R.string.c_settings_loaded), Toast.LENGTH_LONG).show()
        recreate()
    }

    private fun openPhoneScreen(names: List<String>) {
        leavingForInternalScreen = true
        if (PhoneScreens.open(this, names)) return
        leavingForInternalScreen = false
        Toast.makeText(this, L.s(R.string.y_cannot_open), Toast.LENGTH_LONG).show()
    }

    private fun allowFiles() {
        leavingForInternalScreen = true
        // After a refusal Android may stay silent: its own screen always works.
        if (!prefs.filesAsked || Compat.shouldShowRationale(
                this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        ) {
            FileCopies.ask(this)
            return
        }
        try {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)
                )
            )
        } catch (_: Exception) {
            leavingForInternalScreen = false
            Toast.makeText(this, L.s(R.string.y_cannot_open), Toast.LENGTH_LONG).show()
        }
    }

    private fun choosePassword() = askText(
        REQUEST_PASSWORD, R.string.r_password, L.s(R.string.r_password_hint, MIN_PASSWORD),
        L.s(R.string.r_password_help), prefs.filesPassword, R.string.v_note_save,
        if (prefs.filesPassword.isEmpty()) "" else L.s(R.string.r_password_remove), true
    )

    private fun setPassword(password: String) {
        prefs.filesPassword = password
        FileCopies.update(this)
        rebuildItems()
        if (!FileCopies.allowed(this)) allowFiles()
    }

    private fun timeLabel(minutes: Int): String {
        val time = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, minutes / 60)
            set(java.util.Calendar.MINUTE, minutes % 60)
        }.time
        return java.text.SimpleDateFormat(
            if (prefs.clock24) "HH:mm" else "h:mm a", L.locale()
        ).format(time)
    }

    /** Every half hour of the day except [taken], the time of the other change. */
    private fun chooseTime(title: String, current: Int, taken: Int, save: (Int) -> Unit) {
        val times = (0 until 24 * 60 step 30).filter { it != taken }
        SymbianUi.alert(this)
            .setTitle(title)
            .setSingleChoiceItems(
                times.map { timeLabel(it) }.toTypedArray(), times.indexOf(current)
            ) { dialog, which ->
                save(times[which])
                dialog.dismiss()
                rebuildItems()
            }
            .show()
    }

    private fun playChosenChime() {
        val opening = prefs.openSound != MagicSounds.OFF
        MagicSounds.play(this, if (opening) prefs.openSound else prefs.closeSound, opening)
    }

    /** Shows why the opening and closing sounds were quiet, and plays one. */
    private fun showSoundCheck() {
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.m_check))
            .setMessage(MagicSounds.report(this))
            .setPositiveButton(L.s(R.string.m_check_play)) { _, _ -> playChosenChime() }
            .setNegativeButton(L.s(R.string.s_annuler), null)
            .show()
    }

    /** The emotes are shown as the pictures the outside screen gets. */
    // ---- Sounds ----

    private fun page(title: Int, name: String) = Item(L.s(title), "") {
        leavingForInternalScreen = true
        startActivity(Intent(this, PageActivity::class.java).putExtra(PageActivity.EXTRA_PAGE, name))
    }

    /** One page for each event, and on it what happens on loud, vibrate and silent. */
    private fun soundPages(): List<Group> {
        val quiet = listOf(heading(R.string.e_on_silent), note(R.string.e_nothing))
        val chimes = prefs.openSound != MagicSounds.OFF || prefs.closeSound != MagicSounds.OFF
        val melody = NotificationSounds.current(this)
        val ring = Ringtones.current(this)
        // Files and the phone's own sounds are as loud as they are.
        fun ours(sounds: PhoneSound, id: String) = id != sounds.PHONE && !SoundFiles.isFile(id)
        fun link(title: Int, value: String) = Item(L.s(title), "$value ›") { openPage(title) }
        return listOf(
            Group(R.string.r_group_sounds, R.string.r_group_sounds_hint, listOfNotNull(
                Item(L.s(R.string.e_mode_now), SoundControl.label(this)) {
                    SoundControl.next(this)
                    list.postDelayed({ if (!isFinishing) rebuildItems() }, 200L)
                },
                heading(R.string.e_what_happens),
                link(R.string.e_page_notify, soundLabel(NotificationSounds, melody)),
                link(R.string.e_page_ring, soundLabel(Ringtones, ring)),
                link(R.string.e_page_flip, L.s(if (chimes) R.string.x_on else R.string.k_sound_off)),
                link(R.string.e_page_remind, (NotificationSounds.CATALOG +
                    (MagicSounds.OFF to R.string.k_sound_off)).firstOrNull { it.first == prefs.reminderSound }
                    ?.let { L.s(it.second) } ?: SoundFiles.name(prefs.reminderSound)),
                heading(R.string.e_more),
                Item(L.s(R.string.b_my_sounds), SoundFiles.list(this).size.toString()) {
                    showSoundFiles()
                }.takeIf { SoundFiles.list(this).isNotEmpty() },
                Item(L.s(R.string.e_phone_sounds), "") { openPhoneSounds() },
                Item(
                    L.s(R.string.m_silent_access),
                    L.s(if (SoundControl.silentAllowed(this)) R.string.s_autorise else R.string.s_a_autoriser)
                ) { SoundControl.explain(this) }
            )),
            Group(R.string.e_page_notify, R.string.r_group_sounds_hint, listOfNotNull(
                Item(L.s(R.string.e_one_step), "") { explainVibration(true) }
                    .takeIf { prefs.vibeWanted && !Vibes.phoneIsOff(this) },
                heading(R.string.e_on_loud),
                soundItem(
                    R.string.b_notification_sound,
                    listOf(NotificationSounds.PHONE to R.string.b_phone_sound) + NotificationSounds.CATALOG,
                    melody, ::chooseNotificationSound
                ),
                volumeItem(R.string.e_volume, Prefs.SOUND_NOTIFICATION)
                    .takeIf { ours(NotificationSounds, melody) },
                notifyVibration(true),
                heading(R.string.e_on_vibrate),
                notifyVibration(false)
            ) + quiet),
            Group(R.string.e_page_ring, R.string.r_group_sounds_hint, listOfNotNull(
                heading(R.string.e_on_loud),
                soundItem(
                    R.string.m_volume_ring,
                    listOf(Ringtones.PHONE to R.string.b_phone_sound) + Ringtones.CATALOG,
                    ring, ::chooseRingtone
                ),
                volumeItem(R.string.e_volume, Prefs.SOUND_RINGTONE).takeIf { ours(Ringtones, ring) },
                Item(L.s(R.string.e_ring_vibrates), yesNo(Ringtones.vibratesToo(this))) {
                    if (!Compat.canWriteSettings(this)) askWriteSettings(R.string.e_ring_vibrates)
                    else {
                        Ringtones.setVibratesToo(this, !Ringtones.vibratesToo(this))
                        rebuildItems()
                    }
                    // Newer versions of Android keep it elsewhere.
                }.takeIf { android.os.Build.VERSION.SDK_INT < 33 },
                heading(R.string.e_on_vibrate),
                Item(L.s(R.string.e_vibration), L.s(R.string.e_phone_sets) + " ›") { openPhoneSounds() }
            ) + quiet),
            Group(R.string.e_page_flip, R.string.r_group_sounds_hint, listOfNotNull(
                heading(R.string.e_on_loud),
                soundItem(R.string.k_open_sound, MagicSounds.CATALOG, prefs.openSound) {
                    prefs.openSound = it
                    MagicSounds.play(this, it, true)
                },
                volumeItem(R.string.c_level_open, Prefs.SOUND_OPEN)
                    .takeIf { prefs.openSound != MagicSounds.OFF },
                soundItem(R.string.k_close_sound, MagicSounds.CATALOG, prefs.closeSound) {
                    prefs.closeSound = it
                    MagicSounds.play(this, it, false)
                },
                volumeItem(R.string.c_level_close, Prefs.SOUND_CLOSE)
                    .takeIf { prefs.closeSound != MagicSounds.OFF },
                vibration(Vibes.FLIP, true),
                heading(R.string.e_on_vibrate),
                Item(L.s(R.string.e_sounds_too), yesNo(prefs.chimeOnVibrate)) {
                    prefs.chimeOnVibrate = !prefs.chimeOnVibrate; rebuildItems()
                }.takeIf { chimes },
                vibration(Vibes.FLIP, false)
            ) + quiet + listOfNotNull(
                heading(R.string.e_more).takeIf { chimes },
                Item(L.s(R.string.m_check), "") { showSoundCheck() }.takeIf { chimes }
            )),
            Group(R.string.e_page_remind, R.string.r_group_sounds_hint, listOfNotNull(
                heading(R.string.e_on_loud),
                soundItem(
                    R.string.b_reminder_sound,
                    listOf(MagicSounds.OFF to R.string.k_sound_off) + NotificationSounds.CATALOG,
                    prefs.reminderSound
                ) {
                    prefs.reminderSound = it
                    MagicSounds.play(this, it, true, Prefs.SOUND_REMINDER)
                },
                volumeItem(R.string.e_volume, Prefs.SOUND_REMINDER)
                    .takeIf { prefs.reminderSound != MagicSounds.OFF },
                vibration(Vibes.REMIND, true),
                heading(R.string.e_on_vibrate),
                vibration(Vibes.REMIND, false)
            ) + quiet)
        )
    }

    private fun soundLabel(sounds: PhoneSound, id: String) =
        if (id == sounds.PHONE) L.s(R.string.b_phone_sound)
        else sounds.CATALOG.firstOrNull { it.first == id }?.let { L.s(it.second) } ?: SoundFiles.name(id)

    private fun vibeLabel(id: String) = L.s(Vibes.CATALOG.first { it.first == id }.second)

    /** Choosing one lets the phone vibrate that way. */
    private fun vibration(kind: String, loud: Boolean) = Item(
        L.s(R.string.e_vibration), vibeLabel(prefs.vibe(kind, loud))
    ) {
        chooseVibration(Vibes.CATALOG.indexOfFirst { it.first == prefs.vibe(kind, loud) }, false) {
            prefs.setVibe(kind, loud, it)
            Vibes.play(this, it)
        }
    }

    /** The phone vibrates by itself for other apps until that is switched off. */
    private fun notifyVibration(loud: Boolean): Item {
        val ours = Vibes.phoneIsOff(this)
        val chosen = prefs.vibe(Vibes.NOTIFY, loud)
        return Item(
            L.s(R.string.e_vibration), if (ours) vibeLabel(chosen) else L.s(R.string.b_phone_sound)
        ) {
            chooseVibration(
                if (ours) Vibes.CATALOG.indexOfFirst { it.first == chosen } + 1 else 0, true
            ) { id ->
                if (id == NotificationSounds.PHONE) {
                    prefs.vibeWanted = false
                    if (ours) explainVibration(false)
                } else {
                    prefs.setVibe(Vibes.NOTIFY, loud, id)
                    prefs.vibeWanted = true
                    Vibes.play(this, id)
                    if (!ours) explainVibration(true)
                }
            }
        }
    }

    private fun chooseVibration(current: Int, phone: Boolean, save: (String) -> Unit) {
        val all = (if (phone) listOf(NotificationSounds.PHONE to R.string.b_phone_sound)
            else emptyList()) + Vibes.CATALOG
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.e_vibration))
            .setSingleChoiceItems(all.map { L.s(it.second) }.toTypedArray(), current) { dialog, which ->
                dialog.dismiss()
                save(all[which].first)
                rebuildItems()
            }
            .show()
    }

    /** The one step only a computer can do, and how to take it back. */
    private fun explainVibration(ours: Boolean) {
        val reads = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
            .split(':').any { it.startsWith("$packageName/") } ||
            HelperService.isEnabled(this)
        message(
            if (ours) R.string.e_one_step else R.string.e_vibration,
            L.s(if (ours) R.string.e_vibe_help else R.string.e_vibe_undo) + "\n\n" + Vibes.command(ours) +
                if (ours && !reads) "\n\n" + L.s(R.string.e_vibe_access) else ""
        )
    }

    private fun openPhoneSounds() {
        leavingForInternalScreen = true
        try {
            startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
        } catch (_: Exception) {
            leavingForInternalScreen = false
            Toast.makeText(this, L.s(R.string.y_cannot_open), Toast.LENGTH_LONG).show()
        }
    }

    /** Off or a sound of the launcher, a file of the user, or a new file. */
    private fun soundItem(
        title: Int, catalog: List<Pair<String, Int>>, current: String, save: (String) -> Unit
    ): Item {
        val value = catalog.firstOrNull { it.first == current }?.let { L.s(it.second) }
            ?: SoundFiles.name(current)
        return Item(L.s(title), value) {
            val ids = catalog.map { it.first } + SoundFiles.list(this)
            val labels = catalog.map { L.s(it.second) } +
                ids.drop(catalog.size).map { "♪ " + SoundFiles.name(it) } +
                ("+ " + L.s(R.string.b_sound_add))
            SymbianUi.alert(this)
                .setTitle(L.s(title))
                .setSingleChoiceItems(labels.toTypedArray(), ids.indexOf(current)) { dialog, which ->
                    dialog.dismiss()
                    if (which < ids.size) {
                        save(ids[which])
                        rebuildItems()
                    } else addSound(save)
                }
                .show()
        }
    }

    /** Left and right change it, OK plays the sound. */
    private fun volumeItem(title: Int, sound: String) =
        Item(L.s(title), "${prefs.soundLevel(sound) * 10} %", sound) { playSound(sound) }

    private fun setLevel(sound: String, level: Int) {
        prefs.setSoundLevel(sound, level)
        items = items.map {
            if (it.sound == sound) it.copy(value = "${prefs.soundLevel(sound) * 10} %") else it
        }
        adapter.notifyDataSetChanged()
        // Once the slider rests; holding a key would play it many times.
        list.removeCallbacks(levelSet)
        lastSound = sound
        list.postDelayed(levelSet, 350L)
    }

    private var lastSound = ""
    private val levelSet = Runnable {
        try {
            if (lastSound == Prefs.SOUND_NOTIFICATION) NotificationSounds.relevel(this)
            if (lastSound == Prefs.SOUND_RINGTONE) Ringtones.relevel(this)
        } catch (e: Exception) {
            soundFailed(e)
        }
        playSound(lastSound)
    }

    private fun playSound(sound: String) = MagicSounds.play(
        this, when (sound) {
            Prefs.SOUND_OPEN -> prefs.openSound
            Prefs.SOUND_CLOSE -> prefs.closeSound
            Prefs.SOUND_NOTIFICATION -> NotificationSounds.current(this)
            Prefs.SOUND_RINGTONE -> Ringtones.current(this)
            else -> prefs.reminderSound
        }.takeIf { it != NotificationSounds.PHONE } ?: MagicSounds.OFF,
        sound != Prefs.SOUND_CLOSE, sound
    )

    /** What happens with the sound that is being added. */
    private var saveSound: ((String) -> Unit)? = null

    private fun addSound(save: (String) -> Unit) {
        saveSound = save
        if (!FileCopies.allowed(this)) {
            leavingForInternalScreen = true
            Compat.requestPermission(
                this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE, REQUEST_SOUND_FILES
            )
            return
        }
        listSounds()
    }

    private fun listSounds() {
        try { SoundFiles.shared().mkdirs() } catch (_: Exception) {}
        val found = SoundFiles.found(this)
        val labels = listOf(L.s(R.string.b_sound_browse), L.s(R.string.b_sound_where)) +
            found.map { it.first }
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.b_sound_add))
            .setItems(labels.toTypedArray()) { _, which ->
                when (which) {
                    0 -> browseSounds()
                    1 -> explainSounds()
                    else -> takeSound(found[which - 2].second)
                }
            }
            .show()
    }

    private fun explainSounds() {
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.b_sound_where))
            .setMessage(L.s(R.string.b_sound_help, SoundFiles.shared().path))
            .setPositiveButton("OK") { _, _ -> listSounds() }
            .show()
    }

    private fun browseSounds() {
        leavingForInternalScreen = true
        try {
            startActivityForResult(
                Intent(Intent.ACTION_GET_CONTENT).setType("audio/*")
                    .addCategory(Intent.CATEGORY_OPENABLE), REQUEST_SOUND
            )
        } catch (_: Exception) {
            leavingForInternalScreen = false
            explainSounds()
        }
    }

    private fun takeSound(uri: Uri) {
        val (id, problem) = SoundFiles.add(this, uri)
        if (id == null) {
            Toast.makeText(this, problem, Toast.LENGTH_LONG).show()
            return
        }
        saveSound?.invoke(id)
        saveSound = null
        rebuildItems()
    }

    private fun showSoundFiles() {
        val ids = SoundFiles.list(this)
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.b_my_sounds))
            .setItems(ids.map { SoundFiles.name(it) }.toTypedArray()) { _, which ->
                val id = ids[which]
                SymbianUi.alert(this).setTitle(SoundFiles.name(id))
                    .setItems(arrayOf(L.s(R.string.m_check_play), L.s(R.string.r_delete))) { _, what ->
                        if (what == 0) MagicSounds.play(this, id, true) else {
                            if (prefs.openSound == id) prefs.openSound = MagicSounds.OFF
                            if (prefs.closeSound == id) prefs.closeSound = MagicSounds.OFF
                            if (prefs.reminderSound == id) prefs.reminderSound = "n_petal"
                            if (NotificationSounds.current(this) == id) {
                                usePhoneSound(NotificationSounds, NotificationSounds.PHONE)
                            }
                            if (Ringtones.current(this) == id) usePhoneSound(Ringtones, Ringtones.PHONE)
                            SoundFiles.delete(this, id)
                            rebuildItems()
                        }
                    }
                    .show()
            }
            .show()
    }

    private fun chooseNotificationSound(id: String) =
        choosePhoneSound(NotificationSounds, R.string.b_notification_sound, Prefs.SOUND_NOTIFICATION, id)

    private fun chooseRingtone(id: String) =
        choosePhoneSound(Ringtones, R.string.m_volume_ring, Prefs.SOUND_RINGTONE, id)

    private fun askWriteSettings(title: Int) {
        SymbianUi.alert(this)
            .setTitle(L.s(title))
            .setMessage(L.s(R.string.b_notification_allow, packageName))
            .setPositiveButton(L.s(R.string.w_open)) { _, _ ->
                leavingForInternalScreen = true
                if (!Compat.openWriteSettings(this)) {
                    leavingForInternalScreen = false
                    Toast.makeText(this, L.s(R.string.r_screen_missing), Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(L.s(R.string.s_annuler), null)
            .show()
    }

    private fun choosePhoneSound(sounds: PhoneSound, title: Int, level: String, id: String) {
        if (!Compat.canWriteSettings(this)) {
            askWriteSettings(title)
            return
        }
        // Before Android 10 the files are written the old way, with a permission.
        if (android.os.Build.VERSION.SDK_INT < 29 && !FileCopies.allowed(this)) {
            leavingForInternalScreen = true
            FileCopies.ask(this)
            return
        }
        if (usePhoneSound(sounds, id) && id != sounds.PHONE) MagicSounds.play(this, id, true, level)
    }

    private fun usePhoneSound(sounds: PhoneSound, id: String): Boolean = try {
        sounds.choose(this, id)
        true
    } catch (e: Exception) {
        soundFailed(e)
        false
    }

    private fun soundFailed(e: Exception) = Toast.makeText(
        this, L.s(R.string.b_notification_failed) + " (" + e.javaClass.simpleName + ")",
        Toast.LENGTH_LONG
    ).show()

    // ---- Search ----

    private fun startSearch() {
        searching = true
        selectedPos = 0
        searchBox.visibility = View.VISIBLE
        list.isFocusable = false
        SearchBox.open(searchBox)
        rebuildItems()
    }

    private fun stopSearch() {
        searching = false
        searchBox.setText("")
        SearchBox.close(searchBox)
        searchBox.visibility = View.GONE
        list.isFocusable = true
        list.isFocusableInTouchMode = true
        selectedPos = 0
        rebuildItems()
    }

    /** Leaves the search for [group], with the cursor on the setting at [position]. */
    private fun goTo(groups: List<Group>, group: Group, position: Int) {
        searching = false
        searchBox.setText("")
        SearchBox.close(searchBox)
        searchBox.visibility = View.GONE
        list.isFocusable = true
        list.isFocusableInTouchMode = true
        openGroup = group.title
        selectedPos = position
        rebuildItems()
    }

    /**
     * Groups and settings that fit what is typed, the best ones first. Choosing
     * one shows where it is; nothing is changed or opened yet.
     */
    private fun found(groups: List<Group>): List<Item> {
        val query = searchBox.text.toString()
        val names = groups.mapNotNull { group ->
            TextMatch.rank(L.s(group.title), query)?.takeIf { query.isNotBlank() }?.let {
                it to Item(L.s(group.title), L.s(group.hint)) { goTo(groups, group, 0) }
            }
        }
        return (names + groups.flatMap { group ->
            group.items.mapIndexedNotNull { position, item ->
                if (item.fixed != Fixed.NO) return@mapIndexedNotNull null
                // The same setting exists for loud and for vibrate.
                val part = group.items.take(position).lastOrNull { it.fixed == Fixed.HEADING }
                    ?.title.orEmpty()
                val rank = TextMatch.rank(item.title, query)
                    ?: TextMatch.rank(L.s(group.title) + " " + L.s(group.hint), query)?.let { it + 5 }
                    ?: TextMatch.rank(L.s(group.title) + " " + part + " " + item.title, query)?.let { it + 6 }
                    ?: TextMatch.rank(item.value, query)?.let { it + 10 }
                rank?.let {
                    it to Item(
                        item.title,
                        "› " + L.s(group.title) + if (part.isEmpty()) "" else " · $part"
                    ) { goTo(groups, group, position) }
                }
            }
        }).sortedBy { it.first }.map { it.second }
    }

    private fun showOutsideCheck() {
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.o_check))
            .setMessage(OutsideScreen.report(this))
            .setPositiveButton("OK", null)
            .show()
    }

    private fun chooseTheme() {
        val values = intArrayOf(
            Prefs.THEME_SAKURA_AUTO, Prefs.THEME_SAKURA_DAY, Prefs.THEME_SAKURA_NIGHT
        )
        val labels = arrayOf(
            L.s(R.string.v_sakura_auto), L.s(R.string.v_sakura_day), L.s(R.string.v_sakura_night)
        )
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.s_theme))
            .setSingleChoiceItems(labels, values.indexOf(prefs.themeStyle)) { dialog, which ->
                prefs.themeStyle = values[which]
                // Un thème ne remplace jamais le fond choisi par
                // l'utilisateur : image personnalisée, couleur unie ou
                // fond système restent prioritaires quel que soit le
                // thème.
                dialog.dismiss()
                SymbianUi.refreshTheme(this, prefs)
                recreate()
            }
            .show()
    }

    private fun wallpaperModeLabel(): String = when (prefs.wallpaperMode) {
        "solid" -> L.s(R.string.s_couleur_unie)
        "image" -> L.s(R.string.s_image_de_la_galerie)
        "system" -> L.s(R.string.s_fond_du_systeme)
        else -> L.s(R.string.s_retro_du_theme)
    }

    private fun wallpaperFitLabel(): String = when (prefs.wallpaperFit) {
        "fit" -> L.s(R.string.s_ajuster)
        "center" -> L.s(R.string.s_centrer)
        else -> L.s(R.string.s_remplir)
    }

    private fun iconPackLabel(): String {
        if (prefs.iconPack.isEmpty()) return L.s(R.string.s_icones_originales)
        if (KireiiIcons.isOwn(prefs.iconPack)) return L.s(KireiiIcons.label(prefs.iconPack))
        return try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(prefs.iconPack, 0)
            ).toString()
        } catch (_: Exception) {
            prefs.iconPack
        }
    }

    private fun sizeLabel(size: Int): String = when (size) {
        0 -> L.s(R.string.s_petite); 2 -> L.s(R.string.s_grande); else -> L.s(R.string.s_normale)
    }

    private fun yesNo(value: Boolean): String = if (value) L.s(R.string.s_oui) else L.s(R.string.s_non)

    /** Setting with a few named values; the current one is marked in the list. */
    private fun pick(
        title: Int, values: List<Pair<String, Int>>, current: String, save: (String) -> Unit
    ): Item {
        val index = values.indexOfFirst { it.first == current }.coerceAtLeast(0)
        return Item(L.s(title), L.s(values[index].second)) {
            SymbianUi.alert(this)
                .setTitle(L.s(title))
                .setSingleChoiceItems(
                    values.map { L.s(it.second) }.toTypedArray(), index
                ) { dialog, which ->
                    save(values[which].first)
                    dialog.dismiss()
                    rebuildItems()
                }
                .show()
        }
    }

    private fun chooseFrom(title: String, options: List<String>, onChoose: (String) -> Unit) {
        SymbianUi.alert(this)
            .setTitle(title)
            .setItems(options.toTypedArray()) { _, which -> onChoose(options[which]) }
            .show()
    }

    private fun chooseWallpaper() {
        chooseFrom(
            L.s(R.string.s_fond_d_ecran),
            listOf(
                L.s(R.string.s_retro_du_theme), L.s(R.string.s_couleur_unie_2),
                L.s(R.string.s_image_de_la_galerie_2), L.s(R.string.s_fond_du_systeme)
            )
        ) { choice ->
            when (choice) {
                L.s(R.string.s_retro_du_theme) -> {
                    prefs.wallpaperMode = "retro"; rebuildItems()
                }
                L.s(R.string.s_couleur_unie_2) -> chooseWallpaperColor()
                L.s(R.string.s_fond_du_systeme) -> chooseSystemWallpaper()
                else -> pickWallpaperImage()
            }
        }
    }

    private fun chooseWallpaperColor() {
        val colors = listOf(
            L.s(R.string.r_color_lilac) to 0xFFD9C2EC.toInt(),
            L.s(R.string.r_color_pink) to 0xFFF7CFE0.toInt(),
            L.s(R.string.r_color_plum) to 0xFF2A1440.toInt(),
            L.s(R.string.r_color_wine) to 0xFF40101E.toInt(),
            L.s(R.string.r_color_blue) to 0xFF0B2A4A.toInt(),
            L.s(R.string.r_color_green) to 0xFF14401F.toInt(),
            L.s(R.string.s_gris_fonce) to 0xFF222222.toInt(),
            L.s(R.string.s_noir) to 0xFF000000.toInt()
        )
        chooseFrom(L.s(R.string.s_couleur_du_fond), colors.map { it.first }) { name ->
            prefs.wallpaperColor = colors.first { it.first == name }.second
            prefs.wallpaperMode = "solid"
            rebuildItems()
        }
    }

    private fun chooseWallpaperFit() {
        chooseFrom(L.s(R.string.s_cadrage_du_fond), listOf(L.s(R.string.s_remplir), L.s(R.string.s_ajuster), L.s(R.string.s_centrer))) { choice ->
            prefs.wallpaperFit = when (choice) {
                L.s(R.string.s_ajuster) -> "fit"
                L.s(R.string.s_centrer) -> "center"
                else -> "fill"
            }
            rebuildItems()
        }
    }

    private fun pickWallpaperImage() {
        // Garder les réglages en vie pendant Datafolder/la galerie,
        // sinon onUserLeaveHint() les ferme et le résultat est perdu.
        leavingForInternalScreen = true
        if (!ImagePicker.hasPermission(this)) {
            // Datafolder ne transmet pas de droit de lecture avec son
            // résultat : sans cette permission, Android refuse l'image.
            ImagePicker.requestPermission(this)
            return
        }
        if (!ImagePicker.launch(this, REQUEST_WALLPAPER)) {
            leavingForInternalScreen = false
            Toast.makeText(this, L.s(R.string.s_aucune_galerie_disponible), Toast.LENGTH_SHORT).show()
        }
    }

    private fun chooseSystemWallpaper() {
        if (!ImagePicker.hasPermission(this)) {
            // Sans lecture des images, Android ne donne que le fond
            // système par défaut, pas celui choisi dans Datafolder.
            pendingSystemWallpaper = true
            leavingForInternalScreen = true
            ImagePicker.requestPermission(this)
            return
        }
        applySystemWallpaperMode()
    }

    private fun applySystemWallpaperMode() {
        if (SymbianUi.systemWallpaperDrawable(this) == null) {
            Toast.makeText(
                this, L.s(R.string.s_fond_systeme_illisible_fond_precedent_co),
                Toast.LENGTH_LONG
            ).show()
            return
        }
        prefs.wallpaperMode = "system"
        SymbianUi.invalidateWallpaperCache()
        rebuildItems()
        Toast.makeText(this, L.s(R.string.s_fond_du_systeme_applique), Toast.LENGTH_SHORT).show()
    }

    private fun chooseIconPack() {
        val packs = IconPackManager.discover(this)
        val own = KireiiIcons.PACKS
        val labels = listOf(L.s(R.string.s_icones_originales)) + own.map { L.s(it.second) } +
            packs.map { it.label }
        // Choix par index : deux packs peuvent porter le même nom.
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.s_pack_d_icones))
            .setItems(labels.toTypedArray()) { _, choice ->
                if (choice in 1..own.size) {
                    prefs.iconPack = own[choice - 1].first
                    AppRepository(this).clearIconCache()
                    rebuildItems()
                    return@setItems
                }
                val which = if (choice == 0) 0 else choice - own.size
                prefs.iconPack = if (which == 0) "" else packs[which - 1].packageName
                AppRepository(this).clearIconCache()
                rebuildItems()
                // Diagnostic immédiat : un pack sans appfilter lisible ou
                // ne couvrant aucune application installée ne doit pas
                // échouer en silence.
                val message = if (which == 0) {
                    L.s(R.string.s_icones_originales)
                } else {
                    val installed = AppRepository(this).loadApps().map { it.component }
                    val d = IconPackManager.diagnose(
                        this, packs[which - 1].packageName, installed
                    )
                    when {
                        d.entries == 0 && !d.hasMasking ->
                            L.s(R.string.s_aucun_appfilter_lisible_format_non_suppo, labels[choice])
                        d.coveredApps == 0 && !d.hasMasking ->
                            L.s(R.string.s_icones_aucune_de_vos, labels[choice], d.entries) +
                                L.s(R.string.s_applications_couverte, d.totalApps)
                        d.hasMasking ->
                            L.s(R.string.s_str, labels[choice], d.coveredApps, d.totalApps) +
                                L.s(R.string.s_applications_couvertes_masque_applique_a)
                        else ->
                            L.s(R.string.s_str, labels[choice], d.coveredApps, d.totalApps) +
                                L.s(R.string.s_applications_couvertes)
                    }
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
            .show()
    }

    private fun chooseSoftkeyAction(left: Boolean) {
        val actions = listOf(
            L.s(R.string.app_label) to Prefs.ACTION_MENU,
            "Contacts" to Prefs.ACTION_CONTACTS,
            L.s(R.string.s_reglages) to Prefs.ACTION_SETTINGS,
            L.s(R.string.s_telephone) to Prefs.ACTION_PHONE,
            "Messages" to Prefs.ACTION_MESSAGES,
            L.s(R.string.photo_label) to Prefs.ACTION_CAMERA,
            L.s(R.string.s_musique) to Prefs.ACTION_MUSIC,
            "Notifications" to Prefs.ACTION_NOTIFICATIONS,
            L.s(R.string.s_application) to "choose_app"
        )
        chooseFrom(
            if (left) L.s(R.string.s_touche_gauche) else L.s(R.string.s_touche_droite),
            actions.map { it.first }
        ) { name ->
            val action = actions.first { it.first == name }.second
            if (action == "choose_app") {
                leavingForInternalScreen = true
                startActivity(
                    Intent(this, AppPickerActivity::class.java).putExtra(
                        AppPickerActivity.EXTRA_MODE,
                        if (left) AppPickerActivity.MODE_SOFTKEY_LEFT
                        else AppPickerActivity.MODE_SOFTKEY_RIGHT
                    )
                )
            } else {
                if (left) prefs.leftAction = action else prefs.rightAction = action
                rebuildItems()
            }
        }
    }

    // ---- Detected keys ----

    private fun showKeyBindings() {
        val bindings = prefs.keyBindings()
        val labels = listOf(L.s(R.string.x_key_detect)) + bindings.map {
            keyLabel(it.keyCode, it.scanCode) + "\n" + ActionExecutor.label(this, it.action)
        }
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.x_keys_title))
            .setItems(labels.toTypedArray()) { _, which ->
                val binding = bindings.getOrNull(which - 1)
                if (binding == null) detectKey() else editKeyBinding(binding)
            }
            .show()
    }

    private fun editKeyBinding(binding: Prefs.KeyBinding) {
        val change = L.s(R.string.x_key_change)
        chooseFrom(
            keyLabel(binding.keyCode, binding.scanCode),
            listOf(change, L.s(R.string.x_key_remove))
        ) { choice ->
            if (choice == change) {
                chooseKeyAction(binding.keyCode, binding.scanCode)
            } else {
                prefs.removeKeyBinding(binding)
                rebuildItems()
            }
        }
    }

    /**
     * Waits for a key. The dialog sees what the phone sends to apps; the
     * helper service, when it is on, also sees keys kept by the phone.
     */
    private fun detectKey() {
        val dialog = SymbianUi.alert(this)
            .setTitle(L.s(R.string.x_key_detect))
            .setMessage(
                L.s(R.string.x_key_press) + if (HelperService.isEnabled(this)) ""
                else "\n\n" + L.s(R.string.x_key_press_no_helper)
            )
            .create()
        var done = false
        fun found(keyCode: Int, scanCode: Int) {
            if (done || isFinishing) return
            done = true
            HelperService.learner = null
            dialog.dismiss()
            chooseKeyAction(keyCode, scanCode)
        }
        dialog.setOnKeyListener { _, keyCode, event ->
            when {
                // Back and OK cancel, arrows do nothing.
                keyCode == KeyEvent.KEYCODE_BACK -> false
                Prefs.isReservedKey(keyCode) -> {
                    if (event.action == KeyEvent.ACTION_DOWN &&
                        (keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                            keyCode == KeyEvent.KEYCODE_ENTER)
                    ) dialog.dismiss()
                    true
                }
                // On release, so the next dialog does not receive this key.
                event.action == KeyEvent.ACTION_UP -> {
                    found(keyCode, event.scanCode); true
                }
                else -> true
            }
        }
        dialog.setOnDismissListener { HelperService.learner = null }
        HelperService.learner = { keyCode, scanCode ->
            runOnUiThread { found(keyCode, scanCode) }
        }
        dialog.show()
    }

    private fun chooseKeyAction(keyCode: Int, scanCode: Int) {
        val openApp = L.s(R.string.x_key_open_app)
        val labels = listOf(openApp) + Prefs.KEY_ACTIONS.map { Prefs.actionLabel(it) }
        SymbianUi.alert(this)
            .setTitle(keyLabel(keyCode, scanCode))
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == 0) {
                    leavingForInternalScreen = true
                    startActivity(
                        Intent(this, AppPickerActivity::class.java)
                            .putExtra(AppPickerActivity.EXTRA_MODE, AppPickerActivity.MODE_KEY)
                            .putExtra(AppPickerActivity.EXTRA_KEY, keyCode)
                            .putExtra(AppPickerActivity.EXTRA_SCAN, scanCode)
                    )
                } else {
                    prefs.setKeyBinding(keyCode, scanCode, Prefs.KEY_ACTIONS[which - 1])
                    rebuildItems()
                }
            }
            .show()
    }

    private fun toggleKeysEverywhere() {
        if (!prefs.keysEverywhere && !HelperService.isEnabled(this)) {
            DeviceToggles.showSetup(this)
            return
        }
        prefs.keysEverywhere = !prefs.keysEverywhere
        rebuildItems()
    }

    private fun changeCameraControl() {
        if (prefs.cameraSystemSwitch) {
            leavingForInternalScreen = true
            DeviceToggles.toggleCamera(this)
        } else if (prefs.cameraRefused.isNotEmpty()) {
            leavingForInternalScreen = true
            DeviceToggles.showCameraRefused(this)
        } else if (DeviceToggles.cameraControlAllowed(this)) {
            DeviceToggles.releaseCameraControl(this)
            list.postDelayed({ if (!isFinishing) rebuildItems() }, 1000L)
        } else {
            leavingForInternalScreen = true
            DeviceToggles.toggleCamera(this)
        }
    }

    override fun onPause() {
        MagicSounds.hush()
        super.onPause()
        FileCopies.update(this)
        HelperService.learner = null
    }

    private fun softKeyCodesLabel(): String {
        fun code(keyCode: Int, scanCode: Int): String = when {
            keyCode != 0 && keyCode != KeyEvent.KEYCODE_UNKNOWN ->
                if (scanCode != 0) "$keyCode/scan $scanCode" else keyCode.toString()
            scanCode != 0 -> "scan $scanCode"
            else -> "auto"
        }
        val left = code(prefs.leftKeyCode, prefs.leftScanCode)
        val right = code(prefs.rightKeyCode, prefs.rightScanCode)
        return if (left == "auto" && right == "auto") "Auto" else "$left / $right"
    }

    private fun chooseSoftKeyCodes() {
        chooseFrom(
            L.s(R.string.s_codes_des_touches_programmables),
            listOf(L.s(R.string.s_apprendre_les_touches_2), L.s(R.string.s_reinitialiser_auto))
        ) { choice ->
            if (choice.startsWith(L.s(R.string.s_apprendre))) {
                learnSoftKeys()
            } else {
                prefs.clearLearnedSoftKeys()
                rebuildItems()
                Toast.makeText(
                    this, L.s(R.string.s_codes_reinitialises_soft_left_right_et_f),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    /**
     * Apprentissage des touches programmables sur l'appareil réel : leurs
     * codes varient selon les modèles de Keitai, on les capture donc ici
     * plutôt que de les deviner. OK central annule à tout moment.
     */
    private fun learnSoftKeys() {
        var step = 0 // 0 = touche gauche, 1 = touche droite
        var leftKeyCode = 0
        var leftScanCode = 0
        val dialog = SymbianUi.alert(this)
            .setTitle(L.s(R.string.s_apprendre_les_touches))
            .setMessage(
                L.s(R.string.s_appuyez_sur_la_touche_programmable_gauch) +
                    L.s(R.string.s_ok_central_pour_annuler)
            )
            .setCancelable(false)
            .create()
        dialog.setOnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN) {
                return@setOnKeyListener true
            }
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    dialog.dismiss()
                    Toast.makeText(this, L.s(R.string.s_apprentissage_annule), Toast.LENGTH_SHORT).show()
                }
                in Prefs.DANGEROUS_KEYS,
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                    // Flèches, volume et chiffres ne sont pas des touches
                    // programmables : on attend la vraie touche.
                }
                else -> {
                    if (step == 0) {
                        leftKeyCode = keyCode
                        leftScanCode = event.scanCode
                        step = 1
                        dialog.setMessage(
                            L.s(R.string.s_touche_gauche_n_n, keyLabel(keyCode, event.scanCode)) +
                                L.s(R.string.s_appuyez_maintenant_sur_la_touche_program) +
                                L.s(R.string.s_ok_central_pour_annuler)
                        )
                    } else if (keyCode == leftKeyCode && event.scanCode == leftScanCode) {
                        dialog.setMessage(
                            L.s(R.string.s_c_est_le_meme_code_que_la_touche_gauche) +
                                "(${keyLabel(keyCode, event.scanCode)}).\n\n" +
                                L.s(R.string.s_appuyez_sur_la_touche_programmable_droit) +
                                L.s(R.string.s_ou_ok_central_pour_annuler)
                        )
                    } else {
                        prefs.leftKeyCode = leftKeyCode
                        prefs.leftScanCode = leftScanCode
                        prefs.rightKeyCode = keyCode
                        prefs.rightScanCode = event.scanCode
                        dialog.dismiss()
                        rebuildItems()
                        Toast.makeText(
                            this,
                            L.s(R.string.s_touches_apprises_gauche) +
                                L.s(R.string.s_droite, keyLabel(leftKeyCode, leftScanCode)) +
                                keyLabel(keyCode, event.scanCode),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            true
        }
        dialog.show()
    }

    private fun keyLabel(keyCode: Int, scanCode: Int): String =
        if (keyCode != 0 && keyCode != KeyEvent.KEYCODE_UNKNOWN) {
            if (scanCode != 0) {
                "${KeyEvent.keyCodeToString(keyCode)} ($keyCode, scan $scanCode)"
            } else {
                "${KeyEvent.keyCodeToString(keyCode)} ($keyCode)"
            }
        } else {
            L.s(R.string.s_code_inconnu_scan, scanCode)
        }

    private fun requestHomeRole() {
        // RoleManager (API 29+) isolé dans HomeRole ; avant, écran
        // système « Accueil ». leavingForInternalScreen évite que
        // onUserLeaveHint() ferme les réglages sous l'écran système.
        HomeRole.request(this) { leavingForInternalScreen = true }
    }

    private fun showHelp() {
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.s_touches_physiques))
            .setMessage(L.s(R.string.help_text))
            .setPositiveButton("OK", null)
            .show()
    }

    private fun appVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (_: Exception) {
        ""
    }

    /**
     * Autorisation du type de réseau : sans elle, Android renvoie un
     * type inconnu et le signe 4G/3G ne peut pas s'afficher à côté de
     * l'opérateur. Entrée manuelle au clavier, jamais de relance en
     * boucle depuis l'accueil.
     */
    private fun requestPhonePermission() {
        if (NetworkStatus.hasPhonePermission(this)) {
            showAbout()
            return
        }
        // Avant Android 6, déjà accordée à l'installation : le
        // hasPhonePermission() ci-dessus a déjà répondu oui.
        Compat.requestPermission(
            this, android.Manifest.permission.READ_PHONE_STATE, REQUEST_PHONE
        )
    }

    private fun showAbout() {
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.app_name) + " " + appVersion())
            .setMessage(
                L.s(R.string.r_about) + "\n\n" + Compat.deviceDiagnostic() +
                    L.s(R.string.s_nmeteo) +
                    kireii.launcher.weather.Weather.lastError
                        .ifEmpty { L.s(R.string.s_aucune_erreur_recente) } +
                    L.s(R.string.s_npartage_de_connexion) +
                    prefs.hotspotRouteDiagnostic.ifEmpty {
                        L.s(R.string.s_bouton_partage_pas_encore_utilise)
                    } +
                    "\n\n" + NetworkStatus.diagnostic(this)
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showLicenses() {
        val text = android.widget.TextView(this).apply {
            text = L.s(R.string.licenses_text)
            textSize = 13f
            setTextColor(SymbianUi.TEXT)
            setPadding(dp(18), dp(12), dp(18), dp(12))
        }
        val scroll = android.widget.ScrollView(this).apply { addView(text) }
        SymbianUi.alert(this)
            .setTitle(L.s(R.string.s_licences_open_source))
            .setView(scroll)
            .setPositiveButton("OK", null)
            .show()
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
        if (requestCode == REQUEST_PHONE) {
            prefs.phonePermissionAsked = true
            val granted = grantResults.firstOrNull() ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            Toast.makeText(
                this,
                if (granted) {
                    L.s(R.string.s_type_de_reseau_autorise_le_4g_3g_s_affic) +
                        L.s(R.string.s_a_cote_de_l_operateur)
                } else {
                    L.s(R.string.s_refuse_pas_de_signe_4g_3g_sans_cette_aut)
                },
                Toast.LENGTH_LONG
            ).show()
            rebuildItems()
        }
        if (requestCode == REQUEST_SOUND_FILES) listSounds()
        if (requestCode == REQUEST_BACKUP && FileCopies.allowed(this)) {
            FileCopies.update(this)
            afterFiles?.invoke()
            afterFiles = null
        }
        if (requestCode == FileCopies.REQUEST) {
            FileCopies.update(this)
            rebuildItems()
        }
        if (requestCode == REQUEST_LOCATION) {
            if (grantResults.firstOrNull() ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                useCurrentPosition()
            } else {
                Toast.makeText(
                    this, L.s(R.string.s_position_refusee_choisissez_une_ville),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        if (requestCode == ImagePicker.PERMISSION_REQUEST) {
            if (grantResults.firstOrNull() ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                if (pendingSystemWallpaper) {
                    pendingSystemWallpaper = false
                    applySystemWallpaperMode()
                } else {
                    pickWallpaperImage()
                }
            } else {
                pendingSystemWallpaper = false
                Toast.makeText(
                    this,
                    L.s(R.string.s_permission_refusee_impossible_de_lire_l),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    @Deprecated("startActivityForResult reste le plus simple sans AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SOUND) {
            ImageImport.extractUri(data)?.let { takeSound(it) }
            return
        }
        val text = data?.getStringExtra(AskTextActivity.EXTRA_TEXT).orEmpty()
        when (requestCode) {
            REQUEST_CITY -> {
                if (resultCode == RESULT_OK) searchWeatherCity(text.take(80))
                if (resultCode == RESULT_FIRST_USER) useCurrentPosition()
            }
            REQUEST_PASSWORD -> when {
                resultCode == RESULT_FIRST_USER -> setPassword("")
                resultCode != RESULT_OK -> Unit
                text.length < MIN_PASSWORD -> Toast.makeText(
                    this, L.s(R.string.r_password_hint, MIN_PASSWORD), Toast.LENGTH_LONG
                ).show()
                else -> setPassword(text)
            }
            REQUEST_FILE_PASSWORD -> {
                if (resultCode == RESULT_OK) withPassword?.invoke(text)
                withPassword = null
            }
        }
        if (requestCode == REQUEST_WALLPAPER) {
            // Certaines galeries Keitai renvoient l'URI avec un code
            // différent de RESULT_OK : si une image est bien présente,
            // on l'importe. Une annulation sans image reste silencieuse.
            val uri = ImageImport.extractUri(data)
            if (uri == null) {
                if (resultCode == RESULT_OK) {
                    Toast.makeText(
                        this, L.s(R.string.s_aucune_image_recue_de_la_galerie), Toast.LENGTH_LONG
                    ).show()
                }
                return
            }
            val file = SymbianUi.wallpaperFile(this)
            val error = ImageImport.copyToFile(this, uri, file, MAX_WALLPAPER_BYTES)
            if (error != null) {
                Toast.makeText(
                    this, L.s(R.string.s_impossible_de_lire_l_image, error), Toast.LENGTH_LONG
                ).show()
                return
            }
            if (SymbianUi.decodeSampled(file, 960) == null) {
                Toast.makeText(
                    this, L.s(R.string.s_image_illisible_fond_precedent_conserve),
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            prefs.wallpaperMode = "image"
            SymbianUi.invalidateWallpaperCache()
            SymbianUi.refreshTheme(this, prefs)
            rebuildItems()
            Toast.makeText(this, L.s(R.string.s_fond_d_ecran_applique), Toast.LENGTH_SHORT).show()
            SymbianUi.alert(this)
                .setTitle(L.s(R.string.s_fond_d_ecran))
                .setMessage(L.s(R.string.s_appliquer_aussi_cette_image_comme_fond_d))
                .setPositiveButton(L.s(R.string.s_oui)) { _, _ -> applySystemWallpaper() }
                .setNegativeButton(L.s(R.string.s_non), null)
                .show()
        }
    }

    private fun applySystemWallpaper() {
        try {
            val bmp = SymbianUi.decodeSampled(SymbianUi.wallpaperFile(this), 1080)
            if (bmp != null) {
                WallpaperManager.getInstance(this).setBitmap(bmp)
                Toast.makeText(this, L.s(R.string.s_fond_systeme_mis_a_jour), Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, L.s(R.string.s_echec_de_la_mise_a_jour_du_fond_systeme), Toast.LENGTH_SHORT).show()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Keys.record(event)
        Keys.canonical(event)?.let { return dispatchKeyEvent(it) }
        // Touche maintenue : ne pas invoquer l'action en rafale
        // (bascules qui s'annulent, dialogues empilés). Flèches libres.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount > 0 &&
            event.keyCode !in intArrayOf(
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_MUTE
            )
        ) return true
        if (event.action == KeyEvent.ACTION_DOWN) {
            when {
                prefs.isRightSoftKey(event) -> {
                    goBack(); return true
                }
            }
        }
        if (prefs.isLeftSoftKey(event)) {
            return keyRelease.handle(event) { items.getOrNull(selectedPos)?.action?.invoke() }
        }
        if (searching && (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                event.keyCode == KeyEvent.KEYCODE_ENTER)
        ) return keyRelease.handle(event) { items.getOrNull(selectedPos)?.action?.invoke() }
        if (!searching && openGroup == 0 && event.keyCode == KeyEvent.KEYCODE_POUND) {
            return keyRelease.handle(event) { startSearch() }
        }
        val sound = items.getOrNull(selectedPos)?.sound.orEmpty()
        if (sound.isNotEmpty() && event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
                event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
        ) {
            val step = if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
            setLevel(sound, prefs.soundLevel(sound) + step)
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && items.size > 0 &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
                event.keyCode == KeyEvent.KEYCODE_DPAD_UP)
        ) {
            val step = if (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) 1 else -1
            var next = selectedPos
            for (i in items.indices) {
                next = SymbianUi.nextRow(next, step, items.size, event)
                if (items[next].fixed == Fixed.NO) break
            }
            if (items[next].fixed == Fixed.NO) selectedPos = next
            // The headings above the first setting come into view with it.
            val above = items.take(selectedPos).all { it.fixed != Fixed.NO }
            if (above) list.setSelection(0)
            SymbianUi.moveSelection(list, selectedPos)
            // So does an explanation below the last one.
            if (items.drop(selectedPos + 1).all { it.fixed != Fixed.NO }) {
                list.post { list.smoothScrollToPosition(items.size - 1) }
            }
            highlight()
            list.post { highlight() }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private inner class SettingsAdapter : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Item = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val item = items[position]
            val row = (convertView as? LinearLayout) ?: LinearLayout(this@SettingsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(11), dp(10), dp(11))
                addView(SymbianUi.text(this@SettingsActivity, "", 15f).apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    maxLines = 1
                })
                addView(
                    SymbianUi.text(this@SettingsActivity, "", 13f, SymbianUi.TEXT_DIM, gravity = Gravity.END)
                        .apply { maxLines = 1 }
                )
                addView(ValueSliderView(this@SettingsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(110), dp(18)).apply { leftMargin = dp(8) }
                    setOnTouchListener { view, event ->
                        val sound = view.tag as? String ?: return@setOnTouchListener false
                        view.parent.requestDisallowInterceptTouchEvent(true)
                        if (event.actionMasked == android.view.MotionEvent.ACTION_UP) {
                            setLevel(sound, Math.ceil(10.0 * event.x / view.width).toInt())
                        }
                        true
                    }
                })
            }
            (row.getChildAt(0) as TextView).apply {
                text = item.title
                maxLines = if (item.fixed == Fixed.NOTE) 6 else 1
                textSize = if (item.fixed == Fixed.NO) 15f else 13f
                setTypeface(null, if (item.fixed == Fixed.HEADING) android.graphics.Typeface.BOLD
                    else android.graphics.Typeface.NORMAL)
                setTextColor(if (item.fixed == Fixed.NO) SymbianUi.TEXT else SymbianUi.TEXT_DIM)
            }
            row.setPadding(dp(10), dp(if (item.fixed == Fixed.HEADING) 14 else if (item.fixed == Fixed.NOTE) 3 else 11),
                dp(10), dp(if (item.fixed == Fixed.NO) 11 else 4))
            (row.getChildAt(1) as TextView).text = item.value
            (row.getChildAt(2) as ValueSliderView).apply {
                tag = item.sound
                visibility = if (item.sound.isEmpty()) View.GONE else View.VISIBLE
                if (item.sound.isNotEmpty()) fraction = prefs.soundLevel(item.sound) / 10f
            }
            SymbianUi.highlightRow(row, position == selectedPos)
            return row
        }
    }

    private fun dp(value: Int): Int = SymbianUi.dp(this, value)

    companion object {
        private val LOOKS = listOf("true" to R.string.r_look_icons, "false" to R.string.r_look_names)
        private val APP_LOOKS =
            listOf("true" to R.string.w_look_both, "false" to R.string.r_look_icons)
        private const val MIN_PASSWORD = 8
        private const val REQUEST_WALLPAPER = 41
        private const val REQUEST_PHONE = 45
        private const val REQUEST_LOCATION = 44
        private const val MAX_WALLPAPER_BYTES = 32L * 1024 * 1024
        private const val REQUEST_HOME_ROLE = 43
        private const val REQUEST_SOUND = 46
        private const val REQUEST_SOUND_FILES = 47
        private const val REQUEST_BACKUP = 48
        private const val REQUEST_CITY = 49
        /** Opens one page right away, by a name of [PAGES]. */
        const val EXTRA_GROUP = "group"
        private val PAGES = mapOf(
            "phone" to R.string.r_group_phone, "sounds" to R.string.r_group_sounds,
            "backup" to R.string.c_group_backup, "home" to R.string.r_group_home,
            "look" to R.string.r_group_look
        )
        private val PARENTS = listOf(
            R.string.e_page_notify, R.string.e_page_ring, R.string.e_page_flip, R.string.e_page_remind
        ).associateWith { R.string.r_group_sounds }
        private const val REQUEST_PASSWORD = 50
        private const val REQUEST_FILE_PASSWORD = 51
    }
}


