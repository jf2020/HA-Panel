package io.github.chochb.hapanel

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import org.json.JSONObject

/** Native room presentation inspired by ruudmens/home-assistant-dashboard (MIT).
 * Uses density-independent dimensions, bounded image decoding, and HA Panel's existing controls/actions.
 */
class LuxePage(private val p: Panel, private val view: JSONObject, private val room: JSONObject) : LinearLayout(p.act) {
    private companion object { const val TILE_ROWS = 4 }
    private val act = p.act
    private val path = view.optString("path")
    private val scrollKey = act.dashboardId() + "/" + path
    private val ink = Color.WHITE
    private val dim = 0xFFADB3BA.toInt()
    private val accent = 0xFF53DDD3.toInt()
    private val surface = 0xFF191D21.toInt()
    private val row = LinearLayout(context)
    private val scroller = HorizontalScrollView(context)
    private val scene = room.optJSONObject("scene")
    private val sidebar = scene?.optString("layout") == "sidebar"
    private var tileRail: ScrollView? = null
    private val hero = surface()
    private val heroImage = image(hero)
    private val tileColumns = mutableListOf<LinearLayout>()
    private val refreshers = mutableListOf<() -> Unit>()
    private val mic = luxeButton("mdi:microphone") { act.startLuxeVoice() }
    private val health = label("", 12f, dim)
    private val pulse = object : Runnable {
        override fun run() {
            refreshers.forEach { it() }
            postDelayed(this, 1000)
        }
    }

    init {
        orientation = HORIZONTAL
        setBackgroundColor(0xFF0D1013.toInt())
        setPadding(context.dpi(8), context.dpi(8), context.dpi(8), context.dpi(8))
        addView(rail(), LayoutParams(context.dpi(56), MATCH).apply { marginEnd = context.dpi(8) })
        scroller.apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(row, FrameLayout.LayoutParams(WRAP, MATCH))
            setOnScrollChangeListener { _, x, _, _, _ -> Luxe.scroll[scrollKey] = x }
        }
        if (sidebar) {
            scroller.removeView(row)
            addView(row, LayoutParams(0, MATCH, 1f))
        } else addView(scroller, LayoutParams(0, MATCH, 1f))
        row.addView(hero, LayoutParams(context.dpi(400), MATCH))
        buildHero()
        val tiles = LuxeConfig.tiles(view, room)
        if (sidebar) {
            val col = LinearLayout(context).apply { orientation = VERTICAL }
            LuxeScene.sidebarTiles(tiles, scene!!).forEachIndexed { i, cfg ->
                col.addView(tile(cfg), LayoutParams(MATCH, context.dpi(110)).apply { if (i > 0) topMargin = context.dpi(8) })
            }
            tileColumns += col
            tileRail = ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                addView(col, FrameLayout.LayoutParams(MATCH, WRAP))
            }.also { row.addView(it, LayoutParams(context.dpi(132), MATCH).apply { marginStart = context.dpi(8) }) }
        } else tiles.chunked(TILE_ROWS).forEach { group ->
            val col = LinearLayout(context).apply { orientation = VERTICAL }
            for (i in 0 until TILE_ROWS) col.addView(group.getOrNull(i)?.let(::tile) ?: View(context),
                LayoutParams(MATCH, 0, 1f).apply { if (i > 0) topMargin = context.dpi(8) })
            row.addView(col, LayoutParams(context.dpi(112), MATCH).apply { marginStart = context.dpi(8) })
            tileColumns += col
        }
        if (!sidebar) post { scroller.scrollTo(Luxe.scroll[scrollKey] ?: 0, 0) }
        refreshers += {
            health.text = if (!act.connected) I18n.s(R.string.luxe_offline) else when (Voice.state) {
                Voice.State.STREAM -> I18n.s(R.string.voice_listening)
                Voice.State.WAIT -> I18n.s(if (act.luxeAnswering) R.string.luxe_answering else R.string.luxe_processing)
                Voice.State.OFF -> I18n.s(R.string.luxe_voice_disabled)
                else -> I18n.s(R.string.luxe_voice_ready)
            }
            mic.alpha = if (Voice.state == Voice.State.OFF) 0.5f else 1f
            mic.setTextColor(if (Voice.state in setOf(Voice.State.STREAM, Voice.State.WAIT)) accent else ink)
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); removeCallbacks(pulse); pulse.run() }
    override fun onDetachedFromWindow() { removeCallbacks(pulse); super.onDetachedFromWindow() }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val innerH = (h - paddingTop - paddingBottom).coerceAtLeast(context.dpi(240))
        val available = (w - context.dpi(80)).coerceAtLeast(context.dpi(200))
        val heroW = if (sidebar) (available - context.dpi(140)).coerceAtLeast(context.dpi(60))
            else if (scene?.optString("layout") == "panorama") minOf((innerH * scene.optDouble("aspect_ratio", 16.0 / 9)).toInt(), available)
            else minOf((innerH * 0.88f).toInt(), available)
        hero.layoutParams = hero.layoutParams.apply { width = heroW }
        // Four compact rows; keep enough width for two 48dp controls and their gap/padding.
        val tileW = ((innerH - context.dpi(8) * (TILE_ROWS - 1)) / TILE_ROWS)
            .coerceIn(context.dpi(112), context.dpi(160))
        if (sidebar) {
            tileRail?.layoutParams = tileRail?.layoutParams?.apply { width = context.dpi(132) }
            tileColumns.forEach { col -> for (i in 0 until col.childCount) col.getChildAt(i).let { tile ->
                tile.layoutParams = tile.layoutParams.apply { height = ((innerH - context.dpi(24)) / TILE_ROWS).coerceAtLeast(context.dpi(96)) }
            } }
        } else tileColumns.forEach { it.layoutParams = it.layoutParams.apply { width = tileW } }
    }

    private fun luxeButton(icon: String, action: () -> Unit) = iconButton(context, icon, action).apply {
        setTextColor(ink)
        background = pressBg(context, 0xE61A2025.toInt(), 0xFF35484D.toInt())
    }

    private fun label(value: String, size: Float, color: Int = ink) = TextView(context).apply {
        text = value; textSize = size; setTextColor(color)
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        includeFontPadding = false; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
    }

    private fun surface(radius: Float = 18f) = FrameLayout(context).apply {
        background = roundBg(surface, context.dpf(radius))
        clipToOutline = true
        foreground = RippleDrawable(ColorStateList.valueOf(0x28FFFFFF), null, roundBg(Color.WHITE, context.dpf(radius)))
    }

    private fun image(host: FrameLayout) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        host.addView(this, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun shade(host: FrameLayout, strong: Boolean = false, readable: Boolean = false) {
        host.addView(View(context).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(if (strong) 0xB30B1014.toInt() else 0xEE101419.toInt(), if (readable) 0x99101419.toInt() else 0x15101419, 0xBF101419.toInt()))
        }, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun rail(): LinearLayout {
        val rail = LinearLayout(context).apply { orientation = VERTICAL }
        val items = LinearLayout(context).apply { orientation = VERTICAL }
        val views = act.dashboardConfig()?.optJSONArray("views")
        for (i in 0 until (views?.length() ?: 0)) {
            val v = views!!.optJSONObject(i) ?: continue
            if (v.optBoolean("subview") || !act.viewVisible(v)) continue
            val title = v.optString("title").ifEmpty { v.optString("path") }
            val button = LinearLayout(context).apply {
                orientation = VERTICAL; gravity = Gravity.CENTER
                background = pressBg(context, if (v.optString("path") == path) 0xFF222B30.toInt() else Color.TRANSPARENT, 0xFF303A40.toInt())
                contentDescription = title; isClickable = true
                setOnClickListener {
                    val start = android.os.SystemClock.uptimeMillis()
                    act.showView(i)
                    Perf.firstDraw(act.window.decorView, "luxe-nav view=$i", start)
                }
            }
            button.addView(IconView(context, 26, false).apply { set(v.optString("icon").ifEmpty { "mdi:home-outline" }, if (v.optString("path") == path) accent else dim) }, LayoutParams(context.dpi(30), context.dpi(30)))
            button.addView(label(title, 10f, if (v.optString("path") == path) accent else dim).apply { maxLines = 1; gravity = Gravity.CENTER }, LayoutParams(MATCH, WRAP))
            items.addView(button, LayoutParams(MATCH, context.dpi(58)).apply { bottomMargin = context.dpi(6) })
        }
        rail.addView(ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(items) }, LayoutParams(MATCH, 0, 1f))
        mic.contentDescription = I18n.s(R.string.luxe_talk)
        rail.addView(mic, LayoutParams(MATCH, context.dpi(48)).apply { bottomMargin = context.dpi(8) })
        rail.addView(luxeButton("mdi:cog-outline") { act.showView(SETTINGS_INDEX) }.apply {
            contentDescription = I18n.s(R.string.luxe_settings)
        }, LayoutParams(MATCH, context.dpi(48)))
        return rail
    }

    private fun buildHero() {
        if (sidebar) { buildSceneHero(); return }
        room.optJSONObject("scene")?.let { heroImage.visibility = GONE; hero.addView(LuxeSceneView(p, it), FrameLayout.LayoutParams(MATCH, MATCH)) }
        shade(hero, true)
        val top = LinearLayout(context).apply { orientation = VERTICAL; setPadding(context.dpi(22), context.dpi(20), context.dpi(22), 0) }
        top.addView(TextClock(context).apply {
            format12Hour = if (I18n.timeFormat == "24") "HH:mm" else "h:mm"
            format24Hour = if (I18n.timeFormat == "12") "h:mm a" else "HH:mm"
            if (I18n.timeZoneMode == "server") timeZone = I18n.serverTimeZone
            textSize = 46f; setTextColor(ink); includeFontPadding = false
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        })
        top.addView(TextClock(context).apply {
            val pattern = android.text.format.DateFormat.getBestDateTimePattern(I18n.locale, "EEEEdMMMM")
            format12Hour = pattern; format24Hour = pattern
            if (I18n.timeZoneMode == "server") timeZone = I18n.serverTimeZone
            textSize = 13f; setTextColor(dim)
        }, LayoutParams(MATCH, WRAP).apply { topMargin = context.dpi(4) })
        top.addView(label(view.optString("title"), 20f), LayoutParams(MATCH, WRAP).apply { topMargin = context.dpi(14) })
        hero.addView(top, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
        val bottom = LinearLayout(context).apply { orientation = VERTICAL; setPadding(context.dpi(16), 0, context.dpi(16), context.dpi(14)) }
        bottom.addView(health, LayoutParams(MATCH, WRAP).apply { bottomMargin = context.dpi(10) })
        val actions = LinearLayout(context)
        LuxeConfig.strings(room.optJSONArray("shortcuts")).forEach { id ->
            val b = luxeButton(Ha.icon(id, p.state(id))) { if (Ha.canToggle(id, p.state(id))) operate(id) { p.toggle(id) } else MoreInfo.show(p, id) }
            b.setOnLongClickListener { MoreInfo.show(p, id); true }
            p.bind(id) { b.contentDescription = Ha.friendly(p.state(id), id); b.setTextColor(if (Ha.isActive(p.state(id))) accent else ink) }
            actions.addView(b, LayoutParams(0, context.dpi(48), 1f).apply { marginEnd = context.dpi(8) })
        }
        bottom.addView(actions)
        hero.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        val light = room.optString("light")
        fun update() {
            if (room.has("scene")) return
            val url = LuxeConfig.artwork(room, light.isNotEmpty() && Ha.isActive(p.state(light)), p.state("sun.sun")?.state == "below_horizon")
            Images.load(url, heroImage, context.dpi(500))
        }
        p.bind(light.ifEmpty { null }) { update() }
        p.bind("sun.sun") { update() }
        listOf("image", "image_on", "image_night").map { room.optString(it) }.filter { it.isNotEmpty() }.forEach { Images.prefetch(it, context.dpi(500)) }
    }

    /** Keep labels outside the photo so every light position remains visible and tappable. */
    private fun buildSceneHero() {
        heroImage.visibility = GONE
        hero.addView(LuxeSceneView(p, scene!!), FrameLayout.LayoutParams(MATCH, MATCH).apply {
            topMargin = context.dpi(32); bottomMargin = context.dpi(20)
        })
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dpi(10), 0, context.dpi(10), 0)
        }
        header.addView(TextClock(context).apply {
            format12Hour = if (I18n.timeFormat == "24") "HH:mm" else "h:mm"
            format24Hour = if (I18n.timeFormat == "12") "h:mm a" else "HH:mm"
            if (I18n.timeZoneMode == "server") timeZone = I18n.serverTimeZone
            textSize = 20f; setTextColor(ink); includeFontPadding = false
        }, LayoutParams(WRAP, WRAP))
        header.addView(TextClock(context).apply {
            val pattern = android.text.format.DateFormat.getBestDateTimePattern(I18n.locale, "EEEdMMM")
            format12Hour = pattern; format24Hour = pattern
            if (I18n.timeZoneMode == "server") timeZone = I18n.serverTimeZone
            textSize = 11f; setTextColor(dim); maxLines = 1
        }, LayoutParams(0, WRAP, 1f).apply { marginStart = context.dpi(12) })
        header.addView(label(view.optString("title"), 16f).apply { maxLines = 1 }, LayoutParams(WRAP, WRAP))
        hero.addView(header, FrameLayout.LayoutParams(MATCH, context.dpi(32), Gravity.TOP))
        health.textSize = 10f; health.maxLines = 1
        health.setPadding(context.dpi(10), 0, context.dpi(10), 0); health.gravity = Gravity.CENTER_VERTICAL
        hero.addView(health, FrameLayout.LayoutParams(MATCH, context.dpi(20), Gravity.BOTTOM))
    }

    private fun operate(id: String, action: () -> Unit) {
        if (!act.connected) { act.notify(I18n.s(R.string.luxe_offline)); return }
        if (p.state(id)?.state in listOf(null, "unknown", "unavailable")) { act.notify(I18n.s(R.string.luxe_unavailable)); return }
        action()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun slider(id: String, own: MutableList<() -> Unit>, value: (EntityState?) -> Float, commit: (Float) -> Unit): Slider = Slider(context) { f -> operate(id) { commit(f) } }.apply {
        color = accent; trackColor = 0xFF30383F.toInt(); textColor = ink; showPercent = true; contentDescription = Ha.friendly(p.state(id), id)
        setOnTouchListener { v, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) v.parent.requestDisallowInterceptTouchEvent(true); false }
        p.bind(id, own) { set(value(p.state(id))) }
    }

    private fun tile(cfg: JSONObject): View {
        val id = cfg.getString("entity")
        val domain = Ha.domain(id)
        val card = surface(12f)
        val art = image(card)
        shade(card, readable = domain == "media_player")
        val colorOverlay = View(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; visibility = GONE }
        card.addView(colorOverlay, FrameLayout.LayoutParams(MATCH, MATCH))
        val content = LinearLayout(context).apply { orientation = VERTICAL; setPadding(context.dpi(6), context.dpi(6), context.dpi(6), context.dpi(4)) }
        card.addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
        val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        val icon = IconView(context, 18, false)
        head.addView(icon, LayoutParams(context.dpi(20), context.dpi(24)).apply { marginEnd = context.dpi(4) })
        val texts = LinearLayout(context).apply { orientation = VERTICAL }
        val name = label("", 12f).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            if (domain in setOf("weather", "media_player", "climate")) maxLines = 1
        }
        val state = label("", 9.5f, dim).apply { maxLines = 1 }
        texts.addView(name); texts.addView(state, LayoutParams(MATCH, WRAP).apply { topMargin = context.dpi(2) })
        head.addView(texts, LayoutParams(0, WRAP, 1f)); content.addView(head)
        val detail = label("", when (domain) { "weather" -> 26f; "media_player" -> 10f; else -> 20f }).apply {
            gravity = Gravity.CENTER_VERTICAL; maxLines = 1
        }
        content.addView(detail, LayoutParams(MATCH, 0, 1f))
        val foot = LinearLayout(context).apply { orientation = VERTICAL }
        content.addView(foot, LayoutParams(MATCH, WRAP))
        val brightnessIndicator = LuxeBrightnessIndicator(context).apply { visibility = GONE }
        card.addView(brightnessIndicator, FrameLayout.LayoutParams(context.dpi(4), context.dpi(48), Gravity.END or Gravity.BOTTOM).apply {
            marginEnd = context.dpi(7); bottomMargin = context.dpi(8)
        })
        var controlsKey = ""
        var overlayKey: Pair<Int, Int>? = null
        val controlBindings = mutableListOf<() -> Unit>()
        fun update() {
            val st = p.state(id)
            val a = st?.attrs ?: JSONObject()
            val colorLight = LuxeLight.supports(id, st)
            val lightColor = LuxeLight.rgb(a)
            val brightness = LuxeLight.brightness(st)
            val lightOn = colorLight && st?.state == "on"
            colorOverlay.visibility = if (lightOn) VISIBLE else GONE
            if (lightOn) {
                val opacity = (45 + brightness * 60).toInt()
                val key = lightColor to opacity
                if (key != overlayKey) {
                    overlayKey = key
                    colorOverlay.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf((lightColor and 0xFFFFFF) or (20 shl 24), (lightColor and 0xFFFFFF) or (opacity shl 24)))
                }
            }
            brightnessIndicator.visibility = if (colorLight && cfg.optBoolean("brightness", true)) VISIBLE else GONE
            brightnessIndicator.set(brightness, lightColor)
            content.setPadding(context.dpi(6), context.dpi(6), context.dpi(if (colorLight) 16 else 6), context.dpi(4))
            val energy = LuxeEnergy.kind(id, st)
            val environmental = domain == "sensor" && a.optString("device_class") in setOf("temperature", "humidity")
            val reading = energy?.let { LuxeEnergy.reading(it, st, I18n.locale) }
            val energyColor = if (energy == LuxeEnergy.Kind.POWER) 0xFFFFC566.toInt() else accent
            val unavailable = st == null || st.state in setOf("unavailable", "unknown") || (energy != null && reading == null)
            name.text = cfg.optString("name").ifEmpty { Ha.friendly(st, id) }
            name.maxLines = if (energy != null || domain in setOf("weather", "media_player", "climate")) 1 else 2
            state.text = when {
                unavailable -> I18n.s(R.string.luxe_unavailable)
                environmental -> ""
                energy != null -> I18n.s(if (energy == LuxeEnergy.Kind.POWER) R.string.luxe_power else R.string.luxe_energy)
                lightOn -> LuxeState.text(id, st) + " · ${kotlin.math.round(brightness * 100).toInt()}%"
                else -> LuxeState.text(id, st)
            }
            icon.set(cfg.optString("icon").ifEmpty { Ha.icon(id, st) }, if (energy != null) energyColor else if (lightOn) lightColor else if (Ha.isActive(st)) accent else ink)
            card.contentDescription = "${name.text}, ${if (environmental) LuxeReading.environment(st, I18n.locale) else reading?.text ?: state.text}"
            val url = (if (Ha.isActive(st)) cfg.optString("image_on") else "").ifEmpty {
                if (domain == "media_player") a.optString("entity_picture").ifEmpty { cfg.optString("image") } else cfg.optString("image")
            }
            Images.load(url, art, context.dpi(160))
            detail.text = when {
                unavailable -> "—"
                energy != null -> android.text.SpannableString(reading!!.text).apply {
                    if (reading.unit.isNotEmpty()) setSpan(android.text.style.RelativeSizeSpan(0.5f),
                        reading.value.length + 1, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                domain == "weather" -> number(a, "temperature", "°")
                domain == "climate" -> number(a, "temperature", "°")
                domain == "media_player" -> a.optString("media_title").ifEmpty { "" }
                environmental -> LuxeReading.environment(st, I18n.locale)
                domain in setOf("sensor", "number", "input_number") -> "${st?.state} ${a.optString("unit_of_measurement")}"
                else -> ""
            }
            detail.setTextColor(if (energy != null) energyColor else ink)
            detail.textSize = if (environmental) 30f else if (energy != null) (if ((reading?.value?.length ?: 0) > 6) 21f else 26f)
                else when (domain) { "weather" -> 26f; "media_player" -> 10f; else -> 20f }
            val modes = LuxeConfig.strings(a.optJSONArray("supported_color_modes"))
            val dimmable = domain == "light" && (a.has("brightness") || modes.any { it !in setOf("onoff", "unknown") }) && cfg.optBoolean("brightness", true)
            val key = "$domain:$energy:$dimmable:$colorLight:${a.optInt("supported_features")}:${a.optDouble("min_temp", 7.0)}:${a.optDouble("max_temp", 35.0)}"
            if (key != controlsKey) {
                controlsKey = key; controlBindings.forEach { it() }; controlBindings.clear(); foot.removeAllViews()
                if (energy != null) {
                    val caption = label(I18n.s(R.string.history_loading), 8.5f, dim).apply { maxLines = 1 }
                    foot.addView(LuxeEnergyGraph(p, id, energy, energyColor) { available ->
                        caption.text = I18n.s(if (!available) R.string.luxe_no_history else
                            if (energy == LuxeEnergy.Kind.POWER) R.string.luxe_power_history else R.string.luxe_energy_history)
                    }, LayoutParams(MATCH, context.dpi(18)))
                    foot.addView(caption, LayoutParams(MATCH, context.dpi(12)))
                }
                if (dimmable && !colorLight) foot.addView(slider(id, controlBindings, { s -> if (s?.state == "on") (s.attrs.optInt("brightness", 255) / 255f) else 0f }) { f ->
                    if (f <= 0) p.callEntity("light.turn_off", id)
                    else p.callEntity("light.turn_on", id, JSONObject().put("brightness_pct", (f * 100).toInt()))
                }, LayoutParams(MATCH, context.dpi(48)))
                if (domain == "media_player") {
                    val buttons = LinearLayout(context)
                    val play = luxeButton("mdi:play-pause") { operate(id) { p.callEntity("media_player.media_play_pause", id) } }
                    play.contentDescription = I18n.s(R.string.luxe_play_pause)
                    play.isEnabled = a.optInt("supported_features") and (1 or 16384) != 0
                    buttons.addView(play, LayoutParams(context.dpi(48), context.dpi(48)))
                    if (a.optInt("supported_features") and 4 != 0) buttons.addView(slider(id, controlBindings, { it?.attrs?.optDouble("volume_level", 0.0)?.toFloat() ?: 0f }) { f ->
                        p.callEntity("media_player.volume_set", id, JSONObject().put("volume_level", f))
                    }, LayoutParams(0, context.dpi(48), 1f).apply { marginStart = context.dpi(4) })
                    foot.addView(buttons)
                }
                if (domain == "weather") foot.addView(label("", 10f, dim).apply { maxLines = 1 })
                if (domain == "climate" && a.optInt("supported_features") and 1 != 0) {
                    val buttons = LinearLayout(context)
                    for (direction in listOf(-1, 1)) {
                        val button = luxeButton(if (direction < 0) "mdi:minus" else "mdi:plus") {
                            operate(id) {
                                val current = p.state(id)?.attrs ?: JSONObject()
                                val target = current.optDouble("temperature", Double.NaN)
                                val step = current.optDouble("target_temp_step", 0.5).takeIf { it > 0 } ?: 0.5
                                if (target.isFinite()) p.callEntity("climate.set_temperature", id, JSONObject().put("temperature",
                                    (target + direction * step).coerceIn(current.optDouble("min_temp", 7.0), current.optDouble("max_temp", 35.0))))
                            }
                        }
                        button.contentDescription = I18n.s(if (direction < 0) R.string.luxe_cooler else R.string.luxe_warmer)
                        buttons.addView(button, LayoutParams(0, context.dpi(48), 1f).apply { if (direction < 0) marginEnd = context.dpi(2) })
                    }
                    foot.addView(buttons)
                }
            }
            if (domain == "weather") (foot.getChildAt(0) as? TextView)?.text = I18n.s(R.string.luxe_humidity, number(a, "humidity", " %"))
            foot.alpha = if (unavailable) 0.4f else 1f
        }
        p.bind(id) { update() }
        val fallback = if (domain in setOf("light", "switch", "input_boolean")) "toggle" else "more-info"
        attachActions(card, p, cfg, id, fallback, canRun = { action, default ->
            val needsConnection = p.actionOf(action, default) in setOf("toggle", "call-service", "perform-action")
            if (!needsConnection) true else {
                var allowed = false
                operate(id) { allowed = true }
                allowed
            }
        }, onHold = { LuxeLightDialog.show(p, id) })
        listOf("image", "image_on").map { cfg.optString(it) }.filter { it.isNotEmpty() }.forEach { Images.prefetch(it, context.dpi(160)) }
        return card
    }

    private fun number(a: JSONObject, key: String, unit: String): String {
        val n = a.optDouble(key, Double.NaN)
        return if (n.isFinite()) java.text.NumberFormat.getNumberInstance(I18n.locale).apply { maximumFractionDigits = 1 }.format(n) + unit else "—"
    }
}
