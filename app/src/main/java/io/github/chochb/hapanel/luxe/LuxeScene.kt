package io.github.chochb.hapanel

import org.json.JSONObject

/** Four daily backgrounds and independently composited, optionally cropped light layers. */
object LuxeScene {
    val phases = listOf("morning", "noon", "evening", "night")
    fun validate(s: JSONObject) {
        require(s.keys().asSequence().all { it in setOf("images", "overlays", "layout", "aspect_ratio", "hotspots", "buttons") }) { "Unknown scene option" }
        require(s.optString("layout", "fit") in setOf("fit", "panorama", "sidebar")) { "Invalid scene layout" }
        require(!s.has("aspect_ratio") || s.get("aspect_ratio") is Number) { "Invalid scene aspect ratio" }
        require(s.optDouble("aspect_ratio", 16.0 / 9).let { it.isFinite() && it in 0.5..3.0 }) { "Invalid scene aspect ratio" }
        val images = s.getJSONObject("images")
        require(images.keys().asSequence().toSet() == phases.toSet()) { "Four scene backgrounds are required" }
        phases.forEach { require(images.get(it) is String && images.getString(it).isNotBlank() && LuxeConfig.imageUrl(images.getString(it))) { "Invalid scene image" } }
        if (s.has("buttons")) {
            val buttons = s.getJSONArray("buttons"); require(buttons.length() <= 4) { "Use up to four scene buttons" }
            val entities = mutableSetOf<String>()
            for (i in 0 until buttons.length()) {
                val button = buttons.getJSONObject(i)
                require(button.keys().asSequence().all { it in setOf("entity", "name", "icon") }) { "Unknown scene button option" }
                val id = button.getString("entity")
                require(button.get("entity") is String && LuxeConfig.entityId(id) && id.substringBefore('.') in setOf("scene", "script", "input_boolean") && entities.add(id)) { "Invalid or duplicate scene button" }
                for (key in listOf("name", "icon")) if (button.has(key)) require(button.get(key) is String && button.getString(key).let { it.length <= 120 && it.none(Char::isISOControl) }) { "Invalid scene button label" }
            }
        }
        if (s.has("hotspots")) {
            val spots = s.getJSONArray("hotspots"); require(spots.length() <= 12) { "Use up to 12 scene controls" }
            val entities = mutableSetOf<String>()
            for (i in 0 until spots.length()) {
                val spot = spots.getJSONObject(i)
                require(spot.keys().asSequence().all { it in setOf("entity", "x", "y", "name", "icon") }) { "Unknown scene control option" }
                val id = spot.getString("entity")
                require(spot.get("entity") is String && LuxeConfig.entityId(id) && id.substringBefore('.') in setOf("light", "switch", "input_boolean") && entities.add(id)) { "Invalid or duplicate scene control" }
                for (key in listOf("x", "y")) require(spot.get(key) is Number && spot.getDouble(key).let { it.isFinite() && it in 0.0..1.0 }) { "Scene control outside image" }
                for (key in listOf("name", "icon")) if (spot.has(key)) require(spot.get(key) is String && spot.getString(key).let { it.length <= 120 && it.none(Char::isISOControl) }) { "Invalid scene control label" }
            }
        }
        if (s.has("overlays")) {
            val layers = s.getJSONArray("overlays"); require(layers.length() <= 12) { "Use up to 12 light layers" }
            for (i in 0 until layers.length()) {
                val layer = layers.getJSONObject(i)
                require(layer.keys().asSequence().all { it in setOf("entity", "image", "x", "y", "width", "height", "brightness") }) { "Unknown overlay option" }
                require(layer.get("entity") is String && LuxeConfig.entityId(layer.getString("entity"))) { "Invalid layer entity" }
                require(layer.get("image") is String && layer.getString("image").isNotBlank() && LuxeConfig.imageUrl(layer.getString("image"))) { "Invalid layer image" }
                require(!layer.has("brightness") || layer.get("brightness") is Boolean) { "Invalid layer brightness" }
                for (key in listOf("x", "y", "width", "height")) require(!layer.has(key) || layer.get(key) is Number) { "Invalid layer bounds" }
                val x = layer.optDouble("x", 0.0); val y = layer.optDouble("y", 0.0)
                val w = layer.optDouble("width", 1.0); val h = layer.optDouble("height", 1.0)
                require(listOf(x, y, w, h).all { it.isFinite() } && x >= 0 && y >= 0 && w > 0 && h > 0 && x + w <= 1.000001 && y + h <= 1.000001) { "Layer outside scene" }
            }
        }
    }
    /** Civil twilight and low sun use morning/evening; no wall-clock or timezone assumptions. */
    fun phase(sun: EntityState?): String? {
        if (sun == null || sun.state !in setOf("above_horizon", "below_horizon")) return null
        val elevation = sun.attrs.optDouble("elevation", Double.NaN)
        if (!elevation.isFinite()) return if (sun.state == "below_horizon") "night" else "noon"
        return when (PhotoPhase.fromSun(elevation, sun.attrs.optBoolean("rising", true))) {
            "twilight_am", "sunrise" -> "morning"
            "sunset", "twilight_pm" -> "evening"
            "night" -> "night"
            else -> "noon"
        }
    }
    fun alpha(layer: JSONObject, state: EntityState?): Float = if (state?.state != "on") 0f else {
        if (!layer.optBoolean("brightness", true) || state.attrs.isNull("brightness")) 1f
        else (state.attrs.optDouble("brightness", 255.0).takeIf { it.isFinite() } ?: 255.0).coerceIn(0.0, 255.0).toFloat() / 255f
    }
    fun images(s: JSONObject): List<String> = phases.map { s.getJSONObject("images").getString(it) } +
        LuxeConfig.objects(s.optJSONArray("overlays")).map { it.getString("image") }

    data class Rect(val left: Double, val top: Double, val width: Double, val height: Double)
    /** One transform shared by the fitted image, cropped glow layers and touch controls. */
    fun fit(width: Int, height: Int, ratio: Double): Rect {
        val sw = minOf(width.toDouble(), height * ratio)
        val sh = sw / ratio
        return Rect((width - sw) / 2, (height - sh) / 2, sw, sh)
    }
    /** Helpers toggle; scenes/scripts activate. Scene timestamps never imply an active preset. */
    fun buttonService(id: String): String = when (id.substringBefore('.')) {
        "scene" -> "scene.turn_on"
        "script" -> "script.turn_on"
        "input_boolean" -> "input_boolean.toggle"
        else -> error("Unsupported scene button")
    }
    fun buttonAvailable(id: String, state: EntityState?): Boolean = state != null && state.state != "unavailable" &&
        (state.state != "unknown" || id.startsWith("scene."))

    fun sidebarTiles(tiles: List<JSONObject>, scene: JSONObject): List<JSONObject> {
        val placed = (LuxeConfig.objects(scene.optJSONArray("hotspots")) + LuxeConfig.objects(scene.optJSONArray("buttons"))).map { it.getString("entity") }.toSet()
        return tiles.filterNot { it.getString("entity") in placed }
    }
}
