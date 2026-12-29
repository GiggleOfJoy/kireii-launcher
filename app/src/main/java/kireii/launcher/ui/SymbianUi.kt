package kireii.launcher.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import kireii.launcher.R
import kireii.launcher.prefs.Prefs
import java.io.File

/** Palette et fabriques de vues : angles droits, texte compact. */
object SymbianUi {

    enum class Style { SAKURA_DAY, SAKURA_NIGHT }

    /** Colours of the theme. */
    val sakura: SakuraArt.Palette
        get() = if (style == Style.SAKURA_NIGHT) SakuraArt.NIGHT else SakuraArt.DAY

    /** The pixel font only where it stays easy to read. */
    private fun pixelText(bold: Boolean, sizeSp: Float) = bold && sizeSp >= 13f

    fun styleFor(prefs: Prefs): Style {
        val light = when (prefs.themeStyle) {
            Prefs.THEME_SAKURA_DAY -> true
            Prefs.THEME_SAKURA_NIGHT -> false
            else -> {
                val now = java.util.Calendar.getInstance().let {
                    it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE)
                }
                val from = prefs.lightFrom
                val to = prefs.darkFrom
                // The light part may also run past midnight.
                if (from < to) now in from until to else now >= from || now < to
            }
        }
        return if (light) Style.SAKURA_DAY else Style.SAKURA_NIGHT
    }

    var style: Style = Style.SAKURA_DAY
        private set

    // Fermeture en cascade des écrans internes (menu, réglages,
    // notifications, sélecteur) quand l'utilisateur quitte vers Home ou
    // une application externe : l'écran du dessus pose ce drapeau en se
    // fermant, chaque écran interne dessous se ferme à son tour en
    // reprenant, et l'accueil l'efface. Sans cela, l'écran resté sous
    // celui fermé (menu sous les réglages, par exemple) réapparaît plus
    // tard au-dessus de l'accueil et le Keitai affiche « Another App is
    // running. Display? » à l'appui sur Home.
    var closeInternalScreens = false
    // Palette dérivée de la couleur du fond d'écran par refreshTheme() :
    // fond vert -> barres, panneaux et surbrillances verts, etc.
    var BLUE_DARK = 0xFF071C33.toInt(); private set
    var BLUE = 0xFF0E3A66.toInt(); private set
    var BLUE_MID = 0xFF1B5FA8.toInt(); private set
    var BLUE_LIGHT = 0xFF7FB6E8.toInt(); private set
    var HIGHLIGHT = 0xFF2E7CC4.toInt(); private set
    var HIGHLIGHT_BORDER = 0xFFBFE0FF.toInt(); private set
    var TEXT = Color.WHITE; private set
    var TEXT_DIM = 0xFFC7DCEF.toInt(); private set
    var PANEL = 0xB30A2A4D.toInt(); private set

    // Texte des surfaces internes (sélection D-pad, panneaux, barres) :
    // noir ou blanc selon la luminance réelle des couleurs de surface
    // dérivées du fond, jamais blanc forcé. Un fond jaune donne une
    // surbrillance jaune pâle : le texte y passe en noir. Les couleurs
    // de surface sont en outre ajustées (assombries ou éclaircies)
    // jusqu'à un contraste WCAG d'au moins 4,5:1 sur tout le dégradé.
    var SELECTED_TEXT = Color.WHITE; private set
    var SELECTED_TEXT_DIM = 0xFFF2F2F2.toInt(); private set
    var PANEL_TEXT = Color.WHITE; private set
    var PANEL_TEXT_DIM = 0xFFF2F2F2.toInt(); private set
    var PANEL_FOCUSED_TEXT = Color.WHITE; private set
    var PANEL_FOCUSED_TEXT_DIM = 0xFFF2F2F2.toInt(); private set
    var BAR_TEXT = Color.WHITE; private set
    var BAR_TEXT_DIM = 0xFFF2F2F2.toInt(); private set

    // Texte posé directement sur le fond d'écran (heure, date, météo,
    // libellés des favoris) : noir ou blanc selon la luminance réelle
    // du fond échantillonnée par refreshTheme(), jamais la couleur du
    // thème seule. HOME_SCRIM est la plaque semi-opaque posée derrière
    // ces zones quand le fond est trop hétérogène pour qu'une seule
    // couleur de texte reste lisible partout ; transparente sinon.
    var HOME_TEXT = Color.WHITE; private set
    var HOME_TEXT_DIM = 0xFFF2F2F2.toInt(); private set
    var HOME_SCRIM = Color.TRANSPARENT; private set
    // Fond globalement clair : les panneaux et voiles semi-transparents
    // sont renforcés pour que leur texte reste lisible dessus.
    var wallpaperIsLight = false; private set
    // Clé du dernier calcul de contraste : l'accueil se reconstruit
    // quand elle change, même si la couleur dominante du fond (donc
    // la palette) n'a pas bougé.
    var homeContrastKey: String? = null; private set

    private var themeBase: Int? = null
    private var pixelFont: Typeface? = null
    // Typeface.create() à chaque texte créé : deux instances suffisent.
    private val sansNormal: Typeface by lazy {
        Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val sansBold: Typeface by lazy {
        Typeface.create("sans-serif", Typeface.BOLD)
    }
    // État de surbrillance déjà appliqué par vue (évite de recréer les
    // drawables de fond à chaque touche). WeakHashMap : les vues
    // recyclées/détruites ne fuient pas. Thread UI uniquement.
    private val highlightState = java.util.WeakHashMap<View, Int>()
    // Dernier état de libellé d'application appliqué par vue : évite
    // de redémarrer le défilement (marquee) à chaque touche quand
    // ni le nom, ni la largeur, ni la sélection n'ont changé.
    private val appLabelState = java.util.WeakHashMap<TextView, String>()

    /** Vraie police pixel 5x7 embarquée (assets/pixel.ttf). */
    fun pixelTypeface(context: Context): Typeface {
        pixelFont?.let { return it }
        val tf = try {
            Typeface.createFromAsset(context.assets, "pixel.ttf")
        } catch (_: Exception) {
            Typeface.MONOSPACE
        }
        pixelFont = tf
        return tf
    }
    private var retroCache: Bitmap? = null
    private var wallpaperCache: Bitmap? = null
    private var wallpaperCacheKey: String? = null
    private var imageColorCacheKey: String? = null
    private var imageColorCache: Int = 0xFF0E3A66.toInt()

    /**
     * Recalcule la palette depuis le fond choisi. Retourne true si la
     * couleur de base a changé (l'écran doit alors se reconstruire).
     */
    fun refreshTheme(context: Context, prefs: Prefs): Boolean {
        seeThrough = prefs.seeThrough
        val baseColor = when (prefs.wallpaperMode) {
            "solid" -> prefs.wallpaperColor
            "image" -> dominantImageColor(context)
            "system" -> dominantSystemColor(context)
            else -> 0xFF0E3A66.toInt()
        }
        val newStyle = styleFor(prefs)
        // La clé de contraste suit le fond réel (fichier image, couleur
        // unie, cadrage) : changer de photo pour une autre de même
        // teinte dominante mais claire au lieu de sombre doit quand
        // même recalculer la couleur du texte d'accueil. Pour le fond
        // système, seule la couleur dominante est stable entre deux
        // retours à l'accueil (pas d'identifiant avant l'API 24).
        val contrastKey = when (prefs.wallpaperMode) {
            "solid" -> "solid/${prefs.wallpaperColor}/$newStyle"
            "image" -> {
                val file = wallpaperFile(context)
                if (file.exists()) {
                    "image/${file.lastModified()}/${file.length()}/" +
                        "${prefs.wallpaperFit}/$newStyle"
                } else {
                    "retro/$newStyle"
                }
            }
            "system" -> "system/$baseColor/${prefs.wallpaperFit}/$newStyle"
            else -> "retro/$newStyle"
        }
        if (baseColor == themeBase && newStyle == style &&
            contrastKey == homeContrastKey
        ) return false
        themeBase = baseColor
        style = newStyle
        homeContrastKey = contrastKey
        // Fixed palette: always lilac, whatever the wallpaper.
        val p = sakura
        BLUE_DARK = p.screen
        BLUE = p.bar
        BLUE_MID = p.petalDark
        BLUE_LIGHT = p.barTop
        HIGHLIGHT = p.selection
        HIGHLIGHT_BORDER = p.focusLine
        TEXT = p.text
        TEXT_DIM = p.textDim
        PANEL = p.panel
        // Pairs chosen by hand, all at 4.5:1 or better.
        SELECTED_TEXT = p.selectedText; SELECTED_TEXT_DIM = p.selectedText
        PANEL_TEXT = p.text; PANEL_TEXT_DIM = p.textDim
        PANEL_FOCUSED_TEXT = p.text; PANEL_FOCUSED_TEXT_DIM = p.text
        BAR_TEXT = p.text; BAR_TEXT_DIM = p.text
        computeHomeContrast(context, prefs)
        // Ne jamais recycler ces bitmaps : des écrans en arrière-plan
        // (accueil sous les réglages) les affichent encore et Android
        // crashe au dessin d'un bitmap recyclé. On lâche les références,
        // le GC libérera la mémoire native.
        retroCache = null
        wallpaperCache = null; wallpaperCacheKey = null
        return true
    }

    /** Luminance relative WCAG d'une couleur (0 = noir, 1 = blanc). */
    private fun relativeLuminance(color: Int): Double {
        fun channel(value: Int): Double {
            val c = value / 255.0
            return if (c <= 0.03928) c / 12.92
            else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(Color.red(color)) +
            0.7152 * channel(Color.green(color)) +
            0.0722 * channel(Color.blue(color))
    }

    /** Contraste WCAG entre deux couleurs opaques (1 à 21). */
    fun contrastRatio(a: Int, b: Int): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /**
     * Choisit la couleur du texte d'accueil posé sur le fond.
     *
     * La zone échantillonnée est le haut de l'image (heure, météo,
     * favoris), sur une grille bornée : coût négligeable sur 1 Go.
     * Texte blanc si au moins 90 % des pixels échantillonnés lui
     * donnent un contraste WCAG d'au moins 4,5:1, texte noir dans le
     * cas symétrique. Entre les deux (photo multicolore, fond moyen),
     * aucune couleur seule ne suffit : plaque semi-opaque claire ou
     * sombre selon la luminance moyenne, assez dense pour que le
     * texte garde 4,5:1 même sur le pixel le plus défavorable.
     */
    private fun computeHomeContrast(context: Context, prefs: Prefs) {
        var darkFrac = 1.0
        var lightFrac = 0.0
        var meanLum = 0.0
        fun fromBitmap(bmp: Bitmap) {
            if (bmp.width <= 0 || bmp.height <= 0) return
            // Haut de l'image : c'est là que vivent heure et favoris.
            // Le cadrage réel (crop/fit) déplace un peu la zone, la
            // plaque couvre les cas où l'échantillon serait optimiste.
            val zoneHeight = (bmp.height * 0.45f).toInt().coerceAtLeast(1)
            val stepX = (bmp.width / 48).coerceAtLeast(1)
            val stepY = (zoneHeight / 48).coerceAtLeast(1)
            var dark = 0; var light = 0; var total = 0; var sum = 0.0
            var y = 0
            while (y < zoneHeight) {
                var x = 0
                while (x < bmp.width) {
                    val lum = relativeLuminance(bmp.getPixel(x, y))
                    // Contraste 4,5:1 : blanc si L <= 0,183, noir si
                    // L >= 0,175 (formule WCAG des deux côtés).
                    if (lum <= 0.183) dark++
                    if (lum >= 0.175) light++
                    sum += lum
                    total++
                    x += stepX
                }
                y += stepY
            }
            if (total > 0) {
                darkFrac = dark.toDouble() / total
                lightFrac = light.toDouble() / total
                meanLum = sum / total
            }
        }
        when (prefs.wallpaperMode) {
            "solid" -> {
                val lum = relativeLuminance(prefs.wallpaperColor)
                darkFrac = if (lum <= 0.183) 1.0 else 0.0
                lightFrac = if (lum >= 0.175) 1.0 else 0.0
                meanLum = lum
            }
            "image" -> {
                val file = wallpaperFile(context)
                val bmp = if (file.exists()) decodeSampled(file, 64) else null
                if (bmp != null) {
                    fromBitmap(bmp)
                    bmp.recycle()
                } else {
                    fromBitmap(retroWallpaper(120, 200))
                }
            }
            "system" -> {
                val bmp = (systemWallpaperDrawable(context) as? BitmapDrawable)
                    ?.bitmap
                if (bmp != null) fromBitmap(bmp)
                else fromBitmap(retroWallpaper(120, 200))
            }
            else -> fromBitmap(retroWallpaper(120, 200))
        }
        wallpaperIsLight = lightFrac > 0.5 || meanLum > 0.25
        when {
            darkFrac >= 0.90 -> {
                HOME_TEXT = Color.WHITE
                HOME_TEXT_DIM = 0xFFF2F2F2.toInt()
                HOME_SCRIM = Color.TRANSPARENT
            }
            lightFrac >= 0.90 -> {
                HOME_TEXT = Color.BLACK
                HOME_TEXT_DIM = 0xFF262626.toInt()
                HOME_SCRIM = Color.TRANSPARENT
            }
            meanLum >= 0.20 -> {
                // Fond hétérogène plutôt clair : plaque blanche dense,
                // texte noir. Alpha 0xC2 : même sur un pixel noir, le
                // fond effectif reste assez clair pour 4,5:1.
                HOME_TEXT = Color.BLACK
                HOME_TEXT_DIM = 0xFF262626.toInt()
                HOME_SCRIM = 0xC2FFFFFF.toInt()
            }
            else -> {
                // Fond hétérogène plutôt sombre : plaque noire dense,
                // texte blanc, même garantie sur un pixel blanc.
                HOME_TEXT = Color.WHITE
                HOME_TEXT_DIM = 0xFFF2F2F2.toInt()
                HOME_SCRIM = 0xB8000000.toInt()
            }
        }
        // Plum or pale lilac instead of plain black or white; as dark or
        // as light, so the choice made above still holds.
        if (HOME_TEXT == Color.BLACK) {
            HOME_TEXT = SakuraArt.DAY.text
            HOME_TEXT_DIM = SakuraArt.DAY.text
            if (HOME_SCRIM != Color.TRANSPARENT) HOME_SCRIM = 0xE0FCF7FF.toInt()
        } else {
            HOME_TEXT = SakuraArt.NIGHT.text
            HOME_TEXT_DIM = SakuraArt.NIGHT.text
            if (HOME_SCRIM != Color.TRANSPARENT) HOME_SCRIM = 0xD81C1233.toInt()
        }
    }

    /** Plate behind the clock and favourites, only on a picture with many colours. */
    fun homeScrimDrawable(): Drawable? =
        if (HOME_SCRIM == Color.TRANSPARENT) null
        else SakuraArt.box(HOME_SCRIM, HOME_SCRIM, sakura.line)

    /** Couleur dominante approximative de l'image de fond (moyenne pondérée). */
    private fun dominantImageColor(context: Context): Int {
        val file = wallpaperFile(context)
        if (!file.exists()) return 0xFF0E3A66.toInt()
        val key = "${file.lastModified()}/${file.length()}"
        if (key == imageColorCacheKey) return imageColorCache
        val bmp = decodeSampled(file, 64)
        if (bmp == null) return 0xFF0E3A66.toInt()
        var r = 0.0; var g = 0.0; var b = 0.0; var weight = 0.0
        val stepX = (bmp.width / 32).coerceAtLeast(1)
        val stepY = (bmp.height / 32).coerceAtLeast(1)
        val hsv = FloatArray(3)
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val pixel = bmp.getPixel(x, y)
                Color.colorToHSV(pixel, hsv)
                // Les pixels colorés et ni trop sombres ni trop clairs
                // représentent mieux la teinte perçue de l'image.
                val w = 0.2 + hsv[1] * (1.0 - kotlin.math.abs(hsv[2] - 0.5f))
                r += Color.red(pixel) * w
                g += Color.green(pixel) * w
                b += Color.blue(pixel) * w
                weight += w
                x += stepX
            }
            y += stepY
        }
        bmp.recycle()
        val color = if (weight > 0) {
            Color.rgb((r / weight).toInt(), (g / weight).toInt(), (b / weight).toInt())
        } else {
            0xFF0E3A66.toInt()
        }
        imageColorCacheKey = key
        imageColorCache = color
        return color
    }

    /** Force le redécodage du fond personnalisé/systeme au prochain
     *  affichage, même si taille et horodatage n'ont pas changé. */
    fun invalidateWallpaperCache() {
        wallpaperCache = null
        wallpaperCacheKey = null
        imageColorCacheKey = null
        systemWallpaperCacheKey = null
    }

    private var systemWallpaperCacheKey: String? = null
    private var systemWallpaperCache: Drawable? = null

    /** Fond d'écran du système, tel que choisi par exemple dans
     *  Datafolder. Null si illisible ou permission absente. */
    fun systemWallpaperDrawable(context: Context): Drawable? {
        return try {
            val manager = WallpaperManager.getInstance(context)
            // getWallpaperId() date de l'API 24 : avant, clé par
            // tranche de 30 s pour ne pas servir un fond périmé
            // après un changement dans Datafolder.
            val id = if (android.os.Build.VERSION.SDK_INT >= 24) {
                try {
                    manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
                } catch (_: Exception) {
                    -1
                }
            } else {
                -1
            }
            val key = if (id >= 0) {
                "system/$id"
            } else {
                "system/legacy/" + (System.currentTimeMillis() / 30000L)
            }
            if (key == systemWallpaperCacheKey) {
                systemWallpaperCache
            } else {
                @Suppress("DEPRECATION")
                val drawable = manager.drawable
                systemWallpaperCache = drawable
                systemWallpaperCacheKey = key
                drawable
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun dominantSystemColor(context: Context): Int {
        val drawable = systemWallpaperDrawable(context) as? BitmapDrawable
            ?: return 0xFF0E3A66.toInt()
        val bmp = drawable.bitmap ?: return 0xFF0E3A66.toInt()
        if (bmp.width <= 0 || bmp.height <= 0) return 0xFF0E3A66.toInt()
        var r = 0.0; var g = 0.0; var b = 0.0; var weight = 0.0
        val stepX = (bmp.width / 32).coerceAtLeast(1)
        val stepY = (bmp.height / 32).coerceAtLeast(1)
        val hsv = FloatArray(3)
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val pixel = bmp.getPixel(x, y)
                Color.colorToHSV(pixel, hsv)
                val w = 0.2 + hsv[1] * (1.0 - kotlin.math.abs(hsv[2] - 0.5f))
                r += Color.red(pixel) * w
                g += Color.green(pixel) * w
                b += Color.blue(pixel) * w
                weight += w
                x += stepX
            }
            y += stepY
        }
        return if (weight > 0) {
            Color.rgb((r / weight).toInt(), (g / weight).toInt(), (b / weight).toInt())
        } else {
            0xFF0E3A66.toInt()
        }
    }

    fun currentThemeBase(): Int? = themeBase

    /** Fond des écrans secondaires, assorti au thème. */
    fun screenBackground(): Int = BLUE_DARK

    /** Copy of [Prefs.seeThrough], read with the theme. */
    private var seeThrough = 1
    private val PANEL_ALPHA = intArrayOf(0xE6, 0xB4, 0x8C)
    private val OVERLAY_ALPHA = intArrayOf(0xD9, 0xA6, 0x80)

    fun overlayColor(): Int = withAlpha(BLUE_DARK, OVERLAY_ALPHA[seeThrough])

    /** Applique la luminosité choisie dans le launcher, sans permission. */
    fun applyBrightness(activity: android.app.Activity, prefs: Prefs) {
        // Toujours écrire la valeur, y compris « Auto » : sinon un écran
        // gardait l'ancienne luminosité forcée après un retour à Auto
        // fait depuis un autre écran.
        val attrs = activity.window.attributes
        attrs.screenBrightness = if (prefs.brightness >= 0) {
            prefs.brightness / 255f
        } else {
            android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        activity.window.attributes = attrs
    }

    /**
     * Fenêtre d'options assortie au thème courant, fond toujours
     * opaque : sur Android 5.1 (SHF34), le windowBackground du thème
     * Dialog.Alert est ignoré et le dialogue devient semi-transparent,
     * illisible sur l'écran derrière. On force donc fond et couleurs
     * de texte à l'affichage, en un seul endroit pour tous les
     * dialogues (About, aide, licences, options, confirmations).
     */
    fun alert(context: Context): android.app.AlertDialog.Builder {
        val theme = if (style == Style.SAKURA_NIGHT) R.style.DialogSakuraNight
            else R.style.DialogSakuraDay
        return object : android.app.AlertDialog.Builder(context, theme) {
            // show() also builds its dialog here.
            override fun create(): android.app.AlertDialog =
                super.create().apply { setOnKeyListener(DialogKeys(Prefs(context))) }

            override fun show(): android.app.AlertDialog {
                val dialog = super.show()
                sakura.let {
                    dialog.window?.setBackgroundDrawable(
                        SakuraArt.box(it.panel, it.panelTop, it.line, double = true)
                    )
                }
                dialog.window?.let { Compat.hideSystemBars(it) }
                // A bar that stays visible tells that there is more to read.
                DialogKeys.messageScroller(dialog)?.isScrollbarFadingEnabled = false
                dialog.window?.decorView?.let { forceTextColor(it, TEXT) }
                return dialog
            }
        }
    }

    /**
     * Selects a row the way ordinary menus do: the box moves over the rows
     * and the list only scrolls when the box reaches the edge. Android's
     * setSelection() alone always scrolls the chosen row to the top.
     */
    fun moveSelection(list: android.widget.AbsListView, position: Int) {
        val first = list.firstVisiblePosition
        val child = list.getChildAt(position - first)
        val top = list.paddingTop
        val bottom = list.height - list.paddingBottom
        if (list.childCount == 0 || bottom <= top) {
            list.setSelection(position)
            return
        }
        val y = when {
            child != null && child.top >= top && child.bottom <= bottom -> child.top
            position <= first || (child != null && child.top < top) -> top
            else -> {
                val height = child?.height ?: rowHeight(list, position)
                (bottom - height).coerceAtLeast(top)
            }
        }
        list.setSelectionFromTop(position, y - top)
    }

    /**
     * The row after [position], from the last one to the first and back. A key
     * that is held down stops at the end instead of running round.
     */
    fun nextRow(position: Int, step: Int, count: Int, event: KeyEvent): Int {
        val next = position + step
        return when {
            count <= 0 || next in 0 until count -> next.coerceAtLeast(0)
            event.repeatCount > 0 -> next.coerceIn(0, count - 1)
            else -> if (next < 0) count - 1 else 0
        }
    }

    private fun rowHeight(list: android.widget.AbsListView, position: Int): Int {
        // Grid cells share the height of their neighbours; list rows may
        // have one or two lines, so the coming row is measured.
        if (list is android.widget.GridView) return list.getChildAt(list.childCount - 1).height
        val row = list.adapter.getView(position, null, list)
        row.measure(
            View.MeasureSpec.makeMeasureSpec(
                list.width - list.paddingLeft - list.paddingRight, View.MeasureSpec.EXACTLY
            ),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        return row.measuredHeight
    }

    private fun forceTextColor(view: View, color: Int) {
        if (view is TextView) view.setTextColor(color)
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) forceTextColor(view.getChildAt(i), color)
        }
    }

    /**
     * Libellé d'application (grille, dossiers, favoris), seul point
     * de logique pour les trois surfaces.
     *
     * Au repos : jamais de débordement ni de « ... ». Deux lignes
     * maximum, retour à la ligne aux mots entiers ; si le nom ne
     * tient toujours pas, il est tronqué proprement, abrégé avec un
     * point final, mesuré à la largeur réelle de la cellule.
     *
     * Sous le curseur D-pad ([selected]) : si le nom complet ne
     * tient pas en deux lignes, il défile en marquee sur une ligne
     * (vitesse et délai de départ standards Android, lisibles sur
     * petit écran) ; il revient au tronqué dès que le curseur part.
     * Aucune animation hors sélection : un seul libellé défile à la
     * fois, et seulement celui sous le curseur.
     */
    fun appLabel(label: TextView, name: String, widthDp: Int, selected: Boolean = false) {
        val state = "$name|${widthDp}|$selected|${label.paint.textSize}|$style"
        if (appLabelState[label] == state) return
        appLabelState[label] = state
        // Marge de mesure : les paddings de cellule et le liseré de
        // sélection mangent quelques dp, le texte mesuré doit tenir
        // dans ce qui reste, pas dans la cellule théorique.
        val widthPx = dp(label.context, (widthDp - 4).coerceAtLeast(24))
        if (selected && lineCount(name, label.paint, widthPx) > 2) {
            label.setSingleLine(true)
            label.ellipsize = android.text.TextUtils.TruncateAt.MARQUEE
            label.marqueeRepeatLimit = -1
            label.isHorizontalFadingEdgeEnabled = true
            label.gravity = Gravity.CENTER_VERTICAL or Gravity.START
            label.text = name
            // Le marquee Android ne défile que sur une vue sélectionnée
            // ou focalisée ; isSelected ne touche ni au fond (géré par
            // highlightRow) ni au focus clavier de l'écran.
            label.isSelected = true
        } else {
            label.isSelected = false
            label.isHorizontalFadingEdgeEnabled = false
            label.setSingleLine(false)
            label.maxLines = 2
            label.ellipsize = null
            label.gravity = Gravity.CENTER
            label.text = abbreviateToFit(name, label.paint, widthPx)
        }
    }

    /** A bar at the right that always shows where in a long list one is. */
    fun scrollbar(list: View) {
        list.isVerticalScrollBarEnabled = true
        list.isScrollbarFadingEnabled = false
        list.scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
        list.scrollBarSize = dp(list.context, 4)
        if (android.os.Build.VERSION.SDK_INT < 29) return
        // See-through, so that it stays behind what the list shows.
        fun bar(color: Int, alpha: Int) = android.graphics.drawable.GradientDrawable().apply {
            setColor(color and 0xFFFFFF or (alpha shl 24))
            cornerRadius = dp(list.context, 2).toFloat()
        }
        list.verticalScrollbarThumbDrawable = bar(sakura.petalDark, 0xA6)
        list.verticalScrollbarTrackDrawable = bar(sakura.petalDark, 0x2E)
    }

    /** One line that ends in "…", and moves along while its row is selected. */
    fun oneLine(label: TextView, selected: Boolean) {
        if (label.isSelected == selected && label.maxLines == 1) return
        label.setSingleLine(true)
        label.ellipsize = if (selected) android.text.TextUtils.TruncateAt.MARQUEE
            else android.text.TextUtils.TruncateAt.END
        label.marqueeRepeatLimit = -1
        label.isSelected = selected
    }

    /** Room for two lines of an app name. */
    fun appLabelHeight(label: TextView): Int {
        val fm = label.paint.fontMetrics
        return ((fm.descent - fm.ascent) * 1.3f * 2).toInt() +
            label.paddingTop + label.paddingBottom
    }

    private fun lineCount(
        text: String,
        paint: android.text.TextPaint,
        widthPx: Int
    ): Int = android.text.StaticLayout(
        text, paint, widthPx,
        android.text.Layout.Alignment.ALIGN_CENTER, 1f, 0f, false
    ).lineCount

    private fun abbreviateToFit(name: String, paint: android.text.TextPaint, widthPx: Int): String {
        if (lineCount(name, paint, widthPx) <= 2) return name
        var low = 1
        var high = name.length
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (lineCount(name.take(mid).trimEnd() + ".", paint, widthPx) <= 2) {
                low = mid
            } else {
                high = mid - 1
            }
        }
        return name.take(low).trimEnd().trimEnd(',', ';', '-') + "."
    }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)

    /** Flower for waiting notifications, for the upper right corner of an icon. */
    fun badgeView(context: Context, count: Int): TextView {
        return TextView(context).apply {
            tag = "notification-badge"
            includeFontPadding = false
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            val size = dp(context, 20)
            layoutParams = android.widget.FrameLayout.LayoutParams(size, size).apply {
                gravity = Gravity.TOP or Gravity.END
            }
            showBadge(this, count)
        }
    }

    fun showBadge(badge: TextView, count: Int) {
        val night = sakura === SakuraArt.NIGHT
        // Dark number on a light petal in both themes.
        badge.background = SakuraArt.flowerBadge(
            sakura.petal, if (night) sakura.bar else sakura.line
        )
        badge.setTextColor(if (night) sakura.screen else sakura.text)
        badge.text = if (count > 9) "9+" else count.toString()
        // In dp, because the number has to fit into the flower.
        badge.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_DIP, if (count > 9) 8f else 10f
        )
        badge.visibility = if (count > 0) View.VISIBLE else View.GONE
    }

    fun text(
        context: Context,
        value: String,
        sizeSp: Float,
        color: Int = TEXT,
        bold: Boolean = false,
        gravity: Int = Gravity.START
    ): TextView = TextView(context).apply {
        text = value
        textSize = sizeSp
        setTextColor(color)
        // Marqueur lu par highlightRow/applyPanel/applyBar pour
        // appliquer la variante atténuée adaptée à la surface.
        if (color == TEXT_DIM || color == HOME_TEXT_DIM) tag = "dim-text"
        this.gravity = gravity
        typeface = if (pixelText(bold, sizeSp)) {
            pixelTypeface(context)
        } else {
            if (bold) sansBold else sansNormal
        }
        if (pixelText(bold, sizeSp)) {
            paint.isAntiAlias = false
            textSize = sizeSp * 0.92f
        } else {
            // Lissage explicite : certaines polices Keitai le
            // désactivent par défaut aux petites tailles.
            paint.isAntiAlias = true
        }
        includeFontPadding = true
        // Certaines polices Keitai ont des métriques très hautes : interligne
        // généreux et marge verticale pour ne jamais rogner les glyphes.
        setLineSpacing(0f, 1.3f)
        setPadding(0, dp(context, 3), 0, dp(context, 3))
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (alpha shl 24) or (color and 0xFFFFFF)

    private fun mix(color: Int, other: Int, ratio: Float): Int {
        fun channel(shift: Int): Int {
            val a = (color shr shift) and 0xFF
            val b = (other shr shift) and 0xFF
            return (a + (b - a) * ratio).toInt().coerceIn(0, 255)
        }
        return Color.rgb(channel(16), channel(8), channel(0))
    }

    fun barDrawable(): Drawable = SakuraArt.bar(sakura)

    /** Texte d'une barre (titre, touches programmables) adapté à sa couleur. */
    fun applyBar(view: View) {
        fun apply(v: View) {
            if (v is TextView && v.tag != "notification-badge") {
                v.setTextColor(if (v.tag == "dim-text") BAR_TEXT_DIM else BAR_TEXT)
            }
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) apply(v.getChildAt(i))
            }
        }
        apply(view)
    }

    fun panelDrawable(focused: Boolean): Drawable {
        val p = sakura
        // The button under the cursor stays a little more solid.
        val alpha = PANEL_ALPHA[seeThrough] + if (focused) 0x18 else 0
        return if (focused) SakuraArt.box(
            withAlpha(p.focused, alpha), withAlpha(p.focusedTop, alpha), p.focusLine
        ) else SakuraArt.box(
            withAlpha(p.panel, alpha), withAlpha(p.panelTop, alpha), p.line
        )
    }

    /**
     * Fond de panneau + texte lisible dessus, focus ou non. À utiliser
     * partout où un panneau contient du texte : le texte suit la
     * luminance du panneau au lieu de rester blanc sur fond clair.
     */
    fun applyPanel(view: View, focused: Boolean) {
        view.background = panelDrawable(focused)
        val main = if (focused) PANEL_FOCUSED_TEXT else PANEL_TEXT
        val dim = if (focused) PANEL_FOCUSED_TEXT_DIM else PANEL_TEXT_DIM
        fun apply(v: View) {
            if (v is TextView && v.tag != "notification-badge") {
                v.setTextColor(if (v.tag == "dim-text") dim else main)
            }
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) apply(v.getChildAt(i))
            }
        }
        apply(view)
    }

    fun itemDrawable(selected: Boolean): Drawable =
        if (!selected) android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        else sakura.let { SakuraArt.box(it.selection, it.focusedTop, it.focusLine) }

    /**
     * Fond de sélection + texte lisible dessus, dans tous les thèmes.
     * [unselectedColor] : couleur hors sélection, TEXT par défaut ;
     * les favoris de l'accueil passent HOME_TEXT (adaptée au fond).
     */
    fun highlightRow(
        view: android.view.View,
        selected: Boolean,
        unselectedColor: Int = TEXT
    ) {
        // Navigation au clavier : seule la sélection change, pas le
        // thème. Ne recréer le drawable et ne retraverser l'arbre que
        // pour les vues dont l'état visuel change vraiment.
        var sig = if (selected) 1 else 0
        sig = sig * 31 + style.ordinal
        sig = sig * 31 + unselectedColor
        sig = sig * 31 + SELECTED_TEXT
        sig = sig * 31 + TEXT_DIM
        if (highlightState[view] == sig) return
        highlightState[view] = sig
        view.background = itemDrawable(selected)
        fun apply(v: android.view.View) {
            if (v is TextView && v.tag != "notification-badge") {
                val dim = v.tag == "dim-text"
                v.setTextColor(
                    when {
                        selected && dim -> SELECTED_TEXT_DIM
                        selected -> SELECTED_TEXT
                        dim && unselectedColor == HOME_TEXT -> HOME_TEXT_DIM
                        dim -> TEXT_DIM
                        else -> unselectedColor
                    }
                )
            }
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) apply(v.getChildAt(i))
            }
        }
        apply(view)
    }

    fun wallpaperFile(context: Context): File = File(context.filesDir, "wallpaper.img")

    /**
     * Applique le fond choisi. L'image personnalisée, la couleur unie
     * et le fond du système sont toujours prioritaires sur le fond
     * rétro généré du thème : le thème ne fournit un
     * fond que dans le mode "retro".
     */
    fun applyWallpaper(context: Context, prefs: Prefs, imageView: ImageView) {
        // Même fond déjà appliqué à cette vue : ne pas reposer le
        // bitmap (invalidait tout l'écran à chaque retour accueil).
        val appliedKey = when (prefs.wallpaperMode) {
            "solid" -> "solid/${prefs.wallpaperColor}"
            "image" -> {
                val file = wallpaperFile(context)
                if (file.exists()) {
                    "image/${file.lastModified()}/${file.length()}/" +
                        prefs.wallpaperFit
                } else {
                    "retro/$style"
                }
            }
            "system" -> "system/${prefs.wallpaperFit}/" +
                (systemWallpaperDrawable(context)?.hashCode() ?: 0)
            else -> "retro/$style"
        }
        if (imageView.tag == appliedKey) return
        imageView.tag = appliedKey
        when (prefs.wallpaperMode) {
            "system" -> {
                val drawable = systemWallpaperDrawable(context)
                if (drawable != null) {
                    imageView.setBackgroundColor(BLUE_DARK)
                    imageView.scaleType = when (prefs.wallpaperFit) {
                        "fit" -> ImageView.ScaleType.FIT_CENTER
                        "center" -> ImageView.ScaleType.CENTER
                        else -> ImageView.ScaleType.CENTER_CROP
                    }
                    imageView.setImageDrawable(drawable)
                } else {
                    imageView.scaleType = ImageView.ScaleType.CENTER_CROP
                    imageView.setImageBitmap(retroWallpaper(480, 800))
                }
            }
            "solid" -> {
                imageView.setImageDrawable(null)
                imageView.setBackgroundColor(prefs.wallpaperColor)
            }
            "image" -> {
                val file = wallpaperFile(context)
                val key = if (file.exists())
                    "${file.lastModified()}/${file.length()}" else null
                val bmp = when {
                    key == null -> null
                    key == wallpaperCacheKey -> wallpaperCache
                    // Pas de recycle() de l'ancien fond : un autre écran
                    // peut encore l'afficher (crash au dessin sinon).
                    // 720 : résultat <= 1440 px par dimension, largement
                    // assez pour l'écran 540x960, jusqu'à ~3 Mo de RAM
                    // en moins qu'avec 960 sur une photo 1080x1920.
                    else -> decodeSampled(file, 720).also {
                        // Ne pas mettre un échec en cache : si le
                        // fichier est réparé ou remplacé, le prochain
                        // affichage doit réessayer.
                        if (it != null) {
                            wallpaperCache = it
                            wallpaperCacheKey = key
                        }
                    }
                }
                if (bmp != null) {
                    imageView.setBackgroundColor(BLUE_DARK)
                    imageView.scaleType = when (prefs.wallpaperFit) {
                        "fit" -> ImageView.ScaleType.FIT_CENTER
                        "center" -> ImageView.ScaleType.CENTER
                        else -> ImageView.ScaleType.CENTER_CROP
                    }
                    imageView.setImageBitmap(bmp)
                } else {
                    imageView.scaleType = ImageView.ScaleType.CENTER_CROP
                    imageView.setImageBitmap(retroWallpaper(480, 800))
                }
            }
            else -> {
                imageView.setBackgroundColor(BLUE_DARK)
                imageView.scaleType = ImageView.ScaleType.CENTER_CROP
                imageView.setImageBitmap(retroWallpaper(480, 800))
            }
        }
    }

    fun decodeSampled(file: File, maxDim: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            // Réduction sans plafond bas : une image aux dimensions
            // démesurées doit finir à ~2× maxDim, pas être décodée
            // presque entière (bombe de décompression, OOM sur 1 Go).
            while ((bounds.outWidth / sample > maxDim * 2 ||
                    bounds.outHeight / sample > maxDim * 2) &&
                sample < 1048576
            ) {
                sample *= 2
            }
            val decoded = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    // Fond d'écran : RGB_565 divise la RAM par deux,
                    // différence invisible sous les panneaux du launcher.
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
            ) ?: return null
            applyExifOrientation(file, decoded)
        } catch (_: Exception) {
            null
        }
    }

    /** Rotation/miroir EXIF des JPEG d'appareil photo, sinon l'image
     *  s'afficherait couchée alors que la galerie la montre droite. */
    private fun applyExifOrientation(file: File, bitmap: Bitmap): Bitmap {
        return try {
            val orientation = ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL ->
                    matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 ->
                    matrix.postRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                    matrix.postScale(1f, -1f)
                }
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f); matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_90 ->
                    matrix.postRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f); matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_270 ->
                    matrix.postRotate(270f)
                else -> return bitmap
            }
            val rotated = Bitmap.createBitmap(
                bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
            )
            if (rotated !== bitmap) bitmap.recycle()
            rotated
        } catch (_: Exception) {
            bitmap
        }
    }

    /** Fond rétro généré, décliné selon le thème choisi. */
    fun retroWallpaper(width: Int, height: Int): Bitmap {
        retroCache?.let { if (it.width == width && it.height == height) return it }
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
        Canvas(bmp).drawBitmap(
            SakuraArt.wallpaper(width, height, style == Style.SAKURA_NIGHT), 0f, 0f, null
        )
        retroCache = bmp
        return bmp
    }
}

/**
 * Barres de signal dessinées (pas de glyphes Unicode, mal rendus par
 * certaines polices Keitai). Niveau 0 à 4.
 */
class SignalBarsView(context: Context) : android.view.View(context) {
    var level: Int = 0
        set(value) {
            val v = value.coerceIn(0, 4)
            if (v != field) { field = v; invalidate() }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(SymbianUi.dp(context, 26), SymbianUi.dp(context, 16))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val barWidth = width / 6f
        for (i in 0 until 4) {
            val barHeight = height * (0.3f + 0.23f * i)
            paint.color = if (i < level) SymbianUi.BAR_TEXT else (0x66 shl 24) or (SymbianUi.BAR_TEXT and 0xFFFFFF)
            val left = i * barWidth * 1.5f
            val r = barWidth / 2f
            canvas.drawRoundRect(
                left, height - barHeight, left + barWidth,
                height.toFloat(), r, r, paint
            )
        }
        if (level == 0) {
            paint.color = 0xFFFF6B6B.toInt()
            paint.strokeWidth = SymbianUi.dp(context, 2).toFloat()
            canvas.drawLine(0f, height.toFloat(), width.toFloat(), 0f, paint)
        }
    }
}

/** Batterie dessinée : contour, niveau de charge et éclair si en charge. */
class BatteryView(context: Context) : android.view.View(context) {
    var level: Int = -1
        set(value) {
            if (value != field) { field = value; invalidate() }
        }
    var charging: Boolean = false
        set(value) {
            if (value != field) { field = value; invalidate() }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(SymbianUi.dp(context, 28), SymbianUi.dp(context, 14))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val tipWidth = SymbianUi.dp(context, 3).toFloat()
        val bodyRight = width - tipWidth
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = SymbianUi.dp(context, 1).toFloat()
        paint.color = SymbianUi.BAR_TEXT
        val corner = SymbianUi.dp(context, 3).toFloat()
        canvas.drawRoundRect(
            1f, 1f, bodyRight - 1f, height - 1f, corner, corner, paint
        )
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(
            bodyRight, height * 0.3f, width.toFloat(), height * 0.7f,
            corner / 2f, corner / 2f, paint
        )
        if (level >= 0) {
            paint.color = when {
                charging -> 0xFF7FE08A.toInt()
                level <= 15 -> 0xFFFF6B6B.toInt()
                else -> SymbianUi.BAR_TEXT
            }
            val innerWidth = (bodyRight - SymbianUi.dp(context, 4)) * level / 100f
            canvas.drawRoundRect(
                SymbianUi.dp(context, 2).toFloat(), SymbianUi.dp(context, 2).toFloat(),
                SymbianUi.dp(context, 2) + innerWidth, height - SymbianUi.dp(context, 2).toFloat(),
                corner / 2f, corner / 2f, paint
            )
        }
        if (charging) {
            paint.color = 0xFF071C33.toInt()
            val cx = bodyRight / 2f
            val path = Path().apply {
                moveTo(cx + 2f, 1f)
                lineTo(cx - 3f, height / 2f)
                lineTo(cx, height / 2f)
                lineTo(cx - 2f, height - 1f)
                lineTo(cx + 3f, height / 2f)
                lineTo(cx, height / 2f)
                close()
            }
            canvas.drawPath(path, paint)
        }
    }
}


/** Bar for a value such as volume or brightness. */
class ValueSliderView(context: android.content.Context) : android.view.View(context) {
    var fraction: Float = 0f
        set(value) {
            val v = if (value.isNaN()) 0f else value.coerceIn(0f, 1f)
            if (v != field) { field = v; invalidate() }
        }
    var highlighted: Boolean = false
        set(value) { if (value != field) { field = value; invalidate() } }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat()
        val p = SymbianUi.sakura
        paint.style = Paint.Style.FILL
        paint.color = p.off
        canvas.drawRect(0f, 0f, width.toFloat(), h, paint)
        if (fraction > 0f) {
            paint.color = p.petalDark
            canvas.drawRect(0f, 0f, (width * fraction).coerceAtLeast(h), h, paint)
        }
        val knob = h * 0.42f
        val x = (width * fraction).coerceIn(knob + 2f, maxOf(knob + 2f, width - knob - 2f))
        paint.color = p.line
        canvas.drawRect(x - knob / 2, 0f, x + knob / 2, h, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (highlighted) 5f else 2f
        paint.color = if (highlighted) SymbianUi.PANEL_FOCUSED_TEXT else p.line
        canvas.drawRect(2f, 2f, width - 2f, h - 2f, paint)
    }
}
