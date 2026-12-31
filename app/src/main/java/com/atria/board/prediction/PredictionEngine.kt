package com.atria.board.prediction

interface PredictionEngine {
    fun suggestNext(prevWords: List<String>): List<String>
    fun suggestForWord(prefix: String): List<String>
    fun isKnownWord(word: String): Boolean
    fun correct(word: String): String?
    fun learn(word: String)
    fun learnTransition(prev: String, next: String) = Unit
    fun close() = Unit
    val isNative: Boolean get() = false
}

data class DictionaryData(
    val words: List<String>,
    val frequencies: IntArray,
    val bigrams: List<Triple<Int, Int, Int>>
) {
    companion object {
        const val MAGIC = 0x42525441 // "ATRB" little-endian
        const val VERSION = 1
    }
}

object DictionaryLoader {
    fun load(bytes: ByteArray): DictionaryData {
        if (bytes.size < 16) throw IllegalArgumentException("dictionary too small")
        val buf = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val magic = buf.int
        if (magic != DictionaryData.MAGIC) throw IllegalArgumentException("bad magic")
        val version = buf.int
        if (version != DictionaryData.VERSION) throw IllegalArgumentException("bad version")
        val wordCount = buf.int
        val bigramCount = buf.int
        require(wordCount in 0..65535) { "bad word count" }
        require(bigramCount in 0..500000) { "bad bigram count" }

        val words = ArrayList<String>(wordCount)
        val freqs = IntArray(wordCount)
        for (i in 0 until wordCount) {
            freqs[i] = buf.int
            val len = buf.get().toInt() and 0xFF
            val arr = ByteArray(len)
            buf.get(arr)
            words.add(String(arr, Charsets.US_ASCII))
        }
        val bigrams = ArrayList<Triple<Int, Int, Int>>(bigramCount)
        for (i in 0 until bigramCount) {
            val w1 = buf.short.toInt() and 0xFFFF
            val w2 = buf.short.toInt() and 0xFFFF
            val cnt = buf.int
            if (w1 < wordCount && w2 < wordCount) {
                bigrams.add(Triple(w1, w2, cnt))
            }
        }
        return DictionaryData(words, freqs, bigrams)
    }
}
