package com.atria.board.keyboard

interface KeyboardListener {
    fun onCharacter(text: String)
    fun onBackspace()
    fun onEnter()
    fun onSpace()
    fun onShiftChanged(shifted: Boolean, capsLocked: Boolean)
    fun onModeChanged(mode: KeyboardMode)
    fun onSwitchFont()
    fun onOpenFontPicker()
    fun onCommaLongPress()
    fun onOpenSettings()
    fun onOpenEmojiPanel()
    fun onOpenMediaPanel()
    fun onOpenToolbar()
    fun onSendAsImage()
    fun onToggleStyles()
}
