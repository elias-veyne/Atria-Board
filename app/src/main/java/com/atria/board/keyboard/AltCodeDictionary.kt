package com.atria.board.keyboard

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * ALT / decimal-code symbol dictionary from ALT-Code-Gboard-Dictionary
 * (Unlicense, public domain), bundled as app/src/main/assets/alt_codes.txt.
 */
class AltCodeDictionary private constructor(entries: List<Pair<String, String>>) {

    val entries: List<Pair<String, String>> = entries
    private val byCode: Map<String, String> = entries.toMap()

    fun lookup(code: String): String? = byCode[code.trim().removePrefix("alt").removePrefix("#")]

    fun search(query: String): List<Pair<String, String>> {
        val q = query.trim()
        if (q.isEmpty()) return entries
        return entries.filter { (code, symbol) ->
            code.contains(q, ignoreCase = true) || symbol.contains(q, ignoreCase = true)
        }
    }

    companion object {
        private const val TAG = "AtriaAltDict"
        private const val ASSET = "alt_codes.txt"

        @Volatile
        private var instance: AltCodeDictionary? = null

        fun get(context: Context): AltCodeDictionary = instance ?: synchronized(this) {
            instance ?: load(context.applicationContext).also { instance = it }
        }

        private fun load(context: Context): AltCodeDictionary {
            val list = ArrayList<Pair<String, String>>(2048)
            try {
                context.assets.open(ASSET).use { input ->
                    BufferedReader(InputStreamReader(input, Charsets.UTF_8)).useLines { lines ->
                        for (line in lines) {
                            if (line.isBlank() || line.startsWith("#")) continue
                            val parts = line.split('\t', limit = 2)
                            if (parts.size != 2) continue
                            val code = parts[0].trim()
                            val symbol = if (parts[1].trim() == "spc") " " else parts[1].trim()
                            if (code.isEmpty() || symbol.isEmpty()) continue
                            list.add(code to symbol)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load $ASSET", e)
            }
            Log.d(TAG, "loaded ${list.size} ALT code entries")
            return AltCodeDictionary(list)
        }
    }
}
