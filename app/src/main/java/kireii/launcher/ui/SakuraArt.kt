package kireii.launcher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * Pixel art of the Sakura themes: cherry blossoms, lilac sky and the boxes,
 * bars and switches around them. Everything is drawn here from scratch, no
 * image or sprite of any game is used.
 */
object SakuraArt {

    class Palette(
        val screen: Int, val panel: Int, val panelTop: Int, val focused: Int,
        val focusedTop: Int, val bar: Int, val barTop: Int, val selection: Int,
        val line: Int, val focusLine: Int, val text: Int, val textDim: Int,
        val selectedText: Int, val off: Int, val petal: Int, val petalDark: Int,
        val heart: Int
    )

    val DAY = Palette(
        screen = c(0xFBE6F3), panel = c(0xFFF6FB), panelTop = c(0xFFFFFF),
        focused = c(0xFFC9E2), focusedTop = c(0xFFE3F0), bar = c(0xE6B4E2),
        barTop = c(0xF6D3F0), selection = c(0xFFB6D8), line = c(0x8A3F87),
        focusLine = c(0xBC2478), text = c(0x3A1240), textDim = c(0x67366B),
        selectedText = c(0x3A1240), off = c(0xFBD9E9), petal = c(0xF99CC8),
        petalDark = c(0xDD6BA6), heart = c(0xFFF2B8)
    )
    val NIGHT = Palette(
        screen = c(0x1C1233), panel = c(0x2E2050), panelTop = c(0x3B2B63),
        focused = c(0x5A3A86), focusedTop = c(0x6B489B), bar = c(0x412B6B),
        barTop = c(0x553A87), selection = c(0x6B3F8F), line = c(0xA98BD8),
        focusLine = c(0xF6C9DA), text = c(0xFBF4DD), textDim = c(0xCDBBE6),
        selectedText = c(0xFBF4DD), off = c(0x4B3482), petal = c(0xEFBBD0),
        petalDark = c(0xE6B3C8), heart = c(0xFFE9A0)
    )

    private fun c(rgb: Int) = (0xFF shl 24) or rgb

    /** Size of one art pixel on the screen. */
    private val unit: Int
        get() = (android.content.res.Resources.getSystem().displayMetrics.density * 1.4f)
            .toInt().coerceAtLeast(1)

    private abstract class PixelDrawable : Drawable() {
        protected val paint = Paint()
        protected fun Canvas.box(x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
            if (x1 <= x0 || y1 <= y0) return
            paint.color = color
            drawRect(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), paint)
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** Box with stepped corners, like the text boxes of old handheld games. */
    fun box(fill: Int, top: Int, line: Int, double: Boolean = false): Drawable =
        object : PixelDrawable() {
            override fun draw(canvas: Canvas) {
                val b = bounds
                val u = unit
                val (l, t, r, e) = listOf(b.left, b.top, b.right, b.bottom)
                // Outline around the filling, never below it: the filling
                // may let the wallpaper through.
                canvas.box(l + 2 * u, t, r - 2 * u, t + u, line)
                canvas.box(l + 2 * u, e - u, r - 2 * u, e, line)
                canvas.box(l, t + 2 * u, l + u, e - 2 * u, line)
                canvas.box(r - u, t + 2 * u, r, e - 2 * u, line)
                canvas.box(l + u, t + u, l + 2 * u, t + 2 * u, line)
                canvas.box(r - 2 * u, t + u, r - u, t + 2 * u, line)
                canvas.box(l + u, e - 2 * u, l + 2 * u, e - u, line)
                canvas.box(r - 2 * u, e - 2 * u, r - u, e - u, line)
                canvas.box(l + 2 * u, t + u, r - 2 * u, t + 2 * u, top)
                canvas.box(l + u, t + 2 * u, r - u, e - 2 * u, fill)
                canvas.box(l + 2 * u, e - 2 * u, r - 2 * u, e - u, fill)
                if (double) {
                    val i = 2 * u
                    canvas.box(b.left + i + u, b.top + i, b.right - i - u, b.top + i + u, line)
                    canvas.box(b.left + i + u, b.bottom - i - u, b.right - i - u, b.bottom - i, line)
                    canvas.box(b.left + i, b.top + i + u, b.left + i + u, b.bottom - i - u, line)
                    canvas.box(b.right - i - u, b.top + i + u, b.right - i, b.bottom - i - u, line)
                }
            }
        }

    /** Outline of a flower: five round petals, one of them on top. */
    fun flower(x: Float, y: Float, size: Float) = Path().apply {
        addCircle(x, y, size * 0.25f, Path.Direction.CW)
        for (i in 0 until 5) {
            val angle = Math.toRadians(i * 72.0 - 90)
            val petal = Path()
            petal.addCircle(
                x + (Math.cos(angle) * size * 0.29f).toFloat(),
                y + (Math.sin(angle) * size * 0.29f).toFloat(), size * 0.235f, Path.Direction.CW
            )
            op(petal, Path.Op.UNION)
        }
    }

    /** Filled flower behind the number of waiting notifications. */
    fun flowerBadge(fill: Int, line: Int): Drawable = object : PixelDrawable() {
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun draw(canvas: Canvas) {
            val b = bounds
            val size = minOf(b.width(), b.height()).toFloat()
            val path = flower(b.exactCenterX(), b.exactCenterY() + size * 0.03f, size * 0.92f)
            edge.style = Paint.Style.FILL
            edge.color = fill
            canvas.drawPath(path, edge)
            edge.style = Paint.Style.STROKE
            edge.strokeWidth = size * 0.055f
            edge.color = line
            canvas.drawPath(path, edge)
        }
    }

    fun bar(p: Palette): Drawable = object : PixelDrawable() {
        override fun draw(canvas: Canvas) {
            val b = bounds
            val u = unit
            canvas.box(b.left, b.top, b.right, b.bottom, p.bar)
            canvas.box(b.left, b.top, b.right, b.top + u, p.line)
            canvas.box(b.left, b.top + u, b.right, b.top + 2 * u, p.barTop)
            canvas.box(b.left, b.bottom - u, b.right, b.bottom, p.line)
        }
    }

    /** Small one-colour picture for the home widgets. */
    fun icon(rows: Array<String>, color: () -> Int): Drawable = object : PixelDrawable() {
        override fun draw(canvas: Canvas) {
            val b = bounds
            val cell = (minOf(b.width(), b.height()) / rows.size).coerceAtLeast(1)
            sprite(
                canvas, paint, rows,
                b.centerX() - cell * rows[0].length / 2, b.centerY() - cell * rows.size / 2, cell
            ) { color() }
        }
    }

    private inline fun sprite(
        canvas: Canvas, paint: Paint, rows: Array<String>, x: Int, y: Int, cell: Int,
        color: (Char) -> Int
    ) {
        rows.forEachIndexed { r, row ->
            row.forEachIndexed { i, ch ->
                if (ch != '.') {
                    paint.color = color(ch)
                    canvas.drawRect(
                        (x + i * cell).toFloat(), (y + r * cell).toFloat(),
                        (x + (i + 1) * cell).toFloat(), (y + (r + 1) * cell).toFloat(), paint
                    )
                }
            }
        }
    }

    private val BLOSSOM = arrayOf(
        ".pp.pp.",
        "ppppppp",
        "pppcppp",
        ".pcccp.",
        "pppcppp",
        "ppp.ppp",
        ".p...p."
    )
    val ICON_ALARM = arrayOf(
        ".##...##.",
        "#..###..#",
        "..#...#..",
        ".#..#..#.",
        ".#..#..#.",
        ".#..##.#.",
        ".#.....#.",
        "..#...#..",
        ".#.###.#."
    )
    val ICON_CALENDAR = arrayOf(
        "..#...#..",
        "#########",
        "#########",
        "#.......#",
        "#.#.#.#.#",
        "#.......#",
        "#.#.#.#.#",
        "#.......#",
        "#########"
    )
    val ICON_TODO = arrayOf(
        ".........",
        ".##...##.",
        "####.####",
        "#########",
        "#########",
        ".#######.",
        "..#####..",
        "...###...",
        "....#...."
    )
    val ICON_LOUD = arrayOf(
        ".....#.....",
        "....###....",
        "...#####...",
        "...#####...",
        "...#####...",
        "..#######..",
        "..#######..",
        ".#########.",
        "...........",
        "....###....",
        "..........."
    )
    val ICON_VIBRATE = arrayOf(
        "...#####...",
        "...#...#...",
        "#..#...#..#",
        ".#.#...#.#.",
        "#..#...#..#",
        ".#.#...#.#.",
        "#..#...#..#",
        ".#.#####.#.",
        "...##.##...",
        "...#####...",
        "..........."
    )
    val ICON_SILENT = arrayOf(
        "#....#.....",
        ".#..###....",
        "..#..###...",
        "...#..##...",
        "...##..#...",
        "..####..#..",
        "..#####..#.",
        ".#######..#",
        "...........",
        "....###....",
        "..........."
    )
    val ICON_HEART = arrayOf(
        ".........",
        ".##...##.",
        "#..#.#..#",
        "#...#...#",
        "#.......#",
        ".#.....#.",
        "..#...#..",
        "...#.#...",
        "....#...."
    )
    val ICON_NOTES = arrayOf(
        "#######..",
        "#.....##.",
        "#.###..##",
        "#.......#",
        "#.#####.#",
        "#.......#",
        "#.####..#",
        "#.......#",
        "#########"
    )
    private val WIFI = arrayOf(
        "...#####...",
        ".##.....##.",
        "#.........#",
        "...#####...",
        "..#.....#..",
        "...........",
        "....###....",
        "...#...#...",
        "...........",
        ".....#.....",
        ".....#....."
    )
    private val BLUETOOTH = arrayOf(
        ".....##....",
        ".....#.#...",
        "..#..#..#..",
        "...#.#.#...",
        "....###....",
        ".....#.....",
        "....###....",
        "...#.#.#...",
        "..#..#..#..",
        ".....#.#...",
        ".....##...."
    )
    private val AIRPLANE = arrayOf(
        ".....#.....",
        "....###....",
        "....###....",
        "....###....",
        "..#######..",
        ".#########.",
        "##..###..##",
        "....###....",
        "....###....",
        "...#####...",
        "..##.#.##.."
    )
    private val DATA = arrayOf(
        "...#.......",
        "..###......",
        ".#####.....",
        "...#....#..",
        "...#....#..",
        "...#....#..",
        "...#....#..",
        "...#....#..",
        "......#####",
        ".......###.",
        "........#.."
    )
    private val HOTSPOT = arrayOf(
        ".#.......#.",
        "#..#...#..#",
        "#.#.....#.#",
        "#.#..#..#.#",
        "#.#.###.#.#",
        "#.#..#..#.#",
        "#..#.#.#..#",
        ".#...#...#.",
        ".....#.....",
        "....###....",
        "...#####..."
    )
    private val TORCH = arrayOf(
        "...#####...",
        "...#####...",
        "...........",
        "...#####...",
        "....###....",
        "....###....",
        "....#.#....",
        "....#.#....",
        "....###....",
        "....###....",
        "....###...."
    )
    private val LOCATION = arrayOf(
        "...#####...",
        "..#######..",
        ".###...###.",
        ".##.....##.",
        ".##.....##.",
        ".###...###.",
        "..#######..",
        "...#####...",
        "....###....",
        ".....#.....",
        ".....#....."
    )
    private val MIC = arrayOf(
        "....###....",
        "....###....",
        "....###....",
        "....###....",
        "..#.###.#..",
        "..#.###.#..",
        "..#.....#..",
        "...#####...",
        ".....#.....",
        ".....#.....",
        "...#####..."
    )
    private val CAMERA = arrayOf(
        "...........",
        "...####....",
        ".#########.",
        "###########",
        "####...####",
        "###.###.###",
        "###.###.###",
        "####...####",
        "###########",
        ".#########.",
        "..........."
    )
    private val ROTATION = arrayOf(
        "......#....",
        "...#####...",
        "..#...#..#.",
        ".#.......#.",
        "#.........#",
        "#.........#",
        "#.........#",
        ".#.......#.",
        ".#..#...#..",
        "...#####...",
        "....#......"
    )
    val FOLDER = arrayOf(
        ".####.......",
        "######......",
        "############",
        "#..........#",
        "############",
        "############",
        "############",
        "############",
        "############",
        "############"
    )

    val SPEAKER = arrayOf(
        "......#.....",
        ".....##...#.",
        "....###....#",
        "######..#..#",
        "######...#.#",
        "######...#.#",
        "######...#.#",
        "######...#.#",
        "######..#..#",
        "....###....#",
        ".....##...#.",
        "......#....."
    )

    val BRIGHTNESS = arrayOf(
        ".....#.....",
        ".#...#...#.",
        "..#.....#..",
        "....###....",
        "...#####...",
        "##.#####.##",
        "...#####...",
        "....###....",
        "..#.....#..",
        ".#...#...#.",
        ".....#....."
    )
    private val BATTERY = arrayOf(
        "....###....",
        "..#######..",
        "..#.....#..",
        "..#...#.#..",
        "..#..##.#..",
        "..#.###.#..",
        "..#..##.#..",
        "..#..#..#..",
        "..#.....#..",
        "..#######..",
        "..........."
    )
    private val APPS = arrayOf(
        "#######....",
        "#.....#....",
        "#.#######..",
        "#.#.....#..",
        "#.#.#######",
        "#.#.#.....#",
        "###.#.....#",
        "..#.#.....#",
        "..###.....#",
        "....#.....#",
        "....#######"
    )

    val BOX = arrayOf(
        "###########", "#.........#", "#.........#", "#.........#", "#.........#",
        "#.........#", "#.........#", "#.........#", "#.........#", "#.........#",
        "###########"
    )
    val BOX_TICKED = arrayOf(
        "###########", "#.........#", "#.......#.#", "#......##.#", "#.....##..#",
        "#.#..##...#", "#.####....#", "#..##.....#", "#.........#", "#.........#",
        "###########"
    )

    /** Pictures of the quick options; "dnd" has one for each sound mode. */
    val TOGGLES: Map<String, Array<String>> = mapOf(
        "wifi" to WIFI, "bluetooth" to BLUETOOTH, "airplane" to AIRPLANE, "data" to DATA,
        "hotspot" to HOTSPOT, "torch" to TORCH, "gps" to LOCATION, "mic" to MIC,
        "camera" to CAMERA, "rotation" to ROTATION, "brightness" to BRIGHTNESS,
        "battery_saver" to BATTERY, "open_apps" to APPS
    )

    // ---- Wallpaper ----

    private const val ART_WIDTH = 120

    /** Cherry trees below a mountain, drawn small and enlarged without smoothing. */
    fun wallpaper(width: Int, height: Int, night: Boolean): Bitmap {
        val w = ART_WIDTH
        val h = (w.toLong() * height / width.coerceAtLeast(1)).toInt().coerceIn(60, 400)
        val art = Art(w, h)
        paintScene(art, night)
        val small = Bitmap.createBitmap(art.pixels, w, h, Bitmap.Config.ARGB_8888)
        val out = Bitmap.createScaledBitmap(small, width, height, false)
        return if (out === small || out.config == Bitmap.Config.RGB_565) out
        else out.copy(Bitmap.Config.RGB_565, false) ?: out
    }

    private const val MOON_X = 72

    private class Art(val w: Int, val h: Int) {
        val pixels = IntArray(w * h)
        fun set(x: Int, y: Int, color: Int) {
            if (x in 0 until w && y in 0 until h) pixels[y * w + x] = color
        }
        fun disc(cx: Int, cy: Int, r: Int, color: Int) {
            for (y in -r..r) for (x in -r..r) {
                if (x * x + y * y <= r * r + r / 2) set(cx + x, cy + y, color)
            }
        }
    }

    private fun paintScene(a: Art, night: Boolean) {
        val sky = if (night) intArrayOf(c(0x1B1236), c(0x241845), c(0x2E1F57), c(0x3B2768))
        else intArrayOf(c(0xEACFF4), c(0xF2D8F4), c(0xF9DFF1), c(0xFFE7F0))
        val horizon = a.h * 72 / 100
        val band = (horizon / sky.size).coerceAtLeast(1)
        for (y in 0 until a.h) for (x in 0 until a.w) {
            val i = (y / band).coerceAtMost(sky.size - 1)
            // Chequered rows where two bands meet.
            val mixed = i < sky.size - 1 && y % band >= band - 3 && (x + y) % 2 == 0
            a.set(x, y, sky[if (mixed) i + 1 else i])
        }
        // Between the clock and the temperature, and above the date.
        val moonY = a.h * 23 / 200
        val random = java.util.Random(7)
        if (night) {
            repeat(38) {
                a.set(
                    random.nextInt(a.w), random.nextInt(horizon * 3 / 4),
                    c(if (it % 3 == 0) 0xFFF6D8 else 0xB9A4E0)
                )
            }
            a.disc(MOON_X, moonY, 7, c(0xFBF0CF))
            a.disc(MOON_X - 3, moonY - 2, 6, sky[0])
        } else {
            a.disc(MOON_X, moonY, 7, c(0xFFF8E3))
        }
        // Mountain with a snow cap.
        val mountain = c(if (night) 0x4C3785 else 0xD5ABDF)
        val shade = c(if (night) 0x3F2D72 else 0xC596D3)
        val snow = c(if (night) 0x9A86CC else 0xFFFFFF)
        val peakX = 72
        val peakY = a.h * 50 / 100
        for (y in peakY..horizon + 6) {
            val half = 4 + (y - peakY) * 5 / 4
            for (x in peakX - half..peakX + half) {
                val capped = y - peakY < 9 + (if (x % 6 < 3) 3 else 0)
                a.set(x, y, if (capped) snow else if (x > peakX + half / 4) shade else mountain)
            }
        }
        // Two rows of hills, then grass.
        val hills = if (night) intArrayOf(c(0x35305F), c(0x2B3C58), c(0x24324C))
        else intArrayOf(c(0xEBC1E2), c(0xBFD3B6), c(0xA7C3A1))
        for (x in 0 until a.w) {
            val far = horizon - (5 * Math.sin(x / 13.0 + 1)).toInt()
            val near = a.h * 80 / 100 - (4 * Math.sin(x / 19.0)).toInt()
            for (y in far until near) a.set(x, y, hills[0])
            for (y in near until a.h) a.set(x, y, hills[1])
        }
        for (y in a.h * 82 / 100 until a.h step 5) for (x in 0 until a.w step 7) {
            val gx = x + (y / 5 % 2) * 3
            a.set(gx, y, hills[2]); a.set(gx + 2, y, hills[2]); a.set(gx + 1, y + 1, hills[2])
        }
        tree(a, 17, a.h * 84 / 100, 17, night, random)
        tree(a, 104, a.h * 80 / 100, 11, night, random)
        // Drifting petals; few of them near the clock and the favourites.
        val petal = c(if (night) 0xE08BB6 else 0xF6A5C8)
        repeat(26) {
            val x = random.nextInt(a.w)
            val y = a.h / 3 + random.nextInt(a.h * 2 / 3)
            a.set(x, y, petal)
            a.set(x + 1, y + it % 2, petal)
        }
    }

    private fun tree(a: Art, x: Int, ground: Int, r: Int, night: Boolean, random: java.util.Random) {
        val trunk = c(if (night) 0x3A2347 else 0x7B5470)
        val bark = c(if (night) 0x4F3160 else 0x966B88)
        val top = ground - r * 2
        for (y in top..ground) {
            val half = r / 7 + if (y > ground - 3) 1 else 0
            for (i in -half..half) a.set(x + i, y, if (i < 0) bark else trunk)
        }
        val dark = c(if (night) 0xA9588A else 0xE68DB6)
        val mid = c(if (night) 0xCF7BA9 else 0xF6AECD)
        val light = c(if (night) 0xEDA6CA else 0xFFD5E6)
        val spots = arrayOf(
            intArrayOf(-9, 2, 6), intArrayOf(9, 2, 6), intArrayOf(0, -5, 8), intArrayOf(0, 3, 7)
        )
        fun canopy(dx: Int, dy: Int, grow: Int, color: Int) = spots.forEach {
            a.disc(
                x + it[0] * r / 16 + dx, top + it[1] * r / 16 + dy,
                (it[2] * r / 10 + grow).coerceAtLeast(2), color
            )
        }
        canopy(0, 1, 0, dark)
        canopy(0, 0, -1, mid)
        canopy(-1, -2, -r / 4, light)
        repeat(r * 3) {
            val px = x + random.nextInt(2 * r) - r
            val py = top + random.nextInt(r + r / 2) - r
            if (px in 0 until a.w && py in 0 until a.h) {
                val old = a.pixels[py * a.w + px]
                if (old == mid) a.set(px, py, light) else if (old == light) a.set(px, py, mid)
            }
        }
    }
}
