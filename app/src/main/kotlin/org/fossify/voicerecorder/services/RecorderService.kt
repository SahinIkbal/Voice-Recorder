package org.fossify.voicerecorder.services

import org.fossify.voicerecorder.helpers.Profiles
import org.fossify.voicerecorder.helpers.Naming
import org.fossify.voicerecorder.helpers.refreshProfiles
import org.fossify.commons.extensions.createSAFDirectorySdk30
import org.fossify.commons.extensions.getDoesFilePathExistSdk30
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.IBinder
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import org.fossify.voicerecorder.extensions.createDocumentFile
import org.fossify.commons.extensions.getDocumentFile
import org.fossify.commons.extensions.getFilenameFromPath
import org.fossify.commons.extensions.getLaunchIntent
import org.fossify.commons.extensions.getMimeType
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.isPathOnSD
import org.fossify.commons.extensions.showErrorToast
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.isRPlus
import org.fossify.voicerecorder.BuildConfig
import org.fossify.voicerecorder.R
import org.fossify.voicerecorder.activities.SplashActivity
import org.fossify.voicerecorder.extensions.config
import org.fossify.voicerecorder.extensions.updateWidgets
import org.fossify.voicerecorder.helpers.CANCEL_RECORDING
import org.fossify.voicerecorder.helpers.EXTENSION_MP3
import org.fossify.voicerecorder.helpers.GET_RECORDER_INFO
import org.fossify.voicerecorder.helpers.RECORDER_RUNNING_NOTIF_ID
import org.fossify.voicerecorder.helpers.RECORDING_PAUSED
import org.fossify.voicerecorder.helpers.RECORDING_RUNNING
import org.fossify.voicerecorder.helpers.RECORDING_STOPPED
import org.fossify.voicerecorder.helpers.STOP_AMPLITUDE_UPDATE
import org.fossify.voicerecorder.helpers.TOGGLE_PAUSE
import org.fossify.voicerecorder.models.Events
import org.fossify.voicerecorder.recorder.MediaRecorderWrapper
import org.fossify.voicerecorder.recorder.Mp3Recorder
import org.fossify.voicerecorder.recorder.Recorder
import org.greenrobot.eventbus.EventBus
import java.io.File
import java.util.Timer
import java.util.TimerTask

class RecorderService : Service() {
    companion object {
        @Volatile var isRunning = false
        var active = ""
        var sessionName = ""
        @Volatile var paused = false
        @Volatile var level = 0
        @Volatile var elapsed = 0
        fun clock() = java.lang.String.format(java.util.Locale.ROOT,"%02d:%02d",elapsed/60,elapsed%60)

        private const val AMPLITUDE_UPDATE_MS = 75L
    }


    private var automate = false
    private var limit = 0
    private var silence = 0
    private var quietSeconds = 0
    private val peak = java.util.concurrent.atomic.AtomicInteger()
    private val marks = mutableListOf<Int>()
    private lateinit var naming: Naming
    private var pattern = ""
    private var recordingPath = ""
    private var resultUri: Uri? = null

    private var duration = 0
    private var status = RECORDING_STOPPED
    private var durationTimer = Timer()
    private var amplitudeTimer = Timer()
    private var recorder: Recorder? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        when (intent.action) {
            GET_RECORDER_INFO -> broadcastRecorderInfo()
            STOP_AMPLITUDE_UPDATE -> Unit
            TOGGLE_PAUSE -> if (isRunning) togglePause()
            CANCEL_RECORDING -> if (recorder != null) cancelRecording()
            "mark" -> if (isRunning) {
                marks.add(elapsed)
                toast("Bookmark " + clock())
            }
            else -> if (!isRunning) {
                if (VideoRecorderService.isRunning) {
                    toast("Stop video recording first")
                    stopSelf()
                } else {
                    intent.getStringExtra("profile")?.let { Profiles(this).select(it) }
                    startRecording()
                }
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        stopRecording()
        broadcastStatus()
        isRunning = false
        paused = false
        updateWidgets(false)
    }

    // mp4 output format with aac encoding should produce good enough m4a files according to https://stackoverflow.com/a/33054794/1967672
    @SuppressLint("DiscouragedApi")
    private fun startRecording() {
        val profiles = Profiles(this)
        active = profiles.id
        sessionName = profiles.name()
        automate = profiles.field("automate") == "yes"
        limit = profiles.field("limit").toIntOrNull() ?: 0
        if (config.extension == org.fossify.voicerecorder.helpers.EXTENSION_WAV && limit !in 1..44000) limit = 44000
        silence = profiles.field("silence").toIntOrNull() ?: 0
        paused = false
        elapsed = 0
        level = 0
        isRunning = true
        try {
            startForeground(RECORDER_RUNNING_NOTIF_ID, showNotification())
            updateWidgets(true)
            naming = Naming(sessionName, profiles.field("title"), profiles.reserve())
            pattern = config.filenamePattern
            var folder = File(config.saveRecordingsFolder)
            for (part in profiles.field("sub").split('/').filter { it.isNotBlank() }) {
                folder = File(folder,naming.render(part))
                if (isRPlus() && !getDoesFilePathExistSdk30(folder.absolutePath)) {
                    createSAFDirectorySdk30(folder.absolutePath)
                }
            }
            if (!isRPlus()) folder.mkdirs()
            if (folder.path != config.saveRecordingsFolder) {
                val dirs = getSharedPreferences("recording-folders",0)
                val root = config.saveRecordingsFolder
                dirs.edit().putStringSet(root,dirs.getStringSet(root,emptySet()).orEmpty()+folder.path).apply()
            }
            recordingPath = unique(folder, naming.render(pattern), config.getExtension()).absolutePath
            resultUri = null
            recorder = if (config.extension == org.fossify.voicerecorder.helpers.EXTENSION_WAV) {
                org.fossify.voicerecorder.recorder.WavRecorder(this)
            } else if (recordMp3()) {
                Mp3Recorder(this)
            } else {
                MediaRecorderWrapper(this)
            }

            if (isRPlus()) {
                val fileUri = createDocumentFile(recordingPath) ?: error("Check the recording folder permission")
                resultUri = fileUri
                contentResolver.openFileDescriptor(fileUri, "w")!!
                    .use { recorder?.setOutputFile(it) }
            } else if (isPathOnSD(recordingPath)) {
                var document = getDocumentFile(recordingPath.getParentPath())
                document = document?.createFile("", recordingPath.getFilenameFromPath())
                check(document != null) { "Failed to create document on SD Card" }
                resultUri = document.uri
                contentResolver.openFileDescriptor(document.uri, "w")!!
                    .use { recorder?.setOutputFile(it) }
            } else {
                recorder?.setOutputFile(recordingPath)
                resultUri = FileProvider.getUriForFile(
                    this, "${BuildConfig.APPLICATION_ID}.provider", File(recordingPath)
                )
            }

            recorder?.prepare()
            recorder?.start()
            duration = 0
            status = RECORDING_RUNNING
            broadcastRecorderInfo()

            durationTimer = Timer()
            durationTimer.scheduleAtFixedRate(getDurationUpdateTask(), 1000, 1000)

            startAmplitudeUpdates()
        } catch (e: Exception) {
            val message = when (e) {
                is SecurityException -> "Check microphone access and reselect the save folder in Recording profiles."
                else -> e.localizedMessage ?: "Check the save folder and make sure the microphone is available."
            }
            EventBus.getDefault().post(Events.StartFailed(message))
            toast(getString(R.string.recordly_start_error))
            runCatching { recorder?.release() }
            recorder = null
            stopSelf()
        }
    }

    private fun stopRecording() {
        durationTimer.cancel()
        amplitudeTimer.cancel()
        status = RECORDING_STOPPED

        val current = recorder ?: return
        recorder = null
        val seconds = duration
        val savedProfile = sessionName
        val stopped = runCatching { current.stop() }.isSuccess
        val released = runCatching { current.release() }.isSuccess
        if (!stopped || !released) {
            toast(R.string.recording_too_short)
            EventBus.getDefault().post(Events.RecordingCompleted())
            return
        }
        ensureBackgroundThread {
            try {
                val file = File(recordingPath)
                if ("{duration}" in pattern) runCatching {
                    val dest = unique(file.parentFile!!,naming.render(pattern,seconds),file.extension)
                    if (isRPlus() || isPathOnSD(recordingPath)) {
                        resultUri = DocumentsContract.renameDocument(contentResolver,resultUri!!,dest.name) ?: return@runCatching
                    } else {
                        if (!file.renameTo(dest)) return@runCatching
                        resultUri = FileProvider.getUriForFile(this,"${BuildConfig.APPLICATION_ID}.provider",dest)
                    }
                    recordingPath = dest.path
                }
                val uri = resultUri ?: return@ensureBackgroundThread
                val actualName = if (!isRPlus() && !isPathOnSD(recordingPath)) null else androidx.documentfile.provider.DocumentFile.fromSingleUri(this,uri)?.name
                if (!actualName.isNullOrEmpty()) recordingPath = File(file.parentFile,actualName).path
                val size = contentResolver.openFileDescriptor(uri,"r")?.use { it.statSize } ?: 0L
                if (size <= 0L) { toast(R.string.recording_too_short); return@ensureBackgroundThread }
                if (marks.isNotEmpty()) getSharedPreferences("bookmarks",0).edit()
                    .putString(if (isRPlus()) uri.toString() else recordingPath,marks.joinToString(",")).apply()
                if (automate) sendBroadcast(Intent("org.fossify.voicerecorder.RECORDING_SAVED")
                    .setPackage("com.llamalab.automate")
                    .putExtra("filename",File(recordingPath).name)
                    .putExtra("path",recordingPath).putExtra("profile",savedProfile))
                recordingSavedSuccessfully(uri)
                MediaScannerConnection.scanFile(this,arrayOf(recordingPath),arrayOf(recordingPath.getMimeType()),null)
            } catch (e:Exception) {
                showErrorToast(e)
            } finally {
                EventBus.getDefault().post(Events.RecordingCompleted())
            }
        }
    }

    private fun unique(folder:File, base:String, ext:String):File {
        var index = 0
        while (true) {
            val suffix = if (index == 0) "" else "_$index"
            val file = File(folder,"$base$suffix.$ext")
            if (!file.exists() && !(isRPlus() && getDoesFilePathExistSdk30(file.path))) return file
            index++
        }
    }

    private fun cancelRecording() {
        durationTimer.cancel()
        amplitudeTimer.cancel()
        status = RECORDING_STOPPED

        recorder?.apply {
            try {
                stop()
                release()
            } catch (ignored: Exception) {
            }
        }

        recorder = null
        runCatching {
            if (isRPlus() || isPathOnSD(recordingPath)) {
                resultUri?.let { DocumentsContract.deleteDocument(contentResolver, it) }
            } else {
                File(recordingPath).delete()
            }
        }.onFailure { toast("Could not remove the cancelled file") }

        EventBus.getDefault().post(Events.RecordingCompleted())
        stopSelf()
    }

    private fun broadcastRecorderInfo() {
        broadcastDuration()
        broadcastStatus()
    }

    @SuppressLint("DiscouragedApi")
    private fun startAmplitudeUpdates() {
        amplitudeTimer.cancel()
        amplitudeTimer = Timer()
        amplitudeTimer.scheduleAtFixedRate(getAmplitudeUpdateTask(), 0, AMPLITUDE_UPDATE_MS)
    }

    @SuppressLint("NewApi")
    private fun togglePause() {
        try {
            if (status == RECORDING_RUNNING) {
                recorder?.pause()
                status = RECORDING_PAUSED
            } else if (status == RECORDING_PAUSED) {
                recorder?.resume()
                status = RECORDING_RUNNING
            }
            paused = status == RECORDING_PAUSED
            quietSeconds = 0
            refreshProfiles(this)
            broadcastStatus()
            startForeground(RECORDER_RUNNING_NOTIF_ID, showNotification())
        } catch (e: Exception) {
            showErrorToast(e)
        }
    }

    private fun recordingSavedSuccessfully(savedUri: Uri) {
        toast(R.string.recording_saved_successfully)
        EventBus.getDefault().post(Events.RecordingSaved(savedUri))
    }

    private fun getDurationUpdateTask() = object : TimerTask() {
        override fun run() {
            if (status == RECORDING_RUNNING) {
                duration++
                elapsed = duration
                val amplitude = peak.getAndSet(0)
                level = if (amplitude == 0) 0 else (1+amplitude/2500).coerceAtMost(7)
                quietSeconds = if (amplitude < 350) quietSeconds+1 else 0
                refreshProfiles(this@RecorderService,true)
                if ((limit > 0 && duration >= limit) || (silence > 0 && quietSeconds >= silence)) stopSelf()
                broadcastDuration()
            }
        }
    }

    private fun getAmplitudeUpdateTask() = object : TimerTask() {
        override fun run() {
            if (recorder != null) {
                try {
                    EventBus.getDefault()
                        .post(Events.RecordingAmplitude(recorder!!.getMaxAmplitude().also { if (it > peak.get()) peak.set(it) }))
                } catch (ignored: Exception) {
                }
            }
        }
    }

    private fun showNotification(): Notification {
        val channelId = "simple_recorder"
        val label = getString(R.string.app_name)
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        NotificationChannel(channelId, label, NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(null, null)
            notificationManager.createNotificationChannel(this)
        }

        val icon = R.drawable.ic_graphic_eq_vector
        val title = "$label · $sessionName"
        val visibility = NotificationCompat.VISIBILITY_PRIVATE
        var text = getString(R.string.recording)
        if (status == RECORDING_PAUSED) {
            text += " (${getString(R.string.paused)})"
        }

        val builder = NotificationCompat.Builder(this, channelId)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(icon)
            .setContentIntent(getOpenAppIntent())
            .setPriority(NotificationManager.IMPORTANCE_DEFAULT)
            .setVisibility(visibility)
            .setSound(null)
            .setOngoing(true)
            .setAutoCancel(true)

        return builder.build()
    }

    private fun getOpenAppIntent(): PendingIntent {
        val intent = getLaunchIntent() ?: Intent(this, SplashActivity::class.java)
        return PendingIntent.getActivity(
            this,
            RECORDER_RUNNING_NOTIF_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun broadcastDuration() {
        EventBus.getDefault().post(Events.RecordingDuration(duration))
    }

    private fun broadcastStatus() {
        EventBus.getDefault().post(Events.RecordingStatus(status))
    }

    private fun recordMp3(): Boolean {
        return config.extension == EXTENSION_MP3
    }
}
