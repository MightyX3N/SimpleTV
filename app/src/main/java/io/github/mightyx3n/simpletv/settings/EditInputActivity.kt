package io.github.mightyx3n.simpletv.settings

import android.app.Activity
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.content.ContextCompat
import io.github.mightyx3n.simpletv.R
import io.github.mightyx3n.simpletv.data.Icons
import io.github.mightyx3n.simpletv.data.Prefs
import io.github.mightyx3n.simpletv.ui.FlowLayout
import io.github.mightyx3n.simpletv.ui.colList
import io.github.mightyx3n.simpletv.ui.dp
import io.github.mightyx3n.simpletv.ui.hbox
import io.github.mightyx3n.simpletv.ui.label
import io.github.mightyx3n.simpletv.ui.lp
import io.github.mightyx3n.simpletv.ui.pill
import io.github.mightyx3n.simpletv.ui.text
import io.github.mightyx3n.simpletv.ui.vbox

/** Rename an input (mockup "Rename input"): ready names to pick with the arrows, or type with the TV's keyboard. */
class EditInputActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var key: String
    private lateinit var field: EditText
    private val iconButtons = HashMap<String, ImageButton>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.of(this)
        key = intent.getStringExtra("key") ?: return finish()
        val defaultName = intent.getStringExtra("defaultName") ?: "Input"
        val defaultIcon = intent.getStringExtra("defaultIcon") ?: "box"

        val col = vbox(18).apply { setPadding(dp(48), dp(40), dp(48), dp(40)) }
        val head = vbox(4)
        head.addView(text("Settings › Inputs", 12f, R.color.text_dim))
        head.addView(text(defaultName, 22f, bold = true))
        col.addView(head)

        val nameBox = vbox(8)
        nameBox.addView(label("NAME"))
        field = EditText(this).apply {
            setText(prefs.inputNames[key] ?: "")
            hint = defaultName
            setSingleLine()
            textSize = 16f
            setTextColor(ContextCompat.getColor(this@EditInputActivity, R.color.text))
            setHintTextColor(ContextCompat.getColor(this@EditInputActivity, R.color.text_dim))
            background = ContextCompat.getDrawable(this@EditInputActivity, R.drawable.bg_field)
            setPadding(dp(16), 0, dp(16), 0)
            imeOptions = EditorInfo.IME_ACTION_DONE
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) { save(s.toString()) }
            })
        }
        nameBox.addView(field, LinearLayout.LayoutParams(dp(450), dp(46)))
        val chips = FlowLayout(this, dp(8), dp(8))
        listOf("PlayStation", "Xbox", "Nintendo Switch", "PC", "Blu-ray", "Cable box", "Streaming box", "Soundbar").forEach { n ->
            chips.addView(pill(n) { field.setText(n); field.setSelection(n.length) }.apply { minHeight = dp(32); minimumHeight = dp(32) },
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)))
        }
        nameBox.addView(chips, LinearLayout.LayoutParams(dp(700), ViewGroup.LayoutParams.WRAP_CONTENT))
        nameBox.addView(text("Pick a ready name with the arrows, or press OK on the field to type with the TV's normal keyboard.", 10f, R.color.text_dim, lines = 2))
        col.addView(nameBox)

        val iconBox = vbox(8)
        iconBox.addView(label("ICON"))
        val icons = hbox(10)
        val current = prefs.inputIcons[key] ?: defaultIcon
        Icons.all.forEach { ic ->
            val b = ImageButton(this).apply {
                setImageResource(Icons.res(ic))
                imageTintList = colList(R.color.icon_sel)
                background = ContextCompat.getDrawable(this@EditInputActivity, R.drawable.bg_tile)
                stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(this@EditInputActivity, R.animator.focus_scale_small)
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(14), dp(14), dp(14), dp(14))
                contentDescription = ic
                setOnClickListener { prefs.inputIcons = prefs.inputIcons + (key to ic); markIcon(ic) }
            }
            iconButtons[ic] = b
            icons.addView(b, LinearLayout.LayoutParams(dp(60), dp(60)))
        }
        markIcon(current)
        iconBox.addView(icons)
        col.addView(iconBox)

        val buttons = hbox(10)
        val hide = Button(this, null, 0, R.style.Pill)
        fun hideText() { hide.text = if (key in prefs.hiddenInputs) "Show on home screen" else "Hide from home screen" }
        hideText()
        hide.setOnClickListener {
            prefs.hiddenInputs = if (key in prefs.hiddenInputs) prefs.hiddenInputs - key else prefs.hiddenInputs + key
            hideText()
        }
        buttons.addView(hide, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
        buttons.addView(pill("Reset name") { field.setText(""); prefs.inputIcons = prefs.inputIcons - key; markIcon(defaultIcon) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
        col.addView(buttons, lp().apply { topMargin = dp(8) })

        setContentView(ScrollView(this).apply { addView(col); isFillViewport = true })
        io.github.mightyx3n.simpletv.ui.FocusRoom.install(this)
        chips.getChildAt(0)?.requestFocus()
        col.gravity = Gravity.START
    }

    private fun markIcon(ic: String) {
        iconButtons.forEach { (k, b) ->
            b.foreground = if (k == ic) ContextCompat.getDrawable(this, R.drawable.mark_selected) else null
        }
    }

    private fun save(name: String) {
        prefs.inputNames = if (name.isBlank()) prefs.inputNames - key else prefs.inputNames + (key to name.trim())
    }
}
