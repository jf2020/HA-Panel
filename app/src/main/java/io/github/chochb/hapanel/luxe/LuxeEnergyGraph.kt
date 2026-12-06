package io.github.chochb.hapanel

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** Tiny, bounded recorder graph. Cached pages do not poll while detached. */
class LuxeEnergyGraph(
    private val p: Panel, private val id: String, private val kind: LuxeEnergy.Kind,
    private val color: Int, private val status: (Boolean) -> Unit
) : View(p.act) {
    private var points = emptyList<LuxeEnergy.Point>()
    private var generation = 0
    private var rangeEnd = System.currentTimeMillis()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val refresh = Runnable { load() }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); load() }
    override fun onDetachedFromWindow() {
        generation++; removeCallbacks(refresh)
        super.onDetachedFromWindow()
    }

    private fun load() {
        removeCallbacks(refresh)
        if (!isAttachedToWindow) return
        val client = p.client?.takeIf { it.ready }
        if (client == null) { postDelayed(refresh, 2000); return }
        val current = ++generation
        Prefetch.request(client, "luxe-energy|$id|$kind", payload = {
            LuxeEnergy.statisticsRequest(id, kind, Prefetch.iso(System.currentTimeMillis() - kind.hours * 3_600_000L))
        }) { ok, response ->
            if (generation == current && isAttachedToWindow) {
                rangeEnd = System.currentTimeMillis()
                points = if (ok) LuxeEnergy.points(response.optJSONObject("result")?.optJSONArray(id), kind, rangeEnd) else emptyList()
                status(points.isNotEmpty()); invalidate()
            }
        }
        postDelayed(refresh, Prefetch.TTL)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (points.isEmpty() || width <= 0 || height <= 0) return
        val lo = min(0.0, points.minOf { it.value })
        val hi = max(0.0, points.maxOf { it.value }).let { if (it == lo) lo + 1 else it }
        val from = rangeEnd - kind.hours * 3_600_000L
        val span = (rangeEnd - from).toDouble()
        val inset = context.dpf(1f)
        fun x(time: Long) = ((time - from) / span * width).toFloat().coerceIn(0f, width.toFloat())
        fun y(value: Double) = (height - inset - (value - lo) / (hi - lo) * (height - 2 * inset)).toFloat()
        val zero = y(0.0)
        paint.color = color; paint.alpha = 65; paint.strokeWidth = context.dpf(1f)
        canvas.drawLine(0f, zero, width.toFloat(), zero, paint)
        paint.alpha = 230
        if (kind == LuxeEnergy.Kind.ENERGY) {
            paint.style = Paint.Style.FILL
            for (point in points) {
                val left = x(point.time)
                val right = (x(point.time + kind.bucketMs) - context.dpf(1f)).coerceAtLeast(left)
                canvas.drawRect(left, min(zero, y(point.value)), right, max(zero, y(point.value)), paint)
            }
        } else {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = context.dpf(1.5f)
            path.reset()
            var previous: LuxeEnergy.Point? = null
            for (point in points) {
                // Keep missing recorder intervals visible as gaps.
                if (previous == null || point.time - previous.time > kind.bucketMs * 3 / 2)
                    path.moveTo(x(point.time), y(point.value))
                else path.lineTo(x(point.time), y(point.value))
                previous = point
            }
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.FILL
            if (points.size == 1) canvas.drawCircle(x(points[0].time), y(points[0].value), context.dpf(1.5f), paint)
        }
    }
}
