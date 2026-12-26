package cn.antares.helldiver_trainer.viewmodel

import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.params.LLMParams
import ai.koog.prompt.streaming.StreamFrame
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.antares.helldiver_trainer.ai.LlamatikLLMClient
import cn.antares.helldiver_trainer.ai.LlamatikModels
import cn.antares.helldiver_trainer.bridge.ModelFileAccessState
import cn.antares.helldiver_trainer.bridge.checkModelFileAccess
import cn.antares.helldiver_trainer.bridge.requestStoragePermission
import cn.antares.helldiver_trainer.bridge.resolveDownloadModelPath
import cn.antares.helldiver_trainer.data.wiki.assistant.AssistantDebugSnapshot
import cn.antares.helldiver_trainer.data.wiki.assistant.AssistantHistoryTurn
import cn.antares.helldiver_trainer.data.wiki.assistant.DisambiguationOption
import cn.antares.helldiver_trainer.data.wiki.assistant.PreparedWikiTurn
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantCard
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantEngine
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiEvidenceItem
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiQuestionContext
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerificationStatus
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerifier
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartState
import cn.antares.helldiver_trainer.data.wiki.model.RecommendationGoal
import cn.antares.helldiver_trainer.data.wiki.model.WikiResult
import cn.antares.helldiver_trainer.data.wiki.repository.WikiRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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
    val debugSnapshot: AssistantDebugSnapshot? = null,
)

data class WikiReplyPayload(
    val answer: String,
    val evidenceRefs: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val found: Boolean? = null,
)

data class ParsedAssistantOutput(
    val hasThinking: Boolean,
    val isThinkingInProgress: Boolean,
    val thinkingContent: String,
    val replyContent: String,
    val wikiReply: WikiReplyPayload? = null,
)

private const val THINK_OPEN_TAG = "<think>"
private const val THINK_CLOSE_TAG = "</think>"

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

fun parseAssistantOutput(rawContent: String, isStreaming: Boolean): ParsedAssistantOutput {
    if (rawContent.isBlank()) {
        return ParsedAssistantOutput(
            hasThinking = isStreaming,
            isThinkingInProgress = isStreaming,
            thinkingContent = "",
            replyContent = "",
        )
    }

    val openIdx = rawContent.indexOf(THINK_OPEN_TAG)
    val closeIdx = rawContent.indexOf(THINK_CLOSE_TAG)

    if (openIdx != -1) {
        val rawAfterOpen = rawContent.substring(openIdx + THINK_OPEN_TAG.length)
        val afterOpen = rawAfterOpen.trimStart().let { trimmed ->
            if (trimmed.startsWith(THINK_OPEN_TAG)) {
                trimmed.removePrefix(THINK_OPEN_TAG)
            } else {
                rawAfterOpen
            }
        }
        val closeAfterOpen = afterOpen.indexOf(THINK_CLOSE_TAG)
        return if (closeAfterOpen != -1) {
            val reply = afterOpen.substring(closeAfterOpen + THINK_CLOSE_TAG.length).trimStart()
            ParsedAssistantOutput(
                hasThinking = true,
                isThinkingInProgress = false,
                thinkingContent = afterOpen.substring(0, closeAfterOpen).trim(),
                replyContent = reply,
                wikiReply = parseWikiReplyPayload(reply, isStreaming),
            )
        } else {
            val cleanedThinking = stripPartialSuffix(afterOpen, THINK_CLOSE_TAG, isStreaming)
                .trimStart('\n', '\r')
            ParsedAssistantOutput(
                hasThinking = true,
                isThinkingInProgress = isStreaming,
                thinkingContent = cleanedThinking,
                replyContent = "",
            )
        }
    }

    if (closeIdx != -1) {
        val reply = rawContent.substring(closeIdx + THINK_CLOSE_TAG.length).trimStart()
        return ParsedAssistantOutput(
            hasThinking = true,
            isThinkingInProgress = false,
            thinkingContent = rawContent.substring(0, closeIdx).trim(),
            replyContent = reply,
            wikiReply = parseWikiReplyPayload(reply, isStreaming),
        )
    }

    val trimmedStart = rawContent.trimStart()
    if (isStreaming && THINK_OPEN_TAG.startsWith(trimmedStart)) {
        return ParsedAssistantOutput(
            hasThinking = true,
            isThinkingInProgress = true,
            thinkingContent = "",
            replyContent = "",
        )
    }

    return ParsedAssistantOutput(
        hasThinking = false,
        isThinkingInProgress = false,
        thinkingContent = "",
        replyContent = rawContent,
        wikiReply = parseWikiReplyPayload(rawContent, isStreaming),
    )
}

private fun parseWikiReplyPayload(replyContent: String, isStreaming: Boolean): WikiReplyPayload? {
    val candidate = stripMarkdownJsonFence(replyContent)
    if (candidate.isEmpty()) return null

    val parsedObject = runCatching { Json.parseToJsonElement(candidate) }.getOrNull() as? JsonObject
    if (parsedObject != null &&
        ("answer" in parsedObject ||
                "evidenceRefs" in parsedObject ||
                "keywords" in parsedObject ||
                "found" in parsedObject)
    ) {
        val answer = runCatching { parsedObject["answer"]?.jsonPrimitive?.contentOrNull }
            .getOrNull()
            .orEmpty()
        val evidenceRefs = parsedObject["evidenceRefs"]
            ?.let { elem -> runCatching { elem.jsonArray }.getOrNull() }
            ?.mapNotNull { item ->
                runCatching { item.jsonPrimitive.contentOrNull }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
            }
            .orEmpty()
        val keywords = parsedObject["keywords"]
            ?.let { elem -> runCatching { elem.jsonArray }.getOrNull() }
            ?.mapNotNull { item ->
                runCatching { item.jsonPrimitive.contentOrNull }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
            }
            .orEmpty()
        val found = runCatching { parsedObject["found"]?.jsonPrimitive?.booleanOrNull }.getOrNull()
        return WikiReplyPayload(
            answer = answer,
            evidenceRefs = evidenceRefs,
            keywords = keywords,
            found = found,
        )
    }

    if (candidate.startsWith("{")) {
        val answer = extractStreamingJsonString(candidate, "answer")
        val evidenceRefs = extractStreamingJsonStringArray(candidate, "evidenceRefs")
        val keywords = extractStreamingJsonStringArray(candidate, "keywords")
        val found = extractStreamingJsonBoolean(candidate, "found")
        if (answer != null || evidenceRefs.isNotEmpty() || keywords.isNotEmpty() || found != null) {
            return WikiReplyPayload(
                answer = answer.orEmpty(),
                evidenceRefs = evidenceRefs,
                keywords = keywords,
                found = found,
            )
        }
        if (isStreaming) {
            return WikiReplyPayload(answer = "")
        }
    }

    return null
}

private fun stripMarkdownJsonFence(text: String): String {
    val trimmed = text.trim()
    if (!trimmed.startsWith("```")) return trimmed
    val firstNewline = trimmed.indexOf('\n')
    if (firstNewline == -1) return trimmed
    val body = trimmed.substring(firstNewline + 1)
    val closingFence = body.lastIndexOf("```")
    return if (closingFence != -1) {
        body.substring(0, closingFence).trim()
    } else {
        body.trim()
    }
}

private fun extractStreamingJsonString(json: String, fieldName: String): String? {
    val regex = Regex("""(?:^|[\{,\s])"${Regex.escape(fieldName)}"\s*:\s*"""")
    val match = regex.find(json) ?: return null
    val (decoded, _) = readJsonStringContent(json, match.range.last + 1)
    return decoded
}

private fun extractStreamingJsonBoolean(json: String, fieldName: String): Boolean? {
    val regex =
        Regex("""(?:^|[\{,\s])"${Regex.escape(fieldName)}"\s*:\s*(true|false)(?=[,\}\s]|$)""")
    val match = regex.find(json) ?: return null
    return match.groupValues[1].toBooleanStrictOrNull()
}

private fun extractStreamingJsonStringArray(json: String, fieldName: String): List<String> {
    val regex = Regex("""(?:^|[\{,\s])"${Regex.escape(fieldName)}"\s*:\s*\[""")
    val match = regex.find(json) ?: return emptyList()
    var i = match.range.last + 1
    val items = mutableListOf<String>()
    while (i < json.length) {
        val ch = json[i]
        when {
            ch == ']' -> break
            ch.isWhitespace() || ch == ',' -> i++
            ch == '"' -> {
                val (value, nextIndex) = readJsonStringContent(json, i + 1)
                if (nextIndex == -1) break
                if (value.isNotBlank()) {
                    items.add(value)
                }
                i = nextIndex
            }

            else -> break
        }
    }
    return items
}

private fun readJsonStringContent(json: String, startIndex: Int): Pair<String, Int> {
    val sb = StringBuilder()
    var i = startIndex
    while (i < json.length) {
        val ch = json[i]
        if (ch == '"') {
            return sb.toString() to (i + 1)
        }
        if (ch == '\\') {
            if (i + 1 >= json.length) {
                return sb.toString() to -1
            }
            when (val next = json[i + 1]) {
                '"' -> {
                    sb.append('"')
                    i += 2
                }

                '\\' -> {
                    sb.append('\\')
                    i += 2
                }

                '/' -> {
                    sb.append('/')
                    i += 2
                }

                'n' -> {
                    sb.append('\n')
                    i += 2
                }

                'r' -> {
                    sb.append('\r')
                    i += 2
                }

                't' -> {
                    sb.append('\t')
                    i += 2
                }

                'b' -> {
                    sb.append('\b')
                    i += 2
                }

                'f' -> {
                    sb.append('\u000C')
                    i += 2
                }

                'u' -> {
                    if (i + 5 >= json.length) {
                        return sb.toString() to -1
                    }
                    val code = json.substring(i + 2, i + 6).toIntOrNull(16)
                    if (code != null) {
                        sb.append(code.toChar())
                        i += 6
                    } else {
                        sb.append('u')
                        i += 2
                    }
                }

                else -> {
                    sb.append(next)
                    i += 2
                }
            }
        } else {
            sb.append(ch)
            i++
        }
    }
    return sb.toString() to -1
}

private fun stripPartialSuffix(text: String, tag: String, isStreaming: Boolean): String {
    if (!isStreaming || text.isEmpty()) return text
    val maxOverlap = minOf(text.length, tag.length - 1)
    for (len in maxOverlap downTo 1) {
        if (text.endsWith(tag.substring(0, len))) {
            return text.dropLast(len)
        }
    }
    return text
}

enum class ModelLoadStatus {
    IDLE,
    LOADING,
    LOADED,
    ERROR,
}

data class LlamatikTestUiState(
    val modelPath: String = resolveDownloadModelPath(),
    val modelStatus: ModelLoadStatus = ModelLoadStatus.IDLE,
    val statusMessage: String = "未加载模型，请点击下方按钮手动加载",
    val needsStoragePermission: Boolean = false,
    val messages: List<ChatMessage> = emptyList(),
    val inputText: String = "",
    val isGenerating: Boolean = false,
    val activeContext: WikiQuestionContext? = null,
    val isWikiReady: Boolean = false,
    val wikiInitError: String? = null,
)

private data class IncomingContextKey(
    val entryId: String?,
    val partId: String?,
    val partState: String?,
    val goal: String?,
)

class LlamatikTestViewModel(
    private val llamatikClient: LlamatikLLMClient,
    private val promptExecutor: PromptExecutor,
    private val wikiRepository: WikiRepository,
    private val assistantEngine: WikiAssistantEngine,
    private val replyVerifier: WikiReplyVerifier = WikiReplyVerifier(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    initialModelLoaded: Boolean = llamatikClient.isModelLoaded,
    private val onCancelNativeGeneration: () -> Unit = llamatikClient::cancelGeneration,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        if (initialModelLoaded) {
            LlamatikTestUiState(
                modelStatus = ModelLoadStatus.LOADED,
                statusMessage = "模型已加载 (Koog)",
            )
        } else {
            LlamatikTestUiState()
        },
    )
    val uiState: StateFlow<LlamatikTestUiState> = _uiState.asStateFlow()

    private var nextMessageId = 1L
    private var generationJob: Job? = null
    private var contextJob: Job? = null
    private var lastAppliedContextKey: IncomingContextKey? = null
    private var lastResolvedEntryIds: List<String> = emptyList()

    init {
        viewModelScope.launch(ioDispatcher) {
            ensureWikiReady()
        }
    }

    private val wikiJsonSchemaParam: LLMParams.Schema.JSON.Basic by lazy {
        LLMParams.Schema.JSON.Basic(
            name = "wiki_query_response",
            schema = Json.parseToJsonElement(WIKI_JSON_SCHEMA).jsonObject,
        )
    }

    private suspend fun ensureWikiReady(): Boolean {
        if (_uiState.value.isWikiReady) return true
        return when (val res = wikiRepository.ensureInitialized()) {
            is WikiResult.Success -> {
                _uiState.update { it.copy(isWikiReady = true, wikiInitError = null) }
                true
            }

            is WikiResult.ReadError -> {
                _uiState.update { it.copy(isWikiReady = false, wikiInitError = res.message) }
                false
            }

            is WikiResult.UnsupportedVersion -> {
                _uiState.update {
                    it.copy(
                        isWikiReady = false,
                        wikiInitError = "资料包版本不兼容（v${res.foundVersion}）",
                    )
                }
                false
            }

            is WikiResult.Missing -> {
                _uiState.update {
                    it.copy(
                        isWikiReady = false,
                        wikiInitError = "未找到资料库索引文件",
                    )
                }
                false
            }
        }
    }

    /**
     * 挂载从 Wiki 详情页携带的条目与部位上下文（即使当前未加载本地模型也可先行预览与清除）。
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

        _uiState.update {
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
        contextJob = viewModelScope.launch(ioDispatcher) {
            ensureWikiReady()
            val resolved = assistantEngine.resolveContextDisplay(
                entryId = entryId,
                partId = partId,
                partState = parsedState,
                goal = parsedGoal,
            )
            if (resolved != null && lastAppliedContextKey == key) {
                _uiState.update { it.copy(activeContext = resolved) }
            }
        }
    }

    fun clearContext() {
        contextJob?.cancel()
        lastAppliedContextKey = null
        _uiState.update { it.copy(activeContext = null) }
    }

    fun loadModel() {
        val current = _uiState.value
        if (current.modelStatus == ModelLoadStatus.LOADING || current.isGenerating) return

        val resolvedPath = resolveDownloadModelPath()
        _uiState.update {
            it.copy(
                modelPath = resolvedPath,
                modelStatus = ModelLoadStatus.LOADING,
                needsStoragePermission = false,
                statusMessage = "正在加载模型...",
            )
        }

        viewModelScope.launch(ioDispatcher) {
            when (val access = checkModelFileAccess(resolvedPath)) {
                is ModelFileAccessState.PermissionRequired -> {
                    _uiState.update {
                        it.copy(
                            modelStatus = ModelLoadStatus.ERROR,
                            needsStoragePermission = true,
                            statusMessage = "需要文件访问权限才能读取 Download 目录中的模型文件",
                        )
                    }
                }

                is ModelFileAccessState.NotFound -> {
                    _uiState.update {
                        it.copy(
                            modelStatus = ModelLoadStatus.ERROR,
                            needsStoragePermission = false,
                            statusMessage = "未找到模型文件: ${access.path}",
                        )
                    }
                }

                is ModelFileAccessState.Unreadable -> {
                    _uiState.update {
                        it.copy(
                            modelStatus = ModelLoadStatus.ERROR,
                            needsStoragePermission = false,
                            statusMessage = "模型文件不可读: ${access.path}",
                        )
                    }
                }

                is ModelFileAccessState.Ready -> {
                    val result = runCatching {
                        llamatikClient.loadModel(access.path)
                    }
                    result.fold(
                        onSuccess = { loaded ->
                            if (loaded) {
                                val sizeMb = access.sizeBytes / (1024 * 1024)
                                _uiState.update {
                                    it.copy(
                                        modelStatus = ModelLoadStatus.LOADED,
                                        needsStoragePermission = false,
                                        statusMessage = "模型已加载 (Koog / $sizeMb MB)",
                                    )
                                }
                            } else {
                                _uiState.update {
                                    it.copy(
                                        modelStatus = ModelLoadStatus.ERROR,
                                        needsStoragePermission = false,
                                        statusMessage = "模型加载失败: initGenerateModel 返回 false",
                                    )
                                }
                            }
                        },
                        onFailure = { error ->
                            _uiState.update {
                                it.copy(
                                    modelStatus = ModelLoadStatus.ERROR,
                                    needsStoragePermission = false,
                                    statusMessage = "模型加载失败: ${error.message ?: error::class.simpleName}",
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    fun unloadModel() {
        val current = _uiState.value
        if (current.modelStatus == ModelLoadStatus.LOADING) return

        viewModelScope.launch(ioDispatcher) {
            generationJob?.cancel()
            llamatikClient.unloadModel()
            _uiState.update {
                it.copy(
                    modelStatus = ModelLoadStatus.IDLE,
                    isGenerating = false,
                    needsStoragePermission = false,
                    statusMessage = "模型已卸载",
                )
            }
        }
    }

    fun requestPermission() {
        requestStoragePermission()
    }

    fun updateInputText(text: String) {
        _uiState.update { it.copy(inputText = text) }
    }

    fun clearMessages() {
        if (_uiState.value.isGenerating) return
        lastResolvedEntryIds = emptyList()
        _uiState.update { it.copy(messages = emptyList()) }
    }

    fun sendMessage() {
        val current = _uiState.value
        val trimmed = current.inputText.trim()
        if (current.modelStatus != ModelLoadStatus.LOADED || current.isGenerating || trimmed.isEmpty()) {
            return
        }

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

        _uiState.update {
            it.copy(
                messages = it.messages + userMsg + assistantPlaceholder,
                inputText = "",
                isGenerating = true,
            )
        }

        launchAssistantTurn(
            assistantMsgId = assistantMsgId,
            question = trimmed,
            historySnapshot = historySnapshot,
            activeCtxSnapshot = activeCtxSnapshot,
            lastIdsSnapshot = lastIdsSnapshot,
            forcedEntryId = null,
        )
    }

    /**
     * 玩家点击消歧胶囊后，按选定的 [option] 直接进入出卡与模型解释流程。
     */
    fun selectDisambiguationOption(messageId: Long, option: DisambiguationOption) {
        val current = _uiState.value
        if (current.modelStatus != ModelLoadStatus.LOADED || current.isGenerating) return
        val targetMsg = current.messages.firstOrNull { it.id == messageId } ?: return
        val question = targetMsg.originalQuestion?.trim().orEmpty().ifEmpty { option.nameZh }

        _uiState.update { state ->
            state.copy(
                isGenerating = true,
                messages = state.messages.map { msg ->
                    if (msg.id == messageId) {
                        msg.copy(
                            content = "",
                            disambiguationOptions = emptyList(),
                            cards = emptyList(),
                            evidences = emptyList(),
                            validEvidenceRefs = emptyList(),
                            verificationStatus = null,
                            verificationNote = null,
                            debugSnapshot = null,
                        )
                    } else {
                        msg
                    }
                },
            )
        }

        launchAssistantTurn(
            assistantMsgId = messageId,
            question = question,
            historySnapshot = current.messages.filter { it.id < messageId },
            activeCtxSnapshot = current.activeContext,
            lastIdsSnapshot = lastResolvedEntryIds,
            forcedEntryId = option.entryId,
        )
    }

    private fun launchAssistantTurn(
        assistantMsgId: Long,
        question: String,
        historySnapshot: List<ChatMessage>,
        activeCtxSnapshot: WikiQuestionContext?,
        lastIdsSnapshot: List<String>,
        forcedEntryId: String?,
    ) {
        generationJob = viewModelScope.launch(ioDispatcher) {
            var preparedTurn: PreparedWikiTurn? = null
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

                // 若命中消歧胶囊，直接展示候选让玩家点选，不消耗本地 LLM 推理。
                if (prepared.disambiguationOptions.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            isGenerating = false,
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantMsgId) {
                                    msg.copy(
                                        content = prepared.disambiguationPrompt
                                            ?: "检测到多条近似资料，请选择具体条目：",
                                        disambiguationOptions = prepared.disambiguationOptions,
                                        debugSnapshot = AssistantDebugSnapshot(
                                            intent = prepared.intent,
                                            bindingSource = prepared.bindingSource,
                                            resolvedEntryIds = emptyList(),
                                            trimmedHistoryTurns = 0,
                                            evidenceBlockText = "",
                                            verificationSummary = "已触发实体消歧胶囊（未调用模型）",
                                            fuzzyMatches = prepared.fuzzyMatches,
                                        ),
                                    )
                                } else {
                                    msg
                                }
                            },
                        )
                    }
                    return@launch
                }

                // P0 无证据硬门禁：当资料库未命中任何条目与证据时直接短路，绝不放行模型自由编造。
                if (prepared.evidences.isEmpty()) {
                    val emptyMsg = "离线资料库暂未收录与该问题匹配的条目，无法基于本地资料回答。" +
                            "请尝试输入更具体的名称、型号、别名或分类（如“飞鹰战备”“500kg”“解放者”“强袭虫”）。"
                    _uiState.update { state ->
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
                                        debugSnapshot = AssistantDebugSnapshot(
                                            intent = prepared.intent,
                                            bindingSource = prepared.bindingSource,
                                            resolvedEntryIds = emptyList(),
                                            trimmedHistoryTurns = 0,
                                            evidenceBlockText = "",
                                            verificationSummary = "无匹配离线证据，已短路拦截 LLM 调用",
                                            fuzzyMatches = prepared.fuzzyMatches,
                                        ),
                                    )
                                } else {
                                    msg
                                }
                            },
                        )
                    }
                    return@launch
                }

                if (prepared.resolvedEntryIds.isNotEmpty()) {
                    lastResolvedEntryIds = prepared.resolvedEntryIds
                }

                val historyTurns = buildTrimmedHistory(historySnapshot)
                val trimmedHistory = replyVerifier.trimConversationHistory(historyTurns)
                val debugSnapshot = AssistantDebugSnapshot(
                    intent = prepared.intent,
                    bindingSource = prepared.bindingSource,
                    resolvedEntryIds = prepared.resolvedEntryIds,
                    trimmedHistoryTurns = trimmedHistory.size,
                    evidenceBlockText = prepared.evidenceBlockText,
                    fuzzyMatches = prepared.fuzzyMatches,
                )

                _uiState.update { state ->
                    state.copy(
                        activeContext = prepared.effectiveContext ?: state.activeContext,
                        messages = state.messages.map { msg ->
                            if (msg.id == assistantMsgId) {
                                msg.copy(
                                    cards = prepared.cards,
                                    evidences = prepared.evidences,
                                    debugSnapshot = debugSnapshot,
                                )
                            } else {
                                msg
                            }
                        },
                    )
                }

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

                promptExecutor.executeStreaming(
                    prompt = koogPrompt,
                    model = LlamatikModels.MiniCPM5_2B,
                    tools = emptyList(),
                ).collect { frame ->
                    when (frame) {
                        is StreamFrame.TextDelta -> appendDeltaToAssistant(
                            assistantMsgId,
                            frame.text,
                        )

                        is StreamFrame.ReasoningDelta -> {
                            frame.text?.let { appendDeltaToAssistant(assistantMsgId, it) }
                        }

                        else -> Unit
                    }
                }
            } catch (_: CancellationException) {
                wasCancelled = true
                hadRuntimeError = true
                runtimeErrorMsg = "已取消生成"
            } catch (e: Throwable) {
                hadRuntimeError = true
                runtimeErrorMsg = e.message ?: e::class.simpleName ?: "未知错误"
            } finally {
                val turn = preparedTurn
                if (turn != null && turn.disambiguationOptions.isEmpty() && turn.evidences.isNotEmpty()) {
                    finalizeAssistantVerification(
                        assistantId = assistantMsgId,
                        evidences = turn.evidences,
                        hadRuntimeError = hadRuntimeError,
                        runtimeErrorMsg = runtimeErrorMsg,
                    )
                } else if (wasCancelled || hadRuntimeError) {
                    _uiState.update { state ->
                        state.copy(
                            isGenerating = false,
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantMsgId && runtimeErrorMsg != null && msg.content.isBlank()) {
                                    msg.copy(
                                        verificationStatus = WikiReplyVerificationStatus.FALLBACK_ON_ERROR,
                                        verificationNote = runtimeErrorMsg,
                                    )
                                } else {
                                    msg
                                }
                            },
                        )
                    }
                }
                _uiState.update { it.copy(isGenerating = false) }
            }
        }
    }

    private fun finalizeAssistantVerification(
        assistantId: Long,
        evidences: List<WikiEvidenceItem>,
        hadRuntimeError: Boolean,
        runtimeErrorMsg: String?,
    ) {
        _uiState.update { state ->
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
                        debugSnapshot = msg.debugSnapshot?.copy(
                            verificationSummary = "${verified.status.labelZh}" +
                                    (verified.invalidEvidenceRefs.takeIf { it.isNotEmpty() }
                                        ?.let { "（越界: ${it.joinToString(",")}）" } ?: ""),
                            rawModelOutput = msg.content,
                        ),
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

    fun cancelGeneration() {
        generationJob?.cancel()
        onCancelNativeGeneration()
    }

    override fun onCleared() {
        contextJob?.cancel()
        generationJob?.cancel()
        onCancelNativeGeneration()
    }

    private fun appendDeltaToAssistant(assistantId: Long, delta: String) {
        if (delta.isEmpty()) return
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { msg ->
                    if (msg.id == assistantId) {
                        msg.copy(content = msg.content + delta)
                    } else {
                        msg
                    }
                },
            )
        }
    }

    companion object {
        private const val MAX_QUESTION_CHARS = 300
    }
}
