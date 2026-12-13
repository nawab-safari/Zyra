package com.safari.zyra.device.control

import com.safari.zyra.core.data.settings.ZyraSettings
import org.json.JSONObject

data class FastPathMatch(
    val toolName: String,
    val arguments: JSONObject,
    val responsePrefix: String = ""
)

object LocalFastPath {
    private val openAppEnglish = Regex("""^(?:open|launch|start)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val openAppUrdu = Regex("""^(.+?)\s+(?:kholo|khol\s+do|chalao)$""", RegexOption.IGNORE_CASE)
    private val timerEnglish = Regex("""^(?:set\s+(?:a\s+)?)?timer\s+(?:for\s+)?(\d+)\s*(seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h)(?:\s+(?:called|for|labeled)\s+(.+))?$""", RegexOption.IGNORE_CASE)
    private val timerUrdu = Regex("""^(\d+)\s*(minute|min|second|sec|ghanta)\s+ka\s+timer(?:\s+lagao)?$""", RegexOption.IGNORE_CASE)
    private val volumeRegex = Regex("""^(?:set\s+)?(?:media\s+)?(?:volume|awaz)\s+(?:to\s+)?(\d{1,3})\s*%?$""", RegexOption.IGNORE_CASE)
    private val callNumberRegex = Regex("""^(?:call|dial)\s+([+0-9][0-9*#(). -]{2,38})$""", RegexOption.IGNORE_CASE)

    fun match(rawPrompt: String): FastPathMatch? {
        val text = rawPrompt.trim().replace(Regex("""[.!?]+$"""), "").trim()
        if (text.isBlank()) return null
        val lower = text.lowercase()

        when {
            lower in setOf("flashlight on", "turn on flashlight", "turn flashlight on", "torch on", "turn on torch", "torch jalao", "flashlight jalao") ->
                return FastPathMatch("flashlight", JSONObject().put("enabled", true))
            lower in setOf("flashlight off", "turn off flashlight", "turn flashlight off", "torch off", "turn off torch", "torch band karo", "flashlight band karo") ->
                return FastPathMatch("flashlight", JSONObject().put("enabled", false))
            lower in setOf("wifi settings", "open wifi settings", "open wi-fi settings", "wi-fi settings") ->
                return FastPathMatch("wifi_settings", JSONObject())
            lower in setOf("bluetooth settings", "open bluetooth settings") ->
                return FastPathMatch("bluetooth_settings", JSONObject())
            lower in setOf("battery status", "check battery", "what is my battery", "battery percentage", "what time is it") ->
                return FastPathMatch("device_info", JSONObject())
            lower in setOf("daily briefing", "morning briefing", "good morning zyra", "brief me") ->
                return FastPathMatch("daily_briefing", JSONObject())
            lower in setOf("play music", "resume music", "media play") ->
                return FastPathMatch("media_control", JSONObject().put("action", "play"))
            lower in setOf("pause music", "stop music", "media pause") ->
                return FastPathMatch("media_control", JSONObject().put("action", "pause"))
            lower in setOf("next song", "next track", "skip song", "agla gana") ->
                return FastPathMatch("media_control", JSONObject().put("action", "next"))
            lower in setOf("previous song", "previous track", "pichla gana") ->
                return FastPathMatch("media_control", JSONObject().put("action", "previous"))
        }

        volumeRegex.matchEntire(text)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: return null
            return FastPathMatch("volume", JSONObject().put("percent", pct))
        }

        timerEnglish.matchEntire(text)?.let { m ->
            val count = m.groupValues[1].toIntOrNull() ?: return null
            val unit = m.groupValues[2].lowercase()
            val multiplier = when {
                unit.startsWith("h") -> 3600
                unit.startsWith("m") -> 60
                else -> 1
            }
            val seconds = (count * multiplier).coerceIn(1, 86400)
            val label = m.groupValues[3].trim()
            val args = JSONObject().put("seconds", seconds).apply {
                if (label.isNotBlank()) put("message", label)
            }
            return FastPathMatch("set_timer", args)
        }

        timerUrdu.matchEntire(text)?.let { m ->
            val count = m.groupValues[1].toIntOrNull() ?: return null
            val unit = m.groupValues[2].lowercase()
            val multiplier = when {
                unit.startsWith("g") -> 3600
                unit.startsWith("m") -> 60
                else -> 1
            }
            val seconds = (count * multiplier).coerceIn(1, 86400)
            return FastPathMatch("set_timer", JSONObject().put("seconds", seconds))
        }

        callNumberRegex.matchEntire(text)?.let { m ->
            val number = m.groupValues[1].trim()
            return FastPathMatch("call", JSONObject().put("number", number))
        }

        (openAppEnglish.matchEntire(text) ?: openAppUrdu.matchEntire(text))?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotBlank() && !target.contains("http", true) && target.length <= 60) {
                return FastPathMatch("open_app", JSONObject().put("label", target))
            }
        }

        return null
    }

    suspend fun tryExecute(
        prompt: String,
        settings: ZyraSettings,
        engine: ToolExecutionEngine
    ): Pair<FastPathMatch, ToolResult>? {
        val candidate = match(prompt) ?: return null
        if (!settings.toolsEnabled || settings.toolToggles[candidate.toolName] != true) return null
        val result = engine.executeTool(candidate.toolName, candidate.arguments)
        return candidate to result
    }
}
