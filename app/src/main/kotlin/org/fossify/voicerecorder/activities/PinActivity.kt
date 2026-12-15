package org.fossify.voicerecorder.activities

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.os.Bundle
import org.fossify.voicerecorder.helpers.*

class PinActivity: Activity() {
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1)
        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)
        if (info == null || info.provider.packageName != packageName) { finish(); return }
        val p = Profiles(this)
        val board = info.provider.className == BoardWidget::class.java.name
        val slots = mutableListOf<String>()
        fun pick() {
            val choices = p.ids.filterNot { it in slots }
            AlertDialog.Builder(this).setTitle(if (board) "Dashboard slot ${slots.size+1}" else "Pin a profile")
                .setItems(choices.map { p.label(it) }.toTypedArray()) { _,index ->
                    slots.add(choices[index])
                    if (board && choices.size>1 && slots.size<4) pick() else {
                        p.prefs.edit().putString("widget$id",slots.joinToString(",")).apply()
                        refreshProfiles(this)
                        setResult(RESULT_OK,android.content.Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id))
                        finish()
                    }
                }.setOnCancelListener { finish() }.show()
        }
        pick()
    }
}
