package com.unkeys

import com.unkeys.data.ReplacementRule
import com.unkeys.data.RuleMode
import com.unkeys.data.TextPostProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TextPostProcessorTest {
    @Test
    fun plainWordReplacementRespectsWordBoundariesAndCase() {
        val rules = listOf(
            ReplacementRule(pattern = "короче", replacement = "крч", mode = RuleMode.PLAIN),
        )
        assertEquals("крч, привет", TextPostProcessor.apply("Короче, привет", rules))
        assertEquals("укороченный текст", TextPostProcessor.apply("укороченный текст", rules))
    }

    @Test
    fun disabledRuleIsSkipped() {
        val rules = listOf(
            ReplacementRule(pattern = "hello", replacement = "hi", mode = RuleMode.PLAIN, enabled = false),
        )
        assertEquals("hello world", TextPostProcessor.apply("hello world", rules))
    }

    @Test
    fun invalidRegexDoesNotCrashAndIsReported() {
        assertNotNull(TextPostProcessor.validateRegex("[unclosed"))
        assertNull(TextPostProcessor.validateRegex("\\s+"))
        val rules = listOf(
            ReplacementRule(pattern = "[unclosed", replacement = "x", mode = RuleMode.REGEX),
        )
        assertEquals("hello world", TextPostProcessor.apply("hello world", rules))
    }

    @Test
    fun formattingModesWork() {
        val lowerNoDot = listOf(ReplacementRule(mode = RuleMode.LOWERCASE_NO_DOT))
        assertEquals("привет мир", TextPostProcessor.apply("Привет мир...", lowerNoDot))

        val alt = listOf(ReplacementRule(mode = RuleMode.ALTERNATING_CASE))
        assertEquals("hElLo WoRlD!", TextPostProcessor.apply("Hello World!", alt))
    }

    @Test
    fun encodeAndDecodeRoundTrip() {
        val rules = listOf(
            ReplacementRule(id = "1", pattern = "etc", replacement = "и т.д.", mode = RuleMode.PLAIN, enabled = true),
            ReplacementRule(id = "2", pattern = "\\s{2,}", replacement = " ", mode = RuleMode.REGEX, enabled = false),
        )
        val encoded = TextPostProcessor.encodeRules(rules)
        val decoded = TextPostProcessor.decodeRules(encoded)
        assertEquals(rules, decoded)
    }
}
