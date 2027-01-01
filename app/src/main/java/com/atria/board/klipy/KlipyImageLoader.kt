package com.atria.board.klipy

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.util.concurrent.Executors

object KlipyImageLoader {
    private val cache = object : LruCache<String, Drawable>(96) {
        override fun sizeOf(key: String, value: Drawable): Int {
            return if (value is BitmapDrawable && value.bitmap != null) {
                value.bitmap.byteCount / 1024
            } else 120
        }
    }
    private val pool = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())

    fun load(url: String, into: ImageView) {
        into.tag = url
        cache.get(url)?.let { set(into, it); return }
        into.setImageDrawable(null)
        pool.execute {
            val bytes = KlipyRepository.downloadBytes(url)
            val drawable = bytes?.let { decode(it) }
            if (drawable != null) {
                cache.put(url, drawable)
                main.post {
                    if (into.tag == url) set(into, drawable)
                }
            }
        }
    }

    private fun set(into: ImageView, drawable: Drawable) {
        into.setImageDrawable(drawable)
        if (Build.VERSION.SDK_INT >= 28 && drawable is AnimatedImageDrawable) {
            drawable.start()
        }
    }

    private fun decode(bytes: ByteArray): Drawable? {
        return try {
            if (Build.VERSION.SDK_INT >= 28) {
                val src = android.graphics.ImageDecoder.createSource(bytes)
                android.graphics.ImageDecoder.decodeDrawable(src)
            } else {
                BitmapDrawable(BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null)
            }
        } catch (_: Exception) {
            try {
                BitmapDrawable(BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null)
            } catch (_: Exception) {
                null
            }
        }
    }
}
