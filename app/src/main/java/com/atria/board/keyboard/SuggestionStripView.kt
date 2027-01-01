package com.atria.board.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.atria.board.ime.PredictionDisplay
import com.atria.board.theme.KeyboardTheme
import com.atria.board.theme.ThemeRepository

/** Gboard-style suggestion strip: grid menu · three suggestions · media button. */
class SuggestionStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr), PredictionDisplay {

    private val gridButton: ImageButton
    private val mediaButton: ImageButton
    private val slotViews = ArrayList<TextView>()
    private val dividers = ArrayList<View>()
    private var pillView: TextView? = null
    private var chooserRow: HorizontalScrollView? = null
    private var toolbarRow: LinearLayout? = null
    private var pillActive = false
    private var theme: KeyboardTheme = ThemeRepository.current()
    private var activeStyle: UnicodeStyle = UnicodeStyle.NORMAL

    var onMenuClick: (() -> Unit)? = null
    var onMediaClick: (() -> Unit)? = null
    var onSlotClick: ((Int) -> Unit)? = null
    var onPillClick: (() -> Unit)? = null
    var onStyleSelected: ((UnicodeStyle) -> Unit)? = null
    var onSendAsImageClick: (() -> Unit)? = null
    var onOpenEmojiClick: (() -> Unit)? = null
    var onOpenAltClick: (() -> Unit)? = null
    var onOpenFontPickerClick: (() -> Unit)? = null
    var onOpenSettingsClick: (() -> Unit)? = null
    var onToggleStylesClick: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.keyboardBackground)

        toolbarRow = buildToolbar()
        addView(toolbarRow)

        val mainRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(theme.keyboardBackground)
            setPadding(dp(2), dp(2), dp(2), dp(2))
            layoutParams = LayoutParams(MATCH_PARENT, dp(46))
        }
        addView(mainRow)

        fun iconButton(drawable: Int, desc: String): ImageButton = ImageButton(context).apply {
            setImageResource(drawable)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = desc
            setColorFilter(theme.suggestionText)
            layoutParams = LayoutParams(dp(40), dp(40))
        }

        // Four-dot grid menu icon (drawn as a custom view to match Gboard).
        gridButton = ImageButton(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Keyboard menu"
            setImageDrawable(GridIconDrawable(theme.suggestionText))
            layoutParams = LayoutParams(dp(40), dp(40))
            setOnClickListener { onMenuClick?.invoke() }
        }
        mainRow.addView(gridButton)

        // Three always-visible prediction slots with thin dividers.
        for (i in 0 until 3) {
            val tv = TextView(context).apply {
                text = ""
                setTextColor(theme.suggestionText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
                isClickable = true
                isFocusable = false
                setOnClickListener { onSlotClick?.invoke(i) }
            }
            slotViews.add(tv)
            mainRow.addView(tv)
            if (i < 2) mainRow.addView(dividerView())
        }

        val pill = TextView(context).apply {
            visibility = GONE
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(theme.keyboardBackground)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(16), dp(4), dp(16), dp(4))
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 3f).apply {
                setMargins(dp(8), dp(2), dp(8), dp(2))
            }
            isClickable = true
            isFocusable = false
            setOnClickListener { onPillClick?.invoke() }
        }
        pillView = pill
        mainRow.addView(pill)
        applyPillBackground()

        // Right-hand media button replaces the mic (voice typing is intentionally absent).
        mediaButton = iconButton(android.R.drawable.ic_menu_gallery, "GIFs & stickers").apply {
            setOnClickListener { onMediaClick?.invoke() }
        }
        mainRow.addView(mediaButton)

        val chooser = HorizontalScrollView(context).apply {
            visibility = GONE
            setBackgroundColor(theme.keyboardBackground)
            layoutParams = LayoutParams(MATCH_PARENT, dp(44))
        }
        val chooserInner = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), 0)
        }
        for (style in UnicodeStyle.entries) {
            val btn = TextView(context).apply {
                text = "${style.sample} ${style.label}"
                setTextColor(theme.suggestionText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                isClickable = true
                isFocusable = false
                setOnClickListener {
                    setActiveStyle(style)
                    onStyleSelected?.invoke(style)
                    hideStyleChooser()
                }
            }
            chooserInner.addView(btn)
        }
        chooser.addView(chooserInner)
        chooserRow = chooser
        addView(chooser)
    }

    private fun buildToolbar(): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = GONE
            setBackgroundColor(theme.keyboardBackground)
            layoutParams = LayoutParams(MATCH_PARENT, dp(44))
        }
        fun add(label: String, click: () -> Unit) {
            row.addView(TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(theme.suggestionText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                layoutParams = LayoutParams(0, MATCH_PARENT, 1f)
                isClickable = true
                setOnClickListener { click() }
            })
        }
        add("😊 Emoji") { onOpenEmojiClick?.invoke() }
        add("ALT") { onOpenAltClick?.invoke() }
        add("GIF") { onMediaClick?.invoke() }
        add("Aa") { onToggleStylesClick?.invoke() }
        add("Fonts") { onOpenFontPickerClick?.invoke() }
        add("Image") { onSendAsImageClick?.invoke() }
        add("⚙") { onOpenSettingsClick?.invoke() }
        return row
    }

    private fun dividerView(): View = View(context).apply {
        setBackgroundColor(theme.dividerColor)
        layoutParams = LayoutParams(dp(1), dp(24))
    }.also { dividers.add(it) }

    private fun applyPillBackground() {
        val pill = pillView ?: return
        pill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(theme.keyAccent)
        }
        pill.setTextColor(theme.keyboardBackground)
    }

    fun setTheme(newTheme: KeyboardTheme) {
        theme = newTheme
        setBackgroundColor(theme.keyboardBackground)
        gridButton.setImageDrawable(GridIconDrawable(theme.suggestionText))
        mediaButton.setColorFilter(theme.suggestionText)
        for (tv in slotViews) tv.setTextColor(theme.suggestionText)
        for (d in dividers) d.setBackgroundColor(theme.dividerColor)
        applyPillBackground()
    }

    fun setTypeface(typeface: Typeface) {
        for (tv in slotViews) tv.typeface = typeface
        pillView?.typeface = typeface
    }

    fun setActiveStyle(style: UnicodeStyle) {
        activeStyle = style
    }

    fun activeStyle(): UnicodeStyle = activeStyle

    fun toggleToolbar() {
        toolbarRow?.visibility = if (toolbarRow?.visibility == VISIBLE) GONE else VISIBLE
        hideStyleChooser()
    }

    fun hideToolbar() {
        toolbarRow?.visibility = GONE
    }

    fun toggleStyleChooser() {
        val row = chooserRow ?: return
        row.visibility = if (row.visibility == VISIBLE) GONE else VISIBLE
        hideToolbar()
    }

    fun hideStyleChooser() {
        chooserRow?.visibility = GONE
    }

    fun isStyleChooserVisible(): Boolean = chooserRow?.visibility == VISIBLE

    override fun setSuggestions(suggestions: List<String>) {
        pillActive = false
        pillView?.visibility = GONE
        for (tv in slotViews) {
            tv.visibility = VISIBLE
            (tv.layoutParams as LayoutParams).weight = 1f
        }
        for (d in dividers) d.visibility = VISIBLE
        for (i in slotViews.indices) {
            slotViews[i].text = suggestions.getOrNull(i) ?: ""
        }
    }

    override fun setReplacementPill(correction: String) {
        val pill = pillView ?: return
        pillActive = true
        pill.text = correction
        pill.visibility = VISIBLE
        for (tv in slotViews) {
            tv.visibility = GONE
            tv.text = ""
        }
        for (d in dividers) d.visibility = GONE
    }

    override fun clearReplacementPill() {
        if (pillActive) {
            pillActive = false
            pillView?.visibility = GONE
            for (tv in slotViews) tv.visibility = VISIBLE
            for (d in dividers) d.visibility = VISIBLE
        }
    }

    override fun isPillActive(): Boolean = pillActive

    override fun pillText(): String = pillView?.text?.toString() ?: ""

    private class GridIconDrawable(color: Int) : android.graphics.drawable.Drawable() {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = android.graphics.Paint.Style.FILL
        }
        override fun draw(canvas: android.graphics.Canvas) {
            val b = bounds
            val size = minOf(b.width(), b.height()) * 0.14f
            val cx = b.centerX()
            val cy = b.centerY()
            val gap = size * 2.1f
            for (dx in -1..1) {
                for (dy in -1..1) {
                    val x = cx + dx * gap
                    val y = cy + dy * gap
                    canvas.drawRoundRect(x - size / 2, y - size / 2, x + size / 2, y + size / 2, size * 0.3f, size * 0.3f, paint)
                }
            }
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
