package com.atria.board.ime

import android.content.Context
import java.io.File

object ImeEventLog {
    private const val FILE_NAME = "ime_events.log"
    private const val MAX_EVENTS = 30
    private const val MAX_LINE = 600

    fun append(context: Context, event: ImeEvent) {
        try {
            val f = File(context.filesDir, FILE_NAME)
            val lines = if (f.exists()) f.readLines().takeLast(MAX_EVENTS - 1) else emptyList()
            val line = event.format().take(MAX_LINE)
            f.writeText((lines + line).joinToString("\n", postfix = "\n"))
        } catch (_: Exception) {
        }
    }

    fun read(context: Context): List<String> {
        return try {
            val f = File(context.filesDir, FILE_NAME)
            if (f.exists()) f.readLines().takeLast(MAX_EVENTS) else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }
}
