package org.zotero.android.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPromptsTest {

    @Test
    fun matchesPluginTriggers() {
        assertEquals(AiPromptTag.TRANSLATE, AiPromptTag.matchTrigger("翻译 this sentence"))
        assertEquals(AiPromptTag.IMPROVE_WRITING, AiPromptTag.matchTrigger("润色 We propose"))
        assertEquals(AiPromptTag.ASK_PDF, AiPromptTag.matchTrigger("本文的主要贡献是什么"))
        assertEquals(AiPromptTag.SELECTION, AiPromptTag.matchTrigger("这段文字在说什么"))
        assertEquals(AiPromptTag.ANNOTATIONS, AiPromptTag.matchTrigger("总结一下我的高亮"))
        assertEquals(AiPromptTag.ITEM, AiPromptTag.matchTrigger("介绍这篇文献"))
        assertEquals(AiPromptTag.CLIPBOARD, AiPromptTag.matchTrigger("解释剪贴板里的公式"))
        assertNull(AiPromptTag.matchTrigger("What is a diffusion policy?"))
    }

    @Test
    fun translateUsesInputThenSelection() {
        val context = AiPromptContext(selection = "Selected text", translateTarget = "简体中文")
        assertEquals(
            "Translate these content to 简体中文:\nHello",
            AiPrompts.build(AiPromptTag.TRANSLATE, "翻译 Hello", context)
        )
        assertEquals(
            "Translate these content to 简体中文:\nSelected text",
            AiPrompts.build(AiPromptTag.TRANSLATE, "", context)
        )
        assertNull(AiPrompts.build(AiPromptTag.TRANSLATE, "", AiPromptContext()))
    }

    @Test
    fun selectionPromptFollowsPluginTemplate() {
        val prompt = AiPrompts.build(
            AiPromptTag.SELECTION,
            "这段话是什么意思",
            AiPromptContext(selection = "We use action chunking.")
        )!!
        assertTrue(prompt.startsWith("Read these content:\nWe use action chunking.\n---\n"))
        assertTrue(prompt.endsWith("This is my question: 这段话是什么意思"))
    }

    @Test
    fun annotationsAreNumbered() {
        val prompt = AiPrompts.build(
            AiPromptTag.ANNOTATIONS,
            "",
            AiPromptContext(annotations = listOf("(p.1) \"a\"", "(p.2) \"b\""))
        )!!
        assertTrue(prompt.contains("[1] (p.1) \"a\"\n[2] (p.2) \"b\""))
        assertTrue(prompt.endsWith(AiPrompts.defaultQuestion(AiPromptTag.ANNOTATIONS)))
    }

    @Test
    fun fulltextIsPagedAndTruncated() {
        val raw = "page one text\u000Cpage two text\u000C" + "x".repeat(1000)
        val (full, fullTruncated) = AiPrompts.formatFulltext(raw, 10_000)
        assertFalse(fullTruncated)
        assertTrue(full.startsWith("[p.1]\npage one text\n\n[p.2]\npage two text"))
        assertTrue(full.contains("[p.3]"))

        val (short, truncated) = AiPrompts.formatFulltext(raw, 400)
        assertTrue(truncated)
        assertTrue(short.length <= 400)
        assertTrue(short.contains("[p.2]"))
    }

    @Test
    fun parsesEnvStyleConnectionText() {
        val (endpoint, model, key) = AiPrompts.parseConnectionText(
            """
            DEEPSEEK_URL=https://qianfan.baidubce.com/v2/chat/completions
            DEEPSEEK_MODEL=deepseek-v4.1-flash
            DEEPSEEK_KEY=bce-v3/ALTAK-abc/def123
            """.trimIndent()
        )
        assertEquals("https://qianfan.baidubce.com/v2/chat/completions", endpoint)
        assertEquals("deepseek-v4.1-flash", model)
        assertEquals("bce-v3/ALTAK-abc/def123", key)
    }

    @Test
    fun parsesJsonConnectionText() {
        val (endpoint, model, key) = AiPrompts.parseConnectionText(
            """{"base_url": "https://api.deepseek.com/v1", "model": "deepseek-chat", "api_key": "sk-123"}"""
        )
        assertEquals("https://api.deepseek.com/v1", endpoint)
        assertEquals("deepseek-chat", model)
        assertEquals("sk-123", key)
    }
}
