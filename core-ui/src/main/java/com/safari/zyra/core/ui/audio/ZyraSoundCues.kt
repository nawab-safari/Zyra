package com.safari.zyra.core.ui.audio

import android.media.AudioManager
import android.media.ToneGenerator

object ZyraSoundCues {
    fun playListenStart() = playTone(ToneGenerator.TONE_PROP_BEEP, 75)
    fun playSuccess() = playTone(ToneGenerator.TONE_PROP_ACK, 90)
    fun playStop() = playTone(ToneGenerator.TONE_PROP_BEEP2, 70)

    private fun playTone(tone: Int, durationMs: Int) {
        Thread {
            var generator: ToneGenerator? = null
            try {
                generator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 24)
                generator.startTone(tone, durationMs)
                Thread.sleep(durationMs.toLong() + 40L)
            } catch (_: Throwable) {
                // Never fail user flows if the device audio hardware rejects ToneGenerator.
            } finally {
                runCatching { generator?.release() }
            }
        }.apply {
            name = "zyra-sound-cue"
            isDaemon = true
            start()
        }
    }
}
