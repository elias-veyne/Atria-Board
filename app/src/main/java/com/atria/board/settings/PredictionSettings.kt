package com.atria.board.settings

import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.File

object PredictionSettings {
    private const val TAG = "AtriaPredSettings"
    const val ACTION_SETTINGS_CHANGED = "com.atria.board.PREDICTION_SETTINGS_CHANGED"
    private const val FILE_NAME = "prediction_settings.txt"

    @Volatile
    private var predictionsEnabled: Boolean = true

    @Volatile
    private var flagUnknownWords: Boolean = true

    @Volatile
    private var overrideNoSuggestions: Boolean = false

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    @Synchronized
    fun load(context: Context) {
        try {
            val f = file(context)
            if (f.exists()) {
                val lines = f.readLines()
                predictionsEnabled = lines.getOrNull(0)?.trim() != "0"
                flagUnknownWords = lines.getOrNull(1)?.trim() != "0"
                overrideNoSuggestions = lines.getOrNull(2)?.trim() != "0"
            }
        } catch (e: Exception) {
            Log.w(TAG, "load failed", e)
        }
    }

    fun predictionsEnabled(context: Context): Boolean {
        load(context)
        return predictionsEnabled
    }

    fun flagUnknownWords(context: Context): Boolean {
        load(context)
        return flagUnknownWords
    }

    fun overrideNoSuggestions(context: Context): Boolean {
        load(context)
        return overrideNoSuggestions
    }

    @Synchronized
    fun setPredictionsEnabled(context: Context, enabled: Boolean) {
        load(context)
        predictionsEnabled = enabled
        persist(context)
        notifyChanged(context)
    }

    @Synchronized
    fun setFlagUnknownWords(context: Context, enabled: Boolean) {
        load(context)
        flagUnknownWords = enabled
        persist(context)
        notifyChanged(context)
    }

    @Synchronized
    fun setOverrideNoSuggestions(context: Context, enabled: Boolean) {
        load(context)
        overrideNoSuggestions = enabled
        persist(context)
        notifyChanged(context)
    }

    private fun persist(context: Context) {
        try {
            file(context).writeText(
                (if (predictionsEnabled) "1" else "0") + "\n" +
                    (if (flagUnknownWords) "1" else "0") + "\n" +
                    (if (overrideNoSuggestions) "1" else "0") + "\n"
            )
        } catch (e: Exception) {
            Log.w(TAG, "persist failed", e)
        }
    }

    private fun notifyChanged(context: Context) {
        try {
            context.sendBroadcast(Intent(ACTION_SETTINGS_CHANGED).setPackage(context.packageName))
        } catch (e: Exception) {
            Log.w(TAG, "broadcast failed", e)
        }
    }
}
