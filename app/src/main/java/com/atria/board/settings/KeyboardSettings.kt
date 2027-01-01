package com.atria.board.settings

import android.content.Context
import android.content.Intent
import java.io.File

/** Miscellaneous keyboard behaviour toggles. */
object KeyboardSettings {
    const val ACTION_CHANGED = "com.atria.board.KEYBOARD_SETTINGS_CHANGED"
    private const val FILE_NAME = "keyboard_settings.txt"

    private const val REPLACE_IMAGE = "replace_text_with_image"

    @Volatile
    private var cached: Map<String, String>? = null

    @Synchronized
    private fun read(context: Context): Map<String, String> {
        cached?.let { return it }
        val map = HashMap<String, String>()
        try {
            val f = File(context.filesDir, FILE_NAME)
            if (f.isFile) {
                for (line in f.readLines()) {
                    val idx = line.indexOf('=')
                    if (idx > 0) map[line.substring(0, idx)] = line.substring(idx + 1)
                }
            }
        } catch (_: Exception) { }
        cached = map
        return map
    }

    fun replaceTextWithImage(context: Context): Boolean =
        read(context)[REPLACE_IMAGE] == "1"

    @Synchronized
    fun setReplaceTextWithImage(context: Context, enabled: Boolean) {
        val map = read(context).toMutableMap()
        map[REPLACE_IMAGE] = if (enabled) "1" else "0"
        cached = map
        try {
            File(context.filesDir, FILE_NAME).writeText(
                map.entries.joinToString("\n") { "${it.key}=${it.value}" } + "\n"
            )
        } catch (_: Exception) { }
        try {
            context.sendBroadcast(Intent(ACTION_CHANGED).setPackage(context.packageName))
        } catch (_: Exception) { }
    }
}
