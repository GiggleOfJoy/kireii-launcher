package kireii.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import kireii.launcher.prefs.Prefs

/**
 * Petals, stars or hearts drifting over the wallpaper. To spare the battery
 * it draws only a few times a second, only while the home screen is in front,
 * and comes to rest [ACTIVE_MS] after the last key. It never moves in
 * battery saver mode.
 */
class FloatingView(context: Context) : View(context) {

    private class Bit(
        var x: Float, var y: Float, val speed: Float, val sway: Float, val phase: Float,
        val size: Int
    )

    private val paint = Paint()
    private val random = java.util.Random()
    private var bits: List<Bit> = emptyList()
    private var kind = Prefs.MOTION_OFF
    private var running = false
    private var activeUntil = 0L
    private var frame = 0
    private val step = Runnable { advance() }

    val moving: Boolean get() = running

    fun start(newKind: String) {
        kind = newKind
        visibility = if (kind == Prefs.MOTION_OFF) GONE else VISIBLE
        if (kind == Prefs.MOTION_OFF) stop() else wake()
    }

    fun stop() {
        running = false
        removeCallbacks(step)
    }

    /** A key was pressed: keep moving, or start again. */
    fun wake() {
        if (kind == Prefs.MOTION_OFF) return
        activeUntil = SystemClock.uptimeMillis() + ACTIVE_MS
        if (running) return
        val power: PowerManager? = Compat.service(context, Context.POWER_SERVICE)
        if (power?.isPowerSaveMode == true) return
        running = true
        postDelayed(step, FRAME_MS)
    }

    private fun advance() {
        if (!running) return
        if (SystemClock.uptimeMillis() > activeUntil) {
            running = false
            return
        }
        frame++
        bits.forEach {
            if (kind != Prefs.MOTION_STARS) {
                val up = kind == Prefs.MOTION_HEARTS
                it.y += if (up) -it.speed else it.speed
                it.x += it.sway * Math.sin(frame / 9.0 + it.phase).toFloat()
                if (up && it.y < -0.05f) it.y = 1.05f
                if (!up && it.y > 1.05f) it.y = -0.05f
                if (it.y > 1.04f || it.y < -0.04f) it.x = random.nextFloat()
            }
        }
        invalidate()
        postDelayed(step, FRAME_MS)
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (bits.isEmpty()) {
            bits = List(COUNT) {
                Bit(
                    random.nextFloat(), random.nextFloat(), 0.004f + random.nextFloat() * 0.005f,
                    0.004f, random.nextFloat() * 6f, 1 + random.nextInt(2)
                )
            }
        }
        val night = SymbianUi.style == SymbianUi.Style.SAKURA_NIGHT
        val art = when (kind) {
            Prefs.MOTION_STARS -> STAR
            Prefs.MOTION_HEARTS -> HEART
            else -> PETAL
        }
        paint.color = when (kind) {
            Prefs.MOTION_STARS -> if (night) 0xFFFFF0B8.toInt() else 0xFFFFFFFF.toInt()
            Prefs.MOTION_HEARTS -> 0xFFF28BB8.toInt()
            else -> if (night) 0xFFF0A3C8.toInt() else 0xFFF48FBA.toInt()
        }
        val u = SymbianUi.dp(context, 1).coerceAtLeast(1)
        bits.forEach { bit ->
            if (kind == Prefs.MOTION_STARS) {
                val glow = Math.sin(frame / 6.0 + bit.phase)
                if (glow < -0.3) return@forEach
                paint.alpha = (110 + 145 * glow.coerceAtLeast(0.0)).toInt()
            }
            // Whole art pixels only, like the picture behind.
            val cell = u * bit.size
            val left = (bit.x * width / cell).toInt() * cell
            val top = (bit.y * height / cell).toInt() * cell
            art.forEachIndexed { r, row ->
                row.forEachIndexed { c, ch ->
                    if (ch == '#') canvas.drawRect(
                        (left + c * cell).toFloat(), (top + r * cell).toFloat(),
                        (left + (c + 1) * cell).toFloat(), (top + (r + 1) * cell).toFloat(), paint
                    )
                }
            }
        }
        paint.alpha = 255
    }

    companion object {
        const val FRAME_MS = 125L
        const val ACTIVE_MS = 20_000L
        private const val COUNT = 14
        private val PETAL = arrayOf(".##", "###", "##.")
        private val STAR = arrayOf("..#..", "..#..", "#####", "..#..", "..#..")
        private val HEART = arrayOf("#.#", "###", ".#.")
    }
}
