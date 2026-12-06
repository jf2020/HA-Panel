package io.github.chochb.hapanel

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class SaverForecastTest {
    private val today = LocalDate.parse("2026-12-06")
    private fun row(date: String, high: Double = 8.0) = JSONObject().put("datetime", date).put("temperature", high)

    @Test fun fiveFutureCalendarDaysExcludeTodayAndKeepGaps() {
        val rows = listOf(row("bad"), row("2026-12-06"), row("2026-12-11"), row("2026-12-07"), row("2026-12-13"))
        val days = SaverForecast.days(rows, today, ZoneId.of("Europe/Amsterdam"))
        assertEquals((1L..5L).map(today::plusDays), days.map { it.date })
        assertEquals(8.0, days[0].forecast!!.getDouble("temperature"), 0.0)
        assertNull(days[1].forecast)
        assertNotNull(days[4].forecast)
    }

    @Test fun timestampsUseLocalCalendarEvenAcrossYearBoundary() {
        val rows = listOf(row("2026-12-31T23:30:00Z"))
        val days = SaverForecast.days(rows, LocalDate.parse("2026-12-31"), ZoneId.of("Europe/Amsterdam"))
        assertNotNull(days.first().forecast)
        assertEquals(LocalDate.parse("2027-01-01"), days.first().date)
        assertNull(SaverForecast.days(rows, LocalDate.parse("2026-12-31"), ZoneId.of("America/New_York")).first().forecast)
    }

    @Test fun missingValuesAreNotInventedAndNumbersAreLocalized() {
        for (v in listOf(null, JSONObject.NULL, "unknown", Double.NaN, Double.POSITIVE_INFINITY))
            assertEquals("—", SaverForecast.number(v, Locale.FRENCH))
        assertEquals("7,2", SaverForecast.number(7.2, Locale.FRENCH, 1))
        assertEquals("0", SaverForecast.number(0, Locale.ENGLISH, 1))
        assertEquals(5, SaverForecast.days(emptyList(), today, ZoneId.of("UTC")).size)
    }

    @Test fun weatherPhotoFallbackNeverUsesSunnyTwilightForRainOrDaylightAtNight() {
        assertFalse(SaverForecast.photoKeys("rainy", "dusk").contains("any@dusk"))
        assertTrue(SaverForecast.photoKeys("sunny", "dawn").contains("any@dawn"))
        for (condition in listOf("rainy", "pouring", "snowy", "fog", "lightning", "cloudy", "sunny", "unknown"))
            assertTrue(SaverForecast.photoKeys(condition, "night").all { it.endsWith("@night") || it == "clear-night" })
        assertEquals("rainy@night", SaverForecast.photoKeys("pouring", "night")[1])
        assertEquals(listOf("cloudy"), SaverForecast.photoKeys("unavailable", "day"))
    }
}
