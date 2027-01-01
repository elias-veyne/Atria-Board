package com.atria.board.settings

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.atria.board.R
import com.atria.board.font.FontEntry
import com.atria.board.font.FontRepository
import com.atria.board.font.ZipScanResult
import com.atria.board.ime.ImeEventLog
import com.atria.board.keyboard.UnicodeStyle
import com.atria.board.prediction.PredictionProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SAMPLE_TEXT = "The quick brown fox 123"

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val openFonts = intent?.getBooleanExtra(EXTRA_OPEN_FONT_PICKER, false) ?: false
        val fontRepo = FontRepository.get(this)
        setContent {
            AtriaTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AtriaApp(
                        fontRepository = fontRepo,
                        startOnFonts = openFonts
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_FONT_PICKER = "open_font_picker"
    }
}

@Composable
private fun AtriaTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Color(0xFF8AB4F8),
        onPrimary = Color(0xFF1A1F24),
        background = Color(0xFF111417),
        surface = Color(0xFF1B1F23),
        onBackground = Color(0xFFE8EAED),
        onSurface = Color(0xFFE8EAED)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
private fun FontPreviewText(
    text: String,
    typeface: Typeface,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 16f,
    color: Color = Color(0xFFE8EAED)
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextView(ctx).apply {
                setTextColor(android.graphics.Color.argb(
                    (color.alpha * 255).toInt(),
                    (color.red * 255).toInt(),
                    (color.green * 255).toInt(),
                    (color.blue * 255).toInt()
                ))
                textSize = fontSizeSp
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
        },
        update = { view ->
            view.typeface = typeface
            view.text = text
        }
    )
}

enum class Screen { HOME, FONTS, LEARNED, DIAGNOSTICS }

@Composable
private fun AtriaApp(
    fontRepository: FontRepository,
    startOnFonts: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var screen by remember { mutableStateOf(if (startOnFonts) Screen.FONTS else Screen.HOME) }
    var activeFontName by remember { mutableStateOf(fontRepository.getActiveName()) }
    var activeDisplayName by remember { mutableStateOf(fontRepository.getActiveEntry().displayName) }
    var fonts by remember { mutableStateOf(fontRepository.getFonts()) }
    var isImporting by remember { mutableStateOf(false) }
    var zipResult by remember { mutableStateOf<ZipScanResult?>(null) }
    var zipInvalidCount by remember { mutableStateOf(0) }
    var predictionsEnabled by remember { mutableStateOf(PredictionSettings.predictionsEnabled(context)) }
    var flagUnknownWords by remember { mutableStateOf(PredictionSettings.flagUnknownWords(context)) }
    var overrideNoSuggestions by remember { mutableStateOf(PredictionSettings.overrideNoSuggestions(context)) }
    var klipyKey by remember { mutableStateOf(KlipySettings.getKey(context)) }
    var replaceImage by remember { mutableStateOf(KeyboardSettings.replaceTextWithImage(context)) }

    fun refreshFonts() {
        activeFontName = fontRepository.getActiveName()
        activeDisplayName = fontRepository.getActiveEntry().displayName
        fonts = fontRepository.getFonts()
    }

    DisposableEffect(fontRepository) {
        val listener = object : FontRepository.FontChangeListener {
            override fun onFontChanged(entry: FontEntry) {
                refreshFonts()
            }
        }
        fontRepository.addListener(listener)
        onDispose { fontRepository.removeListener(listener) }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        isImporting = true
        scope.launch {
            val kind = detectKind(context, uri)
            when (kind) {
                FileKind.ZIP -> {
                    val result = withContext(Dispatchers.IO) { fontRepository.inspectZip(uri) }
                    zipInvalidCount = result.invalidCount
                    zipResult = result
                    if (result.candidates.isEmpty() && result.invalidCount == 0) {
                        Toast.makeText(context, "No valid .ttf/.otf fonts found in zip", Toast.LENGTH_LONG).show()
                    }
                }
                FileKind.FONT -> {
                    val entry = withContext(Dispatchers.IO) { fontRepository.importFromUri(uri) }
                    refreshFonts()
                    if (entry != null) {
                        Toast.makeText(context, "Imported 1 font, skipped 0 invalid", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, context.getString(R.string.font_import_failed), Toast.LENGTH_LONG).show()
                    }
                }
                FileKind.UNSUPPORTED -> {
                    Toast.makeText(context, "Unsupported file. Choose a .ttf, .otf, or .zip file.", Toast.LENGTH_LONG).show()
                }
            }
            isImporting = false
        }
    }

    if (screen == Screen.HOME) {
        HomeScreen(
            activeDisplayName = activeDisplayName,
            isImporting = isImporting,
            predictionsEnabled = predictionsEnabled,
            flagUnknownWords = flagUnknownWords,
            overrideNoSuggestions = overrideNoSuggestions,
            klipyKey = klipyKey,
            replaceImage = replaceImage,
            onKlipyKeyChange = { value ->
                klipyKey = value
                KlipySettings.setKey(context, value)
            },
            onToggleReplaceImage = { enabled ->
                KeyboardSettings.setReplaceTextWithImage(context, enabled)
                replaceImage = enabled
            },
            onTogglePredictions = { enabled ->
                PredictionSettings.setPredictionsEnabled(context, enabled)
                predictionsEnabled = enabled
            },
            onToggleFlagUnknown = { enabled ->
                PredictionSettings.setFlagUnknownWords(context, enabled)
                flagUnknownWords = enabled
            },
            onToggleOverrideNoSuggestions = { enabled ->
                PredictionSettings.setOverrideNoSuggestions(context, enabled)
                overrideNoSuggestions = enabled
            },
            onManageLearnedWords = { screen = Screen.LEARNED },
            onOpenDiagnostics = { screen = Screen.DIAGNOSTICS },
            onImport = { importLauncher.launch(arrayOf("*/*")) },
            onManageFonts = { screen = Screen.FONTS },
            onOpenImeSettings = { openImeSettings(context) },
            onShowImePicker = { showImePicker(context) }
        )
    } else if (screen == Screen.FONTS) {
        FontsScreen(
            fonts = fonts,
            activeFontName = activeFontName,
            isImporting = isImporting,
            onBack = { screen = Screen.HOME },
            onImport = { importLauncher.launch(arrayOf("*/*")) },
            onSetActive = { name ->
                fontRepository.setActiveFont(name)
                refreshFonts()
            },
            outputStyleFor = { name -> fontRepository.getOutputStyle(name) },
            onSetOutputStyle = { name, style ->
                fontRepository.setOutputStyle(name, style)
                refreshFonts()
            },
            onRename = { name, newDisplayName ->
                fontRepository.renameFont(name, newDisplayName)
                refreshFonts()
            },
            onDelete = { name ->
                fontRepository.deleteFont(name)
                refreshFonts()
            }
        )
    } else if (screen == Screen.LEARNED) {
        LearnedWordsScreen(onBack = { screen = Screen.HOME })
    } else {
        DiagnosticsScreen(onBack = { screen = Screen.HOME })
    }

    zipResult?.let { result ->
        ZipFontPickerDialog(
            candidates = result.candidates,
            invalidCount = zipInvalidCount,
            onDismiss = {
                fontRepository.discardCandidates()
                zipResult = null
            },
            onConfirm = { selected ->
                isImporting = true
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { fontRepository.commitCandidates(selected) }
                    refreshFonts()
                    isImporting = false
                    zipResult = null
                    val skipped = zipInvalidCount + (selected.size - saved.size)
                    Toast.makeText(
                        context,
                        "Imported ${saved.size} fonts, skipped $skipped invalid",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }
}

private enum class FileKind { FONT, ZIP, UNSUPPORTED }

private fun detectKind(context: Context, uri: Uri): FileKind {
    val name = try {
        context.contentResolver.query(
            uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    } catch (_: Exception) {
        null
    } ?: ""
    val ext = name.substringAfterLast('.', "").lowercase()
    if (ext == "zip") return FileKind.ZIP
    if (ext == "ttf" || ext == "otf") return FileKind.FONT
    val mime = try { context.contentResolver.getType(uri)?.lowercase() } catch (_: Exception) { null }
    return when {
        mime == null -> FileKind.UNSUPPORTED
        mime.contains("zip") || mime.contains("compressed") -> FileKind.ZIP
        mime.contains("ttf") || mime.contains("otf") || mime.contains("font") || mime.contains("opentype") -> FileKind.FONT
        else -> FileKind.UNSUPPORTED
    }
}

@Composable
private fun HomeScreen(
    activeDisplayName: String,
    isImporting: Boolean,
    predictionsEnabled: Boolean,
    flagUnknownWords: Boolean,
    overrideNoSuggestions: Boolean,
    klipyKey: String,
    replaceImage: Boolean,
    onKlipyKeyChange: (String) -> Unit,
    onToggleReplaceImage: (Boolean) -> Unit,
    onTogglePredictions: (Boolean) -> Unit,
    onToggleFlagUnknown: (Boolean) -> Unit,
    onToggleOverrideNoSuggestions: (Boolean) -> Unit,
    onManageLearnedWords: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onImport: () -> Unit,
    onManageFonts: () -> Unit,
    onOpenImeSettings: () -> Unit,
    onShowImePicker: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Top
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.onboarding_title),
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.onboarding_tagline),
            fontSize = 16.sp,
            color = Color(0xFFB0B6BE)
        )

        Spacer(modifier = Modifier.height(28.dp))

        StepCard(
            title = stringResource(R.string.step_enable_title),
            description = stringResource(R.string.step_enable_desc),
            buttonLabel = stringResource(R.string.step_enable_button),
            onClick = onOpenImeSettings
        )

        Spacer(modifier = Modifier.height(16.dp))

        StepCard(
            title = stringResource(R.string.step_pick_title),
            description = stringResource(R.string.step_pick_desc),
            buttonLabel = stringResource(R.string.step_pick_button),
            onClick = onShowImePicker
        )

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Predictions",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = predictionsEnabled,
                        onCheckedChange = onTogglePredictions
                    )
                    Text("Show word suggestions", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = flagUnknownWords,
                        onCheckedChange = onToggleFlagUnknown
                    )
                    Text("Flag misspelled words & show fix pill", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = overrideNoSuggestions,
                        onCheckedChange = onToggleOverrideNoSuggestions
                    )
                    Text(
                        "Show suggestions even when an app asks for none",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = replaceImage,
                        onCheckedChange = onToggleReplaceImage
                    )
                    Text("Replace typed text with font image", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onManageLearnedWords) {
                        Text("Manage learned words")
                    }
                    OutlinedButton(onClick = onOpenDiagnostics) {
                        Text("Diagnostics")
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Suggestions only — nothing is ever autocorrected. Your learned words stay on device.",
                    fontSize = 12.sp,
                    color = Color(0xFF8A9098)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.step_font_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.step_font_desc),
                    fontSize = 14.sp,
                    color = Color(0xFFB0B6BE)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.active_font_label, activeDisplayName),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = onImport,
                        enabled = !isImporting,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text(if (isImporting) "Importing..." else "Import font")
                    }
                    OutlinedButton(onClick = onManageFonts) {
                        Text("Manage fonts")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Accepts .ttf, .otf, and .zip font packs",
                    fontSize = 12.sp,
                    color = Color(0xFF8A9098)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "KLIPY API key (GIFs & stickers)",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Create a key at partner.klipy.com. Stored only on this device and used only when you open the GIF/sticker panel.",
                    fontSize = 13.sp,
                    color = Color(0xFFB0B6BE)
                )
                Spacer(modifier = Modifier.height(10.dp))
                TextField(
                    value = klipyKey,
                    onValueChange = onKlipyKeyChange,
                    label = { Text("KLIPY app key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (klipyKey.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = { onKlipyKeyChange("") }) {
                        Text("Clear key", color = Color(0xFFFF6B6B))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Privacy: no microphone and no voice typing. No network requests are made unless you add a KLIPY key for GIFs and stickers. Fonts, predictions, learned words and emoji stay on your device.",
            fontSize = 13.sp,
            color = Color(0xFF8A9098)
        )
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun StepCard(
    title: String,
    description: String,
    buttonLabel: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = description,
                fontSize = 14.sp,
                color = Color(0xFFB0B6BE)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(buttonLabel)
            }
        }
    }
}

@Composable
private fun FontsScreen(
    fonts: List<FontEntry>,
    activeFontName: String,
    isImporting: Boolean,
    onBack: () -> Unit,
    onImport: () -> Unit,
    onSetActive: (String) -> Unit,
    outputStyleFor: (String) -> UnicodeStyle,
    onSetOutputStyle: (String, UnicodeStyle) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit
) {
    var renameTarget by remember { mutableStateOf<FontEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<FontEntry?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) {
                Text("← Back")
            }
            Text(
                text = "Manage fonts",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onImport, enabled = !isImporting) {
                Text(if (isImporting) "Importing..." else "Import")
            }
        }
        HorizontalDivider()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = "The imported font draws the keyboard. Its typing output style changes the characters sent to other apps (Unicode text styles, the way font keyboards work on Android).",
                fontSize = 13.sp,
                color = Color(0xFF8A9098)
            )
            Spacer(modifier = Modifier.height(8.dp))
            fonts.forEach { entry ->
                FontRow(
                    entry = entry,
                    isActive = entry.name == activeFontName,
                    outputStyle = outputStyleFor(entry.name),
                    onSetActive = { onSetActive(entry.name) },
                    onSetOutputStyle = { style -> onSetOutputStyle(entry.name, style) },
                    onRename = { renameTarget = entry },
                    onDelete = { deleteTarget = entry }
                )
                HorizontalDivider(color = Color(0xFF2E343B))
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    renameTarget?.let { target ->
        var newName by remember(target) { mutableStateOf(target.displayName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename font") },
            text = {
                TextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("Display name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newName.trim().isNotBlank()) onRename(target.name, newName.trim())
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete font?") },
            text = { Text("Delete \"${target.displayName}\" from the keyboard?") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(target.name)
                    deleteTarget = null
                }) { Text("Delete", color = Color(0xFFFF6B6B)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FontRow(
    entry: FontEntry,
    isActive: Boolean,
    outputStyle: UnicodeStyle,
    onSetActive: () -> Unit,
    onSetOutputStyle: (UnicodeStyle) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var styleDialog by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSetActive)
            .padding(vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (isActive) "● ${entry.displayName}" else "○ ${entry.displayName}",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (isActive) {
                Text("ACTIVE", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text("Keyboard look", fontSize = 11.sp, color = Color(0xFF8A9098))
        FontPreviewText(
            text = SAMPLE_TEXT,
            typeface = entry.typeface,
            modifier = Modifier.fillMaxWidth(),
            fontSizeSp = 16f,
            color = Color(0xFFC5CBD3)
        )
        if (!entry.isDefault) {
            Spacer(modifier = Modifier.height(6.dp))
            Text("Typed output: ${outputStyle.label}", fontSize = 11.sp, color = Color(0xFF8A9098))
            FontPreviewText(
                text = outputStyle.convert(SAMPLE_TEXT),
                typeface = Typeface.DEFAULT,
                modifier = Modifier.fillMaxWidth(),
                fontSizeSp = 14f,
                color = Color(0xFFC5CBD3)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { styleDialog = true }) { Text("Typing style") }
                TextButton(onClick = onRename) { Text("Rename") }
                TextButton(onClick = onDelete) { Text("Delete", color = Color(0xFFFF6B6B)) }
            }
        }
    }

    if (styleDialog) {
        AlertDialog(
            onDismissRequest = { styleDialog = false },
            title = { Text("Typed output style") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    for (style in UnicodeStyle.entries) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetOutputStyle(style)
                                    styleDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (style == outputStyle) "● " else "○ ",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "${style.sample}  ${style.label}",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { styleDialog = false }) { Text("Done") } }
        )
    }
}

@Composable
private fun LearnedWordsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    PredictionProvider.get(context.applicationContext)
    val userDict = PredictionProvider.userDictionary
    var words by remember { mutableStateOf(userDict.wordCounts().toList().sortedByDescending { it.second }) }
    var clearConfirm by remember { mutableStateOf(false) }

    fun refresh() {
        words = userDict.wordCounts().toList().sortedByDescending { it.second }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("← Back") }
            Text(
                text = "Learned words (${words.size})",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (words.isNotEmpty()) {
                TextButton(onClick = { clearConfirm = true }) {
                    Text("Clear all", color = Color(0xFFFF6B6B))
                }
            }
        }
        HorizontalDivider()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            if (words.isEmpty()) {
                Text(
                    text = "No learned words yet. Words you type are remembered privately on this device.",
                    fontSize = 14.sp,
                    color = Color(0xFFB0B6BE)
                )
            } else {
                words.forEach { (word, count) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(word, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        Text("×$count", fontSize = 12.sp, color = Color(0xFF8A9098))
                        TextButton(onClick = {
                            userDict.deleteWord(word)
                            PredictionProvider.notifyLearnedWordsChanged(context)
                            refresh()
                        }) {
                            Text("Delete", color = Color(0xFFFF6B6B))
                        }
                    }
                    HorizontalDivider(color = Color(0xFF2E343B))
                }
            }
        }
    }

    if (clearConfirm) {
        AlertDialog(
            onDismissRequest = { clearConfirm = false },
            title = { Text("Clear learned words?") },
            text = { Text("Removes all words learned on this device. Your keyboard dictionary is unaffected.") },
            confirmButton = {
                TextButton(onClick = {
                    userDict.clearAll()
                    PredictionProvider.notifyLearnedWordsChanged(context)
                    refresh()
                    clearConfirm = false
                }) { Text("Clear", color = Color(0xFFFF6B6B)) }
            },
            dismissButton = {
                TextButton(onClick = { clearConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val counts = remember { PredictionProvider.dictionaryCounts(context) }
    PredictionProvider.get(context.applicationContext)
    val isNative = PredictionProvider.isNative()
    val events = remember { ImeEventLog.read(context) }
    val report = buildString {
        appendLine("Atria Board diagnostics")
        appendLine("Engine: ${if (isNative) "Rust native (libatria_prediction.so)" else "Kotlin fallback"}")
        appendLine("Dictionary: ${counts.words} words, ${counts.bigrams} bigrams, ${counts.bytes} bytes")
        appendLine("Predictions enabled: ${PredictionSettings.predictionsEnabled(context)}")
        appendLine("Flag unknown words: ${PredictionSettings.flagUnknownWords(context)}")
        appendLine("Override no-suggestions flag: ${PredictionSettings.overrideNoSuggestions(context)}")
        appendLine("Last ${events.size} IME events:")
        for (line in events) appendLine(line)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("← Back") }
            Text(
                text = "Diagnostics",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Atria Board diagnostics", report))
                Toast.makeText(context, "Report copied", Toast.LENGTH_SHORT).show()
            }) {
                Text("Copy report")
            }
        }
        HorizontalDivider()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = report,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ZipFontPickerDialog(
    candidates: List<FontEntry>,
    invalidCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (List<FontEntry>) -> Unit
) {
    var selected by remember {
        mutableStateOf(candidates.map { it.name }.toSet())
    }
    val allSelected = selected.size == candidates.size && candidates.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fonts found in zip (${candidates.size})") },
        text = {
            Column {
                if (invalidCount > 0) {
                    Text(
                        text = "$invalidCount invalid file(s) skipped",
                        fontSize = 13.sp,
                        color = Color(0xFFFFB74D)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                TextButton(onClick = {
                    selected = if (allSelected) emptySet() else candidates.map { it.name }.toSet()
                }) {
                    Text(if (allSelected) "Deselect all" else "Select all")
                }
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    candidates.forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (entry.name in selected) {
                                        selected - entry.name
                                    } else {
                                        selected + entry.name
                                    }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = entry.name in selected,
                                onCheckedChange = { checked ->
                                    selected = if (checked) selected + entry.name else selected - entry.name
                                }
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.displayName, fontSize = 14.sp, maxLines = 1)
                                FontPreviewText(
                                    text = SAMPLE_TEXT,
                                    typeface = entry.typeface,
                                    modifier = Modifier.fillMaxWidth(),
                                    fontSizeSp = 14f,
                                    color = Color(0xFFC5CBD3)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(candidates.filter { it.name in selected }) }) {
                Text("Import selected (${selected.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun openImeSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open input method settings", Toast.LENGTH_SHORT).show()
    }
}

private fun showImePicker(context: Context) {
    try {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showInputMethodPicker()
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open keyboard picker", Toast.LENGTH_SHORT).show()
    }
}
