package org.fossify.voicerecorder.helpers

import android.content.Context
import android.os.Build
import org.fossify.voicerecorder.extensions.config
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Profiles(val ctx: Context) {
    val prefs = ctx.getSharedPreferences("profiles", 0)
    val ids get() = prefs.getString("ids", "0")!!.split(",")
    val id get() = prefs.getString("active","0")!!
    val prefix get() = if (id == "0") "" else "profile.$id."
    fun field(key: String, fallback: String = "", ref: String = id) =
        prefs.getString("$ref.$key", fallback)!!
    fun name(ref: String = id) = field("name","Default",ref)
    fun label(ref: String = id) = field("icon","🎙",ref) + " " + name(ref)
    fun color(ref: String = id) = android.graphics.Color.parseColor(field("color","#225D69",ref))
    fun select(ref: String) {
        if (ref in ids) prefs.edit().putString("active",ref).apply()
    }
    fun create(name: String) {
        val ref = java.util.UUID.randomUUID().toString()
        val folder = ctx.config.saveRecordingsFolder
        prefs.edit().putString("ids",(ids+ref).joinToString(","))
            .putString("$ref.name",name).putString("active",ref).apply()
        ctx.config.saveRecordingsFolder = folder
        ctx.config.filenamePattern = "{profile}_{date}_{time}_{counter}"
    }
    fun nextCounter() = prefs.getInt("$id.counter",0)+1
    fun reserve() = nextCounter().also { prefs.edit().putInt("$id.counter",it).apply() }
}

data class Naming(val profile:String, val title:String, val counter:Int, val date:Date = Date()) {
    fun render(pattern:String, duration:Int = 0):String {
        fun fmt(format:String) = SimpleDateFormat(format,Locale.US).format(date)
        val parts = mapOf("profile" to profile, "title" to title.ifBlank { profile },
            "date" to fmt("yyyy-MM-dd"), "time" to fmt("HHmmss"), "year" to fmt("yyyy"),
            "month" to fmt("MMMM"), "day" to fmt("EEEE"), "device" to Build.MODEL,
            "counter" to counter.toString().padStart(4,'0'), "duration" to "${duration/60}m${duration%60}s")
        // Literal, single-pass expansion works identically on Android and the desktop JVM.
        // Never interpret text from a profile or title as another placeholder.
        val tokens = parts.mapKeys { "{${it.key}}" } + mapOf(
            "%Y" to fmt("yyyy"), "%M" to fmt("MM"), "%D" to fmt("dd"),
            "%h" to fmt("HH"), "%m" to fmt("mm"), "%s" to fmt("ss")
        )
        val expanded = buildString {
            var i = 0
            while (i < pattern.length) {
                val token = if (pattern[i] == '{' || pattern[i] == '%') {
                    tokens.keys.firstOrNull { pattern.startsWith(it, i) }
                } else null
                if (token == null) {
                    append(pattern[i++])
                } else {
                    append(tokens.getValue(token))
                    i += token.length
                }
            }
        }
        return expanded.map { if (it.code < 32 || it in "/\\:*?\"<>|") '_' else it }.joinToString("")
            .trim(' ','.').ifEmpty { "Recording" }
    }
}
