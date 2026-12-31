package com.atria.board.prediction

import android.content.Context
import android.util.Log

object PredictionProvider {

    private const val TAG = "AtriaPrediction"
    private const val ASSET = "prediction_dict.bin"
    private const val LIB = "atria_prediction"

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
        val data = try {
            DictionaryLoader.load(bytes)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse dictionary asset", e)
            DictionaryData(emptyList(), IntArray(0), emptyList())
        }

        val created = try {
            System.loadLibrary(LIB)
            val native = NativePredictionEngine(bytes, userDictionary)
            Log.d(TAG, "Using Rust native prediction engine")
            native
        } catch (e: Throwable) {
            Log.w(TAG, "Native engine unavailable, using Kotlin fallback", e)
            KotlinPredictionEngine(data, userDictionary)
        }
        engine = created
        return created
    }

    fun isNative(): Boolean = engine?.isNative == true
}
