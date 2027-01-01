package com.atria.board.font

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import android.util.Log
import com.atria.board.keyboard.UnicodeStyle
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

data class FontEntry(
    val name: String,
    val file: File?,
    val typeface: Typeface,
    val displayName: String = name
) {
    val isDefault: Boolean get() = file == null
}

data class ZipScanResult(
    val candidates: List<FontEntry>,
    val invalidCount: Int
)

class FontRepository private constructor(private val appContext: Context) {

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val fontsDir: File = File(appContext.filesDir, "fonts").also {
        if (!it.exists() && !it.mkdirs()) {
            Log.w(TAG, "Could not create fonts dir: ${it.absolutePath}")
        }
    }

    private val activeMarker: File = File(appContext.filesDir, "active_font.txt")

    private val displayNamesFile: File = File(appContext.filesDir, "display_names.txt")
    private var displayNames: Map<String, String> = emptyMap()

    private val outputStylesFile: File = File(appContext.filesDir, "output_styles.txt")
    private var outputStyles: Map<String, String> = emptyMap()

    private val stagingDir: File = File(appContext.cacheDir, "zip_staging").also {
        if (!it.exists() && !it.mkdirs()) {
            Log.w(TAG, "Could not create staging dir: ${it.absolutePath}")
        }
    }

    private val typefaceCache = mutableMapOf<String, Typeface>()

    @Volatile
    private var fonts: List<FontEntry> = emptyList()

    @Volatile
    var activeFont: FontEntry = defaultEntry()
        private set

    init {
        Log.d(TAG, "init fontsDir=${fontsDir.absolutePath}")
        reload()
    }

    @Synchronized
    fun reload() {
        displayNames = readDisplayNames()
        outputStyles = readKeyValueFile(outputStylesFile)
        val entries = mutableListOf(defaultEntry())
        val files = fontsDir.listFiles()?.sortedBy { it.name.lowercase() } ?: emptyList()
        Log.d(TAG, "reload: found ${files.size} file(s) in fontsDir")
        for (f in files) {
            if (!f.isFile) continue
            val tf = loadTypeface(f)
            if (tf == null) {
                Log.w(TAG, "reload: skipping invalid font file ${f.name}")
                continue
            }
            val name = f.nameWithoutExtension
            entries.add(FontEntry(name = name, file = f, typeface = tf, displayName = displayNameFor(name)))
        }
        fonts = entries
        val activeName = readActiveName()
        activeFont = entries.firstOrNull { it.name == activeName } ?: entries.first()
        Log.d(TAG, "reload: active=${activeFont.name}, total=${entries.size}")
        if (activeFont.name != activeName) {
            persistActiveName(activeFont.name)
        }
    }

    fun getFonts(): List<FontEntry> = fonts

    fun getActiveTypeface(): Typeface = activeFont.typeface

    fun getActiveName(): String = activeFont.name

    fun getActiveEntry(): FontEntry = activeFont

    private fun readActiveName(): String {
        // The marker file is authoritative across processes (SharedPreferences can be cached per-process).
        val fromFile = try {
            if (activeMarker.exists()) activeMarker.readText().trim().ifBlank { null } else null
        } catch (e: Exception) {
            Log.w(TAG, "readActiveName failed", e)
            null
        }
        val fromPrefs = prefs.getString(KEY_ACTIVE_FONT, DEFAULT_NAME) ?: DEFAULT_NAME
        return fromFile ?: fromPrefs
    }

    private fun persistActiveName(name: String) {
        try {
            activeMarker.writeText(name)
        } catch (e: Exception) {
            Log.w(TAG, "persistActiveName file failed", e)
        }
        prefs.edit().putString(KEY_ACTIVE_FONT, name).commit()
    }

    private fun displayNameFor(name: String): String =
        displayNames[name] ?: prefs.getString(displayNameKey(name), name) ?: name

    private fun readKeyValueFile(file: File): Map<String, String> {
        val map = mutableMapOf<String, String>()
        try {
            if (file.exists()) {
                file.readLines().forEach { line ->
                    val idx = line.indexOf('=')
                    if (idx > 0) {
                        val key = java.net.URLDecoder.decode(line.substring(0, idx), "UTF-8")
                        val value = java.net.URLDecoder.decode(line.substring(idx + 1), "UTF-8")
                        map[key] = value
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "readKeyValueFile failed for ${file.name}", e)
        }
        return map
    }

    private fun persistKeyValueFile(file: File, map: Map<String, String>) {
        try {
            val text = buildString {
                for ((k, v) in map) {
                    append(java.net.URLEncoder.encode(k, "UTF-8"))
                    append('=')
                    append(java.net.URLEncoder.encode(v, "UTF-8"))
                    append('\n')
                }
            }
            file.writeText(text)
        } catch (e: Exception) {
            Log.w(TAG, "persistKeyValueFile failed for ${file.name}", e)
        }
    }

    private fun readDisplayNames(): Map<String, String> = readKeyValueFile(displayNamesFile)

    private fun persistDisplayNames(map: Map<String, String>) =
        persistKeyValueFile(displayNamesFile, map)

    /** Unicode text style used as typed output when this font is active. */
    @Synchronized
    fun getOutputStyle(name: String): UnicodeStyle {
        val entry = fonts.firstOrNull { it.name == name } ?: return UnicodeStyle.NORMAL
        if (entry.isDefault) return UnicodeStyle.NORMAL
        val saved = outputStyles[name] ?: prefs.getString(outputStyleKey(name), null)
        if (!saved.isNullOrBlank()) {
            return UnicodeStyle.entries.firstOrNull { it.name == saved } ?: UnicodeStyle.NORMAL
        }
        return guessOutputStyle(entry.displayName + " " + entry.name)
    }

    fun getActiveOutputStyle(): UnicodeStyle = getOutputStyle(activeFont.name)

    @Synchronized
    fun setOutputStyle(name: String, style: UnicodeStyle) {
        val entry = fonts.firstOrNull { it.name == name && !it.isDefault } ?: return
        outputStyles = outputStyles.toMutableMap().also { it[name] = style.name }
        persistKeyValueFile(outputStylesFile, outputStyles)
        prefs.edit().putString(outputStyleKey(name), style.name).commit()
        if (activeFont.name == name) broadcastChanged()
        listeners.forEach { it.onFontChanged(activeFont) }
    }

    private fun guessOutputStyle(name: String): UnicodeStyle {
        val n = name.lowercase()
        return when {
            n.contains("bold fraktur") -> UnicodeStyle.BOLD_FRAKTUR
            n.contains("fraktur") || n.contains("gothic") || n.contains("blackletter") ||
                n.contains("old english") || n.contains("unifraktur") -> UnicodeStyle.FRAKTUR
            n.contains("bold script") -> UnicodeStyle.BOLD_SCRIPT
            n.contains("script") || n.contains("calligrap") || n.contains("hand") ||
                n.contains("southern") || n.contains("vibes") || n.contains("pacifico") ||
                n.contains("lobster") || n.contains("signature") || n.contains("cursive") ||
                n.contains("dancing") || n.contains("great vibes") -> UnicodeStyle.SCRIPT
            n.contains("mono") || n.contains("code") || n.contains("courier") -> UnicodeStyle.MONOSPACE
            n.contains("italic") || n.contains("oblique") -> UnicodeStyle.ITALIC
            n.contains("bold") -> UnicodeStyle.BOLD
            n.contains("double") || n.contains("outline") -> UnicodeStyle.DOUBLE_STRUCK
            n.contains("circle") -> UnicodeStyle.CIRCLED
            n.contains("fullwidth") -> UnicodeStyle.FULLWIDTH
            else -> UnicodeStyle.NORMAL
        }
    }

    @Synchronized
    fun setActiveFont(name: String) {
        val entry = fonts.firstOrNull { it.name == name } ?: run {
            Log.w(TAG, "setActiveFont: unknown font '$name'")
            return
        }
        activeFont = entry
        persistActiveName(entry.name)
        Log.d(TAG, "setActiveFont: ${entry.name} (${entry.displayName})")
        notifyChanged(entry)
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

    @Synchronized
    fun renameFont(name: String, newDisplayName: String) {
        val trimmed = newDisplayName.trim()
        if (trimmed.isBlank()) return
        val updated = displayNames.toMutableMap().also { it[name] = trimmed }
        persistDisplayNames(updated)
        prefs.edit().putString(displayNameKey(name), trimmed).commit()
        reload()
        Log.d(TAG, "renameFont: $name -> $trimmed")
        broadcastChanged()
        listeners.forEach { it.onFontChanged(activeFont) }
    }

    @Synchronized
    fun deleteFont(name: String): Boolean {
        val entry = fonts.firstOrNull { it.name == name && !it.isDefault } ?: return false
        val file = entry.file ?: return false
        val deleted = file.delete()
        val updated = displayNames.toMutableMap().also { it.remove(name) }
        persistDisplayNames(updated)
        outputStyles = outputStyles.toMutableMap().also { it.remove(name) }
        persistKeyValueFile(outputStylesFile, outputStyles)
        prefs.edit().remove(displayNameKey(name)).remove(outputStyleKey(name)).commit()
        reload()
        if (activeFont.name == name) {
            setActiveFont(DEFAULT_NAME)
        } else {
            broadcastChanged()
            listeners.forEach { it.onFontChanged(activeFont) }
        }
        typefaceCache.clear()
        Log.d(TAG, "deleteFont: $name deleted=$deleted")
        return deleted
    }

    /**
     * Imports a single font from the given SAF uri. Validates by loading a Typeface.
     * Returns the imported entry on success, null on failure.
     */
    @Synchronized
    fun importFromUri(uri: Uri): FontEntry? {
        Log.d(TAG, "importFromUri: $uri")
        val displayName = resolveDisplayName(uri) ?: "imported_font"
        val safeName = sanitizeFileName(displayName)
        val ext = safeName.substringAfterLast('.', "").lowercase()
        val baseName = safeName.substringBeforeLast('.', safeName).ifBlank { "font" }
        val finalExt = if (ext == "ttf" || ext == "otf") ext else "ttf"
        val target = uniqueFile(fontsDir, baseName, finalExt)

        try {
            val input = appContext.contentResolver.openInputStream(uri)
            if (input == null) {
                Log.w(TAG, "importFromUri: contentResolver returned null stream")
                return null
            }
            input.use { inputStream ->
                FileOutputStream(target).use { output ->
                    inputStream.copyTo(output, DEFAULT_BUFFER_SIZE)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "importFromUri: copy failed", e)
            target.delete()
            return null
        }

        val typeface = loadTypeface(target)
        if (typeface == null) {
            Log.w(TAG, "importFromUri: validation failed for ${target.name}")
            target.delete()
            return null
        }

        Log.d(TAG, "importFromUri: imported ${target.name}, size=${target.length()}")
        reload()
        val entry = fonts.firstOrNull { it.file?.absolutePath == target.absolutePath }
        if (entry != null) {
            setActiveFont(entry.name)
        }
        return entry ?: activeFont
    }

    /**
     * Inspects a .zip archive from SAF, staging valid .ttf/.otf entries in cacheDir for the
     * user to choose from. Nothing is committed to filesDir/fonts until commitCandidates().
     */
    @Synchronized
    fun inspectZip(uri: Uri): ZipScanResult {
        discardCandidates()
        val candidates = mutableListOf<FontEntry>()
        var invalidCount = 0
        var extractedTotal = 0L
        var entriesSeen = 0
        Log.d(TAG, "inspectZip: $uri")
        try {
            val stream = appContext.contentResolver.openInputStream(uri)
            if (stream == null) {
                Log.w(TAG, "inspectZip: contentResolver returned null stream")
                return ZipScanResult(emptyList(), 0)
            }
            ZipInputStream(stream).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entriesSeen++
                    if (entriesSeen > MAX_ZIP_ENTRIES) {
                        Log.w(TAG, "inspectZip: entry limit reached")
                        break
                    }
                    if (entry.isDirectory) continue
                    val fullName = entry.name.replace('\\', '/')
                    val rawName = fullName.substringAfterLast('/')
                    if (rawName.isBlank() || rawName.startsWith("._")) continue
                    val ext = rawName.substringAfterLast('.', "").lowercase()
                    if (ext != "ttf" && ext != "otf") continue

                    val declared = entry.size
                    if (declared > MAX_FONT_SIZE || extractedTotal + declared > MAX_ZIP_TOTAL_BYTES) {
                        Log.w(TAG, "inspectZip: size limit exceeded for ${entry.name}")
                        invalidCount++
                        continue
                    }
                    val base = sanitizeFileName(rawName.substringBeforeLast('.', rawName)).ifBlank { "font" }
                    val target = uniqueFile(stagingDir, base, ext)
                    var written = 0L
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    try {
                        FileOutputStream(target).use { out ->
                            while (true) {
                                val n = zis.read(buffer)
                                if (n <= 0) break
                                written += n
                                if (written > MAX_FONT_SIZE || extractedTotal + written > MAX_ZIP_TOTAL_BYTES) {
                                    throw IllegalStateException("font too large")
                                }
                                out.write(buffer, 0, n)
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "inspectZip: extraction failed for ${entry.name}", e)
                        target.delete()
                        invalidCount++
                        continue
                    }
                    extractedTotal += written
                    val tf = loadTypeface(target)
                    if (tf == null) {
                        Log.w(TAG, "inspectZip: invalid font ${entry.name}")
                        target.delete()
                        invalidCount++
                    } else {
                        val display = rawName.substringBeforeLast('.', rawName)
                            .replace('_', ' ')
                            .trim()
                            .ifBlank { target.nameWithoutExtension }
                        candidates.add(
                            FontEntry(
                                name = target.nameWithoutExtension,
                                file = target,
                                typeface = tf,
                                displayName = display.take(80)
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "inspectZip: failed to read zip", e)
            discardCandidates()
            return ZipScanResult(emptyList(), invalidCount)
        }
        Log.d(TAG, "inspectZip: candidates=${candidates.size}, invalid=$invalidCount, entriesSeen=$entriesSeen")
        return ZipScanResult(candidates, invalidCount)
    }

    /** Persists the user-selected staged fonts into filesDir/fonts and notifies all listeners. */
    @Synchronized
    fun commitCandidates(candidates: List<FontEntry>): List<FontEntry> {
        val saved = mutableListOf<FontEntry>()
        val editor = prefs.edit()
        val displayUpdates = displayNames.toMutableMap()
        for (c in candidates) {
            val source = c.file ?: continue
            if (!source.isFile || loadTypeface(source) == null) {
                Log.w(TAG, "commitCandidates: discarding invalid ${source.name}")
                continue
            }
            val ext = source.extension.lowercase().let { if (it == "otf") "otf" else "ttf" }
            val target = uniqueFile(fontsDir, sanitizeFileName(c.name).ifBlank { "font" }, ext)
            try {
                source.inputStream().use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output, DEFAULT_BUFFER_SIZE)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "commitCandidates: copy failed for ${source.name}", e)
                target.delete()
                continue
            }
            if (loadTypeface(target) == null) {
                target.delete()
                continue
            }
            if (c.displayName != target.nameWithoutExtension) {
                editor.putString(displayNameKey(target.nameWithoutExtension), c.displayName)
                displayUpdates[target.nameWithoutExtension] = c.displayName
            }
            saved.add(FontEntry(target.nameWithoutExtension, target, loadTypeface(target)!!, c.displayName))
            Log.d(TAG, "commitCandidates: saved ${target.name}")
        }
        editor.commit()
        persistDisplayNames(displayUpdates)
        discardCandidates()
        reload()
        if (saved.isNotEmpty()) {
            setActiveFont(saved.first().name)
        } else {
            broadcastChanged()
            listeners.forEach { it.onFontChanged(activeFont) }
        }
        return saved
    }

    @Synchronized
    fun discardCandidates() {
        stagingDir.listFiles()?.forEach { it.delete() }
    }

    /**
     * Loads and validates a font file. Typeface.createFromFile does not throw on invalid data
     * (it silently returns Typeface.DEFAULT), so we also check the sfnt magic header and size.
     */
    private fun loadTypeface(file: File): Typeface? {
        if (!file.isFile || file.length() < MIN_FONT_SIZE || file.length() > MAX_FONT_SIZE) {
            Log.d(TAG, "loadTypeface: bad size ${file.name} (${file.length()})")
            return null
        }
        if (!hasValidFontHeader(file)) {
            Log.d(TAG, "loadTypeface: bad magic header ${file.name}")
            return null
        }
        val key = file.absolutePath + ":" + file.lastModified() + ":" + file.length()
        typefaceCache[key]?.let { return it }
        return try {
            val tf = Typeface.createFromFile(file)
            typefaceCache[key] = tf
            Log.d(TAG, "loadTypeface: ok ${file.name}")
            tf
        } catch (e: Throwable) {
            Log.w(TAG, "loadTypeface: failed ${file.name}", e)
            null
        }
    }

    private fun hasValidFontHeader(file: File): Boolean {
        return try {
            file.inputStream().use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                if (read < 4) return false
                val magic = ((header[0].toInt() and 0xFF) shl 24) or
                    ((header[1].toInt() and 0xFF) shl 16) or
                    ((header[2].toInt() and 0xFF) shl 8) or
                    (header[3].toInt() and 0xFF)
                // 0x00010000 / "true" / "typ1" = TrueType, "OTTO" = CFF OpenType, "ttcf" = collection
                magic == 0x00010000 || magic == 0x4F54544F || magic == 0x74727565 ||
                    magic == 0x74797031 || magic == 0x74746366
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            appContext.contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        } catch (e: Exception) {
            Log.w(TAG, "resolveDisplayName failed", e)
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
        typeface = Typeface.DEFAULT,
        displayName = DEFAULT_NAME
    )

    private fun notifyChanged(entry: FontEntry) {
        broadcastChanged()
        listeners.forEach { it.onFontChanged(entry) }
    }

    private fun broadcastChanged() {
        try {
            val intent = Intent(ACTION_FONTS_CHANGED).setPackage(appContext.packageName)
            appContext.sendBroadcast(intent)
            Log.d(TAG, "broadcastChanged: sent $ACTION_FONTS_CHANGED")
        } catch (e: Exception) {
            Log.w(TAG, "broadcastChanged failed", e)
        }
    }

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
        private const val TAG = "AtriaFontRepo"
        const val ACTION_FONTS_CHANGED = "com.atria.board.FONTS_CHANGED"
        private const val PREFS_NAME = "atria_board_prefs"
        private const val KEY_ACTIVE_FONT = "active_font_name"
        private const val PREFIX_DISPLAY_NAME = "display_name_"
        private const val PREFIX_OUTPUT_STYLE = "output_style_"
        const val DEFAULT_NAME = "Default"

        private const val MIN_FONT_SIZE = 128L
        const val MAX_FONT_SIZE = 25L * 1024 * 1024
        private const val MAX_ZIP_ENTRIES = 500
        private const val MAX_ZIP_TOTAL_BYTES = 150L * 1024 * 1024

        @Volatile
        private var instance: FontRepository? = null

        fun get(context: Context): FontRepository {
            return instance ?: synchronized(this) {
                instance ?: FontRepository(context.applicationContext).also { instance = it }
            }
        }

        fun displayNameKey(name: String) = PREFIX_DISPLAY_NAME + name

        fun outputStyleKey(name: String) = PREFIX_OUTPUT_STYLE + name
    }
}
