package com.atria.board.keyboard

import android.view.inputmethod.EditorInfo

enum class KeyAction {
    CHARACTER,
    BACKSPACE,
    SHIFT,
    ENTER,
    SPACE,
    MODE_SYMBOLS,
    MODE_LETTERS,
    MODE_SYMBOLS_MORE,
    SWITCH_FONT,
    COMMA,
    PERIOD
}

enum class KeyboardMode {
    LETTERS,
    SYMBOLS_1,
    SYMBOLS_2
}

data class Key(
    val code: String,
    val label: String = code,
    val action: KeyAction = KeyAction.CHARACTER,
    val weight: Float = 1f,
    val longPressCode: String? = null,
    val longPressLabel: String? = null,
    val isSpecial: Boolean = false,
    val isAccent: Boolean = false
)

data class KeyRow(val keys: List<Key>, val leftPaddingWeight: Float = 0f, val rightPaddingWeight: Float = 0f)

object KeyboardLayouts {

    private fun charKey(c: String, longPress: String? = null, weight: Float = 1f): Key =
        Key(code = c, label = c, action = KeyAction.CHARACTER, weight = weight, longPressCode = longPress, longPressLabel = longPress)

    private fun special(label: String, action: KeyAction, weight: Float = 1f, isAccent: Boolean = false): Key =
        Key(code = "", label = label, action = action, weight = weight, isSpecial = true, isAccent = isAccent)

    fun letters(): List<KeyRow> {
        val row1 = KeyRow(
            listOf(
                charKey("q", "1"), charKey("w", "2"), charKey("e", "3"), charKey("r", "4"), charKey("t", "5"),
                charKey("y", "6"), charKey("u", "7"), charKey("i", "8"), charKey("o", "9"), charKey("p", "0")
            )
        )
        val row2 = KeyRow(
            listOf(
                charKey("a"), charKey("s"), charKey("d"), charKey("f"), charKey("g"),
                charKey("h"), charKey("j"), charKey("k"), charKey("l")
            ),
            leftPaddingWeight = 0.5f,
            rightPaddingWeight = 0.5f
        )
        val row3 = KeyRow(
            listOf(
                special("⇧", KeyAction.SHIFT, weight = 1.5f),
                charKey("z"), charKey("x"), charKey("c"), charKey("v"), charKey("b"), charKey("n"), charKey("m"),
                special("⌫", KeyAction.BACKSPACE, weight = 1.5f)
            )
        )
        val row4 = KeyRow(
            listOf(
                special("?123", KeyAction.MODE_SYMBOLS, weight = 1.5f),
                Key(code = ",", label = ",", action = KeyAction.COMMA, weight = 1f),
                special("A", KeyAction.SWITCH_FONT, weight = 1f),
                Key(code = " ", label = "space", action = KeyAction.SPACE, weight = 4f),
                Key(code = ".", label = ".", action = KeyAction.PERIOD, weight = 1f),
                special("↵", KeyAction.ENTER, weight = 1.5f, isAccent = true)
            )
        )
        return listOf(row1, row2, row3, row4)
    }

    fun symbols1(): List<KeyRow> {
        val row1 = KeyRow(listOf("1","2","3","4","5","6","7","8","9","0").map { charKey(it) })
        val row2 = KeyRow(listOf("@","#","$","_","&","-","+","(",")","/").map { charKey(it) })
        val row3 = KeyRow(
            listOf(
                special("=\\<", KeyAction.MODE_SYMBOLS_MORE, weight = 1.5f),
                *listOf("*","\"","'",":",";","!","?").map { charKey(it) }.toTypedArray(),
                special("⌫", KeyAction.BACKSPACE, weight = 1.5f)
            )
        )
        val row4 = KeyRow(
            listOf(
                special("ABC", KeyAction.MODE_LETTERS, weight = 1.5f),
                charKey(",", weight = 1f),
                special("A", KeyAction.SWITCH_FONT, weight = 1f),
                Key(code = " ", label = "space", action = KeyAction.SPACE, weight = 4f),
                charKey(".", weight = 1f),
                special("↵", KeyAction.ENTER, weight = 1.5f, isAccent = true)
            )
        )
        return listOf(row1, row2, row3, row4)
    }

    fun symbols2(): List<KeyRow> {
        val row1 = KeyRow(listOf("~","`","|","•","√","π","÷","×","¶","∆").map { charKey(it) })
        val row2 = KeyRow(listOf("£","¢","€","¥","^","°","=","{","}","\\").map { charKey(it) })
        val row3 = KeyRow(
            listOf(
                special("?123", KeyAction.MODE_SYMBOLS, weight = 1.5f),
                *listOf("%","©","®","™","✓","[","]").map { charKey(it) }.toTypedArray(),
                special("⌫", KeyAction.BACKSPACE, weight = 1.5f)
            )
        )
        val row4 = KeyRow(
            listOf(
                special("ABC", KeyAction.MODE_LETTERS, weight = 1.5f),
                charKey("<", weight = 1f),
                special("A", KeyAction.SWITCH_FONT, weight = 1f),
                Key(code = " ", label = "space", action = KeyAction.SPACE, weight = 4f),
                charKey(">", weight = 1f),
                special("↵", KeyAction.ENTER, weight = 1.5f, isAccent = true)
            )
        )
        return listOf(row1, row2, row3, row4)
    }

    fun enterLabel(imeOptions: Int): String {
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        return when (action) {
            EditorInfo.IME_ACTION_GO -> "Go"
            EditorInfo.IME_ACTION_SEARCH -> "Search"
            EditorInfo.IME_ACTION_SEND -> "Send"
            EditorInfo.IME_ACTION_NEXT -> "Next"
            EditorInfo.IME_ACTION_DONE -> "Done"
            EditorInfo.IME_ACTION_PREVIOUS -> "Prev"
            else -> "↵"
        }
    }
}
