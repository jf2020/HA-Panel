package io.github.chochb.hapanel

import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/** Electrical readings and recorder statistics, independent of the compact Android layout. */
object LuxeEnergy {
    enum class Kind(val hours: Int, val period: String, val statistic: String, val bucketMs: Long, val maxPoints: Int) {
        POWER(6, "5minute", "mean", 300_000L, 73),
        ENERGY(24, "hour", "change", 3_600_000L, 25)
    }
    data class Reading(val value: String, val unit: String) {
        val text: String get() = if (unit.isEmpty()) value else "$value $unit"
    }
    data class Point(val time: Long, val value: Double)
    private val watts = mapOf("mW" to 0.001, "W" to 1.0, "kW" to 1000.0, "MW" to 1_000_000.0)
    private val wattHours = mapOf("Wh" to 1.0, "kWh" to 1000.0, "MWh" to 1_000_000.0)

    fun kind(id: String, state: EntityState?): Kind? {
        if (!id.startsWith("sensor.")) return null
        val attrs = state?.attrs ?: return null
        return when (attrs.optString("device_class")) {
            "power" -> Kind.POWER
            "energy" -> Kind.ENERGY
            "" -> when (attrs.optString("unit_of_measurement")) {
                in watts -> Kind.POWER
                in wattHours -> Kind.ENERGY
                else -> null
            }
            else -> null
        }
    }

    fun reading(kind: Kind, state: EntityState?, locale: Locale): Reading? {
        val raw = state?.state?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        var unit = state.attrs.optString("unit_of_measurement")
        val factor = (if (kind == Kind.POWER) watts else wattHours)[unit]
        var value = raw
        if (factor != null) {
            val base = raw * factor
            if (!base.isFinite()) return null
            val suffix = if (kind == Kind.POWER) "W" else "Wh"
            val divisor = when {
                abs(base) >= 1_000_000 -> { unit = "M$suffix"; 1_000_000.0 }
                abs(base) >= 1000 -> { unit = "k$suffix"; 1000.0 }
                else -> { unit = suffix; 1.0 }
            }
            value = base / divisor
        }
        val formatted = NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = false
            maximumFractionDigits = when { abs(value) < 1 -> 3; abs(value) < 10 -> 2; abs(value) < 100 -> 1; else -> 0 }
        }.format(if (value == 0.0) 0.0 else value)
        return Reading(formatted, unit)
    }

    fun statisticsRequest(id: String, kind: Kind, startIso: String) = JSONObject()
        .put("type", "recorder/statistics_during_period").put("start_time", startIso)
        .put("statistic_ids", JSONArray().put(id)).put("period", kind.period)
        // Energy uses HA's reset-aware changes, never subtraction of a daily meter across midnight.
        .put("types", JSONArray().put(kind.statistic))

    fun points(rows: JSONArray?, kind: Kind, now: Long): List<Point> {
        val from = now - kind.hours * 3_600_000L
        val points = sortedMapOf<Long, Double>()
        for (i in 0 until (rows?.length() ?: 0)) {
            val row = rows?.optJSONObject(i) ?: continue
            val start = row.optDouble("start", Double.NaN)
            val value = row.optDouble(kind.statistic, Double.NaN)
            if (!start.isFinite() || !value.isFinite()) continue
            val time = (if (abs(start) < 100_000_000_000.0) start * 1000 else start).toLong()
            if (time < from || time > now) continue
            points[time] = value
            if (points.size > kind.maxPoints) points.remove(points.firstKey())
        }
        return points.map { Point(it.key, it.value) }
    }
}
