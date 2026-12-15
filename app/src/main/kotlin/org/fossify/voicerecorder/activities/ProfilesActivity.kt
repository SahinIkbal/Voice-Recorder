package org.fossify.voicerecorder.activities

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.*
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.fossify.commons.extensions.getContrastColor
import org.fossify.commons.extensions.getProperTextColor
import androidx.core.widget.doAfterTextChanged
import org.fossify.voicerecorder.extensions.*
import org.fossify.voicerecorder.helpers.*
import org.fossify.voicerecorder.services.RecorderService

class ProfilesActivity : SimpleActivity() {
    private val p by lazy { Profiles(this) }
    private val dp get() = resources.displayMetrics.density
    private lateinit var body: LinearLayout
    private fun note(value:String) = TextView(this).apply {
        text = value
        setTextColor(getProperTextColor())
        setPadding(0,(12*dp).toInt(),0,(4*dp).toInt())
        body.addView(this)
    }
    private fun button(value:String, click:()->Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        setOnClickListener { click() }
        body.addView(this)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showProfiles()
    }
    private fun showProfiles() {
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20*dp).toInt()
            setPadding(pad,pad/2,pad,pad)
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(ScrollView(this@ProfilesActivity).apply { addView(body) },
                LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        ViewCompat.setOnApplyWindowInsetsListener(page) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(safe.left,safe.top,safe.right,safe.bottom)
            insets
        }
        setContentView(page)
        note("Recording profiles").textSize = 26f
        note("Choose a profile, then tap Save profile to return. Changes apply to your next recording.")
        for (ref in p.ids) {
            button((if (p.id == ref) "✓  " else "") + p.label(ref)) {
                p.select(ref)
                refresh()
                if (intent.getBooleanExtra("pick",false)) finish() else showProfiles()
            }.apply { setBackgroundColor(p.color(ref)); setTextColor(p.color(ref).getContrastColor()) }
        }
        button("Add a preset") {
            val presets = listOf("Meeting","Ideas","Lecture","Personal","Tasks","Music")
            val icons = listOf("💼","💡","📚","📓","✓","♫")
            val colors = listOf("#225D69","#975218","#514F9B","#97375D","#316444","#364E85")
            AlertDialog.Builder(this).setTitle("Create from a preset")
                .setItems(presets.toTypedArray()) { _,index ->
                    p.create(presets[index])
                    p.prefs.edit().putString("${p.id}.icon",icons[index])
                        .putString("${p.id}.color",colors[index])
                        .putString("${p.id}.sub","{profile}").apply()
                    config.bitrate = if (index == 1 || index == 4) 96000 else 192000
                    if (index == 5) { config.extension = EXTENSION_WAV; config.bitrate = 768000 }
                    refresh()
                    showProfiles()
                }.show()
        }
        button("+ New profile") {
            val input = EditText(this).apply { hint = "e.g. Meetings"; setSingleLine() }
            AlertDialog.Builder(this).setTitle("Profile name").setView(input)
                .setPositiveButton("Create") { _,_ ->
                    val name = input.text.toString().trim()
                    if (name.isNotBlank()) { p.create(name); refresh(); showProfiles() }
                }.setNegativeButton("Cancel",null).show()
        }
        note("Editing  ·  "+p.name()).textSize = 21f
        val audio = button("Audio settings  ·  "+config.getExtensionText()) {}
        note("Format, bitrate, sample rate and microphone. Opening audio settings saves this profile.")
        val automate = CheckBox(this).apply {
            text = "Notify LlamaLab Automate after a successful save"
            setTextColor(getProperTextColor())
            isChecked = p.field("automate") == "yes"
            body.addView(this)
        }
        val instructions = note("Automate → Broadcast receive\nAction  org.fossify.voicerecorder.RECORDING_SAVED\nExtras  filename, path, profile. Start the listening flow once and loop back to receive.")
        instructions.setTextIsSelectable(true)
        instructions.visibility = if (automate.isChecked) android.view.View.VISIBLE else android.view.View.GONE
        automate.setOnCheckedChangeListener { _,enabled ->
            instructions.visibility = if (enabled) android.view.View.VISIBLE else android.view.View.GONE
        }
        val ref = p.id
        val fields = mutableMapOf<String,EditText>()
        fun field(key:String,label:String,default:String=""):EditText {
            note(label)
            return EditText(this).apply {
                setSingleLine()
                setTextColor(getProperTextColor())
                setText(p.field(key,default))
                fields[key] = this
                body.addView(this)
            }
        }
        note("Files").textSize = 20f
        val name = field("name","Profile name",p.name())

        var folder = config.saveRecordingsFolder
        note("Save recordings in")
        val path = note(folder)
        button("Choose folder") {
            launchFolderPicker(folder) { if (!it.isNullOrBlank()) { folder = it; path.text = it } }
        }
        val sub = field("sub","Optional subfolders, e.g. {year}/{month}")
        val title = field("title","Title for this profile")
        val pattern = field("","Filename without extension",config.filenamePattern)
        note("{profile}  {title}  {date}  {time}  {year}  {month}  {day}  {counter}  {duration}  {device}\nLegacy %Y%M%D_%h%m%s also works.")
        val preview = note("")
        fun update() {
            val n = Naming(name.text.toString(),title.text.toString(),p.nextCounter())
            preview.text = "Preview  ·  " + (sub.text.toString().split('/').filter { it.isNotBlank() } +
                pattern.text.toString()).joinToString("/") { n.render(it,95) } + "." + config.getExtension()
        }
        listOf(name,title,pattern,sub).forEach { it.doAfterTextChanged { update() } }
        update()
        note("Automatic stop").textSize = 20f
        val max = field("limit","Stop after seconds (0 disables)","0")
        val silence = field("silence","Stop after consecutive quiet seconds (0 disables)","0")
        max.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        silence.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        note("Appearance").textSize = 20f
        field("icon","Icon (emoji)","🎙")
        val color = field("color","Widget color (#RRGGBB)","#225D69")
        fun save():Boolean {
            if (p.id != ref) { showProfiles(); return false }
            if (name.text.isBlank() || pattern.text.isBlank() || !Regex("#[0-9a-fA-F]{6}").matches(color.text) ||
                listOf(max,silence).any { (it.text.toString().toIntOrNull() ?: -1) < 0 } ||
                sub.text.split('/').size > 5 || "{duration}" in sub.text.toString()) {
                Toast.makeText(this,"Check name, color, filename and seconds. Use up to five subfolders without duration.",Toast.LENGTH_LONG).show()
                return false
            }
            val edit = p.prefs.edit()
            fields.filterKeys { it.isNotEmpty() }.forEach { (key,v) -> edit.putString("$ref.$key",v.text.toString().trim()) }
            edit.putString("$ref.automate",if (automate.isChecked) "yes" else "no").apply()
            config.filenamePattern = pattern.text.toString().trim()
            config.saveRecordingsFolder = folder
            refresh()
            return true
        }
        page.addView(Button(this).apply {
            isAllCaps = false
            text = "Save profile"
            setOnClickListener { if (save()) finish() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            val margin = (16*dp).toInt()
            setMargins(margin,0,margin,margin/2)
        })
        audio.setOnClickListener {
            if (save()) {
                startActivity(Intent(this,SettingsActivity::class.java).putExtra("show_audio",true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
                finish()
            }
        }
        if (ref != "0") button("Remove profile") {
            AlertDialog.Builder(this).setMessage("Remove this profile? Files will stay in their folders.")
                .setPositiveButton("Remove") { _,_ ->
                    p.prefs.edit().putString("ids",(p.ids-ref).joinToString(",")).apply()
                    p.select("0"); refresh(); showProfiles()
                }.setNegativeButton("Cancel",null).show()
        }
    }
    private fun refresh() = updateWidgets(RecorderService.isRunning)
}
