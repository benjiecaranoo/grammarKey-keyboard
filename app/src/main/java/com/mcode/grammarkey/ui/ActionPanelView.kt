package com.mcode.grammarkey.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.mcode.grammarkey.R

/**
 * Slide-up panel with writing actions (fix, tone, AI tools), the list of detected
 * issues and the result of the last action.
 */
class ActionPanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var onAction: ((String) -> Unit)? = null
    var onClose: (() -> Unit)? = null
    var onReplace: (() -> Unit)? = null
    var onInsert: (() -> Unit)? = null
    var onCopy: (() -> Unit)? = null

    private val contentContainer = LinearLayout(context)
    private val resultRow = LinearLayout(context)
    private val headerNote = TextView(context)
    private val actionsRowLayout = LinearLayout(context)

    init {
        orientation = VERTICAL
        val pad = dp(12f)
        setPadding(pad, dp(8f), pad, dp(8f))
        setBackgroundColor(ContextCompat.getColor(context, R.color.ime_bg))

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = "Writing assistant"
            setTextColor(ContextCompat.getColor(context, R.color.key_text))
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        header.addView(title, LayoutParams(0, dp(32f), 1f))
        val close = ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            background = null
            contentDescription = "Close"
            setColorFilter(ContextCompat.getColor(context, R.color.key_secondary_text))
            setOnClickListener { onClose?.invoke() }
        }
        header.addView(close, LayoutParams(dp(34f), dp(34f)))
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        headerNote.setTextColor(ContextCompat.getColor(context, R.color.key_secondary_text))
        headerNote.textSize = 12f
        addView(headerNote, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val scroller = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, dp(4f), 0, dp(2f))
        }
        actionsRowLayout.orientation = HORIZONTAL
        scroller.addView(actionsRowLayout)
        addView(scroller, LayoutParams(LayoutParams.MATCH_PARENT, dp(44f)))

        val scroll = ScrollView(context)
        contentContainer.orientation = VERTICAL
        scroll.addView(contentContainer)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        resultRow.orientation = HORIZONTAL
        resultRow.gravity = Gravity.END
        resultRow.visibility = View.GONE
        resultRow.addView(actionButton("Replace") { onReplace?.invoke() })
        resultRow.addView(actionButton("Insert") { onInsert?.invoke() })
        resultRow.addView(actionButton("Copy") { onCopy?.invoke() })
        addView(resultRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // Which build this is, visible without leaving the keyboard.
        val footer = TextView(context).apply {
            text = "GrammarKey " +
                com.mcode.grammarkey.version.VersionInfo.parse(
                    com.mcode.grammarkey.BuildConfig.VERSION_NAME
                ).display
            setTextColor(ContextCompat.getColor(context, R.color.key_secondary_text))
            textSize = 11f
            setPadding(dp(4f), dp(4f), dp(4f), 0)
        }
        addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int): GradientDrawable {
        val gd = GradientDrawable()
        gd.cornerRadius = dp(10f).toFloat()
        gd.setColor(color)
        return gd
    }

    private fun actionButton(label: String, action: () -> Unit): Button {
        val b = Button(context)
        b.text = label
        b.textSize = 13f
        b.isAllCaps = false
        b.setTextColor(ContextCompat.getColor(context, R.color.key_text))
        b.background = rounded(ContextCompat.getColor(context, R.color.chip_bg))
        b.setOnClickListener { action() }
        val lp = LayoutParams(LayoutParams.WRAP_CONTENT, dp(38f))
        lp.marginStart = dp(6f)
        b.layoutParams = lp
        return b
    }

    fun setActions(list: List<Pair<String, String>>) {
        actionsRowLayout.removeAllViews()
        for ((id, label) in list) {
            val b = Button(context)
            b.text = label
            b.textSize = 13f
            b.isAllCaps = false
            b.setTextColor(ContextCompat.getColor(context, R.color.key_text))
            b.background = rounded(ContextCompat.getColor(context, R.color.chip_bg))
            b.setPadding(dp(12f), 0, dp(12f), 0)
            b.setOnClickListener { onAction?.invoke(id) }
            val lp = LayoutParams(LayoutParams.WRAP_CONTENT, dp(34f))
            lp.marginEnd = dp(6f)
            b.layoutParams = lp
            actionsRowLayout.addView(b)
        }
    }

    fun setNote(note: String) {
        headerNote.text = note
        headerNote.visibility = if (note.isEmpty()) View.GONE else View.VISIBLE
    }

    fun showMessage(msg: String) {
        contentContainer.removeAllViews()
        val tv = TextView(context).apply {
            text = msg
            setTextColor(ContextCompat.getColor(context, R.color.key_secondary_text))
            textSize = 14f
            setPadding(dp(8f), dp(12f), dp(8f), dp(8f))
        }
        contentContainer.addView(tv)
        resultRow.visibility = View.GONE
    }

    fun showIssues(rows: List<Pair<String, () -> Unit>>, emptyMessage: String) {
        contentContainer.removeAllViews()
        resultRow.visibility = View.GONE
        if (rows.isEmpty()) {
            showMessage(emptyMessage)
            return
        }
        for ((label, action) in rows) {
            val tv = TextView(context).apply {
                text = label
                setTextColor(ContextCompat.getColor(context, R.color.key_text))
                textSize = 14f
                setPadding(dp(10f), dp(9f), dp(10f), dp(9f))
                background = rounded(ContextCompat.getColor(context, R.color.chip_bg))
                setOnClickListener { action() }
            }
            val lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(6f)
            contentContainer.addView(tv, lp)
        }
    }

    fun showResult(text: String, note: String = "") {
        contentContainer.removeAllViews()
        if (note.isNotEmpty()) {
            val n = TextView(context).apply {
                this.text = note
                setTextColor(ContextCompat.getColor(context, R.color.key_secondary_text))
                textSize = 12f
                setPadding(dp(2f), dp(2f), dp(2f), dp(6f))
            }
            contentContainer.addView(n)
        }
        val tv = TextView(context).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(context, R.color.key_text))
            textSize = 15f
            setLineSpacing(dp(3f).toFloat(), 1f)
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            background = rounded(ContextCompat.getColor(context, R.color.chip_bg))
        }
        contentContainer.addView(tv)
        resultRow.visibility = View.VISIBLE
    }
}
