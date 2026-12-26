package org.fossify.voicerecorder.extensions

import androidx.documentfile.provider.DocumentFile

fun DocumentFile.isAudioRecording(): Boolean {
    return type.isAudioMimeType() && !name.isNullOrEmpty() && !name!!.startsWith(".")
}

fun DocumentFile.isVideoRecording(): Boolean {
    return type.isVideoMimeType() && !name.isNullOrEmpty() && !name!!.startsWith(".")
}

fun DocumentFile.isMediaRecording(): Boolean {
    return isAudioRecording() || isVideoRecording()
}

fun DocumentFile.isTrashedMediaStoreRecording(): Boolean {
    return (type.isAudioMimeType() || type.isVideoMimeType()) && !name.isNullOrEmpty() && name!!.startsWith(".trashed-")
}
