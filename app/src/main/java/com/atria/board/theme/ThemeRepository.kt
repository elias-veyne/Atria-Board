package com.atria.board.theme

/**
 * Stub repository for future theme selection/editing. M1 always returns the default theme.
 */
object ThemeRepository {
    fun current(): KeyboardTheme = KeyboardTheme.Default
}
