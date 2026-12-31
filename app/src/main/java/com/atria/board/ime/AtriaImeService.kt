package com.atria.board.ime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.view.inputmethod.InputConnectionCompat
import java.io.File
import com.atria.board.R
import com.atria.board.font.FontRepository
import com.atria.board.keyboard.KeyboardListener
import com.atria.board.keyboard.KeyboardMode
import com.atria.board.keyboard.KeyboardView
import com.atria.board.keyboard.SuggestionStripView
import com.atria.board.keyboard.UnicodeStyle
import com.atria.board.prediction.PredictionProvider
import com.atria.board.settings.PredictionSettings
import com.atria.board.theme.ThemeRepository

class AtriaImeService : InputMethodService(), KeyboardListener, FontRepository.FontChangeListener, PredictionHost {

    private lateinit var root: LinearLayout
    private lateinit var suggestionStrip: SuggestionStripView
    private lateinit var keyboardView: KeyboardView
    private lateinit var fontRepository: FontRepository
    private var predictionController: PredictionController? = null
    private var activeStyle: UnicodeStyle = UnicodeStyle.NORMAL

    private val mainHandler = Handler(Looper.getMainLooper())

    private val fontsChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            android.util.Log.d(TAG, "received ${FontRepository.ACTION_FONTS_CHANGED}")
            refreshFromRepository()
        }
    }

    private val predictionSettingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            mainHandler.post { predictionController?.onPredictionsSettingsChanged() }
        }
    }

    private val learnedWordsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            PredictionProvider.invalidate(applicationContext)
        }
    }

    override fun onCreate() {
        super.onCreate()
        fontRepository = FontRepository.get(this)
        fontRepository.addListener(this)
        PredictionSettings.load(this)
        try {
            registerReceiver(
                fontsChangedReceiver,
                IntentFilter(FontRepository.ACTION_FONTS_CHANGED),
                RECEIVER_NOT_EXPORTED
            )
            registerReceiver(
                predictionSettingsReceiver,
                IntentFilter(PredictionSettings.ACTION_SETTINGS_CHANGED),
                RECEIVER_NOT_EXPORTED
            )
            registerReceiver(
                learnedWordsReceiver,
                IntentFilter(PredictionProvider.ACTION_LEARNED_WORDS_CHANGED),
                RECEIVER_NOT_EXPORTED
            )
        } catch (e: Exception) {
            android.util.Log.w(TAG, "registerReceiver failed", e)
        }
        android.util.Log.d(TAG, "onCreate: active=${fontRepository.getActiveName()}")
    }

    override fun onCreateInputView(): View {
        fontRepository.reload()
        val theme = ThemeRepository.current()

        suggestionStrip = SuggestionStripView(this).apply {
            setTheme(theme)
            setTypeface(fontRepository.getActiveTypeface())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(44)
            )
            onSettingsClick = {
                predictionController?.dismissPill()
                openKeyboardSettings()
            }
            onSlotClick = { predictionController?.onSlotTap(it) }
            onPillClick = { predictionController?.onReplacementPillTap() }
            onStyleSelected = { style ->
                activeStyle = style
                predictionController?.reset()
            }
            onSendAsImageClick = { sendTextAsImage() }
        }
        predictionController = PredictionController(this, suggestionStrip)
        PredictionProvider.get(this.applicationContext)

        keyboardView = KeyboardView(this).apply {
            this.listener = this@AtriaImeService
            setTheme(theme)
            setKeyTypeface(fontRepository.getActiveTypeface())
            setSpaceLabel(fontRepository.getActiveName())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(260)
            )
            hapticsEnabled = true
        }

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.keyboardBackground)
            addView(suggestionStrip)
            addView(keyboardView)
        }

        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (!::keyboardView.isInitialized) return
        // Re-read shared storage: the app may have imported/changed fonts in another process.
        fontRepository.reload()
        applyFont(fontRepository.getActiveEntry())
        keyboardView.syncEditorInfo(info)
        PredictionSettings.load(this)
        predictionController?.reset()

        // Auto-cap logic is handled in KeyboardView.syncEditorInfo based on inputType/capsMode.
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        // Reset to letters for next field
        if (::keyboardView.isInitialized) {
            keyboardView.setKeyboardMode(KeyboardMode.LETTERS)
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (!::keyboardView.isInitialized) return
        predictionController?.onSelectionUpdated(newSelStart, newSelEnd)
        // Re-evaluate auto-cap at sentence start when cursor moves (only in letters mode)
        if (keyboardView.getMode() != KeyboardMode.LETTERS) return
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo ?: return
        val inputType = info.inputType
        val isText = (inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT
        if (!isText) return

        val capsMode = info.initialCapsMode
        if (capsMode == 0) return

        // Determine if we should be shifted based on cursor context.
        val shouldShift = shouldAutoCapitalize(info, newSelStart)
        if (shouldShift && !keyboardView.isShifted() && !keyboardView.isCapsLocked()) {
            keyboardView.setShifted(true, caps = false)
        } else if (!shouldShift && keyboardView.isShifted() && !keyboardView.isCapsLocked()) {
            keyboardView.setShifted(false, caps = false)
        }
    }

    private fun shouldAutoCapitalize(info: EditorInfo, cursorPos: Int): Boolean {
        val inputType = info.inputType
        val classType = inputType and InputType.TYPE_MASK_CLASS
        if (classType != InputType.TYPE_CLASS_TEXT) return false
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        // Don't auto-cap passwords, emails, URLs, etc.
        when (variation) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_FILTER -> return false
        }
        if (cursorPos <= 0) return true
        val ic = currentInputConnection ?: return false
        val before = try {
            ic.getTextBeforeCursor(100, 0)?.toString() ?: return true
        } catch (_: Throwable) {
            return false
        }
        if (before.isEmpty()) return true
        // Capitalize if after sentence-ending punctuation + whitespace, or at start.
        var i = before.length - 1
        while (i >= 0 && before[i].isWhitespace() && before[i] != '\n') i--
        if (i < 0) return true
        val c = before[i]
        if (c == '.' || c == '!' || c == '?' || c == '\n') {
            // Also require that there's a space or newline after punctuation (or end)
            val afterPunct = before.substring(i + 1)
            return afterPunct.isEmpty() || afterPunct.any { it.isWhitespace() }
        }
        return false
    }

    // --- KeyboardListener ---

    override fun onCharacter(text: String) {
        val ic = currentInputConnection ?: return
        val ctrl = predictionController
        if (activeStyle != UnicodeStyle.NORMAL) {
            ic.commitText(activeStyle.convert(text), 1)
        } else if (ctrl != null && text.length == 1 && text[0].isLetter()) {
            ctrl.onLetter(text)
        } else if (ctrl != null) {
            ctrl.onPunctuation(text)
        } else {
            ic.commitText(text, 1)
        }
        maybeAutoUnshiftAfterChar()
    }

    override fun onBackspace() {
        val ic = currentInputConnection ?: return
        val ctrl = predictionController
        if (ctrl != null && ctrl.onBackspace()) {
            postReevaluateAutoCap()
            return
        }
        // If there's a selection, delete it; otherwise delete one char before cursor.
        val selected = try { ic.getSelectedText(0) } catch (_: Throwable) { null }
        if (selected != null && selected.isNotEmpty()) {
            ic.commitText("", 1)
        } else {
            // sendDeleteKeyEvent-like behavior via deleteSurroundingText
            ic.deleteSurroundingText(1, 0)
        }
        // After backspace, re-evaluate auto-cap
        postReevaluateAutoCap()
    }

    override fun onEnter() {
        val ic = currentInputConnection ?: return
        predictionController?.onEnter {
            val info = currentInputEditorInfo
            val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
            val flagNoEnter = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
            val isMultiLine = ((info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0

            val shouldAction = !flagNoEnter && !isMultiLine && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
            if (shouldAction) {
                ic.performEditorAction(action)
            } else {
                ic.commitText("\n", 1)
            }
        }
    }

    override fun onSpace() {
        val ic = currentInputConnection ?: return
        predictionController?.onSpace() ?: ic.commitText(" ", 1)
        postReevaluateAutoCap()
    }

    override fun onShiftChanged(shifted: Boolean, capsLocked: Boolean) {
        // View already updated its state; nothing else needed.
    }

    override fun onModeChanged(mode: KeyboardMode) {
        // No-op for now.
    }

    override fun onSwitchFont() {
        val entry = fontRepository.cycleNext()
        applyFont(entry)
    }

    override fun onOpenFontPicker() {
        // Open the settings activity so the user can import/pick fonts.
        // From an IME, startActivity needs NEW_TASK.
        try {
            val intent = android.content.Intent(this, com.atria.board.settings.MainActivity::class.java).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(com.atria.board.settings.MainActivity.EXTRA_OPEN_FONT_PICKER, true)
            }
            startActivity(intent)
        } catch (_: Exception) {
            // Fallback: cycle fonts
            onSwitchFont()
        }
    }

    override fun onCommaLongPress() {
        // Placeholder for future media panel
        mainHandler.post {
            Toast.makeText(this, "Media panel coming soon", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onOpenSettings() {
        openKeyboardSettings()
    }

    // --- Helpers ---

    private fun maybeAutoUnshiftAfterChar() {
        // If we were in single-shift (not caps), KeyboardView handles unshifting on character commit.
        // But we also want to re-evaluate sentence cap for next char in case user typed punctuation.
        postReevaluateAutoCap()
    }

    private fun postReevaluateAutoCap() {
        if (!::keyboardView.isInitialized) return
        if (keyboardView.getMode() != KeyboardMode.LETTERS) return
        if (keyboardView.isCapsLocked()) return
        mainHandler.post {
            val info = currentInputEditorInfo ?: return@post
            val ic = currentInputConnection ?: return@post
            // Get cursor position via extractTextAroundCursor is not always available; use getTextBeforeCursor length as proxy
            val before = try { ic.getTextBeforeCursor(200, 0) } catch (_: Throwable) { null }
            val cursorPos = before?.length ?: 0
            val should = shouldAutoCapitalize(info, cursorPos)
            if (should && !keyboardView.isShifted()) {
                keyboardView.setShifted(true, caps = false)
            } else if (!should && keyboardView.isShifted()) {
                keyboardView.setShifted(false, caps = false)
            }
        }
    }

    private fun openKeyboardSettings() {
        try {
            val intent = android.content.Intent(this, com.atria.board.settings.MainActivity::class.java).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
            // ignore
        }
    }

    override fun onFontChanged(entry: com.atria.board.font.FontEntry) {
        refreshFromRepository()
    }

    private fun refreshFromRepository() {
        if (!::fontRepository.isInitialized) return
        fontRepository.reload()
        val entry = fontRepository.getActiveEntry()
        mainHandler.post {
            if (!::keyboardView.isInitialized) return@post
            applyFont(entry)
        }
    }

    private fun applyFont(entry: com.atria.board.font.FontEntry) {
        if (!::keyboardView.isInitialized) return
        android.util.Log.d(TAG, "applyFont: ${entry.name} (${entry.displayName})")
        keyboardView.setKeyTypeface(entry.typeface)
        keyboardView.setSpaceLabel(entry.displayName)
        suggestionStrip.setTypeface(entry.typeface)
    }

    override val hostContext: Context get() = applicationContext
    override fun predictionInputConnection(): android.view.inputmethod.InputConnection? =
        super.getCurrentInputConnection()
    override fun predictionEditorInfo(): EditorInfo? = super.getCurrentInputEditorInfo()


    override fun onPredictionEvent(event: ImeEvent) {
        ImeEventLog.append(applicationContext, event)
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(fontsChangedReceiver)
            unregisterReceiver(predictionSettingsReceiver)
            unregisterReceiver(learnedWordsReceiver)
        } catch (_: Exception) {
            // ignore if not registered
        }
        if (::fontRepository.isInitialized) {
            fontRepository.removeListener(this)
        }
        super.onDestroy()
    }

    private fun sendTextAsImage() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val acceptsPng = info?.contentMimeTypes?.any { it.equals("image/png", ignoreCase = true) } == true
        if (!acceptsPng) {
            mainHandler.post {
                Toast.makeText(this, "This app does not accept images", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val raw = try { ic.getTextBeforeCursor(500, 0)?.toString() ?: "" } catch (_: Throwable) { "" }
        val text = raw.takeLast(500)
        if (text.isBlank()) {
            mainHandler.post {
                Toast.makeText(this, "No text to send", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val outFile = File(cacheDir, "images/atria_text.png")
        val theme = ThemeRepository.current()
        val uri = TextImageRenderer.renderToPng(
            context = this,
            text = text,
            typeface = fontRepository.getActiveTypeface(),
            textColor = theme.keyText,
            outFile = outFile
        )
        val contentInfo = android.view.inputmethod.InputContentInfo(
            uri,
            android.content.ClipDescription("Atria text image", arrayOf("image/png"))
        )
        val ok = try {
            ic.commitContent(contentInfo, InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
        } catch (_: Throwable) {
            false
        }
        if (!ok) {
            mainHandler.post {
                Toast.makeText(this, "This app could not accept the image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "AtriaIme"
    }
}
