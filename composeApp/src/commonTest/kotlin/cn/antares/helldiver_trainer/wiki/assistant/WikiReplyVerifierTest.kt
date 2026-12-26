package cn.antares.helldiver_trainer.wiki.assistant

import cn.antares.helldiver_trainer.data.wiki.assistant.AssistantHistoryTurn
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiEvidenceItem
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerificationStatus
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WikiReplyVerifierTest {

    private val verifier = WikiReplyVerifier()

    private val sampleEvidences = listOf(
        WikiEvidenceItem(
            refId = "E1",
            entryId = "hd2.stratagem.eagle_airstrike",
            entryNameZh = "“飞鹰”空袭",
            fieldLabel = "呼叫指令",
            displayValue = "↑ → ↓ →",
        ),
        WikiEvidenceItem(
            refId = "E2",
            entryId = "hd2.stratagem.eagle_airstrike",
            entryNameZh = "“飞鹰”空袭",
            fieldLabel = "冷却时间",
            displayValue = "待核验（严禁猜测）",
            isUnknown = true,
        ),
    )

    @Test
    fun verifiesValidEvidenceRefs() {
        val result = verifier.verify(
            answer = "飞鹰空袭指令为 ↑ → ↓ →，冷却时间待核验。",
            evidenceRefs = listOf("[e1]", "E2"),
            found = true,
            injectedEvidences = sampleEvidences,
            hadRuntimeError = false,
        )

        assertEquals(WikiReplyVerificationStatus.VERIFIED, result.status)
        assertEquals(listOf("E1", "E2"), result.validEvidenceRefs)
        assertTrue(result.invalidEvidenceRefs.isEmpty())
        assertEquals(listOf("hd2.stratagem.eagle_airstrike"), result.resolvedEntryIds)
        assertNull(result.note)
    }

    @Test
    fun filtersInvalidRefsWhenMixedWithValidRefs() {
        val result = verifier.verify(
            answer = "飞鹰空袭指令为 ↑ → ↓ →。",
            evidenceRefs = listOf("E1", "E9"),
            found = true,
            injectedEvidences = sampleEvidences,
            hadRuntimeError = false,
        )

        assertEquals(WikiReplyVerificationStatus.PARTIAL_DEGRADED, result.status)
        assertEquals(listOf("E1"), result.validEvidenceRefs)
        assertEquals(listOf("E9"), result.invalidEvidenceRefs)
    }

    @Test
    fun degradesToCardsWhenAllRefsInvalidOrMissing() {
        val outOfBounds = verifier.verify(
            answer = "编造答案",
            evidenceRefs = listOf("E9"),
            found = true,
            injectedEvidences = sampleEvidences,
            hadRuntimeError = false,
        )
        assertEquals(WikiReplyVerificationStatus.DEGRADED_TO_CARDS, outOfBounds.status)
        assertNull(outOfBounds.displayAnswer)

        val fabricatedHit = verifier.verify(
            answer = "冷却 10 秒",
            evidenceRefs = emptyList(),
            found = true,
            injectedEvidences = emptyList(),
            hadRuntimeError = false,
        )
        assertEquals(WikiReplyVerificationStatus.DEGRADED_TO_CARDS, fabricatedHit.status)
        assertNull(fabricatedHit.displayAnswer)
    }

    @Test
    fun handlesNotFoundAndRuntimeErrorsSafely() {
        val notFound = verifier.verify(
            answer = "离线资料库中未收录该条目。",
            evidenceRefs = emptyList(),
            found = false,
            injectedEvidences = emptyList(),
            hadRuntimeError = false,
        )
        assertEquals(WikiReplyVerificationStatus.NOT_FOUND_VERIFIED, notFound.status)

        val runtimeError = verifier.verify(
            answer = null,
            evidenceRefs = emptyList(),
            found = null,
            injectedEvidences = sampleEvidences,
            hadRuntimeError = true,
            errorMessage = "模型超时",
        )
        assertEquals(WikiReplyVerificationStatus.FALLBACK_ON_ERROR, runtimeError.status)
        assertNull(runtimeError.displayAnswer)
        assertEquals(listOf("hd2.stratagem.eagle_airstrike"), runtimeError.resolvedEntryIds)
    }

    @Test
    fun clampsFoundFalseWithInjectedEvidenceAndToleratesOmittedRefsWithoutOutOfBounds() {
        val refusedWithExtraneous = verifier.verify(
            answer = "虽然证据没写，但根据常识它在现实中需要10秒冷却。",
            evidenceRefs = emptyList(),
            found = false,
            injectedEvidences = sampleEvidences,
            hadRuntimeError = false,
        )
        assertEquals(WikiReplyVerificationStatus.NOT_FOUND_VERIFIED, refusedWithExtraneous.status)
        assertTrue(refusedWithExtraneous.displayAnswer?.contains("离线资料库中当前条目的该项信息待核验") == true)

        val omittedRefs = verifier.verify(
            answer = "飞鹰空袭指令是 ↑ → ↓ →。",
            evidenceRefs = emptyList(),
            found = true,
            injectedEvidences = sampleEvidences,
            hadRuntimeError = false,
        )
        assertEquals(WikiReplyVerificationStatus.PARTIAL_DEGRADED, omittedRefs.status)
        assertEquals("飞鹰空袭指令是 ↑ → ↓ →。", omittedRefs.displayAnswer)
    }

    @Test
    fun trimsHistoryToRecentTurnsWithoutThinkTagsAndWithinBudget() {
        val turns = (1..6).map { i ->
            AssistantHistoryTurn(
                userText = "第${i}个问题：" + "a".repeat(120),
                assistantAnswer = "<think>长思考过程${"b".repeat(500)}</think>简短结论$i",
                boundEntryNames = listOf("条目$i"),
            )
        }

        val trimmed = verifier.trimConversationHistory(turns, maxTurns = 3, maxTotalChars = 400)
        assertTrue(trimmed.size <= 3)
        assertTrue(trimmed.isNotEmpty())
        val totalLen = trimmed.sumOf { it.first.length + it.second.length }
        assertTrue(totalLen <= 400)
        assertTrue(trimmed.none { it.second.contains("<think>") })
        assertTrue(trimmed.last().first.startsWith("第6个问题"))
    }
}
