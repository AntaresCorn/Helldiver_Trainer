package cn.antares.helldiver_trainer.data.wiki.assistant

import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartState
import cn.antares.helldiver_trainer.data.wiki.model.RecommendationGoal
import cn.antares.helldiver_trainer.data.wiki.model.WikiDirection
import cn.antares.helldiver_trainer.data.wiki.model.WikiKind

/**
 * 玩家提问意图分类枚举，用于决定应用侧优先调用哪组仓库查询与结构化卡片。
 */
enum class WikiQuestionIntent(val labelZh: String) {
    DIRECTIONS("查呼叫指令"),
    ATTRIBUTE("查条目属性"),
    COMPARE("同配置对比"),
    MATCHUP("武器对位"),
    RECOMMEND("部位配装推荐"),
    CATALOG_LIST("分类目录枚举"),
    EXPLAIN("综合解释"),
}

/**
 * 从详情页传入或本轮解析后生效的提问上下文。
 */
data class WikiQuestionContext(
    val entryId: String? = null,
    val entryNameZh: String? = null,
    val entryKind: WikiKind? = null,
    val partId: String? = null,
    val partNameZh: String? = null,
    val partState: EnemyPartState? = null,
    val goal: RecommendationGoal? = null,
) {
    val hasAnyTarget: Boolean get() = !entryId.isNullOrBlank()
}

/**
 * 名称或家族存在歧义时呈现给玩家点选的实体消歧胶囊。
 */
data class DisambiguationOption(
    val entryId: String,
    val nameZh: String,
    val kind: WikiKind,
    val subtitle: String,
)

/**
 * 注入给本地模型的单条短编号权威证据，客户端凭 [refId] 反查 [entryId] 并核验模型引用。
 */
data class WikiEvidenceItem(
    val refId: String,
    val entryId: String,
    val entryNameZh: String,
    val fieldLabel: String,
    val displayValue: String,
    val isUnknown: Boolean = false,
    val condition: String? = null,
    val verifiedPatch: String? = null,
    val sourceId: String? = null,
)

/**
 * 对比卡片中的单行指标。
 */
data class CompareMetricRow(
    val labelZh: String,
    val leftValue: String,
    val rightValue: String,
    val diffDisplay: String,
)

/**
 * 部位推荐或对位结果卡片中的单个武器/战备推荐项。
 */
data class RecommendedWeaponItem(
    val entryId: String,
    val weaponNameZh: String,
    val configLabel: String,
    val verdictLabel: String,
    val reasonZh: String,
    val isCurated: Boolean,
)

/**
 * 由应用侧基于仓库原始字段直出的权威结构化卡片（不依赖 LLM 生成）。
 */
sealed interface WikiAssistantCard {
    data class StratagemDirectionCard(
        val entryId: String,
        val nameZh: String,
        val iconKey: String?,
        val categoryLabel: String,
        val directions: List<WikiDirection>,
        val verifiedPatch: String?,
    ) : WikiAssistantCard

    data class EntryAttributeCard(
        val entryId: String,
        val nameZh: String,
        val kind: WikiKind,
        val iconKey: String?,
        val subtitle: String,
        val facts: List<Pair<String, String>>,
        val verifiedPatch: String?,
    ) : WikiAssistantCard

    data class ComparisonCard(
        val leftEntryId: String,
        val leftNameZh: String,
        val leftConfigLabel: String,
        val leftPatch: String?,
        val rightEntryId: String,
        val rightNameZh: String,
        val rightConfigLabel: String,
        val rightPatch: String?,
        val rows: List<CompareMetricRow>,
        val patchMismatch: Boolean,
    ) : WikiAssistantCard

    data class MatchupRecommendationCard(
        val enemyId: String,
        val enemyNameZh: String,
        val partId: String,
        val partNameZh: String,
        val partStateLabel: String,
        val goalLabel: String,
        val targetPatch: String,
        val blockedNotice: String?,
        val items: List<RecommendedWeaponItem>,
        val matchupSummary: String? = null,
    ) : WikiAssistantCard

    data class CandidateEntryCard(
        val entryId: String,
        val nameZh: String,
        val kind: WikiKind,
        val iconKey: String?,
        val summary: String?,
    ) : WikiAssistantCard
}

/**
 * 客户端对模型输出执行 `evidenceRefs` 核验后的状态分级。
 */
enum class WikiReplyVerificationStatus(val labelZh: String) {
    VERIFIED("已核验"),
    PARTIAL_DEGRADED("部分引用已过滤"),
    DEGRADED_TO_CARDS("已降级展示权威卡片"),
    NOT_FOUND_VERIFIED("资料库未收录（已确认）"),
    FALLBACK_ON_ERROR("生成异常，已降级展示原始字段"),
}

/**
 * 供 `LlamatikTestPage` 调试面板展开查看的单轮诊断快照。
 */
data class AssistantDebugSnapshot(
    val intent: WikiQuestionIntent,
    val bindingSource: String,
    val resolvedEntryIds: List<String>,
    val trimmedHistoryTurns: Int,
    val evidenceBlockText: String,
    val verificationSummary: String? = null,
    val fuzzyMatches: List<String> = emptyList(),
    val rawModelOutput: String = "",
)

/**
 * `WikiAssistantEngine.prepareTurn` 产出的一轮问答前置数据包。
 */
data class PreparedWikiTurn(
    val intent: WikiQuestionIntent,
    val resolvedEntryIds: List<String>,
    val bindingSource: String,
    val disambiguationPrompt: String? = null,
    val disambiguationOptions: List<DisambiguationOption> = emptyList(),
    val cards: List<WikiAssistantCard> = emptyList(),
    val evidences: List<WikiEvidenceItem> = emptyList(),
    val evidenceBlockText: String = "",
    val effectiveContext: WikiQuestionContext? = null,
    val fuzzyMatches: List<String> = emptyList(),
)
