package io.github.chochb.hapanel

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/** Translucent native pill: no live blur, bitmap copies or scene-state inference. */
class LuxeSceneButton(private val p: Panel, private val config: JSONObject) : FrameLayout(p.act) {
    private val id = config.getString("entity")
    private val helper = id.startsWith("input_boolean.")
    private val icon = IconView(context, 16, false)
    private val label = TextView(context).apply {
        textSize = 13f; setTextColor(Color.WHITE); includeFontPadding = false
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
    }
    private val pill = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        setPadding(context.dpi(12), 0, context.dpi(12), 0)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(icon, LinearLayout.LayoutParams(context.dpi(18), context.dpi(18)).apply { rightMargin = context.dpi(7) })
        addView(label, LinearLayout.LayoutParams(WRAP, WRAP))
    }
    init {
        isClickable = true; isFocusable = true
        addView(pill, LayoutParams(MATCH, context.dpi(36), Gravity.CENTER))
        val mask = GradientDrawable().apply { cornerRadius = context.dpf(18f); setColor(Color.WHITE) }
        pill.foreground = RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), null, mask)
        pill.isDuplicateParentStateEnabled = true
        setOnClickListener {
            when {
                !p.act.connected -> p.act.notify(I18n.s(R.string.luxe_offline))
                !LuxeScene.buttonAvailable(id, p.state(id)) -> p.act.notify(I18n.s(R.string.luxe_unavailable))
                else -> p.callEntity(LuxeScene.buttonService(id), id)
            }
        }
        p.bind(id) {
            val state = p.state(id)
            val available = LuxeScene.buttonAvailable(id, state)
            isSelected = helper && state?.state == "on"
            label.text = config.optString("name").ifEmpty { Ha.friendly(state, id) }
            icon.set(config.optString("icon").ifEmpty { "mdi:palette-outline" }, if (isSelected) 0xFF8AF4DE.toInt() else Color.WHITE)
            pill.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                if (isSelected) intArrayOf(0xB53D8278.toInt(), 0xE01A423E.toInt()) else intArrayOf(0x854E5C63.toInt(), 0xCC19252C.toInt())).apply {
                cornerRadius = context.dpf(18f)
                setStroke(context.dpi(1), if (isSelected) 0xBB9DF6DF.toInt() else 0x80FFFFFF.toInt())
            }
            alpha = if (available) 1f else .5f
            contentDescription = label.text.toString() + when {
                !available -> ", " + I18n.s(R.string.luxe_unavailable)
                helper -> ", " + LuxeState.text(id, state)
                else -> ""
            }
            tooltipText = contentDescription
        }
    }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Button"
        info.isCheckable = helper
        info.isChecked = isSelected
    }
}
