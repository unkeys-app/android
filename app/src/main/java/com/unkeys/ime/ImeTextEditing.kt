package com.unkeys.ime

import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Pure, unit-testable text editing, smart-casing, and audio-energy helpers used by [UnkeysImeService].
 */
object ImeTextEditing {
    data class AudioEnergy(
        val rms: Float,
        val peak: Float,
        val activeFrames: Int,
        val isSilence: Boolean,
    )

    fun computeWordDeleteOffsets(before: String): List<Int> {
        val offsets = mutableListOf<Int>()
        var idx = before.length
        while (idx > 0) {
            while (idx > 0 && before[idx - 1].isWhitespace()) idx--
            if (idx == 0) {
                offsets.add(before.length)
                break
            }
            while (idx > 0 && !before[idx - 1].isWhitespace()) idx--
            offsets.add(before.length - idx)
        }
        return offsets
    }

    fun measureAudioEnergy(samples: FloatArray): AudioEnergy {
        if (samples.isEmpty()) return AudioEnergy(0f, 0f, 0, true)
        var sumSq = 0.0
        var peak = 0f
        val frameSize = 320
        var activeFrames = 0
        var i = 0
        while (i < samples.size) {
            val end = minOf(i + frameSize, samples.size)
            var frameSq = 0.0
            for (j in i until end) {
                val s = samples[j]
                val a = abs(s)
                if (a > peak) peak = a
                val sq = (s * s).toDouble()
                sumSq += sq
                frameSq += sq
            }
            val frameRms = sqrt(frameSq / (end - i)).toFloat()
            if (frameRms >= 0.015f) activeFrames++
            i = end
        }
        val rms = sqrt(sumSq / samples.size).toFloat()
        val isSilence = peak < 0.035f || rms < 0.008f || activeFrames < 2
        return AudioEnergy(rms = rms, peak = peak, activeFrames = activeFrames, isSilence = isSilence)
    }

    fun isLikelySilenceHallucination(raw: String, energy: AudioEnergy): Boolean {
        val cleaned = raw.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return true

        val alwaysHallucinations = setOf(
            "продолжение следует",
            "субтитры сделал",
            "субтитры создавал",
            "субтитры подготовил",
            "редактор субтитров",
            "подписывайтесь на канал",
            "thanks for watching",
            "thank you for watching",
            "subtitles by",
        )
        if (alwaysHallucinations.any { cleaned.startsWith(it) || cleaned == it }) return true

        if (energy.rms < 0.02f && energy.activeFrames < 6) {
            val quietHallucinations = setOf(
                "ok", "okay", "окей", "ок", "угу", "ага", "мм", "мгм", "hmm", "uh", "um",
                "you", "bye", "thank you", "thanks", "спасибо", "пока", "да", "нет",
            )
            if (cleaned in quietHallucinations) return true
        }
        return false
    }

    fun applySmartCase(raw: String, before: String): String {
        if (raw.isEmpty()) return raw
        val first = raw[0]
        if (!first.isLetter()) return raw

        val trimmedBefore = before.trimEnd()
        val isSentenceStart = trimmedBefore.isEmpty() ||
            before.endsWith('\n') ||
            trimmedBefore.last() == '.' ||
            trimmedBefore.last() == '!' ||
            trimmedBefore.last() == '?'

        if (isSentenceStart) {
            // Preserve intentional camelCase / branded words like "iPhone"
            if (first.isLowerCase() && (raw.length == 1 || raw[1].isLowerCase() || !raw[1].isLetter())) {
                return first.uppercaseChar() + raw.substring(1)
            }
            return raw
        }

        val lastChar = trimmedBefore.last()
        val isMidSentence = lastChar == ',' || lastChar == ';' || lastChar == ':' ||
            lastChar == '-' || lastChar == '—' || lastChar.isLetterOrDigit()
        if (isMidSentence && first.isUpperCase()) {
            // Preserve acronyms (API, NASA) and English standalone pronoun "I" / "I'm"
            val isAcronym = raw.length >= 2 && raw[1].isUpperCase()
            val isEnglishPronounI = first == 'I' &&
                (raw.length == 1 || !raw[1].isLetter() || raw[1] == '\'')
            if (!isAcronym && !isEnglishPronounI) {
                return first.lowercaseChar() + raw.substring(1)
            }
        }
        return raw
    }

    fun formatForCommit(
        raw: String,
        before: String,
        smartCase: Boolean,
        autoSpace: Boolean,
    ): String {
        if (raw.isEmpty()) return raw
        val cased = if (smartCase) applySmartCase(raw, before) else raw
        return if (autoSpace) {
            val needsSpace = before.isNotEmpty() && !before.last().isWhitespace() && !cased.first().isPunctuationStart()
            if (needsSpace) " $cased" else cased
        } else {
            cased
        }
    }

    fun Char.isPunctuationStart(): Boolean =
        this == '.' || this == ',' || this == '!' || this == '?' || this == ':' || this == ';' || this == ')'

    fun formatDuration(sec: Int): String = String.format(Locale.US, "%d:%02d", sec / 60, sec % 60)
}
