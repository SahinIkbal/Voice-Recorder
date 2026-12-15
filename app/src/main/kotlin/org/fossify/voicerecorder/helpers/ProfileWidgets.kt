package org.fossify.voicerecorder.helpers

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.os.Build
import android.service.quicksettings.*
import android.widget.RemoteViews
import org.fossify.voicerecorder.R
import org.fossify.voicerecorder.activities.*
import org.fossify.voicerecorder.services.RecorderService as RS

open class ProfileWidget : AppWidgetProvider() {
    override fun onUpdate(context:Context, manager:AppWidgetManager, ids:IntArray) = refreshProfiles(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) {
        refreshProfiles(context)
    }
    override fun onDeleted(context:Context, ids:IntArray) {
        ids.forEach { WidgetStyle.save(context,it,null); Profiles(context).prefs.edit().remove("widget$it").apply() }
    }
}
class PinWidget: ProfileWidget()
class SwitchWidget: ProfileWidget()
class ControlWidget: ProfileWidget()
class BoardWidget: ProfileWidget()

private fun Context.command(action:String) = Intent(this,BackgroundRecordActivity::class.java).setAction(action)
private fun Context.click(intent:Intent) = PendingIntent.getActivity(this,22,intent,
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

enum class WidgetKind(val provider: Class<out ProfileWidget>, val layout: Int, val title: String, val rows: Int) {
    SWITCH(SwitchWidget::class.java,R.layout.widget_switch,"Switcher",1),
    CONTROL(ControlWidget::class.java,R.layout.widget_control,"Controls",2),
    PIN(PinWidget::class.java,R.layout.widget_pin,"Pinned",1),
    BOARD(BoardWidget::class.java,R.layout.widget_board,"Dashboard",2)
}

data class WidgetTarget(val kind: WidgetKind, val id: Int)
fun placedWidgets(c: Context): List<WidgetTarget> {
    val manager = AppWidgetManager.getInstance(c) ?: return emptyList()
    return WidgetKind.entries.flatMap { kind ->
        manager.getAppWidgetIds(ComponentName(c,kind.provider)).map { WidgetTarget(kind,it) }
    }
}

fun refreshProfiles(c: Context, tick: Boolean = false) {
    val manager = AppWidgetManager.getInstance(c) ?: return
    for (target in placedWidgets(c)) {
        if (tick && target.kind != WidgetKind.CONTROL) continue
        val bounds = manager.getAppWidgetOptions(target.id)
        val height = bounds.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val rowHeight = if (height > 0) height / target.kind.rows else 52
        manager.updateAppWidget(target.id, renderWidget(c,target,WidgetStyle.load(c,target.id),rowHeight))
    }
    if (!tick) runCatching { TileService.requestListeningState(c,ComponentName(c,RecordTile::class.java)) }
}

/** Preview and home screen share every visual decision. Previews never create PendingIntents. */
fun renderWidget(
    c: Context, target: WidgetTarget, style: WidgetStyle, rowHeight: Int, preview: Boolean? = null
): RemoteViews {
    val p = Profiles(c)
    val running = preview ?: RS.isRunning
    val active = if (preview != null) p.id else RS.active
    val paused = preview == null && RS.paused
    val views = RemoteViews(c.packageName,target.kind.layout)
    val refs = p.prefs.getString("widget${target.id}","")!!.split(",").filter { it in p.ids }
    val shape = intArrayOf(R.drawable.panel_0,R.drawable.panel_8,R.drawable.panel_16,R.drawable.panel_48)[style.radius]
    val visibleHeight = intArrayOf(30,42,1000)[style.height]
    val density = c.resources.displayMetrics.density
    val inset = (((rowHeight-visibleHeight)/2).coerceAtLeast(2)*density).toInt()
    val gap = (2*density).toInt()
    val start = if (style.iconsOnly) "●" else style.start
    val stop = if (style.iconsOnly) "■" else style.stop
    fun cell(view: Int, bg: Int, text: String, action: String, color: Int = style.surface, description: String = text) {
        views.setImageViewResource(bg,shape)
        views.setInt(bg,"setColorFilter",color)
        views.setInt(bg,"setImageAlpha",style.opacity * 255 / 100)
        if (Build.VERSION.SDK_INT >= 31 && style.height != 2) {
            views.setViewLayoutHeight(bg,visibleHeight.toFloat(),android.util.TypedValue.COMPLEX_UNIT_DIP)
            views.setViewPadding(bg,gap,0,gap,0)
        } else {
            views.setViewPadding(bg,gap,inset,gap,inset)
        }
        views.setTextViewText(view,text)
        views.setTextColor(view,if (androidx.core.graphics.ColorUtils.calculateLuminance(color) > 0.36) 0xff0b1523.toInt() else -1)
        views.setTextViewTextSize(view,android.util.TypedValue.COMPLEX_UNIT_SP,style.font.toFloat())
        views.setContentDescription(view,description)
        if (preview == null) {
            val intent = if (action=="pick") Intent(c,ProfilesActivity::class.java).putExtra("pick",true)
                else c.command(action)
            views.setOnClickPendingIntent(view,c.click(intent))
        }
    }
    fun profileSurface(ref: String) = if (style.profileColor) p.color(ref) else style.surface
    fun pin(view: Int, bg: Int, ref: String?) {
        if (ref == null) {
            cell(view,bg,"+","pick",description="Choose profile")
            return
        }
        val isActive = running && active == ref
        val name = if (style.showName && !style.iconsOnly) p.name(ref) else p.field("icon","🎙",ref)
        val label = when {
            isActive -> stop
            running -> name
            style.iconsOnly -> name
            target.kind == WidgetKind.PIN && !style.showName -> start
            target.kind == WidgetKind.PIN -> name
            else -> "$start  $name"
        }
        val action = if (isActive) "stop" else if (running) "pick" else "record:$ref"
        val color = if (isActive) style.active else if (style.profileColor) p.color(ref) else style.accent
        cell(view,bg,label,action,color,when {
            isActive -> "Stop recording"
            running -> "Choose profile"
            else -> "Record with ${p.name(ref)}"
        })
    }
    when (target.kind) {
        WidgetKind.PIN -> pin(R.id.w_pin,R.id.bg_pin,refs.firstOrNull() ?: if (preview!=null) p.id else null)
        WidgetKind.BOARD -> {
            val all = (refs+p.ids).distinct()
            val cells = listOf(R.id.w_slot0 to R.id.bg_slot0, R.id.w_slot1 to R.id.bg_slot1,
                R.id.w_slot2 to R.id.bg_slot2, R.id.w_slot3 to R.id.bg_slot3)
            cells.forEachIndexed { i,(v,bg) -> pin(v,bg,all.getOrNull(i)) }
        }
        else -> {
            val name = if (style.showName && !style.iconsOnly) p.label() else p.field("icon","🎙")
            cell(R.id.w_profile,R.id.bg_profile,"$name ▾","pick",profileSurface(p.id),"Switch profile")
            cell(R.id.w_rec,R.id.bg_rec,if (running) stop else start,if (running) "stop" else "record:"+p.id,
                if (running) style.active else style.accent,if (running) "Stop recording" else "Start recording")
            if (target.kind == WidgetKind.SWITCH) {
                cell(R.id.w_prev,R.id.bg_prev,"‹","prev",description="Previous profile")
                cell(R.id.w_next,R.id.bg_next,"›","next",description="Next profile")
            } else {
                val time = if (!running) "00:00" else if (preview!=null) "01:28" else RS.clock()
                cell(R.id.w_elapsed,R.id.bg_elapsed,time,"pick")
                val level = if (preview!=null) 4 else RS.level
                cell(R.id.w_level,R.id.bg_level,if (running) "▮".repeat(level.coerceIn(1,7)) else "—","pick")
                val label = if (style.iconsOnly) (if (paused) "▶" else "Ⅱ") else if (paused) style.resume else style.pause
                cell(R.id.w_pause,R.id.bg_pause,label,if (running) TOGGLE_PAUSE else "pick",description=if (paused) "Resume" else "Pause")
                cell(R.id.w_mark,R.id.bg_mark,if (style.iconsOnly) "⚑" else style.mark,if (running) "mark" else "pick",description="Bookmark")
            }
        }
    }
    return views
}

class RecordTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = if (RS.isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = if (RS.isRunning) "Stop · "+RS.sessionName else "Rec · "+Profiles(this@RecordTile).name()
            updateTile()
        }
    }
    @Suppress("DEPRECATION")
    override fun onClick() {
        val intent = command(if (RS.isRunning) "stop" else "record:"+Profiles(this).id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(click(intent)) else startActivityAndCollapse(intent)
    }
}
