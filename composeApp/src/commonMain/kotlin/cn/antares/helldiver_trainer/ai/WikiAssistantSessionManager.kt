package cn.antares.helldiver_trainer.ai

import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.params.LLMParams
import ai.koog.prompt.streaming.StreamFrame
import cn.antares.helldiver_trainer.data.wiki.assistant.AssistantHistoryTurn
import cn.antares.helldiver_trainer.data.wiki.assistant.DisambiguationOption
import cn.antares.helldiver_trainer.data.wiki.assistant.PreparedWikiTurn
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantCard
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantEngine
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiEvidenceItem
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiQuestionContext
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerificationStatus
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerifier
import cn.antares.helldiver_trainer.data.wiki.assistant.parseAssistantOutput
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartState
import cn.antares.helldiver_trainer.data.wiki.model.RecommendationGoal
import cn.antares.helldiver_trainer.data.wiki.model.WikiResult
import cn.antares.helldiver_trainer.data.wiki.repository.WikiRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

enum class ChatRole {
    USER,
    ASSISTANT,
}

data class ChatMessage(
    val id: Long,
    val role: ChatRole,
    val content: String,
    val verifiedAnswer: String? = null,
    val disambiguationOptions: List<DisambiguationOption> = emptyList(),
    val originalQuestion: String? = null,
    val cards: List<WikiAssistantCard> = emptyList(),
    val evidences: List<WikiEvidenceItem> = emptyList(),
    val validEvidenceRefs: List<String> = emptyList(),
    val verificationStatus: WikiReplyVerificationStatus? = null,
    val verificationNote: String? = null,
    val waitingForModelMount: Boolean = false,
)

data class WikiAssistantSessionState(
    val messages: List<ChatMessage> = emptyList(),
    val isGenerating: Boolean = false,
    val showSearchOverview: Boolean = false,
    val overviewQuery: String? = null,
    val overviewTriggerSeq: Long = 0L,
    val showMountModelPrompt: Boolean = false,
    val activeContext: WikiQuestionContext? = null,
    val isWikiReady: Boolean = false,
    val wikiInitError: String? = null,
) {
    /** 供资料库搜索结果上方 AI 概览卡片渲染的最新一条助手回复。 */
    val latestAssistantMessage: ChatMessage?
        get() = messages.lastOrNull { it.role == ChatRole.ASSISTANT }
}

private data class IncomingContextKey(
    val entryId: String?,
    val partId: String?,
    val partState: String?,
    val goal: String?,
)

private data class PendingMountTask(
    val turnSeq: Long,
    val assistantMsgId: Long,
    val question: String,
    val preparedTurn: PreparedWikiTurn,
    val trimmedHistory: List<Pair<String, String>>,
)

private const val WIKI_SYSTEM_PROMPT =
    "你是 Helldiver 2 资料库问答助手。请只依据上下文中提供的 [E1..En] 证据回答问题，并以合法 JSON 输出。" +
            "若证据已包含所需信息，请用简洁中文直接回答，将 found 设为 true，并在 evidenceRefs 填入实际引用的短编号（如 [\"E1\"]）；" +
            "若证据标明“待核验”或确实未提供对应字段，将 found 设为 false 并说明待核验，严禁编造数字或方向键。" +
            "示例：{\"answer\":\"AR-23 解放者的穿甲等级为 AP2（轻甲穿透）。\",\"evidenceRefs\":[\"E2\"],\"found\":true}"

private const val WIKI_JSON_SCHEMA = """
{
  "type": "object",
  "properties": {
    "answer": { "type": "string" },
    "evidenceRefs": {
      "type": "array",
      "items": { "type": "string" }
    },
    "found": { "type": "boolean" },
    "keywords": {
      "type": "array",
      "items": { "type": "string" }
    }
  },
  "required": ["answer", "evidenceRefs", "found"]
}
"""

private const val MOUNT_INCOMPLETE_NOTE = "本地模型尚未挂载完成，请前往设置页检查模型状态"

/**
 * 资料库 AI 问答共享会话管理器。
 * 统一承载搜索栏 AI 概览首轮触发、模型挂载等待自动续跑、独立问答页多轮追问与客户端证据验真。
 */
class WikiAssistantSessionManager(
    private val llamatikClient: LlamatikLLMClient,
    private val localModelManager: LocalModelManager,
    private val promptExecutor: PromptExecutor,
    private val wikiRepository: WikiRepository,
    private val assistantEngine: WikiAssistantEngine,
    private val replyVerifier: WikiReplyVerifier = WikiReplyVerifier(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onCancelNativeGeneration: () -> Unit = llamatikClient::cancelGeneration,
    private val streamFlushIntervalMs: Long = 40L,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
) {

    private val _state = MutableStateFlow(WikiAssistantSessionState())
    val state: StateFlow<WikiAssistantSessionState> = _state.asStateFlow()

    private var nextMessageId = 1L
    private var overviewSeq = 0L
    private val turnSeqFlow = MutableStateFlow(0L)
    private val pendingMountTask = MutableStateFlow<PendingMountTask?>(null)
    private var generationJob: Job? = null
    private var contextJob: Job? = null
    private var lastAppliedContextKey: IncomingContextKey? = null
    private var lastResolvedEntryIds: List<String> = emptyList()

    private val wikiJsonSchemaParam: LLMParams.Schema.JSON.Basic by lazy {
        LLMParams.Schema.JSON.Basic(
            name = "wiki_query_response",
            schema = Json.parseToJsonElement(WIKI_JSON_SCHEMA).jsonObject,
        )
    }

    init {
        scope.launch(ioDispatcher) {
            ensureWikiReady()
        }
        scope.launch(ioDispatcher) {
            localModelManager.state.collect { modelState ->
                handleModelStateChange(modelState.status)
            }
        }
    }

    /**
     * 挂载从 Wiki 详情页携带的条目与部位上下文（即使当前未加载本地模型也可先行解析）。
     */
    fun applyIncomingContext(
        entryId: String?,
        partId: String?,
        partState: String?,
        goal: String?,
    ) {
        if (entryId.isNullOrBlank()) return
        val key = IncomingContextKey(entryId, partId, partState, goal)
        if (lastAppliedContextKey == key) return
        lastAppliedContextKey = key

        val parsedState = partState?.let { raw ->
            EnemyPartState.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
        }
        val parsedGoal = goal?.let { raw ->
            RecommendationGoal.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
        }

        _state.update {
            it.copy(
                activeContext = WikiQuestionContext(
                    entryId = entryId,
                    entryNameZh = entryId,
                    partId = partId,
                    partNameZh = partId,
                    partState = parsedState,
                    goal = parsedGoal,
                ),
            )
        }

        contextJob?.cancel()
        contextJob = scope.launch(ioDispatcher) {
            ensureWikiReady()
            val resolved = assistantEngine.resolveContextDisplay(
                entryId = entryId,
                partId = partId,
                partState = parsedState,
                goal = parsedGoal,
            )
            if (resolved != null && lastAppliedContextKey == key) {
                _state.update { it.copy(activeContext = resolved) }
            }
        }
    }

    fun clearContext() {
        contextJob?.cancel()
        lastAppliedContextKey = null
        _state.update { it.copy(activeContext = null) }
    }

    /**
     * 由资料库搜索栏回车/提交触发：根据模型当前下载与挂载状态决定静默忽略、提示挂载、先出卡后等待或直接流式概览。
     */
    fun submitSearchOverview(question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return

        val turnSeq = turnSeqFlow.updateAndGet { it + 1L }
        pendingMountTask.value = null
        val hadActiveGeneration = _state.value.isGenerating || generationJob?.isActive == true
        generationJob?.cancel()
        if (hadActiveGeneration) {
            onCancelNativeGeneration()
        }

        generationJob = scope.launch(ioDispatcher) {
            if (turnSeqFlow.value != turnSeq) return@launch

            when (localModelManager.state.value.status) {
                ModelLoadStatus.LOADED -> {
                    val assistantMsgId = startOverviewSession(
                        question = trimmed,
                        isGenerating = true,
                    )
                    executeTurnAndMaybeStream(
                        turnSeq = turnSeq,
                        assistantMsgId = assistantMsgId,
                        question = trimmed,
                        historySnapshot = emptyList(),
                        activeCtxSnapshot = null,
                        lastIdsSnapshot = emptyList(),
                        forcedEntryId = null,
                        deferLlmUntilLoaded = false,
                    )
                }

                ModelLoadStatus.LOADING -> {
                    val assistantMsgId = startOverviewSession(
                        question = trimmed,
                        isGenerating = false,
                    )
                    executeTurnAndMaybeStream(
                        turnSeq = turnSeq,
                        assistantMsgId = assistantMsgId,
                        question = trimmed,
                        historySnapshot = emptyList(),
                        activeCtxSnapshot = null,
                        lastIdsSnapshot = emptyList(),
                        forcedEntryId = null,
                        deferLlmUntilLoaded = true,
                    )
                }

                ModelLoadStatus.IDLE,
                ModelLoadStatus.ERROR,
                ModelLoadStatus.UNLOADING,
                    -> {
                    if (!localModelManager.isModelDownloaded()) {
                        return@launch
                    }
                    _state.update { it.copy(showMountModelPrompt = true) }
                }
            }
        }
    }

    fun dismissMountModelPrompt() {
        _state.update { it.copy(showMountModelPrompt = false) }
    }

    fun dismissSearchOverview() {
        val hadActiveGeneration = _state.value.isGenerating || generationJob?.isActive == true
        turnSeqFlow.update { it + 1L }
        pendingMountTask.value = null
        generationJob?.cancel()
        generationJob = null
        if (hadActiveGeneration) {
            onCancelNativeGeneration()
        }
        _state.update { state ->
            state.copy(
                isGenerating = false,
                showSearchOverview = false,
                showMountModelPrompt = false,
                messages = state.messages.map { msg ->
                    if (msg.waitingForModelMount) {
                        msg.copy(waitingForModelMount = false)
                    } else {
                        msg
                    }
                },
            )
        }
    }

    /**
     * 供正式问答页多轮追问使用：沿用既有会话历史与上下文执行下一轮问答。
     */
    fun sendFollowUp(question: String) {
        val trimmed = question.trim()
        val current = _state.value
        if (trimmed.isEmpty() ||
            localModelManager.state.value.status != ModelLoadStatus.LOADED ||
            current.isGenerating
        ) {
            return
        }

        val turnSeq = turnSeqFlow.updateAndGet { it + 1L }
        pendingMountTask.value = null
        val userMsg = ChatMessage(
            id = nextMessageId++,
            role = ChatRole.USER,
            content = trimmed,
        )
        val assistantMsgId = nextMessageId++
        val assistantPlaceholder = ChatMessage(
            id = assistantMsgId,
            role = ChatRole.ASSISTANT,
            content = "",
            originalQuestion = trimmed,
        )

        val historySnapshot = current.messages
        val activeCtxSnapshot = current.activeContext
        val lastIdsSnapshot = lastResolvedEntryIds

        _state.update {
            it.copy(
                messages = it.messages + userMsg + assistantPlaceholder,
                isGenerating = true,
            )
        }

        generationJob = scope.launch(ioDispatcher) {
            executeTurnAndMaybeStream(
                turnSeq = turnSeq,
                assistantMsgId = assistantMsgId,
                question = trimmed,
                historySnapshot = historySnapshot,
                activeCtxSnapshot = activeCtxSnapshot,
                lastIdsSnapshot = lastIdsSnapshot,
                forcedEntryId = null,
                deferLlmUntilLoaded = false,
            )
        }
    }

    /**
     * 玩家点击消歧胶囊后，按选定的 [option] 直接进入出卡与模型解释流程。
     */
    fun selectDisambiguationOption(messageId: Long, option: DisambiguationOption) {
        val current = _state.value
        if (current.isGenerating) return
        val targetMsg = current.messages.firstOrNull { it.id == messageId } ?: return
        val question = targetMsg.originalQuestion?.trim().orEmpty().ifEmpty { option.nameZh }
        val historySnapshot = current.messages.filter { it.id < messageId }
        val activeCtxSnapshot = current.activeContext
        val lastIdsSnapshot = lastResolvedEntryIds

        val turnSeq = turnSeqFlow.updateAndGet { it + 1L }
        pendingMountTask.value = null
        generationJob?.cancel()

        generationJob = scope.launch(ioDispatcher) {
            if (turnSeqFlow.value != turnSeq) return@launch

            when (localModelManager.state.value.status) {
                ModelLoadStatus.LOADED -> {
                    resetMessageForDisambiguation(messageId = messageId, isGenerating = true)
                    executeTurnAndMaybeStream(
                        turnSeq = turnSeq,
                        assistantMsgId = messageId,
                        question = question,
                        historySnapshot = historySnapshot,
                        activeCtxSnapshot = activeCtxSnapshot,
                        lastIdsSnapshot = lastIdsSnapshot,
                        forcedEntryId = option.entryId,
                        deferLlmUntilLoaded = false,
                    )
                }

                ModelLoadStatus.LOADING -> {
                    resetMessageForDisambiguation(messageId = messageId, isGenerating = false)
                    executeTurnAndMaybeStream(
                        turnSeq = turnSeq,
                        assistantMsgId = messageId,
                        question = question,
                        historySnapshot = historySnapshot,
                        activeCtxSnapshot = activeCtxSnapshot,
                        lastIdsSnapshot = lastIdsSnapshot,
                        forcedEntryId = option.entryId,
                        deferLlmUntilLoaded = true,
                    )
                }

                ModelLoadStatus.IDLE,
                ModelLoadStatus.ERROR,
                ModelLoadStatus.UNLOADING,
                    -> {
                    if (localModelManager.isModelDownloaded()) {
                        _state.update { it.copy(showMountModelPrompt = true) }
                    }
                }
            }
        }
    }

    fun cancelGeneration() {
        val hasWaitingMount = _state.value.messages.any { it.waitingForModelMount }
        pendingMountTask.value = null
        val activeJob = generationJob
        activeJob?.cancel()
        onCancelNativeGeneration()
        if (hasWaitingMount || activeJob == null || !activeJob.isActive) {
            _state.update { state ->
                state.copy(
                    isGenerating = false,
                    messages = state.messages.map { msg ->
                        if (msg.waitingForModelMount) {
                            msg.copy(waitingForModelMount = false)
                        } else {
                            msg
                        }
                    },
                )
            }
        }
    }

    fun clearSession() {
        if (_state.value.isGenerating) return
        turnSeqFlow.update { it + 1L }
        pendingMountTask.value = null
        lastResolvedEntryIds = emptyList()
        lastAppliedContextKey = null
        _state.update {
            it.copy(
                messages = emptyList(),
                activeContext = null,
                showSearchOverview = false,
                overviewQuery = null,
                showMountModelPrompt = false,
            )
        }
    }

    private fun startOverviewSession(question: String, isGenerating: Boolean): Long {
        lastResolvedEntryIds = emptyList()
        lastAppliedContextKey = null
        val userMsg = ChatMessage(
            id = nextMessageId++,
            role = ChatRole.USER,
            content = question,
        )
        val assistantMsgId = nextMessageId++
        val assistantPlaceholder = ChatMessage(
            id = assistantMsgId,
            role = ChatRole.ASSISTANT,
            content = "",
            originalQuestion = question,
        )
        val seq = ++overviewSeq
        _state.update {
            it.copy(
                messages = listOf(userMsg, assistantPlaceholder),
                isGenerating = isGenerating,
                showSearchOverview = true,
                overviewQuery = question,
                overviewTriggerSeq = seq,
                showMountModelPrompt = false,
                activeContext = null,
            )
        }
        return assistantMsgId
    }

    private fun resetMessageForDisambiguation(messageId: Long, isGenerating: Boolean) {
        _state.update { state ->
            state.copy(
                isGenerating = isGenerating,
                messages = state.messages.map { msg ->
                    if (msg.id == messageId) {
                        msg.copy(
                            content = "",
                            verifiedAnswer = null,
                            disambiguationOptions = emptyList(),
                            cards = emptyList(),
                            evidences = emptyList(),
                            validEvidenceRefs = emptyList(),
                            verificationStatus = null,
                            verificationNote = null,
                            waitingForModelMount = false,
                        )
                    } else {
                        msg
                    }
                },
            )
        }
    }

    private suspend fun executeTurnAndMaybeStream(
        turnSeq: Long,
        assistantMsgId: Long,
        question: String,
        historySnapshot: List<ChatMessage>,
        activeCtxSnapshot: WikiQuestionContext?,
        lastIdsSnapshot: List<String>,
        forcedEntryId: String?,
        deferLlmUntilLoaded: Boolean,
    ) {
        var preparedTurn: PreparedWikiTurn? = null
        var trimmedHistory: List<Pair<String, String>> = emptyList()
        var deferringToMount = false
        var hadRuntimeError = false
        var runtimeErrorMsg: String? = null
        var wasCancelled = false

        try {
            ensureWikiReady()
            val prepared = assistantEngine.prepareTurn(
                question = question,
                activeContext = activeCtxSnapshot,
                lastResolvedEntryIds = lastIdsSnapshot,
                forcedEntryId = forcedEntryId,
            )
            preparedTurn = prepared
            if (turnSeqFlow.value != turnSeq) return

            // 若命中消歧胶囊，直接展示候选让玩家点选，不消耗本地 LLM 推理。
            if (prepared.disambiguationOptions.isNotEmpty()) {
                _state.update { state ->
                    state.copy(
                        isGenerating = false,
                        messages = state.messages.map { msg ->
                            if (msg.id == assistantMsgId) {
                                msg.copy(
                                    content = prepared.disambiguationPrompt
                                        ?: "检测到多条近似资料，请选择具体条目：",
                                    disambiguationOptions = prepared.disambiguationOptions,
                                    waitingForModelMount = false,
                                )
                            } else {
                                msg
                            }
                        },
                    )
                }
                return
            }

            // P0 无证据硬门禁：当资料库未命中任何条目与证据时直接短路，绝不放行模型自由编造。
            if (prepared.evidences.isEmpty()) {
                val emptyMsg = "离线资料库暂未收录与该问题匹配的条目，无法基于本地资料回答。" +
                        "请尝试输入更具体的名称、型号、别名或分类（如“飞鹰战备”“500kg”“解放者”“强袭虫”）。"
                _state.update { state ->
                    state.copy(
                        isGenerating = false,
                        messages = state.messages.map { msg ->
                            if (msg.id == assistantMsgId) {
                                msg.copy(
                                    content = emptyMsg,
                                    verifiedAnswer = emptyMsg,
                                    cards = prepared.cards,
                                    verificationStatus = WikiReplyVerificationStatus.NOT_FOUND_VERIFIED,
                                    verificationNote = "未匹配到离线资料条目，已拦截模型生成",
                                    waitingForModelMount = false,
                                )
                            } else {
                                msg
                            }
                        },
                    )
                }
                return
            }

            if (prepared.resolvedEntryIds.isNotEmpty()) {
                lastResolvedEntryIds = prepared.resolvedEntryIds
            }

            val historyTurns = buildTrimmedHistory(historySnapshot)
            trimmedHistory = replyVerifier.trimConversationHistory(historyTurns)

            _state.update { state ->
                state.copy(
                    activeContext = prepared.effectiveContext ?: state.activeContext,
                    messages = state.messages.map { msg ->
                        if (msg.id == assistantMsgId) {
                            msg.copy(
                                cards = prepared.cards,
                                evidences = prepared.evidences,
                                waitingForModelMount = deferLlmUntilLoaded,
                            )
                        } else {
                            msg
                        }
                    },
                )
            }

            if (deferLlmUntilLoaded) {
                if (turnSeqFlow.value != turnSeq) return
                val task = PendingMountTask(
                    turnSeq = turnSeq,
                    assistantMsgId = assistantMsgId,
                    question = question,
                    preparedTurn = prepared,
                    trimmedHistory = trimmedHistory,
                )
                pendingMountTask.value = task
                when (localModelManager.state.value.status) {
                    ModelLoadStatus.LOADED -> {
                        val claimed = pendingMountTask.getAndUpdate { null }
                        if (claimed != null && claimed.turnSeq == turnSeqFlow.value) {
                            _state.update { state ->
                                state.copy(
                                    isGenerating = true,
                                    messages = state.messages.map { msg ->
                                        if (msg.id == assistantMsgId) {
                                            msg.copy(waitingForModelMount = false)
                                        } else {
                                            msg
                                        }
                                    },
                                )
                            }
                            streamKoogAndCollect(
                                assistantMsgId = assistantMsgId,
                                question = question,
                                prepared = prepared,
                                trimmedHistory = trimmedHistory,
                            )
                        } else {
                            deferringToMount = true
                        }
                    }

                    ModelLoadStatus.ERROR,
                    ModelLoadStatus.IDLE,
                        -> {
                        pendingMountTask.value = null
                        _state.update { state ->
                            state.copy(
                                isGenerating = false,
                                messages = state.messages.map { msg ->
                                    if (msg.id == assistantMsgId) {
                                        msg.copy(
                                            waitingForModelMount = false,
                                            verificationNote = MOUNT_INCOMPLETE_NOTE,
                                        )
                                    } else {
                                        msg
                                    }
                                },
                            )
                        }
                        deferringToMount = true
                    }

                    ModelLoadStatus.LOADING,
                    ModelLoadStatus.UNLOADING,
                        -> {
                        deferringToMount = true
                    }
                }
                return
            }

            streamKoogAndCollect(
                assistantMsgId = assistantMsgId,
                question = question,
                prepared = prepared,
                trimmedHistory = trimmedHistory,
            )
        } catch (_: CancellationException) {
            wasCancelled = true
            hadRuntimeError = true
            runtimeErrorMsg = "已取消生成"
        } catch (e: Throwable) {
            hadRuntimeError = true
            runtimeErrorMsg = e.message ?: e::class.simpleName ?: "未知错误"
        } finally {
            if (!deferringToMount && turnSeqFlow.value == turnSeq) {
                val turn = preparedTurn
                if (turn != null && turn.disambiguationOptions.isEmpty() && turn.evidences.isNotEmpty()) {
                    finalizeAssistantVerification(
                        assistantId = assistantMsgId,
                        evidences = turn.evidences,
                        hadRuntimeError = hadRuntimeError,
                        runtimeErrorMsg = runtimeErrorMsg,
                    )
                } else if (wasCancelled || hadRuntimeError) {
                    _state.update { state ->
                        state.copy(
                            isGenerating = false,
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantMsgId &&
                                    runtimeErrorMsg != null &&
                                    msg.content.isBlank()
                                ) {
                                    msg.copy(
                                        verificationStatus = WikiReplyVerificationStatus.FALLBACK_ON_ERROR,
                                        verificationNote = runtimeErrorMsg,
                                        waitingForModelMount = false,
                                    )
                                } else {
                                    msg
                                }
                            },
                        )
                    }
                }
                _state.update { it.copy(isGenerating = false) }
            }
        }
    }

    private fun handleModelStateChange(status: ModelLoadStatus) {
        when (status) {
            ModelLoadStatus.LOADED -> {
                val task = pendingMountTask.getAndUpdate { null } ?: return
                if (task.turnSeq != turnSeqFlow.value) return
                val messageStillActive = _state.value.messages.any { it.id == task.assistantMsgId }
                if (!messageStillActive) return

                _state.update { state ->
                    state.copy(
                        isGenerating = true,
                        messages = state.messages.map { msg ->
                            if (msg.id == task.assistantMsgId) {
                                msg.copy(waitingForModelMount = false)
                            } else {
                                msg
                            }
                        },
                    )
                }

                generationJob = scope.launch(ioDispatcher) {
                    var hadRuntimeError = false
                    var runtimeErrorMsg: String? = null
                    try {
                        streamKoogAndCollect(
                            assistantMsgId = task.assistantMsgId,
                            question = task.question,
                            prepared = task.preparedTurn,
                            trimmedHistory = task.trimmedHistory,
                        )
                    } catch (_: CancellationException) {
                        hadRuntimeError = true
                        runtimeErrorMsg = "已取消生成"
                    } catch (e: Throwable) {
                        hadRuntimeError = true
                        runtimeErrorMsg = e.message ?: e::class.simpleName ?: "未知错误"
                    } finally {
                        if (turnSeqFlow.value == task.turnSeq) {
                            finalizeAssistantVerification(
                                assistantId = task.assistantMsgId,
                                evidences = task.preparedTurn.evidences,
                                hadRuntimeError = hadRuntimeError,
                                runtimeErrorMsg = runtimeErrorMsg,
                            )
                            _state.update { it.copy(isGenerating = false) }
                        }
                    }
                }
            }

            ModelLoadStatus.ERROR,
            ModelLoadStatus.IDLE,
                -> {
                val task = pendingMountTask.getAndUpdate { null } ?: return
                if (task.turnSeq != turnSeqFlow.value) return
                _state.update { state ->
                    state.copy(
                        isGenerating = false,
                        messages = state.messages.map { msg ->
                            if (msg.id == task.assistantMsgId) {
                                msg.copy(
                                    waitingForModelMount = false,
                                    verificationNote = MOUNT_INCOMPLETE_NOTE,
                                )
                            } else {
                                msg
                            }
                        },
                    )
                }
            }

            ModelLoadStatus.LOADING,
            ModelLoadStatus.UNLOADING,
                -> Unit
        }
    }

    private suspend fun streamKoogAndCollect(
        assistantMsgId: Long,
        question: String,
        prepared: PreparedWikiTurn,
        trimmedHistory: List<Pair<String, String>>,
    ) {
        val boundedQuestion = question.take(MAX_QUESTION_CHARS)
        val userPromptWithEvidence = buildString {
            append(LlamatikLLMClient.WIKI_CONTEXT_BEGIN_TAG).append('\n')
            append(prepared.evidenceBlockText).append('\n')
            append(LlamatikLLMClient.WIKI_CONTEXT_END_TAG).append('\n')
            append(boundedQuestion)
        }

        val koogPrompt = prompt(
            id = "wiki-chat",
            params = LLMParams(
                temperature = 0.4,
                maxTokens = 1024,
                schema = wikiJsonSchemaParam,
            ),
        ) {
            system(WIKI_SYSTEM_PROMPT)
            trimmedHistory.forEach { (histUser, histAssistant) ->
                user(histUser)
                assistant(histAssistant)
            }
            user(userPromptWithEvidence)
        }

        val streamBuffer = StringBuilder()
        var lastFlushMark: TimeMark? = null
        val flushInterval = streamFlushIntervalMs.coerceAtLeast(0L).milliseconds

        try {
            promptExecutor.executeStreaming(
                prompt = koogPrompt,
                model = localModelManager.currentLLModel(),
                tools = emptyList(),
            ).collect { frame ->
                val delta = when (frame) {
                    is StreamFrame.TextDelta -> frame.text
                    is StreamFrame.ReasoningDelta -> frame.text.orEmpty()
                    else -> ""
                }
                if (delta.isNotEmpty()) {
                    streamBuffer.append(delta)
                    val previousMark = lastFlushMark
                    if (previousMark == null || previousMark.elapsedNow() >= flushInterval) {
                        lastFlushMark = TimeSource.Monotonic.markNow()
                        flushAssistantContent(assistantMsgId, streamBuffer.toString())
                    }
                }
            }
        } finally {
            if (streamBuffer.isNotEmpty()) {
                flushAssistantContent(assistantMsgId, streamBuffer.toString())
            }
        }
    }

    private fun flushAssistantContent(assistantId: Long, fullContent: String) {
        _state.update { state ->
            state.copy(
                messages = state.messages.map { msg ->
                    if (msg.id == assistantId) {
                        msg.copy(content = fullContent)
                    } else {
                        msg
                    }
                },
            )
        }
    }

    private fun finalizeAssistantVerification(
        assistantId: Long,
        evidences: List<WikiEvidenceItem>,
        hadRuntimeError: Boolean,
        runtimeErrorMsg: String?,
    ) {
        _state.update { state ->
            state.copy(
                isGenerating = false,
                messages = state.messages.map { msg ->
                    if (msg.id != assistantId) return@map msg
                    val parsed = parseAssistantOutput(msg.content, isStreaming = false)
                    val wikiPayload = parsed.wikiReply
                    val verified = replyVerifier.verify(
                        answer = wikiPayload?.answer,
                        evidenceRefs = wikiPayload?.evidenceRefs.orEmpty(),
                        found = wikiPayload?.found,
                        injectedEvidences = evidences,
                        hadRuntimeError = hadRuntimeError,
                        errorMessage = runtimeErrorMsg,
                    )
                    if (verified.resolvedEntryIds.isNotEmpty()) {
                        lastResolvedEntryIds = verified.resolvedEntryIds
                    }
                    msg.copy(
                        verifiedAnswer = verified.displayAnswer,
                        validEvidenceRefs = verified.validEvidenceRefs,
                        verificationStatus = verified.status,
                        verificationNote = verified.note,
                        waitingForModelMount = false,
                    )
                },
            )
        }
    }

    private fun buildTrimmedHistory(messages: List<ChatMessage>): List<AssistantHistoryTurn> {
        val turns = mutableListOf<AssistantHistoryTurn>()
        var pendingUser: String? = null
        for (msg in messages) {
            when (msg.role) {
                ChatRole.USER -> pendingUser = msg.content
                ChatRole.ASSISTANT -> {
                    val u = pendingUser ?: continue
                    if (msg.disambiguationOptions.isNotEmpty()) {
                        pendingUser = null
                        continue
                    }
                    val parsed = parseAssistantOutput(msg.content, isStreaming = false)
                    val answerOnly = parsed.wikiReply?.answer?.takeIf { it.isNotBlank() }
                        ?: parsed.replyContent.takeIf { it.isNotBlank() }
                    val boundNames = msg.evidences.map { it.entryNameZh }.distinct()
                    turns += AssistantHistoryTurn(
                        userText = u,
                        assistantAnswer = answerOnly,
                        boundEntryNames = boundNames,
                    )
                    pendingUser = null
                }
            }
        }
        return turns
    }

    private suspend fun ensureWikiReady(): Boolean {
        if (_state.value.isWikiReady) return true
        return when (val res = wikiRepository.ensureInitialized()) {
            is WikiResult.Success -> {
                _state.update { it.copy(isWikiReady = true, wikiInitError = null) }
                true
            }

            is WikiResult.ReadError -> {
                _state.update { it.copy(isWikiReady = false, wikiInitError = res.message) }
                false
            }

            is WikiResult.UnsupportedVersion -> {
                _state.update {
                    it.copy(
                        isWikiReady = false,
                        wikiInitError = "资料包版本不兼容（v${res.foundVersion}）",
                    )
                }
                false
            }

            is WikiResult.Missing -> {
                _state.update {
                    it.copy(
                        isWikiReady = false,
                        wikiInitError = "未找到资料库索引文件",
                    )
                }
                false
            }
        }
    }

    companion object {
        private const val MAX_QUESTION_CHARS = 300
    }
}
