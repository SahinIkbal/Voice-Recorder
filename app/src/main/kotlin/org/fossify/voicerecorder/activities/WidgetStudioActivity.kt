package org.fossify.voicerecorder.activities

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import org.fossify.commons.helpers.IS_CUSTOMIZING_COLORS
import org.fossify.voicerecorder.helpers.*

class WidgetStudioActivity : StudioActivity() {
    private var target = WidgetTarget(WidgetKind.SWITCH,0)
    private var active = false
    private var style = WidgetStyle()
    private var inherit = false
    private lateinit var preview: FrameLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) {
            target = WidgetTarget(WidgetKind.entries[state.getInt("kind")],state.getInt("target"))
            active = state.getBoolean("active")
            style = WidgetStyle.decode(state.getString("style")!!)
            inherit = state.getBoolean("inherit")
        } else style = WidgetStyle.load(this,0)
        drawPage()
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putInt("target",target.id)
        out.putInt("kind",target.kind.ordinal)
        out.putString("style",style.encode())
        out.putBoolean("active",active)
        out.putBoolean("inherit",inherit)
        super.onSaveInstanceState(out)
    }

    private fun repaint() {
        val widget = renderWidget(this,target,style,56,active).apply(this,preview)
        preview.removeAllViews()
        val width = if (target.kind == WidgetKind.PIN) px(84) else MATCH_PARENT
        preview.addView(widget,FrameLayout.LayoutParams(width,px(56*target.kind.rows),Gravity.CENTER))
    }

    private fun update(newStyle: WidgetStyle) {
        style = newStyle
        inherit = false
        repaint()
    }

    private fun switchTarget() {
        val placements = placedWidgets(this)
        val names = listOf("All widgets · default style") + placements.map {
            val state = if (WidgetStyle.isCustom(this,it.id)) "custom" else "default"
            "${it.kind.title} #${it.id} · $state"
        }
        AlertDialog.Builder(this).setTitle("Edit widget").setItems(names.toTypedArray()) { _,i ->
            val next = placements.getOrNull(i-1) ?: WidgetTarget(target.kind,0)
            fun select() {
                target = next
                style = WidgetStyle.load(this,target.id)
                inherit = false
                drawPage()
            }
            if (style != WidgetStyle.load(this,target.id) || inherit) {
                AlertDialog.Builder(this).setMessage("Discard unsaved changes and switch widgets?")
                    .setPositiveButton("Switch") { _,_ -> select() }.setNegativeButton("Cancel",null).show()
            } else select()
        }.show()
    }

    private fun drawPage() {
        page("Widget studio")
        val scope = if (target.id==0) "All widgets  ▾" else "${target.kind.title} #${target.id}  ▾"
        val strip = line().apply {
            setPadding(px(18),0,px(18),px(6))
            addView(action(scope) { switchTarget() },weight())
            addView(action("How to add") { showRecordingShortcuts() })
        }
        header.addView(strip)
        val display = column().apply {
            setPadding(px(10),px(5),px(10),px(2))
            background = panel(surface,22)
        }
        preview = FrameLayout(this)
        display.addView(preview,MATCH_PARENT,WRAP_CONTENT)
        segment(display,listOf("Idle","Recording"),if (active) 1 else 0) {
            active = it == 1
            repaint()
        }
        header.addView(display,LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT).apply {
            setMargins(px(16),0,px(16),0)
        })
        if (target.id == 0) {
            val group = section("Preview layout")
            segment(group,WidgetKind.entries.map { it.title },target.kind.ordinal) {
                target = WidgetTarget(WidgetKind.entries[it],0)
                repaint()
            }
            note(group,"Applies to all four layouts. Choose a placed widget above to style it separately.")
        }
        val shape = section("Shape & size")
        note(shape,"Button height")
        segment(shape,listOf("Slim","Regular","Fill"),style.height) { update(style.copy(height=it)) }
        note(shape,"Slim keeps the full tap area. Your launcher sets the grid height.")
        segment(shape,listOf("Square","Soft","Round","Pill"),style.radius) { update(style.copy(radius=it)) }

        val colors = section("Colors")
        chooseColor(colors,"Background",style.surface) { update(style.copy(surface=it)) }
        chooseColor(colors,"Start",style.accent) { update(style.copy(accent=it)) }
        chooseColor(colors,"Stop",style.active) { update(style.copy(active=it)) }
        toggle(colors,"Use profile colors",style.profileColor) { update(style.copy(profileColor=it)) }
        note(colors,"Profile colors override the idle color on pinned and dashboard buttons.")

        val labels = section("Labels")
        val editor = column()
        toggle(labels,"Icons only",style.iconsOnly) {
            editor.visibility = if (it) View.GONE else View.VISIBLE
            update(style.copy(iconsOnly=it))
        }
        labels.addView(editor)
        editor.visibility = if (style.iconsOnly) View.GONE else View.VISIBLE
        toggle(editor,"Show profile names",style.showName) { update(style.copy(showName=it)) }
        fun caption(group: LinearLayout, key:String, text:String, default:String, change:(String)->WidgetStyle) {
            field(group,key,text,12).apply {
                hint = default
                doAfterTextChanged { update(change(it.toString().trim().ifEmpty { default })) }
            }
        }
        caption(editor,"Start label",style.start,"Rec") { style.copy(start=it) }
        caption(editor,"Stop label",style.stop,"Stop") { style.copy(stop=it) }
        note(labels,"Keep labels short. The Android microphone indicator and recording notification remain visible.")

        val advanced = section("Fine tuning")
        val details = column()
        details.visibility = View.GONE
        row(advanced,"More controls","Text size, opacity and control labels") {
            details.visibility = if (details.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        advanced.addView(details)
        fun slider(name:String,min:Int,upper:Int,initial:Int,change:(Int)->WidgetStyle) {
            val title = note(details,"$name  ·  $initial")
            details.addView(SeekBar(this).apply {
                this.max = upper-min
                progress = initial-min
                minimumHeight = px(44)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, progress:Int, user:Boolean) {
                        title.text = "$name  ·  ${progress+min}"
                        update(change(progress+min))
                    }
                    override fun onStartTrackingTouch(bar:SeekBar) = Unit
                    override fun onStopTrackingTouch(bar:SeekBar) = Unit
                })
            })
        }
        slider("Text size (sp)",10,17,style.font) { style.copy(font=it) }
        slider("Opacity (%)",25,100,style.opacity) { style.copy(opacity=it) }
        caption(details,"Pause",style.pause,"Pause") { style.copy(pause=it) }
        caption(details,"Resume",style.resume,"Resume") { style.copy(resume=it) }
        caption(details,"Bookmark",style.mark,"Mark") { style.copy(mark=it) }
        row(advanced,"Classic microphone","Edit the original one-button widget") {
            startActivity(Intent(this,WidgetRecordDisplayConfigureActivity::class.java)
                .putExtra(IS_CUSTOMIZING_COLORS,true))
        }
        val buttons = line()
        buttons.addView(action(if (target.id==0) "Reset" else "Use defaults") {
            inherit = target.id != 0
            style = if (inherit) WidgetStyle.load(this,0) else WidgetStyle()
            drawPage()
            Toast.makeText(this,"Tap Apply to save the reset",Toast.LENGTH_SHORT).show()
        })
        buttons.addView(action("Apply",true) {
            WidgetStyle.save(this,target.id,if (inherit) null else style)
            refreshProfiles(this)
            Toast.makeText(this,"Widgets updated",Toast.LENGTH_SHORT).show()
            finish()
        },weight().apply { marginStart=px(10) })
        footer.addView(buttons)
        repaint()
    }
}
