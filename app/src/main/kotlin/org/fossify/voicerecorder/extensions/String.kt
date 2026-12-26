package org.fossify.voicerecorder.extensions

fun String?.isAudioMimeType(): Boolean {
    return this?.startsWith("audio") == true
}

fun String?.isVideoMimeType(): Boolean {
    return this?.startsWith("video") == true
}
