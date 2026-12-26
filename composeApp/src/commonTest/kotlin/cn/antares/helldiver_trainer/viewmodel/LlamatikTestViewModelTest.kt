package cn.antares.helldiver_trainer.viewmodel

import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.prompt.Prompt
import ai.koog.prompt.dsl.ModerationResult
import ai.koog.prompt.executor.clients.LLMClient
import ai.koog.prompt.executor.llms.MultiLLMPromptExecutor
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.Message
import ai.koog.prompt.message.ResponseMetaInfo
import ai.koog.prompt.streaming.StreamFrame
import cn.antares.helldiver_trainer.ai.LlamatikLLMClient
import cn.antares.helldiver_trainer.ai.LlamatikLLMProvider
import cn.antares.helldiver_trainer.ai.LlamatikModels
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantCard
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantEngine
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerificationStatus
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerifier
import cn.antares.helldiver_trainer.data.wiki.model.AttackOption
import cn.antares.helldiver_trainer.data.wiki.model.AttackRef
import cn.antares.helldiver_trainer.data.wiki.model.CuratedRecommendationItem
import cn.antares.helldiver_trainer.data.wiki.model.EnemyAnatomyBundle
import cn.antares.helldiver_trainer.data.wiki.model.EnemyDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemyFaction
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartRef
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartState
import cn.antares.helldiver_trainer.data.wiki.model.EnemySizeClass
import cn.antares.helldiver_trainer.data.wiki.model.MatchupEvaluateRequest
import cn.antares.helldiver_trainer.data.wiki.model.MatchupEvaluation
import cn.antares.helldiver_trainer.data.wiki.model.NormalizedTextPair
import cn.antares.helldiver_trainer.data.wiki.model.PartRecommendation
import cn.antares.helldiver_trainer.data.wiki.model.PartRecommendationResult
import cn.antares.helldiver_trainer.data.wiki.model.RecommendationGoal
import cn.antares.helldiver_trainer.data.wiki.model.StratagemCategory
import cn.antares.helldiver_trainer.data.wiki.model.StratagemDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponAttackDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponClass
import cn.antares.helldiver_trainer.data.wiki.model.WeaponConfigDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponSlot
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LlamatikTestViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeLLMClient : LLMClient() {
        var nextChunks: List<String> = emptyList()
        var nextError: Throwable? = null
        val capturedPrompts = mutableListOf<Prompt>()

        override fun llmProvider(): LLMProvider = LlamatikLLMProvider

        override suspend fun models(): List<LLModel> = listOf(LlamatikModels.MiniCPM5_2B)

        override suspend fun execute(
            prompt: Prompt,
            model: LLModel,
            tools: List<ToolDescriptor>,
        ): Message.Assistant {
            capturedPrompts += prompt
            nextError?.let { throw it }
            return Message.Assistant(
                content = nextChunks.joinToString(""),
                metaInfo = ResponseMetaInfo.Empty,
                finishReason = "stop",
            )
        }

        override fun executeStreaming(
            prompt: Prompt,
            model: LLModel,
            tools: List<ToolDescriptor>,
        ): Flow<StreamFrame> = flow {
            capturedPrompts += prompt
            nextError?.let { throw it }
            nextChunks.forEach { chunk ->
                emit(StreamFrame.TextDelta(chunk))
            }
            emit(StreamFrame.End(finishReason = "stop", metaInfo = ResponseMetaInfo.Empty))
        }

        override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult =
            ModerationResult(isHarmful = false, categories = emptyMap())

        override fun close() = Unit
    }

    private class TestWikiRepo : WikiRepository {
        private val items = listOf(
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
        )

        private val details = mapOf(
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
                ),
            ),
            "hd2.weapon.liberator" to WikiEntryDetail(
                entryId = "hd2.weapon.liberator",
                kind = WikiKind.WEAPON,
                nameZh = "AR-23 解放者",
                sourceId = "src",
                weapon = WeaponDetail(
                    slot = WeaponSlot.PRIMARY,
                    weaponClass = WeaponClass.ASSAULT_RIFLE,
                    configurations = listOf(
                        WeaponConfigDetail(
                            configId = "base",
                            labelZh = "基础配置",
                            magazineCapacity = WikiFact(WikiFactStatus.KNOWN, 45, "rounds"),
                            fireRateRpm = WikiFact(WikiFactStatus.KNOWN, 640, "rpm"),
                            attacks = listOf(
                                WeaponAttackDetail(
                                    attackId = "std",
                                    nameZh = "标准弹",
                                    damage = WikiFact(WikiFactStatus.KNOWN, 90),
                                    armorPenetration = WikiFact(WikiFactStatus.KNOWN, 2),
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
                weapon = WeaponDetail(
                    slot = WeaponSlot.PRIMARY,
                    weaponClass = WeaponClass.ASSAULT_RIFLE,
                    configurations = listOf(
                        WeaponConfigDetail(
                            configId = "base",
                            labelZh = "基础配置",
                            magazineCapacity = WikiFact(WikiFactStatus.KNOWN, 45, "rounds"),
                            fireRateRpm = WikiFact(WikiFactStatus.KNOWN, 640, "rpm"),
                            attacks = listOf(
                                WeaponAttackDetail(
                                    attackId = "ap",
                                    nameZh = "穿甲弹",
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
                enemy = EnemyDetail(
                    faction = EnemyFaction.TERMINID,
                    sizeClass = EnemySizeClass.HEAVY,
                    familyKey = "charger",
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
            WikiResult.Success(items.map { WikiSearchHit(it, WikiMatchReason.CATALOG) })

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

        override suspend fun evaluateMatchup(request: MatchupEvaluateRequest): WikiResult<MatchupEvaluation> =
            WikiResult.Missing("unused")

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
                                reasonZh = "一发破除重甲。",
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
    }

    private fun createVm(
        fakeLlm: FakeLLMClient,
        initialModelLoaded: Boolean,
    ): LlamatikTestViewModel {
        val repo = TestWikiRepo()
        return LlamatikTestViewModel(
            llamatikClient = LlamatikLLMClient(),
            promptExecutor = MultiLLMPromptExecutor(fakeLlm),
            wikiRepository = repo,
            assistantEngine = WikiAssistantEngine(repo),
            replyVerifier = WikiReplyVerifier(),
            ioDispatcher = testDispatcher,
            initialModelLoaded = initialModelLoaded,
            onCancelNativeGeneration = {},
        )
    }

    @Test
    fun blocksSendingWhenModelNotLoadedButAllowsContextPreview() = runTest(testDispatcher) {
        val fakeLlm = FakeLLMClient()
        val vm = createVm(fakeLlm, initialModelLoaded = false)
        advanceUntilIdle()

        vm.applyIncomingContext(
            entryId = "hd2.enemy.charger",
            partId = "left_front_leg_plate",
            partState = EnemyPartState.INTACT.name,
            goal = RecommendationGoal.STRIP_ARMOR.name,
        )
        advanceUntilIdle()

        val ctx = assertNotNull(vm.uiState.value.activeContext)
        assertEquals("强袭虫", ctx.entryNameZh)
        assertEquals("前腿外甲", ctx.partNameZh)

        vm.updateInputText("用什么打这个部位")
        vm.sendMessage()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.messages.isEmpty())
        assertTrue(fakeLlm.capturedPrompts.isEmpty())

        vm.clearContext()
        assertNull(vm.uiState.value.activeContext)
    }

    @Test
    fun verifiesValidResponseAndRendersAuthoritativeStratagemCard() = runTest(testDispatcher) {
        val fakeLlm = FakeLLMClient().apply {
            nextChunks = listOf(
                """{"answer":"飞鹰空袭的呼叫指令为 ↑ → ↓ →，冷却待核验。","evidenceRefs":["E1","E2"],"found":true}""",
            )
        }
        val vm = createVm(fakeLlm, initialModelLoaded = true)
        advanceUntilIdle()

        vm.updateInputText("飞鹰空袭怎么按")
        vm.sendMessage()
        advanceUntilIdle()

        val assistant = vm.uiState.value.messages.last()
        assertEquals(WikiReplyVerificationStatus.VERIFIED, assistant.verificationStatus)
        assertEquals(listOf("E1", "E2"), assistant.validEvidenceRefs)
        val card = assertIs<WikiAssistantCard.StratagemDirectionCard>(assistant.cards.single())
        assertEquals("hd2.stratagem.eagle_airstrike", card.entryId)
    }

    @Test
    fun showsDisambiguationCapsulesAndResumesWhenOptionSelected() = runTest(testDispatcher) {
        val fakeLlm = FakeLLMClient().apply {
            nextChunks = listOf(
                """{"answer":"AR-23 解放者弹匣为 45 发。","evidenceRefs":["E1"],"found":true}""",
            )
        }
        val vm = createVm(fakeLlm, initialModelLoaded = true)
        advanceUntilIdle()

        vm.updateInputText("解放者弹匣多少")
        vm.sendMessage()
        advanceUntilIdle()

        // 消歧阶段不调用 LLM
        assertTrue(fakeLlm.capturedPrompts.isEmpty())
        val disambigMsg = vm.uiState.value.messages.last()
        assertEquals(2, disambigMsg.disambiguationOptions.size)

        vm.selectDisambiguationOption(disambigMsg.id, disambigMsg.disambiguationOptions.first())
        advanceUntilIdle()

        assertEquals(1, fakeLlm.capturedPrompts.size)
        val resolvedMsg = vm.uiState.value.messages.last()
        assertTrue(resolvedMsg.disambiguationOptions.isEmpty())
        assertEquals(WikiReplyVerificationStatus.VERIFIED, resolvedMsg.verificationStatus)
        assertIs<WikiAssistantCard.EntryAttributeCard>(resolvedMsg.cards.single())
    }

    @Test
    fun degradesSafelyOnOutOfBoundsRefsAndRuntimeErrors() = runTest(testDispatcher) {
        val fakeLlm = FakeLLMClient().apply {
            nextChunks = listOf(
                """{"answer":"乱编答案","evidenceRefs":["E9"],"found":true}""",
            )
        }
        val vm = createVm(fakeLlm, initialModelLoaded = true)
        advanceUntilIdle()

        vm.updateInputText("飞鹰空袭怎么按")
        vm.sendMessage()
        advanceUntilIdle()

        val outOfBoundsMsg = vm.uiState.value.messages.last()
        assertEquals(
            WikiReplyVerificationStatus.DEGRADED_TO_CARDS,
            outOfBoundsMsg.verificationStatus,
        )
        assertIs<WikiAssistantCard.StratagemDirectionCard>(outOfBoundsMsg.cards.single())

        // 模型运行异常时仍安全降级保留权威卡片
        fakeLlm.nextError = IllegalStateException("推理崩溃")
        vm.updateInputText("飞鹰空袭怎么按")
        vm.sendMessage()
        advanceUntilIdle()

        val errorMsg = vm.uiState.value.messages.last()
        assertEquals(WikiReplyVerificationStatus.FALLBACK_ON_ERROR, errorMsg.verificationStatus)
        assertIs<WikiAssistantCard.StratagemDirectionCard>(errorMsg.cards.single())
    }

    @Test
    fun shortCircuitsLlmOnOutOfScopeQuestionsWithoutCallingExecutor() = runTest(testDispatcher) {
        val fakeLlm = FakeLLMClient().apply {
            nextChunks = listOf("""{"answer":"不应被调用","evidenceRefs":[],"found":false}""")
        }
        val vm = createVm(fakeLlm, initialModelLoaded = true)
        advanceUntilIdle()

        vm.updateInputText("今天天气怎么样")
        vm.sendMessage()
        advanceUntilIdle()

        assertTrue(fakeLlm.capturedPrompts.isEmpty())
        val assistant = vm.uiState.value.messages.last()
        assertEquals(WikiReplyVerificationStatus.NOT_FOUND_VERIFIED, assistant.verificationStatus)
        assertTrue(assistant.verifiedAnswer?.contains("离线资料库暂未收录") == true)
    }
}
