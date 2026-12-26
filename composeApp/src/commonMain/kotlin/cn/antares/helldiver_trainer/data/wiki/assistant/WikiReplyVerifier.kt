package cn.antares.helldiver_trainer.data.wiki.assistant

/**
 * 裁剪多轮历史时传入的简化轮次记录。
 */
data class AssistantHistoryTurn(
    val userText: String,
    val assistantAnswer: String?,
    val boundEntryNames: List<String> = emptyList(),
)

/**
 * 客户端对模型输出执行 `evidenceRefs` 核验后的最终结果。
 */
data class VerifiedWikiReply(
    val status: WikiReplyVerificationStatus,
    val displayAnswer: String?,
    val validEvidenceRefs: List<String>,
    val invalidEvidenceRefs: List<String>,
    val resolvedEntryIds: List<String>,
    val note: String?,
)

/**
 * 客户端验真器与 4K 上下文历史裁剪器。
 *
 * 原则：不要求 2B 小模型手写长 `entryId`，仅通过短编号 `[E1..En]` 反查条目并校验是否存在越界或虚构引用；
 * 一旦发生 JSON 损坏、全越界或运行时异常，安全降级为应用侧生成的权威卡片与原始字段。
 */
class WikiReplyVerifier {

    fun verify(
        answer: String?,
        evidenceRefs: List<String>,
        found: Boolean?,
        injectedEvidences: List<WikiEvidenceItem>,
        hadRuntimeError: Boolean,
        errorMessage: String? = null,
    ): VerifiedWikiReply {
        if (hadRuntimeError) {
            return VerifiedWikiReply(
                status = WikiReplyVerificationStatus.FALLBACK_ON_ERROR,
                displayAnswer = null,
                validEvidenceRefs = emptyList(),
                invalidEvidenceRefs = emptyList(),
                resolvedEntryIds = injectedEvidences.map { it.entryId }.distinct(),
                note = errorMessage?.takeIf { it.isNotBlank() }
                    ?.let { "模型生成中断（$it），已降级展示权威卡片与原始字段" }
                    ?: "模型生成中断，已降级展示权威卡片与原始字段",
            )
        }

        val cleanedAnswer = answer?.trim().orEmpty()
        if (cleanedAnswer.isEmpty()) {
            return VerifiedWikiReply(
                status = WikiReplyVerificationStatus.FALLBACK_ON_ERROR,
                displayAnswer = null,
                validEvidenceRefs = emptyList(),
                invalidEvidenceRefs = emptyList(),
                resolvedEntryIds = injectedEvidences.map { it.entryId }.distinct(),
                note = "模型输出未通过结构化解析，已降级展示权威卡片与原始字段",
            )
        }

        val evidenceByRef = injectedEvidences.associateBy { normalizeRefId(it.refId) }
        val validRefs = mutableListOf<String>()
        val invalidRefs = mutableListOf<String>()
        for (rawRef in evidenceRefs) {
            val norm = normalizeRefId(rawRef)
            if (norm.isEmpty()) continue
            if (norm in evidenceByRef) {
                if (norm !in validRefs) validRefs += norm
            } else {
                if (norm !in invalidRefs) invalidRefs += norm
            }
        }

        if (injectedEvidences.isEmpty()) {
            return if (found == false && invalidRefs.isEmpty()) {
                VerifiedWikiReply(
                    status = WikiReplyVerificationStatus.NOT_FOUND_VERIFIED,
                    displayAnswer = cleanedAnswer,
                    validEvidenceRefs = emptyList(),
                    invalidEvidenceRefs = emptyList(),
                    resolvedEntryIds = emptyList(),
                    note = null,
                )
            } else {
                VerifiedWikiReply(
                    status = WikiReplyVerificationStatus.DEGRADED_TO_CARDS,
                    displayAnswer = null,
                    validEvidenceRefs = emptyList(),
                    invalidEvidenceRefs = invalidRefs,
                    resolvedEntryIds = emptyList(),
                    note = "当前无匹配离线证据却声明命中，已屏蔽未核验回答",
                )
            }
        }

        val allEvidenceEntryIds = injectedEvidences.map { it.entryId }.distinct()

        // 严格禁止模型输出 found == false 时顺带透出任何域外科普长文。
        if (found == false) {
            return VerifiedWikiReply(
                status = WikiReplyVerificationStatus.NOT_FOUND_VERIFIED,
                displayAnswer = "离线资料库中当前条目的该项信息待核验或暂未收录，请参考下方原始字段卡片。",
                validEvidenceRefs = emptyList(),
                invalidEvidenceRefs = emptyList(),
                resolvedEntryIds = allEvidenceEntryIds,
                note = "模型未从证据中提取到直接答案，已收束为安全提示并保留原始卡片",
            )
        }

        if (validRefs.isNotEmpty() && invalidRefs.isEmpty()) {
            val mappedEntryIds = validRefs.mapNotNull { evidenceByRef[it]?.entryId }.distinct()
            return VerifiedWikiReply(
                status = WikiReplyVerificationStatus.VERIFIED,
                displayAnswer = cleanedAnswer,
                validEvidenceRefs = validRefs,
                invalidEvidenceRefs = emptyList(),
                resolvedEntryIds = mappedEntryIds,
                note = null,
            )
        }

        if (validRefs.isNotEmpty() && invalidRefs.isNotEmpty()) {
            val mappedEntryIds = validRefs.mapNotNull { evidenceByRef[it]?.entryId }.distinct()
            return VerifiedWikiReply(
                status = WikiReplyVerificationStatus.PARTIAL_DEGRADED,
                displayAnswer = cleanedAnswer,
                validEvidenceRefs = validRefs,
                invalidEvidenceRefs = invalidRefs,
                resolvedEntryIds = mappedEntryIds,
                note = "部分引用编号无效（${invalidRefs.joinToString(", ")}），已过滤并保留已核验内容",
            )
        }

        // 当模型明确声明基于证据回答（found == true）且无任何越界编号时，仅因漏填 evidenceRefs 不直接吞掉正文。
        if (found == true && invalidRefs.isEmpty()) {
            return VerifiedWikiReply(
                status = WikiReplyVerificationStatus.PARTIAL_DEGRADED,
                displayAnswer = cleanedAnswer,
                validEvidenceRefs = emptyList(),
                invalidEvidenceRefs = emptyList(),
                resolvedEntryIds = allEvidenceEntryIds,
                note = "模型未显式标注引用编号，请以卡片原始数据为准",
            )
        }

        val reason = if (invalidRefs.isNotEmpty()) {
            "引用编号越界（${invalidRefs.joinToString(", ")}），已降级展示权威卡片与原始字段"
        } else {
            "模型未引用已注入的证据编号，已降级展示权威卡片与原始字段"
        }
        return VerifiedWikiReply(
            status = WikiReplyVerificationStatus.DEGRADED_TO_CARDS,
            displayAnswer = null,
            validEvidenceRefs = emptyList(),
            invalidEvidenceRefs = invalidRefs,
            resolvedEntryIds = allEvidenceEntryIds,
            note = reason,
        )
    }

    /**
     * 按 4K 上下文预算裁剪多轮历史：
     * 仅保留最近 [maxTurns]（默认 3）轮的紧凑摘要，剔除 `<think>` 与旧轮证据块，总字符不超过 [maxTotalChars]。
     */
    fun trimConversationHistory(
        turns: List<AssistantHistoryTurn>,
        maxTurns: Int = MAX_HISTORY_TURNS,
        maxTotalChars: Int = MAX_HISTORY_TOTAL_CHARS,
    ): List<Pair<String, String>> {
        if (turns.isEmpty() || maxTurns <= 0 || maxTotalChars <= 0) return emptyList()

        val recent = turns.takeLast(maxTurns)
        val selectedReversed = mutableListOf<Pair<String, String>>()
        var remaining = maxTotalChars

        for (turn in recent.asReversed()) {
            val userSummary = turn.userText
                .replace(THINK_BLOCK_REGEX, "")
                .trim()
                .take(MAX_USER_TURN_CHARS)
            if (userSummary.isEmpty()) continue

            val rawAnswer = turn.assistantAnswer
                .orEmpty()
                .replace(THINK_BLOCK_REGEX, "")
                .trim()
            val entityHint = turn.boundEntryNames
                .filter { it.isNotBlank() }
                .distinct()
                .take(2)
                .joinToString("、")
            val assistantSummary = buildString {
                if (entityHint.isNotEmpty()) {
                    append("[条目:").append(entityHint).append("] ")
                }
                append(rawAnswer.ifEmpty { "已返回结构化资料卡片" })
            }.take(MAX_ASSISTANT_TURN_CHARS)

            val turnCost = userSummary.length + assistantSummary.length
            if (turnCost > remaining && selectedReversed.isNotEmpty()) {
                break
            }
            if (turnCost > remaining) {
                // 即使单轮超预算，至少在截断后保留最近 1 轮，保证上下文指代连续。
                val userBudget = (remaining / 2).coerceAtLeast(24)
                val assistantBudget = (remaining - userBudget).coerceAtLeast(24)
                selectedReversed += userSummary.take(userBudget) to assistantSummary.take(
                    assistantBudget,
                )
                break
            }
            selectedReversed += userSummary to assistantSummary
            remaining -= turnCost
        }

        return selectedReversed.asReversed()
    }

    private fun normalizeRefId(raw: String): String =
        raw.trim()
            .removePrefix("[")
            .removeSuffix("]")
            .trim()
            .uppercase()

    companion object {
        const val MAX_HISTORY_TURNS = 3
        const val MAX_HISTORY_TOTAL_CHARS = 600
        private const val MAX_USER_TURN_CHARS = 80
        private const val MAX_ASSISTANT_TURN_CHARS = 120

        private val THINK_BLOCK_REGEX = Regex("""<think>[\s\S]*?</think>""")
    }
}
