package com.unkeys.data

import android.os.Build
import com.unkeys.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Lightweight, privacy-first PostHog Cloud event sender powered by OkHttp.
 * NEVER collects audio, dictated text, clipboard contents, or personal identifiers.
 * Automatically becomes a no-op if the user disables telemetry or if POSTHOG_API_KEY is empty.
 */
class Analytics(
    private val scope: CoroutineScope,
    private val settingsStore: SettingsStore,
) {
    @Volatile
    private var enabled: Boolean = true

    @Volatile
    private var distinctId: String = ""

    @Volatile
    private var currentAppLang: String = ""

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    init {
        scope.launch {
            settingsStore.settingsFlow.collect { s ->
                enabled = s.telemetryEnabled
                currentAppLang = s.appLanguage.ifEmpty { "auto" }
            }
        }
        scope.launch {
            distinctId = settingsStore.getOrCreateAnalyticsId()
        }
    }

    fun trackAppOpened() {
        track(
            event = "app_opened",
            extra = mapOf(
                "app_version" to BuildConfig.VERSION_NAME,
                "android_sdk" to Build.VERSION.SDK_INT,
                "ui_language" to currentAppLang,
            ),
        )
    }

    fun trackOnboardingCompleted(modelId: String) {
        track(
            event = "onboarding_completed",
            extra = mapOf("model_id" to modelId),
        )
    }

    fun trackModelDownloaded(modelId: String, success: Boolean) {
        track(
            event = "model_downloaded",
            extra = mapOf(
                "model_id" to modelId,
                "success" to success,
            ),
        )
    }

    /**
     * Logs ONLY anonymous numeric performance metrics — never dictated text or audio.
     */
    fun trackDictationCompleted(
        modelId: String,
        audioSeconds: Float,
        inferenceMs: Long,
        wordCount: Int,
    ) {
        val rtf = if (audioSeconds > 0.05f) {
            ((inferenceMs / 1000.0) / audioSeconds).let { Math.round(it * 100.0) / 100.0 }
        } else {
            0.0
        }
        track(
            event = "dictation_completed",
            extra = mapOf(
                "model_id" to modelId,
                "audio_sec" to (Math.round(audioSeconds * 10.0) / 10.0),
                "inference_ms" to inferenceMs,
                "rtf" to rtf,
                "word_count" to wordCount,
            ),
        )
    }

    private fun track(event: String, extra: Map<String, Any>) {
        val apiKey = BuildConfig.POSTHOG_API_KEY
        if (!enabled || apiKey.isBlank()) return

        scope.launch(Dispatchers.IO) {
            try {
                val id = distinctId.ifBlank { settingsStore.getOrCreateAnalyticsId().also { distinctId = it } }
                val props = JSONObject().apply {
                    put("app_version", BuildConfig.VERSION_NAME)
                    put("android_sdk", Build.VERSION.SDK_INT)
                    put("\$lib", "unkeys-android")
                    for ((k, v) in extra) put(k, v)
                }
                val payload = JSONObject().apply {
                    put("api_key", apiKey)
                    put("event", event)
                    put("distinct_id", id)
                    put("properties", props)
                }
                val host = BuildConfig.POSTHOG_HOST.trimEnd('/')
                val request = Request.Builder()
                    .url("$host/capture/")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                httpClient.newCall(request).execute().close()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
