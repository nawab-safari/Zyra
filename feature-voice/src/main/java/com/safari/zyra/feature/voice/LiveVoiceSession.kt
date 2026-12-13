package com.safari.zyra.feature.voice

import com.safari.zyra.core.data.SettingsRepository
import com.safari.zyra.core.data.security.ApiKeyStore
import com.safari.zyra.core.network.GeminiLiveEvent
import com.safari.zyra.core.network.GeminiLiveTransport
import com.safari.zyra.device.control.ToolExecutionEngine
import com.safari.zyra.device.control.ToolRegistry
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class LiveVoiceUiState(
    val status: String = "Idle",
    val inputCaption: String = "",
    val outputCaption: String = "",
    val audioRoute: LiveAudioRoute = LiveAudioRoute.SPEAKER,
    val error: String? = null
)

/**
 * Owns a complete explicit Gemini Live microphone session. No connection is made
 * and no microphone is opened until start() is called by a visible, permissioned UI.
 */
@Singleton
class LiveVoiceSession @Inject constructor(
    private val transport: GeminiLiveTransport,
    private val audio: LiveAudioEngine,
    private val settings: SettingsRepository,
    private val keys: ApiKeyStore,
    private val fastVoiceSession: VoiceSession,
    private val toolRegistry: ToolRegistry,
    private val toolEngine: ToolExecutionEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutableState = MutableStateFlow(LiveVoiceUiState())
    val state: StateFlow<LiveVoiceUiState> = mutableState.asStateFlow()
    private var captureJob: Job? = null
    private var eventsJob: Job? = null
    private var idleJob: Job? = null
    private var activeConversationId: Long = 1L
    private var fallbackStarted = false
    @Volatile private var lastActivityAt = System.currentTimeMillis()
    private val cancelledCallIds = mutableSetOf<String>()

    fun setAudioRoute(route: LiveAudioRoute) {
        audio.setAudioRoute(route)
        mutableState.value = mutableState.value.copy(audioRoute = route)
    }

    fun start(conversationId: Long = 1L) {
        activeConversationId = conversationId
        fallbackStarted = false
        cancelledCallIds.clear()
        scope.launch {
            stopInternal()
            val currentRoute = mutableState.value.audioRoute
            mutableState.value = LiveVoiceUiState(status = "Connecting", audioRoute = currentRoute)
            try {
                val config = settings.settings.first()
                settings.recordVoiceSessionTimestamp(System.currentTimeMillis())
                val declarations = if (config.toolsEnabled) {
                    // Expose enabled non-sensitive tools directly to Live; sensitive reads stay explicit.
                    toolRegistry.declarations(config.toolToggles).filterNot {
                        it.name in setOf("clipboard_read", "call_direct", "current_location", "notification_summary")
                    }
                } else emptyList()

                transport.connect(
                    apiKey = keys.read(),
                    modelId = config.liveModelId,
                    systemInstruction = config.systemPrompt,
                    declarations = declarations,
                    temperature = config.temperature
                )
                audio.setAudioRoute(currentRoute)
                lastActivityAt = System.currentTimeMillis()
                mutableState.value = LiveVoiceUiState(status = "Listening", audioRoute = currentRoute)

                val timeoutMillis = config.liveIdleTimeoutSeconds.coerceIn(30, 600) * 1000L
                idleJob = scope.launch {
                    while (true) {
                        delay(5_000)
                        if (System.currentTimeMillis() - lastActivityAt >= timeoutMillis) {
                            stopInternal()
                            mutableState.value = LiveVoiceUiState(
                                status = "Error",
                                audioRoute = currentRoute,
                                error = "Live session ended automatically after ${config.liveIdleTimeoutSeconds}s of inactivity."
                            )
                            break
                        }
                    }
                }

                eventsJob = scope.launch {
                    transport.events().collect { event ->
                        when (event) {
                            GeminiLiveEvent.Ready -> {
                                lastActivityAt = System.currentTimeMillis()
                                mutableState.value = mutableState.value.copy(status = "Listening")
                            }
                            is GeminiLiveEvent.Audio -> {
                                lastActivityAt = System.currentTimeMillis()
                                audio.playPcm24kMono(event.pcm24Khz)
                            }
                            is GeminiLiveEvent.InputCaption -> {
                                lastActivityAt = System.currentTimeMillis()
                                mutableState.value = mutableState.value.copy(
                                    inputCaption = (mutableState.value.inputCaption + event.text).takeLast(600)
                                )
                            }
                            is GeminiLiveEvent.OutputCaption -> {
                                lastActivityAt = System.currentTimeMillis()
                                mutableState.value = mutableState.value.copy(
                                    outputCaption = (mutableState.value.outputCaption + event.text).takeLast(800)
                                )
                            }
                            is GeminiLiveEvent.ToolCallCancellation -> {
                                cancelledCallIds += event.ids
                            }
                            is GeminiLiveEvent.ToolCall -> {
                                lastActivityAt = System.currentTimeMillis()
                                val responses = event.calls
                                    .filter { call -> call.id == null || call.id !in cancelledCallIds }
                                    .map { call ->
                                        val result = runCatching {
                                            withTimeout(12_000) { toolEngine.execute(call.name, call.arguments) }
                                        }.getOrElse {
                                            com.safari.zyra.core.network.GeminiToolExecution("FAILED", it.message ?: "Tool timed out.")
                                        }
                                        val responseObj = JSONObject()
                                            .put("status", result.status)
                                            .put("detail", result.detail)
                                        Triple(call.id, call.name, responseObj)
                                    }
                                if (responses.isNotEmpty()) {
                                    runCatching { transport.sendToolResponse(responses) }
                                }
                            }
                            GeminiLiveEvent.Interrupted -> {
                                lastActivityAt = System.currentTimeMillis()
                                audio.interruptPlayback()
                            }
                            is GeminiLiveEvent.GoAway -> fallbackToFast("Gemini is ending the Live session. Continuing in Fast voice.")
                            is GeminiLiveEvent.Failure -> fallbackToFast("Live voice disconnected (${event.message}). Continuing in Fast voice.")
                        }
                    }
                }
                captureJob = scope.launch {
                    try {
                        audio.capturePcm16kMono().collect { pcm ->
                            if (hasVoiceEnergy(pcm)) lastActivityAt = System.currentTimeMillis()
                            transport.sendPcm16kMono(pcm)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        fallbackToFast("Live microphone or network failed (${failure.message ?: "connection lost"}). Continuing in Fast voice.")
                    }
                }
            } catch (failure: Exception) {
                mutableState.value = LiveVoiceUiState(
                    status = "Error",
                    audioRoute = currentRoute,
                    error = failure.message ?: "Could not start Gemini Live."
                )
                stopInternal()
            }
        }
    }

    private fun hasVoiceEnergy(pcm16Le: ByteArray): Boolean {
        var peak = 0
        var i = 0
        while (i + 1 < pcm16Le.size) {
            val sample = (pcm16Le[i].toInt() and 0xFF) or (pcm16Le[i + 1].toInt() shl 8)
            val absSample = kotlin.math.abs(sample.toShort().toInt())
            if (absSample > peak) peak = absSample
            if (peak > 700) return true
            i += 4
        }
        return false
    }

    fun sendText(text: String) {
        if (text.isBlank()) return
        lastActivityAt = System.currentTimeMillis()
        scope.launch {
            runCatching { transport.sendText(text.trim()) }
                .onFailure { mutableState.value = mutableState.value.copy(error = it.message ?: "Could not send text.") }
        }
    }

    private fun fallbackToFast(message: String) {
        if (fallbackStarted) return
        fallbackStarted = true
        stopInternal()
        mutableState.value = LiveVoiceUiState(status = "Fast voice", audioRoute = mutableState.value.audioRoute, error = message)
        fastVoiceSession.startListening(activeConversationId)
    }

    fun stop() {
        scope.launch {
            stopInternal()
            mutableState.value = LiveVoiceUiState(audioRoute = mutableState.value.audioRoute)
        }
    }

    private fun stopInternal() {
        idleJob?.cancel()
        captureJob?.cancel()
        eventsJob?.cancel()
        idleJob = null
        captureJob = null
        eventsJob = null
        transport.close()
        audio.close()
    }
}
