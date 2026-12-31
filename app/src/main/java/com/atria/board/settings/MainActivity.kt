package com.atria.board.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atria.board.R
import com.atria.board.font.FontEntry
import com.atria.board.font.FontRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val openFontPicker = intent?.getBooleanExtra(EXTRA_OPEN_FONT_PICKER, false) ?: false
        val fontRepo = FontRepository.get(this)
        setContent {
            AtriaTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    OnboardingScreen(
                        fontRepository = fontRepo,
                        openFontPickerOnStart = openFontPicker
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
private fun OnboardingScreen(
    fontRepository: FontRepository,
    openFontPickerOnStart: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeFontName by remember { mutableStateOf(fontRepository.getActiveName()) }
    var fonts by remember { mutableStateOf(fontRepository.getFonts()) }
    var showFontPicker by remember { mutableStateOf(openFontPickerOnStart) }
    var isImporting by remember { mutableStateOf(false) }

    // Listen for font changes
    DisposableEffect(fontRepository) {
        val listener = object : FontRepository.FontChangeListener {
            override fun onFontChanged(entry: FontEntry) {
                activeFontName = entry.name
                fonts = fontRepository.getFonts()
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
            val result = withContext(Dispatchers.IO) {
                // Take persistable permission if possible (nice to have)
                try {
                    context.contentResolver.takePersistableReadPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                    // Not all providers support persistable permissions; we copy the file anyway.
                }
                fontRepository.importFromUri(uri)
            }
            isImporting = false
            if (result != null) {
                activeFontName = fontRepository.getActiveName()
                fonts = fontRepository.getFonts()
                Toast.makeText(context, context.getString(R.string.font_imported), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, context.getString(R.string.font_import_failed), Toast.LENGTH_LONG).show()
            }
        }
    }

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
            onClick = { openImeSettings(context) }
        )

        Spacer(modifier = Modifier.height(16.dp))

        StepCard(
            title = stringResource(R.string.step_pick_title),
            description = stringResource(R.string.step_pick_desc),
            buttonLabel = stringResource(R.string.step_pick_button),
            onClick = { showImePicker(context) }
        )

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
                    text = stringResource(R.string.active_font_label, activeFontName),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        enabled = !isImporting,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text(if (isImporting) "Importing..." else stringResource(R.string.step_font_button))
                    }
                    OutlinedButton(onClick = {
                        fonts = fontRepository.getFonts()
                        showFontPicker = true
                    }) {
                        Text("Choose font")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Privacy: Atria Board has no audio recording permission and no network access. Everything stays on your device.",
            fontSize = 13.sp,
            color = Color(0xFF8A9098)
        )
        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showFontPicker) {
        FontPickerDialog(
            fonts = fonts,
            activeName = activeFontName,
            onDismiss = { showFontPicker = false },
            onSelect = { name ->
                fontRepository.setActiveFont(name)
                activeFontName = fontRepository.getActiveName()
                showFontPicker = false
            }
        )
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
private fun FontPickerDialog(
    fonts: List<FontEntry>,
    activeName: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        title = { Text("Choose keyboard font") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                fonts.forEach { entry ->
                    val isActive = entry.name == activeName
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(entry.name) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isActive) "● ${entry.name}" else "○ ${entry.name}",
                            fontSize = 16.sp,
                            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (fonts.isEmpty()) {
                    Text("No fonts available.", color = Color(0xFFB0B6BE))
                }
            }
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
