package com.atria.board.keyboard

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.ArrayAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.atria.board.theme.ThemeRepository
import java.io.File

/** Built-in emoji panel (offline, system emoji font, no network). */
class EmojiPanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var onEmoji: ((String) -> Unit)? = null
    var onBackspace: (() -> Unit)? = null
    var onSwitchToAlt: (() -> Unit)? = null
    var onClose: (() -> Unit)? = null

    private val theme = ThemeRepository.current()
    private val recentFile = File(context.filesDir, "recent_emoji.txt")
    private val recents = mutableListOf<String>()
    private var activeCategory = 0
    private val categories = mutableListOf<Pair<String, List<String>>>()
    private val grid: GridView
    private val adapter: ArrayAdapter<String>
    private val categoryButtons = mutableListOf<TextView>()

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.keyboardBackground)
        loadRecents()

        categories.add("🕘 Recent" to recents)
        categories.addAll(EMOJI_CATEGORIES)

        val tabs = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(theme.keyboardBackground)
            layoutParams = LayoutParams(MATCH_PARENT, dp(42))
        }
        val tabsRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        categories.forEachIndexed { index, (label, _) ->
            val btn = TextView(context).apply {
                text = label
                setTextColor(theme.suggestionText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                isClickable = true
                setOnClickListener { selectCategory(index) }
            }
            categoryButtons.add(btn)
            tabsRow.addView(btn)
        }
        tabs.addView(tabsRow)
        addView(tabs)
        addView(View(context).apply {
            setBackgroundColor(theme.dividerColor)
            layoutParams = LayoutParams(MATCH_PARENT, dp(1))
        })

        adapter = object : ArrayAdapter<String>(context, 0, categories[0].second) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = (convertView as? TextView) ?: TextView(context).apply {
                    gravity = Gravity.CENTER
                    typeface = Typeface.DEFAULT // system emoji font, never the imported UI font
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                    setTextColor(theme.keyText)
                }
                tv.text = getItem(position)
                return tv
            }
        }
        grid = GridView(context).apply {
            numColumns = 8
            horizontalSpacing = dp(2)
            verticalSpacing = dp(6)
            adapter = this@EmojiPanelView.adapter
            setBackgroundColor(theme.keyboardBackground)
            layoutParams = LayoutParams(MATCH_PARENT, 0, 1f)
            setPadding(dp(6), dp(8), dp(6), dp(8))
            isVerticalScrollBarEnabled = false
            setOnItemClickListener { _, _, position, _ ->
                val emoji = this@EmojiPanelView.adapter.getItem(position) ?: return@setOnItemClickListener
                remember(emoji)
                onEmoji?.invoke(emoji)
            }
        }
        addView(grid)
        addView(footer())
        selectCategory(0)
    }

    private fun footer(): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(theme.keyboardBackground)
            layoutParams = LayoutParams(MATCH_PARENT, dp(46))
        }
        fun button(label: String, weight: Float, click: () -> Unit) {
            row.addView(TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(theme.suggestionText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                layoutParams = LayoutParams(0, MATCH_PARENT, weight)
                isClickable = true
                setOnClickListener { click() }
            })
        }
        button("ALT codes", 1f) { onSwitchToAlt?.invoke() }
        button("⌫", 1f) { onBackspace?.invoke() }
        button("ABC", 1f) { onClose?.invoke() }
        return row
    }

    private fun selectCategory(index: Int) {
        activeCategory = index
        if (index == 0) {
            categories[0] = "🕘 Recent" to recents.toList()
        }
        adapter.clear()
        adapter.addAll(categories[index].second)
        adapter.notifyDataSetChanged()
        categoryButtons.forEachIndexed { i, btn ->
            btn.setTextColor(if (i == activeCategory) theme.keyAccent else theme.suggestionText)
        }
    }

    fun refreshRecents() {
        loadRecents()
        selectCategory(activeCategory)
    }

    private fun remember(emoji: String) {
        recents.remove(emoji)
        recents.add(0, emoji)
        while (recents.size > 40) recents.removeAt(recents.size - 1)
        try { recentFile.writeText(recents.joinToString("\n")) } catch (_: Exception) { }
    }

    private fun loadRecents() {
        recents.clear()
        try {
            if (recentFile.isFile) {
                recentFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }
                    .take(40).let { recents.addAll(it) }
            }
        } catch (_: Exception) { }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        private val EMOJI_CATEGORIES: List<Pair<String, List<String>>> = listOf(
            "😊 Smileys" to listOf(
                "😀","😃","😄","😁","😆","😅","🤣","😂","🙂","🙃","😉","😊","😇","🥰","😍","🤩",
                "😘","😗","😚","😙","😋","😛","😜","🤪","😝","🤗","🤭","🤫","🤔","🤐","🤨","😐",
                "😑","😶","😏","😒","🙄","😬","🤥","😌","😔","😪","🤤","😴","😷","🤒","🤕","🤢",
                "🤮","🤧","🥵","🥶","😎","🤓","🧐","😕","😟","🙁","😮","😯","😲","😳","🥺","😦",
                "😧","😨","😰","😥","😢","😭","😱","😖","😣","😞","😓","😩","😫","🥱","😤","😡",
                "😠","🤬","😈","👿","💀","☠️","💩","🤡","👻","👽","🤖","🎃","😺","😸","😹","😻"
            ),
            "👋 People" to listOf(
                "👋","🤚","🖐️","✋","🖖","👌","🤌","🤏","✌️","🤞","🤟","🤘","🤙","👈","👉","👆",
                "👇","☝️","👍","👎","✊","👊","🤛","🤜","👏","🙌","👐","🤲","🤝","🙏","✍️","💪",
                "🦾","🦵","👀","👁️","🧠","🗣️","👤","👥","🫂","👶","🧒","👦","👧","🧑","👨","👩",
                "🧓","👴","👵","🙍","🙎","🙅","🙆","💁","🙋","🧏","🙇","🤦","🤷","👨‍💻","👩‍💻","🦸","🦹","🧙","🧚"
            ),
            "🐱 Nature" to listOf(
                "🐶","🐱","🐭","🐹","🐰","🦊","🐻","🐼","🐨","🐯","🦁","🐮","🐷","🐸","🐵","🙈",
                "🙉","🙊","🐔","🐧","🐦","🐤","🦆","🦅","🦉","🦇","🐺","🐗","🐴","🦄","🐝","🐛",
                "🦋","🐌","🐞","🐜","🕷️","🐢","🐍","🦎","🦖","🦕","🐙","🦑","🦐","🦞","🐠","🐟",
                "🐬","🐳","🐋","🦈","🐊","🐅","🐆","🦓","🦍","🐘","🦏","🐪","🐫","🌵","🌲","🌳",
                "🌴","🌱","🌿","☘️","🍀","🍁","🍂","🌸","💐","🌹","🌺","🌻","🌼","🌷","🌾","🌙"
            ),
            "🍎 Food" to listOf(
                "🍎","🍐","🍊","🍋","🍌","🍉","🍇","🍓","🫐","🍈","🍒","🍑","🥭","🍍","🥥","🥝",
                "🍅","🍆","🥑","🥦","🥬","🥒","🌽","🥕","🧄","🧅","🥔","🍠","🥐","🥯","🍞","🥖",
                "🧀","🥚","🍳","🥞","🧇","🥓","🥩","🍗","🍖","🌭","🍔","🍟","🍕","🥪","🥙","🌮",
                "🌯","🥗","🍝","🍜","🍲","🍛","🍣","🍱","🥟","🍤","🍙","🍚","🍘","🍥","🍦","🍨",
                "🍩","🍪","🎂","🍰","🧁","🍫","🍬","🍭","🍿","☕","🍵","🧃","🥤","🍺","🍻","🥂"
            ),
            "⚽ Activities" to listOf(
                "⚽","🏀","🏈","⚾","🥎","🎾","🏐","🏉","🥏","🎱","🏓","🏸","🥅","🏒","🏑","🥍",
                "🏏","🥊","🥋","⛳","⛸️","🎣","🤿","🎽","🎿","🛷","🥌","🎯","🎮","🕹️","🎲","🧩",
                "♟️","🎭","🎨","🎬","🎤","🎧","🎼","🎹","🥁","🎷","🎺","🎸","🎻","🪕","🎪","🤹",
                "🎢","🎡","🎠","🏆","🥇","🥈","🥉","🏅","🎖️","🎉","🎊","🎈","🎁","🎗️","🎫","🏵️"
            ),
            "✈️ Travel" to listOf(
                "🚗","🚕","🚙","🚌","🚎","🏎️","🚓","🚑","🚒","🚐","🛻","🚚","🚛","🚜","🏍️","🛵",
                "🚲","🛴","🛹","🛺","🚔","🚍","🚘","🚖","🚡","🚠","🚟","🚃","🚋","🚞","🚝","🚄",
                "🚅","🚈","🚂","🚆","🚇","🚊","🚉","✈️","🛫","🛬","🛩️","💺","🚁","🚤","🛥️","🛳️",
                "⛵","🚢","⚓","🗺️","🧭","🏔️","⛰️","🌋","🗻","🏕️","🏖️","🏜️","🏝️","🏞️","🗼","🗽"
            ),
            "💡 Objects" to listOf(
                "💡","🔦","🕯️","🪔","📱","💻","⌨️","🖥️","🖨️","🖱️","💽","💾","💿","📀","📷","📸",
                "📹","🎥","📞","☎️","📟","📠","📺","📻","⏱️","⏲️","⏰","🕰️","⌛","⏳","🔋","🔌",
                "🧲","🔧","🔨","🛠️","⚙️","🧰","🪛","🔩","🔗","📎","✂️","🖊️","🖋️","✒️","🖌️","🖍️",
                "📝","📒","📕","📗","📘","📙","📚","📖","🔖","🔍","🔎","🔑","🗝️","🔒","🔓","💰"
            ),
            "❤️ Symbols" to listOf(
                "❤️","🧡","💛","💚","💙","💜","🖤","🤍","🤎","💔","❣️","💕","💞","💓","💗","💖",
                "💘","💝","💟","☮️","✝️","☪️","🕉️","☸️","✡️","🔯","🕎","☯️","☦️","🛐","⛎","♈",
                "♉","♊","♋","♌","♍","♎","♏","♐","♑","♒","♓","🆔","⚡","☄️","🔥","💥",
                "❄️","☃️","⛄","☂️","☔","🌈","☀️","🌤️","⛅","🌥️","🌦️","🌧️","⛈️","🌩️","⭐","🌟",
                "✨","⚡","✅","❌","❎","➕","➖","➗","❓","❗","💯","🔴","🟠","🟡","🟢","🔵"
            )
        )
    }
}
