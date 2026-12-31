package com.atria.board.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo

object PredictionEligibility {

    data class Decision(
        val allowed: Boolean,
        val reason: String,
        val learningAllowed: Boolean
    )

    fun decide(
        inputType: Int,
        imeOptions: Int,
        overrideNoSuggestions: Boolean,
        predictionsEnabled: Boolean
    ): Decision {
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val noLearning = (imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0

        if (cls == InputType.TYPE_NULL) {
            return finish(
                allowed = true,
                reason = "TYPE_NULL treated as plain text",
                predictionsEnabled = predictionsEnabled,
                noLearning = noLearning
            )
        }
        if (cls != InputType.TYPE_CLASS_TEXT) {
            return Decision(
                allowed = false,
                reason = "non-text input class (0x${cls.toString(16)})",
                learningAllowed = false
            )
        }

        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val blockedVariation = when (variation) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD -> "password field"
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD -> "visible password field"
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> "web password field"
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> "email field"
            InputType.TYPE_TEXT_VARIATION_URI -> "URI field"
            InputType.TYPE_TEXT_VARIATION_FILTER -> "filter field"
            else -> null
        }
        if (blockedVariation != null) {
            return Decision(
                allowed = false,
                reason = blockedVariation,
                learningAllowed = false
            )
        }

        if ((inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0 && !overrideNoSuggestions) {
            return Decision(
                allowed = false,
                reason = "app requested no suggestions (TYPE_TEXT_FLAG_NO_SUGGESTIONS)",
                learningAllowed = false
            )
        }

        return finish(
            allowed = true,
            reason = "text field",
            predictionsEnabled = predictionsEnabled,
            noLearning = noLearning
        )
    }

    private fun finish(
        allowed: Boolean,
        reason: String,
        predictionsEnabled: Boolean,
        noLearning: Boolean
    ): Decision {
        var ok = allowed
        var why = reason
        if (!predictionsEnabled) {
            ok = false
            why = "predictions disabled in settings"
        }
        val learning = ok && !noLearning
        if (noLearning) {
            why += "; learning disabled (IME_FLAG_NO_PERSONALIZED_LEARNING)"
        }
        return Decision(allowed = ok, reason = why, learningAllowed = learning)
    }
}
