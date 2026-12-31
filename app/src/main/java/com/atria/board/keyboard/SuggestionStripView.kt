package com.atria.board.keyboard

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.atria.board.R
import com.atria.board.theme.KeyboardTheme
import com.atria.board.theme.ThemeRepository

class SuggestionStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val settingsButton: ImageButton
    private val slotViews = ArrayList<TextView>()
    private lateinit var pillView: TextView
    private var pillActive = false
    private var theme: KeyboardTheme = ThemeRepository.current()

    var onSettingsClick: (() -> Unit)? = null
    var onSlotClick: ((Int) -> Unit)? = null
    var onPillClick: (() -> Unit)? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(theme.keyboardBackground)
        val padH = dp(4)
        val padV = dp(2)
        setPadding(padH, padV, padH, padV)

        settingsButton = ImageButton(context).apply {
            setImageResource(android.R.drawable.ic_menu_manage)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            contentDescription = "Settings"
            setColorFilter(theme.keyHint)
            layoutParams = LayoutParams(dp(40), dp(36))
            setOnClickListener { onSettingsClick?.invoke() }
        }
        addView(settingsButton)

        // Three prediction slots (no mic icon, as per spec)
        for (i in 0 until 3) {
            val tv = TextView(context).apply {
                text = ""
                setTextColor(theme.suggestionText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
                isClickable = true
                isFocusable = false
                setOnClickListener { onSlotClick?.invoke(i) }
            }
            slotViews.add(tv)
            addView(tv)
        }

        pillView = TextView(context).apply {
            visibility = GONE
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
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
        addView(pillView)
        applyPillBackground()
    }

    private fun applyPillBackground() {
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(theme.keyAccent)
        }
        pillView.background = shape
        pillView.setTextColor(theme.keyboardBackground)
    }

    fun setTheme(newTheme: KeyboardTheme) {
        theme = newTheme
        setBackgroundColor(theme.keyboardBackground)
        settingsButton.setColorFilter(theme.keyHint)
        for (tv in slotViews) tv.setTextColor(theme.suggestionText)
        applyPillBackground()
    }

    fun setTypeface(typeface: Typeface) {
        for (tv in slotViews) tv.typeface = typeface
        pillView.typeface = typeface
    }

    fun setSuggestions(suggestions: List<String>) {
        pillActive = false
        pillView.visibility = GONE
        for (tv in slotViews) {
            tv.visibility = VISIBLE
            (tv.layoutParams as LayoutParams).weight = 1f
        }
        for (i in slotViews.indices) {
            slotViews[i].text = suggestions.getOrNull(i) ?: ""
        }
    }

    fun setReplacementPill(correction: String) {
        pillActive = true
        pillView.text = correction
        pillView.visibility = VISIBLE
        for (tv in slotViews) {
            tv.visibility = GONE
            tv.text = ""
        }
    }

    fun clearReplacementPill() {
        if (pillActive) {
            pillActive = false
            pillView.visibility = GONE
            for (tv in slotViews) tv.visibility = VISIBLE
        }
    }

    fun isPillActive(): Boolean = pillActive

    fun getPillText(): String = pillView.text?.toString() ?: ""

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
