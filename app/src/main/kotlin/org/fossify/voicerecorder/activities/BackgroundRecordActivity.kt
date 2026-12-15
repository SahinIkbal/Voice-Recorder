package org.fossify.voicerecorder.activities

import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import org.fossify.voicerecorder.helpers.*
import org.fossify.voicerecorder.services.RecorderService

class BackgroundRecordActivity : SimpleActivity() {
    companion object { const val RECORD_INTENT_ACTION = "RECORD_ACTION" }
    override fun onResume() {
        super.onResume()
        val p = Profiles(this)
        val action = intent.action.orEmpty()
        val service = Intent(this,RecorderService::class.java)
        try {
            when {
                action == "prev" || action == "next" -> {
                    val ids = p.ids
                    p.select(ids[(ids.indexOf(p.id)+ids.size+(if (action=="next") 1 else -1)) % ids.size])
                    refreshProfiles(this)
                }
                RecorderService.isRunning -> when (action) {
                    "stop", RECORD_INTENT_ACTION -> stopService(service)
                    "mark", TOGGLE_PAUSE -> startService(service.setAction(action))
                    else -> refreshProfiles(this)
                }
                action.startsWith("record:") || action == RECORD_INTENT_ACTION -> {
                    val ref = action.substringAfter(':',p.id)
                    if (ref in p.ids) {
                        p.select(ref)
                        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                            Toast.makeText(this,"Grant microphone access, then tap Record again",Toast.LENGTH_LONG).show()
                            startActivity(Intent(this,MainActivity::class.java))
                        } else startForegroundService(service.putExtra("profile",ref))
                    }
                }
            }
        } catch (e:Exception) {
            Toast.makeText(this,e.message,Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
