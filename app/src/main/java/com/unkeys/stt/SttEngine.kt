package com.unkeys.stt

import com.unkeys.data.ModelSpec
import java.io.File

data class SttLoadConfig(
    val spec: ModelSpec,
    val modelDir: File,
    val numThreads: Int = SherpaOnnxEngine.computeOptimalThreads(),
    val language: String = "",
)

data class TranscriptionResult(
    val text: String,
    val inferenceMs: Long,
    val audioMs: Long,
)

interface SttEngine {
    val loadedModelId: String?
    suspend fun load(config: SttLoadConfig)
    suspend fun transcribe(samples: FloatArray, sampleRate: Int = 16000): TranscriptionResult
    suspend fun unload()
}
