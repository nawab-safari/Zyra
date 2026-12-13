package com.safari.zyra.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.safari.zyra.core.data.settings.ZyraSettings
import com.safari.zyra.core.network.GeminiModel
import com.safari.zyra.core.network.GeminiModelCapability
import com.safari.zyra.core.ui.components.GlassSurface
import com.safari.zyra.core.ui.components.StatusPill
import com.safari.zyra.core.ui.components.ZyraScaffold
import com.safari.zyra.core.ui.theme.ZyraColors
import com.safari.zyra.device.control.ToolResult
import com.safari.zyra.feature.voice.InstalledVoiceLocaleCatalog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsTab { BRAIN, VOICE, TOOLS, PRIVACY }

private data class ToolCatalogItem(
    val id: String,
    val label: String,
    val riskHint: String,
    val category: String
)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onRerunOnboarding: () -> Unit,
    onRequestAssistantRole: () -> Unit = {},
    onStopAssistant: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val memoryViewModel: MemoryViewModel = hiltViewModel()
    val actionLogViewModel: ActionLogViewModel = hiltViewModel()
    val actionEntries by actionLogViewModel.entries.collectAsState()
    val memoryFacts by memoryViewModel.facts.collectAsState()
    val memoryError by memoryViewModel.error.collectAsState()

    var selectedTab by remember { mutableStateOf(SettingsTab.BRAIN) }
    var newMemoryKey by remember { mutableStateOf("") }
    var newMemoryValue by remember { mutableStateOf("") }
    var editingMemoryId by remember { mutableStateOf<Long?>(null) }
    var settings by remember(state.settings) { mutableStateOf(state.settings) }
    var reduceEffects by remember(state.reduceEffects) { mutableStateOf(state.reduceEffects) }
    var key by remember { mutableStateOf("") }
    var modelSearch by remember { mutableStateOf("") }
    var textExpanded by remember { mutableStateOf(false) }
    var liveExpanded by remember { mutableStateOf(false) }
    var languageExpanded by remember { mutableStateOf(false) }
    var voiceExpanded by remember { mutableStateOf(false) }
    var personaExpanded by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var actionLogFilter by remember { mutableStateOf("ALL") }
    var localNotice by remember { mutableStateOf<String?>(null) }

    val installedLocales = remember { mutableStateOf(listOf(Locale.getDefault())) }
    val ttsVoices = remember { mutableStateOf(emptySet<Voice>()) }
    val ttsRef = remember { mutableStateOf<TextToSpeech?>(null) }
    val tts = remember {
        TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsRef.value?.let { engine ->
                    ttsVoices.value = engine.voices ?: emptySet()
                }
            }
        }
    }
    SideEffect { ttsRef.value = tts }
    DisposableEffect(tts) { onDispose { tts.stop(); tts.shutdown() } }
    DisposableEffect(context) {
        val catalog = InstalledVoiceLocaleCatalog(context) { installedLocales.value = it }
        onDispose { catalog.close() }
    }

    val languages = installedLocales.value
    val voices = ttsVoices.value.sortedBy { it.name }
    val personas = listOf("Friendly", "Professional", "Roman-Urdu buddy", "Custom")

    ZyraScaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Settings", style = MaterialTheme.typography.headlineSmall, color = ZyraColors.text, fontWeight = FontWeight.Bold)
                    Text("Tune Zyra's brain, voice, tools & privacy", style = MaterialTheme.typography.bodySmall, color = ZyraColors.muted)
                }
                OutlinedButton(onClick = onBack) { Text("Back") }
            }

            SettingsTabBar(selected = selectedTab, onSelect = { selectedTab = it })

            localNotice?.let { notice ->
                Text(notice, color = ZyraColors.cyan, style = MaterialTheme.typography.bodySmall)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    SettingsTab.BRAIN -> {
                        SettingsSection("Connection") {
                            StatusPill(
                                text = if (state.hasApiKey) "API Key Saved" else "No API Key",
                                color = if (state.hasApiKey) ZyraColors.success else ZyraColors.warning
                            )
                            OutlinedTextField(
                                value = key,
                                onValueChange = { key = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Replace Gemini API key") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { viewModel.saveKey(key); key = "" }, enabled = key.isNotBlank()) { Text("Save key") }
                                OutlinedButton(
                                    onClick = viewModel::testConnection,
                                    enabled = state.hasApiKey && settings.textModelId.isNotBlank()
                                ) { Text("Test connection") }
                            }
                            state.testResult?.let {
                                Text(it, color = if (it.startsWith("Connected")) ZyraColors.success else ZyraColors.error, style = MaterialTheme.typography.bodySmall)
                            }
                            state.error?.let { Text(it, color = ZyraColors.error, style = MaterialTheme.typography.bodySmall) }
                        }

                        SettingsSection("Models") {
                            Button(onClick = viewModel::loadModels, enabled = state.hasApiKey && !state.loadingModels) {
                                Text(if (state.loadingModels) "Loading…" else "Refresh model catalog")
                            }
                            OutlinedTextField(modelSearch, { modelSearch = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Search models") }, singleLine = true)
                            Text("Text model", color = ZyraColors.cyan, style = MaterialTheme.typography.labelMedium)
                            ModelPicker(
                                selected = settings.textModelId,
                                models = state.models.filter { GeminiModelCapability.TEXT in it.capabilities }
                                    .filter { it.id.contains(modelSearch, true) || it.displayName.contains(modelSearch, true) },
                                expanded = textExpanded,
                                onExpanded = { textExpanded = it },
                                onSelect = { settings = settings.copy(textModelId = it) }
                            )
                            OutlinedTextField(settings.textModelId, { settings = settings.copy(textModelId = it) }, modifier = Modifier.fillMaxWidth(), label = { Text("Manual text model ID") }, singleLine = true)

                            Text("Live voice model", color = ZyraColors.magenta, style = MaterialTheme.typography.labelMedium)
                            ModelPicker(
                                selected = settings.liveModelId,
                                models = state.models.filter { GeminiModelCapability.LIVE in it.capabilities }
                                    .filter { it.id.contains(modelSearch, true) || it.displayName.contains(modelSearch, true) },
                                expanded = liveExpanded,
                                onExpanded = { liveExpanded = it },
                                onSelect = { settings = settings.copy(liveModelId = it) }
                            )
                            OutlinedTextField(settings.liveModelId, { settings = settings.copy(liveModelId = it) }, modifier = Modifier.fillMaxWidth(), label = { Text("Manual Live model ID") }, singleLine = true)
                        }

                        SettingsSection("Persona & Response Tuning") {
                            OutlinedButton(onClick = { personaExpanded = true }) { Text("Persona: ${settings.persona}") }
                            DropdownMenu(personaExpanded, { personaExpanded = false }) {
                                personas.forEach { preset ->
                                    DropdownMenuItem(text = { Text(preset) }, onClick = {
                                        val prompt = when (preset) {
                                            "Professional" -> "You are Zyra, a concise and professional assistant. Be accurate, structured and respectful."
                                            "Roman-Urdu buddy" -> "You are Zyra, a friendly Roman Urdu speaking buddy. Reply naturally in the user's language."
                                            "Custom" -> settings.customPersona
                                            else -> ZyraSettings.DEFAULT_SYSTEM_PROMPT
                                        }
                                        settings = settings.copy(persona = preset, systemPrompt = prompt)
                                        personaExpanded = false
                                    })
                                }
                            }
                            if (settings.persona == "Custom") {
                                OutlinedTextField(
                                    value = settings.customPersona,
                                    onValueChange = { settings = settings.copy(customPersona = it, systemPrompt = it) },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Custom persona instructions") },
                                    minLines = 3
                                )
                            }
                            Text("Creativity (Temperature): ${"%.2f".format(settings.temperature)}", color = ZyraColors.text)
                            Slider(
                                value = settings.temperature,
                                onValueChange = { settings = settings.copy(temperature = it.coerceIn(0f, 2f)) },
                                valueRange = 0f..2f
                            )
                            Text("Max reply length (Tokens): ${settings.maxOutputTokens}", color = ZyraColors.text)
                            Slider(
                                value = settings.maxOutputTokens.toFloat(),
                                onValueChange = { settings = settings.copy(maxOutputTokens = ((it / 128f).roundToInt() * 128).coerceIn(256, 8192)) },
                                valueRange = 256f..8192f
                            )
                        }
                    }

                    SettingsTab.VOICE -> {
                        SettingsSection("Speech & Voice") {
                            OutlinedButton(onClick = { languageExpanded = true }) {
                                Text("Language: ${languages.firstOrNull { it.toLanguageTag() == settings.voiceLanguage }?.displayName ?: settings.voiceLanguage}")
                            }
                            if (voices.none { it.locale.toLanguageTag().equals(settings.voiceLanguage, ignoreCase = true) }) {
                                OutlinedButton(onClick = {
                                    runCatching { context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
                                        .onFailure { localNotice = "No TTS installer available on this device." }
                                }) {
                                    Text(stringResource(R.string.install_tts_language_data))
                                }
                            }
                            DropdownMenu(languageExpanded, { languageExpanded = false }) {
                                languages.forEach { locale ->
                                    DropdownMenuItem(
                                        text = { Text("${locale.displayName} (${locale.toLanguageTag()})") },
                                        onClick = { settings = settings.copy(voiceLanguage = locale.toLanguageTag()); languageExpanded = false }
                                    )
                                }
                            }
                            OutlinedButton(onClick = { voiceExpanded = true }, enabled = voices.isNotEmpty()) {
                                Text("Voice: ${voices.firstOrNull { it.name == settings.voiceName }?.name ?: settings.voiceName.ifBlank { "System default" }}")
                            }
                            DropdownMenu(voiceExpanded, { voiceExpanded = false }) {
                                voices.forEach { voice ->
                                    DropdownMenuItem(
                                        text = { Text("${voice.name} — ${voice.locale.displayName}") },
                                        onClick = { settings = settings.copy(voiceName = voice.name); voiceExpanded = false }
                                    )
                                }
                            }
                            Text("Speech speed: ${"%.2f".format(settings.voiceSpeed)}×")
                            Slider(settings.voiceSpeed, { settings = settings.copy(voiceSpeed = it) }, valueRange = .65f..1.5f)
                            Text("Pitch: ${"%.2f".format(settings.voicePitch)}×")
                            Slider(settings.voicePitch, { settings = settings.copy(voicePitch = it) }, valueRange = .7f..1.4f)

                            SettingsToggleRow(
                                title = stringResource(R.string.listen_for_stop_title),
                                summary = stringResource(R.string.listen_for_stop_summary),
                                checked = settings.listenForStopWhileSpeaking,
                                onCheckedChange = { settings = settings.copy(listenForStopWhileSpeaking = it) }
                            )
                            SettingsToggleRow(
                                title = stringResource(R.string.settings_sound_cues_title),
                                summary = stringResource(R.string.settings_sound_cues_summary),
                                checked = settings.soundCuesEnabled,
                                onCheckedChange = { settings = settings.copy(soundCuesEnabled = it) }
                            )
                            Text("Live idle auto-disconnect: ${settings.liveIdleTimeoutSeconds}s")
                            Slider(
                                value = settings.liveIdleTimeoutSeconds.toFloat(),
                                onValueChange = { settings = settings.copy(liveIdleTimeoutSeconds = ((it / 30f).roundToInt() * 30).coerceIn(30, 600)) },
                                valueRange = 30f..600f
                            )
                            Button(onClick = {
                                tts.language = Locale.forLanguageTag(settings.voiceLanguage)
                                voices.firstOrNull { it.name == settings.voiceName }?.let(tts::setVoice)
                                tts.setSpeechRate(settings.voiceSpeed)
                                tts.setPitch(settings.voicePitch)
                                tts.speak("Hello, I am Zyra. Your voice settings are ready.", TextToSpeech.QUEUE_FLUSH, null, "zyra-voice-test")
                            }) { Text("Test voice") }
                        }

                        SettingsSection("Assistant integration") {
                            Text("Set Zyra as your Android default assistant to use the system assistant gesture or power button.", color = ZyraColors.muted, style = MaterialTheme.typography.bodySmall)
                            Button(onClick = onRequestAssistantRole, modifier = Modifier.fillMaxWidth()) { Text("Set as default assistant") }
                            Text("Background wake-word listening is OFF — Zyra only listens when you tap or launch the assistant.", color = ZyraColors.muted, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = onStopAssistant, modifier = Modifier.fillMaxWidth()) { Text("Stop all assistant activity") }
                        }
                    }

                    SettingsTab.TOOLS -> {
                        SettingsSection("Quick Tool Presets") {
                            SettingsToggleRow(
                                title = "Global device-tools switch",
                                summary = "Master switch. Turn off to block all phone actions.",
                                checked = settings.toolsEnabled,
                                onCheckedChange = { enabled ->
                                    settings = settings.copy(toolsEnabled = enabled)
                                    viewModel.setToolsEnabled(enabled)
                                }
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val (enabled, toggles) = viewModel.applyToolPreset("SAFE")
                                        settings = settings.copy(toolsEnabled = enabled, toolToggles = toggles)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Safe Off") }
                                Button(
                                    onClick = {
                                        val (enabled, toggles) = viewModel.applyToolPreset("EVERYDAY")
                                        settings = settings.copy(toolsEnabled = enabled, toolToggles = toggles)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Everyday") }
                                OutlinedButton(
                                    onClick = {
                                        val (enabled, toggles) = viewModel.applyToolPreset("FULL")
                                        settings = settings.copy(toolsEnabled = enabled, toolToggles = toggles)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Full") }
                            }
                            SettingsToggleRow(
                                title = "Allow direct phone calls",
                                summary = "Requires explicit permission and confirmation of the exact number.",
                                checked = settings.directCallsEnabled,
                                enabled = settings.toolsEnabled,
                                onCheckedChange = { enabled ->
                                    settings = settings.copy(directCallsEnabled = enabled)
                                    viewModel.setDirectCallsEnabled(enabled)
                                }
                            )
                            SettingsToggleRow(
                                title = "Google Search grounding",
                                summary = "Lets Gemini fetch live web facts when answering.",
                                checked = settings.googleSearchGrounding,
                                onCheckedChange = { enabled ->
                                    settings = settings.copy(googleSearchGrounding = enabled)
                                    viewModel.setGoogleSearchGrounding(enabled)
                                }
                            )
                        }

                        val catalog = remember { buildToolCatalog() }
                        catalog.groupBy { it.category }.forEach { (category, items) ->
                            SettingsSection(category) {
                                items.forEach { item ->
                                    SettingsToggleRow(
                                        title = item.label,
                                        summary = "${item.id} · ${item.riskHint}",
                                        checked = settings.toolToggles[item.id] == true,
                                        enabled = settings.toolsEnabled,
                                        onCheckedChange = { enabled ->
                                            settings = settings.copy(toolToggles = settings.toolToggles + (item.id to enabled))
                                            viewModel.setToolEnabled(item.id, enabled)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    SettingsTab.PRIVACY -> {
                        PrivacyDashboardSection(
                            context = context,
                            lastVoiceSessionAt = settings.lastVoiceSessionAt,
                            onStopAssistant = onStopAssistant
                        )

                        SettingsSection("Action log (persistent)") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("ALL", "SUCCESS", "DENIED").forEach { filter ->
                                    FilterChip(
                                        selected = actionLogFilter == filter,
                                        onClick = { actionLogFilter = filter },
                                        label = { Text(filter, style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ZyraColors.cyan.copy(alpha = 0.2f),
                                            selectedLabelColor = ZyraColors.cyan
                                        )
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = actionLogViewModel::clear, enabled = actionEntries.isNotEmpty()) {
                                    Text("Clear", color = ZyraColors.error)
                                }
                            }
                            val visibleEntries = actionEntries.filter { entry ->
                                when (actionLogFilter) {
                                    "SUCCESS" -> entry.result is ToolResult.Success
                                    "DENIED" -> entry.result is ToolResult.Denied
                                    else -> true
                                }
                            }
                            if (visibleEntries.isEmpty()) {
                                Text("No recorded actions match this filter.", color = ZyraColors.muted, style = MaterialTheme.typography.bodySmall)
                            }
                            visibleEntries.take(25).forEach { entry ->
                                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    Text(entry.toolName, style = MaterialTheme.typography.titleSmall, color = ZyraColors.text)
                                    if (entry.argumentsSummary.isNotBlank()) {
                                        Text(entry.argumentsSummary, style = MaterialTheme.typography.bodySmall, color = ZyraColors.muted)
                                    }
                                    Text(
                                        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(entry.occurredAt)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ZyraColors.muted
                                    )
                                    val resultText = when (entry.result) {
                                        is ToolResult.Success -> "Success: " + entry.result.detail
                                        is ToolResult.NeedsUserAction -> "Awaiting confirmation: " + entry.result.detail
                                        is ToolResult.Denied -> "Denied: " + entry.result.detail
                                        is ToolResult.Failed -> "Failed: " + entry.result.detail
                                    }
                                    Text(resultText, style = MaterialTheme.typography.bodySmall, color = ZyraColors.cyan)
                                }
                            }
                        }

                        SettingsSection("Long-term memory") {
                            if (!settings.memoryConsentAsked) {
                                Text("Memory is off until you opt in. Secrets like passwords and API keys are always rejected.", style = MaterialTheme.typography.bodySmall, color = ZyraColors.muted)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { settings = settings.copy(memoryEnabled = true, memoryConsentAsked = true); viewModel.setMemoryConsent(true) }) { Text("Enable memory") }
                                    OutlinedButton(onClick = { settings = settings.copy(memoryEnabled = false, memoryConsentAsked = true); viewModel.setMemoryConsent(false) }) { Text("Not now") }
                                }
                            } else {
                                SettingsToggleRow(
                                    title = "Allow long-term memory",
                                    summary = "Remember personal preferences across chats.",
                                    checked = settings.memoryEnabled,
                                    onCheckedChange = { enabled -> settings = settings.copy(memoryEnabled = enabled); viewModel.setMemoryEnabled(enabled) }
                                )
                            }
                            memoryFacts.forEach { fact ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(fact.factKey, style = MaterialTheme.typography.titleSmall, color = ZyraColors.text)
                                        Text(fact.factValue, style = MaterialTheme.typography.bodySmall, color = ZyraColors.muted)
                                    }
                                    TextButton(onClick = {
                                        editingMemoryId = fact.id
                                        newMemoryKey = fact.factKey
                                        newMemoryValue = fact.factValue
                                    }) { Text("Edit") }
                                    TextButton(onClick = { memoryViewModel.delete(fact.id) }) { Text("Delete", color = ZyraColors.error) }
                                }
                            }
                            OutlinedTextField(newMemoryKey, { newMemoryKey = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (editingMemoryId == null) "Memory title" else "Edit title") })
                            OutlinedTextField(newMemoryValue, { newMemoryValue = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Memory fact") }, minLines = 2)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val oldId = editingMemoryId
                                        memoryViewModel.save(newMemoryKey, newMemoryValue, oldId)
                                        editingMemoryId = null
                                        newMemoryKey = ""
                                        newMemoryValue = ""
                                    },
                                    enabled = settings.memoryEnabled && newMemoryKey.isNotBlank() && newMemoryValue.isNotBlank()
                                ) { Text("Save memory") }
                                OutlinedButton(onClick = { shareText(context, memoryViewModel.export(), "text/plain") }, enabled = memoryFacts.isNotEmpty()) { Text("Export") }
                            }
                            memoryError?.let { Text(it, color = ZyraColors.error, style = MaterialTheme.typography.bodySmall) }
                        }

                        SettingsSection("Appearance & Data") {
                            SettingsToggleRow("Reduce effects", "Disable shaders and spring animations.", reduceEffects) { reduceEffects = it }
                            SettingsToggleRow("Pure black background", "Use OLED black surfaces.", settings.pureBlack) { settings = settings.copy(pureBlack = it) }
                            SettingsToggleRow("Auto-title conversations", "Generate short chat titles automatically.", settings.autoTitle) { settings = settings.copy(autoTitle = it) }

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { shareText(context, viewModel.exportJson(), "application/json") }, modifier = Modifier.weight(1f)) { Text("Export JSON") }
                                OutlinedButton(onClick = { shareText(context, viewModel.exportMarkdown(), "text/markdown") }, modifier = Modifier.weight(1f)) { Text("Export MD") }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.weight(1f)) { Text("Clear chats") }
                                OutlinedButton(onClick = viewModel::deleteKey, enabled = state.hasApiKey, modifier = Modifier.weight(1f)) { Text("Delete key") }
                            }
                            if (confirmClear) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { viewModel.clearHistory(); confirmClear = false }) { Text("Confirm clear") }
                                    OutlinedButton(onClick = { confirmClear = false }) { Text("Cancel") }
                                }
                            }
                            OutlinedButton(onClick = { viewModel.completeOnboardingAgain(); onRerunOnboarding() }, modifier = Modifier.fillMaxWidth()) {
                                Text("Run onboarding wizard again")
                            }
                        }

                        OemBatteryHelpSection(context = context, onNotice = { localNotice = it })

                        SettingsSection("About") {
                            Text("ZYRA by Safari", color = ZyraColors.text, fontWeight = FontWeight.SemiBold)
                            val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "Unknown" }
                            Text("Version $version", color = ZyraColors.muted, style = MaterialTheme.typography.bodySmall)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { openUrl(context, "https://github.com/nawab-safari/Zyra") }, modifier = Modifier.weight(1f)) { Text("Source") }
                                OutlinedButton(onClick = { openUrl(context, "https://github.com/nawab-safari/Zyra/issues/new") }, modifier = Modifier.weight(1f)) { Text("Report issue") }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = { viewModel.save(settings, reduceEffects, onBack) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = ZyraColors.cyan, contentColor = ZyraColors.background)
            ) {
                Text("Save settings", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SettingsTabBar(selected: SettingsTab, onSelect: (SettingsTab) -> Unit) {
    val tabs = listOf(
        SettingsTab.BRAIN to stringResource(R.string.settings_tab_brain),
        SettingsTab.VOICE to stringResource(R.string.settings_tab_voice),
        SettingsTab.TOOLS to stringResource(R.string.settings_tab_tools),
        SettingsTab.PRIVACY to stringResource(R.string.settings_tab_privacy)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ZyraColors.glass)
            .border(1.dp, ZyraColors.border, RoundedCornerShape(16.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEach { (tab, label) ->
            val isSelected = tab == selected
            Text(
                text = label,
                color = if (isSelected) ZyraColors.background else ZyraColors.muted,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) ZyraColors.cyan else ZyraColors.background.copy(alpha = 0f))
                    .clickable { onSelect(tab) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
private fun PrivacyDashboardSection(
    context: Context,
    lastVoiceSessionAt: Long,
    onStopAssistant: () -> Unit
) {
    val sensitivePermissions = listOf(
        Manifest.permission.RECORD_AUDIO to "Microphone",
        Manifest.permission.READ_CONTACTS to "Contacts",
        Manifest.permission.READ_CALENDAR to "Calendar",
        Manifest.permission.ACCESS_FINE_LOCATION to "Location",
        Manifest.permission.CALL_PHONE to "Direct Calls",
        Manifest.permission.CAMERA to "Camera"
    )
    val granted = sensitivePermissions.filter { (perm, _) ->
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }.map { it.second }

    val lastVoiceFormatted = remember(lastVoiceSessionAt) {
        if (lastVoiceSessionAt <= 0L) "No voice session recorded yet"
        else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(lastVoiceSessionAt))
    }

    SettingsSection(stringResource(R.string.settings_privacy_dashboard)) {
        Text("Granted sensitive permissions (${granted.size}/${sensitivePermissions.size}): ${if (granted.isEmpty()) "None" else granted.joinToString()}", color = ZyraColors.text, style = MaterialTheme.typography.bodySmall)
        Text("Last voice session: $lastVoiceFormatted", color = ZyraColors.muted, style = MaterialTheme.typography.bodySmall)
        Text("Background listening: OFF", color = ZyraColors.success, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onStopAssistant, modifier = Modifier.fillMaxWidth()) {
            Text("Stop all assistant activity", color = ZyraColors.warning)
        }
    }
}

@Composable
private fun OemBatteryHelpSection(context: Context, onNotice: (String) -> Unit) {
    val manufacturer = remember { Build.MANUFACTURER.orEmpty() }
    val guidance = remember(manufacturer) {
        when {
            manufacturer.contains("samsung", true) ->
                "Samsung One UI: Settings → Apps → Zyra → Battery → Unrestricted, and exclude Zyra from Sleeping apps."
            manufacturer.contains("xiaomi", true) || manufacturer.contains("redmi", true) || manufacturer.contains("poco", true) ->
                "Xiaomi / HyperOS: App info → Autostart (ON) & Battery saver → No restrictions."
            manufacturer.contains("oppo", true) || manufacturer.contains("realme", true) || manufacturer.contains("oneplus", true) ->
                "ColorOS / Realme / OxygenOS: App info → Battery usage → Allow background activity & Allow auto launch."
            manufacturer.contains("vivo", true) || manufacturer.contains("iqoo", true) ->
                "Vivo FuntouchOS: App info → Battery → High background power consumption."
            else ->
                "Android: Set Zyra battery usage to Unrestricted so voice sessions and timers are not killed in the background."
        }
    }
    SettingsSection(stringResource(R.string.settings_battery_help)) {
        Text("Detected device: ${manufacturer.ifBlank { "Android" }}", color = ZyraColors.cyan, style = MaterialTheme.typography.labelMedium)
        Text(guidance, color = ZyraColors.muted, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(
            onClick = {
                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                val appSettings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                runCatching { context.startActivity(intent) }
                    .recoverCatching { context.startActivity(appSettings) }
                    .onFailure { onNotice("Unable to open system battery settings.") }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Open battery settings")
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    summary: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = ZyraColors.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(summary, color = ZyraColors.muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    GlassSurface {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = ZyraColors.cyan, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun ModelPicker(
    selected: String,
    models: List<GeminiModel>,
    expanded: Boolean,
    onExpanded: (Boolean) -> Unit,
    onSelect: (String) -> Unit
) {
    Column {
        OutlinedButton(onClick = { onExpanded(true) }, modifier = Modifier.fillMaxWidth()) {
            Text(selected.ifBlank { "Choose from catalog" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded, { onExpanded(false) }) {
            models.forEach { model ->
                DropdownMenuItem(
                    text = { Text("${model.displayName} — ${model.id}\nTokens: ${model.inputTokenLimit ?: "—"} in / ${model.outputTokenLimit ?: "—"} out") },
                    onClick = { onSelect(model.id); onExpanded(false) }
                )
            }
        }
    }
}

private fun buildToolCatalog(): List<ToolCatalogItem> = listOf(
    ToolCatalogItem("open_app", "Open apps", "Automatic", "Apps & Web"),
    ToolCatalogItem("list_installed_apps", "List installed apps", "Automatic", "Apps & Web"),
    ToolCatalogItem("open_url", "Open web links", "Automatic", "Apps & Web"),
    ToolCatalogItem("web_search", "Open web search", "Automatic", "Apps & Web"),
    ToolCatalogItem("navigation", "Open navigation", "Automatic", "Apps & Web"),
    ToolCatalogItem("call", "Open dialer (you tap Call)", "Ask every time", "Calls & Messaging"),
    ToolCatalogItem("call_direct", "Place direct call (needs permission)", "Ask every time", "Calls & Messaging"),
    ToolCatalogItem("message", "Prefill SMS (you tap Send)", "Ask every time", "Calls & Messaging"),
    ToolCatalogItem("get_contacts", "Look up contacts", "Ask once", "Calls & Messaging"),
    ToolCatalogItem("set_alarm", "Create alarm", "Ask once", "Clock & Calendar"),
    ToolCatalogItem("set_timer", "Create timer", "Ask once", "Clock & Calendar"),
    ToolCatalogItem("calendar_event", "Create calendar event", "Ask once", "Clock & Calendar"),
    ToolCatalogItem("read_calendar", "Read upcoming calendar events", "Ask once", "Clock & Calendar"),
    ToolCatalogItem("daily_briefing", "Daily briefing (time, battery, schedule)", "Automatic", "Clock & Calendar"),
    ToolCatalogItem("flashlight", "Flashlight", "Ask once", "Device Settings"),
    ToolCatalogItem("volume", "Media volume", "Ask once", "Device Settings"),
    ToolCatalogItem("media_control", "Media play / pause / next / previous", "Ask once", "Device Settings"),
    ToolCatalogItem("device_info", "Battery & connectivity status", "Automatic", "Device Settings"),
    ToolCatalogItem("wifi_settings", "Open Wi-Fi panel", "Automatic", "Device Settings"),
    ToolCatalogItem("bluetooth_settings", "Open Bluetooth settings", "Automatic", "Device Settings"),
    ToolCatalogItem("brightness", "Screen brightness (system permission)", "Ask once", "Device Settings"),
    ToolCatalogItem("current_location", "Read current location", "Ask once", "Personal Data & Memory"),
    ToolCatalogItem("clipboard_read", "Read clipboard when asked", "Ask every time", "Personal Data & Memory"),
    ToolCatalogItem("notification_summary", "Summarize notifications", "Ask once", "Personal Data & Memory"),
    ToolCatalogItem("remember_fact", "Remember a fact", "Ask once", "Personal Data & Memory"),
    ToolCatalogItem("forget_fact", "Forget a saved fact", "Ask every time", "Personal Data & Memory")
)

private fun shareText(context: Context, value: String, mime: String) {
    val intent = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_TEXT, value)
    runCatching { context.startActivity(Intent.createChooser(intent, "Export Zyra chat")) }
}

private fun openUrl(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
