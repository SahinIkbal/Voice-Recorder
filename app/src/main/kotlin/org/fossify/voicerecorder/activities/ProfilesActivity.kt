package org.fossify.voicerecorder.activities

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import org.fossify.commons.extensions.getContrastColor
import org.fossify.voicerecorder.extensions.config
import org.fossify.voicerecorder.extensions.launchFolderPicker
import org.fossify.voicerecorder.extensions.updateWidgets
import org.fossify.voicerecorder.helpers.*
import org.fossify.voicerecorder.services.RecorderService

class ProfilesActivity : StudioActivity() {
    private val profiles by lazy { Profiles(this) }

    override fun onResume() {
        super.onResume()
        page("Recording profiles")
        val p = profiles
        note(body,"Tap a profile to use it for the next recording. Edit its files, audio and automation separately.")
        val group = section("Your profiles")
        p.ids.forEach { ref ->
            val cfg = Config(this,ref)
            val current = p.id == ref
            val details = column().apply {
                addView(label(p.name(ref),17,true))
                val folder = cfg.saveRecordingsFolder.substringAfterLast('/')
                addView(label((if (current) "Active  ·  " else "")+cfg.getExtension().uppercase()+"  ·  "+folder,13,false,muted))
            }
            val target = line().apply {
                minimumHeight = px(76)
                val color = p.color(ref)
                addView(label(p.field("icon","🎙",ref),19,false,color.getContrastColor()).apply {
                    gravity = Gravity.CENTER
                    background = panel(color,15)
                },px(42),px(42))
                addView(details,weight().apply { marginStart=px(12); marginEnd=px(6) })
                isFocusable = true
                setOnClickListener {
                    p.select(ref)
                    updateWidgets(RecorderService.isRunning)
                    finish()
                }
            }
            group.addView(line().apply {
                addView(target,weight())
                addView(action("Edit") { edit(ref) }.apply { contentDescription = "Edit "+p.name(ref) })
            })
        }
        val tools = section("Home screen")
        row(tools,"Widget studio","Layouts, colors and button labels") {
            startActivity(Intent(this,WidgetStudioActivity::class.java))
        }
        footer.addView(line().apply {
            addView(action("Add preset") { preset() },weight())
            addView(action("+ New profile",true) { newProfile() },weight().apply { marginStart=px(10) })
        })
    }

    private fun edit(id:String) {
        startActivity(Intent(this,ProfileEditorActivity::class.java).putExtra("profile",id))
    }

    private fun newProfile() {
        val input = EditText(this).apply { hint = "Profile name"; setSingleLine() }
        val dialog = AlertDialog.Builder(this).setTitle("New profile").setView(input)
            .setPositiveButton("Create",null).setNegativeButton("Cancel",null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = input.text.toString().trim()
            if (name.isBlank()) { input.error = "Enter a name"; return@setOnClickListener }
            profiles.create(name)
            dialog.dismiss()
            updateWidgets(RecorderService.isRunning)
            edit(profiles.id)
        }
    }

    private fun preset() {
        val names = listOf("Meeting","Ideas","Lecture","Personal","Tasks","Music")
        val icons = listOf("💼","💡","📚","📓","✓","♫")
        val colors = listOf("#225D69","#975218","#514F9B","#97375D","#316444","#364E85")
        AlertDialog.Builder(this).setTitle("Choose a starting point")
            .setItems(names.mapIndexed { i,n -> icons[i]+"   "+n }.toTypedArray()) { _,i ->
                val p = profiles
                p.create(names[i])
                p.prefs.edit().putString("${p.id}.icon",icons[i])
                    .putString("${p.id}.color",colors[i])
                    .putString("${p.id}.sub","{profile}").apply()
                config.bitrate = if (i == 1 || i == 4) 96000 else 192000
                if (i == 5) { config.extension = EXTENSION_WAV; config.bitrate = 768000 }
                updateWidgets(RecorderService.isRunning)
                edit(p.id)
            }.show()
    }
}

class ProfileEditorActivity : StudioActivity() {
    private var refreshAudio: (() -> Unit)? = null
    override fun onResume() {
        super.onResume()
        refreshAudio?.invoke()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val p = Profiles(this)
        val ref = intent.getStringExtra("profile") ?: p.id
        if (ref !in p.ids) { finish(); return }
        val cfg = Config(this,ref)
        page("Edit profile")
        val identity = section("Identity")
        val fields = mutableMapOf<String,EditText>()
        fun input(group: LinearLayout, key: String, title: String, fallback: String = "") =
            field(group,title,p.field(key,fallback,ref)).also { fields[key]=it }
        val name = input(identity,"name","Name",p.name(ref))
        input(identity,"icon","Icon or initials","🎙")
        var color = p.color(ref)
        chooseColor(identity,"Profile color",color) { color=it }

        val audio = section("Recording")
        val audioSummary = row(audio,"Audio quality","") {
            startActivity(Intent(this,SettingsActivity::class.java).putExtra("audio_profile",ref))
        }
        val files = section("Files")
        var folder = cfg.saveRecordingsFolder
        lateinit var path: TextView
        path = row(files,"Save recordings in",folder) {
            launchFolderPicker(folder) { if (!it.isNullOrBlank()) { folder = it; path.text = it } }
        }
        val sub = input(files,"sub","Subfolders").apply { hint = "Optional · {year}/{month}" }
        val pattern = field(files,"Filename",cfg.filenamePattern)
        val title = input(files,"title","Title").apply { hint = "Defaults to profile name" }
        val tokens = listOf("profile","title","date","time","year","month","day","counter","duration","device")
        files.addView(action("Insert filename field") {
            AlertDialog.Builder(this).setTitle("Add at cursor")
                .setItems(tokens.toTypedArray()) { _,index ->
                    val start = pattern.selectionStart.coerceAtLeast(0)
                    pattern.text.insert(start,"{${tokens[index]}}")
                    pattern.requestFocus()
                }.show()
        })
        val preview = note(files,"")
        fun update() {
            val naming = Naming(name.text.toString(),title.text.toString(),p.nextCounter(ref))
            val parts = sub.text.split('/').filter { it.isNotBlank() } + pattern.text.toString()
            preview.text = "Example\n" + parts.joinToString("/") { naming.render(it,95) } + "." + cfg.getExtension()
        }
        listOf(name,title,pattern,sub).forEach { it.doAfterTextChanged { update() } }
        refreshAudio = {
            audioSummary.text = "${cfg.getExtensionText()}  ·  ${cfg.bitrate/1000} kbps  ·  ${cfg.samplingRate} Hz\n" +
                cfg.getMicrophoneModeText(cfg.microphoneMode)
            update()
        }

        val automation = section("After saving")
        var automate = p.field("automate","",ref) == "yes"
        val instructions = label("Automate → Broadcast receive\norg.fossify.voicerecorder.RECORDING_SAVED\n\nExtras · filename, path, profile",14,false,muted)
        instructions.setTextIsSelectable(true)
        toggle(automation,"Notify LlamaLab Automate",automate) {
            automate=it
            instructions.visibility = if (it) View.VISIBLE else View.GONE
        }
        instructions.visibility = if (automate) View.VISIBLE else View.GONE
        automation.addView(instructions)
        val limits = section("Automatic stop")
        val duration = input(limits,"limit","Duration in seconds","0")
        val silence = input(limits,"silence","Quiet seconds","0")
        listOf(duration,silence).forEach { it.inputType = InputType.TYPE_CLASS_NUMBER }
        note(limits,"Set either limit to 0 to turn it off.")
        if (ref != "0") {
            val remove = section("Manage")
            row(remove,"Remove profile","Keep all recordings") {
                AlertDialog.Builder(this).setMessage("Remove ${p.name(ref)}? Files will stay in their folders.")
                    .setPositiveButton("Remove") { _,_ ->
                        p.prefs.edit().putString("ids",(p.ids-ref).joinToString(",")).apply()
                        if (p.id == ref) p.select("0")
                        updateWidgets(RecorderService.isRunning)
                        finish()
                    }.setNegativeButton("Cancel",null).show()
            }
        }
        footer.addView(action("Save profile",true) {
            fun error(view:EditText, text:String) {
                view.requestFocus()
                view.error = text
            }
            if (name.text.isBlank()) { error(name,"Enter a name"); return@action }
            if (pattern.text.isBlank()) { error(pattern,"Enter a filename"); return@action }
            if (sub.text.split('/').size>5 || "{duration}" in sub.text.toString()) {
                error(sub,"Use up to five folders without duration"); return@action
            }
            for (v in listOf(duration,silence)) if ((v.text.toString().toIntOrNull() ?: -1)<0) {
                error(v,"Use a whole number or 0"); return@action
            }
            val edit = p.prefs.edit()
            fields.forEach { (key,v) -> edit.putString("$ref.$key",v.text.toString().trim()) }
            edit.putString("$ref.color","#%06X".format(color and 0xffffff))
                .putString("$ref.automate",if (automate) "yes" else "no").apply()
            cfg.filenamePattern = pattern.text.toString().trim()
            cfg.saveRecordingsFolder = folder
            updateWidgets(RecorderService.isRunning)
            finish()
        })
    }
}
