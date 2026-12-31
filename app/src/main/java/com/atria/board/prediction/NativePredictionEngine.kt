package com.atria.board.prediction

import android.util.Log

class NativePredictionEngine(
    dictionaryBytes: ByteArray,
    private val userDictionary: UserDictionary
) : PredictionEngine {

    private var handle: Long

    init {
        handle = nativeCreate(dictionaryBytes)
        if (handle == 0L) throw IllegalStateException("nativeCreate returned 0")
        // Replay persisted learned data into the native engine.
        for ((w, _) in userDictionary.wordCounts()) nativeLearn(handle, w)
        for ((a, next) in userDictionary.transitionCounts()) {
            for ((b, _) in next) nativeLearnTransition(handle, a, b)
        }
        Log.d(TAG, "native engine created handle=$handle")
    }

    override val isNative: Boolean get() = true

    override fun suggestNext(prevWords: List<String>): List<String> =
        nativeSuggestNext(handle, prevWords.toTypedArray()).toList()

    override fun suggestForWord(prefix: String): List<String> =
        nativeSuggestForWord(handle, prefix).toList()

    override fun isKnownWord(word: String): Boolean = nativeIsKnownWord(handle, word)

    override fun correct(word: String): String? = nativeCorrect(handle, word)

    override fun learn(word: String) {
        userDictionary.learn(word)
        nativeLearn(handle, word)
    }

    override fun learnTransition(prev: String, next: String) {
        userDictionary.learnTransition(prev, next)
        nativeLearnTransition(handle, prev, next)
    }

    override fun close() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    protected fun finalize() {
        close()
    }

    companion object {
        private const val TAG = "AtriaNativeEngine"

        @JvmStatic
        private external fun nativeCreate(data: ByteArray): Long

        @JvmStatic
        private external fun nativeDestroy(handle: Long)

        @JvmStatic
        private external fun nativeSuggestNext(handle: Long, prevWords: Array<String>): Array<String>

        @JvmStatic
        private external fun nativeSuggestForWord(handle: Long, prefix: String): Array<String>

        @JvmStatic
        private external fun nativeIsKnownWord(handle: Long, word: String): Boolean

        @JvmStatic
        private external fun nativeCorrect(handle: Long, word: String): String?

        @JvmStatic
        private external fun nativeLearn(handle: Long, word: String)

        @JvmStatic
        private external fun nativeLearnTransition(handle: Long, prev: String, next: String)
    }
}
