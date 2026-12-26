package org.fossify.voicerecorder.services

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.hardware.display.DisplayManager
import android.media.MediaRecorder
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.util.Range
import android.util.Size
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import org.fossify.commons.extensions.createSAFDirectorySdk30
import org.fossify.commons.extensions.getDocumentFile
import org.fossify.commons.extensions.getDoesFilePathExistSdk30
import org.fossify.commons.extensions.getFilenameFromPath
import org.fossify.commons.extensions.getLaunchIntent
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.isPathOnSD
import org.fossify.commons.extensions.showErrorToast
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.isRPlus
import org.fossify.voicerecorder.BuildConfig
import org.fossify.voicerecorder.R
import org.fossify.voicerecorder.activities.SplashActivity
import org.fossify.voicerecorder.extensions.createDocumentFile
import org.fossify.voicerecorder.extensions.updateWidgets
import org.fossify.voicerecorder.helpers.CANCEL_RECORDING
import org.fossify.voicerecorder.helpers.Config
import org.fossify.voicerecorder.helpers.GET_RECORDER_INFO
import org.fossify.voicerecorder.helpers.Naming
import org.fossify.voicerecorder.helpers.Profiles
import org.fossify.voicerecorder.helpers.RECORDING_PAUSED
import org.fossify.voicerecorder.helpers.RECORDING_RUNNING
import org.fossify.voicerecorder.helpers.RECORDING_STOPPED
import org.fossify.voicerecorder.helpers.TOGGLE_PAUSE
import org.fossify.voicerecorder.helpers.TOGGLE_TORCH
import org.fossify.voicerecorder.helpers.VIDEO_RECORDER_NOTIF_ID
import org.fossify.voicerecorder.helpers.refreshProfiles
import org.fossify.voicerecorder.models.Events
import org.greenrobot.eventbus.EventBus
import java.io.File
import java.util.Locale
import java.util.Timer
import java.util.TimerTask
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Headless Camera2 video recorder service.
 * Records directly to MediaRecorder's input Surface with no viewfinder or preview window.
 */
class VideoRecorderService : Service() {
    companion object {
        const val EXTRA_PROFILE = "profile"
        const val EXTRA_CAMERA = "camera"
        const val EXTRA_STOP = "stop"

        @Volatile var isRunning = false
        @Volatile var active = ""
        @Volatile var sessionName = ""
        @Volatile var activeCamera = "back"
        @Volatile var activeQuality = "720p"
        @Volatile var paused = false
        @Volatile var elapsed = 0
        @Volatile var torchOn = false
        @Volatile var hasFlash = false

        fun clock(): String = String.format(Locale.ROOT, "%02d:%02d", elapsed / 60, elapsed % 60)

        fun isAnyRecording(): Boolean = isRunning || RecorderService.isRunning
        fun anyPaused(): Boolean = if (isRunning) paused else RecorderService.paused
        fun activeClock(): String = if (isRunning) clock() else RecorderService.clock()
        fun activeProfileId(): String = if (isRunning) active else RecorderService.active
        fun activeSessionName(): String = if (isRunning) sessionName else RecorderService.sessionName
    }

    private var automate = false
    private var limit = 0
    private var useAudio = true
    private var useStabilize = true
    private var desiredFps = 30
    private var desiredBitrate = 0
    private var desiredQuality = "720"
    private val marks = mutableListOf<Int>()
    private lateinit var naming: Naming
    private var pattern = ""
    private var recordingPath = ""
    private var resultUri: Uri? = null
    private var outputPfd: ParcelFileDescriptor? = null

    private var duration = 0
    private var status = RECORDING_STOPPED
    private var durationTimer: Timer? = null
    private var mediaRecorder: MediaRecorder? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewBuilder: CaptureRequest.Builder? = null
    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var selectedFpsRange: Range<Int>? = null
    private val stopping = AtomicBoolean(false)
    private var discarded = false
    private var recorderStarted = false
    private var failed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val action = intent?.action.orEmpty()
        when {
            action == GET_RECORDER_INFO -> {
                if (isRunning) broadcastRecorderInfo()
            }
            action == TOGGLE_PAUSE -> if (isRunning && recorderStarted) togglePause()
            action == TOGGLE_TORCH -> if (isRunning && hasFlash) toggleTorch()
            action == CANCEL_RECORDING -> if (isRunning) cancelRecording()
            action == "mark" -> if (isRunning) {
                marks.add(elapsed)
                toast("Bookmark ${clock()}")
            }
            action == EXTRA_STOP -> stopSelf()
            else -> {
                if (RecorderService.isRunning) {
                    toast("Stop audio recording first")
                    if (!isRunning) stopSelf()
                    return START_NOT_STICKY
                }
                if (!isRunning) {
                    intent?.getStringExtra(EXTRA_PROFILE)?.let { Profiles(this).select(it) }
                    val cameraOverride = intent?.getStringExtra(EXTRA_CAMERA)
                    startVideoRecording(cameraOverride)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        stopAndFinalize(discard = discarded)
        broadcastStatus()
        isRunning = false
        paused = false
        torchOn = false
        hasFlash = false
        updateWidgets(false)
    }

    private fun startForegroundCompat(withMic: Boolean) {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or
                if (withMic) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            startForeground(VIDEO_RECORDER_NOTIF_ID, notification, type)
        } else {
            startForeground(VIDEO_RECORDER_NOTIF_ID, notification)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startVideoRecording(cameraOverride: String?) {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            EventBus.getDefault().post(Events.StartFailed("Grant camera permission to record video without a viewfinder."))
            toast("Grant camera permission first")
            stopSelf()
            return
        }

        val profiles = Profiles(this)
        val profileId = profiles.id
        val cfg = Config(this, profileId)
        active = profileId
        sessionName = profiles.name(profileId)
        automate = profiles.field("automate", "", profileId) == "yes"
        limit = profiles.field("limit", "0", profileId).toIntOrNull() ?: 0
        activeCamera = if (cameraOverride == "front" || cameraOverride == "back") {
            cameraOverride
        } else {
            profiles.cameraFacing(profileId)
        }
        desiredQuality = profiles.videoQuality(profileId)
        activeQuality = "${desiredQuality}p"
        desiredFps = profiles.videoFps(profileId)
        desiredBitrate = profiles.videoBitrate(profileId)
        val wantAudio = profiles.videoAudio(profileId)
        val hasMic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        useAudio = wantAudio && hasMic
        useStabilize = profiles.videoStabilize(profileId)
        torchOn = profiles.videoTorch(profileId) && activeCamera == "back"
        paused = false
        elapsed = 0
        duration = 0
        recorderStarted = false
        discarded = false
        failed = false
        stopping.set(false)
        marks.clear()
        isRunning = true

        try {
            // Must enter foreground immediately on Android 14+ before opening camera.
            startForegroundCompat(withMic = useAudio)
            updateWidgets(true)

            val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = selectCameraId(manager, activeCamera)
                ?: error("No matching $activeCamera camera found on this device")
            val characteristics = manager.getCameraCharacteristics(cameraId)
            val lensFacing = characteristics.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_BACK
            val sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            hasFlash = (characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) &&
                lensFacing == CameraCharacteristics.LENS_FACING_BACK
            if (!hasFlash) torchOn = false

            val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: error("Camera stream configuration unavailable")
            val outputSizes = map.getOutputSizes(MediaRecorder::class.java)
                ?.takeIf { it.isNotEmpty() }
                ?: error("No supported video recording sizes")
            val videoSize = pickVideoSize(outputSizes, desiredQuality)
            activeQuality = "${minOf(videoSize.width, videoSize.height)}p"

            val fpsRanges = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.filterNotNull().orEmpty()
            selectedFpsRange = pickFpsRange(fpsRanges, desiredFps)
            val effectiveFps = (selectedFpsRange?.upper ?: desiredFps).coerceIn(15, 60)

            // Prepare destination path / SAF file descriptor
            naming = Naming(sessionName, profiles.field("title", "", profileId), profiles.reserve())
            pattern = cfg.filenamePattern
            var folder = File(cfg.saveRecordingsFolder)
            for (part in profiles.field("sub", "", profileId).split('/').filter { it.isNotBlank() }) {
                folder = File(folder, naming.render(part))
                if (isRPlus() && !getDoesFilePathExistSdk30(folder.absolutePath)) {
                    createSAFDirectorySdk30(folder.absolutePath)
                }
            }
            if (!isRPlus()) folder.mkdirs()
            if (folder.path != cfg.saveRecordingsFolder) {
                val dirs = getSharedPreferences("recording-folders", 0)
                val root = cfg.saveRecordingsFolder
                dirs.edit().putStringSet(root, dirs.getStringSet(root, emptySet()).orEmpty() + folder.path).apply()
            }
            recordingPath = unique(folder, naming.render(pattern), "mp4").absolutePath
            resultUri = null
            outputPfd = null

            val recorder = createMediaRecorder()
            if (useAudio) {
                recorder.setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
            }
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)

            if (isRPlus()) {
                val fileUri = createDocumentFile(recordingPath) ?: error("Check the recording folder permission")
                resultUri = fileUri
                outputPfd = openWritableFd(fileUri) ?: error("Could not open video file for writing")
                recorder.setOutputFile(outputPfd!!.fileDescriptor)
            } else if (isPathOnSD(recordingPath)) {
                var document = getDocumentFile(recordingPath.getParentPath())
                document = document?.createFile("video/mp4", recordingPath.getFilenameFromPath())
                check(document != null) { "Failed to create video file on SD Card" }
                resultUri = document.uri
                outputPfd = openWritableFd(document.uri) ?: error("Could not open video file for writing")
                recorder.setOutputFile(outputPfd!!.fileDescriptor)
            } else {
                recorder.setOutputFile(recordingPath)
                resultUri = FileProvider.getUriForFile(
                    this, "${BuildConfig.APPLICATION_ID}.provider", File(recordingPath)
                )
            }

            val bitrate = if (desiredBitrate > 0) desiredBitrate else autoBitrate(videoSize, effectiveFps)
            recorder.setVideoEncodingBitRate(bitrate)
            recorder.setVideoFrameRate(effectiveFps)
            recorder.setVideoSize(videoSize.width, videoSize.height)
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            if (useAudio) {
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioEncodingBitRate(128_000)
                recorder.setAudioSamplingRate(48_000)
            }
            recorder.setOrientationHint(computeOrientationHint(lensFacing, sensorOrientation))
            recorder.prepare()
            mediaRecorder = recorder

            val thread = HandlerThread("RecordlyVideoCamera").apply { start() }
            cameraThread = thread
            val handler = Handler(thread.looper)
            cameraHandler = handler

            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (stopping.get()) {
                        camera.close()
                        return
                    }
                    cameraDevice = camera
                    startCaptureSession(camera, characteristics, recorder.surface, handler)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                    stopSelf()
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                    failAndStop("Camera error ($error). Make sure no other app is using the camera.")
                }
            }, handler)
        } catch (e: Exception) {
            val message = when (e) {
                is SecurityException -> "Check camera and microphone permissions, and reselect the save folder."
                else -> e.localizedMessage ?: "Could not start headless video recording."
            }
            failAndStop(message)
        }
    }

    private fun startCaptureSession(
        camera: CameraDevice,
        characteristics: CameraCharacteristics,
        recorderSurface: Surface,
        handler: Handler
    ) {
        try {
            val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                addTarget(recorderSurface)
                val afModes = characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: intArrayOf()
                if (CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_VIDEO in afModes) {
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                }
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                selectedFpsRange?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                if (useStabilize) {
                    val stabModes = characteristics.get(
                        CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES
                    ) ?: intArrayOf()
                    if (CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON in stabModes) {
                        set(
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                        )
                    }
                }
                if (hasFlash && torchOn) {
                    set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
                }
            }
            previewBuilder = requestBuilder

            val sessionCallback = object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (stopping.get()) {
                        runCatching { session.close() }
                        return
                    }
                    captureSession = session
                    try {
                        session.setRepeatingRequest(requestBuilder.build(), null, handler)
                        mediaRecorder?.start()
                        recorderStarted = true
                        status = RECORDING_RUNNING
                        duration = 0
                        elapsed = 0
                        broadcastRecorderInfo()
                        refreshProfiles(this@VideoRecorderService)
                        startForegroundCompat(withMic = useAudio)
                        durationTimer?.cancel()
                        durationTimer = Timer().apply {
                            scheduleAtFixedRate(object : TimerTask() {
                                override fun run() {
                                    if (status == RECORDING_RUNNING) {
                                        duration++
                                        elapsed = duration
                                        refreshProfiles(this@VideoRecorderService, true)
                                        broadcastDuration()
                                        if (limit > 0 && duration >= limit) {
                                            stopSelf()
                                        }
                                    }
                                }
                            }, 1000, 1000)
                        }
                    } catch (e: Exception) {
                        failAndStop(e.localizedMessage ?: "Failed to start video encoder.")
                    }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    failAndStop("Camera could not configure headless video session.")
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val executor = Executor { cmd -> handler.post(cmd) }
                val config = SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    listOf(OutputConfiguration(recorderSurface)),
                    executor,
                    sessionCallback
                )
                camera.createCaptureSession(config)
            } else {
                @Suppress("DEPRECATION")
                camera.createCaptureSession(listOf(recorderSurface), sessionCallback, handler)
            }
        } catch (e: Exception) {
            failAndStop(e.localizedMessage ?: "Failed to prepare camera session.")
        }
    }

    private fun togglePause() {
        try {
            if (status == RECORDING_RUNNING) {
                mediaRecorder?.pause()
                status = RECORDING_PAUSED
            } else if (status == RECORDING_PAUSED) {
                mediaRecorder?.resume()
                status = RECORDING_RUNNING
            }
            paused = status == RECORDING_PAUSED
            refreshProfiles(this)
            broadcastStatus()
            startForegroundCompat(withMic = useAudio)
        } catch (e: Exception) {
            showErrorToast(e)
        }
    }

    private fun toggleTorch() {
        val builder = previewBuilder ?: return
        val session = captureSession ?: return
        val handler = cameraHandler ?: return
        torchOn = !torchOn
        try {
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (torchOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
            session.setRepeatingRequest(builder.build(), null, handler)
            refreshProfiles(this)
            startForegroundCompat(withMic = useAudio)
        } catch (e: Exception) {
            torchOn = !torchOn
            toast("Torch unavailable")
        }
    }

    private fun cancelRecording() {
        discarded = true
        stopSelf()
    }

    private fun failAndStop(reason: String) {
        failed = true
        discarded = true
        EventBus.getDefault().post(Events.StartFailed(reason))
        toast(reason)
        stopSelf()
    }

    private fun stopAndFinalize(discard: Boolean) {
        if (!stopping.compareAndSet(false, true)) return
        durationTimer?.cancel()
        durationTimer = null
        status = RECORDING_STOPPED

        val session = captureSession
        captureSession = null
        runCatching { session?.stopRepeating() }
        runCatching { session?.abortCaptures() }
        runCatching { session?.close() }

        val recorder = mediaRecorder
        mediaRecorder = null
        var stoppedCleanly = false
        if (recorder != null) {
            if (recorderStarted) {
                stoppedCleanly = runCatching { recorder.stop() }.isSuccess
            }
            runCatching { recorder.release() }
        }
        recorderStarted = false

        val device = cameraDevice
        cameraDevice = null
        runCatching { device?.close() }

        runCatching { outputPfd?.close() }
        outputPfd = null

        val thread = cameraThread
        cameraThread = null
        cameraHandler = null
        runCatching { thread?.quitSafely() }

        if (discard || !stoppedCleanly) {
            deletePartialFile()
            if (!discard && !failed) {
                toast(R.string.recording_too_short)
            }
            EventBus.getDefault().post(Events.RecordingCompleted())
            return
        }

        val seconds = duration
        val savedProfile = sessionName
        val savedCamera = activeCamera
        val savedMarks = marks.toList()
        ensureBackgroundThread {
            try {
                val file = File(recordingPath)
                if ("{duration}" in pattern) runCatching {
                    val dest = unique(file.parentFile!!, naming.render(pattern, seconds), "mp4")
                    if (isRPlus() || isPathOnSD(recordingPath)) {
                        resultUri = DocumentsContract.renameDocument(contentResolver, resultUri!!, dest.name)
                            ?: return@runCatching
                    } else {
                        if (!file.renameTo(dest)) return@runCatching
                        resultUri = FileProvider.getUriForFile(
                            this, "${BuildConfig.APPLICATION_ID}.provider", dest
                        )
                    }
                    recordingPath = dest.path
                }
                val uri = resultUri ?: return@ensureBackgroundThread
                val actualName = if (!isRPlus() && !isPathOnSD(recordingPath)) null else {
                    DocumentFile.fromSingleUri(this, uri)?.name
                }
                if (!actualName.isNullOrEmpty()) recordingPath = File(file.parentFile, actualName).path
                val size = contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
                if (size <= 0L) {
                    toast(R.string.recording_too_short)
                    return@ensureBackgroundThread
                }
                if (savedMarks.isNotEmpty()) {
                    getSharedPreferences("bookmarks", 0).edit()
                        .putString(if (isRPlus()) uri.toString() else recordingPath, savedMarks.joinToString(","))
                        .apply()
                }
                if (automate) {
                    sendBroadcast(
                        Intent("org.fossify.voicerecorder.RECORDING_SAVED")
                            .setPackage("com.llamalab.automate")
                            .putExtra("filename", File(recordingPath).name)
                            .putExtra("path", recordingPath)
                            .putExtra("profile", savedProfile)
                            .putExtra("media", "video")
                            .putExtra("camera", savedCamera)
                    )
                }
                toast("Video saved")
                EventBus.getDefault().post(Events.RecordingSaved(uri))
                MediaScannerConnection.scanFile(this, arrayOf(recordingPath), arrayOf("video/mp4"), null)
            } catch (e: Exception) {
                showErrorToast(e)
            } finally {
                EventBus.getDefault().post(Events.RecordingCompleted())
            }
        }
    }

    private fun deletePartialFile() {
        if (recordingPath.isEmpty() && resultUri == null) return
        runCatching {
            if (isRPlus() || isPathOnSD(recordingPath)) {
                resultUri?.let { DocumentsContract.deleteDocument(contentResolver, it) }
            } else if (recordingPath.isNotEmpty()) {
                File(recordingPath).delete()
            }
        }
    }

    private fun createMediaRecorder(): MediaRecorder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
    }

    private fun openWritableFd(uri: Uri): ParcelFileDescriptor? {
        return runCatching { contentResolver.openFileDescriptor(uri, "rw") }.getOrNull()
            ?: runCatching { contentResolver.openFileDescriptor(uri, "w") }.getOrNull()
    }

    private fun selectCameraId(manager: CameraManager, facing: String): String? {
        val wanted = if (facing == "front") CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        for (id in manager.cameraIdList) {
            val chars = manager.getCameraCharacteristics(id)
            if (chars.get(CameraCharacteristics.LENS_FACING) == wanted) return id
        }
        return manager.cameraIdList.firstOrNull()
    }

    private fun pickVideoSize(sizes: Array<Size>, quality: String): Size {
        val targetShort = when (quality) {
            "480" -> 480
            "1080" -> 1080
            "2160" -> 2160
            else -> 720
        }
        // Prefer standard landscape sizes with aspect ratio near 16:9 and short edge closest to target.
        return sizes.minByOrNull { size ->
            val shortEdge = minOf(size.width, size.height)
            val longEdge = maxOf(size.width, size.height)
            val ratioPenalty = abs((longEdge.toDouble() / shortEdge.coerceAtLeast(1)) - (16.0 / 9.0)) * 400
            val edgeDiff = abs(shortEdge - targetShort)
            val exceedPenalty = if (shortEdge > targetShort) 250 else 0
            edgeDiff + ratioPenalty + exceedPenalty
        } ?: Size(1280, 720)
    }

    private fun pickFpsRange(ranges: List<Range<Int>>, desired: Int): Range<Int>? {
        if (ranges.isEmpty()) return null
        val exact = ranges.filter { it.lower == desired && it.upper == desired }
        if (exact.isNotEmpty()) return exact.first()
        val containing = ranges.filter { desired in it.lower..it.upper }
        if (containing.isNotEmpty()) return containing.maxByOrNull { it.lower }
        return ranges.minByOrNull { abs(it.upper - desired) }
    }

    private fun autoBitrate(size: Size, fps: Int): Int {
        val pixels = size.width * size.height
        val base = when {
            pixels >= 3840 * 2160 -> 24_000_000
            pixels >= 1920 * 1080 -> 10_000_000
            pixels >= 1280 * 720 -> 5_000_000
            else -> 2_500_000
        }
        return if (fps >= 50) (base * 1.4).toInt() else base
    }

    private fun computeOrientationHint(lensFacing: Int, sensorOrientation: Int): Int {
        val displayRotation = runCatching {
            val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            dm.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
        }.getOrNull() ?: runCatching {
            @Suppress("DEPRECATION")
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay?.rotation
        }.getOrNull() ?: Surface.ROTATION_0
        val degrees = when (displayRotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (lensFacing == CameraCharacteristics.LENS_FACING_FRONT) {
            (sensorOrientation + degrees) % 360
        } else {
            (sensorOrientation - degrees + 360) % 360
        }
    }

    private fun unique(folder: File, base: String, ext: String): File {
        var index = 0
        while (true) {
            val suffix = if (index == 0) "" else "_$index"
            val file = File(folder, "$base$suffix.$ext")
            if (!file.exists() && !(isRPlus() && getDoesFilePathExistSdk30(file.path))) return file
            index++
        }
    }

    private fun buildNotification(): Notification {
        val channelId = "recordly_video_recorder"
        val label = getString(R.string.app_name)
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        NotificationChannel(channelId, "$label Video", NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(null, null)
            notificationManager.createNotificationChannel(this)
        }
        val camLabel = if (activeCamera == "front") "Front" else "Back"
        val stateText = if (status == RECORDING_PAUSED) "Paused" else "Recording"
        val text = "$stateText video · $camLabel · $activeQuality · No viewfinder"
        val pauseIntent = PendingIntent.getService(
            this,
            VIDEO_RECORDER_NOTIF_ID + 1,
            Intent(this, VideoRecorderService::class.java).setAction(TOGGLE_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            VIDEO_RECORDER_NOTIF_ID + 2,
            Intent(this, VideoRecorderService::class.java).setAction(EXTRA_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = PendingIntent.getActivity(
            this,
            VIDEO_RECORDER_NOTIF_ID,
            getLaunchIntent() ?: Intent(this, SplashActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("$label · $sessionName")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_start_recording_vector)
            .setContentIntent(openIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setSound(null)
            .setOngoing(true)
            .addAction(0, if (status == RECORDING_PAUSED) "Resume" else "Pause", pauseIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun broadcastDuration() {
        EventBus.getDefault().post(Events.RecordingDuration(duration))
    }

    private fun broadcastStatus() {
        EventBus.getDefault().post(Events.RecordingStatus(status))
    }

    private fun broadcastRecorderInfo() {
        broadcastDuration()
        broadcastStatus()
    }
}
