package org.fossify.voicerecorder.activities

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import org.fossify.voicerecorder.helpers.*
import org.fossify.voicerecorder.services.RecorderService
import org.fossify.voicerecorder.services.VideoRecorderService

class BackgroundRecordActivity : SimpleActivity() {
    companion object {
        const val RECORD_INTENT_ACTION = "RECORD_ACTION"
        const val EXTRA_REQUEST_CAMERA = "request_camera"
    }

    override fun onResume() {
        super.onResume()
        val p = Profiles(this)
        val action = intent.action.orEmpty()
        val audioService = Intent(this, RecorderService::class.java)
        val videoService = Intent(this, VideoRecorderService::class.java)
        try {
            when {
                action == "open" -> {
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                action == "prev" || action == "next" -> {
                    val ids = p.ids
                    p.select(ids[(ids.indexOf(p.id) + ids.size + (if (action == "next") 1 else -1)) % ids.size])
                    refreshProfiles(this)
                }
                action == "prev_audio" || action == "next_audio" -> {
                    val audioIds = p.ids.filter { !p.isVideo(it) }.ifEmpty { p.ids }
                    val idx = audioIds.indexOf(p.id)
                    val nextIdx = if (idx < 0) 0 else (idx + audioIds.size + (if (action == "next_audio") 1 else -1)) % audioIds.size
                    p.select(audioIds[nextIdx])
                    refreshProfiles(this)
                }
                action == "cam_flip" -> {
                    if (VideoRecorderService.isRunning) {
                        Toast.makeText(this, "Stop video recording to switch camera", Toast.LENGTH_SHORT).show()
                    } else {
                        val next = if (p.cameraFacing(p.id) == "front") "back" else "front"
                        p.prefs.edit().putString("${p.id}.camera", next).apply()
                        Toast.makeText(this, "Camera: ${next.replaceFirstChar { it.uppercase() }}", Toast.LENGTH_SHORT).show()
                        refreshProfiles(this)
                    }
                }
                action == "mode_toggle" -> {
                    if (VideoRecorderService.isAnyRecording()) {
                        Toast.makeText(this, "Stop recording to switch mode", Toast.LENGTH_SHORT).show()
                    } else {
                        val next = if (p.isVideo(p.id)) "audio" else "video"
                        p.prefs.edit().putString("${p.id}.mode", next).apply()
                        Toast.makeText(this, "Mode: ${next.replaceFirstChar { it.uppercase() }}", Toast.LENGTH_SHORT).show()
                        refreshProfiles(this)
                    }
                }
                VideoRecorderService.isRunning -> when (action) {
                    "stop", RECORD_INTENT_ACTION, "video:back", "video:front" -> stopService(videoService)
                    "mark", TOGGLE_PAUSE, TOGGLE_TORCH -> startService(videoService.setAction(action))
                    else -> {
                        if (action.startsWith("video:") || action.startsWith("record:")) {
                            stopService(videoService)
                        } else {
                            refreshProfiles(this)
                        }
                    }
                }
                RecorderService.isRunning -> when (action) {
                    "stop", RECORD_INTENT_ACTION -> stopService(audioService)
                    "mark", TOGGLE_PAUSE -> startService(audioService.setAction(action))
                    "video:back", "video:front" -> Toast.makeText(this, "Stop audio recording first", Toast.LENGTH_SHORT).show()
                    else -> refreshProfiles(this)
                }
                action == "video:back" || action == "video:front" -> {
                    val facing = action.substringAfter(':')
                    startHeadlessVideo(p.id, facing)
                }
                action.startsWith("audio:") -> {
                    val ref = action.substringAfter(':').ifEmpty { p.id }
                    if (ref in p.ids) {
                        p.select(ref)
                        startHeadlessAudio(ref)
                    }
                }
                action.startsWith("video:") -> {
                    val ref = action.substringAfter(':').ifEmpty { p.id }
                    if (ref in p.ids) {
                        p.select(ref)
                        startHeadlessVideo(ref, p.cameraFacing(ref))
                    }
                }
                action.startsWith("record:") || action == RECORD_INTENT_ACTION -> {
                    val ref = action.substringAfter(':', p.id)
                    if (ref in p.ids) {
                        p.select(ref)
                        if (p.isVideo(ref)) {
                            startHeadlessVideo(ref, p.cameraFacing(ref))
                        } else {
                            startHeadlessAudio(ref)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Toast.makeText(this, e.message, Toast.LENGTH_LONG).show()
        }
        finish()
    }

    private fun startHeadlessAudio(ref: String) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Grant microphone access, then tap Record again", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java))
        } else {
            startForegroundService(Intent(this, RecorderService::class.java).putExtra("profile", ref))
        }
    }

    private fun startHeadlessVideo(ref: String, facing: String) {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Grant camera access, then tap Video again", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java).putExtra(EXTRA_REQUEST_CAMERA, true))
        } else {
            startForegroundService(
                Intent(this, VideoRecorderService::class.java)
                    .putExtra(VideoRecorderService.EXTRA_PROFILE, ref)
                    .putExtra(VideoRecorderService.EXTRA_CAMERA, facing)
            )
        }
    }
}
