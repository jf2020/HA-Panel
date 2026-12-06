package io.github.chochb.hapanel

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LuxeSceneTest {
    private fun scene() = JSONObject().put("images", JSONObject().apply { LuxeScene.phases.forEach { put(it, "/local/$it.webp") } })
    private fun sun(elevation: Double, rising: Boolean) = EntityState(if (elevation < 0) "below_horizon" else "above_horizon",
        JSONObject().put("elevation", elevation).put("rising", rising))
    @Test fun backgroundsFollowSunriseSunsetAndCivilTwilightWithoutClockTimes() {
        assertEquals("night", LuxeScene.phase(sun(-6.01, true)))
        assertEquals("morning", LuxeScene.phase(sun(-6.0, true)))
        assertEquals("morning", LuxeScene.phase(sun(0.0, true)))
        assertEquals("morning", LuxeScene.phase(sun(7.99, true)))
        assertEquals("noon", LuxeScene.phase(sun(8.0, true)))
        assertEquals("noon", LuxeScene.phase(sun(40.0, false)))
        assertEquals("evening", LuxeScene.phase(sun(7.99, false)))
        assertEquals("evening", LuxeScene.phase(sun(-6.0, false)))
        assertEquals("night", LuxeScene.phase(sun(-6.01, false)))
        assertNull(LuxeScene.phase(EntityState("unavailable", JSONObject())))
    }
    @Test fun everyLayerEntityIsSubscribedEvenWithoutATile() {
        val scene = scene().put("overlays", JSONArray().put(JSONObject().put("entity", "switch.hood").put("image", "/local/hood.webp")))
        val config = LuxeConfig.parse(JSONObject().put("rooms", JSONObject().put("kitchen", JSONObject().put("scene", scene))))
        assertEquals(setOf("sun.sun", "switch.hood"), config.entities())
        assertEquals(5, LuxeScene.images(scene).size)
    }
    @Test fun overlayTransparencyTracksRealBrightnessAndSwitchState() {
        val layer = JSONObject()
        assertEquals(1f, LuxeScene.alpha(layer, EntityState("on", JSONObject())), 0f)
        assertEquals(.5f, LuxeScene.alpha(layer, EntityState("on", JSONObject().put("brightness", 127.5))), .001f)
        for (value in listOf("off", "unavailable", "unknown"))
            assertEquals(0f, LuxeScene.alpha(layer, EntityState(value, JSONObject().put("brightness", 255))), 0f)
        layer.put("brightness", false)
        assertEquals(1f, LuxeScene.alpha(layer, EntityState("on", JSONObject().put("brightness", 20))), 0f)
    }
    @Test fun croppedLayersMustStayInsideCanvasAndUseSafeImages() {
        val layer = JSONObject().put("entity", "light.a").put("image", "/local/glow.webp").put("x", .2).put("width", .8)
        val s = scene().put("overlays", JSONArray().put(layer))
        LuxeScene.validate(s)
        layer.put("width", .9); assertThrows(Exception::class.java) { LuxeScene.validate(s) }
        layer.put("width", .8).put("image", "https://user:password@example.org/a")
        assertThrows(Exception::class.java) { LuxeScene.validate(s) }
        layer.put("image", "/local/a").put("brightness", "true")
        assertThrows(Exception::class.java) { LuxeScene.validate(s) }
    }
    @Test fun sceneBoundsRejectIncompleteAndOversizedConfigs() {
        val s = scene(); s.getJSONObject("images").remove("night")
        assertThrows(Exception::class.java) { LuxeScene.validate(s) }
        val tooMany = scene().put("overlays", JSONArray(List(13) { JSONObject().put("entity", "light.a").put("image", "/local/a") }))
        assertThrows(Exception::class.java) { LuxeScene.validate(tooMany) }
        for (ratio in listOf(true, 0.0, 5.0)) assertThrows(Exception::class.java) { LuxeScene.validate(scene().put("aspect_ratio", ratio)) }
    }
}
