package com.safari.zyra.feature.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecord.Builder as RecordBuilder
import android.media.AudioTrack
import android.media.AudioTrack.Builder
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

enum class LiveAudioRoute { SPEAKER, EARPIECE, BLUETOOTH }

/**
 * Platform boundary for Gemini Live PCM. Calling capturePcm16kMono is the explicit
 * point at which microphone capture begins; connecting a WebSocket never opens it.
 */
interface LiveAudioEngine : Closeable {
    fun capturePcm16kMono(): Flow<ByteArray>
    suspend fun playPcm24kMono(pcm: ByteArray)
    fun interruptPlayback()
    fun setAudioRoute(route: LiveAudioRoute) {}
}

class AndroidLiveAudioEngine @Inject constructor(
    @ApplicationContext private val context: Context
) : LiveAudioEngine {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val capturing = AtomicBoolean(false)
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var player: AudioTrack? = null
    @Volatile private var echoCanceler: AcousticEchoCanceler? = null
    @Volatile private var noiseSuppressor: NoiseSuppressor? = null

    override fun setAudioRoute(route: LiveAudioRoute) {
        val manager = audioManager ?: return
        runCatching {
            manager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetTypes = when (route) {
                    LiveAudioRoute.SPEAKER -> setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
                    LiveAudioRoute.EARPIECE -> setOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
                    LiveAudioRoute.BLUETOOTH -> setOf(
                        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                        AudioDeviceInfo.TYPE_BLE_HEADSET,
                        AudioDeviceInfo.TYPE_HEARING_AID
                    )
                }
                val device = manager.availableCommunicationDevices.firstOrNull { it.type in targetTypes }
                if (device != null) manager.setCommunicationDevice(device)
                else manager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                when (route) {
                    LiveAudioRoute.SPEAKER -> {
                        manager.stopBluetoothSco()
                        manager.isBluetoothScoOn = false
                        manager.isSpeakerphoneOn = true
                    }
                    LiveAudioRoute.EARPIECE -> {
                        manager.stopBluetoothSco()
                        manager.isBluetoothScoOn = false
                        manager.isSpeakerphoneOn = false
                    }
                    LiveAudioRoute.BLUETOOTH -> {
                        manager.isSpeakerphoneOn = false
                        manager.startBluetoothSco()
                        manager.isBluetoothScoOn = true
                    }
                }
            }
        }
    }

    override fun capturePcm16kMono(): Flow<ByteArray> = flow {
        check(capturing.compareAndSet(false, true)) { "Microphone capture is already active." }
        val minBuffer = AudioRecord.getMinBufferSize(
            INPUT_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            capturing.set(false)
            error("This device does not support 16 kHz PCM recording.")
        }
        val audioRecord = try {
            RecordBuilder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(INPUT_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuffer * 2, CHUNK_BYTES * 2))
                .build()
        } catch (failure: Throwable) {
            capturing.set(false)
            throw failure
        }
        recorder = audioRecord
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(audioRecord.audioSessionId)?.apply { enabled = true }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(audioRecord.audioSessionId)?.apply { enabled = true }
            }
            audioRecord.startRecording()
            val chunk = ByteArray(CHUNK_BYTES)
            while (capturing.get()) {
                currentCoroutineContext().ensureActive()
                val count = withContext(Dispatchers.IO) { audioRecord.read(chunk, 0, chunk.size) }
                if (count > 0) {
                    val usableBytes = count - (count % 2)
                    if (usableBytes > 0) emit(if (usableBytes == chunk.size) chunk.copyOf() else chunk.copyOf(usableBytes))
                } else if (count < 0) {
                    error("Microphone read failed: $count")
                }
            }
        } finally {
            capturing.set(false)
            runCatching { audioRecord.stop() }
            audioRecord.release()
            recorder = null
            echoCanceler?.release()
            noiseSuppressor?.release()
            echoCanceler = null
            noiseSuppressor = null
        }
    }

    override suspend fun playPcm24kMono(pcm: ByteArray) = withContext(Dispatchers.IO) {
        require(pcm.isNotEmpty() && pcm.size % 2 == 0)
        val track = player ?: run {
            val minBuffer = AudioTrack.getMinBufferSize(
                OUTPUT_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            check(minBuffer > 0) { "This device does not support 24 kHz PCM playback." }
            Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(OUTPUT_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuffer, pcm.size * 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also { player = it; it.play() }
        }
        var offset = 0
        while (offset < pcm.size) {
            val written = track.write(pcm, offset, pcm.size - offset)
            check(written > 0) { "AudioTrack write failed: $written" }
            offset += written
        }
    }

    override fun interruptPlayback() {
        player?.let { runCatching { it.pause(); it.flush(); it.play() } }
    }

    override fun close() {
        capturing.set(false)
        recorder?.let { runCatching { it.stop() } }
        recorder = null
        player?.let { runCatching { it.pause(); it.flush(); it.stop() }; it.release() }
        player = null
        runCatching {
            audioManager?.let { manager ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    manager.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    manager.stopBluetoothSco()
                    @Suppress("DEPRECATION")
                    manager.isBluetoothScoOn = false
                    @Suppress("DEPRECATION")
                    manager.isSpeakerphoneOn = false
                }
                manager.mode = AudioManager.MODE_NORMAL
            }
        }
    }

    private companion object {
        const val INPUT_RATE = 16_000
        const val OUTPUT_RATE = 24_000
        const val CHUNK_BYTES = 3_200 // 100 ms, 16-bit mono at 16 kHz
    }
}
