package com.safari.zyra.core.network

import com.safari.zyra.core.data.SettingsRepository
import com.safari.zyra.core.data.security.ApiKeyStore
import com.safari.zyra.core.data.settings.ZyraSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiToolConversationClientTest {
    @Test
    fun injectsSummaryIntoSystemInstructionAndOmitsEmptyTools() = runTest {
        var capturedRequestJson = ""
        val engine = MockEngine { request ->
            capturedRequestJson = (request.body as TextContent).text
            respond(
                content = ByteReadChannel("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Done\"}]}}]}\n\n"),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/event-stream")
            )
        }
        val http = HttpClient(engine)
        try {
            val settings = mockk<SettingsRepository>()
            every { settings.settings } returns flowOf(ZyraSettings(textModelId = "test-model", systemPrompt = "Base prompt"))
            val keys = mockk<ApiKeyStore>()
            every { keys.hasKey } returns MutableStateFlow(true)
            every { keys.read() } returns "test-key"

            val client = GeminiToolConversationClient(
                apiKeyStore = keys,
                settings = settings,
                model = GeminiRestToolModel(http),
                executor = GeminiToolExecutor { _, _ -> GeminiToolExecution("SUCCESS", "ok") }
            )

            val output = client.streamReply(
                history = listOf(
                    GeminiTurn("summary", "User prefers dark mode."),
                    GeminiTurn("user", "Hi"),
                    GeminiTurn("assistant", "Hello!")
                ),
                userText = "Summarize",
                declarations = emptyList()
            ).toList().joinToString("")

            assertEquals("Done", output)
            val parsed = JSONObject(capturedRequestJson)
            assertFalse(parsed.has("tools"))
            val sysText = parsed.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text")
            assertTrue(sysText.contains("User prefers dark mode."))
            val contents = parsed.getJSONArray("contents")
            assertEquals(3, contents.length())
            assertEquals("user", contents.getJSONObject(0).getString("role"))
            assertEquals("model", contents.getJSONObject(1).getString("role"))
            assertEquals("user", contents.getJSONObject(2).getString("role"))
        } finally {
            http.close()
        }
    }

    @Test(expected = GeminiFailure.Unauthorized::class)
    fun maps401ToUnauthorizedFailure() = runTest {
        val engine = MockEngine {
            respond(
                content = ByteReadChannel("""{"error":{"message":"API key not valid"}}"""),
                status = HttpStatusCode.Unauthorized,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val http = HttpClient(engine)
        try {
            GeminiRestToolModel(http).streamGenerate(
                apiKey = "bad-key",
                modelId = "test-model",
                systemPrompt = "Test",
                contents = listOf(GeminiToolTurn("user", listOf(GeminiPart.Text("Hi")))),
                declarations = emptyList()
            ).toList()
        } finally {
            http.close()
        }
    }
}
