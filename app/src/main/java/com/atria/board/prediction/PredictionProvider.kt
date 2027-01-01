package com.atria.board.prediction

import android.content.Context
import android.content.Intent
import android.util.Log
import kotlin.concurrent.thread

object PredictionProvider {

    private const val TAG = "AtriaPrediction"
    private const val ASSET = "prediction_dict.bin"
    private const val LIB = "atria_prediction"
    const val ACTION_LEARNED_WORDS_CHANGED = "com.atria.board.LEARNED_WORDS_CHANGED"

    @Volatile
    private var engine: PredictionEngine? = null

    @Volatile
    lateinit var userDictionary: UserDictionary
        private set

    @Synchronized
    fun get(context: Context): PredictionEngine {
        engine?.let { return it }
        val app = context.applicationContext
        userDictionary = UserDictionary(app)
        val bytes = try {
            app.assets.open(ASSET).use { it.readBytes() }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load dictionary asset", e)
            ByteArray(0)
        }
        val created = try {
            System.loadLibrary(LIB)
            val native = NativePredictionEngine(bytes, userDictionary)
            Log.d(TAG, "Using Rust native prediction engine")
            native
        } catch (e: Throwable) {
            Log.w(TAG, "Native engine unavailable, using Kotlin fallback", e)
            val data = try {
                DictionaryLoader.load(bytes)
            } catch (parseError: Exception) {
                Log.e(TAG, "Failed to parse dictionary asset", parseError)
                DictionaryData(emptyList(), IntArray(0), emptyList())
            }
            KotlinPredictionEngine(data, userDictionary)
        }
        engine = created
        return created
    }

    fun isNative(): Boolean = engine?.isNative == true

    data class DictionaryCounts(val words: Int, val bigrams: Int, val bytes: Long)

    fun dictionaryCounts(context: Context): DictionaryCounts {
        return try {
            val app = context.applicationContext
            val asset = app.assets.openFd(ASSET)
            val size = asset.length
            asset.close()
            val header = ByteArray(16)
            app.assets.open(ASSET).use { it.read(header) }
            val buf = java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val magic = buf.int
            buf.int // version
            val words = buf.int
            val bigrams = buf.int
            if (magic == DictionaryData.MAGIC) DictionaryCounts(words, bigrams, size)
            else DictionaryCounts(0, 0, size)
        } catch (e: Exception) {
            Log.w(TAG, "dictionaryCounts failed", e)
            DictionaryCounts(0, 0, 0)
        }
    }

    @Synchronized
    fun invalidate(context: Context) {
        val old = engine
        engine = null
        try {
            old?.close()
        } catch (_: Throwable) {
        }
        val app = context.applicationContext
        thread(name = "atria-engine-reload", priority = Thread.MIN_PRIORITY) {
            get(app)
        }
    }

    fun notifyLearnedWordsChanged(context: Context) {
        try {
            context.sendBroadcast(
                Intent(ACTION_LEARNED_WORDS_CHANGED).setPackage(context.packageName)
            )
        } catch (e: Exception) {
            Log.w(TAG, "learned words broadcast failed", e)
        }
    }
}
