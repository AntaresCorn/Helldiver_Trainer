package cn.antares.helldiver_trainer.wiki.assistant

import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyPayload
import cn.antares.helldiver_trainer.data.wiki.assistant.parseAssistantOutput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WikiOutputParserTest {

    @Test
    fun parsesCompleteJsonWithAllFields() {
        val raw = """
            {
              "answer": "AR-23 解放者的穿甲等级为 AP2（轻甲穿透）。",
              "evidenceRefs": ["E1", "E2", " "],
              "keywords": ["AR-23", "轻甲穿透"],
              "found": true
            }
        """.trimIndent()

        val parsed = parseAssistantOutput(raw, isStreaming = false)

        assertFalse(parsed.hasThinking)
        assertFalse(parsed.isThinkingInProgress)
        assertEquals("", parsed.thinkingContent)
        assertEquals(raw, parsed.replyContent)
        assertEquals(
            WikiReplyPayload(
                answer = "AR-23 解放者的穿甲等级为 AP2（轻甲穿透）。",
                evidenceRefs = listOf("E1", "E2"),
                keywords = listOf("AR-23", "轻甲穿透"),
                found = true,
            ),
            parsed.wikiReply,
        )
    }

    @Test
    fun parsesCompleteJsonWithoutFoundField() {
        val raw = """{"answer":"待核验","evidenceRefs":["E1"],"keywords":["激光"]}"""

        val parsed = parseAssistantOutput(raw, isStreaming = false)

        val payload = assertNotNull(parsed.wikiReply)
        assertEquals("待核验", payload.answer)
        assertEquals(listOf("E1"), payload.evidenceRefs)
        assertEquals(listOf("激光"), payload.keywords)
        assertNull(payload.found)
    }

    @Test
    fun parsesMarkdownJsonFenceCompleteAndStreaming() {
        val completeFenced = """
            ```json
            {"answer":"飞鹰空袭指令为 ↑ → ↓ →","evidenceRefs":["E1"],"found":true}
            ```
        """.trimIndent()

        val completeParsed = parseAssistantOutput(completeFenced, isStreaming = false)
        assertEquals(
            WikiReplyPayload(
                answer = "飞鹰空袭指令为 ↑ → ↓ →",
                evidenceRefs = listOf("E1"),
                found = true,
            ),
            completeParsed.wikiReply,
        )

        val streamingFenced = "```json\n{\"answer\":\"飞鹰空袭指令为"
        val streamingParsed = parseAssistantOutput(streamingFenced, isStreaming = true)
        assertEquals(
            WikiReplyPayload(answer = "飞鹰空袭指令为"),
            streamingParsed.wikiReply,
        )
    }

    @Test
    fun parsesStreamingPartialJsonEdgeCases() {
        val onlyBraceStreaming = parseAssistantOutput("{", isStreaming = true)
        assertEquals(WikiReplyPayload(answer = ""), onlyBraceStreaming.wikiReply)

        val onlyBraceFinished = parseAssistantOutput("{", isStreaming = false)
        assertNull(onlyBraceFinished.wikiReply)

        val onlyKeyStreaming = parseAssistantOutput("""{"answer":""", isStreaming = true)
        assertEquals(WikiReplyPayload(answer = ""), onlyKeyStreaming.wikiReply)

        val emptyAnswerStreaming = parseAssistantOutput("{\"answer\":\"", isStreaming = true)
        assertEquals(WikiReplyPayload(answer = ""), emptyAnswerStreaming.wikiReply)

        val partialAnswerWithEscapes = parseAssistantOutput(
            """{"answer":"第一行\n第二行\"引用\"\\斜杠\u4E2D""",
            isStreaming = true,
        )
        assertEquals(
            WikiReplyPayload(answer = "第一行\n第二行\"引用\"\\斜杠中"),
            partialAnswerWithEscapes.wikiReply,
        )

        val escapedQuoteAtTail = parseAssistantOutput(
            "{\"answer\":\"测试文本\\\"",
            isStreaming = true,
        )
        assertEquals(WikiReplyPayload(answer = "测试文本\""), escapedQuoteAtTail.wikiReply)

        val danglingBackslash = parseAssistantOutput(
            "{\"answer\":\"测试文本\\",
            isStreaming = true,
        )
        assertEquals(WikiReplyPayload(answer = "测试文本"), danglingBackslash.wikiReply)

        val partialUnicodeEscape = parseAssistantOutput(
            "{\"answer\":\"测试\\u4F",
            isStreaming = true,
        )
        assertEquals(WikiReplyPayload(answer = "测试"), partialUnicodeEscape.wikiReply)

        val partialArrayAndFound = parseAssistantOutput(
            """{"answer":"结果","evidenceRefs":["E1","E2","E""",
            isStreaming = true,
        )
        assertEquals(
            WikiReplyPayload(
                answer = "结果",
                evidenceRefs = listOf("E1", "E2"),
            ),
            partialArrayAndFound.wikiReply,
        )

        val streamingFound = parseAssistantOutput(
            """{"answer":"未找到","evidenceRefs":[],"keywords":["测试"],"found":false""",
            isStreaming = true,
        )
        assertEquals(
            WikiReplyPayload(
                answer = "未找到",
                evidenceRefs = emptyList(),
                keywords = listOf("测试"),
                found = false,
            ),
            streamingFound.wikiReply,
        )
    }

    @Test
    fun parsesThinkingBlocksAcrossCompleteDuplicateAndStreamingPartialTags() {
        val blankStreaming = parseAssistantOutput("   ", isStreaming = true)
        assertTrue(blankStreaming.hasThinking)
        assertTrue(blankStreaming.isThinkingInProgress)
        assertEquals("", blankStreaming.thinkingContent)
        assertEquals("", blankStreaming.replyContent)

        val partialOpenTag = parseAssistantOutput("  <thi", isStreaming = true)
        assertTrue(partialOpenTag.hasThinking)
        assertTrue(partialOpenTag.isThinkingInProgress)
        assertEquals("", partialOpenTag.thinkingContent)

        val streamingPartialCloseTag = parseAssistantOutput(
            "<think>\n先分析证据 E1</thi",
            isStreaming = true,
        )
        assertTrue(streamingPartialCloseTag.hasThinking)
        assertTrue(streamingPartialCloseTag.isThinkingInProgress)
        assertEquals("先分析证据 E1", streamingPartialCloseTag.thinkingContent)
        assertEquals("", streamingPartialCloseTag.replyContent)
        assertNull(streamingPartialCloseTag.wikiReply)

        val duplicateOpenTag = parseAssistantOutput(
            "<think>\n<think>先核对穿甲\n</think>\n{\"answer\":\"AP2\",\"evidenceRefs\":[\"E1\"],\"found\":true}",
            isStreaming = false,
        )
        assertTrue(duplicateOpenTag.hasThinking)
        assertFalse(duplicateOpenTag.isThinkingInProgress)
        assertEquals("先核对穿甲", duplicateOpenTag.thinkingContent)
        assertEquals(
            WikiReplyPayload(
                answer = "AP2",
                evidenceRefs = listOf("E1"),
                found = true,
            ),
            duplicateOpenTag.wikiReply,
        )

        val onlyCloseTag = parseAssistantOutput(
            "前置思考内容</think>\n{\"answer\":\"已确认\",\"found\":true}",
            isStreaming = false,
        )
        assertTrue(onlyCloseTag.hasThinking)
        assertFalse(onlyCloseTag.isThinkingInProgress)
        assertEquals("前置思考内容", onlyCloseTag.thinkingContent)
        assertEquals(
            WikiReplyPayload(answer = "已确认", found = true),
            onlyCloseTag.wikiReply,
        )
    }

    @Test
    fun fallsBackToPlainTextWhenOutputIsNotJson() {
        val plain = "当前资料库中未找到相关数值，请核实后重试。"

        val parsed = parseAssistantOutput(plain, isStreaming = false)

        assertFalse(parsed.hasThinking)
        assertFalse(parsed.isThinkingInProgress)
        assertEquals("", parsed.thinkingContent)
        assertEquals(plain, parsed.replyContent)
        assertNull(parsed.wikiReply)
    }
}
