package io.github.chochb.hapanel

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** Colour, brightness and white channels together, sized for the landscape wall panel. */
object LuxeLightDialog {
    fun show(p: Panel, id: String) {
        if (!LuxeLight.supports(id, p.state(id))) { MoreInfo.show(p, id); return }
        MoreInfo.current?.dismiss()
        val ctx = p.act
        val dialog = Dialog(ctx).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
        val own = mutableListOf<() -> Unit>()
        val interactive = mutableListOf<View>()
        val ink = Color.WHITE; val dim = 0xFFADB3BA.toInt()
        fun text(value: String, size: Float = 13f) = TextView(ctx).apply {
            text = value; textSize = size; setTextColor(ink); includeFontPadding = false
        }
        fun run(action: () -> Unit) {
            when {
                !ctx.connected -> ctx.notify(I18n.s(R.string.luxe_offline))
                p.state(id)?.state in listOf(null, "unknown", "unavailable") -> ctx.notify(I18n.s(R.string.luxe_unavailable))
                else -> action()
            }
        }
        fun send(data: JSONObject) = run { p.callEntity("light.turn_on", id, data) }
        fun button(icon: String, title: String, action: () -> Unit) = iconButton(ctx, icon, action).apply {
            setTextColor(ink); contentDescription = title
            background = pressBg(ctx, 0xFF30383F.toInt(), 0xFF43535C.toInt())
        }
        val sheet = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dpi(16), ctx.dpi(12), ctx.dpi(16), ctx.dpi(12))
            background = roundBg(0xFF191D21.toInt(), ctx.dpf(24f))
        }
        val header = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        val title = text(Ha.friendly(p.state(id), id), 20f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        header.addView(title, LinearLayout.LayoutParams(0, WRAP, 1f))
        val power = button("mdi:power", I18n.s(R.string.luxe_light_power)) { run { p.toggle(id) } }
        interactive += power
        header.addView(power, LinearLayout.LayoutParams(ctx.dpi(48), ctx.dpi(48)))
        header.addView(button("mdi:information-outline", I18n.s(R.string.luxe_light_details)) {
            dialog.dismiss(); MoreInfo.show(p, id)
        }, LinearLayout.LayoutParams(ctx.dpi(48), ctx.dpi(48)).apply { marginStart = ctx.dpi(8) })
        header.addView(button("mdi:close", I18n.s(R.string.luxe_close)) { dialog.dismiss() },
            LinearLayout.LayoutParams(ctx.dpi(48), ctx.dpi(48)).apply { marginStart = ctx.dpi(8) })
        sheet.addView(header)
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        sheet.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(body) }, LinearLayout.LayoutParams(MATCH, 0, 1f))
        val wide = ctx.resources.displayMetrics.let { it.widthPixels / it.density >= 600 }
        val controls = LinearLayout(ctx).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val wheel = MoreInfoControls.HsWheel(ctx) { h, s -> send(JSONObject().put("hs_color", JSONArray(listOf(h, s)))) }
        wheel.contentDescription = I18n.s(R.string.luxe_light_color)
        controls.addView(wheel, LinearLayout.LayoutParams(if (wide) ctx.dpi(232) else MATCH, ctx.dpi(220)))
        interactive += wheel
        val values = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        controls.addView(values, if (wide) LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = ctx.dpi(20) }
            else LinearLayout.LayoutParams(MATCH, WRAP))
        val status = text("", 12f).apply { setTextColor(dim) }
        values.addView(status, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = ctx.dpi(10) })
        values.addView(text(I18n.s(R.string.luxe_light_brightness)))
        val brightness = Slider(ctx) { f ->
            run { if (f <= 0) p.callEntity("light.turn_off", id)
                else p.callEntity("light.turn_on", id, JSONObject().put("brightness_pct", (f * 100).roundToInt().coerceIn(1, 100))) }
        }.apply { showPercent = true; textColor = ink; trackColor = 0xFF30383F.toInt(); contentDescription = I18n.s(R.string.luxe_light_brightness) }
        interactive += brightness
        values.addView(brightness, LinearLayout.LayoutParams(MATCH, ctx.dpi(48)).apply { topMargin = ctx.dpi(6) })
        val attrs = p.state(id)!!.attrs
        val whiteMode = LuxeLight.white(attrs)
        val whiteLabel = text("")
        val white = if (whiteMode != null) HaSlider(ctx) { f -> send(LuxeLight.whitePayload(p.state(id)?.attrs ?: attrs, f)) }.apply {
            gradient = if (whiteMode == LuxeLight.White.RGBW) intArrayOf(0xFF30383F.toInt(), Color.WHITE)
                else intArrayOf(0xFFFFA757.toInt(), 0xFFFFE4CE.toInt(), 0xFFE6EBFF.toInt())
            contentDescription = I18n.s(if (whiteMode == LuxeLight.White.RGBW) R.string.luxe_light_white else R.string.luxe_light_temperature)
        } else null
        if (white != null) {
            values.addView(whiteLabel, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dpi(14) })
            values.addView(white, LinearLayout.LayoutParams(MATCH, ctx.dpi(48)).apply { topMargin = ctx.dpi(6) })
            interactive += white
        }
        body.addView(controls, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dpi(8) })
        body.addView(text(I18n.s(R.string.luxe_light_presets)), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dpi(10); bottomMargin = ctx.dpi(6) })
        val presets = LinearLayout(ctx)
        fun preset(label: Int, color: Int, payload: () -> JSONObject) {
            val cell = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = pressBg(ctx, 0xFF252D33.toInt(), 0xFF43535C.toInt())
                contentDescription = I18n.s(label)
                setOnClickListener { send(payload()) }
            }
            cell.addView(View(ctx).apply { background = roundBg(color, ctx.dpf(12f)) }, LinearLayout.LayoutParams(ctx.dpi(24), ctx.dpi(24)))
            cell.addView(text(I18n.s(label), 10f).apply { gravity = Gravity.CENTER; maxLines = 1 },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dpi(4) })
            presets.addView(cell, LinearLayout.LayoutParams(ctx.dpi(86), ctx.dpi(54)).apply { marginEnd = ctx.dpi(6) })
            interactive += cell
        }
        if (whiteMode == LuxeLight.White.TEMPERATURE || whiteMode == LuxeLight.White.RGBWW) {
            for ((label, fraction) in listOf(R.string.luxe_light_warm to 0f, R.string.luxe_light_daylight to 0.5f, R.string.luxe_light_cool to 1f))
                preset(label, LuxeLight.kelvin((2000 + 4500 * fraction).roundToInt())) { LuxeLight.whitePayload(p.state(id)?.attrs ?: attrs, fraction) }
        } else preset(R.string.luxe_light_white, Color.WHITE) {
            if (whiteMode == LuxeLight.White.RGBW) JSONObject().put("rgbw_color", JSONArray(listOf(0, 0, 0, 255)))
            else JSONObject().put("hs_color", JSONArray(listOf(0, 0)))
        }
        for ((label, hue) in listOf(R.string.luxe_light_red to 0, R.string.luxe_light_green to 120, R.string.luxe_light_blue to 240, R.string.luxe_light_purple to 280))
            preset(label, LuxeLight.hsv(hue.toDouble(), 100.0)) { JSONObject().put("hs_color", JSONArray(listOf(hue, 100))) }
        body.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(presets) }, LinearLayout.LayoutParams(MATCH, WRAP))

        p.bind(id, own) {
            val st = p.state(id); val a = st?.attrs ?: JSONObject(); val color = LuxeLight.rgb(a)
            val available = st != null && st.state !in listOf("unknown", "unavailable")
            status.text = if (available) LuxeState.text(id, st) else I18n.s(R.string.luxe_unavailable)
            interactive.forEach { it.isEnabled = available; it.alpha = if (available) 1f else 0.4f }
            power.setTextColor(if (st?.state == "on") color else dim)
            brightness.color = color; brightness.set(LuxeLight.brightness(st))
            val hsv = FloatArray(3); Color.colorToHSV(color, hsv); wheel.set(hsv[0], hsv[1] * 100)
            val f = LuxeLight.whiteFraction(a); white?.set(f)
            whiteLabel.text = if (whiteMode == LuxeLight.White.RGBW) I18n.s(R.string.luxe_light_white) + " · ${(f * 100).roundToInt()}%"
                else I18n.s(R.string.luxe_light_temperature) + if (a.optString("color_mode") == "color_temp") " · ${a.optInt("color_temp_kelvin")} K" else ""
        }
        dialog.setContentView(sheet)
        dialog.setOnDismissListener { own.forEach { it() }; own.clear(); if (MoreInfo.current === dialog) MoreInfo.current = null }
        dialog.setCanceledOnTouchOutside(true)
        MoreInfo.current = dialog
        dialog.show()
        val dm = ctx.resources.displayMetrics
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); setGravity(Gravity.CENTER)
            setLayout(minOf(ctx.dpi(880), (dm.widthPixels * 0.94f).toInt()), minOf(ctx.dpi(if (wide) 410 else 680), (dm.heightPixels * 0.92f).toInt()))
        }
    }
}
