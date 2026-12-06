package io.github.chochb.hapanel

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LuxeLightTest {
    private fun attrs(vararg modes: String) = JSONObject().put("supported_color_modes", JSONArray(modes.toList()))
    @Test fun discoversPhysicalColorCapabilitiesIncludingXyAndRgbww() {
        for (mode in listOf("xy", "hs", "rgb", "rgbw", "rgbww"))
            assertTrue(LuxeLight.supports("light.test", EntityState("off", attrs(mode))))
        assertFalse(LuxeLight.supports("light.test", EntityState("on", attrs("brightness"))))
        assertFalse(LuxeLight.supports("sensor.test", EntityState("on", attrs("rgbww"))))
        assertFalse(LuxeLight.supports("light.test", null))
    }
    @Test fun actualModeTakesPrecedenceOverStaleColorAttributes() {
        val a = attrs("xy", "color_temp").put("rgb_color", JSONArray(listOf(255, 0, 0)))
        a.put("color_mode", "color_temp").put("color_temp_kelvin", 2700)
        assertEquals(LuxeLight.kelvin(2700), LuxeLight.rgb(a))
        a.put("color_mode", "hs").put("hs_color", JSONArray(listOf(240, 100)))
        assertEquals(0xFF0000FF.toInt(), LuxeLight.rgb(a))
        a.put("color_mode", "xy")
        assertEquals(0xFFFF0000.toInt(), LuxeLight.rgb(a))
    }
    @Test fun whiteChannelsAreIncludedWhenHaOmitsDerivedRgb() {
        val a = attrs("rgbw").put("rgbw_color", JSONArray(listOf(255, 0, 0, 255)))
        assertEquals(0xFFFF8080.toInt(), LuxeLight.rgb(a))
        val ww = attrs("rgbww").put("rgbww_color", JSONArray(listOf(0, 0, 0, 0, 255)))
        assertEquals(LuxeLight.kelvin(2000), LuxeLight.rgb(ww))
    }
    @Test fun whiteServicesUseSupportedChannelsAndRespectTemperatureLimits() {
        val temp = attrs("color_temp", "xy").put("min_color_temp_kelvin", 2200).put("max_color_temp_kelvin", 5000)
        assertEquals(2200, LuxeLight.whitePayload(temp, -1f).getInt("color_temp_kelvin"))
        assertEquals(5000, LuxeLight.whitePayload(temp, 2f).getInt("color_temp_kelvin"))
        val ww = attrs("rgbww")
        assertEquals("[0,0,0,0,255]", LuxeLight.whitePayload(ww, 0f).getJSONArray("rgbww_color").toString())
        assertEquals("[0,0,0,255,0]", LuxeLight.whitePayload(ww, 1f).getJSONArray("rgbww_color").toString())
        val w = attrs("rgbw").put("rgbw_color", JSONArray(listOf(50, 20, 10, 0)))
        assertEquals("[50,20,10,128]", LuxeLight.whitePayload(w, .5f).getJSONArray("rgbw_color").toString())
    }
    @Test fun offAndUnavailableDoNotExposeRememberedBrightness() {
        val a = attrs("rgbww").put("brightness", 128)
        assertEquals(128f / 255, LuxeLight.brightness(EntityState("on", a)), .001f)
        for (state in listOf("off", "unavailable", "unknown")) assertEquals(0f, LuxeLight.brightness(EntityState(state, a)), 0f)
    }
    @Test fun whiteMixAndInvalidReadingsStayWithinTheControlRange() {
        val a = attrs("rgbww").put("rgbww_color", JSONArray(listOf(0, 0, 0, 64, 192)))
        assertEquals(.25f, LuxeLight.whiteFraction(a), .001f)
        assertEquals(0f, LuxeLight.whiteFraction(attrs("color_temp").put("color_temp_kelvin", JSONObject.NULL)), 0f)
        assertEquals(0xFFFF0000.toInt(), LuxeLight.hsv(360.0, 100.0))
        assertEquals(0xFFFFFFFF.toInt(), LuxeLight.hsv(0.0, 0.0))
    }
}
