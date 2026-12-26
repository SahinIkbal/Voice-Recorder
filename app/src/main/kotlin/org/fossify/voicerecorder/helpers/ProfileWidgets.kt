package org.fossify.voicerecorder.helpers

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.graphics.Typeface
import android.os.Build
import android.service.quicksettings.*
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import org.fossify.voicerecorder.R
import org.fossify.voicerecorder.activities.*
import org.fossify.voicerecorder.services.RecorderService as RS
import org.fossify.voicerecorder.services.VideoRecorderService as VS

open class ProfileWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val kind = WidgetKind.entries.firstOrNull { it.provider == javaClass }
        val explicit = if (kind != null) ids.map { WidgetTarget(kind, it) } else emptyList()
        refreshProfiles(context, extraTargets = explicit)
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) {
        val kind = WidgetKind.entries.firstOrNull { it.provider == javaClass }
        val explicit = if (kind != null) listOf(WidgetTarget(kind, id)) else emptyList()
        refreshProfiles(context, extraTargets = explicit)
    }
    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { WidgetStyle.save(context, it, null); Profiles(context).prefs.edit().remove("widget$it").apply() }
    }
}
class PinWidget : ProfileWidget()
class SwitchWidget : ProfileWidget()
class ControlWidget : ProfileWidget()
class BoardWidget : ProfileWidget()
class VideoWidget : ProfileWidget()
class CustomWidget : ProfileWidget()
class CustomDockWidget : ProfileWidget()
class HubWidget : ProfileWidget()

private fun Context.command(action: String) = Intent(this, BackgroundRecordActivity::class.java).setAction(action)
private fun Context.click(intent: Intent) = PendingIntent.getActivity(
    this, intent.action?.hashCode() ?: 22, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
)

enum class WidgetKind(val provider: Class<out ProfileWidget>, val layout: Int, val title: String, val rows: Int) {
    SWITCH(SwitchWidget::class.java, R.layout.widget_switch, "Switcher", 1),
    CONTROL(ControlWidget::class.java, R.layout.widget_control, "Controls", 2),
    PIN(PinWidget::class.java, R.layout.widget_pin, "Pinned", 1),
    BOARD(BoardWidget::class.java, R.layout.widget_board, "Dashboard", 2),
    VIDEO(VideoWidget::class.java, R.layout.widget_video, "Video", 1),
    CUSTOM(CustomWidget::class.java, R.layout.widget_custom, "Custom", 1),
    CUSTOM_SWITCH(CustomDockWidget::class.java, R.layout.widget_custom_switch, "Custom+", 2),
    HUB(HubWidget::class.java, R.layout.widget_hub, "Audio+Vid", 2)
}

data class WidgetTarget(val kind: WidgetKind, val id: Int)

fun placedWidgets(c: Context): List<WidgetTarget> {
    val manager = AppWidgetManager.getInstance(c) ?: return emptyList()
    return WidgetKind.entries.flatMap { kind ->
        manager.getAppWidgetIds(ComponentName(c, kind.provider)).map { WidgetTarget(kind, it) }
    }
}

fun refreshProfiles(c: Context, tick: Boolean = false, extraTargets: List<WidgetTarget> = emptyList()) {
    val manager = AppWidgetManager.getInstance(c) ?: return
    val targets = (placedWidgets(c) + extraTargets).distinctBy { it.id }
    for (target in targets) {
        if (tick && target.kind != WidgetKind.CONTROL && target.kind != WidgetKind.VIDEO && target.kind != WidgetKind.CUSTOM && target.kind != WidgetKind.CUSTOM_SWITCH) continue
        runCatching {
            val bounds = manager.getAppWidgetOptions(target.id)
            val height = bounds.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val rowHeight = if (height > 0) height / target.kind.rows else 52
            manager.updateAppWidget(target.id, renderWidget(c, target, WidgetStyle.load(c, target.id), rowHeight))
        }.onFailure { err ->
            android.util.Log.e("RecordlyWidget", "Failed to update ${target.kind} #${target.id}", err)
        }
    }
    if (!tick) {
        runCatching { TileService.requestListeningState(c, ComponentName(c, RecordTile::class.java)) }
        runCatching { TileService.requestListeningState(c, ComponentName(c, VideoTile::class.java)) }
    }
}

private fun styledText(raw: String, style: WidgetStyle): CharSequence {
    val text = if (style.allCaps) raw.uppercase() else raw
    return when (style.fontWeight) {
        2 -> SpannableString(text).apply {
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        3 -> SpannableString(text).apply {
            setSpan(TypefaceSpan("monospace"), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        else -> text
    }
}

fun customSlotLabel(key: String, p: Profiles): String = when {
    key == "audio" -> "Audio Rec"
    key == "video_back" -> "Video (Back)"
    key == "video_front" -> "Video (Front)"
    key == "pause" -> "Pause / Resume"
    key == "mark" -> "Bookmark"
    key == "elapsed" -> "Elapsed Clock"
    key == "level" -> "Level Meter"
    key == "prev" -> "Prev Profile"
    key == "next" -> "Next Profile"
    key == "prev_audio" -> "Prev Audio Profile"
    key == "next_audio" -> "Next Audio Profile"
    key == "pick" -> "Profile Picker"
    key == "cam_flip" -> "Flip Camera (Back/Front)"
    key == "mode_toggle" -> "Toggle Audio/Video"
    key == "torch" -> "Torch Toggle"
    key == "open" -> "Open Recordly"
    key == "none" -> "Empty (Hidden)"
    key.startsWith("profile:") -> {
        val ref = key.substringAfter(":")
        if (ref in p.ids) "Profile · ${p.name(ref)}" else "Profile (missing)"
    }
    else -> key
}

/**
 * Preview and home screen share every visual decision. Previews never create PendingIntents.
 * [previewState]: null = live, 0 = idle, 1 = recording, 2 = paused.
 */
fun renderWidget(
    c: Context,
    target: WidgetTarget,
    style: WidgetStyle,
    rowHeight: Int,
    previewState: Int? = null
): RemoteViews {
    val p = Profiles(c)
    val preview = previewState != null
    val audioRunning = if (preview) previewState!! > 0 && target.kind != WidgetKind.VIDEO else RS.isRunning
    val videoRunning = if (preview) previewState!! > 0 && target.kind == WidgetKind.VIDEO else VS.isRunning
    val running = audioRunning || videoRunning
    val active = if (preview) p.id else VS.activeProfileId()
    val paused = if (preview) previewState == 2 else VS.anyPaused()
    val clockText = if (!running) "00:00" else if (preview) "01:28" else VS.activeClock()
    val levelValue = if (preview) 4 else if (audioRunning) RS.level else 0

    val views = RemoteViews(c.packageName, target.kind.layout)
    val refs = p.prefs.getString("widget${target.id}", "").orEmpty().split(",").filter { it in p.ids }
    val shape = intArrayOf(R.drawable.panel_0, R.drawable.panel_8, R.drawable.panel_16, R.drawable.panel_48)[style.radius]
    val border1 = intArrayOf(R.drawable.border_0_1, R.drawable.border_8_1, R.drawable.border_16_1, R.drawable.border_48_1)[style.radius]
    val border2 = intArrayOf(R.drawable.border_0_2, R.drawable.border_8_2, R.drawable.border_16_2, R.drawable.border_48_2)[style.radius]
    val visibleHeight = intArrayOf(30, 42, 1000)[style.height]
    val density = c.resources.displayMetrics.density
    val inset = (((rowHeight - visibleHeight) / 2).coerceAtLeast(2) * density).toInt()
    val gapPx = (style.gap * density).toInt()

    // Outer container card
    if (style.containerOpacity > 0) {
        views.setViewVisibility(R.id.bg_root, View.VISIBLE)
        views.setImageViewResource(R.id.bg_root, shape)
        views.setInt(R.id.bg_root, "setColorFilter", style.containerColor)
        views.setInt(R.id.bg_root, "setImageAlpha", (style.containerOpacity * 255 / 100).coerceIn(0, 255))
        val pad = (style.containerPadding * density).toInt()
        views.setViewPadding(R.id.widget_rows, pad, pad, pad, pad)
    } else {
        views.setViewVisibility(R.id.bg_root, View.GONE)
        views.setViewPadding(R.id.widget_rows, 0, 0, 0, 0)
    }

    val startLabel = if (style.iconsOnly) style.startIcon() else style.start
    val baseStop = if (style.iconsOnly) style.stopIcon() else style.stop
    val stopLabel = if (style.stopHint && running) "$baseStop $clockText" else baseStop
    val vStart = if (style.iconsOnly) style.videoIcon() else style.videoStart
    val vStop = if (style.stopHint && videoRunning) {
        "${if (style.iconsOnly) style.stopIcon() else style.videoStop} $clockText"
    } else if (style.iconsOnly) style.stopIcon() else style.videoStop

    fun profileDisplay(ref: String): String {
        val icon = p.field("icon", if (p.isVideo(ref)) "🎥" else "🎙", ref)
        val name = p.name(ref)
        return when {
            style.iconsOnly -> icon
            style.showIcon && style.showName -> "$icon $name"
            style.showName -> name
            style.showIcon -> icon
            else -> name
        }
    }

    fun hide(cellId: Int) {
        views.setViewVisibility(cellId, View.GONE)
    }

    fun cell(
        cellId: Int,
        view: Int,
        bg: Int,
        bd: Int,
        text: String,
        action: String,
        color: Int = style.surface,
        description: String = text
    ) {
        views.setViewVisibility(cellId, View.VISIBLE)
        views.setImageViewResource(bg, shape)

        val bgAlpha = when (style.buttonStyle) {
            1 -> (style.opacity * 255 / 100 * 30 / 100).coerceIn(18, 120)
            2, 3 -> 0
            else -> (style.opacity * 255 / 100).coerceIn(0, 255)
        }
        views.setInt(bg, "setColorFilter", color)
        views.setInt(bg, "setImageAlpha", bgAlpha)

        val effectiveBorderWidth = when {
            style.buttonStyle == 2 -> style.borderWidth.coerceAtLeast(1)
            style.buttonStyle == 3 -> 0
            else -> style.borderWidth
        }
        if (effectiveBorderWidth > 0) {
            views.setViewVisibility(bd, View.VISIBLE)
            views.setImageViewResource(bd, if (effectiveBorderWidth >= 2) border2 else border1)
            val bdColor = if (style.borderColorMode == 1) style.borderColor else {
                if (style.buttonStyle == 0) ColorUtils.blendARGB(color, 0xffffffff.toInt(), 0.25f) else color
            }
            views.setInt(bd, "setColorFilter", bdColor)
            val bdAlpha = if (style.buttonStyle == 2) 235 else 185
            views.setInt(bd, "setImageAlpha", bdAlpha)
        } else {
            views.setViewVisibility(bd, View.GONE)
        }

        if (Build.VERSION.SDK_INT >= 31 && style.height != 2) {
            views.setViewLayoutHeight(bg, visibleHeight.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutHeight(bd, visibleHeight.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            views.setViewPadding(bg, gapPx, 0, gapPx, 0)
            views.setViewPadding(bd, gapPx, 0, gapPx, 0)
        } else {
            views.setViewPadding(bg, gapPx, inset, gapPx, inset)
            views.setViewPadding(bd, gapPx, inset, gapPx, inset)
        }

        val resolvedTextColor = when {
            style.textColorMode == 1 -> style.textColor
            style.buttonStyle == 1 || style.buttonStyle == 2 || style.buttonStyle == 3 -> {
                if (ColorUtils.calculateLuminance(color) < 0.2) {
                    ColorUtils.blendARGB(color, 0xffffffff.toInt(), 0.55f)
                } else {
                    color
                }
            }
            else -> if (ColorUtils.calculateLuminance(color) > 0.36) 0xff0b1523.toInt() else 0xffffffff.toInt()
        }

        views.setTextViewText(view, styledText(text, style))
        views.setTextColor(view, resolvedTextColor)
        views.setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_SP, style.font.toFloat())
        views.setContentDescription(view, description)

        if (!preview) {
            val intent = if (action == "pick") {
                Intent(c, ProfilesActivity::class.java).putExtra("pick", true)
            } else {
                c.command(action)
            }
            views.setOnClickPendingIntent(view, c.click(intent))
        }
    }

    fun activeColor() = if (paused) style.pausedColor else style.active
    fun profileSurface(ref: String) = if (style.profileColor) p.color(ref) else style.surface

    fun pin(cellId: Int, view: Int, bg: Int, bd: Int, ref: String?) {
        if (ref == null) {
            cell(cellId, view, bg, bd, "+", "pick", description = "Choose profile")
            return
        }
        val isActive = running && active == ref
        val isVid = p.isVideo(ref)
        val display = profileDisplay(ref)
        val label = when {
            isActive -> if (isVid) vStop else stopLabel
            running -> display
            style.iconsOnly -> display
            target.kind == WidgetKind.PIN && !style.showName && !style.showIcon -> if (isVid) vStart else startLabel
            target.kind == WidgetKind.PIN -> display
            else -> "${if (isVid) vStart else startLabel}  $display"
        }
        val action = if (isActive) "stop" else if (running) "pick" else "record:$ref"
        val idleColor = if (style.profileColor) p.color(ref) else if (isVid) style.videoAccent else style.accent
        val color = if (isActive) activeColor() else idleColor
        cell(
            cellId, view, bg, bd, label, action, color,
            when {
                isActive -> "Stop recording"
                running -> "Choose profile"
                isVid -> "Record video with ${p.name(ref)}"
                else -> "Record audio with ${p.name(ref)}"
            }
        )
    }

    fun renderCustomSlot(slotIndex: Int, key: String) {
        val (cellId, viewId, bgId, bdId) = listOf(
            listOf(R.id.cell_slot0, R.id.w_slot0, R.id.bg_slot0, R.id.bd_slot0),
            listOf(R.id.cell_slot1, R.id.w_slot1, R.id.bg_slot1, R.id.bd_slot1),
            listOf(R.id.cell_slot2, R.id.w_slot2, R.id.bg_slot2, R.id.bd_slot2),
            listOf(R.id.cell_slot3, R.id.w_slot3, R.id.bg_slot3, R.id.bd_slot3),
            listOf(R.id.cell_slot4, R.id.w_slot4, R.id.bg_slot4, R.id.bd_slot4)
        )[slotIndex]

        when {
            key == "none" -> hide(cellId)
            key == "audio" -> {
                val activeHere = audioRunning
                cell(
                    cellId, viewId, bgId, bdId,
                    if (activeHere) stopLabel else startLabel,
                    if (activeHere) "stop" else "audio:${p.id}",
                    if (activeHere) activeColor() else style.accent,
                    if (activeHere) "Stop audio recording" else "Start audio recording"
                )
            }
            key == "video_back" -> {
                val activeHere = videoRunning && (if (preview) true else VS.activeCamera == "back")
                val lbl = if (activeHere) vStop else if (style.iconsOnly) style.videoIcon() else "$vStart B"
                cell(
                    cellId, viewId, bgId, bdId,
                    lbl,
                    if (activeHere) "stop" else "video:back",
                    if (activeHere) activeColor() else style.videoAccent,
                    if (activeHere) "Stop video recording" else "Record back video (no viewfinder)"
                )
            }
            key == "video_front" -> {
                val activeHere = videoRunning && !preview && VS.activeCamera == "front"
                val lbl = if (activeHere) vStop else if (style.iconsOnly) "🤳" else "$vStart F"
                cell(
                    cellId, viewId, bgId, bdId,
                    lbl,
                    if (activeHere) "stop" else "video:front",
                    if (activeHere) activeColor() else ColorUtils.blendARGB(style.videoAccent, 0xffff897d.toInt(), 0.35f),
                    if (activeHere) "Stop video recording" else "Record front video (no viewfinder)"
                )
            }
            key == "pause" -> {
                if (!running) {
                    cell(
                        cellId, viewId, bgId, bdId,
                        if (style.iconsOnly) "↗" else "Open",
                        "open", style.surface, "Open Recordly"
                    )
                } else {
                    val lbl = if (style.iconsOnly) {
                        if (paused) style.resumeIcon() else style.pauseIcon()
                    } else {
                        if (paused) style.resume else style.pause
                    }
                    cell(
                        cellId, viewId, bgId, bdId, lbl,
                        TOGGLE_PAUSE,
                        if (paused) style.pausedColor else style.surface,
                        if (paused) "Resume" else "Pause"
                    )
                }
            }
            key == "mark" -> cell(
                cellId, viewId, bgId, bdId,
                if (style.iconsOnly) style.markIcon() else style.mark,
                if (running) "mark" else "pick",
                style.surface, "Bookmark"
            )
            key == "elapsed" -> cell(cellId, viewId, bgId, bdId, clockText, "pick", style.surface, "Elapsed time")
            key == "level" -> cell(
                cellId, viewId, bgId, bdId,
                if (audioRunning) style.formatMeter(levelValue) else if (videoRunning) "REC" else "—",
                "pick", style.surface, "Level meter"
            )
            key == "prev" -> cell(cellId, viewId, bgId, bdId, "‹", "prev", style.surface, "Previous profile")
            key == "next" -> cell(cellId, viewId, bgId, bdId, "›", "next", style.surface, "Next profile")
            key == "prev_audio" -> cell(cellId, viewId, bgId, bdId, "‹", "prev_audio", style.surface, "Previous audio profile")
            key == "next_audio" -> cell(cellId, viewId, bgId, bdId, "›", "next_audio", style.surface, "Next audio profile")
            key == "cam_flip" -> {
                val front = p.cameraFacing(p.id) == "front"
                val lbl = if (style.iconsOnly) (if (front) "🤳" else "📷") else if (front) "Front" else "Back"
                cell(cellId, viewId, bgId, bdId, lbl, "cam_flip", style.videoAccent, "Switch camera lens")
            }
            key == "mode_toggle" -> {
                val isVid = p.isVideo(p.id)
                val lbl = if (style.iconsOnly) (if (isVid) "🎥" else "🎙") else if (isVid) "Video" else "Audio"
                cell(cellId, viewId, bgId, bdId, lbl, "mode_toggle", if (isVid) style.videoAccent else style.accent, "Toggle audio/video mode")
            }
            key == "pick" -> {
                val chevron = if (style.showChevron) " ▾" else ""
                cell(cellId, viewId, bgId, bdId, "${profileDisplay(p.id)}$chevron", "pick", profileSurface(p.id), "Switch profile")
            }
            key == "torch" -> {
                val on = if (preview) false else VS.torchOn
                cell(
                    cellId, viewId, bgId, bdId,
                    if (style.iconsOnly) "⚡" else if (on) "Torch ON" else "Torch",
                    if (videoRunning) TOGGLE_TORCH else "pick",
                    if (on) style.pausedColor else style.surface,
                    "Toggle torch"
                )
            }
            key == "open" -> cell(
                cellId, viewId, bgId, bdId,
                if (style.iconsOnly) "↗" else "App",
                "open", style.surface, "Open Recordly"
            )
            key.startsWith("profile:") -> {
                val ref = key.substringAfter(":")
                pin(cellId, viewId, bgId, bdId, ref.takeIf { it in p.ids })
            }
            else -> hide(cellId)
        }
    }

    when (target.kind) {
        WidgetKind.PIN -> pin(R.id.cell_pin, R.id.w_pin, R.id.bg_pin, R.id.bd_pin, refs.firstOrNull() ?: if (preview) p.id else null)
        WidgetKind.BOARD -> {
            val all = (refs + p.ids).distinct()
            val cells = listOf(
                listOf(R.id.cell_slot0, R.id.w_slot0, R.id.bg_slot0, R.id.bd_slot0),
                listOf(R.id.cell_slot1, R.id.w_slot1, R.id.bg_slot1, R.id.bd_slot1),
                listOf(R.id.cell_slot2, R.id.w_slot2, R.id.bg_slot2, R.id.bd_slot2),
                listOf(R.id.cell_slot3, R.id.w_slot3, R.id.bg_slot3, R.id.bd_slot3)
            )
            cells.forEachIndexed { i, (cid, v, bg, bd) -> pin(cid, v, bg, bd, all.getOrNull(i)) }
        }
        WidgetKind.VIDEO -> {
            val backActive = videoRunning && (if (preview) true else VS.activeCamera == "back")
            val frontActive = videoRunning && !preview && VS.activeCamera == "front"
            if (videoRunning) {
                cell(
                    R.id.cell_v_back, R.id.w_v_back, R.id.bg_v_back, R.id.bd_v_back,
                    vStop, "stop", activeColor(), "Stop video recording"
                )
                cell(
                    R.id.cell_v_front, R.id.w_v_front, R.id.bg_v_front, R.id.bd_v_front,
                    clockText, "pick", style.surface, "Video elapsed time"
                )
                val pauseText = if (style.iconsOnly) {
                    if (paused) style.resumeIcon() else style.pauseIcon()
                } else if (paused) style.resume else style.pause
                cell(
                    R.id.cell_v_pause, R.id.w_v_pause, R.id.bg_v_pause, R.id.bd_v_pause,
                    pauseText, TOGGLE_PAUSE, if (paused) style.pausedColor else style.surface, "Pause or resume video"
                )
                cell(
                    R.id.cell_v_mark, R.id.w_v_mark, R.id.bg_v_mark, R.id.bd_v_mark,
                    if (style.iconsOnly) style.markIcon() else style.mark, "mark", style.surface, "Bookmark video"
                )
            } else {
                val backLbl = if (style.iconsOnly) "${style.videoIcon()} B" else "$vStart Back"
                val frontLbl = if (style.iconsOnly) "🤳 F" else "$vStart Front"
                cell(
                    R.id.cell_v_back, R.id.w_v_back, R.id.bg_v_back, R.id.bd_v_back,
                    backLbl, "video:back",
                    if (backActive) activeColor() else style.videoAccent,
                    "Record back camera video without viewfinder"
                )
                cell(
                    R.id.cell_v_front, R.id.w_v_front, R.id.bg_v_front, R.id.bd_v_front,
                    frontLbl, "video:front",
                    if (frontActive) activeColor() else ColorUtils.blendARGB(style.videoAccent, 0xffff897d.toInt(), 0.35f),
                    "Record front camera video without viewfinder"
                )
                hide(R.id.cell_v_pause)
                hide(R.id.cell_v_mark)
            }
        }
        WidgetKind.HUB -> {
            val backActive = videoRunning && (if (preview) false else VS.activeCamera == "back")
            val frontActive = videoRunning && !preview && VS.activeCamera == "front"
            cell(
                R.id.cell_h_audio, R.id.w_h_audio, R.id.bg_h_audio, R.id.bd_h_audio,
                if (audioRunning) stopLabel else if (style.iconsOnly) style.startIcon() else "Audio",
                if (audioRunning) "stop" else "audio:${p.id}",
                if (audioRunning) activeColor() else style.accent,
                if (audioRunning) "Stop audio recording" else "Start audio recording"
            )
            cell(
                R.id.cell_h_back, R.id.w_h_back, R.id.bg_h_back, R.id.bd_h_back,
                if (backActive) vStop else if (style.iconsOnly) "${style.videoIcon()} B" else "Back",
                if (backActive) "stop" else "video:back",
                if (backActive) activeColor() else style.videoAccent,
                if (backActive) "Stop back video" else "Record back video (no viewfinder)"
            )
            cell(
                R.id.cell_h_front, R.id.w_h_front, R.id.bg_h_front, R.id.bd_h_front,
                if (frontActive) vStop else if (style.iconsOnly) "🤳 F" else "Front",
                if (frontActive) "stop" else "video:front",
                if (frontActive) activeColor() else ColorUtils.blendARGB(style.videoAccent, 0xffff897d.toInt(), 0.35f),
                if (frontActive) "Stop front video" else "Record front video (no viewfinder)"
            )
            if (!running) {
                cell(
                    R.id.cell_h_pause, R.id.w_h_pause, R.id.bg_h_pause, R.id.bd_h_pause,
                    if (style.iconsOnly) "↗" else "Open",
                    "open", style.surface, "Open Recordly"
                )
            } else {
                val pauseLbl = if (style.iconsOnly) {
                    if (paused) style.resumeIcon() else style.pauseIcon()
                } else {
                    if (paused) style.resume else style.pause
                }
                cell(
                    R.id.cell_h_pause, R.id.w_h_pause, R.id.bg_h_pause, R.id.bd_h_pause,
                    pauseLbl, TOGGLE_PAUSE,
                    if (paused) style.pausedColor else style.surface,
                    if (paused) "Resume" else "Pause"
                )
            }
            val prevAction = if (style.customSwitchAudioOnly) "prev_audio" else "prev"
            val nextAction = if (style.customSwitchAudioOnly) "next_audio" else "next"
            if (style.showArrows) {
                cell(R.id.cell_prev, R.id.w_prev, R.id.bg_prev, R.id.bd_prev, "‹", prevAction, description = "Previous profile")
                cell(R.id.cell_next, R.id.w_next, R.id.bg_next, R.id.bd_next, "›", nextAction, description = "Next profile")
            } else {
                hide(R.id.cell_prev)
                hide(R.id.cell_next)
            }
            val isVidProfile = p.isVideo(p.id)
            val lensHint = if (isVidProfile && !style.iconsOnly) {
                if (p.cameraFacing(p.id) == "front") " (F)" else " (B)"
            } else ""
            val chevron = if (style.showChevron) " ▾" else ""
            cell(
                R.id.cell_profile, R.id.w_profile, R.id.bg_profile, R.id.bd_profile,
                "${profileDisplay(p.id)}$lensHint$chevron", "pick", profileSurface(p.id), "Switch profile"
            )
        }
        WidgetKind.CUSTOM, WidgetKind.CUSTOM_SWITCH -> {
            val slots = style.parsedSlots()
            for (i in 0 until 5) {
                val key = slots.getOrNull(i) ?: "none"
                renderCustomSlot(i, key)
            }
            if (target.kind == WidgetKind.CUSTOM_SWITCH) {
                val prevAction = if (style.customSwitchAudioOnly) "prev_audio" else "prev"
                val nextAction = if (style.customSwitchAudioOnly) "next_audio" else "next"
                if (style.showArrows) {
                    cell(R.id.cell_prev, R.id.w_prev, R.id.bg_prev, R.id.bd_prev, "‹", prevAction, description = "Previous profile")
                    cell(R.id.cell_next, R.id.w_next, R.id.bg_next, R.id.bd_next, "›", nextAction, description = "Next profile")
                } else {
                    hide(R.id.cell_prev)
                    hide(R.id.cell_next)
                }
                val isVidProfile = p.isVideo(p.id)
                val lensHint = if (isVidProfile && !style.iconsOnly) {
                    if (p.cameraFacing(p.id) == "front") " (F)" else " (B)"
                } else ""
                val chevron = if (style.showChevron) " ▾" else ""
                cell(
                    R.id.cell_profile, R.id.w_profile, R.id.bg_profile, R.id.bd_profile,
                    "${profileDisplay(p.id)}$lensHint$chevron", "pick", profileSurface(p.id), "Switch profile"
                )
                val torchOn = if (preview) false else VS.torchOn
                val front = p.cameraFacing(p.id) == "front"
                when (style.customDockAction) {
                    0 -> when { // Auto: Torch during video rec, clock during audio rec, lens flip on video profile, quick video back on audio profile
                        videoRunning -> cell(
                            R.id.cell_qaction, R.id.w_qaction, R.id.bg_qaction, R.id.bd_qaction,
                            if (style.iconsOnly) "⚡" else if (torchOn) "Torch ON" else "Torch",
                            TOGGLE_TORCH, if (torchOn) style.pausedColor else style.surface, "Toggle torch"
                        )
                        audioRunning -> cell(
                            R.id.cell_qaction, R.id.w_qaction, R.id.bg_qaction, R.id.bd_qaction,
                            clockText, "pick", style.surface, "Elapsed time"
                        )
                        isVidProfile -> cell(
                            R.id.cell_qaction, R.id.w_qaction, R.id.bg_qaction, R.id.bd_qaction,
                            if (style.iconsOnly) (if (front) "🤳" else "📷") else if (front) "Front" else "Back",
                            "cam_flip", style.videoAccent, "Switch camera lens"
                        )
                        else -> cell(
                            R.id.cell_qaction, R.id.w_qaction, R.id.bg_qaction, R.id.bd_qaction,
                            if (style.iconsOnly) style.videoIcon() else "$vStart B",
                            "video:back", style.videoAccent, "Quick back video"
                        )
                    }
                    1 -> cell( // Mode toggle (Audio/Video)
                        R.id.cell_qaction, R.id.w_qaction, R.id.bg_qaction, R.id.bd_qaction,
                        if (style.iconsOnly) (if (isVidProfile) "🎥" else "🎙") else if (isVidProfile) "Video" else "Audio",
                        "mode_toggle", if (isVidProfile) style.videoAccent else style.accent, "Toggle audio/video mode"
                    )
                    2 -> { // Camera lens (or torch while recording video)
                        if (videoRunning) {
                            cell(
                                R.id.cell_qaction, R.id.w_qaction, R.id.bg_qaction, R.id.bd_qaction,
                                if (style.iconsOnly) "⚡" else if (torchOn) "Torch ON" else "Torch",
                                TOGGLE_TORCH, if (torchOn) style.pausedColor else style.surface, "Toggle torch"
                            )
                        } else {
                            cell(
                                R.id.cell_qaction, R.id.w_qaction, R.id.bg_qaction, R.id.bd_qaction,
                                if (style.iconsOnly) (if (front) "🤳" else "📷") else if (front) "Front" else "Back",
                                "cam_flip", style.videoAccent, "Switch camera lens"
                            )
                        }
                    }
                    3 -> cell( // Torch
                        R.id.cell_qaction, R.id.w_qaction, R.id.bg_qaction, R.id.bd_qaction,
                        if (style.iconsOnly) "⚡" else if (torchOn) "Torch ON" else "Torch",
                        if (videoRunning) TOGGLE_TORCH else "pick",
                        if (torchOn) style.pausedColor else style.surface, "Toggle torch"
                    )
                    4 -> cell( // Elapsed clock
                        R.id.cell_qaction, R.id.w_qaction, R.id.bg_qaction, R.id.bd_qaction,
                        clockText, "pick", style.surface, "Elapsed time"
                    )
                    else -> hide(R.id.cell_qaction)
                }
            }
        }
        else -> {
            val chevron = if (style.showChevron) " ▾" else ""
            val isVidProfile = p.isVideo(p.id)
            cell(
                R.id.cell_profile, R.id.w_profile, R.id.bg_profile, R.id.bd_profile,
                "${profileDisplay(p.id)}$chevron", "pick", profileSurface(p.id), "Switch profile"
            )
            val recText = if (running) stopLabel else if (isVidProfile) vStart else startLabel
            val recIdleColor = if (isVidProfile) style.videoAccent else style.accent
            cell(
                R.id.cell_rec, R.id.w_rec, R.id.bg_rec, R.id.bd_rec,
                recText, if (running) "stop" else "record:" + p.id,
                if (running) activeColor() else recIdleColor,
                if (running) "Stop recording" else "Start recording"
            )
            if (target.kind == WidgetKind.SWITCH) {
                if (style.showArrows) {
                    cell(R.id.cell_prev, R.id.w_prev, R.id.bg_prev, R.id.bd_prev, "‹", "prev", description = "Previous profile")
                    cell(R.id.cell_next, R.id.w_next, R.id.bg_next, R.id.bd_next, "›", "next", description = "Next profile")
                } else {
                    hide(R.id.cell_prev)
                    hide(R.id.cell_next)
                }
            } else {
                if (style.showElapsed) {
                    cell(R.id.cell_elapsed, R.id.w_elapsed, R.id.bg_elapsed, R.id.bd_elapsed, clockText, "pick")
                } else hide(R.id.cell_elapsed)
                if (style.showLevel) {
                    val meterText = when {
                        audioRunning -> style.formatMeter(levelValue)
                        videoRunning -> if (VS.activeCamera == "front") "FRONT" else "BACK"
                        else -> "—"
                    }
                    cell(R.id.cell_level, R.id.w_level, R.id.bg_level, R.id.bd_level, meterText, "pick")
                } else hide(R.id.cell_level)
                if (style.showPause) {
                    val label = if (style.iconsOnly) {
                        if (paused) style.resumeIcon() else style.pauseIcon()
                    } else if (paused) style.resume else style.pause
                    cell(
                        R.id.cell_pause, R.id.w_pause, R.id.bg_pause, R.id.bd_pause,
                        label, if (running) TOGGLE_PAUSE else "pick",
                        if (paused) style.pausedColor else style.surface,
                        description = if (paused) "Resume" else "Pause"
                    )
                } else hide(R.id.cell_pause)
                if (style.showMark) {
                    cell(
                        R.id.cell_mark, R.id.w_mark, R.id.bg_mark, R.id.bd_mark,
                        if (style.iconsOnly) style.markIcon() else style.mark,
                        if (running) "mark" else "pick", description = "Bookmark"
                    )
                } else hide(R.id.cell_mark)
            }
        }
    }
    return views
}

class RecordTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = if (RS.isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = if (RS.isRunning) "Stop · " + RS.sessionName else "Rec · " + Profiles(this@RecordTile).name()
            updateTile()
        }
    }

    @Suppress("DEPRECATION")
    override fun onClick() {
        val intent = command(if (VS.isAnyRecording()) "stop" else "record:" + Profiles(this).id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(click(intent)) else startActivityAndCollapse(intent)
    }
}

class VideoTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = if (VS.isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = if (VS.isRunning) "Stop video" else "Record video"
            updateTile()
        }
    }

    @Suppress("DEPRECATION")
    override fun onClick() {
        val intent = command(if (VS.isRunning) "stop" else "video:back")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(click(intent)) else startActivityAndCollapse(intent)
    }
}
