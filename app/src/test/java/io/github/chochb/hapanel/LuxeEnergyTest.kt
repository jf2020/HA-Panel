package io.github.chochb.hapanel

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class LuxeEnergyTest {
    private fun state(value: String, unit: String, deviceClass: String = "") = EntityState(value,
        JSONObject().put("unit_of_measurement", unit).put("device_class", deviceClass))

    @Test fun detectsElectricalSensorsWithoutReclassifyingOtherDomains() {
        assertEquals(LuxeEnergy.Kind.POWER, LuxeEnergy.kind("sensor.grid", state("1", "kW", "power")))
        assertEquals(LuxeEnergy.Kind.ENERGY, LuxeEnergy.kind("sensor.solar", state("1", "kWh")))
        assertNull(LuxeEnergy.kind("number.limit", state("1", "W", "power")))
        assertNull(LuxeEnergy.kind("sensor.voltage", state("230", "V", "voltage")))
        assertNull(LuxeEnergy.kind("sensor.grid", null))
    }

    @Test fun formatsPowerAndEnergyWithCorrectScalesAndFrenchDecimals() {
        fun power(value: String, unit: String) = LuxeEnergy.reading(LuxeEnergy.Kind.POWER, state(value, unit), Locale.FRANCE)!!.text
        fun energy(value: String, unit: String) = LuxeEnergy.reading(LuxeEnergy.Kind.ENERGY, state(value, unit), Locale.US)!!.text
        assertEquals("253 W", power("0.253", "kW"))
        assertEquals("3,26 kW", power("3.256", "kW"))
        assertEquals("-2,4 kW", power("-2400", "W"))
        assertEquals("0 W", power("-0.0", "kW"))
        assertEquals("73 Wh", energy("0.073", "kWh"))
        assertEquals("12.3 MWh", energy("12345", "kWh"))
        assertEquals("5 MJ", energy("5", "MJ"))
    }

    @Test fun missingOrInvalidReadingsNeverBecomeZero() {
        for (value in listOf("unknown", "unavailable", "NaN", "Infinity", "-Infinity", "", "abc"))
            assertNull(value, LuxeEnergy.reading(LuxeEnergy.Kind.POWER, state(value, "W"), Locale.US))
        assertNull(LuxeEnergy.reading(LuxeEnergy.Kind.ENERGY, null, Locale.US))
        assertEquals("0", LuxeEnergy.reading(LuxeEnergy.Kind.ENERGY, state("0", "kWh"), Locale.US)!!.value)
    }

    @Test fun asksRecorderForResetAwareEnergyChangesAndMeanPower() {
        val energy = LuxeEnergy.statisticsRequest("sensor.solar", LuxeEnergy.Kind.ENERGY, "2026-01-01T00:00:00Z")
        assertEquals("hour", energy.getString("period"))
        assertEquals(listOf("change"), LuxeConfig.strings(energy.getJSONArray("types")))
        val power = LuxeEnergy.statisticsRequest("sensor.grid", LuxeEnergy.Kind.POWER, "2026-01-01T00:00:00Z")
        assertEquals("5minute", power.getString("period"))
        assertEquals(listOf("mean"), LuxeConfig.strings(power.getJSONArray("types")))
    }

    @Test fun seriesRetainsZeroAndNegativeReadingsButSkipsMissingAndOutOfRangeData() {
        val now = 1_800_000_000_000L
        val rows = JSONArray().put(JSONObject().put("start", now - 300_000).put("mean", -2.0))
            .put(JSONObject().put("start", (now - 600_000) / 1000.0).put("mean", 0.0))
            .put(JSONObject().put("start", now - 300_000).put("mean", -3.0))
            .put(JSONObject().put("start", now).put("mean", JSONObject.NULL))
            .put(JSONObject().put("start", now - 28_800_000).put("mean", 99))
            .put(JSONObject().put("start", now + 300_000).put("mean", 99))
        assertEquals(listOf(LuxeEnergy.Point(now - 600_000, 0.0), LuxeEnergy.Point(now - 300_000, -3.0)),
            LuxeEnergy.points(rows, LuxeEnergy.Kind.POWER, now))
    }

    @Test fun solarGraphUsesChangesRatherThanTheResettingDailyCounterAndStaysBounded() {
        val now = 1_800_000_000_000L
        val rows = JSONArray().put(JSONObject().put("start", now - 3_600_000).put("state", 2.3).put("change", 0.1))
            .put(JSONObject().put("start", now).put("state", 0.02).put("change", 0.02))
        assertEquals(listOf(0.1, 0.02), LuxeEnergy.points(rows, LuxeEnergy.Kind.ENERGY, now).map { it.value })
        val many = JSONArray((0..999).map { JSONObject().put("start", now - it * 1000).put("change", it) })
        val points = LuxeEnergy.points(many, LuxeEnergy.Kind.ENERGY, now)
        assertEquals(25, points.size)
        assertEquals(now, points.last().time)
        assertTrue(LuxeEnergy.points(null, LuxeEnergy.Kind.POWER, now).isEmpty())
    }
}
