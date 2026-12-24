package com.unkeys.stt

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineCanaryModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineOmnilingualAsrCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.unkeys.data.ModelFamily
import com.unkeys.data.SpeechLanguages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class SherpaOnnxEngine : SttEngine {
    private val mutex = Mutex()
    private var recognizer: OfflineRecognizer? = null
    private var currentKey: String? = null

    override var loadedModelId: String? = null
        private set

    override suspend fun load(config: SttLoadConfig) = withContext(Dispatchers.Default) {
        mutex.withLock {
            val key = "${config.spec.id}|t=${config.numThreads}|l=${config.language}"
            if (recognizer != null && currentKey == key) return@withLock

            releaseInternal()

            val dir = config.modelDir
            val files = config.spec.files
            fun path(name: String?): String {
                requireNotNull(name) { "Missing file mapping for ${config.spec.id}" }
                val file = File(dir, name)
                require(file.isFile) { "Model file not found: ${file.absolutePath}" }
                return file.absolutePath
            }

            val modelConfig = when (config.spec.family) {
                ModelFamily.NEMO_TRANSDUCER -> OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(
                        encoder = path(files.encoder),
                        decoder = path(files.decoder),
                        joiner = path(files.joiner),
                    ),
                    tokens = path(files.tokens),
                    numThreads = config.numThreads,
                    provider = "cpu",
                    modelType = "nemo_transducer",
                    debug = false,
                )

                ModelFamily.NEMO_CTC -> OfflineModelConfig(
                    nemo = OfflineNemoEncDecCtcModelConfig(
                        model = path(files.model),
                    ),
                    tokens = path(files.tokens),
                    numThreads = config.numThreads,
                    provider = "cpu",
                    modelType = "nemo_ctc",
                    debug = false,
                )

                ModelFamily.MOONSHINE -> OfflineModelConfig(
                    moonshine = OfflineMoonshineModelConfig(
                        preprocessor = path(files.preprocessor),
                        encoder = path(files.encoder),
                        uncachedDecoder = path(files.uncachedDecoder),
                        cachedDecoder = path(files.cachedDecoder),
                    ),
                    tokens = path(files.tokens),
                    numThreads = config.numThreads,
                    provider = "cpu",
                    modelType = "moonshine",
                    debug = false,
                )

                ModelFamily.WHISPER -> OfflineModelConfig(
                    whisper = OfflineWhisperModelConfig(
                        encoder = path(files.encoder),
                        decoder = path(files.decoder),
                        language = SpeechLanguages.sanitizeForWhisper(config.language),
                        task = "transcribe",
                    ),
                    tokens = path(files.tokens),
                    numThreads = config.numThreads,
                    provider = "cpu",
                    modelType = "whisper",
                    debug = false,
                )

                ModelFamily.SENSE_VOICE -> OfflineModelConfig(
                    senseVoice = OfflineSenseVoiceModelConfig(
                        model = path(files.model),
                        language = SpeechLanguages.sanitizeForSenseVoice(config.language),
                        useInverseTextNormalization = true,
                    ),
                    tokens = path(files.tokens),
                    numThreads = config.numThreads,
                    provider = "cpu",
                    modelType = "sense_voice",
                    debug = false,
                )

                ModelFamily.CANARY -> {
                    val lang = SpeechLanguages.sanitizeForCanary(config.language)
                    OfflineModelConfig(
                        canary = OfflineCanaryModelConfig(
                            encoder = path(files.encoder),
                            decoder = path(files.decoder),
                            srcLang = lang,
                            tgtLang = lang,
                            usePnc = true,
                        ),
                        tokens = path(files.tokens),
                        numThreads = config.numThreads,
                        provider = "cpu",
                        debug = false,
                    )
                }

                ModelFamily.OMNILINGUAL_CTC -> OfflineModelConfig(
                    omnilingual = OfflineOmnilingualAsrCtcModelConfig(
                        model = path(files.model),
                    ),
                    tokens = path(files.tokens),
                    numThreads = config.numThreads,
                    provider = "cpu",
                    debug = false,
                )
            }

            val recognizerConfig = OfflineRecognizerConfig(
                featConfig = FeatureConfig(
                    sampleRate = 16000,
                    featureDim = config.spec.featureDim,
                ),
                modelConfig = modelConfig,
                decodingMethod = "greedy_search",
            )

            recognizer = OfflineRecognizer(assetManager = null, config = recognizerConfig)
            loadedModelId = config.spec.id
            currentKey = key
        }
    }

    override suspend fun transcribe(samples: FloatArray, sampleRate: Int): TranscriptionResult =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                val active = recognizer ?: throw IllegalStateException("Model is not loaded")
                val audioMs = (samples.size * 1000L) / sampleRate
                if (samples.isEmpty()) {
                    return@withLock TranscriptionResult("", 0L, 0L)
                }

                val startNs = System.nanoTime()
                val stream = active.createStream()
                val text = try {
                    stream.acceptWaveform(samples, sampleRate)
                    active.decode(stream)
                    active.getResult(stream).text.trim()
                } finally {
                    stream.release()
                }
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                TranscriptionResult(text = text, inferenceMs = elapsedMs, audioMs = audioMs)
            }
        }

    override suspend fun unload() = withContext(Dispatchers.Default) {
        mutex.withLock {
            releaseInternal()
        }
    }

    private fun releaseInternal() {
        try {
            recognizer?.release()
        } catch (_: Exception) {
        } finally {
            recognizer = null
            loadedModelId = null
            currentKey = null
        }
    }

    companion object {
        /**
         * Picks a balanced CPU thread count for mobile big.LITTLE ARM SoCs.
         * Using all 8 cores hurts int8 ONNX latency due to contention on efficiency cores.
         */
        fun computeOptimalThreads(): Int {
            val cores = Runtime.getRuntime().availableProcessors()
            return when {
                cores <= 4 -> 2
                cores <= 8 -> 3
                else -> 4
            }
        }
    }
}
