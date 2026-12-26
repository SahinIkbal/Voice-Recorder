package org.fossify.voicerecorder.activities

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import org.fossify.commons.extensions.getContrastColor
import org.fossify.commons.helpers.IS_CUSTOMIZING_COLORS
import org.fossify.voicerecorder.helpers.*

class WidgetStudioActivity : StudioActivity() {
    private var target = WidgetTarget(WidgetKind.SWITCH, 0)
    private var previewState = 0 // 0=Idle, 1=Recording, 2=Paused
    private var backdrop = 0 // 0=Dark, 1=Light, 2=Indigo, 3=Teal
    private var style = WidgetStyle()
    private var inherit = false
    private var showAdvancedColors = false
    private var showLabels = false
    private var showTypography = false
    private var showElements = false
    private var showBuilder = false
    private lateinit var preview: FrameLayout
    private lateinit var previewCard: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) {
            target = WidgetTarget(WidgetKind.entries[state.getInt("kind")], state.getInt("target"))
            previewState = state.getInt("previewState")
            backdrop = state.getInt("backdrop")
            style = WidgetStyle.decode(state.getString("style")!!)
            inherit = state.getBoolean("inherit")
            showAdvancedColors = state.getBoolean("showAdvancedColors")
            showLabels = state.getBoolean("showLabels")
            showTypography = state.getBoolean("showTypography")
            showElements = state.getBoolean("showElements")
            showBuilder = state.getBoolean("showBuilder")
        } else {
            style = WidgetStyle.load(this, 0)
        }
        drawPage()
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putInt("target", target.id)
        out.putInt("kind", target.kind.ordinal)
        out.putString("style", style.encode())
        out.putInt("previewState", previewState)
        out.putInt("backdrop", backdrop)
        out.putBoolean("inherit", inherit)
        out.putBoolean("showAdvancedColors", showAdvancedColors)
        out.putBoolean("showLabels", showLabels)
        out.putBoolean("showTypography", showTypography)
        out.putBoolean("showElements", showElements)
        out.putBoolean("showBuilder", showBuilder)
        super.onSaveInstanceState(out)
    }

    private fun backdropColor(): Int = when (backdrop) {
        1 -> 0xffedf2f7.toInt()
        2 -> 0xff1e1b4b.toInt()
        3 -> 0xff134e4a.toInt()
        else -> 0xff0d1520.toInt()
    }

    private fun repaint() {
        previewCard.background = panel(backdropColor(), 22)
        // Inflate RemoteViews with applicationContext so AppCompatViewInflater does not swap
        // ImageView for AppCompatImageView, whose setImageResource lacks @RemotableViewMethod.
        val previewContext = applicationContext
        val widget = renderWidget(previewContext, target, style, 56, previewState).apply(previewContext, preview)
        preview.removeAllViews()
        val width = when (target.kind) {
            WidgetKind.PIN -> px(84)
            WidgetKind.VIDEO -> if (previewState == 0) px(220) else MATCH_PARENT
            else -> MATCH_PARENT
        }
        preview.addView(widget, FrameLayout.LayoutParams(width, px(56 * target.kind.rows), Gravity.CENTER))
    }

    private fun update(newStyle: WidgetStyle) {
        style = newStyle
        inherit = false
        repaint()
    }

    private fun switchTarget() {
        val placements = placedWidgets(this)
        val names = listOf("All widgets · default style") + placements.map {
            val state = if (WidgetStyle.isCustom(this, it.id)) "custom" else "default"
            "${it.kind.title} #${it.id} · $state"
        }
        AlertDialog.Builder(this).setTitle("Edit widget").setItems(names.toTypedArray()) { _, i ->
            val next = placements.getOrNull(i - 1) ?: WidgetTarget(target.kind, 0)
            fun select() {
                target = next
                style = WidgetStyle.load(this, target.id)
                inherit = false
                drawPage()
            }
            if (style != WidgetStyle.load(this, target.id) || inherit) {
                AlertDialog.Builder(this).setMessage("Discard unsaved changes and switch widgets?")
                    .setPositiveButton("Switch") { _, _ -> select() }
                    .setNegativeButton("Cancel", null).show()
            } else select()
        }.show()
    }

    private fun pickSlotAction(slotIndex: Int, currentSlots: MutableList<String>, refresh: () -> Unit) {
        val p = Profiles(this)
        val options = mutableListOf(
            "audio", "video_back", "video_front", "pause", "mark",
            "elapsed", "level", "prev", "next", "prev_audio", "next_audio",
            "pick", "cam_flip", "mode_toggle", "torch", "open", "none"
        )
        p.ids.forEach { options.add("profile:$it") }
        val labels = options.map { customSlotLabel(it, p) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Slot ${slotIndex + 1} action")
            .setItems(labels) { _, which ->
                currentSlots[slotIndex] = options[which]
                if (target.kind != WidgetKind.CUSTOM && target.kind != WidgetKind.CUSTOM_SWITCH) {
                    target = WidgetTarget(WidgetKind.CUSTOM, target.id)
                }
                update(style.copy(customSlots = currentSlots.joinToString(",")))
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun scrollableSegment(group: LinearLayout, names: List<String>, current: Int, change: (Int) -> Unit) {
        val strip = line()
        fun select(index: Int) {
            for (i in names.indices) {
                val child = strip.getChildAt(i) as? android.widget.TextView ?: continue
                child.isSelected = i == index
                child.background = if (i == index) panel(accent, 16) else null
                child.setTextColor(if (i == index) accent.getContrastColor() else ink)
            }
        }
        names.forEachIndexed { index, title ->
            strip.addView(label(title, 13, true).apply {
                gravity = Gravity.CENTER
                minHeight = px(40)
                setPadding(px(12), 0, px(12), 0)
                isFocusable = true
                setOnClickListener { select(index); change(index) }
            })
        }
        select(current)
        group.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(strip)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            setMargins(0, px(4), 0, px(4))
        })
    }

    private fun slider(group: LinearLayout, name: String, min: Int, upper: Int, initial: Int, suffix: String = "", change: (Int) -> WidgetStyle) {
        val title = note(group, "$name  ·  $initial$suffix")
        group.addView(SeekBar(this).apply {
            max = upper - min
            progress = (initial - min).coerceIn(0, max)
            minimumHeight = px(44)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, user: Boolean) {
                    val v = progress + min
                    title.text = "$name  ·  $v$suffix"
                    if (user) update(change(v))
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        })
    }

    private fun drawPage() {
        page("Widget studio")
        val scope = if (target.id == 0) "All widgets  ▾" else "${target.kind.title} #${target.id}  ▾"
        val strip = line().apply {
            setPadding(px(18), 0, px(18), px(6))
            addView(action(scope) { switchTarget() }, weight())
            addView(action("How to add") { showRecordingShortcuts() })
        }
        header.addView(strip)

        previewCard = column().apply {
            setPadding(px(12), px(12), px(12), px(6))
            background = panel(backdropColor(), 22)
        }
        preview = FrameLayout(this)
        previewCard.addView(preview, MATCH_PARENT, WRAP_CONTENT)
        header.addView(previewCard, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            setMargins(px(16), 0, px(16), px(4))
        })

        val previewControls = line().apply {
            setPadding(px(16), 0, px(16), px(4))
        }
        val stateHolder = column()
        segment(stateHolder, listOf("Idle", "Rec", "Pause"), previewState) {
            previewState = it
            repaint()
        }
        previewControls.addView(stateHolder, weight())
        val bgNames = listOf("Dark", "Light", "Indigo", "Teal")
        previewControls.addView(action(bgNames[backdrop]) {
            backdrop = (backdrop + 1) % bgNames.size
            drawPage()
        }.apply {
            minHeight = px(40)
            textSize = 12f
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = px(8) })
        header.addView(previewControls)

        if (target.id == 0) {
            val layoutSec = section("Preview layout")
            scrollableSegment(layoutSec, WidgetKind.entries.map { it.title }, target.kind.ordinal) {
                target = WidgetTarget(WidgetKind.entries[it], 0)
                repaint()
            }
            note(layoutSec, "Shared style applies to all 8 widgets. Pick a placed widget above for a custom style.")
        }

        // 1. Style Presets
        val presetSec = section("Style presets")
        val presetList = WidgetStyle.presets(style)
        val currentPreset = presetList.indexOfFirst { it.name == style.presetName }.coerceAtLeast(-1)
        val presetStrip = line()
        presetList.forEachIndexed { idx, preset ->
            val selected = idx == currentPreset
            presetStrip.addView(label(preset.name, 13, true, if (selected) accent.getContrastColor() else ink).apply {
                gravity = Gravity.CENTER
                minHeight = px(42)
                setPadding(px(14), 0, px(14), 0)
                background = panel(if (selected) accent else surface, 16)
                isFocusable = true
                setOnClickListener {
                    update(preset.style)
                    drawPage()
                }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                if (idx > 0) marginStart = px(6)
            })
        }
        presetSec.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, px(6), 0, px(6))
            addView(presetStrip)
        })

        // 2. Custom Bar Builder
        val builderSec = section("Custom bar builder")
        val builderBody = column()
        builderBody.visibility = if (showBuilder) View.VISIBLE else View.GONE
        row(builderSec, "Configure 5 slots & switcher", "Shared by Custom bar and Custom + switcher") {
            showBuilder = !showBuilder
            builderBody.visibility = if (showBuilder) View.VISIBLE else View.GONE
            if (showBuilder && target.id == 0 && target.kind != WidgetKind.CUSTOM && target.kind != WidgetKind.CUSTOM_SWITCH) {
                target = WidgetTarget(WidgetKind.CUSTOM_SWITCH, 0)
                repaint()
            }
        }
        builderSec.addView(builderBody)
        val p = Profiles(this)
        val slots = style.parsedSlots().toMutableList()
        while (slots.size < 5) slots.add("none")
        val slotViews = mutableListOf<android.widget.TextView>()
        for (i in 0 until 5) {
            val tv = row(builderBody, "Slot ${i + 1}", customSlotLabel(slots[i], p)) {
                pickSlotAction(i, slots) {
                    slotViews.forEachIndexed { idx, view -> view.text = customSlotLabel(slots[idx], p) }
                }
            }
            slotViews.add(tv)
        }
        note(builderBody, "Audio Rec and Video (Back/Front) use the active profile. Hidden slots collapse evenly.")
        toggle(builderBody, "Custom+: cycle audio profiles only", style.customSwitchAudioOnly) {
            update(style.copy(customSwitchAudioOnly = it))
        }
        note(builderBody, "Custom+ bottom-row button")
        scrollableSegment(builderBody, listOf("Auto", "Mode", "Lens", "Torch", "Clock", "Hide"), style.customDockAction) {
            update(style.copy(customDockAction = it))
        }

        // 3. Shape, Style & Spacing
        val shape = section("Shape & style")
        note(shape, "Button style")
        segment(shape, listOf("Solid", "Tinted", "Outline", "Minimal"), style.buttonStyle) {
            update(style.copy(buttonStyle = it, presetName = ""))
        }
        note(shape, "Button height")
        segment(shape, listOf("Slim", "Regular", "Fill"), style.height) {
            update(style.copy(height = it, presetName = ""))
        }
        note(shape, "Corner radius")
        segment(shape, listOf("Square", "Soft", "Round", "Pill"), style.radius) {
            update(style.copy(radius = it, presetName = ""))
        }
        slider(shape, "Button opacity", 25, 100, style.opacity, "%") { style.copy(opacity = it, presetName = "") }
        slider(shape, "Gap between buttons", 0, 10, style.gap, " dp") { style.copy(gap = it, presetName = "") }

        // 4. Border & Container Card
        val container = section("Border & card")
        note(container, "Button border")
        segment(container, listOf("None", "Thin 1dp", "Bold 2dp"), style.borderWidth) {
            update(style.copy(borderWidth = it, presetName = ""))
        }
        segment(container, listOf("Auto border color", "Custom border"), style.borderColorMode) {
            update(style.copy(borderColorMode = it, presetName = ""))
            drawPage()
        }
        if (style.borderColorMode == 1) {
            chooseColor(container, "Border color", style.borderColor) {
                update(style.copy(borderColor = it, presetName = ""))
            }
        }
        slider(container, "Outer card opacity", 0, 100, style.containerOpacity, "%") {
            style.copy(containerOpacity = it, presetName = "")
        }
        slider(container, "Outer card padding", 0, 12, style.containerPadding, " dp") {
            style.copy(containerPadding = it, presetName = "")
        }
        chooseColor(container, "Outer card color", style.containerColor) {
            update(style.copy(containerColor = it, presetName = ""))
        }

        // 5. Colors
        val colors = section("Colors")
        chooseColor(colors, "Background", style.surface) { update(style.copy(surface = it, presetName = "")) }
        chooseColor(colors, "Audio start", style.accent) { update(style.copy(accent = it, presetName = "")) }
        chooseColor(colors, "Video start", style.videoAccent) { update(style.copy(videoAccent = it, presetName = "")) }
        chooseColor(colors, "Stop / Recording", style.active) { update(style.copy(active = it, presetName = "")) }
        chooseColor(colors, "Paused", style.pausedColor) { update(style.copy(pausedColor = it, presetName = "")) }
        toggle(colors, "Use profile colors", style.profileColor) { update(style.copy(profileColor = it, presetName = "")) }
        val colorExtras = column()
        colorExtras.visibility = if (showAdvancedColors) View.VISIBLE else View.GONE
        row(colors, "Text color", if (style.textColorMode == 0) "Auto contrast" else "Custom") {
            showAdvancedColors = !showAdvancedColors
            colorExtras.visibility = if (showAdvancedColors) View.VISIBLE else View.GONE
        }
        colors.addView(colorExtras)
        segment(colorExtras, listOf("Auto contrast", "Custom text"), style.textColorMode) {
            update(style.copy(textColorMode = it, presetName = ""))
        }
        chooseColor(colorExtras, "Custom text color", style.textColor) {
            update(style.copy(textColor = it, textColorMode = 1, presetName = ""))
        }

        // 6. Labels & Icons
        val labelsSec = section("Labels & icons")
        val labelDetails = column()
        labelDetails.visibility = if (showLabels) View.VISIBLE else View.GONE
        toggle(labelsSec, "Icons only", style.iconsOnly) {
            update(style.copy(iconsOnly = it))
        }
        note(labelsSec, "Icon style")
        segment(labelsSec, listOf("Minimal", "Classic", "Media", "Emoji"), style.iconSet) {
            update(style.copy(iconSet = it))
        }
        toggle(labelsSec, "Show profile names", style.showName) { update(style.copy(showName = it)) }
        toggle(labelsSec, "Show profile icon", style.showIcon) { update(style.copy(showIcon = it)) }
        toggle(labelsSec, "Show chevron (▾)", style.showChevron) { update(style.copy(showChevron = it)) }
        toggle(labelsSec, "Show timer on Stop button", style.stopHint) { update(style.copy(stopHint = it)) }
        row(labelsSec, "Custom captions", "Start, Stop, Video, Pause, Resume, Mark") {
            showLabels = !showLabels
            labelDetails.visibility = if (showLabels) View.VISIBLE else View.GONE
        }
        labelsSec.addView(labelDetails)
        fun caption(group: LinearLayout, key: String, text: String, default: String, change: (String) -> WidgetStyle) {
            field(group, key, text, 14).apply {
                hint = default
                doAfterTextChanged { update(change(it.toString().trim().ifEmpty { default })) }
            }
        }
        caption(labelDetails, "Audio start label", style.start, "Rec") { style.copy(start = it) }
        caption(labelDetails, "Audio stop label", style.stop, "Stop") { style.copy(stop = it) }
        caption(labelDetails, "Video start label", style.videoStart, "Vid") { style.copy(videoStart = it) }
        caption(labelDetails, "Video stop label", style.videoStop, "Stop") { style.copy(videoStop = it) }
        caption(labelDetails, "Pause label", style.pause, "Pause") { style.copy(pause = it) }
        caption(labelDetails, "Resume label", style.resume, "Resume") { style.copy(resume = it) }
        caption(labelDetails, "Bookmark label", style.mark, "Mark") { style.copy(mark = it) }

        // 7. Typography & Meter
        val typoSec = section("Typography & meter")
        val typoDetails = column()
        typoDetails.visibility = if (showTypography) View.VISIBLE else View.GONE
        row(typoSec, "Text & meter options", "${style.font} sp · ${listOf("Regular", "Medium", "Bold", "Mono")[style.fontWeight]}") {
            showTypography = !showTypography
            typoDetails.visibility = if (showTypography) View.VISIBLE else View.GONE
        }
        typoSec.addView(typoDetails)
        slider(typoDetails, "Text size", 10, 17, style.font, " sp") { style.copy(font = it) }
        note(typoDetails, "Font style")
        segment(typoDetails, listOf("Regular", "Medium", "Bold", "Mono"), style.fontWeight) {
            update(style.copy(fontWeight = it))
        }
        toggle(typoDetails, "All caps labels", style.allCaps) { update(style.copy(allCaps = it)) }
        note(typoDetails, "Level meter style")
        segment(typoDetails, listOf("Bars", "Dots", "Blocks", "Percent"), style.meterStyle) {
            update(style.copy(meterStyle = it))
        }

        // 8. Visible Controls
        val elemSec = section("Widget elements")
        val elemDetails = column()
        elemDetails.visibility = if (showElements) View.VISIBLE else View.GONE
        row(elemSec, "Show / hide buttons", "Switcher arrows & Controls items") {
            showElements = !showElements
            elemDetails.visibility = if (showElements) View.VISIBLE else View.GONE
        }
        elemSec.addView(elemDetails)
        toggle(elemDetails, "Switcher: show prev/next arrows", style.showArrows) { update(style.copy(showArrows = it)) }
        toggle(elemDetails, "Controls: show elapsed clock", style.showElapsed) { update(style.copy(showElapsed = it)) }
        toggle(elemDetails, "Controls: show level meter", style.showLevel) { update(style.copy(showLevel = it)) }
        toggle(elemDetails, "Controls: show pause button", style.showPause) { update(style.copy(showPause = it)) }
        toggle(elemDetails, "Controls: show bookmark button", style.showMark) { update(style.copy(showMark = it)) }

        // 9. Share & Tools
        val tools = section("Tools & backup")
        row(tools, "Copy style JSON", "Share or back up this widget theme") {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("Recordly Widget Style", style.encode()))
            Toast.makeText(this, "Style copied to clipboard", Toast.LENGTH_SHORT).show()
        }
        row(tools, "Import style JSON", "Paste a previously copied theme") {
            val input = EditText(this).apply {
                hint = "{\"start\":\"Rec\",...}"
                minLines = 3
            }
            AlertDialog.Builder(this)
                .setTitle("Import widget style")
                .setView(input)
                .setPositiveButton("Import") { _, _ ->
                    val raw = input.text.toString().trim()
                    if (raw.startsWith("{")) {
                        update(WidgetStyle.decode(raw))
                        drawPage()
                        Toast.makeText(this, "Style imported", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Invalid JSON", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        row(tools, "Classic microphone", "Edit the original one-button widget") {
            startActivity(
                Intent(this, WidgetRecordDisplayConfigureActivity::class.java)
                    .putExtra(IS_CUSTOMIZING_COLORS, true)
            )
        }

        val buttons = line()
        buttons.addView(action(if (target.id == 0) "Reset" else "Use defaults") {
            inherit = target.id != 0
            style = if (inherit) WidgetStyle.load(this, 0) else WidgetStyle()
            drawPage()
            Toast.makeText(this, "Tap Apply to save the reset", Toast.LENGTH_SHORT).show()
        })
        buttons.addView(action("Apply", true) {
            WidgetStyle.save(this, target.id, if (inherit) null else style)
            refreshProfiles(this)
            Toast.makeText(this, "Widgets updated", Toast.LENGTH_SHORT).show()
            finish()
        }, weight().apply { marginStart = px(10) })
        footer.addView(buttons)
        repaint()
    }
}
