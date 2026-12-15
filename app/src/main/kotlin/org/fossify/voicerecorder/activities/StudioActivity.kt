package org.fossify.voicerecorder.activities

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.fossify.commons.extensions.getContrastColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor

internal fun Context.px(dp: Int) = (resources.displayMetrics.density * dp + .5f).toInt()
internal fun Context.panel(color: Int, radius: Int = 20) = GradientDrawable().apply {
    cornerRadius = px(radius).toFloat()
    setColor(color)
}

abstract class StudioActivity : SimpleActivity() {
    protected val ink get() = getProperTextColor()
    protected val accent get() = getProperPrimaryColor()
    protected val muted get() = ColorUtils.setAlphaComponent(ink,175)
    protected val surface get() = ColorUtils.setAlphaComponent(ink,16)
    protected lateinit var header: LinearLayout
    protected lateinit var body: LinearLayout
    protected lateinit var footer: LinearLayout

    protected fun page(title: String, back: () -> Unit = { finish() }) {
        val root = column()
        header = column()
        body = column()
        footer = column()
        val bar = line()
        bar.addView(label("‹",32).apply {
            contentDescription = "Back"
            gravity = Gravity.CENTER
            setOnClickListener { back() }
        },px(48),px(52))
        bar.addView(label(title,23,true),weight())
        header.addView(bar)
        root.addView(header)
        root.addView(ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(body)
        },LinearLayout.LayoutParams(MATCH_PARENT,0,1f))
        root.addView(footer)
        body.setPadding(px(18),0,px(18),px(22))
        footer.setPadding(px(18),px(6),px(18),px(12))
        ViewCompat.setOnApplyWindowInsetsListener(root) { v,ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(b.left,b.top,b.right,b.bottom)
            ins
        }
        setContentView(root)
    }

    protected fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    protected fun line() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    protected fun weight() = LinearLayout.LayoutParams(0,WRAP_CONTENT,1f)
    protected fun label(value: String, size: Int = 15, bold: Boolean = false, color: Int = ink) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium",Typeface.NORMAL)
        }

    protected fun section(title: String): LinearLayout {
        body.addView(label(title,14,true).apply { setPadding(px(4),px(20),0,px(9)) })
        return column().apply {
            background = panel(surface)
            setPadding(px(14),px(4),px(14),px(4))
            body.addView(this)
        }
    }
    protected fun note(group: LinearLayout, value: String) = label(value,13,false,muted).apply {
        setPadding(px(2),px(6),px(2),px(10))
        group.addView(this)
    }
    protected fun action(title: String, primary: Boolean = false, click: () -> Unit) =
        label(title,15,true,if (primary) accent.getContrastColor() else ink).apply {
            gravity = Gravity.CENTER
            minHeight = px(48)
            setPadding(px(12),px(6),px(12),px(6))
            background = panel(if (primary) accent else surface,24)
            isFocusable = true
            setOnClickListener { click() }
        }

    protected fun row(group: LinearLayout, name: String, value: String, onTap: () -> Unit): TextView {
        val valueView = label(value,14,false,muted)
        val text = column().apply {
            addView(label(name,16,true))
            addView(valueView)
        }
        group.addView(line().apply {
            minimumHeight = px(62)
            setPadding(0,px(9),0,px(9))
            addView(text,weight())
            addView(label("›",24,false,muted))
            isFocusable = true
            setOnClickListener { onTap() }
        })
        return valueView
    }

    protected fun toggle(group: LinearLayout, title: String, initial: Boolean, change: (Boolean) -> Unit) {
        group.addView(androidx.appcompat.widget.SwitchCompat(this).apply {
            text = title
            textSize = 15f
            setTextColor(ink)
            minHeight = px(52)
            switchPadding = px(12)
            isChecked = initial
            setOnCheckedChangeListener { _, checked -> change(checked) }
        })
    }

    protected fun field(group: LinearLayout, title: String, value: String, max: Int = 120): EditText {
        group.addView(label(title,13,true,muted).apply { setPadding(0,px(12),0,0) })
        return EditText(this).apply {
            contentDescription = title
            filters = arrayOf(InputFilter.LengthFilter(max.coerceAtLeast(value.length)))
            setSingleLine()
            textSize = 16f
            setTextColor(ink)
            setHintTextColor(muted)
            setText(value)
            backgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink,70))
            group.addView(this)
        }
    }

    protected fun segment(group: LinearLayout, names: List<String>, current: Int, change: (Int) -> Unit) {
        val strip = line()
        fun select(index: Int) {
            for (i in names.indices) {
                val child = strip.getChildAt(i) as TextView
                child.isSelected = i == index
                child.background = if (i == index) panel(accent,16) else null
                child.setTextColor(if (i == index) accent.getContrastColor() else ink)
            }
        }
        names.forEachIndexed { index,title ->
            strip.addView(label(title,13,true).apply {
                gravity = Gravity.CENTER
                minHeight = px(42)
                isFocusable = true
                setOnClickListener { select(index); change(index) }
            },weight())
        }
        select(current)
        group.addView(strip,LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT).apply {
            setMargins(0,px(6),0,px(6))
        })
    }

    protected fun chooseColor(group: LinearLayout, title: String, initial: Int, change: (Int) -> Unit) {
        var color = initial
        val icon = View(this)
        val value = label("",13,false,muted)
        fun paint(c: Int) {
            color = c
            value.text = "#%06X".format(c and 0xffffff)
            icon.background = panel(c,14).apply { setStroke(px(1),ColorUtils.setAlphaComponent(ink,66)) }
        }
        paint(initial)
        group.addView(line().apply {
            minimumHeight = px(52)
            addView(icon,px(28),px(28))
            addView(label(title,15).apply { setPadding(px(10),0,0,0) },weight())
            addView(value)
            setOnClickListener {
                val picker = column().apply { setPadding(px(20),px(12),px(20),0) }
                val hex = EditText(this@StudioActivity).apply { setSingleLine(); setText(value.text) }
                listOf(listOf("#153D46","#196657","#2C4780","#614A8C","#933E51","#223044"),
                    listOf("#82E7D3","#ADCFFB","#D4BEFF","#FF897D","#FFD083","#F1F4FA")).forEach { colors ->
                    picker.addView(line().apply {
                        colors.forEach { code ->
                            addView(TextView(this@StudioActivity).apply {
                                text = "●"
                                textSize = 33f
                                gravity = Gravity.CENTER
                                setTextColor(Color.parseColor(code))
                                contentDescription = code
                                minHeight = px(48)
                                setOnClickListener { hex.setText(code) }
                            },weight())
                        }
                    })
                }
                picker.addView(hex)
                val dialog = AlertDialog.Builder(this@StudioActivity).setTitle(title).setView(picker)
                    .setNegativeButton("Cancel",null).setPositiveButton("Use color",null).show()
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val code = hex.text.toString().trim().removePrefix("#")
                    if (code.length != 6 || code.any { it.digitToIntOrNull(16) == null }) {
                        hex.error = "Use six hex digits"
                    } else {
                        paint(Color.parseColor("#$code"))
                        change(color)
                        dialog.dismiss()
                    }
                }
            }
        })
    }
}
