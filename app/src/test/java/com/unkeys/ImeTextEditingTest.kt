package com.unkeys

import com.unkeys.ime.ImeTextEditing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeTextEditingTest {
    @Test
    fun computeWordDeleteOffsetsHandlesSpacesAndMultipleWords() {
        assertEquals(listOf(3, 9, 15), ImeTextEditing.computeWordDeleteOffsets("hello world foo"))
        assertEquals(listOf(8, 14), ImeTextEditing.computeWordDeleteOffsets("hello world   "))
        assertEquals(listOf(3), ImeTextEditing.computeWordDeleteOffsets("   "))
    }

    @Test
    fun smartCaseCapitalizesStartAndLowercasesMidSentence() {
        assertEquals("Привет", ImeTextEditing.applySmartCase("привет", ""))
        assertEquals("Привет", ImeTextEditing.applySmartCase("привет", "Ок. "))
        assertEquals("привет", ImeTextEditing.applySmartCase("Привет", "Ну, "))
        assertEquals("API", ImeTextEditing.applySmartCase("API", "Use "))
        assertEquals("I'm", ImeTextEditing.applySmartCase("I'm", "Yes, "))
        assertEquals("iPhone", ImeTextEditing.applySmartCase("iPhone", ""))
    }

    @Test
    fun formatForCommitAddsSpaceExceptBeforePunctuation() {
        assertEquals(" world", ImeTextEditing.formatForCommit("World", "hello", smartCase = true, autoSpace = true))
        assertEquals(",", ImeTextEditing.formatForCommit(",", "hello", smartCase = true, autoSpace = true))
        assertEquals("World", ImeTextEditing.formatForCommit("world", "", smartCase = true, autoSpace = true))
    }

    @Test
    fun silenceHallucinationFilterCatchesCommonPhrases() {
        val quiet = ImeTextEditing.AudioEnergy(rms = 0.01f, peak = 0.05f, activeFrames = 3, isSilence = false)
        assertTrue(ImeTextEditing.isLikelySilenceHallucination("Продолжение следует...", quiet))
        assertTrue(ImeTextEditing.isLikelySilenceHallucination("Thank you for watching!", quiet))
        assertTrue(ImeTextEditing.isLikelySilenceHallucination("окей", quiet))
        assertFalse(ImeTextEditing.isLikelySilenceHallucination("привет как дела", quiet))
    }

    @Test
    fun formatDurationFormatsMinutesAndSeconds() {
        assertEquals("0:05", ImeTextEditing.formatDuration(5))
        assertEquals("1:23", ImeTextEditing.formatDuration(83))
    }
}
