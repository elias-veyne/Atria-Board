package com.atria.board.settings

import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.File
import java.util.UUID

/** Opt-in KLIPY API key configuration, stored in app-private storage only. */
object KlipySettings {
    const val ACTION_CHANGED = "com.atria.board.KLIPY_SETTINGS_CHANGED"
    private const val TAG = "AtriaKlipySettings"
    private const val KEY_FILE = "klipy_key.txt"
    private const val CUSTOMER_FILE = "klipy_customer_id.txt"

    @Volatile
    private var cachedKey: String? = null

    @Synchronized
    fun getKey(context: Context): String {
        cachedKey?.let { return it }
        val value = try {
            val f = File(context.filesDir, KEY_FILE)
            if (f.isFile) f.readText().trim() else ""
        } catch (e: Exception) {
            Log.w(TAG, "read failed", e)
            ""
        }
        cachedKey = value
        return value
    }

    @Synchronized
    fun setKey(context: Context, key: String) {
        val trimmed = key.trim()
        try {
            File(context.filesDir, KEY_FILE).writeText(trimmed)
        } catch (e: Exception) {
            Log.w(TAG, "write failed", e)
        }
        cachedKey = trimmed
        try {
            context.sendBroadcast(Intent(ACTION_CHANGED).setPackage(context.packageName))
        } catch (e: Exception) {
            Log.w(TAG, "broadcast failed", e)
        }
    }

    fun hasKey(context: Context): Boolean = getKey(context).isNotEmpty()

    @Synchronized
    fun customerId(context: Context): String {
        val f = File(context.filesDir, CUSTOMER_FILE)
        return try {
            if (f.isFile) {
                val existing = f.readText().trim()
                if (existing.isNotEmpty()) return existing
            }
            val id = UUID.randomUUID().toString()
            f.writeText(id)
            id
        } catch (e: Exception) {
            Log.w(TAG, "customerId failed", e)
            "atria-board"
        }
    }
}
