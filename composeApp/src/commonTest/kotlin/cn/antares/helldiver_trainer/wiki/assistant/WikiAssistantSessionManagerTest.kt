package cn.antares.helldiver_trainer.wiki.assistant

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
import cn.antares.helldiver_trainer.ai.ChatRole
import cn.antares.helldiver_trainer.ai.LlamatikLLMClient
import cn.antares.helldiver_trainer.ai.LlamatikLLMProvider
import cn.antares.helldiver_trainer.ai.LlamatikModels
import cn.antares.helldiver_trainer.ai.LocalModelManager
import cn.antares.helldiver_trainer.ai.LocalModelSpec
import cn.antares.helldiver_trainer.ai.ModelDownloadEvent
import cn.antares.helldiver_trainer.ai.ModelDownloadResult
import cn.antares.helldiver_trainer.ai.ModelDownloader
import cn.antares.helldiver_trainer.ai.ModelLoadStatus
import cn.antares.helldiver_trainer.ai.WikiAssistantSessionManager
import cn.antares.helldiver_trainer.bridge.ModelFileAccessState
import cn.antares.helldiver_trainer.bridge.ModelPartFileWriter
import cn.antares.helldiver_trainer.bridge.ModelStoragePlatform
import cn.antares.helldiver_trainer.bridge.StoredModelFileInfo
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantCard
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantEngine
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerificationStatus
import cn.antares.helldiver_trainer.data.wiki.model.AttackOption
import cn.antares.helldiver_trainer.data.wiki.model.EnemyAnatomyBundle
import cn.antares.helldiver_trainer.data.wiki.model.EnemyDefaultsPack
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartRef
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartState
import cn.antares.helldiver_trainer.data.wiki.model.MatchupEvaluateRequest
import cn.antares.helldiver_trainer.data.wiki.model.MatchupEvaluation
import cn.antares.helldiver_trainer.data.wiki.model.NormalizedTextPair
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class WikiAssistantSessionManagerTest {

    private class SessionFakeRepository : WikiRepository {
        private val indexItems = listOf(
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
                normalizedAliases = listOf(NormalizedTextPair("穿甲解放者", "穿甲解放者")),
            ),
        )

        private val details = mapOf(
            "hd2.stratagem.eagle_airstrike" to WikiEntryDetail(
                entryId = "hd2.stratagem.eagle_airstrike",
                kind = WikiKind.STRATAGEM,
                nameZh = "“飞鹰”空袭",
                sourceId = "src",
                verifiedPatch = "01.001.200",
                stratagem = StratagemDetail(
                    category = StratagemCategory.EAGLE,
                    directions = listOf(
                        WikiDirection.UP,
                        WikiDirection.RIGHT,
                        WikiDirection.DOWN,
                        WikiDirection.RIGHT,
                    ),
                    cooldownSeconds = WikiFact(WikiFactStatus.KNOWN, 120.0, "s"),
                    callInSeconds = WikiFact(WikiFactStatus.KNOWN, 3.0, "s"),
                    uses = WikiFact(WikiFactStatus.KNOWN, 3, "次"),
                ),
            ),
            "hd2.weapon.liberator" to WikiEntryDetail(
                entryId = "hd2.weapon.liberator",
                kind = WikiKind.WEAPON,
                nameZh = "AR-23 解放者",
                nameEn = "AR-23 Liberator",
                summary = "超级地球标准制式突击步枪。",
                sourceId = "src",
                verifiedPatch = "01.001.200",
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
                                    nameZh = "标准弹药",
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
                verifiedPatch = "01.001.200",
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
                                    nameZh = "穿甲弹药",
                                    damage = WikiFact(WikiFactStatus.KNOWN, 65),
                                    armorPenetration = WikiFact(WikiFactStatus.KNOWN, 3),
                                ),
                            ),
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
            WikiResult.Missing("enemy_defaults")

        override suspend fun readPortraitImageBytes(assetKey: String): WikiResult<ByteArray> =
            WikiResult.Missing(assetKey)

        override suspend fun readEnemyWeaponImageBytes(assetKey: String): WikiResult<ByteArray> =
            WikiResult.Missing(assetKey)

        override suspend fun evaluateMatchup(request: MatchupEvaluateRequest): WikiResult<MatchupEvaluation> =
            WikiResult.Missing(request.partRef.enemyId)

        override suspend fun recommendForPart(
            partRef: EnemyPartRef,
            state: EnemyPartState,
            goal: RecommendationGoal,
            patch: String?,
        ): WikiResult<PartRecommendationResult> = WikiResult.Missing(partRef.enemyId)

        override suspend fun listAvailableAttacks(): WikiResult<List<AttackOption>> =
            WikiResult.Success(emptyList())
    }

    private class FakeLLMClient(
        private val streamHandler: (Prompt) -> Flow<StreamFrame>,
    ) : LLMClient() {

        var callCount: Int = 0
            private set
        val recordedPrompts: MutableList<Prompt> = mutableListOf()

        override fun llmProvider(): LLMProvider = LlamatikLLMProvider

        override suspend fun models(): List<LLModel> = listOf(LlamatikModels.MiniCPM5_2B)

        override suspend fun execute(
            prompt: Prompt,
            model: LLModel,
            tools: List<ToolDescriptor>,
        ): Message.Assistant {
            val sb = StringBuilder()
            executeStreaming(prompt, model, tools).collect { frame ->
                when (frame) {
                    is StreamFrame.TextDelta -> sb.append(frame.text)
                    is StreamFrame.ReasoningDelta -> frame.text?.let(sb::append)
                    else -> Unit
                }
            }
            return Message.Assistant(
                content = sb.toString(),
                metaInfo = ResponseMetaInfo.Empty,
                finishReason = "stop",
            )
        }

        override fun executeStreaming(
            prompt: Prompt,
            model: LLModel,
            tools: List<ToolDescriptor>,
        ): Flow<StreamFrame> {
            callCount++
            recordedPrompts += prompt
            return streamHandler(prompt)
        }

        override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult =
            ModerationResult(isHarmful = false, categories = emptyMap())

        override fun close() = Unit
    }

    private class SessionFakeModelStorage(
        private val accessChecker: (String) -> ModelFileAccessState,
    ) : ModelStoragePlatform {
        override fun resolveModelDirPath(): String = "/downloads"

        override fun resolveModelFilePath(fileName: String): String = "/downloads/$fileName"

        override fun resolvePartFilePath(fileName: String): String = "/downloads/$fileName.part"

        override fun checkModelFileAccess(path: String): ModelFileAccessState = accessChecker(path)

        override fun getFileSizeBytes(path: String): Long? =
            (accessChecker(path) as? ModelFileAccessState.Ready)?.sizeBytes

        override fun getUsableSpaceBytes(): Long = 10L * 1024L * 1024L * 1024L

        override fun listModelDirFiles(): List<StoredModelFileInfo> = emptyList()

        override fun openPartFileWriter(path: String, append: Boolean): ModelPartFileWriter =
            object : ModelPartFileWriter {
                override fun write(buffer: ByteArray, offset: Int, length: Int) = Unit
                override fun flush() = Unit
                override fun close() = Unit
            }

        override fun deleteFile(path: String): Boolean = false

        override fun renameAtomically(fromPath: String, toPath: String): Boolean = false

        override fun computeSha256(path: String): String = ""

        override fun isMeteredNetwork(): Boolean = false
    }

    private class NoOpModelDownloader : ModelDownloader {
        override suspend fun download(
            spec: LocalModelSpec,
            onEvent: (ModelDownloadEvent) -> Unit,
        ): ModelDownloadResult = ModelDownloadResult.Failed("not used in session manager tests")
    }

    private fun createSessionManager(
        dispatcher: CoroutineDispatcher,
        sessionScope: CoroutineScope,
        modelScope: CoroutineScope,
        accessChecker: (String) -> ModelFileAccessState = {
            ModelFileAccessState.Ready(it, 1024L * 1024L * 512L)
        },
        modelLoader: suspend (String) -> Boolean = { true },
        initialModelLoaded: Boolean = false,
        fakeLlm: FakeLLMClient,
        onCancelNative: () -> Unit = {},
    ): Pair<LocalModelManager, WikiAssistantSessionManager> {
        val llamatikClient = LlamatikLLMClient()
        val localModelManager = LocalModelManager(
            llamatikClient = llamatikClient,
            storage = SessionFakeModelStorage(accessChecker),
            downloader = NoOpModelDownloader(),
            ioDispatcher = dispatcher,
            modelLoader = { path, _ -> modelLoader(path) },
            modelUnloader = {},
            initialModelLoaded = initialModelLoaded,
            scope = modelScope,
        )
        val repo = SessionFakeRepository()
        val sessionManager = WikiAssistantSessionManager(
            llamatikClient = llamatikClient,
            localModelManager = localModelManager,
            promptExecutor = MultiLLMPromptExecutor(fakeLlm),
            wikiRepository = repo,
            assistantEngine = WikiAssistantEngine(repo),
            ioDispatcher = dispatcher,
            onCancelNativeGeneration = onCancelNative,
            streamFlushIntervalMs = 0L,
            scope = sessionScope,
        )
        return localModelManager to sessionManager
    }

    @Test
    fun `submitSearchOverview stays silent when model is not downloaded`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fakeLlm = FakeLLMClient {
            flow { emit(StreamFrame.End(finishReason = "stop", metaInfo = ResponseMetaInfo.Empty)) }
        }
        val (_, sessionManager) = createSessionManager(
            dispatcher = dispatcher,
            sessionScope = CoroutineScope(SupervisorJob() + dispatcher),
            modelScope = TestScope(dispatcher),
            accessChecker = { ModelFileAccessState.NotFound(it) },
            initialModelLoaded = false,
            fakeLlm = fakeLlm,
        )

        sessionManager.submitSearchOverview("飞鹰空袭怎么按")
        dispatcher.scheduler.advanceUntilIdle()

        val state = sessionManager.state.value
        assertFalse(state.showSearchOverview)
        assertFalse(state.showMountModelPrompt)
        assertTrue(state.messages.isEmpty())
        assertEquals(0, fakeLlm.callCount)
    }

    @Test
    fun `submitSearchOverview shows mount prompt when model is downloaded but idle`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fakeLlm = FakeLLMClient {
            flow { emit(StreamFrame.End(finishReason = "stop", metaInfo = ResponseMetaInfo.Empty)) }
        }
        val (_, sessionManager) = createSessionManager(
            dispatcher = dispatcher,
            sessionScope = CoroutineScope(SupervisorJob() + dispatcher),
            modelScope = TestScope(dispatcher),
            accessChecker = { ModelFileAccessState.Ready(it, 1024L * 1024L * 512L) },
            initialModelLoaded = false,
            fakeLlm = fakeLlm,
        )

        sessionManager.submitSearchOverview("飞鹰空袭怎么按")
        dispatcher.scheduler.advanceUntilIdle()

        val afterSubmit = sessionManager.state.value
        assertTrue(afterSubmit.showMountModelPrompt)
        assertFalse(afterSubmit.showSearchOverview)
        assertTrue(afterSubmit.messages.isEmpty())
        assertEquals(0, fakeLlm.callCount)

        sessionManager.dismissMountModelPrompt()
        assertFalse(sessionManager.state.value.showMountModelPrompt)
    }

    @Test
    fun `submitSearchOverview during LOADING shows cards immediately and auto-resumes when LOADED`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val loaderGate = CompletableDeferred<Boolean>()
            val fakeLlm = FakeLLMClient {
                flow {
                    emit(
                        StreamFrame.TextDelta(
                            """{"answer":"飞鹰空袭呼叫指令为 ↑ → ↓ →。","evidenceRefs":["E1"],"found":true}""",
                        ),
                    )
                    emit(StreamFrame.End(finishReason = "stop", metaInfo = ResponseMetaInfo.Empty))
                }
            }
            val (localModelManager, sessionManager) = createSessionManager(
                dispatcher = dispatcher,
                sessionScope = CoroutineScope(SupervisorJob() + dispatcher),
                modelScope = TestScope(dispatcher),
                modelLoader = { loaderGate.await() },
                initialModelLoaded = false,
                fakeLlm = fakeLlm,
            )

            localModelManager.loadModel()
            assertEquals(ModelLoadStatus.LOADING, localModelManager.state.value.status)

            sessionManager.submitSearchOverview("飞鹰空袭怎么按")
            dispatcher.scheduler.advanceUntilIdle()

            val waitingState = sessionManager.state.value
            assertTrue(waitingState.showSearchOverview)
            assertFalse(waitingState.isGenerating)
            assertEquals(0, fakeLlm.callCount)
            val waitingMsg = assertNotNull(waitingState.latestAssistantMessage)
            assertTrue(waitingMsg.waitingForModelMount)
            assertTrue(waitingMsg.evidences.isNotEmpty())
            assertIs<WikiAssistantCard.StratagemDirectionCard>(waitingMsg.cards.single())

            loaderGate.complete(true)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(ModelLoadStatus.LOADED, localModelManager.state.value.status)
            assertEquals(1, fakeLlm.callCount)
            val completedState = sessionManager.state.value
            assertFalse(completedState.isGenerating)
            val completedMsg = assertNotNull(completedState.latestAssistantMessage)
            assertFalse(completedMsg.waitingForModelMount)
            assertEquals(WikiReplyVerificationStatus.VERIFIED, completedMsg.verificationStatus)
            assertEquals("飞鹰空袭呼叫指令为 ↑ → ↓ →。", completedMsg.verifiedAnswer)
        }

    @Test
    fun `submitSearchOverview during LOADING clears waiting state when model mount fails`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val loaderGate = CompletableDeferred<Boolean>()
            val fakeLlm = FakeLLMClient {
                flow {
                    emit(
                        StreamFrame.End(
                            finishReason = "stop",
                            metaInfo = ResponseMetaInfo.Empty,
                        ),
                    )
                }
            }
            val (localModelManager, sessionManager) = createSessionManager(
                dispatcher = dispatcher,
                sessionScope = CoroutineScope(SupervisorJob() + dispatcher),
                modelScope = TestScope(dispatcher),
                modelLoader = { loaderGate.await() },
                initialModelLoaded = false,
                fakeLlm = fakeLlm,
            )

            localModelManager.loadModel()
            sessionManager.submitSearchOverview("飞鹰空袭怎么按")
            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(assertNotNull(sessionManager.state.value.latestAssistantMessage).waitingForModelMount)

            loaderGate.complete(false)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(ModelLoadStatus.ERROR, localModelManager.state.value.status)
            assertEquals(0, fakeLlm.callCount)
            val failedMsg = assertNotNull(sessionManager.state.value.latestAssistantMessage)
            assertFalse(failedMsg.waitingForModelMount)
            assertEquals(
                "本地模型尚未挂载完成，请前往设置页检查模型状态",
                failedMsg.verificationNote,
            )
        }

    @Test
    fun `submitSearchOverview streams and verifies then sendFollowUp inherits context and history`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val fakeLlm = FakeLLMClient { prompt ->
                val questionLine = prompt.messages
                    .lastOrNull { it.role == Message.Role.User }
                    ?.textContent()
                    ?.substringAfterLast('\n')
                    .orEmpty()
                val json = if (questionLine.contains("冷却")) {
                    """{"answer":"“飞鹰”空袭冷却时间为 120 秒。","evidenceRefs":["E1"],"found":true}"""
                } else {
                    """{"answer":"“飞鹰”空袭呼叫指令为 ↑ → ↓ →。","evidenceRefs":["E1"],"found":true}"""
                }
                flow {
                    emit(StreamFrame.TextDelta(json.substring(0, json.length / 2)))
                    emit(StreamFrame.TextDelta(json.substring(json.length / 2)))
                    emit(StreamFrame.End(finishReason = "stop", metaInfo = ResponseMetaInfo.Empty))
                }
            }
            val (_, sessionManager) = createSessionManager(
                dispatcher = dispatcher,
                sessionScope = CoroutineScope(SupervisorJob() + dispatcher),
                modelScope = TestScope(dispatcher),
                initialModelLoaded = true,
                fakeLlm = fakeLlm,
            )

            sessionManager.submitSearchOverview("飞鹰空袭怎么按")
            dispatcher.scheduler.advanceUntilIdle()

            val firstState = sessionManager.state.value
            assertTrue(firstState.showSearchOverview)
            assertEquals("飞鹰空袭怎么按", firstState.overviewQuery)
            assertEquals(1L, firstState.overviewTriggerSeq)
            assertFalse(firstState.isGenerating)
            assertEquals(2, firstState.messages.size)
            val firstAssistant = assertNotNull(firstState.latestAssistantMessage)
            assertIs<WikiAssistantCard.StratagemDirectionCard>(firstAssistant.cards.single())
            assertEquals(WikiReplyVerificationStatus.VERIFIED, firstAssistant.verificationStatus)
            assertEquals(listOf("E1"), firstAssistant.validEvidenceRefs)
            assertEquals("“飞鹰”空袭呼叫指令为 ↑ → ↓ →。", firstAssistant.verifiedAnswer)

            sessionManager.sendFollowUp("它冷却几秒")
            dispatcher.scheduler.advanceUntilIdle()

            val secondState = sessionManager.state.value
            assertFalse(secondState.isGenerating)
            assertEquals(4, secondState.messages.size)
            assertEquals(ChatRole.USER, secondState.messages[2].role)
            assertEquals("它冷却几秒", secondState.messages[2].content)
            val secondAssistant = assertNotNull(secondState.latestAssistantMessage)
            assertEquals(WikiReplyVerificationStatus.VERIFIED, secondAssistant.verificationStatus)
            assertEquals("“飞鹰”空袭冷却时间为 120 秒。", secondAssistant.verifiedAnswer)
            assertEquals(2, fakeLlm.callCount)

            val followUpPromptMessages = fakeLlm.recordedPrompts[1].messages
            assertTrue(
                followUpPromptMessages.any {
                    it.role == Message.Role.User && it.textContent().contains("飞鹰空袭怎么按")
                },
            )
            assertTrue(
                followUpPromptMessages.any {
                    it.role == Message.Role.Assistant && it.textContent().contains("“飞鹰”空袭")
                },
            )
        }

    @Test
    fun `disambiguation pauses LLM and selectDisambiguationOption resumes and verifies`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val fakeLlm = FakeLLMClient {
                flow {
                    emit(
                        StreamFrame.TextDelta(
                            """{"answer":"AR-23 解放者的穿甲等级为 AP2（轻甲穿透）。","evidenceRefs":["E1"],"found":true}""",
                        ),
                    )
                    emit(StreamFrame.End(finishReason = "stop", metaInfo = ResponseMetaInfo.Empty))
                }
            }
            val (_, sessionManager) = createSessionManager(
                dispatcher = dispatcher,
                sessionScope = CoroutineScope(SupervisorJob() + dispatcher),
                modelScope = TestScope(dispatcher),
                initialModelLoaded = true,
                fakeLlm = fakeLlm,
            )

            sessionManager.submitSearchOverview("解放者的穿甲是多少")
            dispatcher.scheduler.advanceUntilIdle()

            val disambigMsg = assertNotNull(sessionManager.state.value.latestAssistantMessage)
            assertEquals(2, disambigMsg.disambiguationOptions.size)
            assertEquals(0, fakeLlm.callCount)
            assertFalse(sessionManager.state.value.isGenerating)

            val liberatorOption = disambigMsg.disambiguationOptions.first {
                it.entryId == "hd2.weapon.liberator"
            }
            sessionManager.selectDisambiguationOption(disambigMsg.id, liberatorOption)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(1, fakeLlm.callCount)
            val resolvedMsg = assertNotNull(sessionManager.state.value.latestAssistantMessage)
            assertTrue(resolvedMsg.disambiguationOptions.isEmpty())
            val card = assertIs<WikiAssistantCard.EntryAttributeCard>(resolvedMsg.cards.single())
            assertEquals("hd2.weapon.liberator", card.entryId)
            assertEquals(WikiReplyVerificationStatus.VERIFIED, resolvedMsg.verificationStatus)
            assertEquals("AR-23 解放者的穿甲等级为 AP2（轻甲穿透）。", resolvedMsg.verifiedAnswer)
        }

    @Test
    fun `out-of-scope question short-circuits LLM with NOT_FOUND_VERIFIED`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fakeLlm = FakeLLMClient {
            flow { emit(StreamFrame.End(finishReason = "stop", metaInfo = ResponseMetaInfo.Empty)) }
        }
        val (_, sessionManager) = createSessionManager(
            dispatcher = dispatcher,
            sessionScope = CoroutineScope(SupervisorJob() + dispatcher),
            modelScope = TestScope(dispatcher),
            initialModelLoaded = true,
            fakeLlm = fakeLlm,
        )

        sessionManager.submitSearchOverview("今天天气怎么样")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(0, fakeLlm.callCount)
        val assistantMsg = assertNotNull(sessionManager.state.value.latestAssistantMessage)
        assertEquals(
            WikiReplyVerificationStatus.NOT_FOUND_VERIFIED,
            assistantMsg.verificationStatus,
        )
        assertTrue(assistantMsg.cards.isEmpty())
        assertTrue(assistantMsg.evidences.isEmpty())
    }

    @Test
    fun `out-of-bounds evidence ref and runtime error safely degrade while preserving cards`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)

            val badRefLlm = FakeLLMClient {
                flow {
                    emit(
                        StreamFrame.TextDelta(
                            """{"answer":"编造回答","evidenceRefs":["E99"],"found":true}""",
                        ),
                    )
                    emit(StreamFrame.End(finishReason = "stop", metaInfo = ResponseMetaInfo.Empty))
                }
            }
            val (_, badRefManager) = createSessionManager(
                dispatcher = dispatcher,
                sessionScope = CoroutineScope(SupervisorJob() + dispatcher),
                modelScope = TestScope(dispatcher),
                initialModelLoaded = true,
                fakeLlm = badRefLlm,
            )

            badRefManager.submitSearchOverview("飞鹰空袭怎么按")
            dispatcher.scheduler.advanceUntilIdle()

            val degradedMsg = assertNotNull(badRefManager.state.value.latestAssistantMessage)
            assertEquals(
                WikiReplyVerificationStatus.DEGRADED_TO_CARDS,
                degradedMsg.verificationStatus,
            )
            assertNull(degradedMsg.verifiedAnswer)
            assertIs<WikiAssistantCard.StratagemDirectionCard>(degradedMsg.cards.single())

            val errorLlm = FakeLLMClient {
                flow {
                    throw IllegalStateException("推理运行时异常")
                }
            }
            val (_, errorManager) = createSessionManager(
                dispatcher = dispatcher,
                sessionScope = CoroutineScope(SupervisorJob() + dispatcher),
                modelScope = TestScope(dispatcher),
                initialModelLoaded = true,
                fakeLlm = errorLlm,
            )

            errorManager.submitSearchOverview("飞鹰空袭怎么按")
            dispatcher.scheduler.advanceUntilIdle()

            val fallbackMsg = assertNotNull(errorManager.state.value.latestAssistantMessage)
            assertEquals(
                WikiReplyVerificationStatus.FALLBACK_ON_ERROR,
                fallbackMsg.verificationStatus,
            )
            assertNull(fallbackMsg.verifiedAnswer)
            assertIs<WikiAssistantCard.StratagemDirectionCard>(fallbackMsg.cards.single())
            assertTrue(fallbackMsg.verificationNote.orEmpty().contains("推理运行时异常"))
        }

    @Test
    fun `dismissSearchOverview hides overview card and cancels active generation`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val streamStarted = CompletableDeferred<Unit>()
        val holdGate = CompletableDeferred<Unit>()
        var cancelNativeCount = 0

        val hangingLlm = FakeLLMClient {
            flow {
                emit(StreamFrame.TextDelta("""{"answer":"飞鹰"""))
                streamStarted.complete(Unit)
                holdGate.await()
                emit(StreamFrame.TextDelta("""空袭"}"""))
                emit(StreamFrame.End(finishReason = "stop", metaInfo = ResponseMetaInfo.Empty))
            }
        }
        val (_, sessionManager) = createSessionManager(
            dispatcher = dispatcher,
            sessionScope = CoroutineScope(SupervisorJob() + dispatcher),
            modelScope = TestScope(dispatcher),
            initialModelLoaded = true,
            fakeLlm = hangingLlm,
            onCancelNative = { cancelNativeCount++ },
        )

        sessionManager.submitSearchOverview("飞鹰空袭怎么按")
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(streamStarted.isCompleted)
        assertTrue(sessionManager.state.value.showSearchOverview)
        assertTrue(sessionManager.state.value.isGenerating)

        sessionManager.dismissSearchOverview()

        val dismissedState = sessionManager.state.value
        assertFalse(dismissedState.showSearchOverview)
        assertFalse(dismissedState.showMountModelPrompt)
        assertFalse(dismissedState.isGenerating)
        assertEquals(1, cancelNativeCount)

        holdGate.complete(Unit)
        dispatcher.scheduler.advanceUntilIdle()

        assertFalse(sessionManager.state.value.showSearchOverview)
        assertFalse(sessionManager.state.value.isGenerating)
    }
}
