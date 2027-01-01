package com.atria.board.ime

import android.content.Context
import android.graphics.Color
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.util.Log
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.atria.board.prediction.PredictionEngine
import com.atria.board.prediction.PredictionProvider
import com.atria.board.settings.PredictionSettings

interface PredictionHost {
    fun predictionInputConnection(): InputConnection?
    fun predictionEditorInfo(): EditorInfo?
    val hostContext: Context
    fun onPredictionEvent(event: ImeEvent)
}

interface PredictionDisplay {
    fun setSuggestions(suggestions: List<String>)
    fun setReplacementPill(correction: String)
    fun clearReplacementPill()
    fun isPillActive(): Boolean
    fun pillText(): String
}

/**
 * Suggest-only prediction controller. Never modifies text unless the user taps a
 * suggestion or the replacement pill; space/punctuation commit the typed word as-is.
 */
class PredictionController(
    private val host: PredictionHost,
    private val strip: PredictionDisplay
) {
    private fun engine(): PredictionEngine = PredictionProvider.get(host.hostContext)
    private var composingWord = ""
    private var composingLower = ""
    private var composingActive = false
    private var recentWords = ArrayDeque<String>()
    private var suggestions = emptyList<String>()
    private var lastDecision = PredictionEligibility.Decision(false, "no editor info", false)

    fun isComposing(): Boolean = composingActive

    fun lastEligibility(): PredictionEligibility.Decision = lastDecision

    fun evaluateEligibility(): PredictionEligibility.Decision {
        val info = host.predictionEditorInfo()
        lastDecision = if (info == null) {
            PredictionEligibility.Decision(false, "no editor info", false)
        } else {
            PredictionEligibility.decide(
                inputType = info.inputType,
                imeOptions = info.imeOptions,
                overrideNoSuggestions = PredictionSettings.overrideNoSuggestions(host.hostContext),
                predictionsEnabled = PredictionSettings.predictionsEnabled(host.hostContext)
            )
        }
        return lastDecision
    }

    fun isPredictionAllowed(): Boolean = evaluateEligibility().allowed

    private fun logEvent(prefix: String = "", returned: List<String> = suggestions) {
        val info = host.predictionEditorInfo()
        val decision = evaluateEligibility()
        host.onPredictionEvent(
            ImeEvent(
                timestamp = System.currentTimeMillis(),
                editorPackage = info?.packageName,
                inputType = info?.inputType ?: 0,
                imeOptions = info?.imeOptions ?: 0,
                predictionAllowed = decision.allowed,
                reason = decision.reason,
                learningAllowed = decision.learningAllowed,
                prefix = prefix,
                suggestions = returned
            )
        )
    }

    fun reset() {
        composingWord = ""
        composingLower = ""
        composingActive = false
        recentWords.clear()
        suggestions = emptyList()
        dismissPill()
        strip.setSuggestions(emptyList())
        logEvent()
    }

    fun dismissPill() {
        if (strip.isPillActive()) {
            strip.clearReplacementPill()
        }
    }

    /** Used when a Unicode text style is active: prediction state is suspended. */
    fun clearForStyledMode() {
        composingWord = ""
        composingLower = ""
        composingActive = false
        recentWords.clear()
        suggestions = emptyList()
        dismissPill()
        strip.setSuggestions(emptyList())
    }

    /** Returns true if the letter was handled as composing text. */
    fun onLetter(text: String): Boolean {
        val ic = host.predictionInputConnection() ?: return false
        dismissPill()
        if (!isPredictionAllowed()) {
            logEvent(text, emptyList())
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
        val ic = host.predictionInputConnection() ?: return
        dismissPill()
        if (composingActive) commitComposingAsTyped(ic)
        ic.commitText(" ", 1)
        refreshNextWordSuggestions()
    }

    /** Commits any composing word exactly as typed, then commits punctuation. */
    fun onPunctuation(text: String) {
        val ic = host.predictionInputConnection() ?: return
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
        val ic = host.predictionInputConnection() ?: return
        dismissPill()
        if (composingActive) commitComposingAsTyped(ic)
        performAction()
        strip.setSuggestions(emptyList())
    }

    /** Returns true if backspace was consumed by the composing word. */
    fun onBackspace(): Boolean {
        val ic = host.predictionInputConnection() ?: return false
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
        val ic = host.predictionInputConnection() ?: return
        val candidate = suggestions.getOrNull(index) ?: return
        dismissPill()
        val prev = recentWords.lastOrNull()
        ic.commitText("$candidate ", 1)
        learnCandidate(prev, candidate.lowercase())
        composingWord = ""
        composingLower = ""
        composingActive = false
        refreshNextWordSuggestions()
    }

    fun onReplacementPillTap() {
        val ic = host.predictionInputConnection() ?: return
        val correction = if (strip.isPillActive()) {
            strip.pillText()
        } else {
            ""
        }
        if (correction.isEmpty()) return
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
        val ic = host.predictionInputConnection() ?: return
        if (!isPredictionAllowed() || !PredictionSettings.flagUnknownWords(host.hostContext)) {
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
        } else if (!PredictionSettings.flagUnknownWords(host.hostContext)) {
            dismissPill()
        }
        if (composingActive) {
            host.predictionInputConnection()?.setComposingText(composingDisplay(), 1)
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
        if (!evaluateEligibility().learningAllowed) return
        if (word.length < 2 || !word.all { it in 'a'..'z' }) return
        engine().learn(word)
        if (prev != null && prev.length >= 2 && prev.all { it in 'a'..'z' }) {
            engine().learnTransition(prev, word)
        }
    }

    private fun composingDisplay(): CharSequence {
        if (composingWord.length >= 3 &&
            PredictionSettings.flagUnknownWords(host.hostContext) &&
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
        if (!PredictionSettings.predictionsEnabled(host.hostContext)) {
            suggestions = emptyList()
            strip.setSuggestions(emptyList())
            return
        }
        val raw = engine().suggestForWord(composingLower)
        suggestions = raw.map { matchCase(composingWord, it) }
        strip.setSuggestions(suggestions)
        logEvent(composingLower, suggestions)
    }

    /** Preserve the user's typing case (lower, Title, ALL CAPS) in suggestions. */
    private fun matchCase(reference: String, word: String): String {
        if (reference.isEmpty() || word.isEmpty()) return word
        val letters = reference.filter { it.isLetter() }
        if (letters.isEmpty()) return word
        return when {
            letters.length > 1 && letters.all { it.isUpperCase() } -> word.uppercase()
            letters[0].isUpperCase() -> word.replaceFirstChar { it.uppercaseChar() }
            else -> word
        }
    }

    private fun refreshNextWordSuggestions() {
        if (!PredictionSettings.predictionsEnabled(host.hostContext)) {
            suggestions = emptyList()
            strip.setSuggestions(emptyList())
            return
        }
        suggestions = engine().suggestNext(recentWords.toList())
        strip.setSuggestions(suggestions)
        logEvent("", suggestions)
    }

    companion object {
        private const val TAG = "AtriaPrediction"
    }
}
