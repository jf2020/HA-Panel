package io.github.chochb.hapanel

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.json.JSONObject
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Quiet native composition over Saver's two cached photo layers. No blur or continuous animation. */
class CinematicSaver(private val a: MainActivity, private val cfg: JSONObject, private val twelveHour: Boolean) : FrameLayout(a) {
    private val surface = FrameLayout(context)
    private val white = Color.WHITE
    private val muted = 0xCBFFFFFF.toInt()
    private val accent = 0xFFC7E7EA.toInt()
    private fun text(size: Float, color: Int = white, font: String = "sans-serif") = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size); setTextColor(color)
        typeface = Typeface.create(font, Typeface.NORMAL); includeFontPadding = false
        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        setShadowLayer(5f, 0f, 2f, 0x60000000)
    }
    private fun place(v: View, x: Int, y: Int, w: Int, h: Int, parent: FrameLayout = surface) {
        parent.addView(v, LayoutParams(w, h).apply { leftMargin = x; topMargin = y })
    }
    private val greeting = text(12f, accent, "sans-serif-medium").apply { letterSpacing = .19f }
    private val clock = text(112f, white, "sans-serif-thin").apply {
        letterSpacing = -.045f
        setAutoSizeTextTypeUniformWithConfiguration(64, 112, 1, TypedValue.COMPLEX_UNIT_PX)
    }
    private val date = text(20f, muted, "sans-serif-light")
    private val nowLabel = text(11f, accent, "sans-serif-medium").apply { letterSpacing = .15f }
    private val currentIcon = WeatherIcon(context)
    private val temperature = text(68f, white, "sans-serif-light").apply {
        gravity = Gravity.END
        setAutoSizeTextTypeUniformWithConfiguration(36, 68, 1, TypedValue.COMPLEX_UNIT_PX)
    }
    private val condition = text(21f, white, "sans-serif-light").apply { gravity = Gravity.END }
    private val details = text(12f, muted).apply { gravity = Gravity.END }
    private val forecastTitle = text(11f, accent, "sans-serif-medium").apply { letterSpacing = .15f }
    private val status = text(10f, muted).apply { gravity = Gravity.END }
    private val forecast = FrameLayout(context)
    private var clockKey = ""
    private var weatherKey = ""
    private var forecastKey = ""

    init {
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x88071019.toInt(), 0x1A071019, 0x30071019, 0xE8071019.toInt()))
        addView(surface, LayoutParams(960, 480, Gravity.CENTER))
        place(greeting, 43, 35, 410, 20)
        place(clock, 36, 64, 490, 120)
        place(date, 43, 194, 485, 32)
        place(nowLabel, 650, 38, 267, 20)
        nowLabel.gravity = Gravity.END
        place(currentIcon, 660, 72, 72, 72)
        place(temperature, 738, 64, 178, 90)
        place(condition, 590, 162, 327, 33)
        place(details, 584, 204, 333, 25)
        place(forecastTitle, 43, 286, 570, 22)
        place(status, 650, 286, 267, 22)
        place(forecast, 36, 319, 888, 124)
        place(text(10f, 0x80FFFFFF.toInt()).apply {
            text = I18n.s(R.string.saver_cinema_touch); gravity = Gravity.CENTER
        }, 180, 456, 600, 16)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val scale = minOf(w / 960f, h / 480f)
        surface.scaleX = scale; surface.scaleY = scale
    }

    fun shift(x: Float, y: Float) {
        surface.translationX = x; surface.translationY = y
    }

    fun update(rows: List<JSONObject>, fetchedAt: Long) {
        val now = ZonedDateTime.now()
        val locale = I18n.locale
        val minute = now.toEpochSecond() / 60
        val sun = a.client?.states?.get("sun.sun")
        val night = sun?.state == "below_horizon"
        val ck = "$minute|$locale|$night"
        if (ck != clockKey) {
            clockKey = ck
            clock.text = now.format(DateTimeFormatter.ofPattern(if (twelveHour) "h:mm a" else "HH:mm", locale))
            date.text = now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale)).replaceFirstChar { it.titlecase(locale) }
            greeting.text = I18n.s(if (night) R.string.saver_cinema_evening else R.string.saver_cinema_day).uppercase(locale)
        }
        val id = cfg.optString("weather")
        val weather = a.client?.states?.get(id)
        val attrs = weather?.attrs ?: JSONObject()
        val available = weather != null && weather.state !in setOf("unknown", "unavailable")
        val wk = "${weather?.state}|$attrs|${a.connected}|$night|$locale"
        if (wk != weatherKey) {
            weatherKey = wk
            nowLabel.text = I18n.s(if (a.connected) R.string.saver_cinema_now else R.string.saver_cinema_offline).uppercase(locale)
            val unit = attrs.optString("temperature_unit").ifEmpty { "°C" }
            val value = if (available) SaverForecast.number(attrs.opt("temperature"), locale, 1) else "—"
            temperature.text = if (value == "—") value else "$value${if (unit == "°C") "°" else unit}"
            condition.text = if (available) LuxeState.text(id, weather) else I18n.s(R.string.luxe_unavailable)
            currentIcon.set(if (available) weather!!.state else "", night)
            details.text = if (!available) "" else listOfNotNull(
                SaverForecast.number(attrs.opt("humidity"), locale).takeIf { it != "—" }?.let { I18n.s(R.string.saver_cinema_humidity, it) },
                SaverForecast.number(attrs.opt("wind_speed"), locale).takeIf { it != "—" }?.let { I18n.s(R.string.saver_cinema_wind, "$it ${attrs.optString("wind_speed_unit")}") }
            ).joinToString("   ·   ")
        }
        val stale = fetchedAt > 0 && System.currentTimeMillis() - fetchedAt > 90 * 60_000L
        val fk = "${now.toLocalDate()}|$fetchedAt|${a.connected}|$stale|$locale|${attrs.optString("temperature_unit")}|${attrs.optString("precipitation_unit") }"
        if (fk == forecastKey) return
        forecastKey = fk
        forecastTitle.text = I18n.s(R.string.saver_cinema_five_days).uppercase(locale)
        status.text = when {
            !a.connected || stale -> I18n.s(R.string.saver_cinema_saved)
            rows.isEmpty() -> I18n.s(R.string.saver_cinema_waiting)
            else -> attrs.optString("temperature_unit").ifEmpty { "°C" }
        }
        forecast.removeAllViews()
        SaverForecast.days(rows, now.toLocalDate(), now.zone).forEachIndexed { i, day ->
            val row = day.forecast
            val card = FrameLayout(context).apply {
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    intArrayOf(0x50394956, 0x60172330)).apply { cornerRadius = 17f; setStroke(1, 0x40FFFFFF) }
            }
            place(card, i * 178, 0, 176 - 8, 124, forecast)
            val title = if (i == 0) I18n.s(R.string.txt_tomorrow) else day.date.format(DateTimeFormatter.ofPattern("EEEE", locale)).replaceFirstChar { it.titlecase(locale) }
            val icon = WeatherIcon(context).apply { set(row?.optString("condition").orEmpty(), false) }
            place(text(14f, white, "sans-serif-medium").apply { text = title }, 15, 12, 140, 21, card)
            place(text(10f, muted).apply { text = day.date.format(DateTimeFormatter.ofPattern("d MMM", locale)) }, 15, 35, 135, 17, card)
            place(icon, 13, 64, 37, 37, card)
            val high = SaverForecast.number(row?.opt("temperature"), locale)
            val low = SaverForecast.number(row?.opt("templow"), locale)
            place(text(22f, white, "sans-serif-light").apply { text = if (high == "—") high else "$high°" }, 62, 63, 52, 29, card)
            place(text(14f, muted).apply { text = if (low == "—") low else "$low°" }, 118, 70, 47, 23, card)
            val rain = SaverForecast.number(row?.opt("precipitation"), locale, 1)
            place(text(10f, accent).apply {
                text = if (rain == "—") "" else "$rain ${attrs.optString("precipitation_unit").ifEmpty { "mm" }}"
            }, 63, 100, 92, 18, card)
            card.contentDescription = listOf(title, row?.let { LuxeState.text(id, EntityState(it.optString("condition"), JSONObject())) }.orEmpty(),
                I18n.s(R.string.saver_cinema_range, high, low), if (rain == "—") "" else "$rain ${attrs.optString("precipitation_unit")}").filter(String::isNotBlank).joinToString(", ")
            card.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            for (j in 0 until card.childCount) card.getChildAt(j).importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }
}
