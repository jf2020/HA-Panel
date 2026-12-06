package io.github.chochb.hapanel

import java.text.NumberFormat
import java.util.Locale

object LuxeReading {
    fun environment(state: EntityState?, locale: Locale): String {
        val value = state?.state?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return "—"
        val number = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }.format(value)
        return number + state.attrs.optString("unit_of_measurement").let { if (it.isEmpty()) "" else " $it" }
    }
}
