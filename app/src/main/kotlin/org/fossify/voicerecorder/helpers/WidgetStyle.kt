package org.fossify.voicerecorder.helpers

import android.content.Context
import org.json.JSONObject

/** One shared style plus optional snapshots for individual home screen placements. */
data class WidgetStyle @JvmOverloads constructor(
    val start: String = "Rec",
    val stop: String = "Stop",
    val pause: String = "Pause",
    val resume: String = "Resume",
    val mark: String = "Mark",
    val surface: Int = 0xff223044.toInt(),
    val accent: Int = 0xff82e7d3.toInt(),
    val active: Int = 0xffff897d.toInt(),
    val radius: Int = 2,
    val height: Int = 1,
    val opacity: Int = 96,
    val font: Int = 13,
    val profileColor: Boolean = true,
    val iconsOnly: Boolean = false,
    val showName: Boolean = true,
    val pausedColor: Int = 0xffffd083.toInt(),
    val textColorMode: Int = 0,
    val textColor: Int = 0xffffffff.toInt(),
    val borderWidth: Int = 0,
    val borderColorMode: Int = 0,
    val borderColor: Int = 0xff82e7d3.toInt(),
    val containerOpacity: Int = 0,
    val containerColor: Int = 0xff0d1724.toInt(),
    val gap: Int = 2,
    val fontWeight: Int = 1,
    val allCaps: Boolean = false,
    val showIcon: Boolean = true,
    val showChevron: Boolean = true,
    val iconSet: Int = 0,
    val meterStyle: Int = 0,
    val buttonStyle: Int = 0,
    val videoStart: String = "Vid",
    val videoStop: String = "Stop",
    val videoAccent: Int = 0xff9a8cff.toInt(),
    val customSlots: String = DEFAULT_CUSTOM_SLOTS,
    val showElapsed: Boolean = true,
    val showLevel: Boolean = true,
    val showPause: Boolean = true,
    val showMark: Boolean = true,
    val showArrows: Boolean = true,
    val stopHint: Boolean = false,
    val containerPadding: Int = 4,
    val presetName: String = "",
    val customSwitchAudioOnly: Boolean = false,
    val customDockAction: Int = 0
) {
    fun encode() = JSONObject().apply {
        put("start", start); put("stop", stop); put("pause", pause); put("resume", resume); put("mark", mark)
        put("surface", surface); put("accent", accent); put("active", active)
        put("radius", radius); put("height", height); put("opacity", opacity); put("font", font)
        put("profileColor", profileColor); put("iconsOnly", iconsOnly); put("showName", showName)
        put("pausedColor", pausedColor); put("textColorMode", textColorMode); put("textColor", textColor)
        put("borderWidth", borderWidth); put("borderColorMode", borderColorMode); put("borderColor", borderColor)
        put("containerOpacity", containerOpacity); put("containerColor", containerColor); put("gap", gap)
        put("fontWeight", fontWeight); put("allCaps", allCaps); put("showIcon", showIcon)
        put("showChevron", showChevron); put("iconSet", iconSet); put("meterStyle", meterStyle)
        put("buttonStyle", buttonStyle); put("videoStart", videoStart); put("videoStop", videoStop)
        put("videoAccent", videoAccent); put("customSlots", customSlots)
        put("showElapsed", showElapsed); put("showLevel", showLevel)
        put("showPause", showPause); put("showMark", showMark); put("showArrows", showArrows)
        put("stopHint", stopHint); put("containerPadding", containerPadding); put("presetName", presetName)
        put("customSwitchAudioOnly", customSwitchAudioOnly); put("customDockAction", customDockAction)
    }.toString()

    fun parsedSlots(): List<String> = customSlots.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(5)

    fun startIcon(): String = when (iconSet) {
        1 -> "⏺"
        2 -> "▶"
        3 -> "🎙"
        else -> "●"
    }

    fun stopIcon(): String = when (iconSet) {
        1 -> "⏹"
        2 -> "■"
        3 -> "🛑"
        else -> "■"
    }

    fun videoIcon(): String = when (iconSet) {
        1 -> "◉"
        2 -> "▶"
        3 -> "🎥"
        else -> "◈"
    }

    fun pauseIcon(): String = if (iconSet == 3) "⏸" else "Ⅱ"
    fun resumeIcon(): String = "▶"
    fun markIcon(): String = if (iconSet == 3) "📍" else "⚑"

    fun formatMeter(level: Int): String {
        val clamped = level.coerceIn(1, 7)
        return when (meterStyle) {
            1 -> "●".repeat(clamped)
            2 -> "█".repeat(clamped)
            3 -> "${(clamped * 100 / 7)}%"
            else -> "▮".repeat(clamped)
        }
    }

    companion object {
        const val DEFAULT_CUSTOM_SLOTS = "audio,video_back,video_front,pause,mark"

        data class Preset(val name: String, val summary: String, val style: WidgetStyle)

        fun presets(base: WidgetStyle = WidgetStyle()): List<Preset> = listOf(
            Preset(
                "Recordly",
                "Balanced teal & slate",
                WidgetStyle(
                    customSlots = base.customSlots,
                    start = base.start, stop = base.stop, pause = base.pause, resume = base.resume,
                    mark = base.mark, videoStart = base.videoStart, videoStop = base.videoStop,
                    presetName = "Recordly"
                )
            ),
            Preset(
                "Glass",
                "Translucent card with soft borders",
                base.copy(
                    surface = 0xff1c2738.toInt(),
                    accent = 0xff8fe9da.toInt(),
                    active = 0xffff8d85.toInt(),
                    videoAccent = 0xffb3a6ff.toInt(),
                    opacity = 55,
                    radius = 3,
                    borderWidth = 1,
                    borderColorMode = 1,
                    borderColor = 0xffffffff.toInt(),
                    containerOpacity = 38,
                    containerColor = 0xff0b1320.toInt(),
                    buttonStyle = 1,
                    gap = 4,
                    containerPadding = 6,
                    presetName = "Glass"
                )
            ),
            Preset(
                "Outline",
                "Clean wireframe buttons",
                base.copy(
                    surface = 0xff121c2a.toInt(),
                    accent = 0xff82e7d3.toInt(),
                    active = 0xffff7b72.toInt(),
                    videoAccent = 0xffa78bfa.toInt(),
                    borderWidth = 2,
                    borderColorMode = 0,
                    buttonStyle = 2,
                    containerOpacity = 25,
                    containerColor = 0xff080d14.toInt(),
                    radius = 2,
                    gap = 4,
                    presetName = "Outline"
                )
            ),
            Preset(
                "Stealth",
                "Dark minimal, low contrast",
                base.copy(
                    surface = 0xff14161b.toInt(),
                    accent = 0xff3b4252.toInt(),
                    active = 0xff8b3236.toInt(),
                    videoAccent = 0xff3e3554.toInt(),
                    pausedColor = 0xff6e5b32.toInt(),
                    opacity = 78,
                    radius = 2,
                    profileColor = false,
                    borderWidth = 1,
                    borderColorMode = 1,
                    borderColor = 0xff2e3440.toInt(),
                    buttonStyle = 0,
                    containerOpacity = 0,
                    fontWeight = 0,
                    presetName = "Stealth"
                )
            ),
            Preset(
                "Cinema",
                "Bold video & crimson",
                base.copy(
                    surface = 0xff18181f.toInt(),
                    accent = 0xffef4444.toInt(),
                    active = 0xffff5f56.toInt(),
                    videoAccent = 0xfff59e0b.toInt(),
                    pausedColor = 0xfffbbf24.toInt(),
                    profileColor = false,
                    radius = 1,
                    borderWidth = 1,
                    borderColorMode = 1,
                    borderColor = 0xff3f3f4e.toInt(),
                    containerOpacity = 85,
                    containerColor = 0xff0b0b0f.toInt(),
                    containerPadding = 5,
                    buttonStyle = 0,
                    fontWeight = 2,
                    allCaps = true,
                    stopHint = true,
                    presetName = "Cinema"
                )
            ),
            Preset(
                "Ocean",
                "Deep navy & electric cyan",
                base.copy(
                    surface = 0xff122c44.toInt(),
                    accent = 0xff38bdf8.toInt(),
                    active = 0xfffb7185.toInt(),
                    videoAccent = 0xff60a5fa.toInt(),
                    radius = 3,
                    opacity = 90,
                    containerOpacity = 65,
                    containerColor = 0xff081826.toInt(),
                    containerPadding = 5,
                    borderWidth = 0,
                    buttonStyle = 0,
                    presetName = "Ocean"
                )
            ),
            Preset(
                "Sunset",
                "Warm coral & amber",
                base.copy(
                    surface = 0xff3b232a.toInt(),
                    accent = 0xfffdba74.toInt(),
                    active = 0xfff87171.toInt(),
                    videoAccent = 0xfff472b6.toInt(),
                    pausedColor = 0xfffde047.toInt(),
                    radius = 2,
                    opacity = 92,
                    containerOpacity = 70,
                    containerColor = 0xff211116.toInt(),
                    containerPadding = 5,
                    borderWidth = 0,
                    buttonStyle = 0,
                    presetName = "Sunset"
                )
            ),
            Preset(
                "Mono",
                "High-contrast monochrome",
                base.copy(
                    surface = 0xff1e1e1e.toInt(),
                    accent = 0xfff5f5f5.toInt(),
                    active = 0xffd4d4d8.toInt(),
                    videoAccent = 0xffa1a1aa.toInt(),
                    pausedColor = 0xff737373.toInt(),
                    profileColor = false,
                    radius = 0,
                    borderWidth = 1,
                    borderColorMode = 1,
                    borderColor = 0xff525252.toInt(),
                    buttonStyle = 0,
                    containerOpacity = 90,
                    containerColor = 0xff09090b.toInt(),
                    gap = 3,
                    fontWeight = 3,
                    allCaps = true,
                    presetName = "Mono"
                )
            )
        )

        private fun store(context: Context) = context.getSharedPreferences("widget-styles", 0)
        fun save(context: Context, id: Int, style: WidgetStyle?) {
            store(context).edit().putString(id.toString(), style?.encode()).apply()
        }
        fun isCustom(context: Context, id: Int) = store(context).contains(id.toString())
        fun load(context: Context, id: Int): WidgetStyle {
            val prefs = store(context)
            val raw = prefs.getString(id.toString(), null) ?: prefs.getString("0", null) ?: return WidgetStyle()
            return decode(raw)
        }
        fun decode(raw: String): WidgetStyle = runCatching {
            val j = JSONObject(raw)
            val d = WidgetStyle()
            WidgetStyle(
                start = j.getString("start"),
                stop = j.getString("stop"),
                pause = j.getString("pause"),
                resume = j.getString("resume"),
                mark = j.getString("mark"),
                surface = j.getInt("surface"),
                accent = j.getInt("accent"),
                active = j.getInt("active"),
                radius = j.getInt("radius").coerceIn(0, 3),
                height = j.getInt("height").coerceIn(0, 2),
                opacity = j.getInt("opacity").coerceIn(25, 100),
                font = j.getInt("font").coerceIn(10, 17),
                profileColor = j.getBoolean("profileColor"),
                iconsOnly = j.getBoolean("iconsOnly"),
                showName = j.getBoolean("showName"),
                pausedColor = j.optInt("pausedColor", d.pausedColor),
                textColorMode = j.optInt("textColorMode", d.textColorMode).coerceIn(0, 1),
                textColor = j.optInt("textColor", d.textColor),
                borderWidth = j.optInt("borderWidth", d.borderWidth).coerceIn(0, 2),
                borderColorMode = j.optInt("borderColorMode", d.borderColorMode).coerceIn(0, 1),
                borderColor = j.optInt("borderColor", d.borderColor),
                containerOpacity = j.optInt("containerOpacity", d.containerOpacity).coerceIn(0, 100),
                containerColor = j.optInt("containerColor", d.containerColor),
                gap = j.optInt("gap", d.gap).coerceIn(0, 10),
                fontWeight = j.optInt("fontWeight", d.fontWeight).coerceIn(0, 3),
                allCaps = j.optBoolean("allCaps", d.allCaps),
                showIcon = j.optBoolean("showIcon", d.showIcon),
                showChevron = j.optBoolean("showChevron", d.showChevron),
                iconSet = j.optInt("iconSet", d.iconSet).coerceIn(0, 3),
                meterStyle = j.optInt("meterStyle", d.meterStyle).coerceIn(0, 3),
                buttonStyle = j.optInt("buttonStyle", d.buttonStyle).coerceIn(0, 3),
                videoStart = j.optString("videoStart", d.videoStart),
                videoStop = j.optString("videoStop", d.videoStop),
                videoAccent = j.optInt("videoAccent", d.videoAccent),
                customSlots = j.optString("customSlots", d.customSlots),
                showElapsed = j.optBoolean("showElapsed", d.showElapsed),
                showLevel = j.optBoolean("showLevel", d.showLevel),
                showPause = j.optBoolean("showPause", d.showPause),
                showMark = j.optBoolean("showMark", d.showMark),
                showArrows = j.optBoolean("showArrows", d.showArrows),
                stopHint = j.optBoolean("stopHint", d.stopHint),
                containerPadding = j.optInt("containerPadding", d.containerPadding).coerceIn(0, 12),
                presetName = j.optString("presetName", d.presetName),
                customSwitchAudioOnly = j.optBoolean("customSwitchAudioOnly", d.customSwitchAudioOnly),
                customDockAction = j.optInt("customDockAction", d.customDockAction).coerceIn(0, 5)
            )
        }.getOrDefault(WidgetStyle())
    }
}
