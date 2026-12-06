package io.github.chochb.hapanel

import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.view.Gravity
import android.view.View
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import org.json.JSONObject
import kotlin.math.roundToInt

class LuxeSceneView(private val p: Panel, private val scene: JSONObject) : FrameLayout(p.act) {
    private val base = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val layers = LuxeConfig.objects(scene.optJSONArray("overlays")).map { it to ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_XY } }
    private val spots = LuxeConfig.objects(scene.optJSONArray("hotspots")).map { it to control(it) }
    private val buttons = LuxeConfig.objects(scene.optJSONArray("buttons"))
    private val buttonStrip = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        isFillViewport = true
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            buttons.forEach { button ->
                addView(LuxeSceneButton(p, button), LinearLayout.LayoutParams(context.dpi(124), context.dpi(48)).apply {
                    leftMargin = context.dpi(4); rightMargin = context.dpi(4)
                })
            }
        }, LayoutParams(WRAP, MATCH))
    }
    init {
        base.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(base, LayoutParams(MATCH, MATCH))
        var lastPhase = "noon"
        p.bind("sun.sun") {
            LuxeScene.phase(p.state("sun.sun"))?.let { lastPhase = it }
            Images.load(scene.getJSONObject("images").getString(lastPhase), base, context.dpi(900))
        }
        layers.forEach { (layer, image) ->
            addView(image, LayoutParams(1, 1)); image.alpha = 0f
            image.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            Images.load(layer.getString("image"), image, context.dpi(900))
            p.bind(layer.getString("entity")) { image.alpha = LuxeScene.alpha(layer, p.state(layer.getString("entity"))) }
        }
        spots.forEach { (_, target) -> addView(target, LayoutParams(context.dpi(48), context.dpi(48))) }
        if (buttons.isNotEmpty()) addView(buttonStrip, LayoutParams(1, context.dpi(48)))
        scene.getJSONObject("images").let { images -> LuxeScene.phases.forEach { Images.prefetch(images.getString(it), context.dpi(900)) } }
    }
    private fun control(spot: JSONObject): View {
        val id = spot.getString("entity")
        val target = FrameLayout(context).apply {
            isClickable = true; isFocusable = true
            setOnClickListener {
                when {
                    !p.act.connected -> p.act.notify(I18n.s(R.string.luxe_offline))
                    p.state(id)?.state in listOf(null, "unknown", "unavailable") -> p.act.notify(I18n.s(R.string.luxe_unavailable))
                    else -> p.toggle(id)
                }
            }
            setOnLongClickListener { LuxeLightDialog.show(p, id); true }
        }
        val icon = IconView(context, 18, false).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        target.addView(icon, LayoutParams(context.dpi(32), context.dpi(32), Gravity.CENTER))
        p.bind(id) {
            val state = p.state(id)
            val on = state?.state == "on"
            val unavailable = state?.state in listOf(null, "unknown", "unavailable")
            val tint = if (on) 0xFF53DDD3.toInt() else Color.WHITE
            icon.set(spot.optString("icon").ifEmpty { if (on) "mdi:lightbulb" else "mdi:lightbulb-outline" }, tint)
            icon.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (on) 0xF0214746.toInt() else 0xD9192025.toInt())
                setStroke(context.dpi(1), if (on) tint else 0x99FFFFFF.toInt())
            }
            target.alpha = if (unavailable) .5f else 1f
            target.contentDescription = spot.optString("name").ifEmpty { Ha.friendly(state, id) } + ", " +
                if (unavailable) I18n.s(R.string.luxe_unavailable) else LuxeState.text(id, state)
            target.tooltipText = target.contentDescription
        }
        return target
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val ratio = scene.optDouble("aspect_ratio", 16.0 / 9)
        val rect = LuxeScene.fit(w, h, ratio)
        val sw = rect.width; val sh = rect.height; val left = rect.left; val top = rect.top
        layers.forEach { (layer, image) ->
            image.layoutParams = LayoutParams((sw * layer.optDouble("width", 1.0)).roundToInt().coerceAtLeast(1),
                (sh * layer.optDouble("height", 1.0)).roundToInt().coerceAtLeast(1)).apply {
                leftMargin = (left + sw * layer.optDouble("x", 0.0)).roundToInt()
                topMargin = (top + sh * layer.optDouble("y", 0.0)).roundToInt()
            }
        }
        if (buttons.isNotEmpty()) {
            val bw = minOf((sw - context.dpi(16)).roundToInt().coerceAtLeast(1), context.dpi(buttons.size * 132))
            buttonStrip.layoutParams = LayoutParams(bw, context.dpi(48)).apply {
                leftMargin = (left + (sw - bw) / 2).roundToInt()
                topMargin = (top + sh - context.dpi(56)).roundToInt().coerceAtLeast(0)
            }
        }
        val size = context.dpi(48)
        spots.forEach { (spot, target) ->
            target.layoutParams = LayoutParams(size, size).apply {
                leftMargin = (left + sw * spot.getDouble("x") - size / 2.0).roundToInt().coerceIn(0, (w - size).coerceAtLeast(0))
                topMargin = (top + sh * spot.getDouble("y") - size / 2.0).roundToInt().coerceIn(0, (h - size).coerceAtLeast(0))
            }
        }
    }
}
