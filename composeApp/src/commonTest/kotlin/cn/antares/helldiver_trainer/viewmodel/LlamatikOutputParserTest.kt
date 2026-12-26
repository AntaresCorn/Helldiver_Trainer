package cn.antares.helldiver_trainer.viewmodel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LlamatikOutputParserTest {

    @Test
    fun parsesCompleteWikiJsonWithAllFields() {
        val raw =
            """{"answer":"飞鹰空袭可用于摧毁小型虫巢。","keywords":["飞鹰空袭","虫巢"],"found":true}"""
        val parsed = parseAssistantOutput(raw, isStreaming = false)

        assertFalse(parsed.hasThinking)
        val wiki = assertNotNull(parsed.wikiReply)
        assertEquals("飞鹰空袭可用于摧毁小型虫巢。", wiki.answer)
        assertEquals(listOf("飞鹰空袭", "虫巢"), wiki.keywords)
        assertEquals(true, wiki.found)
    }

    @Test
    fun parsesCompleteWikiJsonWithoutFoundField() {
        val raw = """{"answer":"你好","keywords":["你好","知识库","问答助手"]}"""
        val parsed = parseAssistantOutput(raw, isStreaming = false)

        val wiki = assertNotNull(parsed.wikiReply)
        assertEquals("你好", wiki.answer)
        assertEquals(listOf("你好", "知识库", "问答助手"), wiki.keywords)
        assertNull(wiki.found)
    }

    @Test
    fun parsesWikiJsonWithFoundFalseAndEmptyKeywords() {
        val raw = """{"answer":"知识库中未找到相关记录。","keywords":[],"found":false}"""
        val parsed = parseAssistantOutput(raw, isStreaming = false)

        val wiki = assertNotNull(parsed.wikiReply)
        assertEquals("知识库中未找到相关记录。", wiki.answer)
        assertTrue(wiki.keywords.isEmpty())
        assertEquals(false, wiki.found)
    }

    @Test
    fun parsesStreamingPartialJsonWithoutExposingRawSyntax() {
        val braceOnly = parseAssistantOutput("{", isStreaming = true)
        assertEquals("", assertNotNull(braceOnly.wikiReply).answer)

        val keyOnly = parseAssistantOutput("""{"ans""", isStreaming = true)
        assertEquals("", assertNotNull(keyOnly.wikiReply).answer)

        val partialAnswer = parseAssistantOutput("""{"answer":"你好\n世""", isStreaming = true)
        assertEquals("你好\n世", assertNotNull(partialAnswer.wikiReply).answer)

        val trailingBackslash = parseAssistantOutput("{\"answer\":\"你好\\", isStreaming = true)
        assertEquals("你好", assertNotNull(trailingBackslash.wikiReply).answer)

        val trailingUnicode = parseAssistantOutput("{\"answer\":\"你好\\u4F", isStreaming = true)
        assertEquals("你好", assertNotNull(trailingUnicode.wikiReply).answer)
    }

    @Test
    fun parsesCombinedThinkingAndWikiJson() {
        val raw =
            """<think>先检查上下文。</think>{"answer":"你好","keywords":["问候"],"found":false}"""
        val parsed = parseAssistantOutput(raw, isStreaming = false)

        assertTrue(parsed.hasThinking)
        assertFalse(parsed.isThinkingInProgress)
        assertEquals("先检查上下文。", parsed.thinkingContent)
        val wiki = assertNotNull(parsed.wikiReply)
        assertEquals("你好", wiki.answer)
        assertEquals(listOf("问候"), wiki.keywords)
        assertEquals(false, wiki.found)
    }

    @Test
    fun fallsBackToPlainTextWhenNotWikiJson() {
        val plain = parseAssistantOutput("普通文本回复", isStreaming = false)
        assertNull(plain.wikiReply)
        assertEquals("普通文本回复", plain.replyContent)

        val error = parseAssistantOutput("[错误: 模型超时]", isStreaming = false)
        assertNull(error.wikiReply)
        assertEquals("[错误: 模型超时]", error.replyContent)
    }

    @Test
    fun parsesEvidenceRefsInCompleteAndStreamingPhase3Json() {
        val complete =
            """{"answer":"飞鹰空袭的呼叫指令为 ↑ → ↓ →。","evidenceRefs":["E1","E2"],"found":true}"""
        val parsedComplete = parseAssistantOutput(complete, isStreaming = false)
        val wiki = assertNotNull(parsedComplete.wikiReply)
        assertEquals(listOf("E1", "E2"), wiki.evidenceRefs)
        assertTrue(wiki.keywords.isEmpty())
        assertEquals(true, wiki.found)

        val partial = """{"answer":"冷却时间待核验","evidenceRefs":["E1","E2"""
        val parsedPartial = parseAssistantOutput(partial, isStreaming = true)
        val partialWiki = assertNotNull(parsedPartial.wikiReply)
        assertEquals("冷却时间待核验", partialWiki.answer)
        assertEquals(listOf("E1"), partialWiki.evidenceRefs)
    }
}
