# Native Luxe presentation (experimental)

An opt-in native Android Views presentation inspired by the room rail, artwork and artwork tiles in [ruudmens/home-assistant-dashboard](https://github.com/ruudmens/home-assistant-dashboard). Classic remains the default. No WebView, CSS interpreter or new Gradle dependency is used.

## Configuration

Install both companion changes, then open **HA Panel → Overview → Native Luxe → Edit rooms**. Use room paths from the selected dashboard. Set the dashboard path to scope the configuration; an empty path applies to matching rooms on any dashboard. Save the draft, then select Luxe. Unconfigured rooms retain Classic. Select Classic in the integration or in the device Appearance settings to revert immediately.

[Example configuration](luxe-example.json) uses placeholder entities and images. The editor provides artwork, shortcuts, ordered tile fields and JSON import/export by copying the configuration text. Configuration is stored per display, archived with its settings and sent only to apps advertising `presentation.luxe.version = 1`. The admin WebSocket command is `hapanel/config/luxe` with `device_id` and `config`. A connected device may change only its own `luxe_mode` through the existing authenticated settings endpoint.

Schema version 1 supports up to 24 rooms, 4 shortcuts and 48 tiles per room. Room keys: `image`, `image_on`, `image_night`, `light`, `shortcuts`, `tiles`, `scene`. Tile keys: `entity`, `name`, `icon`, `image`, `image_on`, `brightness`. Unknown fields, malformed entities, non-HTTP URLs and credential-bearing URLs are rejected. Images may use a HA-relative path such as `/local/luxe/room.webp` or an HTTP(S) URL. Files, scripts and protocol-relative URLs are not accepted.

Omit `tiles` to derive unique entities in dashboard order from standard cards, sections and entity lists. Standard tap/hold/double-tap actions are retained; conditional/visibility-controlled sections and cards are skipped to avoid exposing hidden controls. This mode does not reproduce arbitrary custom card layouts, templates or visibility logic. Use Classic for those views, or supply an explicit tile list. An empty tile list displays just the room artwork.

Room artwork precedence is active-light image, then night image when the light is inactive and `sun.sun` is below the horizon, then base image. Missing variants fall back to the base. Media tiles prefer entity artwork. Use optimized WebP/JPEG assets and only artwork you have permission to use. No third-party artwork or fonts are redistributed by this change; Android system fonts are used. Images are decoded in the background, shared in the existing bounded memory cache, and configured artwork has a 24 MB private HTTP disk cache with a one-hour freshness period and offline fallback. HA image credentials are limited to the same scheme, host and port.

## Interaction and voice

The room rail changes views. Tiles fill top-to-bottom in four compact rows, with additional columns scrolling horizontally. On the X2i, tiles are approximately 112 × 110 dp, about half the previous width and height; incomplete columns retain the same row heights. Labels, icons and artwork decode sizes are adapted to these smaller tiles. Sliders and media/climate buttons retain 48 dp touch targets, and long-press more-info exposes full names and details when compact labels are truncated. The horizontal strip scrolls without triggering room swipes, and native sliders own their drag gestures. At most three configured, visible Luxe rooms are kept warm; Settings and Classic pages are not prebuilt while viewing a Luxe room. Scroll positions are retained per dashboard and room while the app is running. Lights support toggle/brightness, media supports play/pause and volume when available, weather shows temperature/humidity, and climate supports target temperature adjustment and native more-info. Hold a tile for more-info. Offline/unavailable controls give an explicit message instead of implying success.

The microphone button starts the existing HA Assist pipeline; wake-word recognition remains in the same native application. Status indicates listening, processing, answering, disabled or offline; pipeline errors use the existing visible notification. French, English and German labels are included. New French/German translations were automatically generated and need native-speaker review; other app languages use English fallback for new labels.

## Power and energy tiles

Add a sensor through the existing tile editor. Sensors with `device_class: power` or `energy` automatically receive a compact numeric tile; sensors without a device class are also recognized by W/kW/MW/mW or Wh/kWh/MWh units. Power is amber and energy is turquoise. Values update with the entity state, use the selected language's number formatting, and scale electrical units for readability. Zero and negative values remain valid; unavailable or invalid readings display an em dash. Tap or hold for native more-info.

Power tiles show a six-hour trend of five-minute recorder averages. Energy tiles show 24 hours of hourly changes from Home Assistant's reset-aware statistics, so a daily meter resetting at midnight does not create a negative spike. History refreshes every five minutes while attached, uses the shared cache, and stops refreshing when the room is detached. Sensors without recorder statistics still show their live reading with a “No history” caption.

The large number is always the sensor's current reading. For today's solar production, choose a measured daily energy sensor; a lifetime meter is not converted into a daily total. Label grid import separately from household consumption, which may also include solar or battery power. No new configuration fields or integration update are needed.

The native detail view shows recorded counter readings when averages are unavailable; a daily counter's midnight reset is visible there. This differs from the tile's hourly energy-change bars.

## Colour light tiles

Lights advertising RGBWW, RGBW, RGB, HS or XY colour capabilities use a slim, read-only brightness strip at the right edge instead of the large tile slider. While on, their artwork has an overlay in the current light colour, including tunable-white temperature and white-channel mixtures. Off/unavailable lights have no colour overlay. A tap retains the configured action (toggle by default); a long press opens native colour controls. Explicit dashboard hold actions are still respected.

The landscape control panel shows a colour wheel, brightness slider, supported white controls and built-in colour/white presets together. The temperature range comes from the entity. RGBWW-only lights use their cold/warm white channels; RGBW lights expose a white-channel level that preserves the RGB channels. Brightness can be set to zero to turn off. The information button opens the existing more-info panel for additional details/effects. These controls use the same Home Assistant connection; no WebView, schema change or integration update is required. New labels are included in English, French and German; French/German translations are automatic and need native-speaker review.

## Validation and rollout

Run Android `./gradlew testDebugUnitTest assembleDebug`. On the integration, run `python -m pytest -q` and `node --test tests/frontend-i18n.test.mjs`. Pure presentation tests run without Home Assistant; tests requiring the Home Assistant package are skipped when it is absent.

Keep a known-good APK and integration backup before an on-device trial. Validate artwork, all room paths, dimmer/scroll gesture ownership, native more-info, Classic rollback, reconnect and microphone behavior on the target hardware. Build success does not verify acoustic wake-word/STT accuracy. A 24-hour trial and repeated live voice tests are required before treating Luxe as a permanent default.

## X2i trial results (5 December 2026)

Local builds based on Android app 2.34 and integration 1.3.0 were deployed to an Android 11 Shelly Wall Display X2i at 1440 × 720. The three configured rooms were inspected on the physical display. Dimming, zero-to-off, tile scrolling without room navigation, long-press more-info, French/English settings, HA reconnect and Classic → Luxe switching were checked.

Over 30 room changes, click-handler-to-first-draw latency was median 68 ms, 95th percentile 227 ms and maximum 260 ms. Before the bounded Luxe preload policy, the same sample was median 121 ms, p95 294 ms and maximum 464 ms. This measures navigation only, not physical touch latency, steady scrolling FPS or Home Assistant service completion.

Validation: 137 Android unit tests passed; integration Python tests reported 47 passed / 8 skipped (HA-dependent modules are unavailable in the lightweight environment); frontend tests reported 12 passed. Android reported active, unsilenced microphone capture. Acoustic wake-word reliability, repeated French spoken answers and a 24-hour soak remain acceptance work, so this presentation stays experimental and Classic remains the default for new installations.

## Solar scenes and independent light layers

A room can optionally define `scene`, with exactly four `images`: `morning`, `noon`, `evening`, and `night`. Selection follows Home Assistant's `sun.sun`: below −6° is night; −6° to below 8° uses morning while rising or evening while setting; 8° and above uses noon. This follows local sunrise, sunset and civil twilight without fixed clock times. If sun data becomes unavailable, the view retains its last phase (initially noon). A valid horizon state without elevation falls back to day/night.

Set `layout` to `panorama` for a wide room image followed by horizontally scrolling tiles, or `fit` to keep the standard artwork width. `aspect_ratio` defaults to 16/9 and must match the full image canvas. Scene images are fitted without cropping. Up to 12 transparent `overlays` can follow individual light or switch entities: each has `entity` and `image`, plus optional `brightness` (default true). An on light uses its brightness/255 as opacity; an on switch is fully visible. Off, unavailable and unknown sources are hidden. Layer strength and glow are authored into the transparent asset.

All assets must align to the same canvas. For tightly cropped layers, use normalized `x`, `y`, `width`, `height` coordinates relative to that canvas; omit them for a full-canvas overlay. These coordinates are retained by the visual editor and editable through JSON. Layers are composited in list order, after the background and before the room labels. No extra polling, browser rendering or image dependency is added.

Update the Android app first: scene configuration requires `presentation.luxe.scene = 1`. The integration strips scenes when serving an older client, so retain ordinary `image`/`image_night` fields for rollback. Scene editing labels are available in French and English; the new French translations were generated automatically, with English fallback for the other translation catalogs. Private room photographs and entity mappings belong in the owner's Home Assistant `/config/www` and per-display settings, not in a public repository.

### Image controls and a fixed tile column

With `presentation.luxe.scene_controls = 1`, `scene.layout = "sidebar"` fits the whole photo and its overlays beside one fixed 132 dp tile column. Four rows fit on the X2i; additional tiles scroll vertically in that column. The clock, room title and Assist status sit outside the photo. Controls already placed on the image are excluded from this sidebar, and the old shortcut row is omitted. Other scene layouts keep their existing behavior.

`scene.hotspots` accepts up to 12 unique light, switch or input_boolean controls: `entity`, normalized `x`/`y` centers (0–1), and optional `name`/`icon`. A 32 dp icon sits inside a 48 dp touch target. Tap toggles the entity, long press opens its native controls, and live on/off/unavailable state determines the icon color. Offline and unavailable controls report an explicit message and send no action. These entities are subscribed even without an image overlay or tile. Coordinates use the same fitted image rectangle as all light layers.

The editor exposes positions as percentages. Temperature and humidity sensor tiles use localized readings rounded to one decimal, with unavailable/nonfinite readings shown as a dash. When an older app reconnects, the integration drops unsupported image controls, downgrades the sidebar to panorama, and restores missing controls to an explicit tile list. French labels were translated automatically; other catalogs use English fallback for these new labels.

### Glass scene buttons

With `presentation.luxe.scene_buttons = 1`, `scene.buttons` accepts up to four unique `scene`, `script` or `input_boolean` entities, each with optional `name` and `icon`. The editor supports adding, labeling, reordering and removing these controls. They appear as compact translucent pills at the bottom of the fitted image, above all glow layers, with 48 dp touch targets and horizontal scrolling when space is limited. Native gradients and ripple feedback avoid live blur and extra bitmap work.

Scenes and scripts activate with `turn_on`; boolean helpers toggle their existing automations. Only helpers show an on/off selection state; scene timestamps do not imply a preset remains active. A never-activated scene with an `unknown` timestamp can still run. Missing/unavailable entities and offline connections report an error without sending an action. Button entities are subscribed and excluded from duplicate sidebar tiles. Older clients receive ordinary tiles in place of unsupported buttons when the room has an explicit tile list. New French editor labels were translated automatically.
