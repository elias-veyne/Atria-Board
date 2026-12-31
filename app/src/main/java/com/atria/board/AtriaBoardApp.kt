package com.atria.board

import android.app.Application
import com.atria.board.font.FontRepository

class AtriaBoardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Warm up font repository so Typeface cache is ready before IME starts.
        FontRepository.get(this)
    }
}
