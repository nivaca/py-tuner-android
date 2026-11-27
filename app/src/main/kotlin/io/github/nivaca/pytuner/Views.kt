// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Los dibujos de la ventana: la aguja, el estroboscopio, la historia de la
 * desviación, el espectro y el medidor de nivel, como widgets.py de py-tuner.
 *
 * Toman los colores del tema claro u oscuro del teléfono. El verde, el ámbar y
 * el rojo dicen lo mismo en los dos: afinado, cerca, lejos.
 */
package io.github.nivaca.pytuner

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import java.util.Locale
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The colours of the drawings, light or dark as the phone's theme. */
class Palette(context: Context) {
    val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val base = if (dark) Color.rgb(0x1e, 0x21, 0x24) else Color.WHITE
    val text = if (dark) Color.rgb(0xe8, 0xe8, 0xe8) else Color.rgb(0x23, 0x26, 0x29)
    val mid = if (dark) Color.rgb(0x5a, 0x5f, 0x64) else Color.rgb(0xb8, 0xbc, 0xc0)

    companion object {
        val GREEN = Color.rgb(46, 170, 90)
        val AMBER = Color.rgb(222, 160, 30)
        val RED = Color.rgb(214, 70, 60)

        /** Green within the tolerance, amber within five times it, red beyond. */
        fun deviation(cents: Double, tolerance: Double): Int =
            when (Display.deviationLevel(cents, tolerance)) { 0 -> GREEN; 1 -> AMBER; else -> RED }

        fun alpha(color: Int, a: Double): Int =
            Color.argb((Color.alpha(color) * a.coerceIn(0.0, 1.0)).toInt(), Color.red(color), Color.green(color),
                Color.blue(color))
    }
}

private fun now() = SystemClock.uptimeMillis() / 1000.0

/** A ±50-cent arc with a needle; the tolerance zone is shaded green. */
class NeedleView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val palette = Palette(context)
    var cents: Double? = null
        private set
    private var shown = 0.0  // la posición dibujada, que sigue a la real con algo de inercia
    var tolerance = 1.0
    var scale = "linear"
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density

    fun setCents(c: Double?, dt: Double) {
        cents = c
        if (c != null) {
            val target = c.coerceIn(-Display.NEEDLE_RANGE, Display.NEEDLE_RANGE)
            // Seguimiento de primer orden, con constante de tiempo de 60 ms.
            val k = if (dt > 0) 1 - exp(-dt / 0.06) else 1.0
            shown += (target - shown) * k
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val d = density
        val r = min(w / 2 - 16 * d, h - 30 * d)
        val cx = w / 2
        val cy = h - 14 * d
        val span = 60.0  // grados a cada lado del centro para ±50 cents
        fun point(c: Double, radius: Float): Pair<Float, Float> {
            val ang = Math.toRadians(90 - Display.needleFraction(c, scale) * span)
            return (cx + radius * cos(ang)).toFloat() to (cy - radius * sin(ang)).toFloat()
        }
        val dim = Palette.alpha(palette.text, 0.45)
        // la zona afinada
        val tol = min(tolerance, Display.NEEDLE_RANGE)
        val aTol = (Display.needleFraction(tol, scale) * span).toFloat()
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.BUTT
        paint.color = Palette.alpha(Palette.GREEN, 0.25)
        paint.strokeWidth = max(6 * d, r * 0.08f)
        val inset = r * 0.04f
        canvas.drawArc(RectF(cx - r + inset, cy - r + inset, cx + r - inset, cy + r - inset),
            -90 - aTol, 2 * aTol, false, paint)
        // el arco y sus marcas
        paint.color = dim
        paint.strokeWidth = 1.5f * d
        canvas.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), (-90 - span).toFloat(), (2 * span).toFloat(), false, paint)
        paint.textSize = max(10 * d, r / 14)
        paint.textAlign = Paint.Align.CENTER
        for ((c, major) in Display.needleTicks(scale)) {
            paint.style = Paint.Style.STROKE
            paint.color = if (c == 0) palette.text else dim
            paint.strokeWidth = (if (major) 2f else 1f) * d
            val (x1, y1) = point(c.toDouble(), r)
            val (x2, y2) = point(c.toDouble(), r * if (major) 0.88f else 0.93f)
            canvas.drawLine(x1, y1, x2, y2, paint)
            if (major) {
                val label = if (c != 0) String.format(Locale.ROOT, "%+d", c) else "0"
                val (tx, ty) = point(c.toDouble(), r * 0.78f)
                paint.style = Paint.Style.FILL
                canvas.drawText(label, tx, ty + paint.textSize / 3, paint)
            }
        }
        // la aguja
        val c = cents
        paint.style = Paint.Style.STROKE
        if (c != null) {
            paint.color = Palette.deviation(c, tolerance)
            paint.strokeWidth = 3 * d
            paint.strokeCap = Paint.Cap.ROUND
            val (x, y) = point(shown, r * 0.98f)
            canvas.drawLine(cx, cy, x, y, paint)
        } else paint.color = dim
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, 5 * d, paint)
    }
}

/** Three bands of stripes that drift right when sharp, left when flat, and stand still in tune. */
class StrobeView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    companion object {
        const val STRIPES = 12
    }

    private val palette = Palette(context)
    private val follower = Follower()
    var cents: Double? = null
        private set
    var tolerance = 1.0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Moves the stripes by the real strobe's BANDS (Strobe.kt). */
    fun advance(c: Double?, bands: List<Band>) {
        cents = c
        follower.update(if (c != null) bands else emptyList(), now())
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(palette.base)
        val c = cents
        val color = if (c == null) Palette.alpha(palette.text, 0.12) else Palette.deviation(c, tolerance)
        val real = follower.phases(now())
        val phases = real.ifEmpty { List(3) { 0.0 to 1.0 } }
        val gap = 4 * resources.displayMetrics.density
        val bandH = (h - gap * (phases.size + 1)) / phases.size
        val stripe = w / STRIPES
        paint.style = Paint.Style.FILL
        for ((i, pa) in phases.withIndex()) {
            val (phase, alpha) = pa
            val y = gap + i * (bandH + gap)
            val off = if (c != null) ((phase * stripe) % stripe).toFloat() else 0f
            // una banda cuya parcial no sobresale del ruido se apaga (como en Strobie)
            paint.color = Palette.alpha(color, max(0.12, alpha))
            var x = -stripe + off
            while (x < w) {
                canvas.drawRect(x, y, x + stripe / 2, y + bandH, paint)
                x += stripe
            }
        }
    }
}

/** A thin input-level bar, -90..0 dBFS, with the gate level marked. */
class LevelView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val palette = Palette(context)
    var level = Double.NEGATIVE_INFINITY
        set(value) { field = value; invalidate() }
    var gate = -60.0
    private val paint = Paint()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(palette.base)
        fun x(db: Double) = (((db + 90) / 90).coerceIn(0.0, 1.0) * w).toFloat()
        paint.color = when {
            level > -0.5 -> Palette.RED
            level >= gate -> Palette.GREEN
            else -> palette.mid
        }
        canvas.drawRect(0f, 0f, x(level), h, paint)
        paint.color = palette.text
        paint.strokeWidth = resources.displayMetrics.density
        canvas.drawLine(x(gate), 0f, x(gate), h, paint)
    }
}

/** The deviation over the last SECONDS, newest at the right, over the bands of the tolerance: a string settling
 * or a peg turned the wrong way shows at a glance (as the trace of Strobie and the moving grid of Tuneo). */
class TraceView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    companion object {
        const val SECONDS = 10.0
    }

    private val palette = Palette(context)
    private val points = ArrayDeque<Pair<Double, Double?>>()  // (tiempo del reloj, cents o null)
    var tolerance = 1.0
    private var lastTime: Double? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The cents at the top and bottom edges: ten times the tolerance, at least 20. */
    fun scale() = max(20.0, 10 * tolerance)

    /** Adds a reading (CENTS null: no note), once per reading (its READING_TIME). */
    fun add(cents: Double?, readingTime: Double) {
        if (readingTime == lastTime && cents != null) return
        lastTime = readingTime
        val t = now()
        points.addLast(t to cents)
        while (points.isNotEmpty() && points.first().first < t - SECONDS) points.removeFirst()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(palette.base)
        val top = scale()
        fun y(c: Double) = (h / 2 - (c / top).coerceIn(-1.0, 1.0) * (h / 2 - 3)).toFloat()
        paint.style = Paint.Style.FILL
        paint.color = Palette.alpha(Palette.GREEN, 0.2)
        canvas.drawRect(0f, y(tolerance), w, y(-tolerance), paint)
        paint.color = Palette.alpha(palette.text, 0.3)
        paint.strokeWidth = resources.displayMetrics.density
        canvas.drawLine(0f, h / 2, w, h / 2, paint)
        val t = now()
        var prev: Pair<Float, Float>? = null
        paint.strokeWidth = 2 * resources.displayMetrics.density
        for ((time, c) in points) {
            val x = (w - (t - time) / SECONDS * w).toFloat()
            if (c == null) {
                prev = null
                continue
            }
            val pt = x to y(c)
            prev?.let {
                paint.color = Palette.deviation(c, tolerance)
                canvas.drawLine(it.first, it.second, pt.first, pt.second, paint)
            }
            prev = pt
        }
    }
}

/** The spectrum of the sound, on a logarithmic axis, with its clearest peaks named and the harmonics of the note
 * sought marked (as Strobie's spectrum display, by Davorin Šego). */
class SpectrumView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val palette = Palette(context)
    private var freqs = DoubleArray(0)
    private var levels = DoubleArray(0)
    private var peaks: List<Pair<Double, String>> = emptyList()
    private var target = 0.0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density

    fun setData(f: DoubleArray, l: DoubleArray, p: List<Pair<Double, String>>, t: Double) {
        freqs = f; levels = l; peaks = p; target = t
        invalidate()
    }

    private fun xOf(f: Double): Float {
        val lo = ln(Display.SPECTRUM_LOW)
        val hi = ln(Display.SPECTRUM_HIGH)
        return ((ln(max(f, 1e-9)) - lo) / (hi - lo) * width).toFloat()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(palette.base)
        paint.textSize = 10 * d
        paint.textAlign = Paint.Align.LEFT
        // las octavas, en los La (55, 110, 220... Hz)
        val dim = Palette.alpha(palette.text, 0.25)
        var f = 55.0
        while (f < Display.SPECTRUM_HIGH) {
            val x = xOf(f)
            paint.color = dim
            paint.strokeWidth = d
            canvas.drawLine(x, 0f, x, h, paint)
            paint.color = Palette.alpha(palette.text, 0.5)
            canvas.drawText(if (f == Math.floor(f)) f.toInt().toString() else f.toString(), x + 2 * d, h - 3 * d, paint)
            f *= 2
        }
        if (levels.isEmpty()) return
        val top = levels.max()
        val floor = top - 70
        fun y(db: Double) = (14 * d + (1 - ((db - floor) / 70).coerceIn(0.0, 1.0)) * (h - 30 * d)).toFloat()
        // los armónicos de la nota buscada, en verde
        if (target > 0) {
            paint.color = Palette.alpha(Palette.GREEN, 0.5)
            paint.pathEffect = DashPathEffect(floatArrayOf(4 * d, 3 * d), 0f)
            var n = 1
            while (n * target < Display.SPECTRUM_HIGH && n <= 16) {
                val x = xOf(n * target)
                canvas.drawLine(x, 12 * d, x, h - 14 * d, paint)
                n++
            }
            paint.pathEffect = null
        }
        val path = Path()
        for (i in freqs.indices) {
            val x = xOf(freqs[i]); val yy = y(levels[i])
            if (i == 0) path.moveTo(x, yy) else path.lineTo(x, yy)
        }
        paint.style = Paint.Style.STROKE
        paint.color = palette.text
        paint.strokeWidth = 1.4f * d
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
        // los picos más claros, con su nota; uno que taparía a otro más fuerte (ya puesto) se queda sin nombre
        paint.textAlign = Paint.Align.CENTER
        val placed = mutableListOf<Pair<Float, Float>>()
        for ((pf, label) in peaks) {
            val x = xOf(pf)
            val half = paint.measureText(label) / 2 + 4 * d
            if (placed.any { (o, oh) -> kotlin.math.abs(x - o) < half + oh }) continue
            placed.add(x to half)
            canvas.drawText(label, x.coerceIn(half, w - half), 11 * d, paint)
        }
        paint.textAlign = Paint.Align.LEFT
    }
}
