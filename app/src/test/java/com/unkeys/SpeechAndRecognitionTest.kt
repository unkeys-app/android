package com.unkeys

import com.unkeys.data.ModelAccuracy
import com.unkeys.data.ModelFamily
import com.unkeys.data.ModelFiles
import com.unkeys.data.ModelSpec
import com.unkeys.data.ModelSpeed
import com.unkeys.data.SpeechLanguages
import com.unkeys.data.UnkeysSettings
import com.unkeys.stt.UnkeysRecognitionService
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechAndRecognitionTest {
    private fun fakeSpec(family: ModelFamily) = ModelSpec(
        id = "test-${family.name}",
        displayName = "Test",
        shortName = "Test",
        languagesLabel = "EN",
        filterLanguages = setOf("en"),
        speed = ModelSpeed.FAST,
        accuracy = ModelAccuracy.GOOD,
        author = "test",
        architecture = "test",
        descriptions = emptyMap(),
        allLanguagesMap = emptyMap(),
        hasPunctuation = true,
        ramEstimateMb = 200,
        family = family,
        hfRepo = "test/repo",
        downloadSizeMb = 50,
        featureDim = 80,
        supportsLanguageSelection = family != ModelFamily.NEMO_TRANSDUCER,
        files = ModelFiles(tokens = "tokens.txt"),
    )

    @Test
    fun sanitizeHelpersFallbackSafely() {
        assertEquals("ru", SpeechLanguages.sanitizeForWhisper("RU"))
        assertEquals("", SpeechLanguages.sanitizeForWhisper("zz"))
        assertEquals("ja", SpeechLanguages.sanitizeForSenseVoice("ja"))
        assertEquals("", SpeechLanguages.sanitizeForSenseVoice("ru"))
        assertEquals("de", SpeechLanguages.sanitizeForCanary("DE"))
        assertEquals("en", SpeechLanguages.sanitizeForCanary("ru"))
    }

    @Test
    fun recognitionServiceResolvesLocaleHintWithFallback() {
        val settings = UnkeysSettings(
            whisperLanguage = "en",
            senseVoiceLanguage = "zh",
            canaryLanguage = "fr",
        )
        assertEquals("ru", UnkeysRecognitionService.resolveLanguageHint(fakeSpec(ModelFamily.WHISPER), settings, "ru-RU"))
        assertEquals("en", UnkeysRecognitionService.resolveLanguageHint(fakeSpec(ModelFamily.WHISPER), settings, "xx_YY"))
        assertEquals("ko", UnkeysRecognitionService.resolveLanguageHint(fakeSpec(ModelFamily.SENSE_VOICE), settings, "ko_KR"))
        assertEquals("zh", UnkeysRecognitionService.resolveLanguageHint(fakeSpec(ModelFamily.SENSE_VOICE), settings, "ru-RU"))
        assertEquals("es", UnkeysRecognitionService.resolveLanguageHint(fakeSpec(ModelFamily.CANARY), settings, "es-ES"))
        assertEquals("fr", UnkeysRecognitionService.resolveLanguageHint(fakeSpec(ModelFamily.CANARY), settings, "ru-RU"))
        assertEquals("", UnkeysRecognitionService.resolveLanguageHint(fakeSpec(ModelFamily.NEMO_TRANSDUCER), settings, "ru-RU"))
    }
}
