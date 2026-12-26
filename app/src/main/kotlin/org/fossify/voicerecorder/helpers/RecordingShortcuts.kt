package org.fossify.voicerecorder.helpers

import android.app.Activity
import android.app.AlertDialog
import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import org.fossify.voicerecorder.R

fun Activity.showRecordingShortcuts() {
    val items = listOf(
        "Pinned recorder  ·  1×1" to "Select one audio or video profile when placing the widget. Tap it to start and stop.",
        "Profile switcher  ·  4×1" to "Use the arrows to change profiles, then tap Rec.",
        "Recording controls  ·  4×2" to "Record, pause, resume and mark a timestamp. Tap Stop to save.",
        "Profile dashboard  ·  4×2" to "Create your profiles first, then choose up to four when placing the widget.",
        "Quick video  ·  2×1" to "Start headless back or front camera video recording with no viewfinder opened. Switches to Stop, Timer, Pause and Mark while recording.",
        "Custom bar  ·  4×1" to "Build your own 1–5 button bar inside Widget studio → Custom Bar Builder. Mix audio, back/front video, profiles, pause, mark, timer, level meter and torch.",
        "Custom + switcher  ·  4×2" to "Your 5-slot custom bar on top, with a profile switcher and smart video/lens/torch button on the bottom. Enable 'cycle audio profiles only' in Widget studio to switch only audio profiles.",
        "Audio + Video  ·  4×2" to "Separate Audio, Back video, Front video, and Open/Pause/Resume buttons on top (opens Recordly when idle, pauses/resumes while recording), with just a full-width profile switcher on the bottom.",
        "Quick Settings: Record audio" to "Swipe down twice, tap Edit and add Record audio. Tap the tile to start or stop.",
        "Quick Settings: Record video" to "Swipe down twice, tap Edit and add Record video. Tap to start or stop headless back camera video with no viewfinder."
    )
    AlertDialog.Builder(this).setTitle("Widgets and Quick Settings")
        .setItems(items.map { it.first }.toTypedArray()) { _, index ->
            val isAudioTile = index == items.size - 2
            val isVideoTile = index == items.size - 1
            val isTile = isAudioTile || isVideoTile
            val steps = if (isTile) "" else
                "Touch and hold an empty spot on your home screen. Open Widgets, find Recordly and drag this widget onto the screen.\n\n"
            val detail = AlertDialog.Builder(this).setTitle(items[index].first)
                .setMessage(steps + items[index].second)
                .setNegativeButton(android.R.string.ok, null)
            if (isTile && Build.VERSION.SDK_INT >= 33) {
                val cls = if (isVideoTile) VideoTile::class.java else RecordTile::class.java
                val label = if (isVideoTile) "Record video" else "Record audio"
                detail.setPositiveButton("Add tile") { _, _ ->
                    getSystemService(StatusBarManager::class.java).requestAddTileService(
                        ComponentName(this, cls), label,
                        Icon.createWithResource(this, R.drawable.ic_start_recording_vector),
                        mainExecutor
                    ) { result ->
                        val text = when (result) {
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Tile added"
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Tile already added"
                            else -> "You can also add $label in Quick Settings → Edit."
                        }
                        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
            detail.show()
        }.setNegativeButton(android.R.string.cancel, null).show()
}
