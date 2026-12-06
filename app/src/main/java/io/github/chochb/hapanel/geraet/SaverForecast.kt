package io.github.chochb.hapanel

import org.json.JSONObject
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.text.NumberFormat
import java.util.Locale

/** Calendar days, not array positions: tomorrow through five days from today. */
object SaverForecast {
    data class Day(val date: LocalDate, val forecast: JSONObject?)
    fun days(rows: List<JSONObject>, today: LocalDate, zone: ZoneId): List<Day> {
        val byDate = rows.mapNotNull { row ->
            val value = row.optString("datetime")
            val date = runCatching { OffsetDateTime.parse(value).atZoneSameInstant(zone).toLocalDate() }.getOrNull()
                ?: runCatching { LocalDate.parse(value) }.getOrNull()
            date?.let { it to row }
        }.toMap()
        return (1L..5L).map { offset -> today.plusDays(offset).let { Day(it, byDate[it]) } }
    }
    fun number(value: Any?, locale: Locale, decimals: Int = 0): String = value?.toString()?.toDoubleOrNull()
        ?.takeIf(Double::isFinite)?.let { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = decimals }.format(it) } ?: "—"

    /** Keep wet weather wet at twilight, and never fall back to a sunlit landscape at night. */
    fun photoKeys(condition: String, phase: String): List<String> {
        val c = condition.takeUnless { it in setOf("unknown", "unavailable", "") } ?: "cloudy"
        val group = when (c) {
            "pouring", "lightning-rainy", "snowy-rainy" -> "rainy"
            "hail" -> "snowy"
            "windy", "windy-variant", "exceptional" -> "cloudy"
            else -> c
        }
        if (phase == "night" || c == "clear-night") return listOf("$c@night", "$group@night",
            if (c in setOf("sunny", "clear-night", "partlycloudy")) "clear-night" else "cloudy@night").distinct()
        return buildList {
            if (phase != "day") {
                add("$c@$phase")
                if (c in setOf("sunny", "partlycloudy")) add("any@$phase")
            }
            add(c); add(group); add("cloudy")
        }.distinct()
    }
}
