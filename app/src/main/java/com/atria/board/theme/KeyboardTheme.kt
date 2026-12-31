package com.atria.board.theme

import android.graphics.Color

/**
 * Stub theme model. M1 uses the default; later milestones can load/user-edit these.
 */
data class KeyboardTheme(
    val id: String,
    val name: String,
    val keyboardBackground: Int,
    val keyBackground: Int,
    val keySpecialBackground: Int,
    val keyAccent: Int,
    val keyText: Int,
    val keyHint: Int,
    val popupBackground: Int,
    val popupText: Int,
    val suggestionText: Int,
    val dividerColor: Int = Color.parseColor("#4A525C")
) {
    companion object {
        val Default = KeyboardTheme(
            id = "default_dark",
            name = "Default Dark",
            keyboardBackground = Color.parseColor("#1B1F23"),
            keyBackground = Color.parseColor("#2E343B"),
            keySpecialBackground = Color.parseColor("#3A414A"),
            keyAccent = Color.parseColor("#8AB4F8"),
            keyText = Color.parseColor("#E8EAED"),
            keyHint = Color.parseColor("#9AA0A6"),
            popupBackground = Color.parseColor("#3A414A"),
            popupText = Color.parseColor("#FFFFFF"),
            suggestionText = Color.parseColor("#E8EAED")
        )
    }
}
