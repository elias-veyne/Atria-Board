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
            assertEquals(style.label, 26, lower.length)
            assertEquals(style.label, 26, upper.length)
            assertNotEquals("${style.label} lower unchanged", "abcdefghijklmnopqrstuvwxyz", lower)
            assertNotEquals("${style.label} upper unchanged", "ABCDEFGHIJKLMNOPQRSTUVWXYZ", upper)
        }
    }

    @Test
    fun punctuationAlwaysPassesThrough() {
        for (style in UnicodeStyle.entries) {
            assertEquals(style.label, " !?@#", style.convert(" !?@#"))
        }
    }

    @Test
    fun digitsAreStyledWhereUnicodeProvidesThem() {
        val styledDigitSets = setOf(
            UnicodeStyle.BOLD, UnicodeStyle.DOUBLE_STRUCK, UnicodeStyle.SANS,
            UnicodeStyle.SANS_BOLD, UnicodeStyle.MONOSPACE, UnicodeStyle.CIRCLED,
            UnicodeStyle.FULLWIDTH
        )
        for (style in UnicodeStyle.entries) {
            val out = style.convert("1234567890")
            assertEquals(style.label, 10, out.length)
            if (style in styledDigitSets) {
                assertNotEquals("${style.label} digits unchanged", "1234567890", out)
            } else {
                assertEquals(style.label, "1234567890", out)
            }
        }
    }

    @Test
    fun normalStyleIsIdentity() {
        assertEquals("Hello, World 123", UnicodeStyle.NORMAL.convert("Hello, World 123"))
    }
}
