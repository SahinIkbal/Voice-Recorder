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
    override fun onDeleted(context:Context, ids:IntArray) {
        ids.forEach { Profiles(context).prefs.edit().remove("widget$it").apply() }
    }
}
class PinWidget: ProfileWidget()
class SwitchWidget: ProfileWidget()
class ControlWidget: ProfileWidget()
class BoardWidget: ProfileWidget()

private fun Context.command(action:String) = Intent(this,BackgroundRecordActivity::class.java).setAction(action)
private fun Context.click(intent:Intent) = PendingIntent.getActivity(this,22,intent,
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

fun refreshProfiles(c:Context, tick:Boolean=false) {
    val manager = AppWidgetManager.getInstance(c) ?: return
    val p = Profiles(c)
    val running = RS.isRunning
    val active = RS.active
    val layouts = mapOf(PinWidget::class.java to R.layout.widget_pin,SwitchWidget::class.java to R.layout.widget_switch,
        BoardWidget::class.java to R.layout.widget_board,ControlWidget::class.java to R.layout.widget_control)
    for ((provider,layout) in layouts) {
        if (tick && layout != R.layout.widget_control) continue
        for (id in manager.getAppWidgetIds(ComponentName(c,provider))) {
            val views = RemoteViews(c.packageName,layout)
            val refs = p.prefs.getString("widget$id","")!!.split(",").filter { it in p.ids }
            fun cell(view:Int,text:String,action:String,color:Int=0xff29404e.toInt()) {
                views.setTextViewText(view,text)
                views.setInt(view,"setBackgroundColor",color)
                val intent = if (action=="pick") Intent(c,ProfilesActivity::class.java).putExtra("pick",true)
                    else c.command(action)
                views.setOnClickPendingIntent(view,c.click(intent))
            }
            fun pin(view:Int,ref:String?) {
                when {
                    ref == null -> cell(view,"+ Profile","pick")
                    running && active == ref -> cell(view,"■ "+RS.sessionName,"stop",0xffac273b.toInt())
                    running -> cell(view,"Busy · "+RS.sessionName,"pick")
                    else -> cell(view,"● "+p.label(ref),"record:$ref",p.color(ref))
                }
            }
            when (layout) {
                R.layout.widget_pin -> pin(R.id.w_pin,refs.firstOrNull())
                R.layout.widget_board -> {
                    val all = (refs+p.ids).distinct()
                    listOf(R.id.w_slot0,R.id.w_slot1,R.id.w_slot2,R.id.w_slot3).forEachIndexed { i,v -> pin(v,all.getOrNull(i)) }
                }
                else -> {
                    cell(R.id.w_profile,p.label()+" ▾","pick",p.color())
                    cell(R.id.w_rec,if (running) "■ Stop" else "● Rec",if (running) "stop" else "record:"+p.id,0xffac273b.toInt())
                    if (layout == R.layout.widget_switch) {
                        cell(R.id.w_prev,"◀","prev")
                        cell(R.id.w_next,"▶","next")
                    } else {
                        cell(R.id.w_elapsed,if (running) RS.sessionName+"\n"+RS.clock() else "Ready","pick")
                        cell(R.id.w_level,if (running) "▮".repeat(RS.level) else "—","pick")
                        cell(R.id.w_pause,if (RS.paused) "Resume" else "Pause",if (running) TOGGLE_PAUSE else "pick")
                        cell(R.id.w_mark,"⚑ Mark",if (running) "mark" else "pick")
                    }
                }
            }
            manager.updateAppWidget(id,views)
        }
    }
    if (!tick) runCatching { TileService.requestListeningState(c,ComponentName(c,RecordTile::class.java)) }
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
