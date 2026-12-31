package com.atria.board.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class UnicodeStyleTest {

    @Test
    fun allStylesHaveCompleteAlphabets() {
        for (style in UnicodeStyle.entries) {
            if (style == UnicodeStyle.NORMAL) continue
            val lower = style.convert("abcdefghijklmnopqrstuvwxyz")
            val upper = style.convert("ABCDEFGHIJKLMNOPQRSTUVWXYZ")
            assertEquals(26, lower.length)
            assertEquals(26, upper.length)
            assertNotEquals("${style.label} lower unchanged", "abcdefghijklmnopqrstuvwxyz", lower)
            assertNotEquals("${style.label} upper unchanged", "ABCDEFGHIJKLMNOPQRSTUVWXYZ", upper)
        }
    }

    @Test
    fun digitsAndUnsupportedCharactersPassThrough() {
        for (style in UnicodeStyle.entries) {
            assertEquals("123 !?@#", style.convert("123 !?@#"))
        }
    }

    @Test
    fun normalStyleIsIdentity() {
        assertEquals("Hello, World 123", UnicodeStyle.NORMAL.convert("Hello, World 123"))
    }
}
