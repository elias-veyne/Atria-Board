package com.atria.board

import android.app.Application
import com.atria.board.font.FontRepository
import com.atria.board.prediction.PredictionProvider
import com.atria.board.settings.PredictionSettings
import kotlin.concurrent.thread

class AtriaBoardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Warm up font repository so Typeface cache is ready before IME starts.
        FontRepository.get(this)
        PredictionSettings.load(this)
        // Load dictionary + native engine off the main thread.
        thread(name = "atria-engine-init", priority = Thread.MIN_PRIORITY) {
            PredictionProvider.get(this)
        }
    }
}
