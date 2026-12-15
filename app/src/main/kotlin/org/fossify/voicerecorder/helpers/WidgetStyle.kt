package org.fossify.voicerecorder.helpers

import android.content.Context
import org.json.JSONObject

/** One shared style plus optional snapshots for individual home screen placements. */
data class WidgetStyle(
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
    val showName: Boolean = true
) {
    fun encode() = JSONObject().apply {
        put("start",start); put("stop",stop); put("pause",pause); put("resume",resume); put("mark",mark)
        put("surface",surface); put("accent",accent); put("active",active)
        put("radius",radius); put("height",height); put("opacity",opacity); put("font",font)
        put("profileColor",profileColor); put("iconsOnly",iconsOnly); put("showName",showName)
    }.toString()

    companion object {
        private fun store(context: Context) = context.getSharedPreferences("widget-styles",0)
        fun save(context: Context, id: Int, style: WidgetStyle?) {
            store(context).edit().putString(id.toString(),style?.encode()).apply()
        }
        fun isCustom(context: Context, id: Int) = store(context).contains(id.toString())
        fun load(context: Context, id: Int): WidgetStyle {
            val prefs = store(context)
            val raw = prefs.getString(id.toString(),null) ?: prefs.getString("0",null) ?: return WidgetStyle()
            return decode(raw)
        }
        fun decode(raw: String): WidgetStyle = runCatching {
                val j = JSONObject(raw)
                WidgetStyle(
                    j.getString("start"), j.getString("stop"), j.getString("pause"),
                    j.getString("resume"), j.getString("mark"), j.getInt("surface"),
                    j.getInt("accent"), j.getInt("active"), j.getInt("radius").coerceIn(0,3),
                    j.getInt("height").coerceIn(0,2), j.getInt("opacity").coerceIn(25,100),
                    j.getInt("font").coerceIn(10,17), j.getBoolean("profileColor"),
                    j.getBoolean("iconsOnly"), j.getBoolean("showName")
                )
            }.getOrDefault(WidgetStyle())
    }
}
