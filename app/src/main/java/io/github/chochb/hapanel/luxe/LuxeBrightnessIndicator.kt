package io.github.chochb.hapanel

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/** Read-only brightness strip; the whole tile keeps its tap/hold/scroll gestures. */
class LuxeBrightnessIndicator(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fraction = 0f
    private var color = 0xFFFFFFFF.toInt()
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun set(value: Float, tint: Int) { fraction = value.coerceIn(0f, 1f); color = tint; invalidate() }
    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val r = w / 2
        paint.color = 0x38FFFFFF; canvas.drawRoundRect(0f, 0f, w, h, r, r, paint)
        if (fraction > 0) { paint.color = color; canvas.drawRoundRect(0f, h * (1 - fraction), w, h, r, r, paint) }
    }
}
