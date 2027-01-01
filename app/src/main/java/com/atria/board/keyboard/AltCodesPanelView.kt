package com.atria.board.keyboard

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView
import com.atria.board.theme.ThemeRepository

/** Browse/search the bundled ALT-code symbol dictionary. */
class AltCodesPanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var onSymbol: ((String) -> Unit)? = null
    var onClose: (() -> Unit)? = null
    var onSwitchToEmoji: (() -> Unit)? = null
    var onBackspace: (() -> Unit)? = null

    private val theme = ThemeRepository.current()
    private val dict = AltCodeDictionary.get(context)
    private var shown: List<Pair<String, String>> = dict.entries
    private lateinit var adapter: ArrayAdapter<Pair<String, String>>

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.keyboardBackground)

        val search = EditText(context).apply {
            hint = "Search ALT code or symbol (e.g. 3, heart, §)"
            setTextColor(theme.keyText)
            setHintTextColor(theme.keyHint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            isSingleLine = true
            layoutParams = LayoutParams(MATCH_PARENT, dp(44))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    shown = dict.search(s?.toString().orEmpty())
                    adapter.clear()
                    adapter.addAll(shown)
                    adapter.notifyDataSetChanged()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        addView(search)
        addView(View(context).apply {
            setBackgroundColor(theme.dividerColor)
            layoutParams = LayoutParams(MATCH_PARENT, dp(1))
        })

        adapter = object : ArrayAdapter<Pair<String, String>>(context, 0, shown) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = (convertView as? TextView) ?: TextView(context).apply {
                    gravity = Gravity.CENTER
                    setTextColor(theme.keyText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    setLineSpacing(dp(2).toFloat(), 1f)
                }
                val (code, symbol) = getItem(position) ?: ("" to "")
                val display = if (symbol == " ") "(space)" else symbol
                tv.text = "$display\n$code"
                return tv
            }
        }

        addView(GridView(context).apply {
            numColumns = 6
            horizontalSpacing = dp(2)
            verticalSpacing = dp(4)
            this.adapter = this@AltCodesPanelView.adapter
            setBackgroundColor(theme.keyboardBackground)
            layoutParams = LayoutParams(MATCH_PARENT, 0, 1f)
            isVerticalScrollBarEnabled = false
            setOnItemClickListener { _, _, position, _ ->
                val (_, symbol) = shown.getOrNull(position) ?: return@setOnItemClickListener
                onSymbol?.invoke(symbol)
            }
        })

        addView(LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(theme.keyboardBackground)
            layoutParams = LayoutParams(MATCH_PARENT, dp(46))
            fun btn(label: String, click: () -> Unit) {
                addView(TextView(context).apply {
                    text = label
                    gravity = Gravity.CENTER
                    setTextColor(theme.suggestionText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    layoutParams = LayoutParams(0, MATCH_PARENT, 1f)
                    isClickable = true
                    setOnClickListener { click() }
                })
            }
            btn("😊 Emoji") { onSwitchToEmoji?.invoke() }
            btn("⌫") { onBackspace?.invoke() }
            btn("ABC") { onClose?.invoke() }
        })
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
