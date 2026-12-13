package com.safari.zyra.feature.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.safari.zyra.core.network.GeminiModel
import com.safari.zyra.core.network.GeminiModelCapability
import com.safari.zyra.core.ui.brand.PlasmaAura
import com.safari.zyra.core.ui.brand.ZyraLogo
import com.safari.zyra.core.ui.components.GlassSurface
import com.safari.zyra.core.ui.components.StatusPill
import com.safari.zyra.core.ui.components.ZyraScaffold
import com.safari.zyra.core.ui.theme.ZyraColors
import com.safari.zyra.feature.voice.InstalledVoiceLocaleCatalog
import java.util.Locale

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    var page by remember { mutableIntStateOf(0) }
    var apiKey by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("en-US") }
    var search by remember { mutableStateOf("") }
    var enableStarterTools by remember { mutableStateOf(false) }
    var languageExpanded by remember { mutableStateOf(false) }
    val installedLocales = remember { mutableStateOf(listOf(Locale.getDefault())) }
    var microphoneGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    DisposableEffect(context, microphoneGranted) {
        val catalog = InstalledVoiceLocaleCatalog(context) { installedLocales.value = it }
        onDispose { catalog.close() }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        microphoneGranted = it
    }
    val pages = listOf("Welcome", "Gemini API key", "Choose models", "Microphone", "Voice language", "Ready")

    ZyraScaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.onboarding_header),
                    color = ZyraColors.cyan,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                StatusPill(text = "Step ${page + 1} of ${pages.size}")
            }

            LinearProgressIndicator(
                progress = { (page + 1).toFloat() / pages.size.toFloat() },
                modifier = Modifier.fillMaxWidth(),
                color = ZyraColors.cyan,
                trackColor = ZyraColors.glass
            )

            Text(
                text = pages[page],
                style = MaterialTheme.typography.headlineMedium,
                color = ZyraColors.text,
                fontWeight = FontWeight.Bold
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                GlassSurface(glow = page == 0 || page == 5) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (page) {
                            0 -> {
                                Box(
                                    modifier = Modifier.fillMaxWidth().height(130.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    PlasmaAura(modifier = Modifier.size(130.dp), intensity = 0.9f)
                                    ZyraLogo(progress = 1f, modifier = Modifier.size(92.dp))
                                }
                                Text(
                                    text = stringResource(R.string.onboarding_welcome_body),
                                    color = ZyraColors.text,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Button(
                                    onClick = { page++ },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ZyraColors.cyan,
                                        contentColor = ZyraColors.background
                                    )
                                ) {
                                    Text(stringResource(R.string.onboarding_get_started), fontWeight = FontWeight.Bold)
                                }
                            }

                            1 -> {
                                Text(
                                    "Create a key in Google AI Studio. Your key stays encrypted on this device via Android Keystore.",
                                    color = ZyraColors.muted,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/app/apikey"))
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Open Google AI Studio") }
                                OutlinedTextField(
                                    value = apiKey,
                                    onValueChange = { apiKey = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Gemini API key") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation()
                                )
                                Button(
                                    onClick = { viewModel.validateAndLoadModels(apiKey) },
                                    enabled = apiKey.isNotBlank() && !state.loading,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (state.loading) "Validating…" else "Validate key and load models")
                                }
                                state.error?.let {
                                    Text(it, color = ZyraColors.error, style = MaterialTheme.typography.bodySmall)
                                }
                                if (state.models.isNotEmpty()) {
                                    StatusPill(text = "${state.models.size} models loaded", color = ZyraColors.success)
                                    Button(
                                        onClick = { page++ },
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ZyraColors.cyan,
                                            contentColor = ZyraColors.background
                                        )
                                    ) { Text("Continue", fontWeight = FontWeight.Bold) }
                                }
                            }

                            2 -> {
                                Text(
                                    "Models are fetched from Google's API using your saved key. You can also enter a model ID manually.",
                                    color = ZyraColors.muted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                OutlinedTextField(
                                    value = search,
                                    onValueChange = { search = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Search models") },
                                    singleLine = true
                                )
                                Text("Text model", color = ZyraColors.cyan, style = MaterialTheme.typography.labelMedium)
                                ModelDropdown(
                                    selected = state.selectedTextModel,
                                    options = state.models.filter { GeminiModelCapability.TEXT in it.capabilities }
                                        .filter { it.displayName.contains(search, true) || it.id.contains(search, true) },
                                    onSelect = viewModel::selectTextModel
                                )
                                Text("Live model (optional)", color = ZyraColors.magenta, style = MaterialTheme.typography.labelMedium)
                                ModelDropdown(
                                    selected = state.selectedLiveModel,
                                    options = state.models.filter { GeminiModelCapability.LIVE in it.capabilities }
                                        .filter { it.displayName.contains(search, true) || it.id.contains(search, true) },
                                    onSelect = viewModel::selectLiveModel
                                )
                                OutlinedTextField(
                                    value = state.selectedTextModel,
                                    onValueChange = viewModel::selectTextModel,
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Manual text model ID") },
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = state.selectedLiveModel,
                                    onValueChange = viewModel::selectLiveModel,
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Manual Live model ID") },
                                    singleLine = true
                                )
                            }

                            3 -> {
                                Text(
                                    "ZYRA uses the microphone only when you tap the voice orb. Nothing is recorded in the background.",
                                    color = ZyraColors.muted,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                StatusPill(
                                    text = if (microphoneGranted) "Microphone granted" else "Microphone not granted",
                                    color = if (microphoneGranted) ZyraColors.success else ZyraColors.warning
                                )
                                OutlinedButton(
                                    onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Allow microphone") }
                                Text(
                                    "You can skip this and grant microphone access later when you first use voice.",
                                    color = ZyraColors.muted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            4 -> {
                                Text(
                                    "Choose the language Zyra should use for speech recognition and spoken replies.",
                                    color = ZyraColors.muted,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                val languages = installedLocales.value
                                OutlinedButton(
                                    onClick = { languageExpanded = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val selected = languages.firstOrNull { it.toLanguageTag() == language }
                                    Text(selected?.displayName ?: language)
                                }
                                DropdownMenu(expanded = languageExpanded, onDismissRequest = { languageExpanded = false }) {
                                    languages.forEach { locale ->
                                        DropdownMenuItem(
                                            text = { Text("${locale.displayName} (${locale.toLanguageTag()})") },
                                            onClick = { language = locale.toLanguageTag(); languageExpanded = false }
                                        )
                                    }
                                }
                            }

                            5 -> {
                                Text(
                                    "Your setup is ready! You can adjust your key, models, voice, tools and privacy any time in Settings.",
                                    color = ZyraColors.text,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                        Text(
                                            text = stringResource(R.string.onboarding_starter_tools_title),
                                            color = ZyraColors.text,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = stringResource(R.string.onboarding_starter_tools_summary),
                                            color = ZyraColors.muted,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    Switch(
                                        checked = enableStarterTools,
                                        onCheckedChange = { enableStarterTools = it }
                                    )
                                }
                                state.error?.let {
                                    Text(it, color = ZyraColors.error, style = MaterialTheme.typography.bodySmall)
                                }
                                Button(
                                    onClick = { viewModel.finish(language, enableStarterTools, onFinished) },
                                    enabled = state.selectedTextModel.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ZyraColors.cyan,
                                        contentColor = ZyraColors.background
                                    )
                                ) {
                                    Text(stringResource(R.string.onboarding_finish), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (page > 0) {
                    OutlinedButton(onClick = { page-- }) { Text("Back") }
                } else {
                    Spacer(Modifier)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (page == 3) {
                        OutlinedButton(onClick = { page++ }) { Text("Skip") }
                    }
                    if (page in 2..4) {
                        Button(onClick = { page++ }) {
                            Text(if (page == 4) "Review" else "Continue")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelDropdown(
    selected: String,
    options: List<GeminiModel>,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = options.firstOrNull { it.id == selected }?.let { "${it.displayName}  •  ${it.id}" }
                    ?: selected.ifBlank { "Select a model" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { model ->
                DropdownMenuItem(
                    text = {
                        Text("${model.displayName}\n${model.id}\nInput: ${model.inputTokenLimit ?: "—"} • Output: ${model.outputTokenLimit ?: "—"}")
                    },
                    onClick = { onSelect(model.id); expanded = false }
                )
            }
        }
    }
}
