package com.safari.zyra.device.control

import com.safari.zyra.core.data.settings.ZyraSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LocalFastPathTest {
    @Test
    fun matchesEnglishCommands() {
        val torch = LocalFastPath.match("Turn on flashlight")
        assertNotNull(torch)
        assertEquals("flashlight", torch!!.toolName)
        assertEquals(true, torch.arguments.getBoolean("enabled"))

        val timer = LocalFastPath.match("Set a timer for 5 minutes called Tea")
        assertNotNull(timer)
        assertEquals("set_timer", timer!!.toolName)
        assertEquals(300, timer.arguments.getInt("seconds"))
        assertEquals("Tea", timer.arguments.getString("message"))

        val app = LocalFastPath.match("Open WhatsApp")
        assertNotNull(app)
        assertEquals("open_app", app!!.toolName)
        assertEquals("WhatsApp", app.arguments.getString("label"))

        val briefing = LocalFastPath.match("Daily briefing!")
        assertNotNull(briefing)
        assertEquals("daily_briefing", briefing!!.toolName)

        val volume = LocalFastPath.match("Set volume to 80%")
        assertNotNull(volume)
        assertEquals("volume", volume!!.toolName)
        assertEquals(80, volume.arguments.getInt("percent"))

        val call = LocalFastPath.match("Call +923001234567")
        assertNotNull(call)
        assertEquals("call", call!!.toolName)
        assertEquals("+923001234567", call.arguments.getString("number"))
    }

    @Test
    fun matchesRomanUrduCommands() {
        val app = LocalFastPath.match("WhatsApp kholo")
        assertNotNull(app)
        assertEquals("open_app", app!!.toolName)
        assertEquals("WhatsApp", app.arguments.getString("label"))

        val torch = LocalFastPath.match("torch jalao")
        assertNotNull(torch)
        assertEquals("flashlight", torch!!.toolName)
        assertEquals(true, torch.arguments.getBoolean("enabled"))

        val timer = LocalFastPath.match("10 minute ka timer lagao")
        assertNotNull(timer)
        assertEquals("set_timer", timer!!.toolName)
        assertEquals(600, timer.arguments.getInt("seconds"))

        val volume = LocalFastPath.match("awaz 60")
        assertNotNull(volume)
        assertEquals("volume", volume!!.toolName)
        assertEquals(60, volume.arguments.getInt("percent"))
    }

    @Test
    fun ignoresConversationalPrompts() {
        assertNull(LocalFastPath.match("Explain quantum physics in simple words"))
        assertNull(LocalFastPath.match("What is the capital of Pakistan?"))
        assertNull(LocalFastPath.match("   "))
    }

    @Test
    fun tryExecuteRespectsToolToggles() = runTest {
        val engine = mockk<ToolExecutionEngine>()
        val disabled = ZyraSettings(toolsEnabled = false, toolToggles = mapOf("flashlight" to true))
        assertNull(LocalFastPath.tryExecute("Turn on flashlight", disabled, engine))

        val toolOff = ZyraSettings(toolsEnabled = true, toolToggles = mapOf("flashlight" to false))
        assertNull(LocalFastPath.tryExecute("Turn on flashlight", toolOff, engine))

        val enabled = ZyraSettings(toolsEnabled = true, toolToggles = mapOf("flashlight" to true))
        coEvery { engine.executeTool("flashlight", any()) } returns ToolResult.Success("Flashlight on")
        val result = LocalFastPath.tryExecute("Turn on flashlight", enabled, engine)
        assertNotNull(result)
        assertEquals("flashlight", result!!.first.toolName)
        assertEquals(ToolResult.Success("Flashlight on"), result.second)
        coVerify(exactly = 1) { engine.executeTool("flashlight", any()) }
    }
}
