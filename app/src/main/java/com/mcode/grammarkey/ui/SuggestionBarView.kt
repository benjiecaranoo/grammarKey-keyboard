package com.mcode.grammarkey.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.mcode.grammarkey.R

/**
 * Top strip of the keyboard: quick actions on the left, three suggestion chips,
 * and the writing-assistant button on the right.
 */
class SuggestionBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var onSuggestionClick: ((Int) -> Unit)? = null
    var onGlobe: (() -> Unit)? = null
    var onSettings: (() -> Unit)? = null
    var onClipboard: (() -> Unit)? = null
    var onUndo: (() -> Unit)? = null
    var onTool: (() -> Unit)? = null

    private val chips = ArrayList<TextView>(3)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val pad = dp(6f)
        setPadding(dp(8f), dp(4f), dp(8f), dp(4f))

        addIcon(R.drawable.ic_globe, "Switch keyboard") { onGlobe?.invoke() }
        addIcon(R.drawable.ic_undo, "Undo last change") { onUndo?.invoke() }
        addIcon(R.drawable.ic_clipboard, "Clipboard") { onClipboard?.invoke() }
        addIcon(R.drawable.ic_settings, "Settings") { onSettings?.invoke() }

        for (i in 0..2) {
            val chip = TextView(context)
            chip.layoutParams = LayoutParams(0, dp(36f), 1f).apply {
                marginStart = dp(4f)
                marginEnd = dp(4f)
            }
            chip.gravity = Gravity.CENTER
            chip.setTextColor(ContextCompat.getColor(context, R.color.chip_text))
            chip.textSize = 14f
            chip.maxLines = 1
            chip.ellipsize = android.text.TextUtils.TruncateAt.END
            chip.setPadding(dp(8f), 0, dp(8f), 0)
            chip.isSingleLine = true
            chip.setOnClickListener { onSuggestionClick?.invoke(i) }
            chips.add(chip)
            addView(chip)
        }

        addIcon(R.drawable.ic_magic, "Writing assistant") { onTool?.invoke() }
        refreshTheme()
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    private fun addIcon(res: Int, desc: String, action: () -> Unit) {
        val btn = ImageButton(context)
        btn.setImageResource(res)
        btn.scaleType = ImageView.ScaleType.CENTER_INSIDE
        btn.setPadding(dp(5f), dp(5f), dp(5f), dp(5f))
        btn.background = null
        btn.contentDescription = desc
        btn.setColorFilter(ContextCompat.getColor(context, R.color.key_secondary_text))
        btn.setOnClickListener { action() }
        btn.layoutParams = LayoutParams(dp(32f), dp(32f))
        addView(btn)
    }

    fun refreshTheme() {
        val chipBg = ContextCompat.getColor(context, R.color.chip_bg)
        val chipText = ContextCompat.getColor(context, R.color.chip_text)
        for (chip in chips) {
            val gd = GradientDrawable()
            gd.cornerRadius = dp(10f).toFloat()
            gd.setColor(chipBg)
            chip.background = gd
            chip.setTextColor(chipText)
        }
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (v is ImageButton) {
                v.setColorFilter(ContextCompat.getColor(context, R.color.key_secondary_text))
            }
        }
    }

    fun show(items: List<String>) {
        for (i in chips.indices) {
            val chip = chips[i]
            val text = items.getOrNull(i) ?: ""
            chip.text = text
            chip.visibility = if (text.isEmpty()) View.INVISIBLE else View.VISIBLE
            chip.isEnabled = text.isNotEmpty()
        }
    }

    fun showStatus(label: String) {
        val chip = chips.firstOrNull() ?: return
        chip.text = label
        chip.visibility = View.VISIBLE
        chip.setTextColor(ContextCompat.getColor(context, R.color.key_secondary_text))
        for (i in 1 until chips.size) chips[i].visibility = View.INVISIBLE
    }
}
