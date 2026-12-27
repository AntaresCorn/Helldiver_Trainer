package cn.antares.helldiver_trainer.data.wiki.assistant

import cn.antares.helldiver_trainer.data.wiki.model.EnemyDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemyFaction
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartState
import cn.antares.helldiver_trainer.data.wiki.model.RecommendationGoal
import cn.antares.helldiver_trainer.data.wiki.model.StratagemCategory
import cn.antares.helldiver_trainer.data.wiki.model.WeaponSlot
import cn.antares.helldiver_trainer.data.wiki.model.WikiDirection
import cn.antares.helldiver_trainer.data.wiki.model.WikiIndexItem
import cn.antares.helldiver_trainer.data.wiki.model.WikiKind
import cn.antares.helldiver_trainer.data.wiki.search.WikiDirectionParser
import cn.antares.helldiver_trainer.data.wiki.search.WikiTextNormalizer

/**
 * 问句中某个字符跨度命中的候选实体组。
 */
data class EntityCandidateGroup(
    val spanText: String,
    val candidates: List<WikiIndexItem>,
)

/**
 * L2 模糊召回命中的候选条目与打分明细。
 */
data class FuzzyEntityMatch(
    val item: WikiIndexItem,
    val score: Int,
    val matchedBy: String,
)

/**
 * L3 分类目录枚举查询的过滤条件。
 */
data class CatalogFilterSpec(
    val labelZh: String,
    val kind: WikiKind? = null,
    val stratagemCategory: StratagemCategory? = null,
    val weaponSlot: WeaponSlot? = null,
    val enemyFaction: EnemyFaction? = null,
)

/**
 * `WikiQuestionParser` 对单条自然语言问句执行确定性解析后的结构化结果。
 */
data class ParsedQuestionResult(
    val intent: WikiQuestionIntent,
    val entityGroups: List<EntityCandidateGroup>,
    val fuzzyMatches: List<FuzzyEntityMatch>,
    val directionMatches: List<WikiIndexItem>,
    val catalogFilter: CatalogFilterSpec?,
    val coreQuery: String,
    val requestedPartState: EnemyPartState?,
    val requestedGoal: RecommendationGoal?,
    val hasPronounReference: Boolean,
    val asksMissingTiming: Boolean,
    val isShortFollowUp: Boolean,
)

/**
 * 基于内存 `WikiIndexPack` 的三层确定性问句解析器：
 * - L1 词典最长非重叠多实体抽取与家族变种聚合；
 * - L2 去停用词子串/数字边界/2-gram/简介模糊打分召回；
 * - L3 分类目录枚举（`CATALOG_LIST`）与 6 类玩家意图路由。
 */
class WikiQuestionParser(
    indexItems: List<WikiIndexItem>,
) {
    private data class TermEntry(
        val compactTerm: String,
        val weight: Int,
        val item: WikiIndexItem,
    )

    private data class IndexedSearchDoc(
        val item: WikiIndexItem,
        val nameZhCompact: String,
        val nameEnCompact: String,
        val aliasCompacts: List<String>,
        val modelCompacts: List<String>,
        val summaryCompact: String,
        val titleBigrams: Set<String>,
    )

    private val itemsById: Map<String, WikiIndexItem> = indexItems.associateBy { it.entryId }
    private val itemsList: List<WikiIndexItem> = indexItems

    // 按词条长度降序、权重降序排列，保证最长非重叠优先命中精确名称。
    private val termEntries: List<TermEntry> = buildTermEntries(indexItems)
    private val groupedByCompactTerm: Map<String, List<WikiIndexItem>> =
        buildGroupedByTerm(termEntries, indexItems)
    private val searchDocs: List<IndexedSearchDoc> = indexItems.map { item ->
        val nameZh = item.normalizedNameZhCompact
        val nameEn = item.normalizedNameEnCompact.orEmpty()
        val aliases = item.normalizedAliases.map { it.compact }.filter { it.isNotEmpty() }
        val models = item.normalizedModelCodes.map { it.compact }.filter { it.isNotEmpty() }
        val summary = item.summary?.let { WikiTextNormalizer.normalize(it).compact }.orEmpty()
        val bigramSource = (listOf(nameZh) + aliases).joinToString(" ")
        IndexedSearchDoc(
            item = item,
            nameZhCompact = nameZh,
            nameEnCompact = nameEn,
            aliasCompacts = aliases,
            modelCompacts = models,
            summaryCompact = summary,
            titleBigrams = buildBigrams(bigramSource),
        )
    }

    private fun buildTermEntries(items: List<WikiIndexItem>): List<TermEntry> {
        val entries = ArrayList<TermEntry>(items.size * 4)
        for (item in items) {
            if (item.normalizedNameZhCompact.isNotEmpty()) {
                entries += TermEntry(item.normalizedNameZhCompact, weight = 4, item = item)
            }
            item.normalizedNameEnCompact?.takeIf { it.isNotEmpty() }?.let {
                entries += TermEntry(it, weight = 3, item = item)
            }
            for (model in item.normalizedModelCodes) {
                if (model.compact.isNotEmpty()) {
                    entries += TermEntry(model.compact, weight = 3, item = item)
                }
            }
            for (alias in item.normalizedAliases) {
                if (alias.compact.isNotEmpty()) {
                    entries += TermEntry(alias.compact, weight = 2, item = item)
                }
            }
        }
        return entries.sortedWith(
            compareByDescending<TermEntry> { it.compactTerm.length }
                .thenByDescending { it.weight }
                .thenBy { it.item.entryId },
        )
    }

    private fun buildGroupedByTerm(
        entries: List<TermEntry>,
        allItems: List<WikiIndexItem>,
    ): Map<String, List<WikiIndexItem>> {
        val byTerm = LinkedHashMap<String, MutableList<WikiIndexItem>>()
        for (entry in entries) {
            val list = byTerm.getOrPut(entry.compactTerm) { mutableListOf() }
            if (list.none { it.entryId == entry.item.entryId }) {
                list += entry.item
            }
        }
        // 对于长度 >= 2 的中文家族基础简称（如 "解放者" / "强袭虫"），聚合名称中包含该词条的同大类变种条目。
        for ((term, matched) in byTerm) {
            if (term.length < 2 || !containsCjk(term)) continue
            val kinds = matched.map { it.kind }.toSet()
            if (kinds.size != 1) continue
            val targetKind = kinds.first()
            for (candidate in allItems) {
                if (candidate.kind != targetKind) continue
                if (matched.any { it.entryId == candidate.entryId }) continue
                if (candidate.normalizedNameZhCompact.contains(term)) {
                    matched += candidate
                }
            }
        }
        return byTerm
    }

    fun parse(question: String): ParsedQuestionResult {
        val normalized = WikiTextNormalizer.normalize(question)
        val compact = normalized.compact

        val groups = extractEntityGroups(compact)
        val directionMatches = matchDirectionsInQuestion(question)
        val coreQuery = extractCoreQuery(question)
        val catalogFilter = detectCatalogFilter(question)
        val fuzzyMatches =
            if (groups.isEmpty() && directionMatches.isEmpty() && catalogFilter == null) {
                scoreFuzzyCandidates(coreQuery)
            } else {
                emptyList()
            }

        val intent = detectIntent(
            rawQuestion = question,
            compactQuestion = compact,
            groups = groups,
            fuzzyMatches = fuzzyMatches,
            directionMatches = directionMatches,
            catalogFilter = catalogFilter,
        )
        val requestedPartState = detectPartState(question)
        val requestedGoal = detectGoal(question)
        val hasPronoun = PRONOUN_HINTS.any { question.contains(it) }
        val asksTiming = TIMING_ATTRIBUTE_HINTS.any { question.contains(it) }
        val isShortFollowUp = groups.isEmpty() &&
                fuzzyMatches.isEmpty() &&
                directionMatches.isEmpty() &&
                catalogFilter == null &&
                coreQuery.isEmpty() &&
                compact.length <= 8 &&
                (ATTRIBUTE_HINTS.any { question.contains(it) } || DIRECTION_HINTS.any {
                    question.contains(
                        it,
                    )
                })

        return ParsedQuestionResult(
            intent = intent,
            entityGroups = groups,
            fuzzyMatches = fuzzyMatches,
            directionMatches = directionMatches,
            catalogFilter = catalogFilter,
            coreQuery = coreQuery,
            requestedPartState = requestedPartState,
            requestedGoal = requestedGoal,
            hasPronounReference = hasPronoun,
            asksMissingTiming = asksTiming,
            isShortFollowUp = isShortFollowUp,
        )
    }

    private fun extractEntityGroups(compactQuestion: String): List<EntityCandidateGroup> {
        if (compactQuestion.isEmpty()) return emptyList()

        val result = mutableListOf<EntityCandidateGroup>()
        val seenEntrySets = mutableSetOf<Set<String>>()
        var index = 0
        while (index < compactQuestion.length) {
            val matchedTerm = findLongestTermAt(compactQuestion, index)
            if (matchedTerm != null) {
                val candidates = groupedByCompactTerm[matchedTerm].orEmpty()
                val idSet = candidates.map { it.entryId }.toSet()
                if (candidates.isNotEmpty() && idSet !in seenEntrySets) {
                    seenEntrySets += idSet
                    result += EntityCandidateGroup(spanText = matchedTerm, candidates = candidates)
                }
                index += matchedTerm.length
            } else {
                index++
            }
        }
        return result
    }

    private fun findLongestTermAt(compactQuestion: String, startIndex: Int): String? {
        for (entry in termEntries) {
            val term = entry.compactTerm
            if (!isSearchableTerm(term, compactQuestion)) continue
            if (startIndex + term.length > compactQuestion.length) continue
            if (!compactQuestion.regionMatches(startIndex, term, 0, term.length)) continue
            if (isAsciiAlphanumeric(term) && !hasAsciiWordBoundaries(
                    compactQuestion,
                    startIndex,
                    term.length,
                )
            ) {
                continue
            }
            return term
        }
        return null
    }

    private fun isSearchableTerm(term: String, wholeCompactQuestion: String): Boolean {
        if (term.isEmpty()) return false
        if (wholeCompactQuestion == term) return true
        if (isAsciiAlphanumeric(term)) {
            if (term.all { it.isDigit() }) return term.length >= 3
            return term.length >= 2
        }
        return term.length >= 2
    }

    private fun hasAsciiWordBoundaries(text: String, start: Int, length: Int): Boolean {
        val prevOk = start == 0 || !isAsciiChar(text[start - 1])
        val end = start + length
        val nextOk = end >= text.length || !isAsciiChar(text[end])
        return prevOk && nextOk
    }

    /**
     * L2：剥离常见疑问词与属性词，保留核心检索串（例如 `"500的按键是什么"` -> `"500"`）。
     */
    internal fun extractCoreQuery(question: String): String {
        var working = question.trim().lowercase()
        for (phrase in STOP_PHRASES_SORTED) {
            working = working.replace(phrase, " ")
        }
        working = PUNCTUATION_AND_SINGLE_PARTICLES.fold(working) { acc, token ->
            acc.replace(token, " ")
        }
        return WikiTextNormalizer.normalize(working).compact
    }

    private fun scoreFuzzyCandidates(coreQuery: String): List<FuzzyEntityMatch> {
        if (coreQuery.length < 2) return emptyList()
        if (coreQuery.all { it.isDigit() } && coreQuery.length < 3) return emptyList()

        val isDigitsOnly = coreQuery.all { it.isDigit() }
        val queryBigrams =
            if (coreQuery.length >= 2 && !isDigitsOnly) buildBigrams(coreQuery) else emptySet()

        val scored = ArrayList<FuzzyEntityMatch>()
        for (doc in searchDocs) {
            var bestScore = 0
            var matchedBy = ""

            val titleTargets = listOf(doc.nameZhCompact, doc.nameEnCompact) +
                    doc.aliasCompacts +
                    doc.modelCompacts

            for (target in titleTargets) {
                if (target.isEmpty()) continue
                val candidateScore: Int
                val reason: String
                when {
                    target == coreQuery -> {
                        candidateScore = 100
                        reason = "核心词精确命中"
                    }

                    isDigitsOnly && containsNumericToken(target, coreQuery) -> {
                        candidateScore = 88
                        reason = "数字标识匹配"
                    }

                    !isDigitsOnly && target.contains(coreQuery) -> {
                        val densityBonus = (coreQuery.length * 14 / target.length).coerceIn(1, 14)
                        candidateScore = 72 + densityBonus
                        reason = "名称/别名子串"
                    }

                    else -> {
                        candidateScore = 0
                        reason = ""
                    }
                }
                if (candidateScore > bestScore) {
                    bestScore = candidateScore
                    matchedBy = reason
                }
            }

            if (bestScore == 0 && queryBigrams.isNotEmpty() && doc.titleBigrams.isNotEmpty()) {
                val overlap = queryBigrams.count { it in doc.titleBigrams }
                if (overlap >= 1) {
                    val ratio = overlap.toDouble() / queryBigrams.size.toDouble()
                    if (ratio >= 0.4) {
                        val bigramScore = (45 + (ratio * 24).toInt()).coerceAtMost(69)
                        if (bigramScore > bestScore) {
                            bestScore = bigramScore
                            matchedBy = "双字特征相似度"
                        }
                    }
                }
            }

            if (!isDigitsOnly && coreQuery.length >= 2 && doc.summaryCompact.contains(coreQuery)) {
                val summaryScore = if (bestScore > 0) (bestScore + 5).coerceAtMost(99) else 42
                if (summaryScore > bestScore) {
                    bestScore = summaryScore
                    matchedBy = "简介命中"
                }
            }

            if (bestScore >= MIN_FUZZY_SCORE) {
                scored += FuzzyEntityMatch(
                    item = doc.item,
                    score = bestScore,
                    matchedBy = matchedBy,
                )
            }
        }

        return scored.sortedWith(
            compareByDescending<FuzzyEntityMatch> { it.score }
                .thenBy { it.item.trainingOrder ?: Int.MAX_VALUE }
                .thenBy { it.item.nameZh },
        ).take(MAX_FUZZY_RESULTS)
    }

    private fun containsNumericToken(target: String, digits: String): Boolean {
        var idx = target.indexOf(digits)
        while (idx >= 0) {
            val prevOk = idx == 0 || !target[idx - 1].isDigit()
            val end = idx + digits.length
            val nextOk = end >= target.length || !target[end].isDigit()
            if (prevOk && nextOk) return true
            idx = target.indexOf(digits, startIndex = idx + 1)
        }
        return false
    }

    private fun buildBigrams(compactText: String): Set<String> {
        val clean = compactText.filterNot { it.isWhitespace() }
        if (clean.length < 2) return emptySet()
        val set = HashSet<String>(clean.length)
        for (i in 0 until clean.length - 1) {
            set += clean.substring(i, i + 2)
        }
        return set
    }

    /**
     * L3：识别“有哪些飞鹰战备”“目前收录了哪些敌人/武器”等分类枚举意图。
     */
    private fun detectCatalogFilter(question: String): CatalogFilterSpec? {
        if (CATALOG_LIST_HINTS.none { question.contains(it) }) return null
        val category = when {
            question.contains("飞鹰") -> StratagemCategory.EAGLE
            question.contains("轨道") -> StratagemCategory.ORBITAL
            question.contains("支援武器") -> StratagemCategory.SUPPORT_WEAPON
            question.contains("背包") -> StratagemCategory.BACKPACK
            question.contains("载具") -> StratagemCategory.VEHICLE
            question.contains("防守") || question.contains("哨戒") -> StratagemCategory.DEFENSIVE
            question.contains("任务") -> StratagemCategory.MISSION
            else -> null
        }
        if (category != null) {
            return CatalogFilterSpec(
                labelZh = "${category.labelZh}战备",
                kind = WikiKind.STRATAGEM,
                stratagemCategory = category,
            )
        }
        val faction = when {
            question.contains("终结族") || question.contains("虫族") || question.contains("虫子") ->
                EnemyFaction.TERMINID

            question.contains("机器人") || question.contains("生化") -> EnemyFaction.AUTOMATON
            question.contains("光能") -> EnemyFaction.ILLUMINATE
            else -> null
        }
        if (faction != null) {
            return CatalogFilterSpec(
                labelZh = "${faction.labelZh}敌人",
                kind = WikiKind.ENEMY,
                enemyFaction = faction,
            )
        }
        val slot = when {
            question.contains("主武器") -> WeaponSlot.PRIMARY
            question.contains("副武器") -> WeaponSlot.SECONDARY
            question.contains("投掷") || question.contains("手雷") -> WeaponSlot.THROWABLE
            else -> null
        }
        if (slot != null) {
            return CatalogFilterSpec(
                labelZh = slot.labelZh,
                kind = WikiKind.WEAPON,
                weaponSlot = slot,
            )
        }
        return when {
            question.contains("武器") -> CatalogFilterSpec(labelZh = "武器", kind = WikiKind.WEAPON)
            question.contains("敌人") || question.contains("怪物") ->
                CatalogFilterSpec(labelZh = "敌人", kind = WikiKind.ENEMY)

            question.contains("战备") -> CatalogFilterSpec(
                labelZh = "战备",
                kind = WikiKind.STRATAGEM,
            )

            else -> null
        }
    }

    private fun matchDirectionsInQuestion(question: String): List<WikiIndexItem> {
        val directWhole = WikiDirectionParser.parseOrNull(question)
        if (directWhole != null) {
            return itemsList.filter { it.kind == WikiKind.STRATAGEM && it.directions == directWhole }
        }
        val arrowMatch = ARROW_RUN_REGEX.find(question) ?: return emptyList()
        val parsed = WikiDirectionParser.parseOrNull(arrowMatch.value) ?: return emptyList()
        return itemsList.filter { it.kind == WikiKind.STRATAGEM && it.directions == parsed }
    }

    private fun detectIntent(
        rawQuestion: String,
        compactQuestion: String,
        groups: List<EntityCandidateGroup>,
        fuzzyMatches: List<FuzzyEntityMatch>,
        directionMatches: List<WikiIndexItem>,
        catalogFilter: CatalogFilterSpec?,
    ): WikiQuestionIntent {
        val lower = rawQuestion.lowercase()
        if (catalogFilter != null && groups.isEmpty()) {
            return WikiQuestionIntent.CATALOG_LIST
        }
        if (COMPARE_HINTS.any { lower.contains(it) || compactQuestion.contains(it) }) {
            return WikiQuestionIntent.COMPARE
        }
        if (RECOMMEND_HINTS.any { lower.contains(it) }) {
            return WikiQuestionIntent.RECOMMEND
        }

        val resolvedItems = groups.mapNotNull { it.candidates.firstOrNull() } +
                fuzzyMatches.map { it.item }
        val resolvedKinds = resolvedItems.map { it.kind }.toSet()
        val hasEnemy = WikiKind.ENEMY in resolvedKinds
        val hasAttacker = resolvedItems.any {
            it.kind == WikiKind.WEAPON || it.kind == WikiKind.STRATAGEM
        }
        if (MATCHUP_HINTS.any { lower.contains(it) } || (hasEnemy && hasAttacker)) {
            return WikiQuestionIntent.MATCHUP
        }
        if (DIRECTION_HINTS.any { lower.contains(it) } || directionMatches.isNotEmpty()) {
            return WikiQuestionIntent.DIRECTIONS
        }
        if (ATTRIBUTE_HINTS.any { lower.contains(it) }) {
            return WikiQuestionIntent.ATTRIBUTE
        }
        return WikiQuestionIntent.EXPLAIN
    }

    fun detectPartState(question: String): EnemyPartState? = when {
        BROKEN_HINTS.any { question.contains(it) } -> EnemyPartState.BROKEN
        INTACT_HINTS.any { question.contains(it) } -> EnemyPartState.INTACT
        else -> null
    }

    fun detectGoal(question: String): RecommendationGoal? = when {
        STRIP_GOAL_HINTS.any { question.contains(it) } -> RecommendationGoal.STRIP_ARMOR
        EXPOSED_GOAL_HINTS.any { question.contains(it) } -> RecommendationGoal.ATTACK_EXPOSED
        DISABLE_GOAL_HINTS.any { question.contains(it) } -> RecommendationGoal.DISABLE_ABILITY
        KILL_GOAL_HINTS.any { question.contains(it) } -> RecommendationGoal.KILL
        else -> null
    }

    /**
     * 在已绑定的敌人 [EnemyDetail] 中根据问句关键词解析最匹配的部位 ID。
     */
    fun resolvePartId(question: String, enemy: EnemyDetail): String? {
        if (enemy.parts.isEmpty()) return null
        val compactQ = WikiTextNormalizer.normalize(question).compact
        if (compactQ.isEmpty()) return null

        val sortedParts = enemy.parts.sortedByDescending {
            WikiTextNormalizer.normalize(it.nameZh).compact.length
        }
        for (part in sortedParts) {
            val partCompact = WikiTextNormalizer.normalize(part.nameZh).compact
            if (partCompact.isNotEmpty() && compactQ.contains(partCompact)) {
                return part.partId
            }
        }

        val wantsFlesh = BROKEN_HINTS.any { question.contains(it) } ||
                EXPOSED_GOAL_HINTS.any { question.contains(it) }
        for ((keywords, partMatchers) in PART_SYNONYM_RULES) {
            if (keywords.none { question.contains(it) }) continue
            val matchedParts = enemy.parts.filter { part ->
                partMatchers.any { token ->
                    part.nameZh.contains(token) || part.partId.contains(token, ignoreCase = true)
                }
            }
            if (matchedParts.isNotEmpty()) {
                val preferred = if (wantsFlesh) {
                    matchedParts.firstOrNull {
                        it.protectedByPartIds.isNotEmpty() || it.partId.contains(
                            "flesh",
                        )
                    }
                } else {
                    matchedParts.firstOrNull { it.protectedByPartIds.isEmpty() }
                }
                return (preferred ?: matchedParts.first()).partId
            }
        }
        return null
    }

    fun findItem(entryId: String): WikiIndexItem? = itemsById[entryId]

    fun allItems(): List<WikiIndexItem> = itemsList

    fun formatDirectionsArrows(directions: List<WikiDirection>): String =
        directions.joinToString(" ") { dir ->
            when (dir) {
                WikiDirection.UP -> "↑"
                WikiDirection.RIGHT -> "→"
                WikiDirection.DOWN -> "↓"
                WikiDirection.LEFT -> "←"
            }
        }

    fun formatDirectionsChinese(directions: List<WikiDirection>): String =
        directions.joinToString("、") { dir ->
            when (dir) {
                WikiDirection.UP -> "上"
                WikiDirection.RIGHT -> "右"
                WikiDirection.DOWN -> "下"
                WikiDirection.LEFT -> "左"
            }
        }

    private fun containsCjk(text: String): Boolean =
        text.any { ch -> ch.code in 0x4E00..0x9FFF }

    private fun isAsciiAlphanumeric(text: String): Boolean =
        text.all { isAsciiChar(it) }

    private fun isAsciiChar(ch: Char): Boolean =
        ch in 'a'..'z' || ch in '0'..'9'

    companion object {
        private const val MIN_FUZZY_SCORE = 50
        private const val MAX_FUZZY_RESULTS = 6
        private val ARROW_RUN_REGEX = Regex("""[↑→↓←上下左右]{3,}""")

        private val PRONOUN_HINTS = listOf(
            "它",
            "这把",
            "这个",
            "该",
            "上面",
            "当前",
            "这门",
            "这只",
        )

        private val COMPARE_HINTS = listOf(
            "差多少",
            "对比",
            "比较",
            "区别",
            "哪个高",
            "哪个好",
            "哪个强",
            "差距",
            "两把",
            "两个",
            "vs",
        )

        private val RECOMMEND_HINTS = listOf(
            "用什么打",
            "拿什么打",
            "推荐",
            "什么武器",
            "怎么打",
            "用啥打",
            "克制",
            "破甲用什么",
            "用什么武器",
        )

        private val MATCHUP_HINTS = listOf(
            "能打穿",
            "打得动",
            "几枪",
            "几发",
            "能破甲",
            "能秒",
            "打它",
            "怎么样打",
        )

        private val DIRECTION_HINTS = listOf(
            "怎么按",
            "指令",
            "方向",
            "按键",
            "呼叫码",
            "手搓",
            "怎么搓",
            "怎么叫",
        )

        private val ATTRIBUTE_HINTS = listOf(
            "冷却",
            "呼叫时间",
            "次数",
            "解锁",
            "弹匣",
            "弹夹",
            "射速",
            "伤害",
            "穿甲",
            "护甲",
            "耐久",
            "血量",
            "多少",
            "几秒",
            "属性",
            "几发",
            "难度",
            "刷新",
            "生成",
            "哪出",
            "哪有",
            "巡逻",
            "虫穴",
            "入侵",
            "星球",
            "增援",
            "呼叫",
            "钻地",
            "行为",
            "习性",
            "机制",
            "特征",
            "火",
            "燃烧",
            "电击",
            "酸",
            "毒气",
            "毒瘴",
            "等离子",
            "元素",
            "抗性",
            "弱火",
            "倍率",
            "眩晕",
            "异常",
            "状态",
            "辐射",
            "致盲",
            "阴霾",
            "攻击",
            "抓挠",
            "撕咬",
            "拆毁",
            "踉跄",
            "击退",
            "战术",
            "应对",
            "策略",
            "技巧",
            "建议",
            "历史",
            "更新",
            "补丁",
            "改动",
            "削弱",
            "加强",
            "修复",
            "获取",
            "债券",
            "价格",
            "换弹",
            "装填",
            "人机",
            "后坐力",
            "晃动",
            "备弹",
            "散热",
            "过热",
            "蓄力",
            "消音",
            "噪音",
            "引信",
            "配件",
            "改装",
            "瞄具",
        )

        private val TIMING_ATTRIBUTE_HINTS = listOf(
            "冷却",
            "呼叫时间",
            "使用次数",
            "几次",
            "几秒",
            "多久",
            "解锁",
        )

        private val CATALOG_LIST_HINTS = listOf(
            "有哪些",
            "有什么",
            "收录了哪些",
            "列表",
            "全部",
            "都有啥",
        )

        private val STOP_PHRASES_SORTED = listOf(
            "是什么武器",
            "是什么东西",
            "是干嘛用的",
            "干嘛用的",
            "收录了哪些",
            "用什么打",
            "拿什么打",
            "呼叫时间",
            "使用次数",
            "解锁条件",
            "最低难度",
            "元素倍率",
            "异常状态",
            "战术建议",
            "更新历史",
            "呼叫增援",
            "增援能力",
            "行为特征",
            "会增援",
            "怎么按",
            "怎么搓",
            "怎么叫",
            "怎么打",
            "怎么用",
            "怎么样",
            "是什么",
            "是多少",
            "有哪些",
            "有什么",
            "差多少",
            "的按键",
            "的指令",
            "的穿甲",
            "的伤害",
            "的弹匣",
            "的冷却",
            "请问",
            "一下",
            "帮我查",
            "告诉我",
            "呼叫码",
            "按键",
            "指令",
            "方向",
            "穿甲",
            "伤害",
            "弹匣",
            "弹夹",
            "射速",
            "冷却",
            "护甲",
            "耐久",
            "血量",
            "属性",
            "多少",
            "几秒",
            "几发",
            "介绍",
            "简介",
        ).sortedByDescending { it.length }

        private val PUNCTUATION_AND_SINGLE_PARTICLES = listOf(
            "？",
            "?",
            "！",
            "!",
            "。",
            "，",
            ",",
            "、",
            "：",
            ":",
            "的",
            "吗",
            "呢",
            "啊",
            "吧",
            "呀",
            "了",
            "是",
        )

        private val BROKEN_HINTS = listOf("破甲后", "打掉外甲", "剥离后", "暴露后")
        private val INTACT_HINTS = listOf("破甲前", "完好")
        private val STRIP_GOAL_HINTS = listOf("破甲", "剥离", "打掉外甲", "扒甲")
        private val EXPOSED_GOAL_HINTS = listOf("暴露", "血肉", "白肉")
        private val DISABLE_GOAL_HINTS = listOf("限制", "断肢", "打掉武器")
        private val KILL_GOAL_HINTS = listOf("击杀", "秒杀", "带走", "打死")

        private val PART_SYNONYM_RULES: List<Pair<List<String>, List<String>>> = listOf(
            listOf("前腿", "腿部", "腿") to listOf("腿", "leg"),
            listOf("头部", "头甲", "头") to listOf("头", "head"),
            listOf("臀部", "屁股", "腹部", "尾巴") to listOf("臀", "腹", "abdomen"),
            listOf("散热", "后背", "背部") to listOf("散热", "背", "vent"),
            listOf("目镜", "眼睛", "观察窗") to listOf("目镜", "眼", "visor"),
            listOf("躯干", "胸甲", "身体") to listOf("躯干", "torso"),
            listOf("手臂", "武器臂", "手") to listOf("臂", "arm"),
            listOf("内部", "血肉") to listOf("血肉", "flesh"),
        )
    }
}
