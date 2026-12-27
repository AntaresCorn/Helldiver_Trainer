package cn.antares.helldiver_trainer.data.wiki.assistant

import cn.antares.helldiver_trainer.data.wiki.model.AttackRef
import cn.antares.helldiver_trainer.data.wiki.model.DamageComponentKind
import cn.antares.helldiver_trainer.data.wiki.model.EnemyAttack
import cn.antares.helldiver_trainer.data.wiki.model.EnemyDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartRef
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartState
import cn.antares.helldiver_trainer.data.wiki.model.MatchupEvaluateRequest
import cn.antares.helldiver_trainer.data.wiki.model.RecommendationGoal
import cn.antares.helldiver_trainer.data.wiki.model.ResolvedElementalMultiplier
import cn.antares.helldiver_trainer.data.wiki.model.ResolvedStatusEffectRow
import cn.antares.helldiver_trainer.data.wiki.model.WeaponAttackDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponConfigDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponDetail
import cn.antares.helldiver_trainer.data.wiki.model.WikiEntryDetail
import cn.antares.helldiver_trainer.data.wiki.model.WikiFact
import cn.antares.helldiver_trainer.data.wiki.model.WikiFactStatus
import cn.antares.helldiver_trainer.data.wiki.model.WikiIndexItem
import cn.antares.helldiver_trainer.data.wiki.model.WikiKind
import cn.antares.helldiver_trainer.data.wiki.model.WikiRelationType
import cn.antares.helldiver_trainer.data.wiki.model.WikiResult
import cn.antares.helldiver_trainer.data.wiki.model.WikiSearchRequest
import cn.antares.helldiver_trainer.data.wiki.model.formatDisplay
import cn.antares.helldiver_trainer.data.wiki.model.formatHelldiversDifficulty
import cn.antares.helldiver_trainer.data.wiki.repository.WikiRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs
import kotlin.math.round

/**
 * 资料库问答协调引擎：
 * 串联 L1-L3 确定性召回、多实体消歧、仓库查数/二期对位推算、富化短编号证据打包与 4K 上下文预算控制。
 */
class WikiAssistantEngine(
    private val repository: WikiRepository,
) {
    private val mutex = Mutex()
    private var cachedParser: WikiQuestionParser? = null
    private var cachedIndexById: Map<String, WikiIndexItem> = emptyMap()

    suspend fun resolveContextDisplay(
        entryId: String?,
        partId: String?,
        partState: EnemyPartState?,
        goal: RecommendationGoal?,
    ): WikiQuestionContext? {
        if (entryId.isNullOrBlank()) return null
        val parser = getOrBuildParser()
        val indexItem = parser?.findItem(entryId)
        val entryDetail = loadEntryDetailOrNull(entryId)
        val partNameZh = entryDetail?.enemy?.parts?.firstOrNull { it.partId == partId }?.nameZh
        return WikiQuestionContext(
            entryId = entryId,
            entryNameZh = entryDetail?.nameZh ?: indexItem?.nameZh ?: entryId,
            entryKind = entryDetail?.kind ?: indexItem?.kind,
            partId = partId,
            partNameZh = partNameZh,
            partState = partState,
            goal = goal,
        )
    }

    suspend fun prepareTurn(
        question: String,
        activeContext: WikiQuestionContext?,
        lastResolvedEntryIds: List<String>,
        forcedEntryId: String? = null,
    ): PreparedWikiTurn {
        val parser = getOrBuildParser()
        if (parser == null) {
            return PreparedWikiTurn(
                intent = WikiQuestionIntent.EXPLAIN,
                resolvedEntryIds = emptyList(),
                bindingSource = "离线资料库尚未就绪",
            )
        }

        val parsed = parser.parse(question)
        val fuzzyLabels =
            parsed.fuzzyMatches.map { "${it.item.nameZh}(${it.score}:${it.matchedBy})" }

        // 若用户点选了消歧胶囊，直接按 forcedEntryId 跳过消歧执行本轮查询。
        if (!forcedEntryId.isNullOrBlank()) {
            val forcedItem = parser.findItem(forcedEntryId)
            if (forcedItem != null) {
                return buildTurnForEntities(
                    question = question,
                    parser = parser,
                    parsed = parsed,
                    entityIds = listOf(forcedItem.entryId),
                    bindingSource = "消歧胶囊选定",
                    activeContext = activeContext,
                    fuzzyLabels = fuzzyLabels,
                )
            }
        }

        // L3：分类目录枚举（如“有哪些飞鹰战备”）
        if (parsed.intent == WikiQuestionIntent.CATALOG_LIST && parsed.catalogFilter != null) {
            return buildCatalogListTurn(
                parser = parser,
                filter = parsed.catalogFilter,
                activeContext = activeContext,
                fuzzyLabels = fuzzyLabels,
            )
        }

        // L1 消歧检查：非对比意图且存在歧义候选组时先返回消歧胶囊。
        if (parsed.intent != WikiQuestionIntent.COMPARE) {
            val ambiguousGroup = parsed.entityGroups.firstOrNull { it.candidates.size > 1 }
            if (ambiguousGroup != null) {
                val options =
                    ambiguousGroup.candidates.take(MAX_DISAMBIGUATION_OPTIONS).map { item ->
                        DisambiguationOption(
                            entryId = item.entryId,
                            nameZh = item.nameZh,
                            kind = item.kind,
                            subtitle = buildOptionSubtitle(item),
                        )
                    }
                return PreparedWikiTurn(
                    intent = parsed.intent,
                    resolvedEntryIds = emptyList(),
                    bindingSource = "待消歧（${ambiguousGroup.spanText}）",
                    disambiguationPrompt = "检测到「${ambiguousGroup.spanText}」对应多条资料，请点选具体条目：",
                    disambiguationOptions = options,
                    fuzzyMatches = fuzzyLabels,
                )
            }
        }

        // 纯方向序列反查（例如 "↑→↓→ 是什么"）
        if (parsed.entityGroups.isEmpty() && parsed.directionMatches.isNotEmpty()) {
            if (parsed.directionMatches.size > 1) {
                val cards = parsed.directionMatches.mapNotNull { item ->
                    val detail = loadEntryDetailOrNull(item.entryId)
                    detail?.stratagem?.let { s ->
                        WikiAssistantCard.StratagemDirectionCard(
                            entryId = detail.entryId,
                            nameZh = detail.nameZh,
                            iconKey = detail.iconKey,
                            categoryLabel = s.category.labelZh,
                            directions = s.directions,
                            verifiedPatch = detail.verifiedPatch,
                        )
                    }
                }
                val evidences =
                    parsed.directionMatches.take(MAX_EVIDENCE_COUNT).mapIndexed { idx, item ->
                        WikiEvidenceItem(
                            refId = "E${idx + 1}",
                            entryId = item.entryId,
                            entryNameZh = item.nameZh,
                            fieldLabel = "呼叫指令",
                            displayValue = "${parser.formatDirectionsArrows(item.directions)}（${
                                parser.formatDirectionsChinese(
                                    item.directions,
                                )
                            }）",
                        )
                    }
                return finalizeTurn(
                    intent = WikiQuestionIntent.DIRECTIONS,
                    resolvedEntryIds = parsed.directionMatches.map { it.entryId },
                    bindingSource = "方向序列精确反查",
                    cards = cards,
                    evidences = evidences,
                    effectiveContext = activeContext,
                    fuzzyMatches = fuzzyLabels,
                )
            }
            return buildTurnForEntities(
                question = question,
                parser = parser,
                parsed = parsed,
                entityIds = listOf(parsed.directionMatches.first().entryId),
                bindingSource = "方向序列反查",
                activeContext = activeContext,
                fuzzyLabels = fuzzyLabels,
            )
        }

        // L1 收集显式实体
        val explicitIds = mutableListOf<String>()
        for (group in parsed.entityGroups) {
            if (parsed.intent == WikiQuestionIntent.COMPARE && group.candidates.size > 1) {
                group.candidates.take(2).forEach { candidate ->
                    if (candidate.entryId !in explicitIds) explicitIds += candidate.entryId
                }
            } else {
                val first = group.candidates.firstOrNull()
                if (first != null && first.entryId !in explicitIds) {
                    explicitIds += first.entryId
                }
            }
        }

        // L2 模糊召回裁决（仅在 L1 无命中时启用）
        if (explicitIds.isEmpty() && parsed.fuzzyMatches.isNotEmpty()) {
            val matches = parsed.fuzzyMatches
            val top1 = matches.first()
            val top2 = matches.getOrNull(1)
            val isDominant = top2 == null || (top1.score >= 75 && (top1.score - top2.score) >= 15)

            if (parsed.intent == WikiQuestionIntent.COMPARE && matches.size >= 2) {
                return buildTurnForEntities(
                    question = question,
                    parser = parser,
                    parsed = parsed,
                    entityIds = matches.take(2).map { it.item.entryId },
                    bindingSource = "模糊召回对比（${matches[0].item.nameZh} vs ${matches[1].item.nameZh}）",
                    activeContext = activeContext,
                    fuzzyLabels = fuzzyLabels,
                )
            }

            if (isDominant) {
                return buildTurnForEntities(
                    question = question,
                    parser = parser,
                    parsed = parsed,
                    entityIds = listOf(top1.item.entryId),
                    bindingSource = "模糊召回（${top1.matchedBy}/${top1.score}）",
                    activeContext = activeContext,
                    fuzzyLabels = fuzzyLabels,
                )
            }

            // 多条模糊分数相近时弹出消歧胶囊，避免瞎猜选错条目
            val options = matches.take(MAX_DISAMBIGUATION_OPTIONS).map { m ->
                DisambiguationOption(
                    entryId = m.item.entryId,
                    nameZh = m.item.nameZh,
                    kind = m.item.kind,
                    subtitle = "${buildOptionSubtitle(m.item)} · 匹配度 ${m.score}",
                )
            }
            return PreparedWikiTurn(
                intent = parsed.intent,
                resolvedEntryIds = emptyList(),
                bindingSource = "模糊召回待消歧（${parsed.coreQuery}）",
                disambiguationPrompt = "根据「${parsed.coreQuery}」找到以下相近条目，请点选确认：",
                disambiguationOptions = options,
                fuzzyMatches = fuzzyLabels,
            )
        }

        // 上下文与受限上轮指代绑定（绝不将全新无关问句硬套到上轮实体）
        val contextEntryId = activeContext?.entryId?.takeIf { parser.findItem(it) != null }
        val resolvedIds = mutableListOf<String>()
        val bindingSource: String

        when {
            explicitIds.isNotEmpty() -> {
                resolvedIds += explicitIds
                if (contextEntryId != null && contextEntryId !in resolvedIds &&
                    (parsed.hasPronounReference || parsed.intent == WikiQuestionIntent.MATCHUP || parsed.intent == WikiQuestionIntent.COMPARE)
                ) {
                    resolvedIds += contextEntryId
                    bindingSource = "问句显式抽取 + 详情上下文合并"
                } else {
                    bindingSource = "问句显式抽取"
                }
            }

            contextEntryId != null && (parsed.hasPronounReference || parsed.isShortFollowUp || parsed.coreQuery.isEmpty()) -> {
                resolvedIds += contextEntryId
                bindingSource = "详情页上下文绑定"
            }

            lastResolvedEntryIds.isNotEmpty() && (parsed.hasPronounReference || parsed.isShortFollowUp) -> {
                resolvedIds += lastResolvedEntryIds.take(2)
                bindingSource = "上一轮指代延续"
            }

            else -> {
                return finalizeTurn(
                    intent = parsed.intent,
                    resolvedEntryIds = emptyList(),
                    bindingSource = "未命中离线资料条目",
                    cards = emptyList(),
                    evidences = emptyList(),
                    effectiveContext = activeContext,
                    fuzzyMatches = fuzzyLabels,
                )
            }
        }

        return buildTurnForEntities(
            question = question,
            parser = parser,
            parsed = parsed,
            entityIds = resolvedIds,
            bindingSource = bindingSource,
            activeContext = activeContext,
            fuzzyLabels = fuzzyLabels,
        )
    }

    private fun buildCatalogListTurn(
        parser: WikiQuestionParser,
        filter: CatalogFilterSpec,
        activeContext: WikiQuestionContext?,
        fuzzyLabels: List<String>,
    ): PreparedWikiTurn {
        val matched = parser.allItems().filter { item ->
            (filter.kind == null || item.kind == filter.kind) &&
                    (filter.stratagemCategory == null || item.stratagemCategory == filter.stratagemCategory) &&
                    (filter.weaponSlot == null || item.weaponSlot == filter.weaponSlot) &&
                    (filter.enemyFaction == null || item.enemyFaction == filter.enemyFaction)
        }
        if (matched.isEmpty()) {
            return finalizeTurn(
                intent = WikiQuestionIntent.CATALOG_LIST,
                resolvedEntryIds = emptyList(),
                bindingSource = "目录过滤（${filter.labelZh}：0 条）",
                cards = emptyList(),
                evidences = emptyList(),
                effectiveContext = activeContext,
                fuzzyMatches = fuzzyLabels,
            )
        }

        val cards = matched.take(MAX_CATALOG_CARDS).map { item ->
            if (item.kind == WikiKind.STRATAGEM && item.directions.isNotEmpty()) {
                WikiAssistantCard.StratagemDirectionCard(
                    entryId = item.entryId,
                    nameZh = item.nameZh,
                    iconKey = item.iconKey,
                    categoryLabel = item.stratagemCategory?.labelZh ?: "战备",
                    directions = item.directions,
                    verifiedPatch = null,
                )
            } else {
                WikiAssistantCard.CandidateEntryCard(
                    entryId = item.entryId,
                    nameZh = item.nameZh,
                    kind = item.kind,
                    iconKey = item.iconKey,
                    summary = item.summary ?: buildOptionSubtitle(item),
                )
            }
        }

        val namesList = matched.joinToString("、") { item ->
            if (item.kind == WikiKind.STRATAGEM && item.directions.isNotEmpty()) {
                "${item.nameZh}(${parser.formatDirectionsArrows(item.directions)})"
            } else {
                item.nameZh
            }
        }
        val firstItem = matched.first()
        val evidences = listOf(
            WikiEvidenceItem(
                refId = "E1",
                entryId = firstItem.entryId,
                entryNameZh = "${filter.labelZh}目录汇总",
                fieldLabel = "已收录条目（共 ${matched.size} 条）",
                displayValue = namesList,
            ),
        )
        return finalizeTurn(
            intent = WikiQuestionIntent.CATALOG_LIST,
            resolvedEntryIds = matched.map { it.entryId },
            bindingSource = "分类目录枚举（${filter.labelZh}）",
            cards = cards,
            evidences = evidences,
            effectiveContext = activeContext,
            fuzzyMatches = fuzzyLabels,
        )
    }

    private suspend fun buildTurnForEntities(
        question: String,
        parser: WikiQuestionParser,
        parsed: ParsedQuestionResult,
        entityIds: List<String>,
        bindingSource: String,
        activeContext: WikiQuestionContext?,
        fuzzyLabels: List<String>,
    ): PreparedWikiTurn {
        val details = entityIds.mapNotNull { loadEntryDetailOrNull(it) }
        if (details.isEmpty()) {
            return finalizeTurn(
                intent = parsed.intent,
                resolvedEntryIds = emptyList(),
                bindingSource = "$bindingSource（详情加载失败）",
                cards = emptyList(),
                evidences = emptyList(),
                effectiveContext = activeContext,
                fuzzyMatches = fuzzyLabels,
            )
        }

        val effectiveIntent = refineIntent(parsed.intent, details, activeContext)

        return when (effectiveIntent) {
            WikiQuestionIntent.DIRECTIONS -> buildDirectionsTurn(
                parser = parser,
                details = details,
                bindingSource = bindingSource,
                activeContext = activeContext,
                asksMissingTiming = parsed.asksMissingTiming,
                fuzzyLabels = fuzzyLabels,
            )

            WikiQuestionIntent.COMPARE -> buildCompareTurn(
                details = details,
                bindingSource = bindingSource,
                activeContext = activeContext,
                fuzzyLabels = fuzzyLabels,
            )

            WikiQuestionIntent.RECOMMEND -> buildRecommendTurn(
                question = question,
                parser = parser,
                details = details,
                bindingSource = bindingSource,
                activeContext = activeContext,
                requestedPartState = parsed.requestedPartState,
                requestedGoal = parsed.requestedGoal,
                fuzzyLabels = fuzzyLabels,
            )

            WikiQuestionIntent.MATCHUP -> buildMatchupTurn(
                question = question,
                parser = parser,
                details = details,
                bindingSource = bindingSource,
                activeContext = activeContext,
                requestedPartState = parsed.requestedPartState,
                requestedGoal = parsed.requestedGoal,
                fuzzyLabels = fuzzyLabels,
            )

            WikiQuestionIntent.CATALOG_LIST,
            WikiQuestionIntent.ATTRIBUTE,
            WikiQuestionIntent.EXPLAIN,
                -> buildAttributeOrExplainTurn(
                intent = effectiveIntent,
                question = question,
                parser = parser,
                details = details,
                bindingSource = bindingSource,
                activeContext = activeContext,
                asksMissingTiming = parsed.asksMissingTiming,
                fuzzyLabels = fuzzyLabels,
            )
        }
    }

    private fun refineIntent(
        rawIntent: WikiQuestionIntent,
        details: List<WikiEntryDetail>,
        activeContext: WikiQuestionContext?,
    ): WikiQuestionIntent {
        val hasEnemy = details.any { it.kind == WikiKind.ENEMY }
        val hasAttacker = details.any { hasWeaponConfigs(it) }
        return when {
            rawIntent == WikiQuestionIntent.CATALOG_LIST -> WikiQuestionIntent.EXPLAIN
            rawIntent == WikiQuestionIntent.COMPARE && details.size == 1 && !hasEnemy -> WikiQuestionIntent.COMPARE
            rawIntent == WikiQuestionIntent.MATCHUP && hasEnemy && !hasAttacker -> WikiQuestionIntent.RECOMMEND
            rawIntent == WikiQuestionIntent.RECOMMEND && hasEnemy -> WikiQuestionIntent.RECOMMEND
            rawIntent == WikiQuestionIntent.DIRECTIONS && details.none { it.kind == WikiKind.STRATAGEM } -> WikiQuestionIntent.ATTRIBUTE
            rawIntent == WikiQuestionIntent.EXPLAIN && activeContext?.partId != null && hasEnemy && !hasAttacker ->
                WikiQuestionIntent.EXPLAIN

            else -> rawIntent
        }
    }

    private fun buildDirectionsTurn(
        parser: WikiQuestionParser,
        details: List<WikiEntryDetail>,
        bindingSource: String,
        activeContext: WikiQuestionContext?,
        asksMissingTiming: Boolean,
        fuzzyLabels: List<String>,
    ): PreparedWikiTurn {
        val stratagems = details.filter { it.kind == WikiKind.STRATAGEM && it.stratagem != null }
        if (stratagems.isEmpty()) {
            return finalizeTurn(
                intent = WikiQuestionIntent.ATTRIBUTE,
                resolvedEntryIds = emptyList(),
                bindingSource = bindingSource,
                cards = emptyList(),
                evidences = emptyList(),
                effectiveContext = activeContext,
                fuzzyMatches = fuzzyLabels,
            )
        }

        val cards = mutableListOf<WikiAssistantCard>()
        val evidences = mutableListOf<WikiEvidenceItem>()
        for (entry in stratagems) {
            val s = entry.stratagem ?: continue
            cards += WikiAssistantCard.StratagemDirectionCard(
                entryId = entry.entryId,
                nameZh = entry.nameZh,
                iconKey = entry.iconKey,
                categoryLabel = s.category.labelZh,
                directions = s.directions,
                verifiedPatch = entry.verifiedPatch,
            )
            val arrowText = parser.formatDirectionsArrows(s.directions)
            val zhDirs = parser.formatDirectionsChinese(s.directions)
            if (evidences.size < MAX_EVIDENCE_COUNT) {
                evidences += WikiEvidenceItem(
                    refId = "E${evidences.size + 1}",
                    entryId = entry.entryId,
                    entryNameZh = entry.nameZh,
                    fieldLabel = "呼叫指令",
                    displayValue = "$arrowText（按顺序：$zhDirs）",
                    verifiedPatch = entry.verifiedPatch,
                    sourceId = entry.sourceId,
                )
            }
            if (evidences.size < MAX_EVIDENCE_COUNT) {
                val desc = buildString {
                    append(s.category.labelZh).append("战备")
                    entry.nameEn?.let { append("，英文名 ").append(it) }
                    entry.summary?.takeIf { it.isNotBlank() }?.let { append("；简介：").append(it) }
                    s.unlockRequirement?.takeIf { it.isNotBlank() }
                        ?.let { append("；解锁：").append(it) }
                }
                evidences += WikiEvidenceItem(
                    refId = "E${evidences.size + 1}",
                    entryId = entry.entryId,
                    entryNameZh = entry.nameZh,
                    fieldLabel = "定位与简介",
                    displayValue = desc,
                    verifiedPatch = entry.verifiedPatch,
                    sourceId = entry.sourceId,
                )
            }
            val hasAnyKnownTiming = s.cooldownSeconds.status == WikiFactStatus.KNOWN ||
                    s.callInSeconds.status == WikiFactStatus.KNOWN ||
                    s.uses.status == WikiFactStatus.KNOWN
            if (evidences.size < MAX_EVIDENCE_COUNT && (asksMissingTiming || hasAnyKnownTiming)) {
                val cooldown = formatFactForEvidence(s.cooldownSeconds)
                val callIn = formatFactForEvidence(s.callInSeconds)
                val uses = formatFactForEvidence(s.uses)
                evidences += WikiEvidenceItem(
                    refId = "E${evidences.size + 1}",
                    entryId = entry.entryId,
                    entryNameZh = entry.nameZh,
                    fieldLabel = "冷却与呼叫时间",
                    displayValue = "冷却时间: $cooldown; 呼叫时间: $callIn; 使用次数: $uses",
                    isUnknown = s.cooldownSeconds.status == WikiFactStatus.UNKNOWN ||
                            s.callInSeconds.status == WikiFactStatus.UNKNOWN,
                    verifiedPatch = entry.verifiedPatch,
                    sourceId = entry.sourceId,
                )
            }
        }
        return finalizeTurn(
            intent = WikiQuestionIntent.DIRECTIONS,
            resolvedEntryIds = stratagems.map { it.entryId },
            bindingSource = bindingSource,
            cards = cards,
            evidences = evidences,
            effectiveContext = activeContext,
            fuzzyMatches = fuzzyLabels,
        )
    }

    private suspend fun buildAttributeOrExplainTurn(
        intent: WikiQuestionIntent,
        question: String,
        parser: WikiQuestionParser,
        details: List<WikiEntryDetail>,
        bindingSource: String,
        activeContext: WikiQuestionContext?,
        asksMissingTiming: Boolean,
        fuzzyLabels: List<String>,
    ): PreparedWikiTurn {
        val cards = mutableListOf<WikiAssistantCard>()
        val evidences = mutableListOf<WikiEvidenceItem>()

        for (entry in details.take(2)) {
            when (entry.kind) {
                WikiKind.STRATAGEM -> {
                    val s = entry.stratagem ?: continue
                    val arrowText = parser.formatDirectionsArrows(s.directions)
                    val zhDirs = parser.formatDirectionsChinese(s.directions)
                    if (s.directions.isNotEmpty()) {
                        cards += WikiAssistantCard.StratagemDirectionCard(
                            entryId = entry.entryId,
                            nameZh = entry.nameZh,
                            iconKey = entry.iconKey,
                            categoryLabel = s.category.labelZh,
                            directions = s.directions,
                            verifiedPatch = entry.verifiedPatch,
                        )
                    }
                    val facts = mutableListOf<Pair<String, String>>(
                        "分类" to s.category.labelZh,
                        "冷却时间" to s.cooldownSeconds.formatDisplay(),
                        "呼叫时间" to s.callInSeconds.formatDisplay(),
                        "使用次数" to s.uses.formatDisplay(),
                    )
                    s.unlockRequirement?.takeIf { it.isNotBlank() }?.let {
                        facts += "解锁条件" to it
                    }
                    val profile = s.weaponProfile
                    if (profile != null && profile.configurations.isNotEmpty()) {
                        val cfg = pickDefaultConfig(profile.configurations)
                        if (cfg != null) {
                            facts += "内置武器配置" to cfg.labelZh
                            facts += "弹匣容量" to cfg.magazineCapacity.formatDisplay()
                            facts += "射速" to cfg.fireRateRpm.formatDisplay()
                            cfg.attacks.firstOrNull()?.let { atk ->
                                facts += "伤害 (${atk.nameZh})" to atk.damage.formatDisplay()
                                facts += "穿甲等级" to formatArmorPenetration(atk.armorPenetration)
                            }
                        }
                    }
                    cards += WikiAssistantCard.EntryAttributeCard(
                        entryId = entry.entryId,
                        nameZh = entry.nameZh,
                        kind = entry.kind,
                        iconKey = entry.iconKey,
                        subtitle = entry.nameEn ?: s.category.labelZh,
                        facts = facts,
                        verifiedPatch = entry.verifiedPatch,
                    )

                    if (evidences.size < MAX_EVIDENCE_COUNT) {
                        val overview = buildString {
                            append(s.category.labelZh).append("战备")
                            entry.nameEn?.let { append("（").append(it).append("）") }
                            entry.summary?.takeIf { it.isNotBlank() }
                                ?.let { append("：").append(it) }
                            if (s.directions.isNotEmpty()) {
                                append("；呼叫指令 ").append(arrowText).append("（").append(zhDirs)
                                    .append("）")
                            }
                        }
                        evidences += WikiEvidenceItem(
                            refId = "E${evidences.size + 1}",
                            entryId = entry.entryId,
                            entryNameZh = entry.nameZh,
                            fieldLabel = "战备概述与指令",
                            displayValue = overview,
                            verifiedPatch = entry.verifiedPatch,
                        )
                    }
                    if (profile != null && evidences.size < MAX_EVIDENCE_COUNT) {
                        profile.configurations.take(2).forEach { cfg ->
                            if (evidences.size >= MAX_EVIDENCE_COUNT) return@forEach
                            val atk = cfg.attacks.firstOrNull()
                            val summary = buildString {
                                append("弹匣 ").append(formatFactForEvidence(cfg.magazineCapacity))
                                append(", 射速 ").append(formatFactForEvidence(cfg.fireRateRpm))
                                if (atk != null) {
                                    append(", ").append(formatAttackDetailForEvidence(atk))
                                }
                            }
                            evidences += WikiEvidenceItem(
                                refId = "E${evidences.size + 1}",
                                entryId = entry.entryId,
                                entryNameZh = entry.nameZh,
                                fieldLabel = "内置武器[${cfg.labelZh}]",
                                displayValue = summary,
                                verifiedPatch = entry.verifiedPatch,
                            )
                        }
                    }
                    val hasAnyKnownTiming = s.cooldownSeconds.status == WikiFactStatus.KNOWN ||
                            s.callInSeconds.status == WikiFactStatus.KNOWN ||
                            s.uses.status == WikiFactStatus.KNOWN
                    if (evidences.size < MAX_EVIDENCE_COUNT && (asksMissingTiming || hasAnyKnownTiming || profile == null)) {
                        evidences += WikiEvidenceItem(
                            refId = "E${evidences.size + 1}",
                            entryId = entry.entryId,
                            entryNameZh = entry.nameZh,
                            fieldLabel = "战备参数",
                            displayValue = "冷却: ${formatFactForEvidence(s.cooldownSeconds)}, " +
                                    "呼叫: ${formatFactForEvidence(s.callInSeconds)}, " +
                                    "次数: ${formatFactForEvidence(s.uses)}" +
                                    (s.unlockRequirement?.takeIf { it.isNotBlank() }
                                        ?.let { ", 解锁: $it" } ?: ""),
                            isUnknown = s.cooldownSeconds.status == WikiFactStatus.UNKNOWN,
                            verifiedPatch = entry.verifiedPatch,
                        )
                    }
                }

                WikiKind.WEAPON -> {
                    val w = entry.weapon ?: continue
                    val cfg = pickDefaultConfig(w.configurations)
                    val facts = mutableListOf<Pair<String, String>>(
                        "槽位 / 类型" to "${w.slot.labelZh} · ${w.weaponClass.labelZh}",
                    )
                    if (w.weaponTraits.isNotEmpty()) {
                        facts += "武器特性" to w.weaponTraits.joinToString("、")
                    }
                    if (cfg != null) {
                        facts += "配置" to cfg.labelZh
                        facts += "弹匣容量" to cfg.magazineCapacity.formatDisplay()
                        facts += "射速" to cfg.fireRateRpm.formatDisplay()
                        if (cfg.fireModes.isNotEmpty()) {
                            facts += "射击模式" to cfg.fireModes.joinToString(" / ")
                        }
                        if (cfg.ergonomics.status == WikiFactStatus.KNOWN) {
                            facts += "人机" to cfg.ergonomics.formatDisplay()
                        }
                        if (cfg.reloadTimeSeconds.status == WikiFactStatus.KNOWN) {
                            facts += "换弹时间" to cfg.reloadTimeSeconds.formatDisplay()
                        }
                        cfg.attacks.firstOrNull()?.let { atk ->
                            facts += "伤害 (${atk.nameZh})" to atk.damage.formatDisplay()
                            facts += "穿甲等级" to formatArmorPenetration(atk.armorPenetration)
                        }
                    }
                    w.procurement?.sourceZh?.takeIf { it.isNotBlank() }?.let {
                        facts += "获取途径" to it
                    }
                    if (w.attachments.isNotEmpty()) {
                        facts += "可装配件" to "${w.attachments.size} 项"
                    }
                    cards += WikiAssistantCard.EntryAttributeCard(
                        entryId = entry.entryId,
                        nameZh = entry.nameZh,
                        kind = entry.kind,
                        iconKey = entry.iconKey,
                        subtitle = entry.nameEn ?: "${w.slot.labelZh} · ${w.weaponClass.labelZh}",
                        facts = facts,
                        verifiedPatch = entry.verifiedPatch,
                    )

                    if (evidences.size < MAX_EVIDENCE_COUNT) {
                        val introText = buildString {
                            append("${w.slot.labelZh} · ${w.weaponClass.labelZh}")
                            entry.nameEn?.let { append("（").append(it).append("）") }
                            if (w.weaponTraits.isNotEmpty()) {
                                append("；特性：").append(w.weaponTraits.joinToString("、"))
                            }
                            (entry.overviewZh ?: entry.summary)?.takeIf { it.isNotBlank() }
                                ?.let { append("；简介：").append(it) }
                        }
                        evidences += WikiEvidenceItem(
                            refId = "E${evidences.size + 1}",
                            entryId = entry.entryId,
                            entryNameZh = entry.nameZh,
                            fieldLabel = "定位与简介",
                            displayValue = introText,
                            verifiedPatch = entry.verifiedPatch,
                        )
                    }

                    injectOnDemandWeaponEvidences(
                        question = question,
                        entry = entry,
                        weapon = w,
                        cfg = cfg,
                        evidences = evidences,
                    )

                    if (cfg != null) {
                        val atk = cfg.attacks.firstOrNull()
                        if (atk != null && evidences.size < MAX_EVIDENCE_COUNT) {
                            evidences += WikiEvidenceItem(
                                refId = "E${evidences.size + 1}",
                                entryId = entry.entryId,
                                entryNameZh = entry.nameZh,
                                fieldLabel = "穿甲与伤害",
                                displayValue = formatAttackDetailForEvidence(atk),
                                isUnknown = atk.armorPenetration.status == WikiFactStatus.UNKNOWN,
                                verifiedPatch = entry.verifiedPatch,
                            )
                        }
                        if (evidences.size < MAX_EVIDENCE_COUNT) {
                            val ammoText = buildString {
                                append("配置[").append(cfg.labelZh).append("]: ")
                                append("弹匣容量 ").append(formatFactForEvidence(cfg.magazineCapacity))
                                append(", 射速 ").append(formatFactForEvidence(cfg.fireRateRpm))
                                if (cfg.fireModes.isNotEmpty()) {
                                    append(", 射击模式 ").append(cfg.fireModes.joinToString("/"))
                                }
                            }
                            evidences += WikiEvidenceItem(
                                refId = "E${evidences.size + 1}",
                                entryId = entry.entryId,
                                entryNameZh = entry.nameZh,
                                fieldLabel = "弹药与射速",
                                displayValue = ammoText,
                                isUnknown = cfg.magazineCapacity.status == WikiFactStatus.UNKNOWN,
                                verifiedPatch = entry.verifiedPatch,
                            )
                        }
                    }
                    val relatedRes = repository.related(entry.entryId)
                    if (relatedRes is WikiResult.Success && relatedRes.data.isNotEmpty() && evidences.size < MAX_EVIDENCE_COUNT) {
                        val relDesc = relatedRes.data.take(3).joinToString("；") {
                            "${it.labelZh}: ${it.target.nameZh}"
                        }
                        evidences += WikiEvidenceItem(
                            refId = "E${evidences.size + 1}",
                            entryId = entry.entryId,
                            entryNameZh = entry.nameZh,
                            fieldLabel = "关联条目",
                            displayValue = relDesc,
                            verifiedPatch = entry.verifiedPatch,
                        )
                    }
                }

                WikiKind.ENEMY -> {
                    val e = entry.enemy ?: continue
                    val mainPool = e.pools.firstOrNull { it.isMain || it.poolId == e.mainPoolId }
                    val enemyDefaults = if (
                        e.elementalProfile != null || e.statusEffectProfile != null
                    ) {
                        (repository.getEnemyDefaults() as? WikiResult.Success)?.data
                    } else {
                        null
                    }
                    val resolvedElementals = enemyDefaults
                        ?.resolveElementalMultipliers(e.elementalProfile)
                        .orEmpty()
                    val nonDefaultElementals = resolvedElementals.filter {
                        it.isCustom || it.multiplier != 1.0
                    }

                    val facts = mutableListOf<Pair<String, String>>(
                        "阵营 / 体型" to "${e.faction.labelZh} · ${e.sizeClass.labelZh}",
                        "部位数量" to "${e.parts.size} 个",
                    )
                    if (mainPool != null) {
                        facts += "主体血池" to mainPool.maxHealth.formatDisplay()
                    }
                    e.minDifficulty
                        ?.takeIf { it.status == WikiFactStatus.KNOWN && it.value != null }
                        ?.let { diff ->
                            facts += "最低难度" to formatHelldiversDifficulty(diff.value!!)
                        }
                    e.behavior?.canCallReinforcements?.let { canCall ->
                        facts += "增援能力" to if (canCall) "可呼叫增援" else "不可呼叫增援"
                    }
                    val primaryAttack = e.attacks.firstOrNull { it.isPrimary }
                        ?: e.attacks.firstOrNull()
                    if (primaryAttack != null) {
                        facts += "主要攻击" to formatPrimaryAttackCardSummary(primaryAttack)
                    }
                    if (nonDefaultElementals.isNotEmpty()) {
                        facts += "元素倍率" to nonDefaultElementals.joinToString("、") {
                            "${it.labelZh} ${formatMultiplierPercent(it.multiplier)}"
                        }
                    }
                    e.parts.take(4).forEach { part ->
                        facts += "部位·${part.nameZh}" to "护甲 ${formatArmorPenetration(part.armor)}"
                    }
                    cards += WikiAssistantCard.EntryAttributeCard(
                        entryId = entry.entryId,
                        nameZh = entry.nameZh,
                        kind = entry.kind,
                        iconKey = entry.iconKey,
                        subtitle = entry.nameEn ?: "${e.faction.labelZh} · ${e.sizeClass.labelZh}",
                        facts = facts,
                        verifiedPatch = entry.verifiedPatch,
                    )
                    if (evidences.size < MAX_EVIDENCE_COUNT) {
                        val intro = buildString {
                            append("${e.faction.labelZh} · ${e.sizeClass.labelZh}")
                            entry.nameEn?.let { append("（").append(it).append("）") }
                            if (mainPool != null) {
                                append("，主体血池 ").append(formatFactForEvidence(mainPool.maxHealth))
                                mainPool.bleedHealth?.let { append("（流血阈值 $it）") }
                            }
                            (entry.overviewZh ?: entry.summary)?.takeIf { it.isNotBlank() }
                                ?.let { append("；简介：").append(it) }
                        }
                        evidences += WikiEvidenceItem(
                            refId = "E${evidences.size + 1}",
                            entryId = entry.entryId,
                            entryNameZh = entry.nameZh,
                            fieldLabel = "定位与简介",
                            displayValue = intro,
                            verifiedPatch = entry.verifiedPatch,
                        )
                    }

                    injectOnDemandEnemyEvidences(
                        question = question,
                        entry = entry,
                        enemy = e,
                        resolvedElementals = resolvedElementals,
                        resolvedStatuses = enemyDefaults
                            ?.resolveStatusEffects(e.statusEffectProfile)
                            .orEmpty(),
                        evidences = evidences,
                    )

                    val targetPartId = parser.resolvePartId(question, e)
                        ?: activeContext?.partId?.takeIf { id -> e.parts.any { it.partId == id } }
                    val prioritizedParts = if (targetPartId != null) {
                        val chosen = e.parts.firstOrNull { it.partId == targetPartId }
                        listOfNotNull(chosen) + e.parts.filter { it.partId != targetPartId }
                    } else {
                        e.parts
                    }
                    if (prioritizedParts.isNotEmpty() && evidences.size < MAX_EVIDENCE_COUNT) {
                        val poolsById = e.pools.associateBy { it.poolId }
                        prioritizedParts.take(2).forEach { part ->
                            if (evidences.size >= MAX_EVIDENCE_COUNT) return@forEach
                            val poolHp = part.healthPoolRef?.let { poolsById[it]?.maxHealth }
                            val partText = buildString {
                                append("护甲 ").append(formatArmorPenetration(part.armor))
                                if (poolHp != null && poolHp.status == WikiFactStatus.KNOWN) {
                                    append(", 部位血量 ").append(poolHp.formatDisplay())
                                }
                                if (part.durability.status == WikiFactStatus.KNOWN && part.durability.value != null) {
                                    append(", 耐久 ").append("${(part.durability.value * 100).toInt()}%")
                                }
                                if (part.onBreak.isNotEmpty()) {
                                    append(", 破坏后果: ").append(part.onBreak.joinToString("；") { it.descriptionZh })
                                }
                                part.notes?.takeIf { it.isNotBlank() }
                                    ?.let { append("；").append(it) }
                            }
                            evidences += WikiEvidenceItem(
                                refId = "E${evidences.size + 1}",
                                entryId = entry.entryId,
                                entryNameZh = entry.nameZh,
                                fieldLabel = "部位[${part.nameZh}]",
                                displayValue = partText,
                                verifiedPatch = part.verifiedPatch ?: entry.verifiedPatch,
                            )
                        }
                    }
                }
            }
        }

        return finalizeTurn(
            intent = intent,
            resolvedEntryIds = details.map { it.entryId },
            bindingSource = bindingSource,
            cards = cards,
            evidences = evidences,
            effectiveContext = activeContext,
            fuzzyMatches = fuzzyLabels,
        )
    }

    private suspend fun buildCompareTurn(
        details: List<WikiEntryDetail>,
        bindingSource: String,
        activeContext: WikiQuestionContext?,
        fuzzyLabels: List<String>,
    ): PreparedWikiTurn {
        val pair = resolveComparisonPair(details)
        if (pair == null) {
            return buildAttributeOrExplainTurn(
                intent = WikiQuestionIntent.ATTRIBUTE,
                question = "",
                parser = getOrBuildParser() ?: return finalizeTurn(
                    intent = WikiQuestionIntent.COMPARE,
                    resolvedEntryIds = details.map { it.entryId },
                    bindingSource = "$bindingSource（缺少第二个可对比条目）",
                    cards = emptyList(),
                    evidences = emptyList(),
                    effectiveContext = activeContext,
                    fuzzyMatches = fuzzyLabels,
                ),
                details = details,
                bindingSource = "$bindingSource（仅找到单一条目，展示其属性）",
                activeContext = activeContext,
                asksMissingTiming = false,
                fuzzyLabels = fuzzyLabels,
            )
        }

        val (left, right) = pair
        val leftCfg = extractDefaultConfig(left)
        val rightCfg = extractDefaultConfig(right)

        if (leftCfg == null || rightCfg == null) {
            val cards = listOf(left, right).map {
                WikiAssistantCard.CandidateEntryCard(
                    entryId = it.entryId,
                    nameZh = it.nameZh,
                    kind = it.kind,
                    iconKey = it.iconKey,
                    summary = it.summary ?: "该条目暂无武器数值配置，暂不可做数值对比",
                )
            }
            val evidences = listOf(left, right).mapIndexed { idx, it ->
                WikiEvidenceItem(
                    refId = "E${idx + 1}",
                    entryId = it.entryId,
                    entryNameZh = it.nameZh,
                    fieldLabel = "数值配置",
                    displayValue = "待核验（严禁猜测）",
                    isUnknown = true,
                    verifiedPatch = it.verifiedPatch,
                )
            }
            return finalizeTurn(
                intent = WikiQuestionIntent.COMPARE,
                resolvedEntryIds = listOf(left.entryId, right.entryId),
                bindingSource = bindingSource,
                cards = cards,
                evidences = evidences,
                effectiveContext = activeContext,
                fuzzyMatches = fuzzyLabels,
            )
        }

        val leftAtk = leftCfg.attacks.firstOrNull()
        val rightAtk = rightCfg.attacks.firstOrNull()
        val rows = listOf(
            compareIntFactRow("弹匣容量", leftCfg.magazineCapacity, rightCfg.magazineCapacity),
            compareIntFactRow("射速", leftCfg.fireRateRpm, rightCfg.fireRateRpm),
            compareIntFactRow(
                "单发伤害",
                leftAtk?.damage ?: WikiFact.unknown(),
                rightAtk?.damage ?: WikiFact.unknown(),
            ),
            compareIntFactRow(
                "耐用伤害",
                extractAttackDurableDamage(leftAtk),
                extractAttackDurableDamage(rightAtk),
            ),
            compareIntFactRow(
                "弹丸总伤",
                extractAttackTotalPelletDamage(leftAtk),
                extractAttackTotalPelletDamage(rightAtk),
            ),
            compareIntFactRow(
                "穿甲等级",
                leftAtk?.armorPenetration ?: WikiFact.unknown(),
                rightAtk?.armorPenetration ?: WikiFact.unknown(),
                prefix = "AP",
            ),
            compareIntFactRow(
                "最高穿甲",
                extractConfigMaxAp(leftCfg),
                extractConfigMaxAp(rightCfg),
                prefix = "AP",
            ),
            compareIntFactRow("人机", leftCfg.ergonomics, rightCfg.ergonomics),
        )
        val patchMismatch = left.verifiedPatch != right.verifiedPatch || left.verifiedPatch == null

        val card = WikiAssistantCard.ComparisonCard(
            leftEntryId = left.entryId,
            leftNameZh = left.nameZh,
            leftConfigLabel = leftCfg.labelZh,
            leftPatch = left.verifiedPatch,
            rightEntryId = right.entryId,
            rightNameZh = right.nameZh,
            rightConfigLabel = rightCfg.labelZh,
            rightPatch = right.verifiedPatch,
            rows = rows,
            patchMismatch = patchMismatch,
        )

        val evidences = listOf(
            WikiEvidenceItem(
                refId = "E1",
                entryId = left.entryId,
                entryNameZh = left.nameZh,
                fieldLabel = "配置[${leftCfg.labelZh}]",
                displayValue = formatConfigSummary(leftCfg),
                verifiedPatch = left.verifiedPatch,
            ),
            WikiEvidenceItem(
                refId = "E2",
                entryId = right.entryId,
                entryNameZh = right.nameZh,
                fieldLabel = "配置[${rightCfg.labelZh}]",
                displayValue = formatConfigSummary(rightCfg),
                verifiedPatch = right.verifiedPatch,
            ),
            WikiEvidenceItem(
                refId = "E3",
                entryId = left.entryId,
                entryNameZh = "${left.nameZh} vs ${right.nameZh}",
                fieldLabel = "同配置数值对比",
                displayValue = rows.joinToString("; ") { "${it.labelZh}: ${it.diffDisplay}" },
                verifiedPatch = if (patchMismatch) {
                    "${left.verifiedPatch ?: "待核验"} vs ${right.verifiedPatch ?: "待核验"}"
                } else {
                    left.verifiedPatch
                },
            ),
        )

        return finalizeTurn(
            intent = WikiQuestionIntent.COMPARE,
            resolvedEntryIds = listOf(left.entryId, right.entryId),
            bindingSource = bindingSource,
            cards = listOf(card),
            evidences = evidences,
            effectiveContext = activeContext,
            fuzzyMatches = fuzzyLabels,
        )
    }

    private suspend fun resolveComparisonPair(details: List<WikiEntryDetail>): Pair<WikiEntryDetail, WikiEntryDetail>? {
        val comparable = details.filter { hasWeaponConfigs(it) }
        if (comparable.size >= 2) {
            return comparable[0] to comparable[1]
        }
        val first = comparable.firstOrNull() ?: return null
        val relatedRes = repository.related(first.entryId)
        if (relatedRes is WikiResult.Success) {
            val variantItem =
                relatedRes.data.firstOrNull { it.relationType == WikiRelationType.VARIANT_OF }
            if (variantItem != null) {
                val other = loadEntryDetailOrNull(variantItem.target.entryId)
                if (other != null && hasWeaponConfigs(other)) {
                    return first to other
                }
            }
        }
        return null
    }

    private suspend fun buildRecommendTurn(
        question: String,
        parser: WikiQuestionParser,
        details: List<WikiEntryDetail>,
        bindingSource: String,
        activeContext: WikiQuestionContext?,
        requestedPartState: EnemyPartState?,
        requestedGoal: RecommendationGoal?,
        fuzzyLabels: List<String>,
    ): PreparedWikiTurn {
        val enemyEntry = details.firstOrNull { it.kind == WikiKind.ENEMY && it.enemy != null }
            ?: return buildAttributeOrExplainTurn(
                intent = WikiQuestionIntent.ATTRIBUTE,
                question = question,
                parser = parser,
                details = details,
                bindingSource = bindingSource,
                activeContext = activeContext,
                asksMissingTiming = false,
                fuzzyLabels = fuzzyLabels,
            )
        val enemy = enemyEntry.enemy!!
        val partId = parser.resolvePartId(question, enemy)
            ?: activeContext?.partId?.takeIf { id -> enemy.parts.any { it.partId == id } }
            ?: enemy.parts.firstOrNull()?.partId

        if (partId == null) {
            return buildAttributeOrExplainTurn(
                intent = WikiQuestionIntent.ATTRIBUTE,
                question = question,
                parser = parser,
                details = listOf(enemyEntry),
                bindingSource = bindingSource,
                activeContext = activeContext,
                asksMissingTiming = false,
                fuzzyLabels = fuzzyLabels,
            )
        }

        val part = enemy.parts.first { it.partId == partId }
        val state = requestedPartState
            ?: if (partId == activeContext?.partId && activeContext.partState != null) {
                activeContext.partState
            } else if (part.protectedByPartIds.isNotEmpty()) {
                EnemyPartState.BROKEN
            } else {
                EnemyPartState.INTACT
            }
        val goal = requestedGoal
            ?: if (partId == activeContext?.partId && activeContext.goal != null) {
                activeContext.goal
            } else {
                defaultGoalForPart(part, state)
            }

        val recRes = repository.recommendForPart(
            partRef = EnemyPartRef(enemyId = enemyEntry.entryId, partId = partId),
            state = state,
            goal = goal,
        )
        if (recRes !is WikiResult.Success) {
            return buildAttributeOrExplainTurn(
                intent = WikiQuestionIntent.ATTRIBUTE,
                question = question,
                parser = parser,
                details = listOf(enemyEntry),
                bindingSource = bindingSource,
                activeContext = activeContext,
                asksMissingTiming = false,
                fuzzyLabels = fuzzyLabels,
            )
        }

        val rec = recRes.data
        val weaponItems = mutableListOf<RecommendedWeaponItem>()
        rec.curatedRecommendations.forEach { item ->
            weaponItems += RecommendedWeaponItem(
                entryId = item.attackOption.ref.entryId,
                weaponNameZh = item.attackOption.ownerNameZh,
                configLabel = "${item.attackOption.configLabelZh} · ${item.attackOption.attackNameZh}",
                verdictLabel = "推荐",
                reasonZh = item.recommendation.reasonZh,
                isCurated = true,
            )
        }
        rec.otherViableWeapons.take(4).forEach { viable ->
            if (weaponItems.none { it.entryId == viable.attackOption.ref.entryId }) {
                weaponItems += RecommendedWeaponItem(
                    entryId = viable.attackOption.ref.entryId,
                    weaponNameZh = viable.attackOption.ownerNameZh,
                    configLabel = "${viable.attackOption.configLabelZh} · ${viable.attackOption.attackNameZh}",
                    verdictLabel = viable.evaluation.ruleResult.overallVerdict.labelZh,
                    reasonZh = viable.evaluation.matchedEvidences.firstOrNull()?.summaryZh
                        ?: "规则推算: ${viable.evaluation.ruleResult.overallVerdict.labelZh}",
                    isCurated = false,
                )
            }
        }

        val card = WikiAssistantCard.MatchupRecommendationCard(
            enemyId = enemyEntry.entryId,
            enemyNameZh = enemyEntry.nameZh,
            partId = partId,
            partNameZh = part.nameZh,
            partStateLabel = state.labelZh,
            goalLabel = goal.labelZh,
            targetPatch = rec.targetPatch,
            blockedNotice = rec.blockedNoticeZh,
            items = weaponItems,
        )

        val evidences = mutableListOf<WikiEvidenceItem>()
        evidences += WikiEvidenceItem(
            refId = "E1",
            entryId = enemyEntry.entryId,
            entryNameZh = "${enemyEntry.nameZh}·${part.nameZh}",
            fieldLabel = "部位属性与状态",
            displayValue = "状态: ${state.labelZh}, 护甲: ${formatArmorPenetration(part.armor)}, 目的: ${goal.labelZh}" +
                    (rec.blockedNoticeZh?.let { "; 阻挡提示: $it" } ?: ""),
            verifiedPatch = rec.targetPatch,
        )
        weaponItems.take(MAX_EVIDENCE_COUNT - 1).forEach { wItem ->
            evidences += WikiEvidenceItem(
                refId = "E${evidences.size + 1}",
                entryId = wItem.entryId,
                entryNameZh = wItem.weaponNameZh,
                fieldLabel = if (wItem.isCurated) "实证推荐武器" else "其它可用武器",
                displayValue = "${wItem.configLabel} | ${wItem.verdictLabel} | ${wItem.reasonZh}",
                verifiedPatch = rec.targetPatch,
            )
        }
        if (
            enemy.tacticalTips.isNotEmpty() &&
            evidences.size < MAX_EVIDENCE_COUNT &&
            TACTICAL_KEYWORDS.any { question.contains(it) }
        ) {
            evidences += WikiEvidenceItem(
                refId = "E${evidences.size + 1}",
                entryId = enemyEntry.entryId,
                entryNameZh = enemyEntry.nameZh,
                fieldLabel = "战术建议",
                displayValue = formatTacticalTipsSummary(enemy),
                verifiedPatch = enemyEntry.verifiedPatch,
            )
        }

        val updatedContext = WikiQuestionContext(
            entryId = enemyEntry.entryId,
            entryNameZh = enemyEntry.nameZh,
            entryKind = WikiKind.ENEMY,
            partId = partId,
            partNameZh = part.nameZh,
            partState = state,
            goal = goal,
        )

        return finalizeTurn(
            intent = WikiQuestionIntent.RECOMMEND,
            resolvedEntryIds = listOf(enemyEntry.entryId),
            bindingSource = bindingSource,
            cards = listOf(card),
            evidences = evidences,
            effectiveContext = updatedContext,
            fuzzyMatches = fuzzyLabels,
        )
    }

    private suspend fun buildMatchupTurn(
        question: String,
        parser: WikiQuestionParser,
        details: List<WikiEntryDetail>,
        bindingSource: String,
        activeContext: WikiQuestionContext?,
        requestedPartState: EnemyPartState?,
        requestedGoal: RecommendationGoal?,
        fuzzyLabels: List<String>,
    ): PreparedWikiTurn {
        val enemyEntry = details.firstOrNull { it.kind == WikiKind.ENEMY && it.enemy != null }
        val attackerEntry = details.firstOrNull { hasWeaponConfigs(it) }
        if (enemyEntry == null || attackerEntry == null) {
            return if (enemyEntry != null) {
                buildRecommendTurn(
                    question = question,
                    parser = parser,
                    details = listOf(enemyEntry),
                    bindingSource = bindingSource,
                    activeContext = activeContext,
                    requestedPartState = requestedPartState,
                    requestedGoal = requestedGoal,
                    fuzzyLabels = fuzzyLabels,
                )
            } else {
                buildAttributeOrExplainTurn(
                    intent = WikiQuestionIntent.ATTRIBUTE,
                    question = question,
                    parser = parser,
                    details = details,
                    bindingSource = bindingSource,
                    activeContext = activeContext,
                    asksMissingTiming = false,
                    fuzzyLabels = fuzzyLabels,
                )
            }
        }

        val enemy = enemyEntry.enemy!!
        val partId = parser.resolvePartId(question, enemy)
            ?: activeContext?.partId?.takeIf { id -> enemy.parts.any { it.partId == id } }
            ?: enemy.parts.firstOrNull()?.partId
            ?: return buildAttributeOrExplainTurn(
                intent = WikiQuestionIntent.ATTRIBUTE,
                question = question,
                parser = parser,
                details = details,
                bindingSource = bindingSource,
                activeContext = activeContext,
                asksMissingTiming = false,
                fuzzyLabels = fuzzyLabels,
            )

        val part = enemy.parts.first { it.partId == partId }
        val state = requestedPartState
            ?: if (partId == activeContext?.partId && activeContext.partState != null) {
                activeContext.partState
            } else if (part.protectedByPartIds.isNotEmpty()) {
                EnemyPartState.BROKEN
            } else {
                EnemyPartState.INTACT
            }
        val cfg = extractDefaultConfig(attackerEntry)!!
        val atk = cfg.attacks.first()
        val evalRes = repository.evaluateMatchup(
            MatchupEvaluateRequest(
                partRef = EnemyPartRef(enemyEntry.entryId, partId),
                partState = state,
                attackRef = AttackRef(attackerEntry.entryId, cfg.configId, atk.attackId),
            ),
        )
        if (evalRes !is WikiResult.Success) {
            return buildAttributeOrExplainTurn(
                intent = WikiQuestionIntent.ATTRIBUTE,
                question = question,
                parser = parser,
                details = details,
                bindingSource = bindingSource,
                activeContext = activeContext,
                asksMissingTiming = false,
                fuzzyLabels = fuzzyLabels,
            )
        }

        val eval = evalRes.data
        val rule = eval.ruleResult
        val summary = buildString {
            append("总体判定: ").append(rule.overallVerdict.labelZh)
            rule.totalPartDamagePerShot?.let { append("，预估部位伤害/发: ${it.toInt()}") }
            rule.estimatedShotsToBreak?.let { append("，预估破甲发数: $it 发") }
            rule.estimatedShotsToKill?.let { append("，预估击杀发数: $it 发") }
            if (eval.conflictReasonZh != null) {
                append("（注意: ${eval.conflictReasonZh}）")
            }
        }
        val card = WikiAssistantCard.MatchupRecommendationCard(
            enemyId = enemyEntry.entryId,
            enemyNameZh = enemyEntry.nameZh,
            partId = partId,
            partNameZh = part.nameZh,
            partStateLabel = state.labelZh,
            goalLabel = "单武对位评估",
            targetPatch = eval.targetPatch,
            blockedNotice = rule.blockedByPartNamesZh.takeIf { it.isNotEmpty() }
                ?.let { "当前需先破坏: ${it.joinToString("、")}" },
            items = listOf(
                RecommendedWeaponItem(
                    entryId = attackerEntry.entryId,
                    weaponNameZh = attackerEntry.nameZh,
                    configLabel = "${cfg.labelZh} · ${atk.nameZh}",
                    verdictLabel = rule.overallVerdict.labelZh,
                    reasonZh = eval.matchedEvidences.firstOrNull()?.summaryZh ?: summary,
                    isCurated = eval.matchedEvidences.isNotEmpty(),
                ),
            ),
            matchupSummary = summary,
        )

        val evidences = mutableListOf<WikiEvidenceItem>()
        evidences += WikiEvidenceItem(
            refId = "E1",
            entryId = attackerEntry.entryId,
            entryNameZh = "${attackerEntry.nameZh} vs ${enemyEntry.nameZh}·${part.nameZh}",
            fieldLabel = "对位规则推算",
            displayValue = "$summary（状态: ${state.labelZh}, 护甲: ${formatArmorPenetration(part.armor)}）",
            verifiedPatch = eval.targetPatch,
        )
        rule.componentResults.take(2).forEach { comp ->
            if (evidences.size >= MAX_EVIDENCE_COUNT) return@forEach
            evidences += WikiEvidenceItem(
                refId = "E${evidences.size + 1}",
                entryId = attackerEntry.entryId,
                entryNameZh = attackerEntry.nameZh,
                fieldLabel = "分量[${comp.labelZh}]",
                displayValue = buildString {
                    append(comp.verdict.labelZh)
                    comp.estimatedPartDamage?.let { append(", 部位伤约 ${it.toInt()}") }
                    if (comp.missingReasons.isNotEmpty()) {
                        append(", 缺项: ${comp.missingReasons.joinToString("、")}")
                    }
                },
                verifiedPatch = eval.targetPatch,
            )
        }
        eval.matchedEvidences.firstOrNull()?.let { matched ->
            if (evidences.size < MAX_EVIDENCE_COUNT) {
                evidences += WikiEvidenceItem(
                    refId = "E${evidences.size + 1}",
                    entryId = enemyEntry.entryId,
                    entryNameZh = enemyEntry.nameZh,
                    fieldLabel = "实测记录",
                    displayValue = matched.summaryZh,
                    verifiedPatch = matched.patchVersion,
                )
            }
        }

        val updatedContext = WikiQuestionContext(
            entryId = enemyEntry.entryId,
            entryNameZh = enemyEntry.nameZh,
            entryKind = WikiKind.ENEMY,
            partId = partId,
            partNameZh = part.nameZh,
            partState = state,
            goal = requestedGoal ?: activeContext?.goal,
        )

        return finalizeTurn(
            intent = WikiQuestionIntent.MATCHUP,
            resolvedEntryIds = listOf(attackerEntry.entryId, enemyEntry.entryId),
            bindingSource = bindingSource,
            cards = listOf(card),
            evidences = evidences,
            effectiveContext = updatedContext,
            fuzzyMatches = fuzzyLabels,
        )
    }

    private fun finalizeTurn(
        intent: WikiQuestionIntent,
        resolvedEntryIds: List<String>,
        bindingSource: String,
        cards: List<WikiAssistantCard>,
        evidences: List<WikiEvidenceItem>,
        effectiveContext: WikiQuestionContext?,
        fuzzyMatches: List<String>,
    ): PreparedWikiTurn {
        val boundedEvidences = evidences.take(MAX_EVIDENCE_COUNT)
        val evidenceText = formatEvidenceBlock(boundedEvidences)
        return PreparedWikiTurn(
            intent = intent,
            resolvedEntryIds = resolvedEntryIds.distinct(),
            bindingSource = bindingSource,
            cards = cards,
            evidences = boundedEvidences,
            evidenceBlockText = evidenceText,
            effectiveContext = effectiveContext,
            fuzzyMatches = fuzzyMatches,
        )
    }

    private fun formatEvidenceBlock(evidences: List<WikiEvidenceItem>): String {
        if (evidences.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append("[资料库权威证据]\n")
        for ((index, ev) in evidences.withIndex()) {
            val line = buildString {
                append('[').append(ev.refId).append("] ")
                append(ev.entryNameZh).append(" | ")
                append(ev.fieldLabel).append(": ").append(ev.displayValue)
                if (!ev.condition.isNullOrBlank()) {
                    append(" | 条件: ").append(ev.condition)
                }
                ev.verifiedPatch?.takeIf { it.isNotBlank() }?.let {
                    append(" | 补丁: ").append(it)
                }
            }
            if (index > 0 && sb.length + line.length + 1 > MAX_EVIDENCE_CHARS) {
                break
            }
            sb.append(line).append('\n')
        }
        return sb.toString().trimEnd()
    }

    private suspend fun getOrBuildParser(): WikiQuestionParser? {
        cachedParser?.let { return it }
        return mutex.withLock {
            cachedParser?.let { return@withLock it }
            when (val res = repository.search(WikiSearchRequest())) {
                is WikiResult.Success -> {
                    val items = res.data.map { it.item }
                    cachedIndexById = items.associateBy { it.entryId }
                    WikiQuestionParser(items).also { cachedParser = it }
                }

                else -> null
            }
        }
    }

    private suspend fun loadEntryDetailOrNull(entryId: String): WikiEntryDetail? {
        return when (val res = repository.getEntry(entryId)) {
            is WikiResult.Success -> res.data.detail
            else -> null
        }
    }

    private fun buildOptionSubtitle(item: WikiIndexItem): String = when (item.kind) {
        WikiKind.STRATAGEM -> listOfNotNull(
            item.kind.labelZh,
            item.stratagemCategory?.labelZh,
        ).joinToString(" · ")

        WikiKind.WEAPON -> listOfNotNull(
            item.weaponSlot?.labelZh ?: item.kind.labelZh,
            item.weaponClass?.labelZh,
        ).joinToString(" · ")

        WikiKind.ENEMY -> listOfNotNull(
            item.enemyFaction?.labelZh ?: item.kind.labelZh,
            item.enemySizeClass?.labelZh,
        ).joinToString(" · ")
    }

    private fun hasWeaponConfigs(detail: WikiEntryDetail): Boolean =
        extractDefaultConfig(detail)?.attacks?.isNotEmpty() == true

    private fun extractDefaultConfig(detail: WikiEntryDetail): WeaponConfigDetail? =
        when (detail.kind) {
            WikiKind.WEAPON -> pickDefaultConfig(detail.weapon?.configurations.orEmpty())
            WikiKind.STRATAGEM -> pickDefaultConfig(detail.stratagem?.weaponProfile?.configurations.orEmpty())
            WikiKind.ENEMY -> null
        }

    private fun pickDefaultConfig(configs: List<WeaponConfigDetail>): WeaponConfigDetail? =
        configs.firstOrNull { it.configId == "base" } ?: configs.firstOrNull()

    private fun formatAttackDetailForEvidence(atk: WeaponAttackDetail): String = buildString {
        append(atk.nameZh).append(": ")
        append("伤害 ").append(formatFactForEvidence(atk.damage))
        append(", 穿甲等级 ").append(formatArmorPenetration(atk.armorPenetration))
        if (atk.components.isNotEmpty()) {
            val compSummary = atk.components.take(2).joinToString("；") { comp ->
                buildString {
                    append(comp.labelZh).append("(").append(comp.componentKind.labelZh).append(" ")
                    append("普通").append(formatFactForEvidence(comp.normalDamage))
                    append("/耐久").append(formatFactForEvidence(comp.durableDamage))
                    append("/").append(formatArmorPenetration(comp.armorPenetration))
                    if (comp.pelletCount > 1) {
                        append("×").append(comp.pelletCount)
                        append(if (comp.isShrapnel) "破片" else "弹丸")
                    }
                    comp.outerRadiusMeters?.let { append(", 半径${it}m") }
                    append(")")
                }
            }
            append("；分量: ").append(compSummary)
        }
    }

    private fun formatConfigSummary(cfg: WeaponConfigDetail): String {
        val atk = cfg.attacks.firstOrNull()
        val durable = extractAttackDurableDamage(atk)
        val pelletTotal = extractAttackTotalPelletDamage(atk)
        val maxAp = extractConfigMaxAp(cfg)
        return buildString {
            append("弹匣容量 ").append(formatFactForEvidence(cfg.magazineCapacity))
            append(", 射速 ").append(formatFactForEvidence(cfg.fireRateRpm))
            if (atk != null) {
                append(", 伤害 ").append(formatFactForEvidence(atk.damage))
                if (durable.status == WikiFactStatus.KNOWN) {
                    append(", 耐用伤害 ").append(durable.formatDisplay())
                }
                if (pelletTotal.status == WikiFactStatus.KNOWN) {
                    append(", 弹丸总伤 ").append(pelletTotal.formatDisplay())
                }
                append(", 穿甲 ").append(formatArmorPenetration(atk.armorPenetration))
            }
            if (maxAp.status == WikiFactStatus.KNOWN) {
                append(", 最高穿甲 ").append(formatArmorPenetration(maxAp))
            }
            if (cfg.ergonomics.status == WikiFactStatus.KNOWN) {
                append(", 人机 ").append(cfg.ergonomics.formatDisplay())
            }
        }
    }

    private fun extractAttackDurableDamage(atk: WeaponAttackDetail?): WikiFact<Int> {
        if (atk == null) return WikiFact.unknown()
        val activeComps = atk.components.filter {
            it.componentKind != DamageComponentKind.STATUS && !it.isShrapnel
        }
        if (activeComps.isEmpty()) return WikiFact.unknown()
        if (activeComps.all {
                it.durableDamage.status == WikiFactStatus.KNOWN && it.durableDamage.value != null
            }
        ) {
            val total = activeComps.sumOf { it.durableDamage.value!! * it.pelletCount }
            return WikiFact(WikiFactStatus.KNOWN, total)
        }
        if (activeComps.size == 1) {
            return activeComps.first().durableDamage
        }
        return WikiFact.unknown()
    }

    private fun extractAttackTotalPelletDamage(atk: WeaponAttackDetail?): WikiFact<Int> {
        if (atk == null) return WikiFact.unknown()
        val activeComps = atk.components.filter {
            it.componentKind != DamageComponentKind.STATUS && !it.isShrapnel
        }
        if (activeComps.isNotEmpty()) {
            if (activeComps.all {
                    it.normalDamage.status == WikiFactStatus.KNOWN && it.normalDamage.value != null
                }
            ) {
                val total = activeComps.sumOf { it.normalDamage.value!! * it.pelletCount }
                return WikiFact(WikiFactStatus.KNOWN, total)
            }
            if (activeComps.size == 1 && activeComps.first().pelletCount == 1) {
                return activeComps.first().normalDamage
            }
            return WikiFact.unknown()
        }
        return atk.damage
    }

    private fun extractConfigMaxAp(cfg: WeaponConfigDetail): WikiFact<Int> {
        val apFacts = cfg.attacks.flatMap { atk ->
            listOf(atk.armorPenetration) +
                    atk.components
                        .filter { it.componentKind != DamageComponentKind.STATUS && !it.isShrapnel }
                        .map { it.armorPenetration }
        }
        val knownValues = apFacts.mapNotNull {
            if (it.status == WikiFactStatus.KNOWN) it.value else null
        }
        return when {
            knownValues.isNotEmpty() -> WikiFact(WikiFactStatus.KNOWN, knownValues.max())
            apFacts.isNotEmpty() && apFacts.all { it.status == WikiFactStatus.NOT_APPLICABLE } ->
                WikiFact(WikiFactStatus.NOT_APPLICABLE)

            else -> WikiFact.unknown()
        }
    }

    private fun compareIntFactRow(
        labelZh: String,
        left: WikiFact<Int>,
        right: WikiFact<Int>,
        prefix: String = "",
    ): CompareMetricRow {
        val leftText =
            if (prefix.isNotEmpty() && left.status == WikiFactStatus.KNOWN && left.value != null) {
                "$prefix${left.value}"
            } else {
                left.formatDisplay()
            }
        val rightText =
            if (prefix.isNotEmpty() && right.status == WikiFactStatus.KNOWN && right.value != null) {
                "$prefix${right.value}"
            } else {
                right.formatDisplay()
            }
        val diffText = if (
            left.status == WikiFactStatus.KNOWN &&
            right.status == WikiFactStatus.KNOWN &&
            left.value != null &&
            right.value != null &&
            left.unit == right.unit
        ) {
            val diff = right.value - left.value
            val unitSuffix = when (left.unit) {
                "rounds" -> " 发"
                "rpm" -> " 发/分"
                "seconds" -> " 秒"
                null -> ""
                else -> " ${left.unit}"
            }
            when {
                diff == 0 -> "相同（差值 0$unitSuffix）"
                diff > 0 -> "右侧多 +$diff$unitSuffix"
                else -> "左侧多 +${-diff}$unitSuffix"
            }
        } else {
            "无法直接计算（含待核验/不适用项）"
        }
        return CompareMetricRow(
            labelZh = labelZh,
            leftValue = leftText,
            rightValue = rightText,
            diffDisplay = diffText,
        )
    }

    private fun defaultGoalForPart(
        part: EnemyPartDetail,
        state: EnemyPartState,
    ): RecommendationGoal = when {
        state == EnemyPartState.BROKEN || part.protectedByPartIds.isNotEmpty() -> RecommendationGoal.ATTACK_EXPOSED
        (part.armor.value
            ?: 0) >= 3 && part.onBreak.any { it.targetPartId != null } -> RecommendationGoal.STRIP_ARMOR

        else -> RecommendationGoal.KILL
    }

    private fun <T> formatFactForEvidence(fact: WikiFact<T>): String =
        if (fact.status == WikiFactStatus.UNKNOWN) {
            "待核验（严禁猜测）"
        } else {
            fact.formatDisplay()
        }

    private fun formatArmorPenetration(fact: WikiFact<Int>): String =
        when (fact.status) {
            WikiFactStatus.KNOWN -> fact.value?.let(::describeApLevel) ?: "待核验（严禁猜测）"
            WikiFactStatus.UNKNOWN -> "待核验（严禁猜测）"
            else -> fact.formatDisplay()
        }

    private fun injectOnDemandEnemyEvidences(
        question: String,
        entry: WikiEntryDetail,
        enemy: EnemyDetail,
        resolvedElementals: List<ResolvedElementalMultiplier>,
        resolvedStatuses: List<ResolvedStatusEffectRow>,
        evidences: MutableList<WikiEvidenceItem>,
    ) {
        if (question.isBlank()) return

        if (SPAWNING_KEYWORDS.any { question.contains(it) } && evidences.size < MAX_EVIDENCE_COUNT) {
            val parts = mutableListOf<String>()
            enemy.minDifficulty?.let { diff ->
                val diffDisplay = if (diff.status == WikiFactStatus.KNOWN && diff.value != null) {
                    formatHelldiversDifficulty(diff.value)
                } else {
                    formatFactForEvidence(diff)
                }
                parts += "最低难度 $diffDisplay"
            }
            enemy.spawning?.let { sp ->
                if (sp.difficultyRules.isNotEmpty()) {
                    parts += sp.difficultyRules.take(3).joinToString("；") { rule ->
                        rule.minDifficulty?.let { "难度$it+: ${rule.textZh}" } ?: rule.textZh
                    }
                }
                if (sp.spawnTags.isNotEmpty()) {
                    parts += "生成标签: ${sp.spawnTags.take(4).joinToString("、")}"
                }
                if (sp.difficultyRules.isEmpty() && sp.summaryParagraphs.isNotEmpty()) {
                    parts += sp.summaryParagraphs.first().take(160)
                }
            }
            if (parts.isNotEmpty()) {
                evidences += WikiEvidenceItem(
                    refId = "E${evidences.size + 1}",
                    entryId = entry.entryId,
                    entryNameZh = entry.nameZh,
                    fieldLabel = "难度与生成",
                    displayValue = parts.joinToString("；"),
                    verifiedPatch = enemy.spawning?.verifiedPatch
                        ?: enemy.minDifficulty?.verifiedPatch
                        ?: entry.verifiedPatch,
                    sourceId = enemy.spawning?.sourceId ?: enemy.minDifficulty?.sourceId,
                )
            }
        }

        if (BEHAVIOR_KEYWORDS.any { question.contains(it) } &&
            enemy.behavior != null &&
            evidences.size < MAX_EVIDENCE_COUNT
        ) {
            val b = enemy.behavior
            val parts = mutableListOf<String>()
            b.canCallReinforcements?.let { canCall ->
                parts += if (canCall) "可呼叫增援" else "不可呼叫增援"
            }
            if (b.traits.isNotEmpty()) {
                parts += "特征: ${b.traits.take(4).joinToString("、")}"
            }
            if (b.paragraphs.isNotEmpty()) {
                parts += b.paragraphs.take(2).joinToString("；").take(200)
            }
            if (parts.isNotEmpty()) {
                evidences += WikiEvidenceItem(
                    refId = "E${evidences.size + 1}",
                    entryId = entry.entryId,
                    entryNameZh = entry.nameZh,
                    fieldLabel = "行为特征",
                    displayValue = parts.joinToString("；"),
                    verifiedPatch = b.verifiedPatch ?: entry.verifiedPatch,
                    sourceId = b.sourceId,
                )
            }
        }

        if (ELEMENT_OR_STATUS_KEYWORDS.any { question.contains(it) } &&
            evidences.size < MAX_EVIDENCE_COUNT
        ) {
            val nonDefaultElementals = resolvedElementals.filter {
                it.isCustom || it.multiplier != 1.0
            }
            val matchedElementals = nonDefaultElementals
                .filter { matchesElementKeyword(question, it) }
                .ifEmpty {
                    if (GENERAL_ELEMENT_KEYWORDS.any { question.contains(it) }) {
                        nonDefaultElementals
                    } else {
                        emptyList()
                    }
                }
                .take(3)
            if (matchedElementals.isNotEmpty()) {
                evidences += WikiEvidenceItem(
                    refId = "E${evidences.size + 1}",
                    entryId = entry.entryId,
                    entryNameZh = entry.nameZh,
                    fieldLabel = "元素倍率",
                    displayValue = matchedElementals.joinToString("；") {
                        "${it.labelZh} ${formatMultiplierPercent(it.multiplier)}"
                    },
                    verifiedPatch = enemy.elementalProfile?.verifiedPatch ?: entry.verifiedPatch,
                    sourceId = enemy.elementalProfile?.sourceId,
                )
            }

            if (evidences.size < MAX_EVIDENCE_COUNT && resolvedStatuses.isNotEmpty()) {
                val matchedStatuses = resolvedStatuses
                    .filter { matchesStatusKeyword(question, it) }
                    .sortedByDescending { it.isCustom || it.isExtra || it.immune }
                    .ifEmpty {
                        if (GENERAL_STATUS_KEYWORDS.any { question.contains(it) }) {
                            resolvedStatuses.filter { it.isCustom || it.isExtra || it.immune }
                        } else {
                            emptyList()
                        }
                    }
                    .take(3)
                if (matchedStatuses.isNotEmpty()) {
                    evidences += WikiEvidenceItem(
                        refId = "E${evidences.size + 1}",
                        entryId = entry.entryId,
                        entryNameZh = entry.nameZh,
                        fieldLabel = "异常状态",
                        displayValue = matchedStatuses.joinToString("；") { row ->
                            formatStatusRowForEvidence(row)
                        },
                        verifiedPatch = enemy.statusEffectProfile?.verifiedPatch
                            ?: entry.verifiedPatch,
                        sourceId = enemy.statusEffectProfile?.sourceId,
                    )
                }
            }
        }

        if (ATTACK_KEYWORDS.any { question.contains(it) } && evidences.size < MAX_EVIDENCE_COUNT) {
            val attackParts = mutableListOf<String>()
            enemy.staggerThreshold?.takeIf { it.status == WikiFactStatus.KNOWN }?.let {
                attackParts += "踉跄阈值 ${it.formatDisplay()}"
            }
            enemy.pushThreshold?.takeIf { it.status == WikiFactStatus.KNOWN }?.let {
                attackParts += "击退阈值 ${it.formatDisplay()}"
            }
            val prioritizedAttacks = enemy.attacks
                .sortedWith(
                    compareByDescending<EnemyAttack> {
                        question.contains(it.nameZh) || it.components.any { c ->
                            question.contains(c.damageType.labelZh)
                        }
                    }.thenByDescending { it.isPrimary },
                )
                .take(2)
            for (atk in prioritizedAttacks) {
                attackParts += formatEnemyAttackForEvidence(atk)
            }
            if (attackParts.isNotEmpty()) {
                evidences += WikiEvidenceItem(
                    refId = "E${evidences.size + 1}",
                    entryId = entry.entryId,
                    entryNameZh = entry.nameZh,
                    fieldLabel = "攻击与失衡阈值",
                    displayValue = attackParts.joinToString("；"),
                    verifiedPatch = prioritizedAttacks.firstOrNull()?.verifiedPatch
                        ?: entry.verifiedPatch,
                    sourceId = prioritizedAttacks.firstOrNull()?.sourceId,
                )
            }
        }

        if (TACTICAL_KEYWORDS.any { question.contains(it) } &&
            enemy.tacticalTips.isNotEmpty() &&
            evidences.size < MAX_EVIDENCE_COUNT
        ) {
            evidences += WikiEvidenceItem(
                refId = "E${evidences.size + 1}",
                entryId = entry.entryId,
                entryNameZh = entry.nameZh,
                fieldLabel = "战术建议",
                displayValue = formatTacticalTipsSummary(enemy),
                verifiedPatch = entry.verifiedPatch,
            )
        }

        injectChangeHistoryEvidence(question = question, entry = entry, evidences = evidences)
    }

    private suspend fun injectOnDemandWeaponEvidences(
        question: String,
        entry: WikiEntryDetail,
        weapon: WeaponDetail,
        cfg: WeaponConfigDetail?,
        evidences: MutableList<WikiEvidenceItem>,
    ) {
        if (question.isBlank()) return

        if (WEAPON_PROCUREMENT_KEYWORDS.any { question.contains(it) } &&
            weapon.procurement != null &&
            evidences.size < MAX_EVIDENCE_COUNT
        ) {
            val p = weapon.procurement
            val parts = mutableListOf<String>()
            p.sourceZh?.takeIf { it.isNotBlank() }?.let { parts += it }
            p.warbondNameZh?.takeIf { it.isNotBlank() }?.let { wb ->
                val wbText = if (p.warbondPage != null) "$wb 第${p.warbondPage}页" else wb
                if (parts.none { it.contains(wb) }) {
                    parts += "债券: $wbText"
                }
            }
            val costDisplay = p.costTextZh?.takeIf { it.isNotBlank() } ?: run {
                p.costAmount?.let { amt ->
                    val currencyLabel = when (p.currencyType) {
                        "free" -> "免费"
                        "medals" -> "奖章"
                        "super_credits" -> "超级货币"
                        "requisition" -> "征用点"
                        else -> p.currencyType.orEmpty()
                    }
                    if (currencyLabel == "免费") "免费" else "$amt $currencyLabel".trim()
                }
            }
            costDisplay?.takeIf { it.isNotBlank() }?.let { parts += "价格: $it" }
            p.notesZh?.takeIf { it.isNotBlank() }?.let { parts += it }
            if (parts.isNotEmpty()) {
                evidences += WikiEvidenceItem(
                    refId = "E${evidences.size + 1}",
                    entryId = entry.entryId,
                    entryNameZh = entry.nameZh,
                    fieldLabel = "获取与债券",
                    displayValue = parts.joinToString("；"),
                    verifiedPatch = entry.verifiedPatch,
                    sourceId = p.sourceId,
                )
            }
        }

        if (WEAPON_CONFIG_KEYWORDS.any { question.contains(it) } &&
            cfg != null &&
            evidences.size < MAX_EVIDENCE_COUNT
        ) {
            val configText = formatWeaponConfigOnDemandDetails(question, cfg)
            if (configText.isNotEmpty()) {
                evidences += WikiEvidenceItem(
                    refId = "E${evidences.size + 1}",
                    entryId = entry.entryId,
                    entryNameZh = entry.nameZh,
                    fieldLabel = "操控与机制[${cfg.labelZh}]",
                    displayValue = configText,
                    verifiedPatch = entry.verifiedPatch,
                )
            }
        }

        if (WEAPON_ATTACHMENT_KEYWORDS.any { question.contains(it) } &&
            weapon.attachments.isNotEmpty() &&
            evidences.size < MAX_EVIDENCE_COUNT
        ) {
            val attachmentsPack =
                (repository.getWeaponAttachments() as? WikiResult.Success)?.data
            val slotsById = attachmentsPack?.slots?.associateBy { it.slotId }.orEmpty()
            val defsById = attachmentsPack?.attachments?.associateBy { it.attachmentId }.orEmpty()
            val summaryItems = weapon.attachments.take(6).map { mount ->
                val slotLabel = slotsById[mount.slot]?.labelZh ?: defaultWeaponSlotLabel(mount.slot)
                val attName = defsById[mount.attachmentId]?.nameZh ?: mount.attachmentId
                val tags = buildList {
                    if (mount.isDefault) add("默认")
                    if (mount.isBuiltIn) add("内置")
                    mount.unlockLevel?.let { add("Lv.$it") }
                }
                val suffix = if (tags.isNotEmpty()) "(${tags.joinToString("/")})" else ""
                "$slotLabel:$attName$suffix"
            }
            val header = if (weapon.attachments.size > 6) {
                "共 ${weapon.attachments.size} 项配件（展示前 6 项）："
            } else {
                "可装配件："
            }
            evidences += WikiEvidenceItem(
                refId = "E${evidences.size + 1}",
                entryId = entry.entryId,
                entryNameZh = entry.nameZh,
                fieldLabel = "配件改装",
                displayValue = header + summaryItems.joinToString("；"),
                verifiedPatch = entry.verifiedPatch,
            )
        }

        injectChangeHistoryEvidence(question = question, entry = entry, evidences = evidences)
    }

    private fun injectChangeHistoryEvidence(
        question: String,
        entry: WikiEntryDetail,
        evidences: MutableList<WikiEvidenceItem>,
    ) {
        if (HISTORY_KEYWORDS.any { question.contains(it) } &&
            entry.changeHistory.isNotEmpty() &&
            evidences.size < MAX_EVIDENCE_COUNT
        ) {
            val historyText = entry.changeHistory.take(3).joinToString("；") { item ->
                buildString {
                    append(item.patchVersion)
                    item.date?.takeIf { it.isNotBlank() }?.let { append("($it)") }
                    append("[").append(item.changeType.labelZh).append("]: ")
                    append(item.descriptionZh)
                }
            }
            evidences += WikiEvidenceItem(
                refId = "E${evidences.size + 1}",
                entryId = entry.entryId,
                entryNameZh = entry.nameZh,
                fieldLabel = "更新历史",
                displayValue = historyText,
                verifiedPatch = entry.verifiedPatch,
            )
        }
    }

    private fun formatWeaponConfigOnDemandDetails(
        question: String,
        cfg: WeaponConfigDetail,
    ): String {
        val reloadParts = buildList {
            if (cfg.reloadTimeSeconds.status != WikiFactStatus.UNKNOWN) {
                add("空仓换弹 ${formatFactForEvidence(cfg.reloadTimeSeconds)}")
            }
            if (cfg.tacticalReloadTimeSeconds.status != WikiFactStatus.UNKNOWN) {
                add("战术换弹 ${formatFactForEvidence(cfg.tacticalReloadTimeSeconds)}")
            }
            if (cfg.roundsReloadFirstSeconds != null ||
                cfg.roundsReloadEachSeconds != null ||
                cfg.roundsReloadFullSeconds != null
            ) {
                val rStr = listOfNotNull(
                    cfg.roundsReloadFirstSeconds?.let { "首发${formatCleanDouble(it)}s" },
                    cfg.roundsReloadEachSeconds?.let { "单发${formatCleanDouble(it)}s" },
                    cfg.roundsReloadFullSeconds?.let { "全满${formatCleanDouble(it)}s" },
                ).joinToString("/")
                add("逐发装填 $rStr")
            }
        }
        val handlingParts = buildList {
            if (cfg.ergonomics.status != WikiFactStatus.UNKNOWN) {
                add("人机 ${formatFactForEvidence(cfg.ergonomics)}")
            }
            if (cfg.sway.status != WikiFactStatus.UNKNOWN) {
                add("晃动 ${formatFactForEvidence(cfg.sway)}")
            }
            if (cfg.recoilPanel.status != WikiFactStatus.UNKNOWN) {
                add("面板后坐力 ${formatFactForEvidence(cfg.recoilPanel)}")
            }
            cfg.recoilProfile?.let { r ->
                val details = listOfNotNull(
                    r.climbX?.let { "水平爬升${formatCleanDouble(it)}" },
                    r.climbY?.let { "垂直爬升${formatCleanDouble(it)}" },
                    r.spreadX?.let { "水平散布${formatCleanDouble(it)}" },
                    r.spreadY?.let { "垂直散布${formatCleanDouble(it)}" },
                )
                if (details.isNotEmpty()) add("后坐力曲线(${details.joinToString("/")})")
            }
            cfg.noiseLevel?.takeIf { it.isNotBlank() }?.let {
                add("噪音等级 ${formatNoiseLevelLabel(it)}")
            }
            if (cfg.scopeOptionsMeters.isNotEmpty()) {
                add("倍镜档位 ${cfg.scopeOptionsMeters.joinToString("/")}m")
            }
            cfg.staminaCostRatio?.let {
                add("耐力消耗倍率 ${formatCleanDouble(it)}")
            }
        }
        val reserveParts = buildList {
            if (cfg.startingReserve.status != WikiFactStatus.UNKNOWN) {
                add("起始备弹 ${formatFactForEvidence(cfg.startingReserve)}")
            }
            if (cfg.maxReserve.status != WikiFactStatus.UNKNOWN) {
                add("最大备弹 ${formatFactForEvidence(cfg.maxReserve)}")
            }
            if (cfg.supplyBoxRefill.status != WikiFactStatus.UNKNOWN) {
                add("补给箱补充 ${formatFactForEvidence(cfg.supplyBoxRefill)}")
            }
            if (cfg.ammoBoxRefill.status != WikiFactStatus.UNKNOWN) {
                add("弹药箱补充 ${formatFactForEvidence(cfg.ammoBoxRefill)}")
            }
            cfg.chamberCapacity?.let { add("膛内预装 $it") }
        }
        val heatParts = cfg.heatProfile?.let { h ->
            buildList {
                h.overheatTemp?.let { add("过热阈值 ${formatCleanDouble(it)}") }
                h.heatPerShot?.let { add("单发产热 ${formatCleanDouble(it)}") }
                h.heatPerSecond?.let { add("每秒产热 ${formatCleanDouble(it)}") }
                h.coolRateNormal?.let { add("常温散热 ${formatCleanDouble(it)}/s") }
                h.needsReloadOnOverheat?.let { add(if (it) "过热需换弹" else "过热无需换弹") }
            }
        }.orEmpty()
        val chargeParts = cfg.chargeProfile?.let { c ->
            buildList {
                if (c.stagesSeconds.isNotEmpty()) {
                    add("蓄力阶段 ${c.stagesSeconds.joinToString("/") { "${formatCleanDouble(it)}s" }}")
                }
                if (c.damageMultiplierMin != null && c.damageMultiplierMax != null) {
                    add(
                        "伤害倍率 ${formatCleanDouble(c.damageMultiplierMin)}~${
                            formatCleanDouble(
                                c.damageMultiplierMax,
                            )
                        }x",
                    )
                }
                if (c.hasOverchargeSelfDestruct) add("过载自爆")
            }
        }.orEmpty()
        val fuseParts = buildList {
            if (cfg.fuseSeconds.status != WikiFactStatus.UNKNOWN) {
                add("引信 ${formatFactForEvidence(cfg.fuseSeconds)}")
            }
            cfg.cookable?.let { add(if (it) "可捏雷延时" else "不可捏雷") }
        }

        val prioritized = mutableListOf<String>()
        val fallback = mutableListOf<String>()
        fun collect(matches: Boolean, items: List<String>) {
            if (matches) prioritized += items else fallback += items
        }
        collect(listOf("换弹", "装填").any { question.contains(it) }, reloadParts)
        collect(
            listOf("人机", "操纵", "后坐力", "晃动", "摇晃", "消音", "噪音", "声音", "倍镜", "归零")
                .any { question.contains(it) },
            handlingParts,
        )
        collect(listOf("备弹", "弹药", "补充", "补给").any { question.contains(it) }, reserveParts)
        collect(listOf("散热", "过热", "冷却").any { question.contains(it) }, heatParts)
        collect(listOf("蓄力", "充能").any { question.contains(it) }, chargeParts)
        collect(listOf("引信", "捏雷").any { question.contains(it) }, fuseParts)

        return (prioritized + fallback).distinct().take(8).joinToString("；")
    }

    private fun formatNoiseLevelLabel(noiseLevel: String): String = when (noiseLevel) {
        "none" -> "无声"
        "supressor_small" -> "消音（极小）"
        "weapon_small" -> "小"
        "weapon_medium" -> "中"
        "weapon_large" -> "大"
        "explosion_small" -> "小型爆炸"
        "explosion_large" -> "大型爆炸"
        else -> noiseLevel
    }

    private fun defaultWeaponSlotLabel(slot: String): String = when (slot) {
        "optics" -> "瞄准镜"
        "muzzle" -> "枪口"
        "underbarrel" -> "下挂"
        "magazine" -> "弹匣/散热"
        else -> "其他"
    }

    private fun formatPrimaryAttackCardSummary(attack: EnemyAttack): String {
        val comp = attack.components.firstOrNull() ?: return attack.nameZh
        return buildString {
            append(attack.nameZh).append("（").append(comp.damageType.labelZh)
            if (comp.standardDamage.status == WikiFactStatus.KNOWN && comp.standardDamage.value != null) {
                append(" · 伤害 ").append(comp.standardDamage.formatDisplay())
            } else if (!comp.damageSummaryZh.isNullOrBlank()) {
                append(" · ").append(comp.damageSummaryZh)
            }
            append("）")
        }
    }

    private fun formatEnemyAttackForEvidence(attack: EnemyAttack): String = buildString {
        append(attack.nameZh)
        if (attack.components.isNotEmpty()) {
            val compStr = attack.components.take(2).joinToString(" / ") { comp ->
                buildString {
                    append(comp.damageType.labelZh)
                    if (comp.standardDamage.status == WikiFactStatus.KNOWN) {
                        append(" 伤害").append(comp.standardDamage.formatDisplay())
                    }
                    if (comp.durableDamage.status == WikiFactStatus.KNOWN) {
                        append(" 耐久伤").append(comp.durableDamage.formatDisplay())
                    }
                    if (comp.armorPenetrationAngles.isNotEmpty()) {
                        append(" AP").append(comp.armorPenetrationAngles.joinToString("/"))
                    }
                    if (comp.staggerForce.status == WikiFactStatus.KNOWN) {
                        append(" 踉跄力").append(comp.staggerForce.formatDisplay())
                    }
                    if (comp.pushForce.status == WikiFactStatus.KNOWN) {
                        append(" 击退力").append(comp.pushForce.formatDisplay())
                    }
                    if (comp.demolitionForce.status == WikiFactStatus.KNOWN) {
                        append(" 拆毁力").append(comp.demolitionForce.formatDisplay())
                    }
                    if (!comp.damageSummaryZh.isNullOrBlank() &&
                        comp.standardDamage.status != WikiFactStatus.KNOWN
                    ) {
                        append(" ").append(comp.damageSummaryZh)
                    }
                }
            }
            append(": ").append(compStr)
        }
    }

    private fun formatTacticalTipsSummary(enemy: EnemyDetail): String =
        enemy.tacticalTips.take(3).joinToString("；") { tip ->
            if (tip.subTips.isNotEmpty()) {
                "${tip.textZh}（${tip.subTips.take(2).joinToString("；")}）"
            } else {
                tip.textZh
            }
        }

    private fun formatStatusRowForEvidence(row: ResolvedStatusEffectRow): String = buildString {
        append(row.labelZh)
        if (row.immune) {
            append(": 免疫")
        } else {
            append(": 阈值 ")
            append(formatCleanDouble(row.minThreshold))
            append("~")
            append(formatCleanDouble(row.maxThreshold))
            if (row.damageMultiplier != 1.0) {
                append(", 伤害倍率 ").append(formatMultiplierPercent(row.damageMultiplier))
            }
            if (row.durationMultiplier != 1.0) {
                append(", 持续倍率 ").append(formatMultiplierPercent(row.durationMultiplier))
            }
        }
    }

    private fun matchesElementKeyword(
        question: String,
        row: ResolvedElementalMultiplier,
    ): Boolean {
        if (question.contains(row.labelZh, ignoreCase = true) ||
            question.contains(row.elementId, ignoreCase = true)
        ) {
            return true
        }
        return when (row.elementId.lowercase()) {
            "fire" -> question.contains("火") || question.contains("燃烧")
            "arc" -> question.contains("电击") || question.contains("电")
            "acid" -> question.contains("酸")
            "bleed" -> question.contains("流血")
            "gas" -> question.contains("毒气")
            "illuminate_plasma" -> question.contains("等离子")
            "gloom" -> question.contains("毒瘴") || question.contains("阴霾")
            else -> false
        }
    }

    private fun matchesStatusKeyword(
        question: String,
        row: ResolvedStatusEffectRow,
    ): Boolean {
        if (question.contains(row.labelZh, ignoreCase = true) ||
            question.contains(row.statusId, ignoreCase = true)
        ) {
            return true
        }
        val id = row.statusId.lowercase()
        return when {
            id.contains("blind") -> question.contains("致盲")
            id.contains("deaf") -> question.contains("失聪")
            id == "fire" || id.contains("fire") ->
                question.contains("火") || question.contains("燃烧")

            id.contains("stun") -> question.contains("眩晕")
            id.contains("radiation") -> question.contains("辐射")
            id.contains("gas") -> question.contains("毒气")
            id.contains("acid") -> question.contains("酸")
            id.contains("thermite") -> question.contains("铝热")
            id.contains("lava") -> question.contains("熔岩")
            else -> false
        }
    }

    private fun formatMultiplierPercent(multiplier: Double): String {
        val pct = multiplier * 100.0
        val rounded = round(pct)
        return if (abs(pct - rounded) < 1e-6) {
            "${rounded.toInt()}%"
        } else {
            val oneDecimal = round(pct * 10.0) / 10.0
            "$oneDecimal%"
        }
    }

    private fun formatCleanDouble(value: Double): String =
        if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()

    private fun describeApLevel(ap: Int): String = when {
        ap <= 1 -> "AP$ap（无甲穿透）"
        ap == 2 -> "AP2（轻甲穿透）"
        ap == 3 -> "AP3（中甲穿透）"
        ap == 4 -> "AP4（重甲穿透）"
        else -> "AP$ap（反坦克穿透）"
    }

    companion object {
        private const val MAX_EVIDENCE_COUNT = 5
        private const val MAX_EVIDENCE_CHARS = 1400
        private const val MAX_DISAMBIGUATION_OPTIONS = 6
        private const val MAX_CATALOG_CARDS = 8

        private val SPAWNING_KEYWORDS = listOf(
            "难度", "刷新", "生成", "哪出", "哪有", "巡逻", "虫穴", "入侵", "星球",
        )
        private val BEHAVIOR_KEYWORDS = listOf(
            "增援", "呼叫", "钻地", "行为", "习性", "机制", "特征",
        )
        private val ELEMENT_OR_STATUS_KEYWORDS = listOf(
            "火", "燃烧", "电击", "酸", "毒气", "毒瘴", "等离子", "元素", "抗性", "弱火",
            "倍率", "眩晕", "异常", "状态", "辐射", "致盲", "阴霾",
        )
        private val GENERAL_ELEMENT_KEYWORDS = listOf("元素", "抗性", "倍率")
        private val GENERAL_STATUS_KEYWORDS = listOf("异常", "状态", "抗性")
        private val ATTACK_KEYWORDS = listOf(
            "攻击", "伤害", "抓挠", "撕咬", "爆炸", "武器", "穿甲", "拆毁", "踉跄", "击退",
        )
        private val TACTICAL_KEYWORDS = listOf(
            "怎么打", "战术", "应对", "克制", "策略", "技巧", "建议",
        )
        private val HISTORY_KEYWORDS = listOf(
            "历史", "更新", "补丁", "改动", "削弱", "加强", "修复",
        )
        private val WEAPON_PROCUREMENT_KEYWORDS = listOf(
            "获取",
            "解锁",
            "怎么拿",
            "怎么买",
            "在哪买",
            "债券",
            "价格",
            "勋章",
            "超级货币",
            "招募",
            "商店",
            "来源",
        )
        private val WEAPON_CONFIG_KEYWORDS = listOf(
            "换弹", "装填", "人机", "操纵", "后坐力", "晃动", "摇晃", "备弹", "弹药", "补充",
            "补给", "散热", "过热", "冷却", "蓄力", "充能", "消音", "噪音", "声音", "引信",
            "捏雷", "倍镜", "归零", "体能", "耐力",
        )
        private val WEAPON_ATTACHMENT_KEYWORDS = listOf(
            "配件", "改装", "挂件", "瞄具", "瞄准镜", "枪口", "下挂", "握把", "弹匣", "散热器",
            "解锁等级",
        )
    }
}
