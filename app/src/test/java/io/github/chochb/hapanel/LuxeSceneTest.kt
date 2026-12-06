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
    @Test fun imageControlsSubscribeAndRemoveDuplicateSidebarTiles() {
        val spot = JSONObject().put("entity", "light.cabinet").put("x", .1).put("y", .3)
        val s = scene().put("layout", "sidebar").put("hotspots", JSONArray().put(spot))
        val tiles = listOf(JSONObject().put("entity", "light.cabinet"), JSONObject().put("entity", "sensor.energy"))
        val config = LuxeConfig.parse(JSONObject().put("rooms", JSONObject().put("kitchen", JSONObject().put("scene", s).put("tiles", JSONArray().put(tiles[1])))))
        assertTrue("light.cabinet" in config.entities())
        assertEquals(listOf("sensor.energy"), LuxeScene.sidebarTiles(tiles, s).map { it.getString("entity") })
    }
    @Test fun controlsRejectInvalidCoordinatesUnsupportedDomainsAndDuplicates() {
        fun spot() = JSONObject().put("entity", "switch.hood").put("x", .5).put("y", .5)
        for (bad in listOf(spot().put("x", -0.1), spot().put("y", 1.1), spot().put("x", "0.5"),
            spot().put("entity", "lock.front_door"), spot().put("name", true))) {
            assertThrows(Exception::class.java) { LuxeScene.validate(scene().put("hotspots", JSONArray().put(bad))) }
        }
        assertThrows(Exception::class.java) { LuxeScene.validate(scene().put("hotspots", JSONArray().put(spot()).put(spot()))) }
    }
    @Test fun fittedCanvasKeepsImageLayersAndControlsAlignedWhenWidthChanges() {
        val full = LuxeScene.fit(1600, 900, 16.0 / 9)
        assertEquals(LuxeScene.Rect(0.0, 0.0, 1600.0, 900.0), full)
        val narrow = LuxeScene.fit(800, 900, 16.0 / 9)
        assertEquals(225.0, narrow.top, .001)
        assertEquals(450.0, narrow.height, .001)
        assertEquals(400.0, narrow.left + narrow.width * .5, .001)
        assertEquals(450.0, narrow.top + narrow.height * .5, .001)
        val wide = LuxeScene.fit(1800, 900, 16.0 / 9)
        assertEquals(100.0, wide.left, .001)
    }
    @Test fun temperatureAndHumidityUseLocalizedFiniteReadings() {
        val attrs = JSONObject().put("unit_of_measurement", "°C")
        assertEquals("19,5 °C", LuxeReading.environment(EntityState("19.464075088501", attrs), java.util.Locale.FRENCH))
        assertEquals("19.5 °C", LuxeReading.environment(EntityState("19.464075088501", attrs), java.util.Locale.ENGLISH))
        assertEquals("34 %", LuxeReading.environment(EntityState("34", JSONObject().put("unit_of_measurement", "%")), java.util.Locale.FRENCH))
        for (value in listOf("unknown", "unavailable", "NaN", "Infinity"))
            assertEquals("—", LuxeReading.environment(EntityState(value, attrs), java.util.Locale.ENGLISH))
    }
    @Test fun sceneButtonsSubscribeAndActivateWithoutTreatingTimestampsAsOnState() {
        val buttons = JSONArray().put(JSONObject().put("entity", "input_boolean.mood"))
            .put(JSONObject().put("entity", "scene.relax")).put(JSONObject().put("entity", "script.room_off"))
        val s = scene().put("buttons", buttons)
        val config = LuxeConfig.parse(JSONObject().put("rooms", JSONObject().put("room", JSONObject().put("scene", s))))
        assertTrue(config.entities().containsAll(setOf("input_boolean.mood", "scene.relax", "script.room_off")))
        assertEquals("input_boolean.toggle", LuxeScene.buttonService("input_boolean.mood"))
        assertEquals("scene.turn_on", LuxeScene.buttonService("scene.relax"))
        assertEquals("script.turn_on", LuxeScene.buttonService("script.room_off"))
        assertTrue(LuxeScene.buttonAvailable("scene.relax", EntityState("unknown", JSONObject()))) // never activated yet
        assertFalse(LuxeScene.buttonAvailable("input_boolean.mood", EntityState("unknown", JSONObject())))
        assertFalse(LuxeScene.buttonAvailable("script.room_off", EntityState("unavailable", JSONObject())))
        assertFalse(LuxeScene.buttonAvailable("scene.relax", null))
        assertEquals(0, LuxeScene.sidebarTiles(LuxeConfig.objects(buttons), s).size)
    }
    @Test fun sceneButtonsRejectArbitraryActionsDuplicatesAndOversizedLists() {
        val good = JSONObject().put("entity", "scene.relax")
        for (bad in listOf(JSONObject().put("entity", "lock.front"), JSONObject().put("entity", "scene.relax").put("service", "homeassistant.turn_off"),
            JSONObject().put("entity", "script.off").put("name", true))) {
            assertThrows(Exception::class.java) { LuxeScene.validate(scene().put("buttons", JSONArray().put(bad))) }
        }
        assertThrows(Exception::class.java) { LuxeScene.validate(scene().put("buttons", JSONArray().put(good).put(good))) }
        assertThrows(Exception::class.java) { LuxeScene.validate(scene().put("buttons", JSONArray(List(5) { JSONObject().put("entity", "scene.preset$it") }))) }
    }

}
