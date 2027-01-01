package com.atria.board.prediction

import android.content.Context
import android.util.Log
import java.io.File
import java.util.concurrent.Executors

/**
 * On-device user dictionary. Never leaves the device.
 * Persists learned words and observed word transitions so both the native and
 * Kotlin engines share the same data across IME restarts.
 */
class UserDictionary(context: Context) {

    private val file = File(context.filesDir, "learned_words.txt")

    @Volatile
    private var words: MutableMap<String, Int> = HashMap()

    @Volatile
    private var transitions: MutableMap<String, MutableMap<String, Int>> = HashMap()

    private val saveExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "atria-userdict-save").apply { isDaemon = true }
    }

    @Volatile
    private var saveScheduled = false

    init {
        load()
    }

    @Synchronized
    private fun load() {
        words = HashMap()
        transitions = HashMap()
        if (!file.exists()) return
        try {
            file.readLines().forEach { line ->
                val parts = line.split('\t')
                when (parts.size) {
                    2 -> {
                        val w = parts[0]
                        val c = parts[1].toIntOrNull() ?: return@forEach
                        words[w] = c
                    }
                    3 -> {
                        val a = parts[0]
                        val b = parts[1]
                        val c = parts[2].toIntOrNull() ?: return@forEach
                        transitions.getOrPut(a) { HashMap() }[b] = c
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "load failed", e)
        }
    }

    /** Coalesced off-main-thread persistence; avoids disk I/O on the IME UI thread. */
    @Synchronized
    private fun scheduleSave() {
        if (saveScheduled) return
        saveScheduled = true
        saveExecutor.execute {
            try {
                Thread.sleep(150)
                val snapshot = snapshotText()
                saveScheduled = false
                file.writeText(snapshot)
            } catch (e: Exception) {
                saveScheduled = false
                Log.w(TAG, "save failed", e)
            }
        }
    }

    @Synchronized
    private fun snapshotText(): String {
        val sb = StringBuilder()
        for ((w, c) in words) sb.append(w).append('\t').append(c).append('\n')
        for ((a, next) in transitions) {
            for ((b, c) in next) sb.append(a).append('\t').append(b).append('\t').append(c).append('\n')
        }
        return sb.toString()
    }

    @Synchronized
    fun learn(word: String): Int {
        val w = normalize(word) ?: return 0
        val count = (words[w] ?: 0) + 1
        words[w] = count
        scheduleSave()
        return count
    }

    @Synchronized
    fun learnTransition(prev: String, next: String) {
        val a = normalize(prev) ?: return
        val b = normalize(next) ?: return
        val map = transitions.getOrPut(a) { HashMap() }
        map[b] = (map[b] ?: 0) + 1
        scheduleSave()
    }

    fun wordCounts(): Map<String, Int> = words.toMap()

    fun transitionCounts(): Map<String, Map<String, Int>> =
        transitions.mapValues { it.value.toMap() }

    @Synchronized
    fun deleteWord(word: String): Boolean {
        val removed = words.remove(word) != null || transitions.remove(word) != null
        if (removed) scheduleSave()
        return removed
    }

    @Synchronized
    fun clearAll() {
        words.clear()
        transitions.clear()
        scheduleSave()
    }

    fun isLearned(word: String): Boolean = words.containsKey(normalize(word))

    companion object {
        private const val TAG = "AtriaUserDict"
        fun normalize(word: String): String? {
            val lower = word.lowercase().trim()
            if (lower.isEmpty() || lower.length > 32) return null
            if (!lower.all { it in 'a'..'z' }) return null
            return lower
        }
    }
}
