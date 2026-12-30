package com.mcode.grammarkey.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.mcode.grammarkey.R
import kotlin.math.min

/**
 * A hand-drawn QWERTY keyboard: multi-touch, key preview popups, long-press
 * accented characters, an optional number row and an editor-aware action key.
 */
class KeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /** Keys that act the moment they are touched (delete, enter, page switches). */
    var onKeyDown: ((KeyDef) -> Unit)? = null

    /** Character keys commit here so a long press can cancel them. */
    var onKeyUp: ((KeyDef) -> Unit)? = null
    var onShiftTapped: (() -> Unit)? = null
    var onSpaceDoubleTap: (() -> Unit)? = null
    var onAccentChosen: ((Char) -> Unit)? = null

    var shiftState: ShiftState = ShiftState.OFF
        set(value) { field = value; invalidate() }

    var page: KeyboardPage = KeyboardPage.LETTERS
        set(value) { field = value; rebuild(); invalidate() }

    /** Empty means "draw the return arrow" instead of a word. */
    var enterLabel: String = ""
        set(value) { field = value; invalidate() }

    var showNumberRow: Boolean = false
        set(value) { field = value; rebuild(); invalidate() }

    private var rows: List<List<KeyDef>> = KeyboardModel.LETTERS
    private val keyRects = ArrayList<RectF>()
    private val keyList = ArrayList<KeyDef>()
    private val pointerKeys = HashMap<Int, Int>()
    private val pressedKeys = HashSet<Int>()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val iconPath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var colorBg = 0
    private var colorKey = 0
    private var colorMod = 0
    private var colorPressed = 0
    private var colorAccent = 0
    private var colorText = 0
    private var colorTextSecondary = 0
    private var colorOnAccent = Color.WHITE

    private val handler = Handler(Looper.getMainLooper())
    private var previewPopup: PopupWindow? = null
    private var previewText: TextView? = null
    private var accentPopup: PopupWindow? = null
    private val accentRects = ArrayList<RectF>()
    private val accentChips = ArrayList<TextView>()
    private var accentSelected = -1
    private var accentChars = CharArray(0)
    private var longPressKey: KeyDef? = null
    private var lastSpaceTap = 0L
    private var keyTextSize = 0f
    private var modifierSize = 0f

    private val longPressRunnable = Runnable {
        val def = longPressKey ?: return@Runnable
        if (def.type != KeyType.CHAR || def.output.isEmpty()) return@Runnable
        val variants = KeyboardModel.ACCENTS[def.output[0].lowercaseChar()] ?: return@Runnable
        if (variants.isEmpty()) return@Runnable
        showAccentPopup(def, variants)
    }

    init {
        readColors()
        setBackgroundColor(colorBg)
        isFocusable = false
    }

    private fun readColors() {
        colorBg = ContextCompat.getColor(context, R.color.ime_bg)
        colorKey = ContextCompat.getColor(context, R.color.key_bg)
        colorMod = ContextCompat.getColor(context, R.color.key_mod_bg)
        colorPressed = ContextCompat.getColor(context, R.color.key_pressed_bg)
        colorAccent = ContextCompat.getColor(context, R.color.key_accent_bg)
        colorText = ContextCompat.getColor(context, R.color.key_text)
        colorTextSecondary = ContextCompat.getColor(context, R.color.key_secondary_text)
    }

    fun refreshTheme() {
        readColors()
        setBackgroundColor(colorBg)
        invalidate()
    }

    private fun rebuild() {
        val base = if (page == KeyboardPage.LETTERS) KeyboardModel.LETTERS else KeyboardModel.SYMBOLS
        rows = if (showNumberRow && page == KeyboardPage.LETTERS) {
            KeyboardModel.DIGITS + base
        } else {
            base
        }
        layoutKeys(width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutKeys(w, h)
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    private fun layoutKeys(w: Int, h: Int) {
        keyRects.clear()
        keyList.clear()
        if (w <= 0 || h <= 0) return
        // Gboard-like proportions: slim side margins, slightly wider row gaps,
        // and lettering that grows with the key height so the keyboard looks
        // right on any screen size.
        val gapX = dp(4f)
        val gapY = dp(7f)
        val padX = dp(4f)
        val padY = dp(6f)
        val usable = w - padX * 2
        val rowH = (h - padY * 2) / rows.size
        keyTextSize = (rowH * 0.42f).coerceIn(dp(15f), dp(24f))
        modifierSize = (rowH * 0.50f).coerceIn(dp(20f), dp(28f))

        for ((rowIndex, row) in rows.withIndex()) {
            var total = 0f
            for (k in row) total += k.weight
            var x = padX
            for (k in row) {
                val kw = usable * k.weight / total - gapX
                val top = padY + rowIndex * rowH
                val bottom = top + rowH - gapY
                keyRects.add(RectF(x, top, x + kw, bottom))
                keyList.add(k)
                x += kw + gapX
            }
        }
    }

    private fun keyAt(x: Float, y: Float): Int {
        for (i in keyRects.indices) {
            val r = keyRects[i]
            if (x >= r.left && x <= r.right && y >= r.top && y <= r.bottom) return i
        }
        return -1
    }

    // ------------------------------------------------------------- touch

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                val pid = event.getPointerId(idx)
                val x = event.getX(idx)
                val y = event.getY(idx)
                val keyIndex = keyAt(x, y)
                if (keyIndex >= 0) {
                    pointerKeys[pid] = keyIndex
                    val def = keyList[keyIndex]
                    longPressKey = def
                    handler.removeCallbacks(longPressRunnable)
                    if (def.type == KeyType.SHIFT) {
                        onShiftTapped?.invoke()
                    } else {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        showPreview(def, keyRects[keyIndex])
                        when (def.type) {
                            KeyType.BACKSPACE, KeyType.ENTER, KeyType.SYMBOLS, KeyType.LETTERS ->
                                onKeyDown?.invoke(def)
                            KeyType.CHAR -> handler.postDelayed(longPressRunnable, 320)
                            KeyType.SPACE -> {
                                val now = System.currentTimeMillis()
                                if (now - lastSpaceTap in 120..450) {
                                    onSpaceDoubleTap?.invoke()
                                    lastSpaceTap = 0L
                                } else {
                                    lastSpaceTap = now
                                    onKeyDown?.invoke(def)
                                }
                            }
                            else -> {}
                        }
                    }
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val pid = event.getPointerId(i)
                    val old = pointerKeys[pid] ?: continue
                    val keyIndex = keyAt(event.getX(i), event.getY(i))
                    if (keyIndex != old) {
                        pointerKeys[pid] = keyIndex
                        val def = keyList[keyIndex]
                        if (accentPopup != null) {
                            updateAccentSelection(event.getX(i), event.getY(i))
                        } else {
                            handler.removeCallbacks(longPressRunnable)
                            longPressKey = null
                            showPreview(def, keyRects[keyIndex])
                        }
                    }
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val pid = event.getPointerId(event.actionIndex)
                val keyIndex = pointerKeys[pid]
                if (keyIndex != null) {
                    val def = keyList[keyIndex]
                    handler.removeCallbacks(longPressRunnable)
                    longPressKey = null
                    if (accentPopup != null) {
                        val chosen = if (accentSelected in accentChars.indices) accentChars[accentSelected] else null
                        dismissAccentPopup()
                        if (chosen != null) {
                            onAccentChosen?.invoke(chosen)
                        } else {
                            onKeyUp?.invoke(def)
                        }
                    } else {
                        hidePreview()
                        when (def.type) {
                            KeyType.CHAR -> onKeyUp?.invoke(def)
                            KeyType.BACKSPACE -> onKeyUp?.invoke(def)
                            else -> {}
                        }
                    }
                    pointerKeys.remove(pid)
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                pointerKeys.clear()
                handler.removeCallbacks(longPressRunnable)
                longPressKey = null
                hidePreview()
                dismissAccentPopup()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    // ----------------------------------------------------------- popups

    private fun showPreview(def: KeyDef, rect: RectF) {
        if (def.type != KeyType.CHAR) {
            hidePreview()
            return
        }
        val label = displayLabel(def)
        if (label.isEmpty()) {
            hidePreview()
            return
        }

        // One reusable bubble: allocating a TextView and adding a window for
        // every key press made fast typing stutter.
        val tv = previewText ?: TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 21f
            setPadding(dp(14f).toInt(), dp(9f).toInt(), dp(14f).toInt(), dp(9f).toInt())
            background = ContextCompat.getDrawable(context, R.drawable.key_preview_bg)
            elevation = dp(6f)
        }.also { previewText = it }
        tv.setTextColor(colorText)
        if (tv.text.toString() != label) tv.text = label

        tv.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        var popup = previewPopup
        if (popup == null) {
            popup = PopupWindow(tv, tv.measuredWidth, tv.measuredHeight, false).apply {
                isTouchable = false
                isFocusable = false
                setBackgroundDrawable(null)
                elevation = dp(8f)
            }
            previewPopup = popup
        } else {
            popup.width = tv.measuredWidth
            popup.height = tv.measuredHeight
        }

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val x = loc[0] + rect.centerX() - tv.measuredWidth / 2f
        var y = loc[1] + rect.top - tv.measuredHeight - dp(4f)
        if (y < 0) y = loc[1] + rect.bottom + dp(4f)
        try {
            if (popup.isShowing) {
                popup.update(x.toInt(), y.toInt(), tv.measuredWidth, tv.measuredHeight)
            } else {
                popup.showAtLocation(this, Gravity.NO_GRAVITY, x.toInt(), y.toInt())
            }
        } catch (t: Throwable) {
            popup.dismiss()
        }
    }

    private fun hidePreview() {
        previewPopup?.let { if (it.isShowing) it.dismiss() }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        previewPopup?.dismiss()
        previewPopup = null
        previewText = null
        dismissAccentPopup()
    }

    private fun showAccentPopup(def: KeyDef, variants: String) {
        hidePreview()
        dismissAccentPopup()
        accentChars = variants.toCharArray()

        val strip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4f).toInt(), dp(4f).toInt(), dp(4f).toInt(), dp(4f).toInt())
            background = ContextCompat.getDrawable(context, R.drawable.popup_chip_bg)
        }
        val chips = ArrayList<TextView>()
        for (c in accentChars) {
            val chip = TextView(context).apply {
                text = c.toString()
                gravity = Gravity.CENTER
                textSize = 20f
                setTextColor(colorText)
                setPadding(dp(14f).toInt(), dp(8f).toInt(), dp(14f).toInt(), dp(8f).toInt())
                background = ContextCompat.getDrawable(context, R.drawable.popup_chip_bg)
            }
            chips.add(chip)
            strip.addView(chip)
        }

        strip.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val popup = PopupWindow(strip, strip.measuredWidth, strip.measuredHeight, false)
        popup.isFocusable = false
        popup.setBackgroundDrawable(null)
        popup.elevation = dp(8f)

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val keyRect = keyRects.getOrNull(pointerKeys.values.firstOrNull() ?: 0)
        val anchorTop = keyRect?.top ?: 0f
        var x = loc[0] + (keyRect?.centerX() ?: 0f) - strip.measuredWidth / 2f
        if (x < 0) x = 0f
        val y = loc[1] + anchorTop - strip.measuredHeight - dp(4f)
        try {
            popup.showAtLocation(this, Gravity.NO_GRAVITY, x.toInt(), y.toInt())
            accentPopup = popup
        } catch (t: Throwable) {
            popup.dismiss()
            return
        }
        accentSelected = -1
        accentChips.clear()
        accentChips.addAll(chips)

        // chip positions in screen coordinates, for drag-to-select
        accentRects.clear()
        val stripLoc = IntArray(2)
        strip.getLocationOnScreen(stripLoc)
        var cx = stripLoc[0].toFloat()
        for (chip in chips) {
            accentRects.add(
                RectF(cx, stripLoc[1].toFloat(), cx + chip.width, stripLoc[1] + strip.height.toFloat())
            )
            cx += chip.width
        }
    }

    private fun updateAccentSelection(x: Float, y: Float) {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val sx = loc[0] + x
        val sy = loc[1] + y
        var found = -1
        for (i in accentRects.indices) {
            if (accentRects[i].contains(sx, sy)) { found = i; break }
        }
        if (found != accentSelected) {
            accentSelected = found
            for (i in accentChips.indices) {
                val chip = accentChips[i]
                chip.background = ContextCompat.getDrawable(
                    context,
                    if (i == found) R.drawable.popup_chip_selected_bg else R.drawable.popup_chip_bg
                )
                chip.setTextColor(if (i == found) colorOnAccent else colorText)
            }
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    private fun dismissAccentPopup() {
        accentPopup?.dismiss()
        accentPopup = null
        accentRects.clear()
        accentChips.clear()
        accentSelected = -1
        accentChars = CharArray(0)
    }

    // ------------------------------------------------------------ drawing

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (keyRects.isEmpty()) layoutKeys(width, height)

        pressedKeys.clear()
        for (v in pointerKeys.values) pressedKeys.add(v)

        for (i in keyRects.indices) {
            val r = keyRects[i]
            val def = keyList[i]
            val pressed = pressedKeys.contains(i)
            val isAction = def.type == KeyType.ENTER
            val isModifier = def.type == KeyType.SHIFT ||
                def.type == KeyType.BACKSPACE ||
                def.type == KeyType.SYMBOLS ||
                def.type == KeyType.LETTERS

            bgPaint.color = when {
                pressed -> colorPressed
                isAction -> colorAccent
                isModifier -> colorMod
                else -> colorKey
            }
            val radius = dp(8f)
            canvas.drawRoundRect(r, radius, radius, bgPaint)

            when (def.type) {
                KeyType.SHIFT -> drawShift(canvas, r, isAction)
                KeyType.BACKSPACE -> drawBackspace(canvas, r, isAction)
                KeyType.ENTER -> drawEnter(canvas, r)
                KeyType.SPACE -> drawSpace(canvas, r)
                KeyType.CHAR -> drawChar(canvas, r, def)
                else -> drawLabel(canvas, r, def.label, false, 13f)
            }
        }
    }

    private fun displayLabel(def: KeyDef): String = when (def.type) {
        KeyType.CHAR -> if (shiftState != ShiftState.OFF) def.output.uppercase() else def.output
        KeyType.ENTER -> enterLabel
        else -> def.label
    }

    private fun labelColor(onAccent: Boolean): Int = if (onAccent) colorOnAccent else colorText

    private fun drawChar(canvas: Canvas, r: RectF, def: KeyDef) {
        val upper = shiftState != ShiftState.OFF
        val ch = if (upper) def.output.uppercase() else def.output
        textPaint.color = labelColor(false)
        textPaint.textSize = if (keyTextSize > 0f) keyTextSize else dp(20f)
        textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textPaint.textAlign = Paint.Align.CENTER
        val baseline = r.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(ch, r.centerX(), baseline, textPaint)
    }

    private fun drawLabel(canvas: Canvas, r: RectF, text: String, onAccent: Boolean, sizeSp: Float) {
        if (text.isEmpty()) return
        textPaint.color = labelColor(onAccent)
        textPaint.textSize = dp(sizeSp)
        textPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textPaint.textAlign = Paint.Align.CENTER
        val baseline = r.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(text, r.centerX(), baseline, textPaint)
    }

    private fun drawSpace(canvas: Canvas, r: RectF) {
        textPaint.color = colorTextSecondary
        textPaint.textSize = dp(12f)
        textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textPaint.textAlign = Paint.Align.CENTER
        val baseline = r.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText("space", r.centerX(), baseline, textPaint)
    }

    /**
     * Solid modifier glyphs on a 24x24 grid (Material geometry), so the shift,
     * delete and return keys read the way every other keyboard draws them.
     */
    private fun modifierPath(type: KeyType, cx: Float, cy: Float, size: Float): Path {
        val p = Path()
        val k = size / 24f
        val ox = cx - size / 2f
        val oy = cy - size / 2f
        fun x(v: Float) = ox + v * k
        fun y(v: Float) = oy + v * k

        when (type) {
            KeyType.SHIFT -> {
                p.moveTo(x(4f), y(12f))
                p.lineTo(x(5.41f), y(13.41f))
                p.lineTo(x(11f), y(7.83f))
                p.lineTo(x(11f), y(22f))
                p.lineTo(x(13f), y(22f))
                p.lineTo(x(13f), y(7.83f))
                p.lineTo(x(18.58f), y(13.42f))
                p.lineTo(x(20f), y(12f))
                p.lineTo(x(12f), y(4f))
                p.close()
            }

            KeyType.BACKSPACE -> {
                // body
                p.moveTo(x(22f), y(3f))
                p.lineTo(x(7f), y(3f))
                p.cubicTo(x(6.31f), y(3f), x(5.77f), y(3.35f), x(5.41f), y(3.88f))
                p.lineTo(x(0f), y(12f))
                p.lineTo(x(5.41f), y(20.11f))
                p.cubicTo(x(5.77f), y(20.64f), x(6.31f), y(21f), x(7f), y(21f))
                p.lineTo(x(22f), y(21f))
                p.cubicTo(x(23.1f), y(21f), x(24f), y(20.1f), x(24f), y(19f))
                p.lineTo(x(24f), y(5f))
                p.cubicTo(x(24f), y(3.9f), x(23.1f), y(3f), x(22f), y(3f))
                p.close()
                // the X is wound the other way, so it is cut out of the body
                p.moveTo(x(19f), y(15.59f))
                p.lineTo(x(17.59f), y(17f))
                p.lineTo(x(14f), y(13.41f))
                p.lineTo(x(10.41f), y(17f))
                p.lineTo(x(9f), y(15.59f))
                p.lineTo(x(12.59f), y(12f))
                p.lineTo(x(9f), y(8.41f))
                p.lineTo(x(10.41f), y(7f))
                p.lineTo(x(14f), y(10.59f))
                p.lineTo(x(17.59f), y(7f))
                p.lineTo(x(19f), y(8.41f))
                p.lineTo(x(15.41f), y(12f))
                p.lineTo(x(19f), y(15.59f))
                p.close()
            }

            KeyType.ENTER -> {
                p.moveTo(x(19f), y(7f))
                p.lineTo(x(19f), y(11f))
                p.lineTo(x(5.83f), y(11f))
                p.lineTo(x(9.41f), y(7.41f))
                p.lineTo(x(8f), y(6f))
                p.lineTo(x(2f), y(12f))
                p.lineTo(x(8f), y(18f))
                p.lineTo(x(9.41f), y(16.59f))
                p.lineTo(x(5.83f), y(13f))
                p.lineTo(x(21f), y(13f))
                p.lineTo(x(21f), y(7f))
                p.close()
            }

            else -> {}
        }
        return p
    }

    private fun drawShift(canvas: Canvas, r: RectF, onAccent: Boolean) {
        val size = if (modifierSize > 0f) modifierSize else dp(24f)
        val p = modifierPath(KeyType.SHIFT, r.centerX(), r.centerY(), size)
        fillPaint.color = when {
            onAccent -> colorOnAccent
            shiftState != ShiftState.OFF -> colorAccent
            else -> colorText
        }
        canvas.drawPath(p, fillPaint)
        if (shiftState == ShiftState.LOCKED) {
            fillPaint.color = colorAccent
            canvas.drawCircle(r.centerX(), r.centerY() + size * 0.46f, dp(2.5f), fillPaint)
        }
    }

    private fun drawBackspace(canvas: Canvas, r: RectF, onAccent: Boolean) {
        val size = if (modifierSize > 0f) modifierSize * 1.05f else dp(26f)
        val p = modifierPath(KeyType.BACKSPACE, r.centerX(), r.centerY(), size)
        fillPaint.color = if (onAccent) colorOnAccent else colorText
        canvas.drawPath(p, fillPaint)
    }

    private fun drawEnter(canvas: Canvas, r: RectF) {
        if (enterLabel.isNotEmpty()) {
            drawLabel(canvas, r, enterLabel, true, 13f)
            return
        }
        val size = if (modifierSize > 0f) modifierSize * 1.05f else dp(26f)
        val p = modifierPath(KeyType.ENTER, r.centerX(), r.centerY(), size)
        fillPaint.color = colorOnAccent
        canvas.drawPath(p, fillPaint)
    }
}
