package io.github.chochb.hapanel

import android.widget.FrameLayout
import android.widget.ImageView
import org.json.JSONObject
import kotlin.math.roundToInt

class LuxeSceneView(private val p: Panel, private val scene: JSONObject) : FrameLayout(p.act) {
    private val base = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val layers = LuxeConfig.objects(scene.optJSONArray("overlays")).map { it to ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_XY } }
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(base, LayoutParams(MATCH, MATCH))
        var lastPhase = "noon"
        p.bind("sun.sun") {
            LuxeScene.phase(p.state("sun.sun"))?.let { lastPhase = it }
            Images.load(scene.getJSONObject("images").getString(lastPhase), base, context.dpi(900))
        }
        layers.forEach { (layer, image) ->
            addView(image, LayoutParams(1, 1)); image.alpha = 0f
            Images.load(layer.getString("image"), image, context.dpi(900))
            p.bind(layer.getString("entity")) { image.alpha = LuxeScene.alpha(layer, p.state(layer.getString("entity"))) }
        }
        scene.getJSONObject("images").let { images -> LuxeScene.phases.forEach { Images.prefetch(images.getString(it), context.dpi(900)) } }
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val ratio = scene.optDouble("aspect_ratio", 16.0 / 9)
        val sw = minOf(w.toDouble(), h * ratio); val sh = sw / ratio
        val left = (w - sw) / 2; val top = (h - sh) / 2
        layers.forEach { (layer, image) ->
            image.layoutParams = LayoutParams((sw * layer.optDouble("width", 1.0)).roundToInt().coerceAtLeast(1),
                (sh * layer.optDouble("height", 1.0)).roundToInt().coerceAtLeast(1)).apply {
                leftMargin = (left + sw * layer.optDouble("x", 0.0)).roundToInt()
                topMargin = (top + sh * layer.optDouble("y", 0.0)).roundToInt()
            }
        }
    }
}
