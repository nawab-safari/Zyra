@file:OptIn(ExperimentalMaterial3Api::class)

package com.safari.zyra.feature.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.safari.zyra.core.data.chat.ChatMessage
import com.safari.zyra.core.data.chat.Conversation
import com.safari.zyra.core.ui.PerformanceTier
import com.safari.zyra.core.ui.audio.ZyraSoundCues
import com.safari.zyra.core.ui.brand.JellyOrb
import com.safari.zyra.core.ui.brand.PlasmaAura
import com.safari.zyra.core.ui.brand.ZyraLogo
import com.safari.zyra.core.ui.components.jellyClickable
import com.safari.zyra.core.ui.theme.ZyraColors
import com.safari.zyra.device.control.PendingToolAction
import com.safari.zyra.device.control.ToolRisk
import com.safari.zyra.feature.voice.LiveAudioRoute
import com.safari.zyra.feature.voice.VoiceState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    onOpenSettings: () -> Unit,
    sharedText: String? = null,
    sharedImage: Uri? = null,
    onSharedContentConsumed: () -> Unit = {},
    viewModel: ChatViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tier = remember { PerformanceTier.current(context) }
    val listState = rememberLazyListState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var inputText by remember { mutableStateOf("") }
    var attachedImageUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var attachMenuExpanded by remember { mutableStateOf(false) }
    var zoomImagePath by remember { mutableStateOf<String?>(null) }
    var pendingVoiceMode by remember { mutableStateOf<String?>(null) }
    var showLiveNoticeDialog by remember { mutableStateOf(false) }

    LaunchedEffect(sharedText, sharedImage) {
        if (!sharedText.isNullOrBlank() || sharedImage != null) {
            if (!sharedText.isNullOrBlank()) {
                inputText = if (inputText.isBlank()) sharedText else "$inputText\n$sharedText"
            }
            if (sharedImage != null) {
                attachedImageUri = sharedImage
            }
            onSharedContentConsumed()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) attachedImageUri = uri
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) attachedImageUri = pendingCameraUri
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val requestedMode = pendingVoiceMode
        pendingVoiceMode = null
        if (granted) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            if (state.settings.soundCuesEnabled) ZyraSoundCues.playListenStart()
            if (requestedMode == "live") viewModel.startLiveVoice() else viewModel.startVoice()
        } else {
            viewModel.voicePermissionDenied()
        }
    }

    val toolPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        val pending = state.pendingToolAction ?: return@rememberLauncherForActivityResult
        if (results.values.all { it }) {
            viewModel.confirmToolAction(pending.id)
        } else {
            viewModel.cancelToolAction(pending.id)
        }
    }

    val isLiveActive = state.liveVoiceState.status != "Idle" && state.liveVoiceState.status != "Error"
    val statusText by remember(state.voiceState, state.liveVoiceState, state.isStreaming, state.hasApiKey, state.settings.textModelId) {
        derivedStateOf {
            when {
                isLiveActive -> "Live · ${state.liveVoiceState.status}"
                state.voiceState is VoiceState.Listening -> "Listening"
                state.voiceState is VoiceState.Thinking || state.isStreaming -> "Thinking"
                state.voiceState is VoiceState.Speaking -> "Speaking"
                !state.hasApiKey || state.settings.textModelId.isBlank() -> "Setup"
                else -> "Ready"
            }
        }
    }
    val statusColor = when {
        isLiveActive || state.voiceState is VoiceState.Speaking -> ZyraColors.magenta
        state.voiceState is VoiceState.Listening -> ZyraColors.cyan
        state.voiceState is VoiceState.Thinking || state.isStreaming -> ZyraColors.violet
        !state.hasApiKey || state.settings.textModelId.isBlank() -> ZyraColors.warning
        else -> ZyraColors.success
    }

    val lastMessageId = state.messages.lastOrNull()?.id
    LaunchedEffect(lastMessageId, state.isStreaming, state.streamingText.length) {
        val targetIndex = (state.messages.size + if (state.isStreaming) 1 else 0) - 1
        if (targetIndex >= 0) {
            runCatching { listState.animateScrollToItem(targetIndex) }
        }
    }

    val activeConversationTitle = remember(state.conversations, state.activeConversationId) {
        state.conversations.firstOrNull { it.id == state.activeConversationId }?.title ?: "New chat"
    }
    val lastAssistantId = remember(state.messages) {
        state.messages.lastOrNull { it.role == "assistant" }?.id
    }

    val launchVoice: (String) -> Unit = { mode ->
        if (mode == "live" && !state.settings.liveNoticeAccepted) {
            showLiveNoticeDialog = true
        } else {
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                if (state.settings.soundCuesEnabled) ZyraSoundCues.playListenStart()
                if (mode == "live") viewModel.startLiveVoice() else viewModel.startVoice()
            } else {
                pendingVoiceMode = mode
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val sendCurrentPrompt: () -> Unit = {
        if ((inputText.isNotBlank() || attachedImageUri != null) && !state.isStreaming) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            val textToSend = inputText
            val imageToSend = attachedImageUri
            inputText = ""
            attachedImageUri = null
            viewModel.sendMessage(textToSend, imageToSend)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = state.voiceState is VoiceState.Idle,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = ZyraColors.surface,
                drawerContentColor = ZyraColors.text,
                modifier = Modifier.widthIn(max = 320.dp).fillMaxHeight()
            ) {
                ConversationsDrawerContent(
                    state = state,
                    onNewChat = {
                        viewModel.newConversation()
                        scope.launch { drawerState.close() }
                    },
                    onSelectConversation = { id ->
                        viewModel.openConversation(id)
                        scope.launch { drawerState.close() }
                    },
                    onRenameConversation = { id, title -> viewModel.renameConversation(id, title) },
                    onDeleteConversation = { id -> viewModel.deleteConversation(id) },
                    onSearch = { query -> viewModel.searchMessages(query) },
                    onOpenSettings = {
                        scope.launch { drawerState.close() }
                        onOpenSettings()
                    }
                )
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            ZyraColors.background,
                            ZyraColors.surface.copy(alpha = if (tier == PerformanceTier.BASIC) 0.4f else 0.72f),
                            ZyraColors.background
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .imePadding()
            ) {
                ChatTopBar(
                    conversationTitle = activeConversationTitle,
                    statusText = statusText,
                    statusColor = statusColor,
                    isLiveActive = isLiveActive,
                    liveConfigured = state.settings.liveModelId.isNotBlank() && state.hasApiKey,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onToggleLive = {
                        if (isLiveActive) viewModel.stopLiveVoice() else launchVoice("live")
                    },
                    onOpenSettings = onOpenSettings
                )

                if (state.liveVoiceState.status != "Idle") {
                    LiveSessionBanner(
                        status = state.liveVoiceState.status,
                        inputCaption = state.liveVoiceState.inputCaption,
                        outputCaption = state.liveVoiceState.outputCaption,
                        audioRoute = state.liveVoiceState.audioRoute,
                        error = state.liveVoiceState.error,
                        onRouteSelect = { route -> viewModel.setLiveAudioRoute(route) },
                        onStop = { viewModel.stopLiveVoice() }
                    )
                }

                state.error?.let { message ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(ZyraColors.error.copy(alpha = 0.14f))
                            .border(1.dp, ZyraColors.error.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = message,
                            color = ZyraColors.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.dismissError() }) {
                            Text("Dismiss", color = ZyraColors.error)
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (state.messages.isEmpty() && !state.isStreaming) {
                        ChatEmptyState(
                            needsSetup = !state.hasApiKey || state.settings.textModelId.isBlank(),
                            reduceEffects = state.reduceEffects,
                            onOpenSettings = onOpenSettings,
                            onQuickPrompt = { prompt ->
                                if (state.hasApiKey && state.settings.textModelId.isNotBlank()) {
                                    viewModel.sendMessage(prompt)
                                } else {
                                    inputText = prompt
                                }
                            },
                            onPickPhoto = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onStartVoice = { launchVoice("fast") }
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.messages, key = { it.id }) { message ->
                                AnimatedVisibility(
                                    visible = true,
                                    enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 6 }
                                ) {
                                    ChatMessageBubble(
                                        message = message,
                                        isLastAssistant = message.id == lastAssistantId,
                                        onCopy = {
                                            val clean = parseToolMessage(message.text)?.detail ?: message.text
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("Zyra message", clean))
                                        },
                                        onShare = {
                                            val clean = parseToolMessage(message.text)?.detail ?: message.text
                                            val share = Intent(Intent.ACTION_SEND)
                                                .setType("text/plain")
                                                .putExtra(Intent.EXTRA_TEXT, clean)
                                            context.startActivity(Intent.createChooser(share, "Share message"))
                                        },
                                        onRegenerate = { viewModel.regenerateLastReply() },
                                        onDelete = { viewModel.deleteMessage(message.id) },
                                        onOpenSettings = onOpenSettings,
                                        onImageClick = { path -> zoomImagePath = path }
                                    )
                                }
                            }
                            if (state.isStreaming) {
                                item(key = "streaming-assistant") {
                                    StreamingAssistantBubble(
                                        text = state.streamingText,
                                        reduceEffects = state.reduceEffects
                                    )
                                }
                            }
                        }
                    }
                }

                QuickModeChipsRow(
                    selectedPersona = state.settings.persona,
                    onSelectPersona = { preset -> viewModel.setQuickPersona(preset) }
                )

                attachedImageUri?.let { uri ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(ZyraColors.glass)
                            .border(1.dp, ZyraColors.cyan.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = uri,
                            contentDescription = stringResource(R.string.chat_image_attached),
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.chat_image_attached),
                            color = ZyraColors.text,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { attachedImageUri = null }) {
                            Text(stringResource(R.string.chat_remove), color = ZyraColors.cyan)
                        }
                    }
                }

                ChatInputBar(
                    inputText = inputText,
                    onInputChange = { inputText = it },
                    isStreaming = state.isStreaming,
                    hasAttachment = attachedImageUri != null,
                    voiceState = state.voiceState,
                    reduceEffects = state.reduceEffects,
                    attachMenuExpanded = attachMenuExpanded,
                    onAttachMenuChange = { attachMenuExpanded = it },
                    onPickGallery = {
                        attachMenuExpanded = false
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onTakePhoto = {
                        attachMenuExpanded = false
                        runCatching {
                            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                            val photoFile = File(dir, "capture_${System.currentTimeMillis()}.jpg")
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
                            pendingCameraUri = uri
                            cameraLauncher.launch(uri)
                        }
                    },
                    onSend = sendCurrentPrompt,
                    onMicClick = {
                        if (state.voiceState is VoiceState.Idle) launchVoice("fast")
                        else viewModel.stopVoice()
                    }
                )

                ContactLinksRow(reduceEffects = state.reduceEffects)
            }

            if (state.voiceState !is VoiceState.Idle) {
                VoiceModeScreen(
                    state = state.voiceState,
                    reduceEffects = state.reduceEffects,
                    onStop = { viewModel.stopVoice() },
                    onDismiss = { viewModel.stopVoice() }
                )
            }
        }
    }

    state.pendingToolAction?.let { pending ->
        ToolConfirmationSheet(
            pending = pending,
            onConfirm = {
                val missing = pending.requiredPermissions.filter {
                    ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isEmpty()) {
                    viewModel.confirmToolAction(pending.id)
                } else {
                    toolPermissionLauncher.launch(missing.toTypedArray())
                }
            },
            onCancel = { viewModel.cancelToolAction(pending.id) }
        )
    }

    if (showLiveNoticeDialog) {
        AlertDialog(
            onDismissRequest = { showLiveNoticeDialog = false },
            containerColor = ZyraColors.surface,
            title = { Text("Gemini Live Voice", color = ZyraColors.text) },
            text = {
                Text(
                    "Live mode streams real-time audio over a persistent WebSocket connection and may incur Gemini API usage charges. Zyra automatically disconnects after ${state.settings.liveIdleTimeoutSeconds}s of inactivity.",
                    color = ZyraColors.muted,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = {
                    showLiveNoticeDialog = false
                    viewModel.acceptLiveNotice()
                    val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    if (hasMic) {
                        viewModel.startLiveVoice()
                    } else {
                        pendingVoiceMode = "live"
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }) { Text("Start Live") }
            },
            dismissButton = {
                TextButton(onClick = { showLiveNoticeDialog = false }) { Text("Cancel") }
            }
        )
    }

    zoomImagePath?.let { path ->
        ZoomImageDialog(path = path, onDismiss = { zoomImagePath = null })
    }
}

@Composable
private fun ChatTopBar(
    conversationTitle: String,
    statusText: String,
    statusColor: Color,
    isLiveActive: Boolean,
    liveConfigured: Boolean,
    onOpenDrawer: () -> Unit,
    onToggleLive: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(ZyraColors.glass)
                .border(1.dp, ZyraColors.border, CircleShape)
                .clickable(onClick = onOpenDrawer),
            contentAlignment = Alignment.Center
        ) {
            ZyraLogo(progress = 1f, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenDrawer)
                .padding(horizontal = 4.dp, vertical = 2.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "ZYRA",
                    color = ZyraColors.text,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
                Surface(
                    color = statusColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50),
                    contentColor = statusColor
                ) {
                    Text(
                        text = statusText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Text(
                text = "☰ $conversationTitle",
                color = ZyraColors.muted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (liveConfigured || isLiveActive) {
            AssistChip(
                onClick = onToggleLive,
                label = {
                    Text(
                        text = if (isLiveActive) "Stop Live" else "Live",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isLiveActive) ZyraColors.magenta else ZyraColors.cyan
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = if (isLiveActive) ZyraColors.magenta.copy(alpha = 0.16f) else ZyraColors.glass
                )
            )
        }
        IconButton(onClick = onOpenSettings) {
            Icon(
                painter = painterResource(R.drawable.ic_zyra_settings),
                contentDescription = stringResource(R.string.settings_title),
                tint = ZyraColors.text
            )
        }
    }
}

@Composable
private fun LiveSessionBanner(
    status: String,
    inputCaption: String,
    outputCaption: String,
    audioRoute: LiveAudioRoute,
    error: String?,
    onRouteSelect: (LiveAudioRoute) -> Unit,
    onStop: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ZyraColors.glass)
            .border(
                1.dp,
                Brush.linearGradient(listOf(ZyraColors.cyan.copy(0.6f), ZyraColors.magenta.copy(0.5f))),
                RoundedCornerShape(16.dp)
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Gemini Live · $status",
                color = ZyraColors.cyan,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onStop) {
                Text("Stop", color = ZyraColors.magenta)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LiveAudioRoute.entries.forEach { route ->
                val selected = route == audioRoute
                FilterChip(
                    selected = selected,
                    onClick = { onRouteSelect(route) },
                    label = {
                        Text(
                            route.name.lowercase().replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ZyraColors.cyan.copy(alpha = 0.22f),
                        selectedLabelColor = ZyraColors.cyan
                    )
                )
            }
        }
        if (inputCaption.isNotBlank()) {
            Text("You: $inputCaption", color = ZyraColors.muted, style = MaterialTheme.typography.bodySmall)
        }
        if (outputCaption.isNotBlank()) {
            Text("Zyra: $outputCaption", color = ZyraColors.text, style = MaterialTheme.typography.bodySmall)
        }
        error?.let {
            Text(it, color = ZyraColors.warning, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private data class QuickActionCardItem(
    val title: String,
    val subtitle: String,
    val onClick: () -> Unit
)

@Composable
private fun ChatEmptyState(
    needsSetup: Boolean,
    reduceEffects: Boolean,
    onOpenSettings: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onStartVoice: () -> Unit
) {
    val actions = listOf(
        QuickActionCardItem("Daily briefing", "Time, battery & schedule") { onQuickPrompt("Daily briefing") },
        QuickActionCardItem("5-min timer", "Instant local timer") { onQuickPrompt("Set a timer for 5 minutes") },
        QuickActionCardItem("Flashlight", "Toggle camera torch") { onQuickPrompt("Turn on flashlight") },
        QuickActionCardItem("Talk to Zyra", "Hands-free Fast voice", onStartVoice),
        QuickActionCardItem("Analyze photo", "Pick an image to inspect", onPickPhoto),
        QuickActionCardItem("Plan my day", "Organize priorities") { onQuickPrompt("Help me plan my day concisely.") }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(modifier = Modifier.size(124.dp), contentAlignment = Alignment.Center) {
            PlasmaAura(modifier = Modifier.fillMaxSize(), reduceEffects = reduceEffects, intensity = 0.9f)
            ZyraLogo(progress = 1f, modifier = Modifier.size(88.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.chat_greeting),
            color = ZyraColors.text,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.chat_subtitle),
            color = ZyraColors.muted,
            style = MaterialTheme.typography.bodyMedium
        )
        if (needsSetup) {
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onOpenSettings,
                colors = ButtonDefaults.buttonColors(containerColor = ZyraColors.cyan, contentColor = ZyraColors.background)
            ) {
                Text(stringResource(R.string.chat_setup_hint))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = "Quick actions",
            color = ZyraColors.cyan,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
        actions.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { card ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(ZyraColors.glass)
                            .border(
                                1.dp,
                                Brush.linearGradient(listOf(ZyraColors.cyan.copy(0.45f), ZyraColors.violet.copy(0.35f))),
                                RoundedCornerShape(16.dp)
                            )
                            .jellyClickable(reduceEffects = reduceEffects, onClick = card.onClick)
                            .padding(12.dp)
                    ) {
                        Text(card.title, color = ZyraColors.text, style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(2.dp))
                        Text(card.subtitle, color = ZyraColors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickModeChipsRow(
    selectedPersona: String,
    onSelectPersona: (String) -> Unit
) {
    val presets = listOf("Friendly", "Professional", "Roman-Urdu buddy")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        presets.forEach { preset ->
            val selected = selectedPersona == preset
            FilterChip(
                selected = selected,
                onClick = { onSelectPersona(preset) },
                label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = ZyraColors.glass,
                    labelColor = ZyraColors.muted,
                    selectedContainerColor = ZyraColors.cyan.copy(alpha = 0.18f),
                    selectedLabelColor = ZyraColors.cyan
                )
            )
        }
    }
}

private data class ParsedToolCard(val toolName: String, val status: String, val detail: String)

private fun parseToolMessage(raw: String): ParsedToolCard? {
    if (!raw.startsWith("[ZYRA_TOOL|")) return null
    val end = raw.indexOf(']')
    if (end <= 11) return null
    val header = raw.substring(11, end).split('|')
    if (header.size != 2) return null
    return ParsedToolCard(
        toolName = header[0],
        status = header[1],
        detail = raw.substring(end + 1).trim()
    )
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    isLastAssistant: Boolean,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onRegenerate: () -> Unit,
    onDelete: () -> Unit,
    onOpenSettings: () -> Unit,
    onImageClick: (String) -> Unit
) {
    val isUser = message.role == "user"
    val toolCard = if (!isUser) parseToolMessage(message.text) else null
    val shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isUser) 18.dp else 6.dp,
        bottomEnd = if (isUser) 6.dp else 18.dp
    )
    val borderBrush = if (isUser) {
        Brush.linearGradient(listOf(ZyraColors.violet.copy(0.65f), ZyraColors.magenta.copy(0.45f)))
    } else {
        Brush.linearGradient(listOf(ZyraColors.cyan.copy(0.48f), ZyraColors.violet.copy(0.32f)))
    }
    val bubbleColor = if (isUser) ZyraColors.surfaceElevated else ZyraColors.glass
    val timeLabel = remember(message.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 330.dp)
                .clip(shape)
                .background(bubbleColor)
                .border(1.dp, borderBrush, shape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            message.imagePath?.let { path ->
                AsyncImage(
                    model = File(path),
                    contentDescription = stringResource(R.string.chat_image_attached),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onImageClick(path) },
                    contentScale = ContentScale.Crop
                )
            }
            if (toolCard != null) {
                val badgeColor = when (toolCard.status) {
                    "SUCCESS" -> ZyraColors.success
                    "DENIED" -> ZyraColors.warning
                    "PENDING" -> ZyraColors.cyan
                    else -> ZyraColors.error
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(color = badgeColor.copy(alpha = 0.16f), shape = RoundedCornerShape(50)) {
                        Text(
                            text = "${toolCard.toolName} · ${toolCard.status}",
                            color = badgeColor,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                SelectionContainer {
                    Text(toolCard.detail, color = ZyraColors.text, style = MaterialTheme.typography.bodyMedium)
                }
                if (toolCard.status == "DENIED") {
                    TextButton(
                        onClick = onOpenSettings,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
                    ) {
                        Text("Review in Settings →", color = ZyraColors.cyan, style = MaterialTheme.typography.labelSmall)
                    }
                }
            } else {
                SelectionContainer {
                    if (isUser) {
                        Text(
                            text = message.text,
                            color = ZyraColors.text,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        ZyraMarkdown(source = message.text)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(timeLabel, color = ZyraColors.muted, style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = onCopy, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                        Text(stringResource(R.string.chat_copy), color = ZyraColors.cyan, style = MaterialTheme.typography.labelSmall)
                    }
                    if (!isUser) {
                        TextButton(onClick = onShare, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                            Text(stringResource(R.string.chat_share), color = ZyraColors.muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (isLastAssistant) {
                        TextButton(onClick = onRegenerate, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                            Text(stringResource(R.string.chat_regenerate), color = ZyraColors.muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    TextButton(onClick = onDelete, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                        Text(stringResource(R.string.chat_delete), color = ZyraColors.error, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingAssistantBubble(text: String, reduceEffects: Boolean) {
    val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 18.dp)
    val borderBrush = Brush.linearGradient(listOf(ZyraColors.cyan.copy(0.65f), ZyraColors.violet.copy(0.45f)))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Column(
            modifier = Modifier
                .widthIn(max = 330.dp)
                .clip(shape)
                .background(ZyraColors.glass)
                .border(1.dp, borderBrush, shape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (text.isBlank()) {
                JellyTypingDots(reduceEffects = reduceEffects)
            } else {
                ZyraMarkdown(source = text)
            }
        }
    }
}

@Composable
private fun JellyTypingDots(reduceEffects: Boolean) {
    val transition = rememberInfiniteTransition(label = "typing-dots")
    Row(
        modifier = Modifier.padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) { index ->
            val phase by if (reduceEffects) {
                remember { mutableFloatStateOf(1f) }
            } else {
                transition.animateFloat(
                    initialValue = 0.7f,
                    targetValue = 1.25f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(480, delayMillis = index * 120, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "dot-$index"
                )
            }
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .graphicsLayer { scaleX = phase; scaleY = phase }
                    .background(ZyraColors.cyan, CircleShape)
            )
        }
    }
}

@Composable
private fun ChatInputBar(
    inputText: String,
    onInputChange: (String) -> Unit,
    isStreaming: Boolean,
    hasAttachment: Boolean,
    voiceState: VoiceState,
    reduceEffects: Boolean,
    attachMenuExpanded: Boolean,
    onAttachMenuChange: (Boolean) -> Unit,
    onPickGallery: () -> Unit,
    onTakePhoto: () -> Unit,
    onSend: () -> Unit,
    onMicClick: () -> Unit
) {
    val amplitude = (voiceState as? VoiceState.Listening)?.amplitude ?: 0f
    val orbScaleX by animateFloatAsState(
        targetValue = 1f + amplitude * 0.22f,
        animationSpec = if (reduceEffects) tween(0) else spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow),
        label = "micScaleX"
    )
    val orbScaleY by animateFloatAsState(
        targetValue = 1f - amplitude * 0.12f,
        animationSpec = if (reduceEffects) tween(0) else spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow),
        label = "micScaleY"
    )
    val pillShape = RoundedCornerShape(28.dp)
    val rimBrush = Brush.linearGradient(listOf(ZyraColors.cyan.copy(0.55f), ZyraColors.violet.copy(0.45f), ZyraColors.magenta.copy(0.35f)))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(pillShape)
                .background(ZyraColors.glass)
                .border(1.dp, rimBrush, pillShape)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                IconButton(onClick = { onAttachMenuChange(true) }, enabled = !isStreaming) {
                    Icon(
                        painter = painterResource(R.drawable.ic_zyra_attach),
                        contentDescription = stringResource(R.string.chat_attach),
                        tint = ZyraColors.cyan
                    )
                }
                DropdownMenu(expanded = attachMenuExpanded, onDismissRequest = { onAttachMenuChange(false) }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.chat_gallery)) }, onClick = onPickGallery)
                    DropdownMenuItem(text = { Text(stringResource(R.string.chat_camera)) }, onClick = onTakePhoto)
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (inputText.isEmpty()) {
                    Text(
                        text = stringResource(R.string.chat_input_hint),
                        color = ZyraColors.muted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                BasicTextField(
                    value = inputText,
                    onValueChange = onInputChange,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(color = ZyraColors.text, fontSize = 15.sp),
                    cursorBrush = SolidColor(ZyraColors.cyan),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() })
                )
            }
            if ((inputText.isNotBlank() || hasAttachment) && !isStreaming) {
                IconButton(
                    onClick = onSend,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(ZyraColors.cyan)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_zyra_send),
                        contentDescription = "Send",
                        tint = ZyraColors.background,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            if (!reduceEffects) {
                PlasmaAura(modifier = Modifier.fillMaxSize(), reduceEffects = false, intensity = 0.65f + amplitude * 0.5f)
            }
            JellyOrb(
                modifier = Modifier
                    .size(50.dp)
                    .graphicsLayer { scaleX = orbScaleX; scaleY = orbScaleY },
                enabled = !isStreaming,
                onClick = onMicClick,
                reduceEffects = reduceEffects,
                contentDescription = "Voice input",
                stateDescription = if (voiceState is VoiceState.Idle) "Ready" else "Active"
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(ZyraColors.cyan.copy(alpha = 0.4f), ZyraColors.violet.copy(alpha = 0.5f), ZyraColors.surface)
                            )
                        )
                        .border(
                            1.5.dp,
                            Brush.linearGradient(listOf(ZyraColors.cyan, ZyraColors.magenta)),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_zyra_mic),
                        contentDescription = null,
                        tint = ZyraColors.cyan,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ContactLinksRow(reduceEffects: Boolean) {
    val context = LocalContext.current
    val items = remember {
        listOf(
            ContactLink("TikTok", R.drawable.ic_contact_tiktok, "https://www.tiktok.com/@t_safari", listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")),
            ContactLink("Instagram", R.drawable.ic_contact_instagram, "https://www.instagram.com/ig_safari", listOf("com.instagram.android")),
            ContactLink("WhatsApp", R.drawable.ic_contact_whatsapp, "https://wa.me/923170702027", listOf("com.whatsapp", "com.whatsapp.w4b")),
            ContactLink("Email", R.drawable.ic_contact_email, "mailto:darksafari6@gmail.com", emptyList())
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { index, item ->
            JellyContactIcon(item = item, index = index, reduceEffects = reduceEffects) {
                openContactLink(context, item)
            }
        }
    }
}

private data class ContactLink(
    val label: String,
    val iconRes: Int,
    val url: String,
    val preferredPackages: List<String>
)

@Composable
private fun JellyContactIcon(
    item: ContactLink,
    index: Int,
    reduceEffects: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleX by animateFloatAsState(
        targetValue = if (pressed) 1.16f else 1f,
        animationSpec = if (reduceEffects) tween(0) else spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow),
        label = "contactScaleX"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = if (reduceEffects) tween(0) else spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow),
        label = "contactScaleY"
    )
    val floatY = remember { Animatable(0f) }
    LaunchedEffect(reduceEffects) {
        if (reduceEffects) {
            floatY.snapTo(0f)
        } else {
            kotlinx.coroutines.delay(index * 180L)
            while (true) {
                floatY.animateTo(-3f, tween(1600, easing = FastOutSlowInEasing))
                floatY.animateTo(0f, tween(1600, easing = FastOutSlowInEasing))
            }
        }
    }
    Box(
        modifier = Modifier
            .size(38.dp)
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
                translationY = floatY.value
            }
            .clip(CircleShape)
            .background(ZyraColors.glass)
            .border(
                1.dp,
                Brush.linearGradient(listOf(ZyraColors.cyan.copy(0.6f), ZyraColors.violet.copy(0.5f), ZyraColors.magenta.copy(0.4f))),
                CircleShape
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .semantics { contentDescription = item.label },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(item.iconRes),
            contentDescription = item.label,
            tint = ZyraColors.text,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun openContactLink(context: Context, link: ContactLink) {
    val uri = Uri.parse(link.url)
    for (pkg in link.preferredPackages) {
        val targeted = Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (targeted.resolveActivity(context.packageManager) != null) {
            runCatching { context.startActivity(targeted); return }
        }
    }
    val fallback = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(fallback) }
}

@Composable
private fun ToolConfirmationSheet(
    pending: PendingToolAction,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = sheetState,
        containerColor = ZyraColors.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Confirm ${pending.toolName}",
                style = MaterialTheme.typography.titleLarge,
                color = ZyraColors.text
            )
            Text(
                text = if (pending.risk == ToolRisk.HIGH) "High-risk action — review the exact details before allowing."
                else "Medium-risk action — approve once for this app session.",
                style = MaterialTheme.typography.bodySmall,
                color = if (pending.risk == ToolRisk.HIGH) ZyraColors.warning else ZyraColors.cyan
            )
            Surface(
                color = ZyraColors.surfaceElevated,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = pending.preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ZyraColors.text,
                    modifier = Modifier.padding(12.dp)
                )
            }
            if (pending.requiredPermissions.isNotEmpty()) {
                Text(
                    text = "Required Android permissions: ${pending.requiredPermissions.joinToString { it.substringAfterLast('.') }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZyraColors.muted
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.common_cancel))
                }
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = ZyraColors.cyan, contentColor = ZyraColors.background)
                ) {
                    Text("Confirm")
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ConversationsDrawerContent(
    state: ChatUiState,
    onNewChat: () -> Unit,
    onSelectConversation: (Long) -> Unit,
    onRenameConversation: (Long, String) -> Unit,
    onDeleteConversation: (Long) -> Unit,
    onSearch: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var renamingId by remember { mutableStateOf<Long?>(null) }
    var renameText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ZyraLogo(progress = 1f, modifier = Modifier.size(30.dp))
            Text("Zyra Chats", style = MaterialTheme.typography.titleLarge, color = ZyraColors.text, modifier = Modifier.weight(1f))
        }
        Button(
            onClick = onNewChat,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = ZyraColors.cyan, contentColor = ZyraColors.background)
        ) {
            Text("+ New chat", fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(
            value = searchQuery,
            onValueChange = {
                searchQuery = it
                onSearch(it)
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Search all messages") },
            singleLine = true
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (searchQuery.isNotBlank()) {
                Text("Search results", style = MaterialTheme.typography.labelLarge, color = ZyraColors.cyan)
                if (state.searchResults.isEmpty()) {
                    Text("No matching messages.", color = ZyraColors.muted, style = MaterialTheme.typography.bodySmall)
                } else {
                    state.searchResults.forEach { result ->
                        Surface(
                            color = ZyraColors.surfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectConversation(result.conversation_id) }
                        ) {
                            Text(
                                text = result.text.take(120),
                                color = ZyraColors.text,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            } else {
                val grouped = remember(state.conversations) { groupConversationsByDate(state.conversations) }
                grouped.forEach { (bucket, items) ->
                    Text(bucket, style = MaterialTheme.typography.labelMedium, color = ZyraColors.cyan, modifier = Modifier.padding(top = 4.dp))
                    items.forEach { conversation ->
                        val active = conversation.id == state.activeConversationId
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) ZyraColors.surfaceElevated else ZyraColors.background.copy(alpha = 0.45f))
                                .border(1.dp, if (active) ZyraColors.cyan.copy(0.6f) else ZyraColors.border, RoundedCornerShape(12.dp))
                                .clickable { onSelectConversation(conversation.id) }
                                .padding(10.dp)
                        ) {
                            if (renamingId == conversation.id) {
                                OutlinedTextField(
                                    value = renameText,
                                    onValueChange = { renameText = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = {
                                        onRenameConversation(conversation.id, renameText)
                                        renamingId = null
                                    }) { Text("Save") }
                                    TextButton(onClick = { renamingId = null }) { Text("Cancel") }
                                }
                            } else {
                                Text(conversation.title, color = ZyraColors.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = {
                                        renamingId = conversation.id
                                        renameText = conversation.title
                                    }) { Text("Rename", color = ZyraColors.cyan) }
                                    TextButton(onClick = { onDeleteConversation(conversation.id) }) {
                                        Text("Delete", color = ZyraColors.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_title), color = ZyraColors.cyan)
        }
    }
}

private fun groupConversationsByDate(conversations: List<Conversation>): List<Pair<String, List<Conversation>>> {
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val todayStart = cal.timeInMillis
    val yesterdayStart = todayStart - 86_400_000L
    val today = mutableListOf<Conversation>()
    val yesterday = mutableListOf<Conversation>()
    val older = mutableListOf<Conversation>()
    conversations.forEach { conv ->
        when {
            conv.updatedAt >= todayStart || conv.updatedAt == 0L -> today += conv
            conv.updatedAt >= yesterdayStart -> yesterday += conv
            else -> older += conv
        }
    }
    return buildList {
        if (today.isNotEmpty()) add("Today" to today)
        if (yesterday.isNotEmpty()) add("Yesterday" to yesterday)
        if (older.isNotEmpty()) add("Older" to older)
    }
}

@Composable
private fun ZoomImageDialog(path: String, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 4f)
        offset = if (scale > 1f) offset + panChange else Offset.Zero
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = File(path),
                contentDescription = stringResource(R.string.chat_image_attached),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
                    .transformable(transformState),
                contentScale = ContentScale.Fit
            )
        }
    }
}
