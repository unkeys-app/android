package com.unkeys.stt

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import kotlin.math.sqrt

/**
 * Resolves available microphone input devices for both the recorder and Settings UI.
 */
object AudioInputHelper {
    const val MODE_AUTO = ""
    const val MODE_BUILTIN = "builtin"
    const val MODE_WIRED = "wired"
    const val MODE_BLUETOOTH = "bluetooth"

    fun listInputDevices(context: Context): List<AudioDeviceInfo> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
        return am.getDevices(AudioManager.GET_DEVICES_INPUTS).toList()
    }

    fun findDevice(context: Context, mode: String): AudioDeviceInfo? {
        if (mode.isEmpty()) return null
        val inputs = listInputDevices(context)
        return when (mode) {
            MODE_BUILTIN -> inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
            MODE_WIRED -> inputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE
            }
            MODE_BLUETOOTH -> inputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
            else -> null
        }
    }

    fun describeDevice(device: AudioDeviceInfo): String {
        val name = device.productName?.toString()?.trim().orEmpty()
        val typeLabel = when (device.type) {
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Phone"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired"
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "USB"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && device.type == AudioDeviceInfo.TYPE_BLE_HEADSET) {
                "Bluetooth LE"
            } else {
                "Mic"
            }
        }
        return if (name.isNotEmpty() && !name.equals("Android", ignoreCase = true)) {
            "$name ($typeLabel)"
        } else {
            typeLabel
        }
    }
}

/**
 * Captures 16 kHz mono 16-bit PCM microphone audio and converts it to normalized float samples.
 * Supports preferred microphone routing (built-in / wired / Bluetooth), optional transient audio
 * focus + media muting, and optional low-latency headphone sidetone monitoring.
 */
class AudioRecorder(
    private val context: Context,
    private val sampleRate: Int = 16000,
    private val onAmplitude: (Float) -> Unit,
    private val onDurationTick: (Int) -> Unit,
    private val onMaxDurationReached: () -> Unit,
) {
    @Volatile
    private var recording = false
    private var workerThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var monitorTrack: AudioTrack? = null
    private val pcmChunks = mutableListOf<ShortArray>()
    private val pcmLock = Any()

    private val audioManager: AudioManager?
        get() = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var mutedMusicStream = false
    private var btRouted = false
    private var usedCommDevice = false

    @SuppressLint("MissingPermission")
    fun start(
        preferredMic: String = AudioInputHelper.MODE_AUTO,
        muteSystemSounds: Boolean = false,
        enableMonitoring: Boolean = false,
    ): Boolean {
        if (recording) return true

        val am = audioManager
        if (muteSystemSounds && am != null) {
            acquireMuteAndFocus(am)
        }
        if (am != null && preferredMic == AudioInputHelper.MODE_BLUETOOTH) {
            routeBluetoothMic(am)
        }

        val minBufferBytes = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBufferBytes <= 0) {
            cleanupAudioRouting()
            return false
        }

        val bufferBytes = if (enableMonitoring) {
            maxOf(minBufferBytes, 320 * 4) // low-latency ~40ms buffer when monitoring
        } else {
            maxOf(minBufferBytes, sampleRate / 5 * 2) // >= 200ms buffer
        }

        val source = if (preferredMic == AudioInputHelper.MODE_BLUETOOTH) {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        } else {
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        }
        val recorder = AudioRecord(
            source,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferBytes,
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            cleanupAudioRouting()
            return false
        }

        val targetDevice = AudioInputHelper.findDevice(context, preferredMic)
        if (targetDevice != null) {
            try {
                recorder.setPreferredDevice(targetDevice)
            } catch (_: Exception) {
            }
        }

        val track = if (enableMonitoring) createMonitorTrack() else null

        synchronized(pcmLock) { pcmChunks.clear() }
        audioRecord = recorder
        monitorTrack = track
        recording = true
        track?.play()
        recorder.startRecording()

        workerThread = Thread({
            val readSize = if (enableMonitoring) 320 else 1600 // 20ms when monitoring, 100ms otherwise
            val chunk = ShortArray(readSize)
            var totalSamples = 0
            var lastSecond = -1
            var ampAccumSq = 0.0
            var ampAccumCount = 0
            val maxSamples = sampleRate * MAX_DURATION_SEC

            while (recording) {
                val read = recorder.read(chunk, 0, chunk.size)
                if (read > 0) {
                    val copy = chunk.copyOf(read)
                    synchronized(pcmLock) { pcmChunks.add(copy) }
                    totalSamples += read

                    if (track != null) {
                        try {
                            track.write(copy, 0, read, AudioTrack.WRITE_NON_BLOCKING)
                        } catch (_: Exception) {
                        }
                    }

                    for (i in 0 until read) {
                        val norm = copy[i] / 32768.0
                        ampAccumSq += norm * norm
                    }
                    ampAccumCount += read
                    if (ampAccumCount >= 1600) {
                        val rms = sqrt(ampAccumSq / ampAccumCount).toFloat()
                        onAmplitude((rms * 4.5f).coerceIn(0f, 1f))
                        ampAccumSq = 0.0
                        ampAccumCount = 0
                    }

                    val sec = totalSamples / sampleRate
                    if (sec != lastSecond) {
                        lastSecond = sec
                        onDurationTick(sec)
                    }

                    if (totalSamples >= maxSamples) {
                        recording = false
                        onMaxDurationReached()
                        break
                    }
                }
            }
        }, "UnkeysAudioCapture").apply { start() }

        return true
    }

    fun stop(): FloatArray {
        val wasRecording = recording
        recording = false

        val thread = workerThread
        workerThread = null
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            thread?.join(600)
        } catch (_: InterruptedException) {
        }
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null

        try {
            monitorTrack?.stop()
        } catch (_: Exception) {
        }
        try {
            monitorTrack?.release()
        } catch (_: Exception) {
        }
        monitorTrack = null

        cleanupAudioRouting()
        onAmplitude(0f)

        if (!wasRecording && pcmChunks.isEmpty()) return FloatArray(0)

        return synchronized(pcmLock) {
            val total = pcmChunks.sumOf { it.size }
            val result = FloatArray(total)
            var offset = 0
            for (chunk in pcmChunks) {
                for (sample in chunk) {
                    result[offset++] = sample / 32768.0f
                }
            }
            pcmChunks.clear()
            result
        }
    }

    fun cancel() {
        stop()
        synchronized(pcmLock) { pcmChunks.clear() }
    }

    private fun createMonitorTrack(): AudioTrack? {
        return try {
            val minOut = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minOut <= 0) return null
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val fmt = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(fmt)
                .setBufferSizeInBytes(maxOf(minOut, 320 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } catch (_: Exception) {
            null
        }
    }

    private fun acquireMuteAndFocus(am: AudioManager) {
        try {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAcceptsDelayedFocusGain(false)
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        } catch (_: Exception) {
        }
        try {
            if (!am.isStreamMute(AudioManager.STREAM_MUSIC)) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                mutedMusicStream = true
            }
        } catch (_: Exception) {
        }
    }

    private fun routeBluetoothMic(am: AudioManager) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val btOut = am.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
                if (btOut != null && am.setCommunicationDevice(btOut)) {
                    usedCommDevice = true
                    btRouted = true
                }
            } else {
                @Suppress("DEPRECATION")
                am.startBluetoothSco()
                @Suppress("DEPRECATION")
                am.isBluetoothScoOn = true
                btRouted = true
            }
        } catch (_: Exception) {
        }
    }

    private fun cleanupAudioRouting() {
        val am = audioManager ?: return
        if (btRouted) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && usedCommDevice) {
                    am.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    am.isBluetoothScoOn = false
                    @Suppress("DEPRECATION")
                    am.stopBluetoothSco()
                }
            } catch (_: Exception) {
            }
            btRouted = false
            usedCommDevice = false
        }
        if (mutedMusicStream) {
            try {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            } catch (_: Exception) {
            }
            mutedMusicStream = false
        }
        focusRequest?.let { req ->
            try {
                am.abandonAudioFocusRequest(req)
            } catch (_: Exception) {
            }
            focusRequest = null
        }
    }

    companion object {
        const val MAX_DURATION_SEC = 180
    }
}
