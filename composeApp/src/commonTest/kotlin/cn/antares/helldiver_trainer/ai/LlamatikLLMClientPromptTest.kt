package cn.antares.helldiver_trainer.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LlamatikLLMClientPromptTest {

    private val client = LlamatikLLMClient()

    @Test
    fun defaultModelAndSamplingConfigMatchMiniCpm5() {
        assertEquals("MiniCPM5-2B-Q4_K_M.gguf", LocalModelRegistry.ACTIVE_MODEL.fileName)
        assertEquals(LocalModelRegistry.ACTIVE_MODEL.fileName, LlamatikModels.MiniCPM5_2B.id)
        assertEquals(LocalModelRegistry.ACTIVE_MODEL.toLLModel(), client.currentLLModel())
        val cfg = LocalModelConfig()
        assertEquals(0.7f, cfg.temperature)
        assertEquals(0.95f, cfg.topP)
        assertEquals(40, cfg.topK)
        assertEquals(1.05f, cfg.repeatPenalty)
    }

    @Test
    fun normalizeNoThinkJsonPromptAppendsClosedThinkBlockForChatMl() {
        val rendered =
            "<|im_start|>system\n规则<|im_end|>\n<|im_start|>user\n你好<|im_end|>\n<|im_start|>assistant\n"
        val result = client.normalizeNoThinkJsonPrompt(rendered)
        assertEquals(
            "<|im_start|>system\n规则<|im_end|>\n<|im_start|>user\n你好<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n",
            result,
        )
    }

    @Test
    fun normalizeNoThinkJsonPromptClosesOpenThinkTagFromThinkingTemplate() {
        val rendered = "<|im_start|>user\n你好<|im_end|>\n<|im_start|>assistant\n<think>\n"
        val result = client.normalizeNoThinkJsonPrompt(rendered)
        assertEquals(
            "<|im_start|>user\n你好<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n",
            result,
        )
    }

    @Test
    fun normalizeNoThinkJsonPromptIsIdempotentWhenAlreadyClosed() {
        val alreadyClosed =
            "<|im_start|>user\n你好<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n"
        assertEquals(alreadyClosed, client.normalizeNoThinkJsonPrompt(alreadyClosed))
    }

    @Test
    fun normalizeNoThinkJsonPromptLeavesNonChatMlTemplatesUntouched() {
        val custom = "<start_of_turn>user\n你好<end_of_turn>\n<start_of_turn>model\n"
        assertEquals(custom, client.normalizeNoThinkJsonPrompt(custom))
    }

    @Test
    fun buildChatMessagesFormatsEmbeddedWikiContextWithoutDelimiterTags() {
        val rawLastUser = buildString {
            append(LlamatikLLMClient.WIKI_CONTEXT_BEGIN_TAG).append('\n')
            append("[资料库权威证据]\n[E1] 飞鹰空袭 | 呼叫指令: ↑ → ↓ →\n")
            append(LlamatikLLMClient.WIKI_CONTEXT_END_TAG).append('\n')
            append("飞鹰空袭怎么按")
        }
        val messages = client.buildChatMessages(
            baseSystemPrompt = "系统规则",
            conversationPairs = listOf(
                "user" to "上一轮问题",
                "assistant" to "上一轮回答",
                "user" to rawLastUser,
            ),
        )

        assertEquals(4, messages.size)
        assertEquals("system" to "系统规则", messages[0])
        assertEquals("user" to "上一轮问题", messages[1])
        assertEquals("assistant" to "上一轮回答", messages[2])
        assertEquals("user", messages[3].first)
        assertFalse(messages[3].second.contains(LlamatikLLMClient.WIKI_CONTEXT_BEGIN_TAG))
        assertFalse(messages[3].second.contains(LlamatikLLMClient.WIKI_CONTEXT_END_TAG))
        assertTrue(messages[3].second.contains("[E1] 飞鹰空袭"))
        assertTrue(messages[3].second.endsWith("\n\n问题：飞鹰空袭怎么按"))
    }

    @Test
    fun renderChatMlPromptBuildsValidFallbackPrompt() {
        val rendered = client.renderChatMlPrompt(
            messages = listOf(
                "system" to "sys",
                "user" to "hi",
            ),
            addAssistantPrefix = true,
        )
        assertEquals(
            "<|im_start|>system\nsys<|im_end|>\n<|im_start|>user\nhi<|im_end|>\n<|im_start|>assistant\n",
            rendered,
        )
        assertEquals(
            "<|im_start|>system\nsys<|im_end|>\n<|im_start|>user\nhi<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n",
            client.normalizeNoThinkJsonPrompt(rendered),
        )
    }
}
