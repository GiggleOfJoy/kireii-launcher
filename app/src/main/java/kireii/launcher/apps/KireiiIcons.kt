package kireii.launcher.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import kireii.launcher.R
import kireii.launcher.ui.SakuraArt
import kireii.launcher.ui.SymbianUi

/**
 * Icon packs that match the Sakura themes, drawn here from scratch: pixel
 * pictures for the usual apps; any other app keeps its own picture, in the
 * colours of the pack.
 */
object KireiiIcons {
    private const val PREFIX = "kireii:"
    private const val AUTO = PREFIX + "auto"

    val PACKS: List<Pair<String, Int>> = listOf(
        AUTO to R.string.p_icons_auto,
        PREFIX + "pink" to R.string.p_icons_pink,
        PREFIX + "lilac" to R.string.p_icons_lilac,
        PREFIX + "night" to R.string.p_icons_night
    )

    fun isOwn(pack: String) = pack.startsWith(PREFIX)

    fun label(pack: String): Int = (PACKS.firstOrNull { it.first == pack } ?: PACKS[0]).second

    /** The pack that is shown now, for the one that follows the theme. */
    fun current(pack: String): String = when {
        pack != AUTO -> pack
        SymbianUi.sakura === SakuraArt.NIGHT -> PREFIX + "night"
        else -> PREFIX + "pink"
    }

    private class Colors(
        val ink: Int, val fill: Int, val top: Int, val light: Int, val accent: Int, val low: Int
    )

    private fun colors(pack: String) = when (current(pack)) {
        PREFIX + "lilac" -> Colors(
            0xFF5B3A8C.toInt(), 0xFFD9C2F5.toInt(), 0xFFECDFFC.toInt(), 0xFFFFFFFF.toInt(),
            0xFFF59AC6.toInt(), 0xFFC3A5EA.toInt()
        )
        PREFIX + "night" -> Colors(
            0xFFF7D9E4.toInt(), 0xFF46307A.toInt(), 0xFF5B4095.toInt(), 0xFF241845.toInt(),
            0xFFDDB0C8.toInt(), 0xFF38265F.toInt()
        )
        else -> Colors(
            0xFF8A2F73.toInt(), 0xFFFFC6DF.toInt(), 0xFFFFE2EF.toInt(), 0xFFFFFFFF.toInt(),
            0xFFC79BEB.toInt(), 0xFFF7A6CC.toInt()
        )
    }

    fun draw(context: Context, pack: String, entry: AppEntry, original: () -> Drawable?): Drawable {
        val c = colors(pack)
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        fun box(x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
            paint.color = color
            canvas.drawRect(
                (x0 * CELL).toFloat(), (y0 * CELL).toFloat(),
                (x1 * CELL).toFloat(), (y1 * CELL).toFloat(), paint
            )
        }
        // Tile with stepped corners: outline, filling, light above, shade below.
        box(2, 0, 16, 18, c.ink); box(0, 2, 18, 16, c.ink); box(1, 1, 17, 17, c.ink)
        box(2, 1, 16, 17, c.fill); box(1, 2, 17, 16, c.fill)
        box(2, 1, 16, 2, c.top); box(1, 2, 2, 9, c.top)
        box(2, 16, 16, 17, c.low); box(16, 9, 17, 16, c.low)
        val art = pictureFor(entry)
        if (art != null) {
            art.forEachIndexed { y, row ->
                row.forEachIndexed { x, sign ->
                    val color = when (sign) {
                        '#' -> c.ink
                        'o' -> c.light
                        '*' -> c.accent
                        else -> return@forEachIndexed
                    }
                    box(x + (18 - row.length) / 2, y + 4, x + (18 - row.length) / 2 + 1, y + 5, color)
                }
            }
        } else original()?.let { tint(canvas, it, ramp(pack)) }
        return BitmapDrawable(context.resources, bitmap)
    }

    /** From the darkest to the lightest colour for the pictures of other apps. */
    private fun ramp(pack: String) = when (current(pack)) {
        PREFIX + "lilac" -> intArrayOf(0x5B3A8C, 0x9B6FD0, 0xD9B8F5, 0xFFFFFF)
        PREFIX + "night" -> intArrayOf(0x241845, 0x6B47AE, 0xD79BD0, 0xFBE3EC)
        else -> intArrayOf(0x8A2F73, 0xE56FAE, 0xFFB3D6, 0xFFFFFF)
    }

    /**
     * The app's own picture in the colours of the pack. Mixing only the darkest
     * with the lightest one would give grey in the middle, so it goes through
     * two clear colours in between. Every picture uses the whole range.
     */
    private fun tint(canvas: Canvas, icon: Drawable, colors: IntArray) {
        val inner = SIZE - 5 * CELL
        val layer = Bitmap.createBitmap(inner, inner, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, inner, inner)
        icon.draw(Canvas(layer))
        val pixels = IntArray(inner * inner)
        layer.getPixels(pixels, 0, inner, 0, 0, inner, inner)
        val counts = IntArray(256)
        for (p in pixels) if (p ushr 24 > 128) counts[brightness(p)]++
        val margin = counts.sum() / 50
        fun edge(steps: IntProgression): Int {
            var seen = 0
            for (i in steps) { seen += counts[i]; if (seen > margin) return i }
            return steps.first
        }
        val low = edge(0..255)
        val high = edge(255 downTo 0).coerceAtLeast(low + 38)
        val table = IntArray(256) {
            val at = ((it - low).toFloat() / (high - low)).coerceIn(0f, 1f) * (colors.size - 1)
            val k = at.toInt().coerceAtMost(colors.size - 2)
            fun part(shift: Int): Int {
                val a = colors[k] shr shift and 255
                val b = colors[k + 1] shr shift and 255
                return (a + (b - a) * (at - k)).toInt() shl shift
            }
            part(16) or part(8) or part(0)
        }
        for (i in pixels.indices) {
            pixels[i] = (pixels[i] and -0x1000000) or table[brightness(pixels[i])]
        }
        layer.setPixels(pixels, 0, inner, 0, 0, inner, inner)
        val at = (SIZE - inner) / 2f
        canvas.save()
        canvas.clipPath(Path().apply {
            addRoundRect(
                RectF(at, at, at + inner, at + inner), CELL * 3f, CELL * 3f, Path.Direction.CW
            )
        })
        canvas.drawBitmap(layer, at, at, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
        layer.recycle()
    }

    private fun brightness(p: Int) =
        ((p shr 16 and 255) * 30 + (p shr 8 and 255) * 59 + (p and 255) * 11) / 100

    /** Pictures only where the name of the app leaves no doubt. */
    private fun pictureFor(entry: AppEntry): Array<String>? {
        val name = entry.component.lowercase()
        val pkg = entry.packageName.lowercase()
        fun any(vararg words: String) = words.any { it in pkg }
        return when {
            pkg == "kireii.launcher" -> when {
                "notif" in name -> BELL
                "recent" in name || "openapps" in name -> WINDOWS
                "system" in name -> SETTINGS
                else -> BLOSSOM
            }
            "dial" in name || pkg.endsWith(".phone") -> PHONE
            any("contacts", "phonebook") -> CONTACT
            any(".mms", "messaging", "smsmessenger", ".sms") -> MESSAGE
            any("camera") -> CAMERA
            any("gallery", "photos") -> PHOTO
            any("calendar", "xsoh.etar") -> CALENDAR
            any("clock", "alarm") -> CLOCK
            any("calculator") -> CALCULATOR
            any("filemanager", "documentsui", "datafolder") -> FOLDER
            any(".settings") -> SETTINGS
            any("notes", "notepad", ".memo") -> NOTE
            any("musicplayer", ".music") -> MUSIC
            any("email", ".mail", "fsck.k9", "android.gm") -> MAIL
            any("browser", "android.chrome", "firefox") -> GLOBE
            any("weather") -> WEATHER
            else -> null
        }
    }

    private const val CELL = 6
    private const val SIZE = 18 * CELL

    private val PHONE = arrayOf(
        ".##.......", "####......", "####......", "###.......", "###.......",
        ".###...##.", "..###.####", "...#######", "....#####.", "......##.."
    )
    private val MESSAGE = arrayOf(
        ".########.", "#oooooooo#", "#o**oo**o#", "#********#", "#o******o#",
        "#oo****oo#", "#ooo**ooo#", ".########.", "..##......", "..#......."
    )
    private val CONTACT = arrayOf(
        "...####...", "..#oooo#..", "..#oooo#..", "..#oooo#..", "...####...",
        "..######..", ".#******#.", "#********#", "#********#", "##########"
    )
    private val CAMERA = arrayOf(
        "..........", "..####....", "##########", "#oo####oo#", "#o#****#o#",
        "#o#*oo*#o#", "#o#****#o#", "#oo####oo#", "##########", ".........."
    )
    private val PHOTO = arrayOf(
        "##########", "#oooooooo#", "#o**ooooo#", "#o**oo#oo#", "#oooo###o#",
        "#o#o####o#", "#####****#", "#********#", "#********#", "##########"
    )
    private val CALENDAR = arrayOf(
        "..#....#..", "##########", "#********#", "##########", "#oooooooo#",
        "#o#o##o#o#", "#oooooooo#", "#o#o##o#o#", "#oooooooo#", "##########"
    )
    private val CLOCK = arrayOf(
        "...####...", ".##oooo##.", ".#oo#ooo#.", "#ooo#oooo#", "#ooo#oooo#",
        "#ooo###oo#", "#oooooooo#", ".#oooooo#.", ".##oooo##.", "...####..."
    )
    private val CALCULATOR = arrayOf(
        ".########.", ".#******#.", ".#******#.", ".########.", ".#o#oo#o#.",
        ".#oooooo#.", ".#o#oo#o#.", ".#oooooo#.", ".#o#oo#o#.", ".########."
    )
    private val FOLDER = arrayOf(
        "..........", ".####.....", "#****#....", "##########", "#oooooooo#",
        "#oooooooo#", "#oooooooo#", "#oooooooo#", "##########", ".........."
    )
    private val SETTINGS = arrayOf(
        "....##....", ".#.####.#.", ".########.", "..##oo##..", "###o**o###",
        "###o**o###", "..##oo##..", ".########.", ".#.####.#.", "....##...."
    )
    private val NOTE = arrayOf(
        ".#######..", ".#ooooo##.", ".#o###o###", ".#ooooooo#", ".#o#####o#",
        ".#ooooooo#", ".#o####oo#", ".#ooooooo#", ".#*******#", ".#########"
    )
    private val MUSIC = arrayOf(
        "...#######", "...#######", "...#.....#", "...#.....#", "...#.....#",
        "...#.....#", ".###...###", "#**#..#**#", "#**#..#**#", ".##....##."
    )
    private val MAIL = arrayOf(
        "..........", "##########", "##oooooo##", "#o#oooo#o#", "#oo#oo#oo#",
        "#ooo##ooo#", "#oooooooo#", "#oooooooo#", "##########", ".........."
    )
    private val GLOBE = arrayOf(
        "...####...", ".##o##o##.", ".#o*##*o#.", "#oo#oo#oo#", "##########",
        "#o*#**#*o#", "#oo#oo#oo#", ".#o#oo#o#.", ".##o##o##.", "...####..."
    )
    private val WEATHER = arrayOf(
        "......#...", "..#..###..", "....#***#.", "...#*****#", "..####***#",
        ".#oooo#*#.", "#ooooooo#.", "#oooooooo#", "##########", ".........."
    )
    private val BLOSSOM = arrayOf(
        "...##.....", "..#oo#....", ".##oo###..", "#oo#o#oo#.", "#ooo*ooo#.",
        ".#o***o#..", "..#o*o#...", ".#oo#oo#..", ".#oo#oo#..", "..##.##..."
    )
    private val BELL = arrayOf(
        "....##....", "...#oo#...", "..#oooo#..", "..#oooo#..", "..#oooo#..",
        ".#oooooo#.", ".#******#.", "##########", "....**....", "....##...."
    )
    private val WINDOWS = arrayOf(
        "...#######", "...#*****#", "...#######", "#######oo#", "#*****#oo#",
        "#######oo#", "#ooooo#oo#", "#ooooo####", "#ooooo#...", "#######..."
    )
}
