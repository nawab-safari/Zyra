package com.safari.zyra.core.network

import com.safari.zyra.core.data.SettingsRepository
import com.safari.zyra.core.data.security.ApiKeyStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

@Singleton
class GeminiToolConversationClient @Inject constructor(
    private val apiKeyStore: ApiKeyStore,
    private val settings: SettingsRepository,
    private val model: GeminiRestToolModel,
    private val executor: GeminiToolExecutor
) {
    fun streamReply(
        history: List<GeminiTurn>,
        userText: String,
        declarations: List<GeminiFunctionDeclaration>,
        systemPromptOverride: String? = null,
        image: GeminiImage? = null
    ): Flow<String> = flow {
        val config = settings.settings.first()
        val key = apiKeyStore.read()
        if (key.isBlank()) throw GeminiFailure.MissingKey()
        if (config.textModelId.isBlank()) throw GeminiFailure.MissingModel()
        val summary = history.firstOrNull { it.role == "summary" }?.text.orEmpty()
        var remainingTokens = HISTORY_TOKEN_BUDGET
        val budgetedHistory = history.asSequence()
            .filter { it.role != "summary" }
            .toList()
            .asReversed()
            .takeWhile { turn ->
                val cost = (turn.text.length + 3) / 4 + 4
                if (cost > remainingTokens) false else { remainingTokens -= cost; true }
            }
            .asReversed()
        val basePrompt = systemPromptOverride ?: config.systemPrompt
        val effectivePrompt = if (summary.isBlank()) basePrompt
            else "$basePrompt\n\nRolling conversation summary (older turns):\n$summary"
        val turns = budgetedHistory.map {
            GeminiToolTurn(
                if (it.role == "assistant" || it.role == "model") "model" else "user",
                listOf(GeminiPart.Text(it.text))
            )
        }.toMutableList()
        val userParts = buildList<GeminiPart> {
            add(GeminiPart.Text(userText))
            image?.let { attachment ->
                add(GeminiPart.Raw(org.json.JSONObject().put("inlineData", org.json.JSONObject()
                    .put("mimeType", attachment.mimeType)
                    .put("data", java.util.Base64.getEncoder().encodeToString(attachment.bytes)))))
            }
        }
        turns += GeminiToolTurn("user", userParts)
        val loop = GeminiToolLoop(object : GeminiToolModel {
            override fun generate(
                contents: List<GeminiToolTurn>,
                declarations: List<GeminiFunctionDeclaration>
            ): Flow<GeminiPart> = model.streamGenerate(
                key,
                config.textModelId,
                effectivePrompt,
                contents,
                declarations,
                config.googleSearchGrounding,
                config.temperature,
                config.maxOutputTokens
            )
        }, executor)
        loop.stream(turns, declarations).collect { emit(it) }
    }

    private companion object {
        const val HISTORY_TOKEN_BUDGET = 12_000
    }
}
