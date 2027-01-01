package com.atria.board.ime

import android.content.BroadcastReceiver
import android.content.ClipDescription
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputContentInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import com.atria.board.font.FontRepository
import com.atria.board.keyboard.AltCodesPanelView
import com.atria.board.keyboard.EmojiPanelView
import com.atria.board.keyboard.KeyboardListener
import com.atria.board.keyboard.KeyboardMode
import com.atria.board.keyboard.KeyboardView
import com.atria.board.keyboard.KlipyMediaPanelView
import com.atria.board.keyboard.SuggestionStripView
import com.atria.board.keyboard.UnicodeStyle
import com.atria.board.klipy.KlipyItem
import com.atria.board.klipy.KlipyRepository
import com.atria.board.prediction.PredictionProvider
import com.atria.board.settings.KeyboardSettings
import com.atria.board.settings.KlipySettings
import com.atria.board.settings.PredictionSettings
import com.atria.board.theme.ThemeRepository
import java.io.File

class AtriaImeService : InputMethodService(), KeyboardListener, FontRepository.FontChangeListener, PredictionHost {

    private lateinit var root: LinearLayout
    private lateinit var suggestionStrip: SuggestionStripView
    private lateinit var keyboardView: KeyboardView
    private lateinit var panelHost: FrameLayout
    private lateinit var bottomSpacer: View
    private lateinit var fontRepository: FontRepository
    private var predictionController: PredictionController? = null
    private var activeStyle: UnicodeStyle = UnicodeStyle.NORMAL

    private var emojiPanel: EmojiPanelView? = null
    private var altPanel: AltCodesPanelView? = null
    private var klipyPanel: KlipyMediaPanelView? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    private val fontsChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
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

    private val klipySettingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            mainHandler.post { klipyPanel?.refresh() }
        }
    }

    private val keyboardSettingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Settings are read on demand when sending text as an image.
        }
    }

    override fun onCreate() {
        super.onCreate()
        fontRepository = FontRepository.get(this)
        fontRepository.addListener(this)
        PredictionSettings.load(this)
        try {
            registerReceiver(fontsChangedReceiver, IntentFilter(FontRepository.ACTION_FONTS_CHANGED), RECEIVER_NOT_EXPORTED)
            registerReceiver(predictionSettingsReceiver, IntentFilter(PredictionSettings.ACTION_SETTINGS_CHANGED), RECEIVER_NOT_EXPORTED)
            registerReceiver(learnedWordsReceiver, IntentFilter(PredictionProvider.ACTION_LEARNED_WORDS_CHANGED), RECEIVER_NOT_EXPORTED)
            registerReceiver(klipySettingsReceiver, IntentFilter(KlipySettings.ACTION_CHANGED), RECEIVER_NOT_EXPORTED)
            registerReceiver(keyboardSettingsReceiver, IntentFilter(KeyboardSettings.ACTION_CHANGED), RECEIVER_NOT_EXPORTED)
        } catch (e: Exception) {
            android.util.Log.w(TAG, "registerReceiver failed", e)
        }
    }

    override fun onCreateInputView(): View {
        fontRepository.reload()
        val theme = ThemeRepository.current()
        val kbHeight = keyboardHeight()

        suggestionStrip = SuggestionStripView(this).apply {
            setTheme(theme)
            setTypeface(fontRepository.getActiveTypeface())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            onMenuClick = { toggleToolbar() }
            onMediaClick = { openPanel(PANEL_MEDIA) }
            onSlotClick = { predictionController?.onSlotTap(it) }
            onPillClick = { predictionController?.onReplacementPillTap() }
            onStyleSelected = { style ->
                activeStyle = style
                fontRepository.setOutputStyle(fontRepository.getActiveName(), style)
                predictionController?.reset()
            }
            onSendAsImageClick = { sendTextAsImage() }
            onOpenEmojiClick = { openPanel(PANEL_EMOJI) }
            onOpenAltClick = { openPanel(PANEL_ALT) }
            onOpenFontPickerClick = { onOpenFontPicker() }
            onOpenSettingsClick = { openKeyboardSettings() }
            onToggleStylesClick = { toggleStyleChooser() }
        }
        predictionController = PredictionController(this, suggestionStrip)
        PredictionProvider.get(this.applicationContext)

        keyboardView = KeyboardView(this).apply {
            this.listener = this@AtriaImeService
            setTheme(theme)
            setKeyTypeface(fontRepository.getActiveTypeface())
            setSpaceLabel(fontRepository.getActiveName())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, kbHeight)
            hapticsEnabled = true
        }

        panelHost = FrameLayout(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, kbHeight)
        }
        bottomSpacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0)
        }

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.keyboardBackground)
            addView(suggestionStrip)
            addView(panelHost)
            addView(keyboardView)
            addView(bottomSpacer)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            bottomSpacer.layoutParams.height = navBottom
            bottomSpacer.requestLayout()
            insets
        }

        applyFont(fontRepository.getActiveEntry())
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (!::keyboardView.isInitialized) return
        closePanel()
        fontRepository.reload()
        applyFont(fontRepository.getActiveEntry())
        keyboardView.syncEditorInfo(info)
        PredictionSettings.load(this)
        if (activeStyle == UnicodeStyle.NORMAL) predictionController?.reset()
        else predictionController?.clearForStyledMode()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (::keyboardView.isInitialized) {
            closePanel()
            keyboardView.setKeyboardMode(KeyboardMode.LETTERS)
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int,
        newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (!::keyboardView.isInitialized) return
        if (activeStyle != UnicodeStyle.NORMAL) return
        predictionController?.onSelectionUpdated(newSelStart, newSelEnd)
        if (keyboardView.getMode() != KeyboardMode.LETTERS) return
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo ?: return
        val inputType = info.inputType
        if ((inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return
        val capsMode = info.initialCapsMode
        if (capsMode == 0) return
        val shouldShift = shouldAutoCapitalize(info, newSelStart)
        if (shouldShift && !keyboardView.isShifted() && !keyboardView.isCapsLocked()) {
            keyboardView.setShifted(true, caps = false)
        } else if (!shouldShift && keyboardView.isShifted() && !keyboardView.isCapsLocked()) {
            keyboardView.setShifted(false, caps = false)
        }
    }

    private fun shouldAutoCapitalize(info: EditorInfo, cursorPos: Int): Boolean {
        val inputType = info.inputType
        if ((inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        val variation = inputType and InputType.TYPE_MASK_VARIATION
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
        val before = try {
            currentInputConnection?.getTextBeforeCursor(100, 0)?.toString() ?: return true
        } catch (_: Throwable) {
            return false
        }
        if (before.isEmpty()) return true
        var i = before.length - 1
        while (i >= 0 && before[i].isWhitespace() && before[i] != '\n') i--
        if (i < 0) return true
        val c = before[i]
        if (c == '.' || c == '!' || c == '?' || c == '\n') {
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
            ctrl?.clearForStyledMode()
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
        if (activeStyle == UnicodeStyle.NORMAL && ctrl != null && ctrl.onBackspace()) {
            postReevaluateAutoCap()
            return
        }
        val selected = try { ic.getSelectedText(0) } catch (_: Throwable) { null }
        if (selected != null && selected.isNotEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
        postReevaluateAutoCap()
    }

    override fun onEnter() {
        if (activeStyle == UnicodeStyle.NORMAL) {
            predictionController?.onEnter { performEnterAction() } ?: performEnterAction()
        } else {
            performEnterAction()
        }
    }

    private fun performEnterAction() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val flagNoEnter = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        val isMultiLine = ((info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val shouldAction = !flagNoEnter && !isMultiLine &&
            action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
        if (shouldAction) ic.performEditorAction(action) else ic.commitText("\n", 1)
    }

    override fun onSpace() {
        val ic = currentInputConnection ?: return
        if (activeStyle != UnicodeStyle.NORMAL) {
            ic.commitText(" ", 1)
        } else {
            predictionController?.onSpace() ?: ic.commitText(" ", 1)
        }
        postReevaluateAutoCap()
    }

    override fun onShiftChanged(shifted: Boolean, capsLocked: Boolean) {}
    override fun onModeChanged(mode: KeyboardMode) {}

    override fun onSwitchFont() {
        val entry = fontRepository.cycleNext()
        applyFont(entry)
        mainHandler.post {
            Toast.makeText(this, "Font: ${entry.displayName}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onOpenFontPicker() {
        try {
            val intent = Intent(this, com.atria.board.settings.MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(com.atria.board.settings.MainActivity.EXTRA_OPEN_FONT_PICKER, true)
            }
            startActivity(intent)
        } catch (_: Exception) {
            onSwitchFont()
        }
    }

    override fun onCommaLongPress() {
        // One-second hold on the comma key opens the emoji panel.
        openPanel(PANEL_EMOJI)
    }

    override fun onOpenSettings() = openKeyboardSettings()

    override fun onOpenEmojiPanel() = openPanel(PANEL_EMOJI)
    override fun onOpenMediaPanel() = openPanel(PANEL_MEDIA)
    override fun onOpenToolbar() {
        suggestionStrip.toggleToolbar()
    }
    override fun onSendAsImage() = sendTextAsImage()
    override fun onToggleStyles() = suggestionStrip.toggleStyleChooser()

    private fun maybeAutoUnshiftAfterChar() = postReevaluateAutoCap()

    private fun postReevaluateAutoCap() {
        if (!::keyboardView.isInitialized) return
        if (keyboardView.getMode() != KeyboardMode.LETTERS) return
        if (keyboardView.isCapsLocked()) return
        mainHandler.post {
            val info = currentInputEditorInfo ?: return@post
            val before = try { currentInputConnection?.getTextBeforeCursor(200, 0) } catch (_: Throwable) { null }
            val should = shouldAutoCapitalize(info, before?.length ?: 0)
            if (should && !keyboardView.isShifted()) keyboardView.setShifted(true, caps = false)
            else if (!should && keyboardView.isShifted()) keyboardView.setShifted(false, caps = false)
        }
    }

    private fun openKeyboardSettings() {
        try {
            startActivity(Intent(this, com.atria.board.settings.MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Exception) { }
    }

    override fun onFontChanged(entry: com.atria.board.font.FontEntry) = refreshFromRepository()

    private fun refreshFromRepository() {
        if (!::fontRepository.isInitialized) return
        fontRepository.reload()
        val entry = fontRepository.getActiveEntry()
        mainHandler.post {
            if (::keyboardView.isInitialized) applyFont(entry)
        }
    }

    private fun applyFont(entry: com.atria.board.font.FontEntry) {
        if (!::keyboardView.isInitialized) return
        keyboardView.setKeyTypeface(entry.typeface)
        keyboardView.setSpaceLabel(entry.displayName)
        suggestionStrip.setTypeface(entry.typeface)
        activeStyle = fontRepository.getOutputStyle(entry.name)
        suggestionStrip.setActiveStyle(activeStyle)
        if (activeStyle != UnicodeStyle.NORMAL) predictionController?.clearForStyledMode()
        else predictionController?.reset()
    }

    // --- Panels ---

    private fun ensurePanels() {
        if (emojiPanel == null) {
            emojiPanel = EmojiPanelView(this).apply {
                onEmoji = { currentInputConnection?.commitText(it, 1) }
                onBackspace = { this@AtriaImeService.onBackspace() }
                onSwitchToAlt = { openPanel(PANEL_ALT) }
                onClose = { closePanel() }
            }
        }
        if (altPanel == null) {
            altPanel = AltCodesPanelView(this).apply {
                onSymbol = { currentInputConnection?.commitText(it, 1) }
                onBackspace = { this@AtriaImeService.onBackspace() }
                onSwitchToEmoji = { openPanel(PANEL_EMOJI) }
                onClose = { closePanel() }
            }
        }
        if (klipyPanel == null) {
            klipyPanel = KlipyMediaPanelView(this).apply {
                onItem = { commitKlipyItem(it) }
                onBackspace = { this@AtriaImeService.onBackspace() }
                onSwitchToEmoji = { openPanel(PANEL_EMOJI) }
                onSwitchToAltRequested = { openPanel(PANEL_ALT) }
                onClose = { closePanel() }
            }
        }
    }

    private fun openPanel(which: Int) {
        if (!::panelHost.isInitialized) return
        ensurePanels()
        suggestionStrip.hideToolbar()
        suggestionStrip.hideStyleChooser()
        val panel = when (which) {
            PANEL_EMOJI -> emojiPanel!!.also { it.refreshRecents() }
            PANEL_ALT -> altPanel!!
            PANEL_MEDIA -> klipyPanel!!.also { it.refresh() }
            else -> return
        }
        keyboardView.visibility = View.GONE
        panelHost.removeAllViews()
        panelHost.addView(panel, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        panelHost.visibility = View.VISIBLE
    }

    private fun closePanel() {
        if (!::panelHost.isInitialized) return
        panelHost.visibility = View.GONE
        panelHost.removeAllViews()
        keyboardView.visibility = View.VISIBLE
    }

    private fun commitKlipyItem(item: KlipyItem) {
        val ic = currentInputConnection ?: return
        val accepts = currentInputEditorInfo?.contentMimeTypes?.any {
            it.equals(item.mime, ignoreCase = true) || it.equals("image/*", ignoreCase = true)
        } == true
        if (!accepts) {
            toast("This app does not accept ${item.mime}")
            return
        }
        Thread {
            val bytes = KlipyRepository.downloadBytes(item.mediaUrl)
            if (bytes == null) {
                toast("Could not download this item")
                return@Thread
            }
            val ext = when (item.mime) {
                "image/webp" -> "webp"
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                else -> "gif"
            }
            val safe = item.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(60)
            val file = File(cacheDir, "klipy/$safe.$ext")
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val contentInfo = InputContentInfo(uri, ClipDescription("KLIPY", arrayOf(item.mime)))
            mainHandler.post {
                val ok = try {
                    ic.commitContent(contentInfo, InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
                } catch (_: Throwable) {
                    false
                }
                if (!ok) toast("This app could not accept the image")
            }
        }.start()
    }

    private fun toast(message: String) {
        mainHandler.post { Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
    }

    private fun sendTextAsImage() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val acceptsPng = info?.contentMimeTypes?.any { it.equals("image/png", ignoreCase = true) } == true
        if (!acceptsPng) {
            toast("This app does not accept images")
            return
        }
        val raw = try { ic.getTextBeforeCursor(500, 0)?.toString() ?: "" } catch (_: Throwable) { "" }
        val text = raw.takeLast(500)
        if (text.isBlank()) {
            toast("No text to send")
            return
        }
        val replace = KeyboardSettings.replaceTextWithImage(this)
        val restore = if (activeStyle != UnicodeStyle.NORMAL) activeStyle.convert(text) else text
        if (activeStyle == UnicodeStyle.NORMAL) predictionController?.reset()
        else predictionController?.clearForStyledMode()
        if (replace) ic.deleteSurroundingText(text.length, 0)

        val outFile = File(cacheDir, "images/atria_text.png")
        val theme = ThemeRepository.current()
        val uri = TextImageRenderer.renderToPng(
            context = this,
            text = text,
            typeface = fontRepository.getActiveTypeface(),
            textColor = theme.keyText,
            outFile = outFile
        )
        val contentInfo = InputContentInfo(
            uri,
            ClipDescription("Atria text image", arrayOf("image/png"))
        )
        val ok = try {
            ic.commitContent(contentInfo, InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
        } catch (_: Throwable) {
            false
        }
        if (!ok) {
            if (replace) ic.commitText(restore, 1)
            toast("This app could not accept the image")
        }
    }

    private fun keyboardHeight(): Int {
        val density = resources.displayMetrics.density
        val preferred = (260 * density).toInt()
        val max = (resources.displayMetrics.heightPixels * 0.42f).toInt()
        return preferred.coerceAtMost(max).coerceAtLeast((200 * density).toInt())
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override val hostContext: Context get() = applicationContext
    override fun predictionInputConnection(): android.view.inputmethod.InputConnection? =
        super.getCurrentInputConnection()
    override fun predictionEditorInfo(): EditorInfo? = super.getCurrentInputEditorInfo()

    override fun onPredictionEvent(event: ImeEvent) = ImeEventLog.append(applicationContext, event)

    override fun onDestroy() {
        try {
            unregisterReceiver(fontsChangedReceiver)
            unregisterReceiver(predictionSettingsReceiver)
            unregisterReceiver(learnedWordsReceiver)
            unregisterReceiver(klipySettingsReceiver)
            unregisterReceiver(keyboardSettingsReceiver)
        } catch (_: Exception) { }
        if (::fontRepository.isInitialized) fontRepository.removeListener(this)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AtriaIme"
        private const val PANEL_EMOJI = 1
        private const val PANEL_ALT = 2
        private const val PANEL_MEDIA = 3
    }
}
