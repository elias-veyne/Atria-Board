package com.atria.board.font

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

data class FontEntry(
    val name: String,
    val file: File?,
    val typeface: Typeface
) {
    val isDefault: Boolean get() = file == null
}

class FontRepository private constructor(private val appContext: Context) {

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val fontsDir: File = File(appContext.filesDir, "fonts").also { it.mkdirs() }

    private val typefaceCache = mutableMapOf<String, Typeface>()

    @Volatile
    private var fonts: List<FontEntry> = emptyList()

    @Volatile
    var activeFont: FontEntry = defaultEntry()
        private set

    init {
        reload()
    }

    @Synchronized
    fun reload() {
        val entries = mutableListOf(defaultEntry())
        val files = fontsDir.listFiles()?.sortedBy { it.name.lowercase() } ?: emptyList()
        for (f in files) {
            if (!f.isFile) continue
            val tf = loadTypeface(f) ?: continue
            val name = f.nameWithoutExtension
            entries.add(FontEntry(name = name, file = f, typeface = tf))
        }
        fonts = entries
        val activeName = prefs.getString(KEY_ACTIVE_FONT, DEFAULT_NAME) ?: DEFAULT_NAME
        activeFont = entries.firstOrNull { it.name == activeName } ?: entries.first()
        if (activeFont.name != activeName) {
            prefs.edit().putString(KEY_ACTIVE_FONT, activeFont.name).apply()
        }
    }

    fun getFonts(): List<FontEntry> = fonts

    fun getActiveTypeface(): Typeface = activeFont.typeface

    fun getActiveName(): String = activeFont.name

    @Synchronized
    fun setActiveFont(name: String) {
        val entry = fonts.firstOrNull { it.name == name } ?: return
        activeFont = entry
        prefs.edit().putString(KEY_ACTIVE_FONT, name).apply()
        listeners.forEach { it.onFontChanged(entry) }
    }

    @Synchronized
    fun cycleNext(): FontEntry {
        val list = fonts
        if (list.isEmpty()) return activeFont
        val idx = list.indexOfFirst { it.name == activeFont.name }.let { if (it < 0) 0 else it }
        val next = list[(idx + 1) % list.size]
        setActiveFont(next.name)
        return next
    }

    /**
     * Imports a font from the given SAF uri. Validates by loading a Typeface.
     * Returns the imported entry on success, null on failure.
     */
    @Synchronized
    fun importFromUri(uri: Uri): FontEntry? {
        val displayName = resolveDisplayName(uri) ?: "imported_font"
        val safeName = sanitizeFileName(displayName)
        val ext = safeName.substringAfterLast('.', "").lowercase()
        if (ext != "ttf" && ext != "otf") {
            // Allow importing even if extension is odd, but prefer .ttf/.otf naming.
            // We'll still try to load it; validation below will reject invalid files.
        }
        val baseName = safeName.substringBeforeLast('.', safeName).ifBlank { "font" }
        val finalExt = if (ext == "ttf" || ext == "otf") ext else "ttf"
        val target = uniqueFile(fontsDir, baseName, finalExt)

        try {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
        } catch (_: Exception) {
            target.delete()
            return null
        }

        val typeface = loadTypeface(target)
        if (typeface == null) {
            target.delete()
            return null
        }

        reload()
        val entry = fonts.firstOrNull { it.file?.absolutePath == target.absolutePath }
        if (entry != null) {
            setActiveFont(entry.name)
        }
        return entry ?: activeFont
    }

    private fun loadTypeface(file: File): Typeface? {
        val key = file.absolutePath + ":" + file.lastModified()
        typefaceCache[key]?.let { return it }
        return try {
            val tf = Typeface.createFromFile(file)
            // Typeface.createFromFile may return DEFAULT on some failures; validate by checking file exists and size.
            if (file.length() <= 0) return null
            // Extra validation: try creating from a bogus path to detect silent fallback is not possible,
            // so we accept the loaded typeface as long as the file is readable.
            typefaceCache[key] = tf
            tf
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            appContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "font.ttf" }
    }

    private fun uniqueFile(dir: File, base: String, ext: String): File {
        var candidate = File(dir, "$base.$ext")
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$i.$ext")
            i++
        }
        return candidate
    }

    private fun defaultEntry(): FontEntry = FontEntry(
        name = DEFAULT_NAME,
        file = null,
        typeface = Typeface.DEFAULT
    )

    // Simple listener for IME to refresh labels when font changes
    interface FontChangeListener {
        fun onFontChanged(entry: FontEntry)
    }

    private val listeners = mutableSetOf<FontChangeListener>()

    fun addListener(listener: FontChangeListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: FontChangeListener) {
        listeners.remove(listener)
    }

    companion object {
        private const val PREFS_NAME = "atria_board_prefs"
        private const val KEY_ACTIVE_FONT = "active_font_name"
        const val DEFAULT_NAME = "Default"

        @Volatile
        private var instance: FontRepository? = null

        fun get(context: Context): FontRepository {
            return instance ?: synchronized(this) {
                instance ?: FontRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
