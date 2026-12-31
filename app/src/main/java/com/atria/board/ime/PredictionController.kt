package com.atria.board.ime

import android.graphics.Color
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.util.Log
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.atria.board.keyboard.SuggestionStripView
import com.atria.board.prediction.PredictionEngine
import com.atria.board.prediction.PredictionProvider
import com.atria.board.settings.PredictionSettings

/**
 * Suggest-only prediction controller. Never modifies text unless the user taps a
 * suggestion or the replacement pill; space/punctuation commit the typed word as-is.
 */
class PredictionController(
    private val ime: AtriaImeService,
    private val strip: SuggestionStripView
) {
    private fun engine(): PredictionEngine = PredictionProvider.get(ime.applicationContext)
    private var composingWord = ""
    private var composingLower = ""
    private var composingActive = false
    private var recentWords = ArrayDeque<String>()
    private var suggestions = emptyList<String>()

    fun isComposing(): Boolean = composingActive

    fun isPredictionAllowed(): Boolean {
        val info = ime.currentInputEditorInfo ?: return false
        val inputType = info.inputType
        val cls = inputType and android.text.InputType.TYPE_MASK_CLASS
        if (cls != android.text.InputType.TYPE_CLASS_TEXT) return false
        val variation = inputType and android.text.InputType.TYPE_MASK_VARIATION
        when (variation) {
            android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD,
            android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            android.text.InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            android.text.InputType.TYPE_TEXT_VARIATION_URI,
            android.text.InputType.TYPE_TEXT_VARIATION_FILTER -> return false
        }
        if (inputType and android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0) return false
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0) return false
        return true
    }

    fun reset() {
        composingWord = ""
        composingLower = ""
        composingActive = false
        recentWords.clear()
        suggestions = emptyList()
        dismissPill()
        strip.setSuggestions(emptyList())
    }

    fun dismissPill() {
        if (strip.isPillActive()) {
            strip.clearReplacementPill()
        }
    }

    /** Returns true if the letter was handled as composing text. */
    fun onLetter(text: String): Boolean {
        val ic = ime.currentInputConnection ?: return false
        dismissPill()
        if (!isPredictionAllowed()) {
            ic.commitText(text, 1)
            return false
        }
        composingWord += text
        composingLower = composingWord.lowercase()
        composingActive = true
        ic.setComposingText(composingDisplay(), 1)
        updateWordSuggestions()
        return true
    }

    /** Commits any composing word exactly as typed, then commits a trailing space. */
    fun onSpace() {
        val ic = ime.currentInputConnection ?: return
        dismissPill()
        if (composingActive) commitComposingAsTyped(ic)
        ic.commitText(" ", 1)
        refreshNextWordSuggestions()
    }

    /** Commits any composing word exactly as typed, then commits punctuation. */
    fun onPunctuation(text: String) {
        val ic = ime.currentInputConnection ?: return
        dismissPill()
        if (composingActive) commitComposingAsTyped(ic)
        ic.commitText(text, 1)
        if (text == "\n") {
            strip.setSuggestions(emptyList())
        } else {
            refreshNextWordSuggestions()
        }
    }

    fun onEnter(performAction: () -> Unit) {
        val ic = ime.currentInputConnection ?: return
        dismissPill()
        if (composingActive) commitComposingAsTyped(ic)
        performAction()
        strip.setSuggestions(emptyList())
    }

    /** Returns true if backspace was consumed by the composing word. */
    fun onBackspace(): Boolean {
        val ic = ime.currentInputConnection ?: return false
        dismissPill()
        if (!composingActive) return false
        if (composingWord.isEmpty()) {
            composingActive = false
            return false
        }
        composingWord = composingWord.dropLast(1)
        composingLower = composingWord.lowercase()
        if (composingWord.isEmpty()) {
            composingActive = false
            ic.commitText("", 1)
            strip.setSuggestions(emptyList())
        } else {
            ic.setComposingText(composingDisplay(), 1)
            updateWordSuggestions()
        }
        return true
    }

    fun onSlotTap(index: Int) {
        val ic = ime.currentInputConnection ?: return
        val candidate = suggestions.getOrNull(index) ?: return
        dismissPill()
        val prev = recentWords.lastOrNull()
        ic.commitText("$candidate ", 1)
        learnCandidate(prev, candidate)
        composingWord = ""
        composingLower = ""
        composingActive = false
        refreshNextWordSuggestions()
    }

    fun onReplacementPillTap() {
        val ic = ime.currentInputConnection ?: return
        val correction = if (strip.isPillActive()) {
            strip.getPillText()
        } else {
            ""
        }
        if (correction.isEmpty()) return
        // Recompute current word boundaries around the cursor for safety.
        val before = try { ic.getTextBeforeCursor(64, 0)?.toString() ?: "" } catch (_: Throwable) { "" }
        val after = try { ic.getTextAfterCursor(64, 0)?.toString() ?: "" } catch (_: Throwable) { "" }
        var delBefore = 0
        var i = before.length - 1
        while (i >= 0 && before[i].isLetter()) {
            delBefore++
            i--
        }
        var delAfter = 0
        var j = 0
        while (j < after.length && after[j].isLetter()) {
            delAfter++
            j++
        }
        if (delBefore == 0 && delAfter == 0) {
            dismissPill()
            return
        }
        ic.beginBatchEdit()
        try {
            ic.deleteSurroundingText(delBefore, delAfter)
            ic.commitText(correction, 1)
        } finally {
            ic.endBatchEdit()
        }
        dismissPill()
        recentWords.addLast(correction.lowercase())
        if (recentWords.size > 8) recentWords.removeFirst()
        refreshNextWordSuggestions()
    }

    /**
     * Called from onUpdateSelection. Only inspects existing text when not composing.
     */
    fun onSelectionUpdated(newSelStart: Int, newSelEnd: Int) {
        if (composingActive) return
        val ic = ime.currentInputConnection ?: return
        if (!isPredictionAllowed() || !PredictionSettings.flagUnknownWords(ime)) {
            dismissPill()
            return
        }
        if (newSelStart != newSelEnd) {
            dismissPill()
            return
        }
        val text = wordAtCursor(ic) ?: run {
            dismissPill()
            return
        }
        if (engine().isKnownWord(text)) {
            dismissPill()
            return
        }
        val correction = engine().correct(text)
        if (correction == null || correction.equals(text, ignoreCase = true)) {
            dismissPill()
            return
        }
        strip.setReplacementPill(correction)
        Log.d(TAG, "pill: '$text' -> '$correction'")
    }

    fun onPredictionsSettingsChanged() {
        if (!isPredictionAllowed()) {
            strip.setSuggestions(emptyList())
            dismissPill()
        } else if (!PredictionSettings.flagUnknownWords(ime)) {
            dismissPill()
        }
        if (composingActive) {
            ime.currentInputConnection?.setComposingText(composingDisplay(), 1)
            updateWordSuggestions()
        } else {
            refreshNextWordSuggestions()
        }
    }

    private fun wordAtCursor(ic: InputConnection): String? {
        val before = try { ic.getTextBeforeCursor(64, 0)?.toString() ?: "" } catch (_: Throwable) { return null }
        val after = try { ic.getTextAfterCursor(64, 0)?.toString() ?: "" } catch (_: Throwable) { return null }
        var s = before.length - 1
        while (s >= 0 && before[s].isLetter()) s--
        val wordStartInBefore = s + 1
        var e = 0
        while (e < after.length && after[e].isLetter()) e++
        val word = before.substring(wordStartInBefore) + after.substring(0, e)
        if (word.length < 3) return null
        if (wordStartInBefore == before.length && e == 0) return null
        return word.lowercase()
    }

    private fun commitComposingAsTyped(ic: InputConnection) {
        val typed = composingWord
        ic.commitText(typed, 1)
        val prev = recentWords.lastOrNull()
        learnCandidate(prev, typed)
        recentWords.addLast(typed)
        if (recentWords.size > 8) recentWords.removeFirst()
        composingWord = ""
        composingLower = ""
        composingActive = false
    }

    private fun learnCandidate(prev: String?, word: String) {
        if (word.length < 2 || !word.all { it in 'a'..'z' }) return
        engine().learn(word)
        if (prev != null && prev.length >= 2 && prev.all { it in 'a'..'z' }) {
            engine().learnTransition(prev, word)
        }
    }

    private fun composingDisplay(): CharSequence {
        if (composingWord.length >= 3 &&
            PredictionSettings.flagUnknownWords(ime) &&
            !engine().isKnownWord(composingLower)
        ) {
            return SpannableString(composingWord).apply {
                setSpan(UnderlineSpan(), 0, length, 0)
                setSpan(ForegroundColorSpan(Color.BLUE), 0, length, 0)
            }
        }
        return composingWord
    }

    private fun updateWordSuggestions() {
        if (!PredictionSettings.predictionsEnabled(ime)) {
            suggestions = emptyList()
            strip.setSuggestions(emptyList())
            return
        }
        suggestions = engine().suggestForWord(composingLower)
        strip.setSuggestions(suggestions)
    }

    private fun refreshNextWordSuggestions() {
        if (!PredictionSettings.predictionsEnabled(ime)) {
            suggestions = emptyList()
            strip.setSuggestions(emptyList())
            return
        }
        suggestions = engine().suggestNext(recentWords.toList())
        strip.setSuggestions(suggestions)
    }

    companion object {
        private const val TAG = "AtriaPrediction"
    }
}
