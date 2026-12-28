package com.unkeys.stt

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.unkeys.UnkeysApp
import com.unkeys.data.ModelCatalog
import com.unkeys.data.ModelFamily
import com.unkeys.data.ModelSpec
import com.unkeys.data.SpeechLanguages
import com.unkeys.data.TextPostProcessor
import com.unkeys.data.UnkeysSettings
import com.unkeys.ime.ImeTextEditing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Exposes unKeys' offline sherpa-onnx engine as a system Android [RecognitionService]
 * so launchers, note apps, Tasker, and third-party keyboards can dictate offline via unKeys.
 */
class UnkeysRecognitionService : RecognitionService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var app: UnkeysApp
    private var recorder: AudioRecorder? = null
    private var activeCallback: Callback? = null
    private var preloadJob: Job? = null
    private var isListening = false
    private var isTranscribing = false
    private var activeSettings = UnkeysSettings()

    // Simple RMS-based endpointing so callers that never call stopListening() still finish cleanly
    private var speechDetected = false
    private var speechActiveTicks = 0
    private var quietTicks = 0
    private var hasNotifiedBeginning = false

    override fun onCreate() {
        super.onCreate()
        app = application as UnkeysApp
        serviceScope.launch {
            activeSettings = app.settingsStore.settingsFlow.first()
        }
    }

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        val cb = listener ?: return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            safeError(cb, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
            return
        }
        if (isListening || isTranscribing) {
            safeError(cb, SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
            return
        }

        activeCallback = cb
        resetEndpointState()
        app.modelManager.refreshDownloaded()

        serviceScope.launch {
            val settings = app.settingsStore.settingsFlow.first()
            activeSettings = settings
            val model = resolveActiveModel(settings)
            if (model == null) {
                activeCallback = null
                safeError(cb, SpeechRecognizer.ERROR_CLIENT)
                return@launch
            }

            val requestedLang = recognizerIntent?.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)
            preloadJob?.cancel()
            preloadJob = serviceScope.launch {
                try {
                    app.sttEngine.load(
                        SttLoadConfig(
                            spec = model,
                            modelDir = app.modelManager.modelDir(model),
                            numThreads = SherpaOnnxEngine.computeOptimalThreads(),
                            language = resolveLanguageHint(model, settings, requestedLang),
                        ),
                    )
                } catch (_: Exception) {
                }
            }

            val rec = AudioRecorder(
                context = this@UnkeysRecognitionService,
                onAmplitude = { amp ->
                    mainHandler.post {
                        if (!isListening || activeCallback !== cb) return@post
                        // Map normalized 0..1 amplitude to Android's typical -2..10 dB RMS range
                        val rmsDb = -2f + (amp.coerceIn(0f, 1f) * 12f)
                        try {
                            cb.rmsChanged(rmsDb)
                        } catch (_: Exception) {
                        }
                        if (amp >= SPEECH_AMP_THRESHOLD) {
                            speechActiveTicks++
                            quietTicks = 0
                            if (!hasNotifiedBeginning && speechActiveTicks >= 2) {
                                hasNotifiedBeginning = true
                                try {
                                    cb.beginningOfSpeech()
                                } catch (_: Exception) {
                                }
                            }
                            if (speechActiveTicks >= MIN_SPEECH_TICKS) {
                                speechDetected = true
                            }
                        } else if (speechDetected) {
                            quietTicks++
                            if (quietTicks >= AUTO_STOP_QUIET_TICKS) {
                                finishAndTranscribe(cb, model, requestedLang)
                            }
                        }
                    }
                },
                onDurationTick = {},
                onMaxDurationReached = {
                    mainHandler.post {
                        if (isListening && activeCallback === cb) {
                            finishAndTranscribe(cb, model, requestedLang)
                        }
                    }
                },
            )
            recorder = rec

            if (!rec.start(
                    preferredMic = settings.preferredMic,
                    muteSystemSounds = settings.muteSystemSounds,
                    enableMonitoring = false,
                )
            ) {
                recorder = null
                activeCallback = null
                safeError(cb, SpeechRecognizer.ERROR_AUDIO)
                return@launch
            }

            isListening = true
            try {
                cb.readyForSpeech(Bundle())
            } catch (_: Exception) {
            }
        }
    }

    override fun onStopListening(listener: Callback?) {
        val cb = listener ?: activeCallback ?: return
        if (!isListening) return
        val model = resolveActiveModel(activeSettings)
        if (model == null) {
            cancelActive()
            safeError(cb, SpeechRecognizer.ERROR_CLIENT)
            return
        }
        finishAndTranscribe(cb, model, requestedLang = null)
    }

    override fun onCancel(listener: Callback?) {
        cancelActive()
    }

    private fun finishAndTranscribe(cb: Callback, model: ModelSpec, requestedLang: String?) {
        if (!isListening) return
        isListening = false
        isTranscribing = true
        try {
            cb.endOfSpeech()
        } catch (_: Exception) {
        }

        val activeRecorder = recorder
        recorder = null
        serviceScope.launch {
            try {
                val samples = withContext(Dispatchers.IO) {
                    activeRecorder?.stop() ?: FloatArray(0)
                }
                if (samples.size < (16000 * 0.25).toInt()) {
                    safeError(cb, SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    return@launch
                }
                val energy = ImeTextEditing.measureAudioEnergy(samples)
                if (energy.isSilence) {
                    safeError(cb, SpeechRecognizer.ERROR_NO_MATCH)
                    return@launch
                }

                preloadJob?.join()
                val latestSettings = app.settingsStore.settingsFlow.first()
                if (app.sttEngine.loadedModelId != model.id) {
                    app.sttEngine.load(
                        SttLoadConfig(
                            spec = model,
                            modelDir = app.modelManager.modelDir(model),
                            numThreads = SherpaOnnxEngine.computeOptimalThreads(),
                            language = resolveLanguageHint(model, latestSettings, requestedLang),
                        ),
                    )
                }

                val result = app.sttEngine.transcribe(samples, 16000)
                val rawText = result.text.trim()
                if (ImeTextEditing.isLikelySilenceHallucination(rawText, energy)) {
                    safeError(cb, SpeechRecognizer.ERROR_NO_MATCH)
                    return@launch
                }

                val text = TextPostProcessor.apply(rawText, latestSettings.rules).trim()
                if (text.isEmpty()) {
                    safeError(cb, SpeechRecognizer.ERROR_NO_MATCH)
                    return@launch
                }

                if (latestSettings.historyEnabled) {
                    app.historyStore.add(
                        text = text,
                        modelName = model.shortName,
                        inferenceMs = result.inferenceMs,
                    )
                }
                val wordCount = text.split(Regex("\\s+")).count { it.isNotBlank() }
                app.analytics.trackDictationCompleted(
                    modelId = model.id,
                    audioSeconds = samples.size / 16000f,
                    inferenceMs = result.inferenceMs,
                    wordCount = wordCount,
                )

                val bundle = Bundle().apply {
                    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
                    putFloatArray(SpeechRecognizer.CONFIDENCE_SCORES, floatArrayOf(1.0f))
                }
                try {
                    cb.results(bundle)
                } catch (_: Exception) {
                }
            } catch (_: Exception) {
                safeError(cb, SpeechRecognizer.ERROR_SERVER)
            } finally {
                isTranscribing = false
                if (activeCallback === cb) activeCallback = null
            }
        }
    }

    private fun cancelActive() {
        isListening = false
        isTranscribing = false
        activeCallback = null
        recorder?.cancel()
        recorder = null
        resetEndpointState()
    }

    private fun resetEndpointState() {
        speechDetected = false
        speechActiveTicks = 0
        quietTicks = 0
        hasNotifiedBeginning = false
    }

    private fun resolveActiveModel(settings: UnkeysSettings): ModelSpec? {
        val downloaded = app.modelManager.downloadedIds.value
        val selected = settings.activeModelId
        if (selected.isNotEmpty() && selected in downloaded) {
            ModelCatalog.findById(selected)?.let { return it }
        }
        return ModelCatalog.models.firstOrNull { it.id in downloaded }
    }

    private fun safeError(cb: Callback, errorCode: Int) {
        try {
            cb.error(errorCode)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        cancelActive()
        mainHandler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        // AudioRecorder emits amplitude ticks every ~100ms (1600 samples @ 16 kHz)
        private const val SPEECH_AMP_THRESHOLD = 0.08f
        private const val MIN_SPEECH_TICKS = 3
        private const val AUTO_STOP_QUIET_TICKS = 15

        /**
         * Resolves a recognition language hint from the caller's [RecognizerIntent.EXTRA_LANGUAGE]
         * (e.g. `"ru-RU"` or `"en_US"`), falling back to the user's configured model language.
         */
        fun resolveLanguageHint(
            spec: ModelSpec,
            settings: UnkeysSettings,
            requestedLocaleTag: String?,
        ): String {
            val baseLang = requestedLocaleTag
                ?.trim()
                ?.lowercase(Locale.ROOT)
                ?.substringBefore('-')
                ?.substringBefore('_')
                .orEmpty()

            return when (spec.family) {
                ModelFamily.WHISPER -> {
                    val sanitized = if (baseLang.isNotEmpty()) SpeechLanguages.sanitizeForWhisper(baseLang) else ""
                    sanitized.ifEmpty { settings.whisperLanguage }
                }
                ModelFamily.SENSE_VOICE -> {
                    val sanitized = if (baseLang.isNotEmpty()) SpeechLanguages.sanitizeForSenseVoice(baseLang) else ""
                    sanitized.ifEmpty { settings.senseVoiceLanguage }
                }
                ModelFamily.CANARY -> {
                    val matches = baseLang.isNotEmpty() && SpeechLanguages.canaryLanguages.any { it.code == baseLang }
                    if (matches) baseLang else SpeechLanguages.sanitizeForCanary(settings.canaryLanguage)
                }
                else -> ""
            }
        }
    }
}
