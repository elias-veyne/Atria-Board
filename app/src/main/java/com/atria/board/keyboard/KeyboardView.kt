package com.atria.board.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.util.SparseIntArray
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
    private val flatKeys = ArrayList<Key>()
    private val rowTops = FloatArray(4)
    private val rowBottoms = FloatArray(4)

    private val keyRadiusPx = dp(7f)
    private val keyHPad = dp(3f)
    private val keyVPad = dp(4f)
    private val labelTextSize = sp(20f)
    private val specialTextSize = sp(15f)
    private val hintTextSize = sp(10f)

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = theme.keyText
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = theme.keyHint
        textSize = hintTextSize
        typeface = Typeface.DEFAULT
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.4f)
        color = theme.keyText
    }
    private val emojiHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = theme.keyHint
        textSize = sp(10f)
        typeface = Typeface.DEFAULT
    }

    // Multi-touch state (pointerId -> key index)
    private val activePointers = SparseIntArray()
    private val consumedPointers = HashMap<Int, Boolean>()
    private val longPressRunnables = HashMap<Int, Runnable>()
    private val repeatRunnables = HashMap<Int, Runnable>()
    private var primaryPointerId = -1

    private val handler = Handler(Looper.getMainLooper())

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
        iconPaint.color = theme.keyText
        emojiHintPaint.color = theme.keyHint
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
        invalidate()
    }

    fun syncEditorInfo(info: EditorInfo?) {
        val opts = info?.imeOptions ?: 0
        setEnterLabel(KeyboardLayouts.enterLabel(opts))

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
                capsLocked = false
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
            val pressed = isKeyPressed(i)

            keyPaint.color = when {
                key.action == KeyAction.ENTER -> theme.keyAccent
                pressed && key.isSpecial -> lighten(theme.keySpecialBackground)
                pressed -> lighten(theme.keyBackground)
                key.isSpecial -> theme.keySpecialBackground
                else -> theme.keyBackground
            }
            canvas.drawRoundRect(rect, keyRadiusPx, keyRadiusPx, keyPaint)

            val label = displayLabel(key)
            val useImportedFont = key.action == KeyAction.CHARACTER ||
                key.action == KeyAction.COMMA || key.action == KeyAction.PERIOD ||
                key.action == KeyAction.SPACE
            textPaint.typeface = if (useImportedFont) keyTypeface else Typeface.DEFAULT
            textPaint.textSize = if (key.isSpecial || key.action == KeyAction.SPACE) specialTextSize else labelTextSize
            textPaint.color = if (key.action == KeyAction.ENTER) theme.keyboardBackground else theme.keyText

            if (key.action == KeyAction.SHIFT) {
                textPaint.color = when {
                    capsLocked -> theme.keyAccent
                    shifted -> theme.keyText
                    else -> theme.keyHint
                }
            }
            if (key.action == KeyAction.SWITCH_FONT) {
                drawFontsGlobe(canvas, rect)
            } else {
                val drawn = if (key.action == KeyAction.SPACE) {
                    TextUtils.ellipsize(
                        label, textPaint, rect.width() - dp(16f), TextUtils.TruncateAt.END
                    ).toString()
                } else label
                val cx = rect.centerX()
                val textY = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
                canvas.drawText(drawn, cx, textY, textPaint)
            }

            // Long-press digit hints (top-right, Gboard style)
            val hint = key.longPressLabel
            if (hint != null && mode == KeyboardMode.LETTERS) {
                canvas.drawText(hint, rect.right - dp(9f), rect.top + dp(13f), hintPaint)
            }
            // Comma key hints that a 1-second hold opens emojis
            if (key.action == KeyAction.COMMA && mode == KeyboardMode.LETTERS) {
                emojiHintPaint.color = theme.keyHint
                canvas.drawText("☺", rect.right - dp(10f), rect.bottom - dp(6f), emojiHintPaint)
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

    /** Globe-style icon in the language-switch slot, signalling the font switcher. */
    private fun drawFontsGlobe(canvas: Canvas, rect: RectF) {
        val cx = rect.centerX()
        val cy = rect.centerY()
        val r = min(rect.width(), rect.height()) * 0.27f
        iconPaint.color = theme.keyText
        canvas.drawCircle(cx, cy, r, iconPaint)
        canvas.drawOval(cx - r * 0.45f, cy - r, cx + r * 0.45f, cy + r, iconPaint)
        canvas.drawLine(cx - r, cy, cx + r, cy, iconPaint)
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = sp(10f)
        textPaint.color = theme.keyAccent
        canvas.drawText("Aa", cx, cy + r + sp(11f), textPaint)
    }

    private fun shouldShowPreview(key: Key): Boolean = when (key.action) {
        KeyAction.CHARACTER, KeyAction.COMMA, KeyAction.PERIOD -> true
        else -> false
    }

    private fun displayLabel(key: Key): String = when (key.action) {
        KeyAction.SPACE -> spaceLabel
        KeyAction.ENTER -> enterLabel
        KeyAction.SHIFT -> if (capsLocked) "⇪" else "⇧"
        KeyAction.SWITCH_FONT -> ""
        KeyAction.CHARACTER -> {
            if (mode == KeyboardMode.LETTERS && (shifted || capsLocked)) key.label.uppercase() else key.label
        }
        else -> key.label
    }

    // --- Multi-touch handling ---

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                primaryPointerId = event.getPointerId(0)
                handlePointerDown(primaryPointerId, event.getX(0), event.getY(0))
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                handlePointerDown(id, event.getX(index), event.getY(index))
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val id = event.getPointerId(i)
                    if (activePointers.get(id, -1) >= 0) {
                        handlePointerMove(id, event.getX(i), event.getY(i))
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                handlePointerUp(id, event.getX(index), event.getY(index))
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                handlePointerUp(id, event.getX(index), event.getY(index))
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelAllPointers()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handlePointerDown(id: Int, x: Float, y: Float) {
        val idx = findKeyIndex(x, y)
        activePointers.put(id, idx)
        consumedPointers[id] = false
        cancelTimers(id)
        if (id == primaryPointerId) previewIndex = idx
        val key = flatKeys.getOrNull(idx) ?: run { invalidate(); return }
        performHaptic()
        when (key.action) {
            KeyAction.BACKSPACE -> {
                listener?.onBackspace()
                scheduleLongPress(id, LONG_PRESS_MS)
            }
            KeyAction.COMMA -> scheduleLongPress(id, COMMA_LONG_PRESS_MS)
            KeyAction.CHARACTER, KeyAction.SWITCH_FONT -> scheduleLongPress(id, LONG_PRESS_MS)
            else -> { /* no long press */ }
        }
        invalidate()
    }

    private fun handlePointerMove(id: Int, x: Float, y: Float) {
        val idx = findKeyIndex(x, y)
        val prev = activePointers.get(id, -1)
        if (idx != prev) {
            // Sliding to another key cancels long-press/repeat but still commits
            // the final key on release (no dropped keystrokes).
            cancelTimers(id)
            activePointers.put(id, idx)
            if (id == primaryPointerId) previewIndex = idx
            invalidate()
        }
    }

    private fun handlePointerUp(id: Int, x: Float, y: Float) {
        val idx = activePointers.get(id, -1)
        val consumed = consumedPointers[id] == true
        cancelTimers(id)
        activePointers.delete(id)
        consumedPointers.remove(id)
        if (id == primaryPointerId) {
            primaryPointerId = if (activePointers.size() > 0) activePointers.keyAt(0) else -1
            previewIndex = if (primaryPointerId >= 0) activePointers.get(primaryPointerId, -1) else -1
        }
        invalidate()
        if (idx >= 0 && !consumed) {
            flatKeys.getOrNull(idx)?.let { commitKey(it) }
        }
    }

    private fun cancelAllPointers() {
        for (i in 0 until activePointers.size()) cancelTimers(activePointers.keyAt(i))
        activePointers.clear()
        consumedPointers.clear()
        previewIndex = -1
        primaryPointerId = -1
        invalidate()
    }

    private fun scheduleLongPress(id: Int, delay: Long) {
        cancelTimers(id)
        val runnable = Runnable {
            val keyIndex = activePointers.get(id, -1)
            val key = flatKeys.getOrNull(keyIndex) ?: return@Runnable
            when (key.action) {
                KeyAction.BACKSPACE -> {
                    consumedPointers[id] = true
                    startRepeat(id)
                }
                KeyAction.COMMA -> {
                    consumedPointers[id] = true
                    performHaptic()
                    listener?.onCommaLongPress()
                }
                KeyAction.CHARACTER -> {
                    val lp = key.longPressCode
                    if (lp != null) {
                        consumedPointers[id] = true
                        performHaptic()
                        listener?.onCharacter(lp)
                        if (shifted && !capsLocked) {
                            shifted = false
                            listener?.onShiftChanged(shifted, capsLocked)
                            invalidate()
                        }
                    }
                }
                KeyAction.SWITCH_FONT -> {
                    consumedPointers[id] = true
                    performHaptic()
                    listener?.onOpenFontPicker()
                }
                else -> { /* no-op */ }
            }
        }
        longPressRunnables[id] = runnable
        handler.postDelayed(runnable, delay)
    }

    private fun startRepeat(id: Int) {
        val runnable = object : Runnable {
            override fun run() {
                val keyIndex = activePointers.get(id, -1)
                if (keyIndex < 0 || flatKeys.getOrNull(keyIndex)?.action != KeyAction.BACKSPACE) return
                listener?.onBackspace()
                handler.postDelayed(this, REPEAT_INTERVAL_MS)
            }
        }
        repeatRunnables[id] = runnable
        handler.postDelayed(runnable, REPEAT_INTERVAL_MS)
    }

    private fun cancelTimers(id: Int) {
        longPressRunnables.remove(id)?.let { handler.removeCallbacks(it) }
        repeatRunnables.remove(id)?.let { handler.removeCallbacks(it) }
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
            KeyAction.BACKSPACE -> { /* already handled on down */ }
            KeyAction.SPACE -> listener?.onSpace()
            KeyAction.ENTER -> listener?.onEnter()
            KeyAction.SHIFT -> handleShiftTap()
            KeyAction.MODE_SYMBOLS -> setKeyboardMode(KeyboardMode.SYMBOLS_1)
            KeyAction.MODE_SYMBOLS_MORE -> setKeyboardMode(KeyboardMode.SYMBOLS_2)
            KeyAction.MODE_LETTERS -> setKeyboardMode(KeyboardMode.LETTERS)
            KeyAction.SWITCH_FONT -> listener?.onSwitchFont()
            KeyAction.COMMA -> listener?.onCharacter(",")
            KeyAction.PERIOD -> listener?.onCharacter(".")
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

    private fun isKeyPressed(keyIndex: Int): Boolean {
        for (p in 0 until activePointers.size()) {
            if (activePointers.valueAt(p) == keyIndex) return true
        }
        return false
    }

    private fun findKeyIndex(x: Float, y: Float): Int {
        val count = flatKeys.size
        for (i in 0 until count) {
            if (keyRects[i].contains(x, y)) return i
        }
        var row = -1
        for (r in 0 until rows.size) {
            if (y >= rowTops[r] && y < rowBottoms[r]) {
                row = r
                break
            }
        }
        if (row < 0) row = if (y < rowTops[0]) 0 else rows.size - 1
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
        cancelAllPointers()
    }

    companion object {
        private const val LONG_PRESS_MS = 350L
        private const val COMMA_LONG_PRESS_MS = 1000L
        private const val REPEAT_INTERVAL_MS = 50L
        private const val DOUBLE_TAP_MS = 350L
    }
}
