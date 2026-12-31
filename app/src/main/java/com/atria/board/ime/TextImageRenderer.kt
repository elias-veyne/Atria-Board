package com.atria.board.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.util.TypedValue
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil

object TextImageRenderer {

    fun renderToPng(
        context: Context,
        text: String,
        typeface: Typeface,
        textColor: Int,
        outFile: File
    ): Uri {
        val density = context.resources.displayMetrics.density
        val fontSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 22f, context.resources.displayMetrics)
        val padding = (16 * density).toInt()
        val lineHeight = (fontSize * 1.35f).toInt()
        val maxWidth = (minOf(
            context.resources.displayMetrics.widthPixels,
            context.resources.displayMetrics.heightPixels
        ) * 0.8f).toInt() - padding * 2

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            this.textSize = fontSize
            this.color = textColor
        }

        val lines = wrap(paint, text, maxWidth)
        val widest = lines.maxOfOrNull { paint.measureText(it) }?.toInt() ?: 0
        val width = maxOf(widest + padding * 2, padding * 2 + 1)
        val height = lines.size * lineHeight + padding * 2

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bitmap)
        val baselineOffset = (lineHeight - fontSize) / 2f + fontSize * 0.82f
        for ((i, line) in lines.withIndex()) {
            canvas.drawText(line, padding.toFloat(), padding + i * lineHeight + baselineOffset, paint)
        }

        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
    }

    private fun wrap(paint: Paint, text: String, maxWidth: Int): List<String> {
        val out = ArrayList<String>()
        for (paragraph in text.split('\n')) {
            if (paragraph.isEmpty()) {
                out.add("")
                continue
            }
            var line = ""
            for (word in paragraph.split(' ')) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(candidate) <= maxWidth || line.isEmpty()) {
                    line = candidate
                } else {
                    out.add(line)
                    line = word
                }
            }
            out.add(line)
        }
        return if (out.isEmpty()) listOf("") else out
    }
}
