package com.atria.board.klipy

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.atria.board.settings.KlipySettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class KlipyItem(
    val id: String,
    val thumbUrl: String,
    val mediaUrl: String,
    val mime: String,
    val title: String
)

enum class KlipyKind(val segment: String) {
    GIFS("gifs"), STICKERS("stickers")
}

object KlipyRepository {
    private const val TAG = "AtriaKlipy"
    private const val BASE = "https://api.klipy.com/api/v1"
    private val pool = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())

    fun fetch(
        context: Context,
        kind: KlipyKind,
        query: String?,
        page: Int,
        onResult: (List<KlipyItem>, String?) -> Unit
    ) {
        val key = KlipySettings.getKey(context)
        if (key.isBlank()) {
            onResult(emptyList(), "Add your KLIPY API key in Atria Board settings")
            return
        }
        val customer = KlipySettings.customerId(context)
        val q = query?.trim().orEmpty()
        val endpoint = if (q.isEmpty()) "${kind.segment}/trending" else "${kind.segment}/search"
        var path = "$BASE/$key/$endpoint?page=$page&per_page=24&customer_id=$customer&content_filter=medium"
        if (q.isNotEmpty()) path += "&q=$q"

        pool.execute {
            var error: String? = null
            val items = try {
                val text = get(path)
                parse(text)
            } catch (e: Exception) {
                Log.w(TAG, "fetch failed", e)
                error = e.message ?: "KLIPY request failed"
                emptyList()
            }
            main.post { onResult(items, error) }
        }
    }

    fun downloadBytes(url: String): ByteArray? = try {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 12_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("User-Agent", "AtriaBoard/1.1")
        conn.inputStream.use { it.readAllBytesCompat() }.takeIf { conn.responseCode in 200..299 }
    } catch (e: Exception) {
        Log.w(TAG, "download failed", e)
        null
    }

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 12_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "AtriaBoard/1.1")
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.use {
            it.readAllBytesCompat().toString(Charsets.UTF_8)
        } ?: ""
        if (code !in 200..299) throw IllegalStateException("KLIPY HTTP $code: ${body.take(160)}")
        return body
    }

    private fun InputStream.readAllBytesCompat(): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = read(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun parse(jsonText: String): List<KlipyItem> {
        val root = JSONObject(jsonText)
        val data = root.optJSONObject("data")
        val arr: JSONArray = data?.optJSONArray("items")
            ?: data?.optJSONArray("results")
            ?: root.optJSONArray("results")
            ?: root.optJSONArray("items")
            ?: return emptyList()
        val out = ArrayList<KlipyItem>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val formats = item.optJSONObject("media_formats")
                ?: item.optJSONObject("media")
                ?: item.optJSONObject("formats")
                ?: item
            val thumb = firstUrl(formats, listOf("tinygif", "nanogif", "gifpreview", "webp_small", "gif", "webp", "preview", "image", "url"))
                ?: continue
            val full = firstFormat(formats, listOf("gif", "webp", "jpg", "jpeg", "png"))
                ?: continue
            val id = item.optString("slug").ifBlank { item.optString("id").ifBlank { "klipy_$i" } }
            val title = item.optString("title").ifBlank {
                item.optString("content_description").ifBlank { item.optString("name") }
            }
            out.add(KlipyItem(id, thumb, full.first, full.second, title))
        }
        return out
    }

    private fun firstUrl(obj: JSONObject, names: List<String>): String? {
        for (name in names) {
            val v = obj.opt(name)
            if (v is JSONObject) {
                val u = v.optString("url")
                if (u.startsWith("http")) return u
            } else if (v is String && v.startsWith("http")) {
                return v
            }
        }
        return null
    }

    private fun firstFormat(obj: JSONObject, names: List<String>): Pair<String, String>? {
        for (name in names) {
            val v = obj.opt(name)
            if (v is JSONObject) {
                val u = v.optString("url")
                if (u.startsWith("http")) return u to mimeOf(name)
            } else if (v is String && v.startsWith("http")) {
                return v to mimeOf(name)
            }
        }
        return null
    }

    private fun mimeOf(name: String): String = when (name.lowercase()) {
        "gif" -> "image/gif"
        "webp", "webp_small" -> "image/webp"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        else -> "image/gif"
    }
}
