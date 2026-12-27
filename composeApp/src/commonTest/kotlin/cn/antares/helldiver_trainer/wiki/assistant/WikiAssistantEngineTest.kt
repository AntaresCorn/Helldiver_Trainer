package cn.antares.helldiver_trainer.wiki.assistant

import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantCard
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantEngine
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiQuestionContext
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiQuestionIntent
import cn.antares.helldiver_trainer.data.wiki.model.AttachmentSlotMeta
import cn.antares.helldiver_trainer.data.wiki.model.AttackOption
import cn.antares.helldiver_trainer.data.wiki.model.AttackRef
import cn.antares.helldiver_trainer.data.wiki.model.ConflictStatus
import cn.antares.helldiver_trainer.data.wiki.model.CuratedRecommendationItem
import cn.antares.helldiver_trainer.data.wiki.model.DamageComponentKind
import cn.antares.helldiver_trainer.data.wiki.model.ElementalDefault
import cn.antares.helldiver_trainer.data.wiki.model.ElementalMultiplierOverride
import cn.antares.helldiver_trainer.data.wiki.model.EnemyAnatomyBundle
import cn.antares.helldiver_trainer.data.wiki.model.EnemyAttack
import cn.antares.helldiver_trainer.data.wiki.model.EnemyAttackComponent
import cn.antares.helldiver_trainer.data.wiki.model.EnemyBehavior
import cn.antares.helldiver_trainer.data.wiki.model.EnemyDamageType
import cn.antares.helldiver_trainer.data.wiki.model.EnemyDefaultsPack
import cn.antares.helldiver_trainer.data.wiki.model.EnemyDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemyElementalProfile
import cn.antares.helldiver_trainer.data.wiki.model.EnemyFaction
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartRef
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartState
import cn.antares.helldiver_trainer.data.wiki.model.EnemySizeClass
import cn.antares.helldiver_trainer.data.wiki.model.EnemySpawning
import cn.antares.helldiver_trainer.data.wiki.model.EnemySpawningRule
import cn.antares.helldiver_trainer.data.wiki.model.EnemyStatusEffectProfile
import cn.antares.helldiver_trainer.data.wiki.model.EnemyTacticalTip
import cn.antares.helldiver_trainer.data.wiki.model.MatchVerdict
import cn.antares.helldiver_trainer.data.wiki.model.MatchupEvaluateRequest
import cn.antares.helldiver_trainer.data.wiki.model.MatchupEvaluation
import cn.antares.helldiver_trainer.data.wiki.model.NormalizedTextPair
import cn.antares.helldiver_trainer.data.wiki.model.PartRecommendation
import cn.antares.helldiver_trainer.data.wiki.model.PartRecommendationResult
import cn.antares.helldiver_trainer.data.wiki.model.RecommendationGoal
import cn.antares.helldiver_trainer.data.wiki.model.RuleMatchupResult
import cn.antares.helldiver_trainer.data.wiki.model.StatusEffectBaseline
import cn.antares.helldiver_trainer.data.wiki.model.StatusEffectDefault
import cn.antares.helldiver_trainer.data.wiki.model.StatusEffectOverride
import cn.antares.helldiver_trainer.data.wiki.model.StratagemCategory
import cn.antares.helldiver_trainer.data.wiki.model.StratagemDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponAttachmentDefinition
import cn.antares.helldiver_trainer.data.wiki.model.WeaponAttachmentMount
import cn.antares.helldiver_trainer.data.wiki.model.WeaponAttachmentsPack
import cn.antares.helldiver_trainer.data.wiki.model.WeaponAttackDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponClass
import cn.antares.helldiver_trainer.data.wiki.model.WeaponConfigDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponDamageComponentDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponProcurement
import cn.antares.helldiver_trainer.data.wiki.model.WeaponProfileDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponSlot
import cn.antares.helldiver_trainer.data.wiki.model.WikiChangeLogItem
import cn.antares.helldiver_trainer.data.wiki.model.WikiChangeType
import cn.antares.helldiver_trainer.data.wiki.model.WikiDirection
import cn.antares.helldiver_trainer.data.wiki.model.WikiEntryBundle
import cn.antares.helldiver_trainer.data.wiki.model.WikiEntryDetail
import cn.antares.helldiver_trainer.data.wiki.model.WikiFact
import cn.antares.helldiver_trainer.data.wiki.model.WikiFactStatus
import cn.antares.helldiver_trainer.data.wiki.model.WikiIndexItem
import cn.antares.helldiver_trainer.data.wiki.model.WikiKind
import cn.antares.helldiver_trainer.data.wiki.model.WikiMatchReason
import cn.antares.helldiver_trainer.data.wiki.model.WikiRelatedItem
import cn.antares.helldiver_trainer.data.wiki.model.WikiResult
import cn.antares.helldiver_trainer.data.wiki.model.WikiSearchHit
import cn.antares.helldiver_trainer.data.wiki.model.WikiSearchRequest
import cn.antares.helldiver_trainer.data.wiki.repository.WikiRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WikiAssistantEngineTest {

    private class EngineFakeRepository : WikiRepository {
        private val indexItems = listOf(
            WikiIndexItem(
                entryId = "hd2.stratagem.eagle_500kg_bomb",
                kind = WikiKind.STRATAGEM,
                nameZh = "“飞鹰”500KG炸弹",
                summary = "投下高当量 500KG 航弹，对重甲目标与虫巢/制造厂造成毁灭性打击。",
                stratagemCategory = StratagemCategory.EAGLE,
                directions = listOf(
                    WikiDirection.UP,
                    WikiDirection.RIGHT,
                    WikiDirection.DOWN,
                    WikiDirection.DOWN,
                    WikiDirection.DOWN,
                ),
                normalizedNameZh = "飞鹰500kg炸弹",
                normalizedNameZhCompact = "飞鹰500kg炸弹",
                normalizedAliases = listOf(NormalizedTextPair("500kg", "500kg")),
            ),
            WikiIndexItem(
                entryId = "hd2.stratagem.eagle_airstrike",
                kind = WikiKind.STRATAGEM,
                nameZh = "“飞鹰”空袭",
                stratagemCategory = StratagemCategory.EAGLE,
                directions = listOf(
                    WikiDirection.UP,
                    WikiDirection.RIGHT,
                    WikiDirection.DOWN,
                    WikiDirection.RIGHT,
                ),
                normalizedNameZh = "飞鹰空袭",
                normalizedNameZhCompact = "飞鹰空袭",
                normalizedAliases = listOf(NormalizedTextPair("飞鹰空袭", "飞鹰空袭")),
            ),
            WikiIndexItem(
                entryId = "hd2.stratagem.autocannon",
                kind = WikiKind.STRATAGEM,
                nameZh = "机炮",
                stratagemCategory = StratagemCategory.SUPPORT_WEAPON,
                directions = listOf(
                    WikiDirection.DOWN,
                    WikiDirection.LEFT,
                    WikiDirection.DOWN,
                    WikiDirection.UP,
                    WikiDirection.UP,
                    WikiDirection.RIGHT,
                ),
                normalizedNameZh = "机炮",
                normalizedNameZhCompact = "机炮",
                normalizedAliases = listOf(NormalizedTextPair("机炮", "机炮")),
            ),
            WikiIndexItem(
                entryId = "hd2.weapon.liberator",
                kind = WikiKind.WEAPON,
                nameZh = "AR-23 解放者",
                weaponSlot = WeaponSlot.PRIMARY,
                weaponClass = WeaponClass.ASSAULT_RIFLE,
                normalizedNameZh = "ar23 解放者",
                normalizedNameZhCompact = "ar23解放者",
                normalizedAliases = listOf(NormalizedTextPair("解放者", "解放者")),
            ),
            WikiIndexItem(
                entryId = "hd2.weapon.liberator_penetrator",
                kind = WikiKind.WEAPON,
                nameZh = "AR-23P 穿甲解放者",
                weaponSlot = WeaponSlot.PRIMARY,
                weaponClass = WeaponClass.ASSAULT_RIFLE,
                normalizedNameZh = "ar23p 穿甲解放者",
                normalizedNameZhCompact = "ar23p穿甲解放者",
                normalizedAliases = listOf(NormalizedTextPair("穿甲解放者", "穿甲解放者")),
            ),
            WikiIndexItem(
                entryId = "hd2.enemy.charger",
                kind = WikiKind.ENEMY,
                nameZh = "强袭虫",
                enemyFaction = EnemyFaction.TERMINID,
                enemySizeClass = EnemySizeClass.HEAVY,
                normalizedNameZh = "强袭虫",
                normalizedNameZhCompact = "强袭虫",
            ),
            WikiIndexItem(
                entryId = "hd2.enemy.charger_behemoth",
                kind = WikiKind.ENEMY,
                nameZh = "巨兽强袭虫",
                enemyFaction = EnemyFaction.TERMINID,
                enemySizeClass = EnemySizeClass.HEAVY,
                normalizedNameZh = "巨兽强袭虫",
                normalizedNameZhCompact = "巨兽强袭虫",
            ),
        )

        private val details = mapOf(
            "hd2.stratagem.eagle_500kg_bomb" to WikiEntryDetail(
                entryId = "hd2.stratagem.eagle_500kg_bomb",
                kind = WikiKind.STRATAGEM,
                nameZh = "“飞鹰”500KG炸弹",
                nameEn = "Eagle 500kg Bomb",
                summary = "投下高当量 500KG 航弹，对重甲目标与虫巢/制造厂造成毁灭性打击。",
                sourceId = "src",
                stratagem = StratagemDetail(
                    category = StratagemCategory.EAGLE,
                    directions = listOf(
                        WikiDirection.UP,
                        WikiDirection.RIGHT,
                        WikiDirection.DOWN,
                        WikiDirection.DOWN,
                        WikiDirection.DOWN,
                    ),
                    cooldownSeconds = WikiFact.unknown(),
                    callInSeconds = WikiFact.unknown(),
                ),
            ),
            "hd2.stratagem.eagle_airstrike" to WikiEntryDetail(
                entryId = "hd2.stratagem.eagle_airstrike",
                kind = WikiKind.STRATAGEM,
                nameZh = "“飞鹰”空袭",
                sourceId = "src",
                stratagem = StratagemDetail(
                    category = StratagemCategory.EAGLE,
                    directions = listOf(
                        WikiDirection.UP,
                        WikiDirection.RIGHT,
                        WikiDirection.DOWN,
                        WikiDirection.RIGHT,
                    ),
                    cooldownSeconds = WikiFact.unknown(),
                    callInSeconds = WikiFact.unknown(),
                ),
            ),
            "hd2.stratagem.autocannon" to WikiEntryDetail(
                entryId = "hd2.stratagem.autocannon",
                kind = WikiKind.STRATAGEM,
                nameZh = "机炮",
                sourceId = "src",
                verifiedPatch = "01.001.200",
                stratagem = StratagemDetail(
                    category = StratagemCategory.SUPPORT_WEAPON,
                    directions = listOf(
                        WikiDirection.DOWN,
                        WikiDirection.LEFT,
                        WikiDirection.DOWN,
                        WikiDirection.UP,
                        WikiDirection.UP,
                        WikiDirection.RIGHT,
                    ),
                    weaponProfile = WeaponProfileDetail(
                        configurations = listOf(
                            WeaponConfigDetail(
                                configId = "aphet_mode",
                                labelZh = "穿甲高爆曳光弹（APHET）",
                                magazineCapacity = WikiFact(WikiFactStatus.KNOWN, 10, "rounds"),
                                fireRateRpm = WikiFact(WikiFactStatus.KNOWN, 190, "rpm"),
                                attacks = listOf(
                                    WeaponAttackDetail(
                                        attackId = "aphet_round",
                                        nameZh = "20mm 穿甲高爆弹",
                                        damage = WikiFact(WikiFactStatus.KNOWN, 325),
                                        armorPenetration = WikiFact(WikiFactStatus.KNOWN, 4),
                                        components = listOf(
                                            WeaponDamageComponentDetail(
                                                componentId = "projectile",
                                                labelZh = "弹头直击",
                                                componentKind = DamageComponentKind.DIRECT,
                                                normalDamage = WikiFact(WikiFactStatus.KNOWN, 325),
                                                durableDamage = WikiFact(WikiFactStatus.KNOWN, 260),
                                                armorPenetration = WikiFact(
                                                    WikiFactStatus.KNOWN,
                                                    4,
                                                ),
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            "hd2.weapon.liberator" to WikiEntryDetail(
                entryId = "hd2.weapon.liberator",
                kind = WikiKind.WEAPON,
                nameZh = "AR-23 解放者",
                nameEn = "AR-23 Liberator",
                summary = "超级地球标准制式突击步枪，综合性能均衡，适合清理无甲或轻甲单位与破甲后弱点。",
                changeHistory = listOf(
                    WikiChangeLogItem(
                        patchVersion = "01.002.100",
                        date = "2025-02-01",
                        changeType = WikiChangeType.BUFF,
                        descriptionZh = "基础伤害由 70 提升至 90。",
                    ),
                ),
                sourceId = "src",
                verifiedPatch = "01.001.200",
                weapon = WeaponDetail(
                    slot = WeaponSlot.PRIMARY,
                    weaponClass = WeaponClass.ASSAULT_RIFLE,
                    weaponTraits = listOf("制式", "可改装"),
                    procurement = WeaponProcurement(
                        sourceZh = "免费战争债券《绝地潜兵动员》第 1 页",
                        warbondNameZh = "绝地潜兵动员",
                        warbondPage = 1,
                        costTextZh = "免费（初始装备）",
                        currencyType = "free",
                        costAmount = 0,
                    ),
                    attachments = listOf(
                        WeaponAttachmentMount(
                            slot = "optics",
                            attachmentId = "att_reflex_sight",
                            unlockLevel = 1,
                            isDefault = true,
                        ),
                        WeaponAttachmentMount(
                            slot = "magazine",
                            attachmentId = "att_drum_mag",
                            unlockLevel = 10,
                        ),
                    ),
                    configurations = listOf(
                        WeaponConfigDetail(
                            configId = "base",
                            labelZh = "基础配置（45发弹匣）",
                            magazineCapacity = WikiFact(WikiFactStatus.KNOWN, 45, "rounds"),
                            fireRateRpm = WikiFact(WikiFactStatus.KNOWN, 640, "rpm"),
                            startingReserve = WikiFact(WikiFactStatus.KNOWN, 8),
                            maxReserve = WikiFact(WikiFactStatus.KNOWN, 8),
                            reloadTimeSeconds = WikiFact(WikiFactStatus.KNOWN, 2.4, "seconds"),
                            tacticalReloadTimeSeconds = WikiFact(
                                WikiFactStatus.KNOWN,
                                1.8,
                                "seconds",
                            ),
                            ergonomics = WikiFact(WikiFactStatus.KNOWN, 60),
                            sway = WikiFact(WikiFactStatus.KNOWN, 1.0),
                            noiseLevel = "weapon_medium",
                            scopeOptionsMeters = listOf(25, 50, 100),
                            attacks = listOf(
                                WeaponAttackDetail(
                                    attackId = "std",
                                    nameZh = "标准弹药",
                                    damage = WikiFact(WikiFactStatus.KNOWN, 90),
                                    armorPenetration = WikiFact(WikiFactStatus.KNOWN, 2),
                                    components = listOf(
                                        WeaponDamageComponentDetail(
                                            componentId = "proj",
                                            labelZh = "弹头直击",
                                            componentKind = DamageComponentKind.DIRECT,
                                            normalDamage = WikiFact(WikiFactStatus.KNOWN, 90),
                                            durableDamage = WikiFact(WikiFactStatus.KNOWN, 20),
                                            armorPenetration = WikiFact(WikiFactStatus.KNOWN, 2),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            "hd2.weapon.liberator_penetrator" to WikiEntryDetail(
                entryId = "hd2.weapon.liberator_penetrator",
                kind = WikiKind.WEAPON,
                nameZh = "AR-23P 穿甲解放者",
                sourceId = "src",
                verifiedPatch = "01.001.200",
                weapon = WeaponDetail(
                    slot = WeaponSlot.PRIMARY,
                    weaponClass = WeaponClass.ASSAULT_RIFLE,
                    configurations = listOf(
                        WeaponConfigDetail(
                            configId = "base",
                            labelZh = "基础配置（45发弹匣）",
                            magazineCapacity = WikiFact(WikiFactStatus.KNOWN, 45, "rounds"),
                            fireRateRpm = WikiFact.unknown(),
                            attacks = listOf(
                                WeaponAttackDetail(
                                    attackId = "ap",
                                    nameZh = "穿甲弹药",
                                    damage = WikiFact(WikiFactStatus.KNOWN, 65),
                                    armorPenetration = WikiFact(WikiFactStatus.KNOWN, 3),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            "hd2.enemy.charger" to WikiEntryDetail(
                entryId = "hd2.enemy.charger",
                kind = WikiKind.ENEMY,
                nameZh = "强袭虫",
                sourceId = "src",
                verifiedPatch = "01.001.200",
                changeHistory = listOf(
                    WikiChangeLogItem(
                        patchVersion = "01.001.200",
                        date = "2024-12-01",
                        changeType = WikiChangeType.NERF,
                        descriptionZh = "头部生命值微调。",
                    ),
                ),
                enemy = EnemyDetail(
                    faction = EnemyFaction.TERMINID,
                    sizeClass = EnemySizeClass.HEAVY,
                    familyKey = "charger",
                    minDifficulty = WikiFact(WikiFactStatus.KNOWN, 3),
                    staggerThreshold = WikiFact(WikiFactStatus.KNOWN, 30),
                    pushThreshold = WikiFact(WikiFactStatus.KNOWN, 50),
                    spawning = EnemySpawning(
                        spawnTags = listOf("heavy_patrol", "bug_breach"),
                        difficultyRules = listOf(
                            EnemySpawningRule(minDifficulty = 3, textZh = "作为消灭目标刷新"),
                            EnemySpawningRule(minDifficulty = 4, textZh = "加入巡逻队与虫穴增援"),
                        ),
                    ),
                    behavior = EnemyBehavior(
                        paragraphs = listOf("会低头蓄力发起高速冲锋。"),
                        traits = listOf("重甲冲锋"),
                        canCallReinforcements = false,
                    ),
                    elementalProfile = EnemyElementalProfile(
                        useDefaultBaseline = true,
                        overrides = listOf(ElementalMultiplierOverride("fire", 1.5)),
                    ),
                    statusEffectProfile = EnemyStatusEffectProfile(
                        baselineId = "standard_heavy",
                        overrides = listOf(
                            StatusEffectOverride(
                                statusId = "stun",
                                minThreshold = 2.0,
                                maxThreshold = 4.0,
                            ),
                        ),
                    ),
                    attacks = listOf(
                        EnemyAttack(
                            attackId = "charge_ram",
                            nameZh = "强袭冲撞",
                            isPrimary = true,
                            components = listOf(
                                EnemyAttackComponent(
                                    componentId = "ram",
                                    damageType = EnemyDamageType.MELEE,
                                    standardDamage = WikiFact(WikiFactStatus.KNOWN, 350),
                                    armorPenetrationAngles = listOf(4, 4, 4, 0),
                                    staggerForce = WikiFact(WikiFactStatus.KNOWN, 40),
                                ),
                            ),
                        ),
                    ),
                    tacticalTips = listOf(
                        EnemyTacticalTip(
                            textZh = "反坦克火箭命中头部可一发击杀。",
                            subTips = listOf("侧向滑步躲避冲锋后攻击暴露臀部。"),
                        ),
                    ),
                    parts = listOf(
                        EnemyPartDetail(
                            partId = "left_front_leg_plate",
                            nameZh = "前腿外甲",
                            armor = WikiFact(WikiFactStatus.KNOWN, 4),
                        ),
                    ),
                ),
            ),
        )

        override suspend fun ensureInitialized(): WikiResult<Unit> = WikiResult.Success(Unit)

        override suspend fun search(request: WikiSearchRequest): WikiResult<List<WikiSearchHit>> =
            WikiResult.Success(indexItems.map { WikiSearchHit(it, WikiMatchReason.CATALOG) })

        override suspend fun getEntry(entryId: String): WikiResult<WikiEntryBundle> {
            val detail = details[entryId] ?: return WikiResult.Missing(entryId)
            return WikiResult.Success(WikiEntryBundle(detail = detail, sources = emptyMap()))
        }

        override suspend fun related(entryId: String): WikiResult<List<WikiRelatedItem>> =
            WikiResult.Success(emptyList())

        override suspend fun getAnatomy(enemyId: String): WikiResult<EnemyAnatomyBundle> =
            WikiResult.Missing(enemyId)

        override suspend fun readAnatomyImageBytes(assetKey: String): WikiResult<ByteArray> =
            WikiResult.Missing(assetKey)

        override suspend fun getEnemyDefaults(): WikiResult<EnemyDefaultsPack> =
            WikiResult.Success(
                EnemyDefaultsPack(
                    elementalDefaults = listOf(
                        ElementalDefault("fire", "火焰", 1.0),
                        ElementalDefault("arc", "电击", 1.0),
                        ElementalDefault("acid", "酸液", 1.0),
                    ),
                    statusBaselines = listOf(
                        StatusEffectBaseline(
                            baselineId = "standard_heavy",
                            labelZh = "重型基线",
                            entries = (1..15).map { idx ->
                                StatusEffectDefault(
                                    statusId = "status_$idx",
                                    labelZh = "无关状态$idx",
                                    minThreshold = 0.5,
                                    maxThreshold = 1.0,
                                )
                            } + listOf(
                                StatusEffectDefault("stun", "眩晕", 1.0, 2.0),
                                StatusEffectDefault("blind", "致盲", 0.0, 1.0),
                            ),
                        ),
                    ),
                ),
            )

        override suspend fun readPortraitImageBytes(assetKey: String): WikiResult<ByteArray> =
            WikiResult.Missing(assetKey)

        override suspend fun readEnemyWeaponImageBytes(assetKey: String): WikiResult<ByteArray> =
            WikiResult.Missing(assetKey)

        override suspend fun evaluateMatchup(request: MatchupEvaluateRequest): WikiResult<MatchupEvaluation> =
            WikiResult.Success(
                MatchupEvaluation(
                    partRef = request.partRef,
                    partState = request.partState,
                    attackRef = request.attackRef,
                    targetPatch = "01.001.200",
                    ruleResult = RuleMatchupResult(
                        overallVerdict = MatchVerdict.REDUCED,
                        totalPartDamagePerShot = 180.0,
                        estimatedShotsToBreak = 5,
                    ),
                    conflictStatus = ConflictStatus.NONE,
                ),
            )

        override suspend fun recommendForPart(
            partRef: EnemyPartRef,
            state: EnemyPartState,
            goal: RecommendationGoal,
            patch: String?,
        ): WikiResult<PartRecommendationResult> {
            val eatRef = AttackRef("hd2.stratagem.sw_expendable_anti_tank", "base", "at_rocket")
            return WikiResult.Success(
                PartRecommendationResult(
                    partRef = partRef,
                    partState = state,
                    goal = goal,
                    targetPatch = "01.001.200",
                    curatedRecommendations = listOf(
                        CuratedRecommendationItem(
                            recommendation = PartRecommendation(
                                recId = "rec1",
                                enemyId = partRef.enemyId,
                                partId = partRef.partId,
                                partState = state,
                                goal = goal,
                                attackRef = eatRef,
                                priorityOrder = 1,
                                reasonZh = "一发即可剥离 AV4 重甲。",
                                patchVersion = "01.001.200",
                                sourceId = "src",
                            ),
                            attackOption = AttackOption(
                                ref = eatRef,
                                ownerNameZh = "消耗性反坦克武器",
                                ownerKind = WikiKind.STRATAGEM,
                                configLabelZh = "默认",
                                attackNameZh = "反坦克火箭",
                            ),
                        ),
                    ),
                ),
            )
        }

        override suspend fun listAvailableAttacks(): WikiResult<List<AttackOption>> =
            WikiResult.Success(emptyList())

        override suspend fun getWeaponAttachments(): WikiResult<WeaponAttachmentsPack> =
            WikiResult.Success(
                WeaponAttachmentsPack(
                    slots = listOf(
                        AttachmentSlotMeta("optics", "瞄准镜", 1),
                        AttachmentSlotMeta("magazine", "弹匣", 4),
                    ),
                    attachments = listOf(
                        WeaponAttachmentDefinition(
                            attachmentId = "att_reflex_sight",
                            slot = "optics",
                            nameZh = "反射瞄准镜",
                        ),
                        WeaponAttachmentDefinition(
                            attachmentId = "att_drum_mag",
                            slot = "magazine",
                            nameZh = "加长弹鼓",
                        ),
                    ),
                ),
            )
    }

    @Test
    fun preparesEagleDirectionsCardAndOnlyInjectsUnknownWhenAsked() = runTest {
        val engine = WikiAssistantEngine(EngineFakeRepository())
        val turn = engine.prepareTurn(
            question = "飞鹰空袭怎么按",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
        )

        assertEquals(WikiQuestionIntent.DIRECTIONS, turn.intent)
        assertTrue(turn.disambiguationOptions.isEmpty())
        val card = assertIs<WikiAssistantCard.StratagemDirectionCard>(turn.cards.single())
        assertEquals(
            listOf(WikiDirection.UP, WikiDirection.RIGHT, WikiDirection.DOWN, WikiDirection.RIGHT),
            card.directions,
        )
        assertEquals("E1", turn.evidences.first().refId)
        assertTrue(turn.evidenceBlockText.contains("↑ → ↓ →"))
        assertTrue(turn.evidenceBlockText.contains("上、右、下、右"))
        // 未问冷却时不再注入无关的待核验噪声
        assertTrue(!turn.evidenceBlockText.contains("待核验（严禁猜测）"))

        val timingTurn = engine.prepareTurn(
            question = "飞鹰空袭冷却几秒",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
        )
        assertTrue(timingTurn.evidenceBlockText.contains("待核验（严禁猜测）"))
    }

    @Test
    fun solvesUserReportedCasesAndPreventsCrossTalkOnUnknownQueries() = runTest {
        val engine = WikiAssistantEngine(EngineFakeRepository())

        // 1) "500的按键是什么" 模糊命中飞鹰 500KG 炸弹
        val bombTurn = engine.prepareTurn(
            question = "500的按键是什么",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
        )
        assertEquals(WikiQuestionIntent.DIRECTIONS, bombTurn.intent)
        val bombCard = assertIs<WikiAssistantCard.StratagemDirectionCard>(bombTurn.cards.single())
        assertEquals("hd2.stratagem.eagle_500kg_bomb", bombCard.entryId)
        assertTrue(bombTurn.evidenceBlockText.contains("↑ → ↓ ↓ ↓"))

        // 2) "解放者的穿甲是多少" -> 消歧后点选 AR-23 解放者，证据含 AP2（轻甲穿透）
        val libApDisambig = engine.prepareTurn(
            question = "解放者的穿甲是多少",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
        )
        assertEquals(2, libApDisambig.disambiguationOptions.size)
        val libApTurn = engine.prepareTurn(
            question = "解放者的穿甲是多少",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
            forcedEntryId = "hd2.weapon.liberator",
        )
        assertTrue(libApTurn.evidenceBlockText.contains("AP2（轻甲穿透）"))

        // 3) "解放者是什么" -> 点选 AR-23 解放者后证据含定位与简介
        val libWhatTurn = engine.prepareTurn(
            question = "解放者是什么",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
            forcedEntryId = "hd2.weapon.liberator",
        )
        assertTrue(libWhatTurn.evidenceBlockText.contains("主武器 · 突击步枪"))
        assertTrue(libWhatTurn.evidenceBlockText.contains("超级地球标准制式突击步枪"))

        // 4) 全新域外/未收录问题绝不串台到上一轮的解放者
        val outOfScopeTurn = engine.prepareTurn(
            question = "今天天气怎么样",
            activeContext = null,
            lastResolvedEntryIds = listOf("hd2.weapon.liberator"),
        )
        assertTrue(outOfScopeTurn.evidences.isEmpty())
        assertTrue(outOfScopeTurn.cards.isEmpty())

        // 5) "有哪些飞鹰战备" 命中目录枚举
        val catalogTurn = engine.prepareTurn(
            question = "有哪些飞鹰战备",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
        )
        assertEquals(WikiQuestionIntent.CATALOG_LIST, catalogTurn.intent)
        assertEquals(2, catalogTurn.cards.size)
        assertTrue(catalogTurn.evidenceBlockText.contains("500KG"))
    }

    @Test
    fun preparesAutocannonWeaponProfileWithoutSplitWeaponEntry() = runTest {
        val engine = WikiAssistantEngine(EngineFakeRepository())
        val turn = engine.prepareTurn(
            question = "机炮的弹匣和穿甲是多少",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
        )

        assertEquals(WikiQuestionIntent.ATTRIBUTE, turn.intent)
        val attrCard = turn.cards.filterIsInstance<WikiAssistantCard.EntryAttributeCard>().single()
        assertEquals("hd2.stratagem.autocannon", attrCard.entryId)
        assertTrue(attrCard.facts.any { it.first == "弹匣容量" && it.second == "10 发" })
        assertTrue(attrCard.facts.any { it.first == "穿甲等级" && it.second == "AP4（重甲穿透）" })
    }

    @Test
    fun triggersDisambiguationForLiberatorAndResolvesComparisonSafelyWithUnknown() = runTest {
        val engine = WikiAssistantEngine(EngineFakeRepository())

        val ambiguousTurn = engine.prepareTurn(
            question = "解放者的弹匣容量是多少",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
        )
        assertEquals(2, ambiguousTurn.disambiguationOptions.size)
        assertTrue(ambiguousTurn.cards.isEmpty())

        val compareTurn = engine.prepareTurn(
            question = "两把解放者的弹匣差多少",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
        )
        assertEquals(WikiQuestionIntent.COMPARE, compareTurn.intent)
        assertTrue(compareTurn.disambiguationOptions.isEmpty())
        val cmpCard = assertIs<WikiAssistantCard.ComparisonCard>(compareTurn.cards.single())
        val magRow = cmpCard.rows.first { it.labelZh == "弹匣容量" }
        assertEquals("相同（差值 0 发）", magRow.diffDisplay)
        // 右侧射速为 unknown 时绝不将 unknown 当 0 计算差值
        val rpmRow = cmpCard.rows.first { it.labelZh == "射速" }
        assertEquals("无法直接计算（含待核验/不适用项）", rpmRow.diffDisplay)
        val dmgRow = cmpCard.rows.first { it.labelZh == "单发伤害" }
        assertEquals("左侧多 +25", dmgRow.diffDisplay)
        val durableRow = cmpCard.rows.first { it.labelZh == "耐用伤害" }
        assertEquals("无法直接计算（含待核验/不适用项）", durableRow.diffDisplay)
        val ergoRow = cmpCard.rows.first { it.labelZh == "人机" }
        assertEquals("60", ergoRow.leftValue)
        assertEquals("待核验", ergoRow.rightValue)
        assertEquals("无法直接计算（含待核验/不适用项）", ergoRow.diffDisplay)
        val maxApRow = cmpCard.rows.first { it.labelZh == "最高穿甲" }
        assertEquals("AP2", maxApRow.leftValue)
        assertEquals("AP3", maxApRow.rightValue)
    }

    @Test
    fun usesEnemyDetailContextForRecommendationAndMatchup() = runTest {
        val engine = WikiAssistantEngine(EngineFakeRepository())
        val ctx = WikiQuestionContext(
            entryId = "hd2.enemy.charger",
            entryNameZh = "强袭虫",
            entryKind = WikiKind.ENEMY,
            partId = "left_front_leg_plate",
            partNameZh = "前腿外甲",
            partState = EnemyPartState.INTACT,
            goal = RecommendationGoal.STRIP_ARMOR,
        )

        val recTurn = engine.prepareTurn(
            question = "用什么打这个部位",
            activeContext = ctx,
            lastResolvedEntryIds = emptyList(),
        )
        assertEquals(WikiQuestionIntent.RECOMMEND, recTurn.intent)
        val recCard = assertIs<WikiAssistantCard.MatchupRecommendationCard>(recTurn.cards.single())
        assertEquals("hd2.enemy.charger", recCard.enemyId)
        assertEquals("left_front_leg_plate", recCard.partId)
        assertEquals("消耗性反坦克武器", recCard.items.first().weaponNameZh)

        val matchupTurn = engine.prepareTurn(
            question = "机炮能打穿它前腿吗",
            activeContext = ctx,
            lastResolvedEntryIds = emptyList(),
        )
        assertEquals(WikiQuestionIntent.MATCHUP, matchupTurn.intent)
        val matchupCard =
            assertIs<WikiAssistantCard.MatchupRecommendationCard>(matchupTurn.cards.single())
        assertEquals("机炮", matchupCard.items.single().weaponNameZh)
        assertTrue(matchupTurn.evidenceBlockText.contains("等甲折减"))
    }

    @Test
    fun injectsEnemyV3EvidenceOnDemandAndRespectsEvidenceBudget() = runTest {
        val engine = WikiAssistantEngine(EngineFakeRepository())

        // 1) 元素倍率 + 特定异常状态（不倾倒 17 行基线全表）
        val fireTurn = engine.prepareTurn(
            question = "强袭虫的火焰倍率和眩晕阈值是多少",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
            forcedEntryId = "hd2.enemy.charger",
        )
        assertTrue(fireTurn.evidences.size <= 5)
        assertTrue(fireTurn.evidenceBlockText.length <= 1400)
        assertTrue(fireTurn.evidenceBlockText.contains("火焰 150%"))
        assertTrue(fireTurn.evidenceBlockText.contains("眩晕: 阈值 2~4"))
        assertTrue(!fireTurn.evidenceBlockText.contains("无关状态1"))
        val attrCard =
            assertIs<WikiAssistantCard.EntryAttributeCard>(fireTurn.cards.single())
        assertTrue(attrCard.facts.any { it.first == "最低难度" && it.second == "3 - 中等" })
        assertTrue(attrCard.facts.any { it.first == "增援能力" && it.second == "不可呼叫增援" })
        assertTrue(attrCard.facts.any { it.first == "主要攻击" && it.second.contains("强袭冲撞") })
        assertTrue(attrCard.facts.any { it.first == "元素倍率" && it.second == "火焰 150%" })

        // 2) 最低难度与生成规律
        val spawnTurn = engine.prepareTurn(
            question = "强袭虫最低什么难度刷新",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
            forcedEntryId = "hd2.enemy.charger",
        )
        assertTrue(spawnTurn.evidences.size <= 5)
        assertTrue(spawnTurn.evidenceBlockText.contains("3 - 中等"))
        assertTrue(spawnTurn.evidenceBlockText.contains("加入巡逻队与虫穴增援"))

        // 3) 呼叫增援与行为特征
        val behaviorTurn = engine.prepareTurn(
            question = "强袭虫会呼叫增援吗",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
            forcedEntryId = "hd2.enemy.charger",
        )
        assertTrue(behaviorTurn.evidences.size <= 5)
        assertTrue(behaviorTurn.evidenceBlockText.contains("不可呼叫增援"))
        assertTrue(behaviorTurn.evidenceBlockText.contains("重甲冲锋"))

        // 4) 敌人攻击伤害与失衡阈值
        val attackTurn = engine.prepareTurn(
            question = "强袭虫的冲撞攻击伤害是多少",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
            forcedEntryId = "hd2.enemy.charger",
        )
        assertTrue(attackTurn.evidences.size <= 5)
        assertTrue(attackTurn.evidenceBlockText.contains("强袭冲撞"))
        assertTrue(attackTurn.evidenceBlockText.contains("350"))

        // 5) 战术建议与更新历史
        val tipsTurn = engine.prepareTurn(
            question = "强袭虫有什么战术建议和更新历史",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
            forcedEntryId = "hd2.enemy.charger",
        )
        assertTrue(tipsTurn.evidences.size <= 5)
        assertTrue(tipsTurn.evidenceBlockText.contains("反坦克火箭命中头部可一发击杀"))
        assertTrue(tipsTurn.evidenceBlockText.contains("01.001.200"))
    }

    @Test
    fun injectsWeaponV4EvidenceOnDemandAndRespectsBudget() = runTest {
        val engine = WikiAssistantEngine(EngineFakeRepository())

        val procTurn = engine.prepareTurn(
            question = "AR-23 解放者怎么获取，需要哪个债券和价格",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
            forcedEntryId = "hd2.weapon.liberator",
        )
        assertTrue(procTurn.evidences.size <= 5)
        assertTrue(procTurn.evidenceBlockText.length <= 1400)
        assertTrue(procTurn.evidenceBlockText.contains("绝地潜兵动员"))
        assertTrue(procTurn.evidenceBlockText.contains("免费"))

        val configTurn = engine.prepareTurn(
            question = "AR-23 解放者的换弹时间、人机和备弹是多少",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
            forcedEntryId = "hd2.weapon.liberator",
        )
        assertTrue(configTurn.evidences.size <= 5)
        assertTrue(configTurn.evidenceBlockText.length <= 1400)
        assertTrue(configTurn.evidenceBlockText.contains("空仓换弹 2.4 秒"))
        assertTrue(configTurn.evidenceBlockText.contains("人机 60"))
        assertTrue(configTurn.evidenceBlockText.contains("起始备弹 8"))

        val attachTurn = engine.prepareTurn(
            question = "AR-23 解放者可以装哪些瞄具配件",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
            forcedEntryId = "hd2.weapon.liberator",
        )
        assertTrue(attachTurn.evidences.size <= 5)
        assertTrue(attachTurn.evidenceBlockText.contains("反射瞄准镜"))
        assertTrue(attachTurn.evidenceBlockText.contains("加长弹鼓"))

        val historyTurn = engine.prepareTurn(
            question = "AR-23 解放者最近更新补丁有什么加强",
            activeContext = null,
            lastResolvedEntryIds = emptyList(),
            forcedEntryId = "hd2.weapon.liberator",
        )
        assertTrue(historyTurn.evidences.size <= 5)
        assertTrue(historyTurn.evidenceBlockText.contains("01.002.100"))
        assertTrue(historyTurn.evidenceBlockText.contains("基础伤害由 70 提升至 90"))
    }
}
