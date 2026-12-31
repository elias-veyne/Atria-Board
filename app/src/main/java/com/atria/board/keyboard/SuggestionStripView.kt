package com.atria.board.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.atria.board.ime.PredictionDisplay
import com.atria.board.theme.KeyboardTheme
import com.atria.board.theme.ThemeRepository

class SuggestionStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr), PredictionDisplay {

    private val settingsButton: ImageButton
    private val stylesButton: TextView
    private val sendImageButton: ImageButton
    private val slotViews = ArrayList<TextView>()
    private val dividers = ArrayList<View>()
    private var pillView: TextView? = null
    private var chooserRow: HorizontalScrollView? = null
    private var pillActive = false
    private var theme: KeyboardTheme = ThemeRepository.current()
    private var activeStyle: UnicodeStyle = UnicodeStyle.NORMAL

    var onSettingsClick: (() -> Unit)? = null
    var onSlotClick: ((Int) -> Unit)? = null
    var onPillClick: (() -> Unit)? = null
    var onStyleSelected: ((UnicodeStyle) -> Unit)? = null
    var onSendAsImageClick: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.keyboardBackground)

        val mainRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(theme.keyboardBackground)
            val padH = dp(2)
            val padV = dp(2)
            setPadding(padH, padV, padH, padV)
            layoutParams = LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
        }
        addView(mainRow)

        val iconButton = { drawable: Int, desc: String ->
            ImageButton(context).apply {
                setImageResource(drawable)
                setBackgroundColor(Color.TRANSPARENT)
                contentDescription = desc
                setColorFilter(theme.suggestionText)
                layoutParams = LayoutParams(dp(36), dp(36))
            }
        }

        settingsButton = iconButton(android.R.drawable.ic_menu_manage, "Settings").apply {
            setOnClickListener { onSettingsClick?.invoke() }
        }
        mainRow.addView(settingsButton)

        stylesButton = TextView(context).apply {
            text = "Aa"
            setTextColor(theme.keyAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(2), dp(4), dp(2))
            layoutParams = LayoutParams(dp(42), dp(36))
            isClickable = true
            isFocusable = false
            setOnClickListener { toggleStyleChooser() }
        }
        mainRow.addView(stylesButton)

        mainRow.addView(dividerView())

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

        sendImageButton = iconButton(android.R.drawable.ic_menu_upload, "Send as image").apply {
            setOnClickListener { onSendAsImageClick?.invoke() }
        }
        mainRow.addView(sendImageButton)

        val chooser = HorizontalScrollView(context).apply {
            visibility = GONE
            setBackgroundColor(theme.keyboardBackground)
            layoutParams = LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40))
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

    private fun dividerView(): View = View(context).apply {
        setBackgroundColor(theme.dividerColor)
        layoutParams = LayoutParams(dp(1), dp(24))
    }.also { dividers.add(it) }

    private fun applyPillBackground() {
        val pill = pillView ?: return
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(theme.keyAccent)
        }
        pill.background = shape
        pill.setTextColor(theme.keyboardBackground)
    }

    fun setTheme(newTheme: KeyboardTheme) {
        theme = newTheme
        setBackgroundColor(theme.keyboardBackground)
        settingsButton.setColorFilter(theme.suggestionText)
        sendImageButton.setColorFilter(theme.suggestionText)
        stylesButton.setTextColor(
            if (activeStyle == UnicodeStyle.NORMAL) theme.keyAccent else theme.keyboardBackground
        )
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
        stylesButton.text = "${style.sample} ${style.label}"
        stylesButton.setTextColor(
            if (style == UnicodeStyle.NORMAL) theme.keyAccent else theme.keyboardBackground
        )
        stylesButton.background = if (style == UnicodeStyle.NORMAL) null else GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(theme.keyAccent)
        }
    }

    fun activeStyle(): UnicodeStyle = activeStyle

    private fun toggleStyleChooser() {
        val row = chooserRow ?: return
        row.visibility = if (row.visibility == VISIBLE) GONE else VISIBLE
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
