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
        "Pinned recorder  ·  1×1" to "Select one profile when placing the widget. Tap it to start and stop.",
        "Profile switcher  ·  4×1" to "Use the arrows to change profiles, then tap Rec.",
        "Recording controls  ·  4×2" to "Record, pause, resume and mark a timestamp. Tap Stop to save.",
        "Profile dashboard  ·  4×2" to "Create your profiles first, then choose up to four when placing the widget.",
        "Quick Settings tile" to "Swipe down twice, tap Edit and add Record audio. Tap the tile to start or stop."
    )
    AlertDialog.Builder(this).setTitle("Widgets and Quick Settings")
        .setItems(items.map { it.first }.toTypedArray()) { _, index ->
            val tile = index == items.lastIndex
            val steps = if (tile) "" else
                "Touch and hold an empty spot on your home screen. Open Widgets, find Recordly and drag this widget onto the screen.\n\n"
            val detail = AlertDialog.Builder(this).setTitle(items[index].first)
                .setMessage(steps + items[index].second)
                .setNegativeButton(android.R.string.ok, null)
            if (tile && Build.VERSION.SDK_INT >= 33) {
                detail.setPositiveButton("Add tile") { _, _ ->
                    getSystemService(StatusBarManager::class.java).requestAddTileService(
                        ComponentName(this, RecordTile::class.java), "Record audio",
                        Icon.createWithResource(this, R.drawable.ic_start_recording_vector),
                        mainExecutor
                    ) { result ->
                        val text = when (result) {
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Tile added"
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Tile already added"
                            else -> "You can also add Record audio in Quick Settings → Edit."
                        }
                        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
            detail.show()
        }.setNegativeButton(android.R.string.cancel,null).show()
}
