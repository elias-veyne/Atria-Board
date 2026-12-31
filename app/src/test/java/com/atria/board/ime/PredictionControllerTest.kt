package com.atria.board.ime

import android.content.Context
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import androidx.test.core.app.ApplicationProvider
import com.atria.board.prediction.PredictionProvider
import com.atria.board.settings.PredictionSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PredictionControllerTest {

    private lateinit var context: Context
    private lateinit var ic: FakeInputConnection
    private lateinit var info: EditorInfo
    private lateinit var display: FakePredictionDisplay
    private lateinit var host: FakePredictionHost
    private lateinit var controller: PredictionController

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PredictionProvider.get(context)
        PredictionProvider.userDictionary.clearAll()
        PredictionSettings.setPredictionsEnabled(context, true)
        PredictionSettings.setFlagUnknownWords(context, true)
        PredictionSettings.setOverrideNoSuggestions(context, true)
        ic = FakeInputConnection()
        info = EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_NORMAL
            imeOptions = EditorInfo.IME_ACTION_NONE
            packageName = "com.example.test"
        }
        display = FakePredictionDisplay()
        host = FakePredictionHost(context, info, ic)
        controller = PredictionController(host, display)
    }

    @Test
    fun typingHelProducesSuggestions() {
        controller.reset()
        assertTrue(controller.onLetter("h"))
        controller.onLetter("e")
        controller.onLetter("l")
        assertTrue(display.shown.isNotEmpty())
        assertTrue("expected 'help' among suggestions", display.shown.contains("help"))
    }

    @Test
    fun tappingSuggestionCommitsCandidateAndSpace() {
        controller.reset()
        for (c in "hel") controller.onLetter(c.toString())
        assertTrue(display.shown.isNotEmpty())
        val candidate = display.shown[0]
        controller.onSlotTap(0)
        assertTrue(ic.text.toString().endsWith("$candidate "))
    }

    @Test
    fun movingCursorOntoMisspelledWordShowsPill() {
        controller.reset()
        ic.setText("recieve")
        controller.onSelectionUpdated(ic.cursor, ic.cursor)
        assertTrue(display.pillActive)
        assertEquals("receive", display.pillText)
    }

    @Test
    fun noPersonalizedLearningStillSuggestsButLearnsNothing() {
        info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        controller.reset()
        assertFalse(controller.lastEligibility().learningAllowed)
        assertTrue(controller.lastEligibility().allowed)

        for (c in "hel") controller.onLetter(c.toString())
        assertTrue(display.shown.isNotEmpty())
        val candidate = display.shown[0]
        controller.onSlotTap(0)
        assertTrue(PredictionProvider.userDictionary.wordCounts().isEmpty())
        assertTrue(PredictionProvider.userDictionary.transitionCounts().isEmpty())
        assertTrue(ic.text.toString().endsWith("$candidate "))
    }

    @Test
    fun blockedFieldsStillBlockPredictions() {
        val blocked = listOf(
            android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD,
            android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            android.text.InputType.TYPE_TEXT_VARIATION_URI,
            android.text.InputType.TYPE_TEXT_VARIATION_FILTER
        )
        for (v in blocked) {
            info.inputType = android.text.InputType.TYPE_CLASS_TEXT or v
            assertFalse("variation $v should be blocked", controller.isPredictionAllowed())
        }
        info.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        assertFalse(controller.isPredictionAllowed())
    }

    @Test
    fun noSuggestionsFlagRespectsSetting() {
        info.inputType = info.inputType or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        PredictionSettings.setOverrideNoSuggestions(context, true)
        assertTrue(controller.isPredictionAllowed())
        PredictionSettings.setOverrideNoSuggestions(context, false)
        assertFalse(controller.isPredictionAllowed())
    }
}

private class FakePredictionHost(
    override val hostContext: Context,
    private val editorInfo: EditorInfo,
    private val connection: InputConnection
) : PredictionHost {
    val events = ArrayList<ImeEvent>()
    override fun predictionInputConnection(): InputConnection = connection
    override fun predictionEditorInfo(): EditorInfo = editorInfo
    override fun onPredictionEvent(event: ImeEvent) {
        events.add(event)
    }
}

private class FakePredictionDisplay : PredictionDisplay {
    var shown: List<String> = emptyList()
    var pillActive = false
    var pillText = ""
    override fun setSuggestions(suggestions: List<String>) {
        shown = suggestions
        pillActive = false
    }
    override fun setReplacementPill(correction: String) {
        pillActive = true
        pillText = correction
    }
    override fun clearReplacementPill() {
        pillActive = false
        pillText = ""
    }
    override fun isPillActive(): Boolean = pillActive
    override fun pillText(): String = pillText
}

private class FakeInputConnection : InputConnection {
    val text = SpannableStringBuilder()
    var cursor = 0
    private var composingStart = -1
    private var composingEnd = -1

    fun setText(value: String) {
        text.clear()
        text.append(value)
        cursor = value.length
        composingStart = -1
        composingEnd = -1
    }

    private fun clearComposing() {
        if (composingStart >= 0 && composingEnd >= composingStart && composingEnd <= text.length) {
            text.delete(composingStart, composingEnd)
            cursor = composingStart
        }
        composingStart = -1
        composingEnd = -1
    }

    override fun getSelectedText(flags: Int): CharSequence? = ""
    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? =
        text.substring(maxOf(0, cursor - n), cursor)

    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? =
        text.substring(cursor, minOf(text.length, cursor + n))

    override fun getCursorCapsMode(reqModes: Int): Int = 0
    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null
    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        clearComposing()
        val s = text?.toString() ?: ""
        val insertAt = cursor
        this.text.insert(insertAt, s)
        cursor = insertAt + s.length
        return true
    }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
        if (composingStart < 0) {
            composingStart = cursor
            composingEnd = cursor
        }
        val s = text?.toString() ?: ""
        this.text.replace(composingStart, composingEnd, s)
        composingEnd = composingStart + s.length
        cursor = composingEnd
        return true
    }

    override fun setComposingRegion(start: Int, end: Int): Boolean {
        composingStart = start
        composingEnd = end
        return true
    }

    override fun finishComposingText(): Boolean {
        composingStart = -1
        composingEnd = -1
        return true
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        val start = maxOf(0, cursor - beforeLength)
        val end = minOf(text.length, cursor + afterLength)
        text.delete(start, end)
        cursor = start
        composingStart = -1
        composingEnd = -1
        return true
    }

    override fun sendKeyEvent(event: KeyEvent?): Boolean = false
    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean = false
    override fun commitCompletion(text: android.view.inputmethod.CompletionInfo?): Boolean = false
    override fun commitCorrection(correctionInfo: android.view.inputmethod.CorrectionInfo?): Boolean = false
    override fun setSelection(start: Int, end: Int): Boolean = false
    override fun performEditorAction(editorAction: Int): Boolean = false
    override fun performContextMenuAction(id: Int): Boolean = false
    override fun beginBatchEdit(): Boolean = true
    override fun endBatchEdit(): Boolean = true
    override fun clearMetaKeyStates(states: Int): Boolean = false
    override fun reportFullscreenMode(enabled: Boolean): Boolean = false
    override fun performPrivateCommand(action: String?, data: Bundle?): Boolean = false
    override fun requestCursorUpdates(cursorUpdateMode: Int): Boolean = false
    override fun getHandler(): android.os.Handler? = null
    override fun closeConnection() {}

    override fun commitContent(
        inputContentInfo: InputContentInfo,
        flags: Int,
        opts: Bundle?
    ): Boolean = false
}
