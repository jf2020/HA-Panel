package io.github.chochb.hapanel

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

/** Colour capabilities and service values shared by the tile and its native controls. */
object LuxeLight {
    private val colorModes = setOf("hs", "xy", "rgb", "rgbw", "rgbww")
    enum class White { TEMPERATURE, RGBW, RGBWW }
    fun modes(a: JSONObject) = LuxeConfig.strings(a.optJSONArray("supported_color_modes"))
    fun supports(id: String, st: EntityState?) = id.startsWith("light.") && st != null && modes(st.attrs).any { it in colorModes }
    fun brightness(st: EntityState?): Float = if (st?.state == "on")
        (st.attrs.optDouble("brightness", 255.0).takeIf { it.isFinite() } ?: 255.0).coerceIn(0.0, 255.0).toFloat() / 255f else 0f
    fun white(a: JSONObject): White? = when {
        "color_temp" in modes(a) -> White.TEMPERATURE
        "rgbww" in modes(a) -> White.RGBWW
        "rgbw" in modes(a) -> White.RGBW
        else -> null
    }
    fun range(a: JSONObject): Pair<Int, Int> {
        val lo = a.optInt("min_color_temp_kelvin", 2000).coerceIn(1000, 40000)
        return lo to a.optInt("max_color_temp_kelvin", 6500).coerceIn(lo, 40000)
    }
    fun whiteFraction(a: JSONObject): Float = when (white(a)) {
        White.TEMPERATURE -> {
            val (lo, hi) = range(a)
            ((a.optDouble("color_temp_kelvin", lo.toDouble()) - lo) / (hi - lo).coerceAtLeast(1)).toFloat()
        }
        White.RGBWW -> a.optJSONArray("rgbww_color").let {
            val cold = it?.optDouble(3, 0.0) ?: 0.0; val warm = it?.optDouble(4, 0.0) ?: 0.0
            if (cold + warm > 0) (cold / (cold + warm)).toFloat() else 0.5f
        }
        White.RGBW -> (a.optJSONArray("rgbw_color")?.optDouble(3, 0.0)?.div(255.0) ?: 0.0).toFloat()
        null -> 0f
    }.let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }

    fun whitePayload(a: JSONObject, fraction: Float): JSONObject {
        val f = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
        return JSONObject().apply {
            when (white(a)) {
                White.TEMPERATURE -> { val (lo, hi) = range(a); put("color_temp_kelvin", (lo + f * (hi - lo)).roundToInt()) }
                White.RGBWW -> put("rgbww_color", JSONArray(listOf(0, 0, 0, (255 * f).roundToInt(), (255 * (1 - f)).roundToInt())))
                White.RGBW -> {
                    val rgb = a.optJSONArray("rgbw_color")
                    put("rgbw_color", JSONArray((0..2).map { rgb?.optInt(it, 0)?.coerceIn(0, 255) ?: 0 } + (255 * f).roundToInt()))
                }
                null -> put("hs_color", JSONArray(listOf(0, 0)))
            }
        }
    }

    private fun channels(a: JSONObject, key: String, n: Int): List<Double>? {
        val v = a.optJSONArray(key)?.takeIf { it.length() >= n } ?: return null
        return (0 until n).map { v.optDouble(it, Double.NaN) }.takeIf { it.all(Double::isFinite) }
    }
    fun rgb(a: JSONObject): Int {
        // Current mode wins over HA attributes retained from the previous mode or optimistic updates.
        if (a.optString("color_mode") == "color_temp") {
            val k = a.optDouble("color_temp_kelvin", Double.NaN)
            if (k.isFinite() && k > 0) return kelvin(k.toInt())
        }
        if (a.optString("color_mode") == "hs") channels(a, "hs_color", 2)?.let { return hsv(it[0], it[1]) }
        channels(a, "rgb_color", 3)?.let { return pack(it) }
        channels(a, "rgbww_color", 5)?.let {
            val (lo, hi) = range(a)
            val cold = kelvin(hi); val warm = kelvin(lo)
            val mixed = (0..2).map { c -> it[c] + channel(cold, c) * it[3] / 255 + channel(warm, c) * it[4] / 255 }
            return pack(normalize(mixed))
        }
        channels(a, "rgbw_color", 4)?.let { return pack(normalize((0..2).map { c -> it[c] + it[3] })) }
        channels(a, "hs_color", 2)?.let { return hsv(it[0], it[1]) }
        return 0xFFFFE6C7.toInt()
    }
    private fun channel(color: Int, index: Int) = (color ushr ((2 - index) * 8) and 255).toDouble()
    private fun normalize(v: List<Double>) = v.map { it * 255 / (v.maxOrNull() ?: 255.0).coerceAtLeast(255.0) }
    private fun pack(v: List<Double>) = (0xFF shl 24) or (v[0].roundToInt().coerceIn(0, 255) shl 16) or
        (v[1].roundToInt().coerceIn(0, 255) shl 8) or v[2].roundToInt().coerceIn(0, 255)
    fun hsv(hue: Double, saturation: Double): Int {
        val h = ((hue % 360 + 360) % 360) / 60; val s = (saturation / 100).coerceIn(0.0, 1.0)
        val x = s * (1 - abs(h % 2 - 1)); val m = 1 - s
        val c = when (h.toInt()) { 0 -> listOf(s, x, 0.0); 1 -> listOf(x, s, 0.0); 2 -> listOf(0.0, s, x)
            3 -> listOf(0.0, x, s); 4 -> listOf(x, 0.0, s); else -> listOf(s, 0.0, x) }
        return pack(c.map { (it + m) * 255 })
    }
    fun kelvin(k: Int): Int {
        val t = k.coerceIn(1000, 40000) / 100.0
        return pack(listOf(if (t <= 66) 255.0 else 329.698727446 * (t - 60).pow(-0.1332047592),
            if (t <= 66) 99.4708025861 * ln(t) - 161.1195681661 else 288.1221695283 * (t - 60).pow(-0.0755148492),
            if (t >= 66) 255.0 else if (t <= 19) 0.0 else 138.5177312231 * ln(t - 10) - 305.0447927307))
    }
}
