package com.atria.board.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import com.atria.board.theme.KeyboardTheme
import com.atria.board.theme.ThemeRepository
import kotlin.math.max
import kotlin.math.min

class KeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var listener: KeyboardListener? = null

    private var theme: KeyboardTheme = ThemeRepository.current()
    private var mode: KeyboardMode = KeyboardMode.LETTERS
    private var rows: List<KeyRow> = KeyboardLayouts.letters()

    private var shifted: Boolean = false
    private var capsLocked: Boolean = false
    private var lastShiftTapMs: Long = 0L

    private var enterLabel: String = "↵"
    private var spaceLabel: String = "space"
    private var keyTypeface: Typeface = Typeface.DEFAULT

    var hapticsEnabled: Boolean = true

    // Layout
    private val keyRects = ArrayList<RectF>()
    private val keyRowIndex = ArrayList<Int>()
    private val keyColIndex = ArrayList<Int>()
    private val flatKeys = ArrayList<Key>()
    private val rowTops = FloatArray(4)
    private val rowBottoms = FloatArray(4)

    private val keyRadiusPx = dp(6f)
    private val keyHPad = dp(3f)
    private val keyVPad = dp(4f)
    private val labelTextSize = sp(20f)
    private val specialTextSize = sp(16f)
    private val hintTextSize = sp(10f)

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = theme.keyText
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = theme.keyHint
        textSize = hintTextSize
    }

    // Touch state
    private var pressedIndex: Int = -1
    private var pressedPointerId: Int = -1
    private var longPressFired: Boolean = false
    private var repeatFiring: Boolean = false

    private val handler = Handler(Looper.getMainLooper())

    private val longPressRunnable = Runnable {
        val idx = pressedIndex
        if (idx < 0 || idx >= flatKeys.size) return@Runnable
        val key = flatKeys[idx]
        when (key.action) {
            KeyAction.BACKSPACE -> {
                // start repeating
                repeatFiring = true
                handler.post(repeatRunnable)
            }
            KeyAction.CHARACTER -> {
                val lp = key.longPressCode
                if (lp != null) {
                    longPressFired = true
                    performHaptic()
                    listener?.onCharacter(lp)
                    if (shifted && !capsLocked) {
                        shifted = false
                        listener?.onShiftChanged(shifted, capsLocked)
                        invalidate()
                    }
                }
            }
            KeyAction.COMMA -> {
                longPressFired = true
                performHaptic()
                listener?.onCommaLongPress()
            }
            KeyAction.SWITCH_FONT -> {
                longPressFired = true
                performHaptic()
                listener?.onOpenFontPicker()
            }
            else -> { /* no-op */ }
        }
    }

    private val repeatRunnable = object : Runnable {
        override fun run() {
            if (!repeatFiring || pressedIndex < 0) return
            val key = flatKeys.getOrNull(pressedIndex) ?: return
            if (key.action == KeyAction.BACKSPACE) {
                listener?.onBackspace()
                handler.postDelayed(this, REPEAT_INTERVAL_MS)
            }
        }
    }

    // Key preview popup
    private var previewIndex: Int = -1
    private val previewRect = RectF()
    private val previewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val previewTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = theme.popupText
        textSize = sp(28f)
    }
    private val previewExtraHeight = dp(24f)

    fun setTheme(newTheme: KeyboardTheme) {
        theme = newTheme
        textPaint.color = theme.keyText
        hintPaint.color = theme.keyHint
        previewPaint.color = theme.popupBackground
        previewTextPaint.color = theme.popupText
        invalidate()
    }

    fun setKeyboardMode(newMode: KeyboardMode) {
        if (mode == newMode) return
        mode = newMode
        rows = when (mode) {
            KeyboardMode.LETTERS -> KeyboardLayouts.letters()
            KeyboardMode.SYMBOLS_1 -> KeyboardLayouts.symbols1()
            KeyboardMode.SYMBOLS_2 -> KeyboardLayouts.symbols2()
        }
        rebuildLayout()
        invalidate()
        listener?.onModeChanged(mode)
    }

    fun getMode(): KeyboardMode = mode

    fun setShifted(value: Boolean, caps: Boolean) {
        shifted = value
        capsLocked = caps
        invalidate()
    }

    fun isShifted(): Boolean = shifted
    fun isCapsLocked(): Boolean = capsLocked

    fun setEnterLabel(label: String) {
        if (enterLabel != label) {
            enterLabel = label
            invalidate()
        }
    }

    fun setSpaceLabel(label: String) {
        if (spaceLabel != label) {
            spaceLabel = label
            invalidate()
        }
    }

    fun setKeyTypeface(typeface: Typeface) {
        keyTypeface = typeface
        textPaint.typeface = typeface
        previewTextPaint.typeface = typeface
        invalidate()
    }

    fun syncEditorInfo(info: EditorInfo?) {
        val opts = info?.imeOptions ?: 0
        setEnterLabel(KeyboardLayouts.enterLabel(opts))

        // Auto-capitalize at sentence start only if field requests it.
        val inputType = info?.inputType ?: 0
        val capsMode = info?.initialCapsMode ?: 0
        val wantsCap = capsMode != 0 && (inputType and android.text.InputType.TYPE_MASK_CLASS) == android.text.InputType.TYPE_CLASS_TEXT
        if (mode == KeyboardMode.LETTERS) {
            if (wantsCap && !shifted && !capsLocked) {
                shifted = true
                capsLocked = false
                listener?.onShiftChanged(shifted, capsLocked)
            } else if (!wantsCap && shifted && !capsLocked) {
                shifted = false
                listener?.onShiftChanged(shifted, capsLocked)
            }
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildLayout()
    }

    private fun rebuildLayout() {
        flatKeys.clear()
        keyRects.clear()
        keyRowIndex.clear()
        keyColIndex.clear()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val rowCount = rows.size
        val rowH = h / rowCount.toFloat()
        for (r in 0 until rowCount) {
            val top = r * rowH
            val bottom = top + rowH
            if (r < rowTops.size) {
                rowTops[r] = top
                rowBottoms[r] = bottom
            }
            val row = rows[r]
            val totalWeight = row.leftPaddingWeight + row.rightPaddingWeight + row.keys.sumOf { it.weight.toDouble() }.toFloat()
            val unit = w / totalWeight
            var x = row.leftPaddingWeight * unit
            for (c in row.keys.indices) {
                val key = row.keys[c]
                val kw = key.weight * unit
                val rect = RectF(x + keyHPad, top + keyVPad, x + kw - keyHPad, bottom - keyVPad)
                flatKeys.add(key)
                keyRects.add(rect)
                keyRowIndex.add(r)
                keyColIndex.add(c)
                x += kw
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(theme.keyboardBackground)
        val count = flatKeys.size
        for (i in 0 until count) {
            val key = flatKeys[i]
            val rect = keyRects[i]
            val pressed = (i == pressedIndex)

            keyPaint.color = when {
                key.action == KeyAction.ENTER -> theme.keyAccent
                pressed && key.isSpecial -> lighten(theme.keySpecialBackground)
                pressed -> lighten(theme.keyBackground)
                key.isSpecial -> theme.keySpecialBackground
                else -> theme.keyBackground
            }
            canvas.drawRoundRect(rect, keyRadiusPx, keyRadiusPx, keyPaint)

            val label = displayLabel(key)
            textPaint.textSize = if (key.isSpecial || key.action == KeyAction.SPACE) specialTextSize else labelTextSize
            textPaint.color = if (key.action == KeyAction.ENTER) theme.keyboardBackground else theme.keyText
            textPaint.typeface = keyTypeface

            // Shift indicator
            if (key.action == KeyAction.SHIFT) {
                val indicatorColor = when {
                    capsLocked -> theme.keyAccent
                    shifted -> theme.keyText
                    else -> theme.keyHint
                }
                textPaint.color = indicatorColor
            }

            val cx = rect.centerX()
            val textY = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(label, cx, textY, textPaint)

            // long-press hint
            val hint = key.longPressLabel
            if (hint != null && mode == KeyboardMode.LETTERS) {
                hintPaint.typeface = keyTypeface
                canvas.drawText(hint, rect.right - dp(8f), rect.top + dp(12f), hintPaint)
            }
        }

        // Preview popup
        if (previewIndex >= 0 && previewIndex < flatKeys.size) {
            val key = flatKeys[previewIndex]
            if (shouldShowPreview(key)) {
                val rect = keyRects[previewIndex]
                val pw = max(rect.width(), dp(56f))
                val ph = rect.height() + previewExtraHeight
                val px = rect.centerX() - pw / 2f
                val py = rect.top - ph - dp(6f)
                previewRect.set(px, max(dp(2f), py), px + pw, max(dp(2f), py) + ph)
                previewPaint.color = theme.popupBackground
                canvas.drawRoundRect(previewRect, keyRadiusPx, keyRadiusPx, previewPaint)
                previewTextPaint.typeface = keyTypeface
                val plabel = displayLabel(key)
                val pty = previewRect.centerY() - (previewTextPaint.descent() + previewTextPaint.ascent()) / 2f
                canvas.drawText(plabel, previewRect.centerX(), pty, previewTextPaint)
            }
        }
    }

    private fun shouldShowPreview(key: Key): Boolean {
        return when (key.action) {
            KeyAction.CHARACTER, KeyAction.COMMA, KeyAction.PERIOD -> true
            else -> false
        }
    }

    private fun displayLabel(key: Key): String {
        return when (key.action) {
            KeyAction.SPACE -> spaceLabel
            KeyAction.ENTER -> enterLabel
            KeyAction.SHIFT -> if (capsLocked) "⇪" else "⇧"
            KeyAction.CHARACTER -> {
                if (mode == KeyboardMode.LETTERS && (shifted || capsLocked)) key.label.uppercase() else key.label
            }
            else -> key.label
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedPointerId = event.getPointerId(0)
                handleDown(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // Ignore extra pointers for simplicity; single-touch keyboard.
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val idx = event.findPointerIndex(pressedPointerId)
                if (idx < 0) return true
                val x = event.getX(idx)
                val y = event.getY(idx)
                handleMove(x, y)
                return true
            }
            MotionEvent.ACTION_UP -> {
                val idx = event.findPointerIndex(pressedPointerId)
                if (idx < 0) {
                    handleUp(event.x, event.y)
                } else {
                    handleUp(event.getX(idx), event.getY(idx))
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelTouch()
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val ptrIdx = event.actionIndex
                if (event.getPointerId(ptrIdx) == pressedPointerId) {
                    handleUp(event.getX(ptrIdx), event.getY(ptrIdx))
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handleDown(x: Float, y: Float) {
        val idx = findKeyIndex(x, y)
        pressedIndex = idx
        previewIndex = idx
        longPressFired = false
        repeatFiring = false
        handler.removeCallbacks(longPressRunnable)
        handler.removeCallbacks(repeatRunnable)
        if (idx >= 0) {
            performHaptic()
            val key = flatKeys[idx]
            if (key.action == KeyAction.BACKSPACE) {
                // Immediate delete on down
                listener?.onBackspace()
                handler.postDelayed(longPressRunnable, LONG_PRESS_MS)
            } else if (key.action == KeyAction.COMMA) {
                handler.postDelayed(longPressRunnable, COMMA_LONG_PRESS_MS)
            } else if (key.action == KeyAction.CHARACTER || key.action == KeyAction.SWITCH_FONT) {
                handler.postDelayed(longPressRunnable, LONG_PRESS_MS)
            }
        }
        invalidate()
    }

    private fun handleMove(x: Float, y: Float) {
        val idx = findKeyIndex(x, y)
        if (idx != pressedIndex) {
            // Moved off key: cancel long-press/repeat but keep tracking (simple behavior: cancel)
            if (pressedIndex >= 0) {
                handler.removeCallbacks(longPressRunnable)
                repeatFiring = false
                handler.removeCallbacks(repeatRunnable)
            }
            pressedIndex = idx
            previewIndex = idx
            longPressFired = true // prevent commit on up if we slid off original key
            invalidate()
        }
    }

    private fun handleUp(x: Float, y: Float) {
        val idx = pressedIndex
        val wasLongPress = longPressFired
        val wasRepeating = repeatFiring
        handler.removeCallbacks(longPressRunnable)
        repeatFiring = false
        handler.removeCallbacks(repeatRunnable)
        pressedIndex = -1
        previewIndex = -1
        pressedPointerId = -1
        invalidate()

        if (idx < 0 || idx >= flatKeys.size) return
        if (wasLongPress || wasRepeating) {
            // Long press or repeat already handled.
            // For backspace, initial down already fired one delete; repeats handled separately.
            // Do nothing on up.
            if (flatKeys[idx].action == KeyAction.BACKSPACE) return
            return
        }
        val key = flatKeys[idx]
        commitKey(key)
    }

    private fun cancelTouch() {
        handler.removeCallbacks(longPressRunnable)
        repeatFiring = false
        handler.removeCallbacks(repeatRunnable)
        pressedIndex = -1
        previewIndex = -1
        pressedPointerId = -1
        longPressFired = false
        invalidate()
    }

    private fun commitKey(key: Key) {
        when (key.action) {
            KeyAction.CHARACTER -> {
                val out = if (mode == KeyboardMode.LETTERS && (shifted || capsLocked)) key.code.uppercase() else key.code
                listener?.onCharacter(out)
                if (shifted && !capsLocked && mode == KeyboardMode.LETTERS) {
                    shifted = false
                    listener?.onShiftChanged(shifted, capsLocked)
                }
            }
            KeyAction.BACKSPACE -> {
                // already handled on down; no-op here
            }
            KeyAction.SPACE -> {
                listener?.onSpace()
            }
            KeyAction.ENTER -> {
                listener?.onEnter()
            }
            KeyAction.SHIFT -> {
                handleShiftTap()
            }
            KeyAction.MODE_SYMBOLS -> {
                setKeyboardMode(KeyboardMode.SYMBOLS_1)
            }
            KeyAction.MODE_SYMBOLS_MORE -> {
                setKeyboardMode(KeyboardMode.SYMBOLS_2)
            }
            KeyAction.MODE_LETTERS -> {
                setKeyboardMode(KeyboardMode.LETTERS)
            }
            KeyAction.SWITCH_FONT -> {
                listener?.onSwitchFont()
            }
            KeyAction.COMMA -> {
                listener?.onCharacter(",")
            }
            KeyAction.PERIOD -> {
                listener?.onCharacter(".")
            }
        }
    }

    private fun handleShiftTap() {
        val now = SystemClock.uptimeMillis()
        if (capsLocked) {
            capsLocked = false
            shifted = false
        } else if (shifted && (now - lastShiftTapMs) <= DOUBLE_TAP_MS) {
            capsLocked = true
            shifted = true
        } else if (shifted) {
            shifted = false
            capsLocked = false
        } else {
            shifted = true
            capsLocked = false
        }
        lastShiftTapMs = now
        listener?.onShiftChanged(shifted, capsLocked)
        invalidate()
    }

    private fun findKeyIndex(x: Float, y: Float): Int {
        // Find row by y (linear scan over 4 rows)
        val count = flatKeys.size
        for (i in 0 until count) {
            if (keyRects[i].contains(x, y)) return i
        }
        // Fallback: nearest in same row band
        var row = -1
        for (r in 0 until rows.size) {
            if (y >= rowTops[r] && y < rowBottoms[r]) {
                row = r
                break
            }
        }
        if (row < 0) {
            row = when {
                y < rowTops[0] -> 0
                else -> rows.size - 1
            }
        }
        var best = -1
        var bestDist = Float.MAX_VALUE
        for (i in 0 until count) {
            if (keyRowIndex[i] != row) continue
            val rect = keyRects[i]
            val dx = if (x < rect.left) rect.left - x else if (x > rect.right) x - rect.right else 0f
            val dy = if (y < rect.top) rect.top - y else if (y > rect.bottom) y - rect.bottom else 0f
            val d = dx + dy
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    private fun performHaptic() {
        if (!hapticsEnabled) return
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun lighten(color: Int): Int {
        val a = android.graphics.Color.alpha(color)
        val r = min(255, (android.graphics.Color.red(color) * 1.25f).toInt())
        val g = min(255, (android.graphics.Color.green(color) * 1.25f).toInt())
        val b = min(255, (android.graphics.Color.blue(color) * 1.25f).toInt())
        return android.graphics.Color.argb(a, r, g, b)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun sp(value: Float): Float = value * resources.displayMetrics.scaledDensity

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(longPressRunnable)
        handler.removeCallbacks(repeatRunnable)
    }

    companion object {
        private const val LONG_PRESS_MS = 350L
        private const val COMMA_LONG_PRESS_MS = 1000L
        private const val REPEAT_INTERVAL_MS = 50L
        private const val DOUBLE_TAP_MS = 350L
    }
}
