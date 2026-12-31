package com.atria.board.prediction

import kotlin.math.min

class KotlinPredictionEngine(
    data: DictionaryData,
    private val userDictionary: UserDictionary
) : PredictionEngine {

    private val words = data.words
    private val freqs = data.frequencies
    private val wordIndex = HashMap<String, Int>(data.words.size)
    private val bigrams = HashMap<Long, Int>(data.bigrams.size)

    // Lexicographically sorted for O(log n) prefix range lookup.
    private val sortedOrder: IntArray

    init {
        for (i in words.indices) wordIndex[words[i]] = i
        for ((a, b, c) in data.bigrams) bigrams[key(a, b)] = c
        sortedOrder = words.indices.sortedBy { words[it] }.toIntArray()
    }

    override val isNative: Boolean get() = false

    private fun key(a: Int, b: Int): Long = (a.toLong() shl 16) or b.toLong()

    private fun scoreOf(word: String, baseFreq: Int): Long {
        val learned = userDictionary.wordCounts()[word] ?: 0
        return baseFreq.toLong() + learned.toLong() * 10_000_000L
    }

    override fun suggestForWord(prefix: String): List<String> {
        val p = UserDictionary.normalize(prefix) ?: return emptyList()
        val start = lowerBound(p)
        val candidates = ArrayList<Pair<String, Long>>()
        var i = start
        val limit = min(words.size, start + 3000)
        while (i < limit) {
            val idx = sortedOrder[i]
            val w = words[idx]
            if (!w.startsWith(p)) break
            candidates.add(w to scoreOf(w, freqs[idx]))
            i++
        }
        // Include learned words not present in the base dictionary.
        for ((w, c) in userDictionary.wordCounts()) {
            if (w.startsWith(p) && !wordIndex.containsKey(w)) {
                candidates.add(w to c.toLong() * 10_000_000L)
            }
        }
        if (candidates.isEmpty()) return emptyList()
        return candidates
            .sortedByDescending { it.second }
            .take(3)
            .map { it.first }
    }

    private fun lowerBound(prefix: String): Int {
        var lo = 0
        var hi = sortedOrder.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (words[sortedOrder[mid]] < prefix) lo = mid + 1 else hi = mid
        }
        return lo
    }

    override fun suggestNext(prevWords: List<String>): List<String> {
        val last = UserDictionary.normalize(prevWords.lastOrNull() ?: "") ?: return topFrequent(3)
        val lastIdx = wordIndex[last]
        val scores = HashMap<String, Long>()

        if (lastIdx != null) {
            for ((k, cnt) in bigrams) {
                if ((k ushr 16).toInt() == lastIdx) {
                    val w2 = (k and 0xFFFF).toInt()
                    scores[words[w2]] = (scores[words[w2]] ?: 0L) + cnt.toLong() * 1000L
                }
            }
        }
        for ((w, cnt) in userDictionary.transitionCounts()[last].orEmpty()) {
            scores[w] = (scores[w] ?: 0L) + cnt.toLong() * 10_000_000L
        }
        if (scores.isEmpty()) return topFrequent(3, exclude = last)

        val result = scores.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .filter { it != last }
            .take(3)
            .toMutableList()
        if (result.size < 3) {
            for (w in topFrequent(6, exclude = last)) {
                if (result.size >= 3) break
                if (w !in result) result.add(w)
            }
        }
        return result
    }

    private fun topFrequent(n: Int, exclude: String = ""): List<String> {
        val out = ArrayList<String>(n)
        for (i in words.indices) {
            val w = words[i]
            if (w == exclude) continue
            out.add(w)
            if (out.size >= n) break
        }
        return out
    }

    override fun isKnownWord(word: String): Boolean {
        val w = UserDictionary.normalize(word) ?: return false
        return wordIndex.containsKey(w) || userDictionary.isLearned(w)
    }

    override fun learn(word: String) {
        userDictionary.learn(word)
    }

    override fun learnTransition(prev: String, next: String) {
        userDictionary.learnTransition(prev, next)
    }

    override fun correct(word: String): String? {
        val w = UserDictionary.normalize(word) ?: return null
        if (w.length < 3 || isKnownWord(w)) return null

        // Edit distance 1 via candidate generation (fast).
        var best: String? = null
        var bestScore = Long.MIN_VALUE
        val alphabet = "abcdefghijklmnopqrstuvwxyz"
        val seen = HashSet<String>()
        fun consider(cand: String, dist: Int) {
            if (cand == w || !seen.add(cand)) return
            if (!isKnownWord(cand)) return
            val base = wordIndex[cand]?.let { freqs[it] } ?: 0
            if (dist == 1 && base < 50 && !userDictionary.isLearned(cand)) return
            if (dist == 2 && (base < 5000 || w.length < 5)) return
            val s = scoreOf(cand, base) - dist * 1_000_000L
            if (s > bestScore) {
                bestScore = s
                best = cand
            }
        }

        // Deletions
        for (i in w.indices) consider(w.substring(0, i) + w.substring(i + 1), 1)
        // Transpositions
        for (i in 0 until w.length - 1) {
            consider(w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2), 1)
        }
        // Substitutions
        for (i in w.indices) {
            for (c in alphabet) consider(w.substring(0, i) + c + w.substring(i + 1), 1)
        }
        // Insertions
        for (i in 0..w.length) {
            for (c in alphabet) consider(w.substring(0, i) + c + w.substring(i), 1)
        }
        if (best != null) return best

        // Edit distance 2 via bounded length-bucket scan.
        val candidates = ArrayList<Pair<String, Long>>()
        for (i in words.indices) {
            val cand = words[i]
            if (cand.length < w.length - 2 || cand.length > w.length + 2) continue
            if (freqs[i] < 5000 || w.length < 5) continue
            if (damerauLevenshteinBounded(w, cand, 2) <= 2) {
                candidates.add(cand to scoreOf(cand, freqs[i]) - 2_000_000L)
            }
        }
        return candidates.maxByOrNull { it.second }?.first
    }

    private fun damerauLevenshteinBounded(a: String, b: String, max: Int): Int {
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > max) return max + 1
        val prev2 = IntArray(lb + 1)
        val prev = IntArray(lb + 1) { it }
        val curr = IntArray(lb + 1)
        for (i in 1..la) {
            curr[0] = i
            var rowMin = curr[0]
            for (j in 1..lb) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = min(min(prev[j] + 1, curr[j - 1] + 1), prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    v = min(v, prev2[j - 2] + 1)
                }
                curr[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > max) return max + 1
            System.arraycopy(prev, 0, prev2, 0, lb + 1)
            System.arraycopy(curr, 0, prev, 0, lb + 1)
        }
        return prev[lb]
    }
}
