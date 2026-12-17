package org.zotero.android.translate

import org.junit.Assert.assertEquals
import org.junit.Test

class TranslateTextNormalizationTest {

    @Test
    fun joinsHardLineBreaksIntoSpaces() {
        assertEquals(
            "Diffusion policies model the action distribution.",
            TranslateService.normalizeSelection("Diffusion policies model\nthe action\r\ndistribution.")
        )
    }

    @Test
    fun removesHyphenationAtLineEnds() {
        assertEquals(
            "visuomotor policy representation",
            TranslateService.normalizeSelection("visuo-\nmotor policy repre-\n  sentation")
        )
    }

    @Test
    fun keepsCompoundHyphenBeforeCapitalizedWord() {
        assertEquals(
            "Vision-Language models",
            TranslateService.normalizeSelection("Vision-\nLanguage models")
        )
    }

    @Test
    fun joinsChineseLinesWithoutSpace() {
        assertEquals("具身智能策略学习", TranslateService.normalizeSelection("具身智能\n策略学习"))
    }

    @Test
    fun collapsesRepeatedSpacesAndTrims() {
        assertEquals("a b", TranslateService.normalizeSelection("  a    b \n"))
    }

    @Test
    fun stripsThinkingTags() {
        assertEquals("译文", TranslateService.stripThinkingTags("<think>reasoning</think>译文"))
        assertEquals("", TranslateService.stripThinkingTags("<think>unterminated"))
    }
}
