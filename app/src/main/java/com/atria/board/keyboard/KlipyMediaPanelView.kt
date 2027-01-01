package com.atria.board.keyboard

import android.content.Context
import android.os.Handler
import android.os.Looper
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.atria.board.klipy.KlipyImageLoader
import com.atria.board.klipy.KlipyItem
import com.atria.board.klipy.KlipyKind
import com.atria.board.klipy.KlipyRepository
import com.atria.board.settings.KlipySettings
import com.atria.board.theme.ThemeRepository

/** KLIPY GIF & sticker browser. Requires an opt-in API key in Settings. */
class KlipyMediaPanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var onItem: ((KlipyItem) -> Unit)? = null
    var onClose: (() -> Unit)? = null
    var onSwitchToEmoji: (() -> Unit)? = null
    var onSwitchToAltRequested: (() -> Unit)? = null
    var onBackspace: (() -> Unit)? = null

    private val theme = ThemeRepository.current()
    private val handler = Handler(Looper.getMainLooper())
    private var kind = KlipyKind.GIFS
    private var items: List<KlipyItem> = emptyList()
    private val tabButtons = mutableListOf<TextView>()
    private val status: TextView
    private val adapter: ArrayAdapter<KlipyItem>
    private var searchRunnable: Runnable? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.keyboardBackground)

        val tabs = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setBackgroundColor(theme.keyboardBackground)
            layoutParams = LayoutParams(MATCH_PARENT, dp(40))
        }
        listOf("🔥 GIFs", "✨ Stickers").forEachIndexed { index, label ->
            val btn = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(theme.suggestionText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                layoutParams = LayoutParams(0, MATCH_PARENT, 1f)
                isClickable = true
                setOnClickListener { setKind(if (index == 0) KlipyKind.GIFS else KlipyKind.STICKERS) }
            }
            tabButtons.add(btn)
            tabs.addView(btn)
        }
        addView(tabs)

        addView(EditText(context).apply {
            hint = "Search GIFs & stickers (KLIPY)"
            setTextColor(theme.keyText)
            setHintTextColor(theme.keyHint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            isSingleLine = true
            layoutParams = LayoutParams(MATCH_PARENT, dp(44))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchRunnable?.let { handler.removeCallbacks(it) }
                    val q = s?.toString().orEmpty().trim()
                    val r = Runnable { load(q) }
                    searchRunnable = r
                    handler.postDelayed(r, 400)
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        })

        status = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextColor(theme.keyHint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = LayoutParams(MATCH_PARENT, dp(28))
        }
        addView(status)

        adapter = object : ArrayAdapter<KlipyItem>(context, 0, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val cell = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
                    orientation = VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(3), dp(3), dp(3), dp(3))
                    addView(ImageView(context).apply {
                        layoutParams = LayoutParams(MATCH_PARENT, dp(92))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    })
                    addView(TextView(context).apply {
                        gravity = Gravity.CENTER
                        setTextColor(theme.keyHint)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        layoutParams = LayoutParams(MATCH_PARENT, dp(18))
                    })
                }
                val item = getItem(position)
                val img = cell.getChildAt(0) as ImageView
                val label = cell.getChildAt(1) as TextView
                if (item == null) {
                    img.setImageDrawable(null)
                    label.text = ""
                } else {
                    img.contentDescription = item.title
                    KlipyImageLoader.load(item.thumbUrl, img)
                    label.text = item.title.ifBlank { item.id }
                }
                return cell
            }
        }

        addView(GridView(context).apply {
            numColumns = 4
            horizontalSpacing = dp(2)
            verticalSpacing = dp(4)
            this.adapter = this@KlipyMediaPanelView.adapter
            setBackgroundColor(theme.keyboardBackground)
            layoutParams = LayoutParams(MATCH_PARENT, 0, 1f)
            isVerticalScrollBarEnabled = false
            setOnItemClickListener { _, _, position, _ ->
                items.getOrNull(position)?.let { onItem?.invoke(it) }
            }
        })

        addView(LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(theme.keyboardBackground)
            layoutParams = LayoutParams(MATCH_PARENT, dp(46))
            fun btn(label: String, weight: Float, click: () -> Unit) {
                addView(TextView(context).apply {
                    text = label
                    gravity = Gravity.CENTER
                    setTextColor(theme.suggestionText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    layoutParams = LayoutParams(0, MATCH_PARENT, weight)
                    isClickable = true
                    setOnClickListener { click() }
                })
            }
            btn("😊 Emoji", 1f) { onSwitchToEmoji?.invoke() }
            btn("ALT", 0.7f) { onSwitchToAltRequested?.invoke() }
            btn("⌫", 0.7f) { onBackspace?.invoke() }
            btn("ABC", 0.9f) { onClose?.invoke() }
            addView(TextView(context).apply {
                text = "Powered by KLIPY"
                gravity = Gravity.CENTER
                setTextColor(theme.keyHint)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                layoutParams = LayoutParams(0, MATCH_PARENT, 1.2f)
            })
        })
        setKind(KlipyKind.GIFS)
    }

    fun refresh() = load("")

    fun load(query: String) {
        if (!KlipySettings.hasKey(context)) {
            status.text = "Add a KLIPY API key in Atria Board settings to use GIFs & stickers"
            setItems(emptyList())
            return
        }
        status.text = "Loading…"
        KlipyRepository.fetch(context, kind, query.ifBlank { null }, 1) { result, error ->
            if (error != null) {
                status.text = error
                setItems(emptyList())
            } else {
                status.text = if (result.isEmpty()) "No results" else ""
                setItems(result)
            }
        }
    }

    private fun setKind(newKind: KlipyKind) {
        kind = newKind
        tabButtons.forEachIndexed { i, btn ->
            btn.setTextColor(if ((i == 0) == (kind == KlipyKind.GIFS)) theme.keyAccent else theme.suggestionText)
        }
        load("")
    }

    private fun setItems(newItems: List<KlipyItem>) {
        items = newItems
        adapter.clear()
        adapter.addAll(newItems)
        adapter.notifyDataSetChanged()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
