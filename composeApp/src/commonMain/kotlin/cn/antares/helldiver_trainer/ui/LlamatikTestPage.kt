package cn.antares.helldiver_trainer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.antares.helldiver_trainer.NavRoute
import cn.antares.helldiver_trainer.bridge.DEFAULT_LLAMATIK_MODEL_FILE
import cn.antares.helldiver_trainer.data.wiki.assistant.AssistantDebugSnapshot
import cn.antares.helldiver_trainer.data.wiki.assistant.DisambiguationOption
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantCard
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiQuestionContext
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerificationStatus
import cn.antares.helldiver_trainer.ui.wiki.DirectionArrowRow
import cn.antares.helldiver_trainer.ui.wiki.WikiIconBadge
import cn.antares.helldiver_trainer.ui.wiki.WikiKindBadge
import cn.antares.helldiver_trainer.ui.wiki.WikiSurfaceCard
import cn.antares.helldiver_trainer.util.widget.SuperCircleButton
import cn.antares.helldiver_trainer.util.widget.SuperScaffoldTopBar
import cn.antares.helldiver_trainer.viewmodel.ChatMessage
import cn.antares.helldiver_trainer.viewmodel.ChatRole
import cn.antares.helldiver_trainer.viewmodel.LlamatikTestUiState
import cn.antares.helldiver_trainer.viewmodel.LlamatikTestViewModel
import cn.antares.helldiver_trainer.viewmodel.ModelLoadStatus
import cn.antares.helldiver_trainer.viewmodel.WikiReplyPayload
import cn.antares.helldiver_trainer.viewmodel.parseAssistantOutput
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun LlamatikTestPage(
    initialEntryId: String? = null,
    initialPartId: String? = null,
    initialPartState: String? = null,
    initialGoal: String? = null,
    vm: LlamatikTestViewModel = koinViewModel(),
) {
    val navController = LocalNavController.current
    val uiState by vm.uiState.collectAsState()

    LaunchedEffect(initialEntryId, initialPartId, initialPartState, initialGoal) {
        vm.applyIncomingContext(
            entryId = initialEntryId,
            partId = initialPartId,
            partState = initialPartState,
            goal = initialGoal,
        )
    }

    val onOpenWikiEntry: (String, String?) -> Unit = { entryId, partId ->
        navController.navigate(
            NavRoute.RouteList.Wiki(
                initialEntryId = entryId,
                initialPartId = partId,
            ),
        )
    }
    val listState = rememberLazyListState()
    var shouldAutoScroll by remember { mutableStateOf(true) }
    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f) {
                    shouldAutoScroll = false
                } else if (available.y < 0f && !listState.canScrollForward) {
                    shouldAutoScroll = true
                }
                return Offset.Zero
            }
        }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress && !listState.canScrollForward) {
            shouldAutoScroll = true
        }
    }

    val lastMessageLength = uiState.messages.lastOrNull()?.content?.length ?: 0
    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            shouldAutoScroll = true
            listState.animateScrollToItem(uiState.messages.size)
        }
    }
    LaunchedEffect(lastMessageLength) {
        if (uiState.messages.isNotEmpty() && shouldAutoScroll && !listState.isScrollInProgress) {
            listState.scrollToItem(uiState.messages.size)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().padding(top = 20.dp, start = 20.dp, end = 20.dp),
        topBar = {
            SuperScaffoldTopBar(title = "Llamatik 测试") {
                if (uiState.messages.isNotEmpty() && !uiState.isGenerating) {
                    SuperCircleButton(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = "清空对话",
                        onClick = vm::clearMessages,
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(vertical = 12.dp),
        ) {
            ModelControlCard(
                uiState = uiState,
                onLoadClick = vm::loadModel,
                onUnloadClick = vm::unloadModel,
                onRequestPermissionClick = vm::requestPermission,
            )

            val activeContext = uiState.activeContext
            if (activeContext != null) {
                Spacer(modifier = Modifier.height(8.dp))
                ActiveContextBanner(
                    context = activeContext,
                    onClear = vm::clearContext,
                )
            }

            if (uiState.wikiInitError != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "资料库索引异常：${uiState.wikiInitError}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (uiState.messages.isEmpty()) {
                    Text(
                        text = "请先点击上方「加载模型」手动加载本地模型，加载完成后在下方输入文字开始对话。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp),
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(nestedScrollConnection),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.messages,
                            key = { _, item -> item.id },
                        ) { index, message ->
                            val isStreamingLast =
                                uiState.isGenerating && index == uiState.messages.lastIndex
                            ChatMessageBubble(
                                message = message,
                                isStreaming = isStreamingLast,
                                onSelectDisambiguation = { option ->
                                    vm.selectDisambiguationOption(message.id, option)
                                },
                                onOpenWikiEntry = onOpenWikiEntry,
                            )
                        }
                        item(key = "chat_bottom_anchor") {
                            Spacer(modifier = Modifier.height(1.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = uiState.inputText,
                    onValueChange = vm::updateInputText,
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            "输入对话内容...",
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    enabled = uiState.modelStatus == ModelLoadStatus.LOADED && !uiState.isGenerating,
                    maxLines = 4,
                )
                Spacer(modifier = Modifier.width(10.dp))
                if (uiState.isGenerating) {
                    OutlinedButton(onClick = vm::cancelGeneration) {
                        Text("停止")
                    }
                } else {
                    Button(
                        onClick = vm::sendMessage,
                        enabled = uiState.modelStatus == ModelLoadStatus.LOADED &&
                                uiState.inputText.isNotBlank(),
                    ) {
                        Text("发送")
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelControlCard(
    uiState: LlamatikTestUiState,
    onLoadClick: () -> Unit,
    onUnloadClick: () -> Unit,
    onRequestPermissionClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "模型: $DEFAULT_LLAMATIK_MODEL_FILE",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "路径: ${uiState.modelPath}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "状态: ${uiState.statusMessage}",
                style = MaterialTheme.typography.bodySmall,
                color = if (uiState.modelStatus == ModelLoadStatus.ERROR) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (uiState.modelStatus) {
                    ModelLoadStatus.LOADING -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp,
                        )
                        Text(
                            text = "加载中...",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    ModelLoadStatus.LOADED -> {
                        OutlinedButton(
                            onClick = onUnloadClick,
                            enabled = !uiState.isGenerating,
                        ) {
                            Text("卸载模型")
                        }
                    }

                    ModelLoadStatus.IDLE,
                    ModelLoadStatus.ERROR,
                        -> {
                        Button(onClick = onLoadClick) {
                            Text("加载模型")
                        }
                    }
                }

                if (uiState.needsStoragePermission) {
                    OutlinedButton(onClick = onRequestPermissionClick) {
                        Text("授予文件访问权限")
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveContextBanner(
    context: WikiQuestionContext,
    onClear: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val summary = buildString {
                append("当前提问上下文：")
                append(context.entryNameZh ?: context.entryId.orEmpty())
                if (!context.partNameZh.isNullOrBlank() || !context.partId.isNullOrBlank()) {
                    append(" · ").append(context.partNameZh ?: context.partId)
                }
                context.partState?.let { append("（${it.labelZh}）") }
                context.goal?.let { append(" · ${it.labelZh}") }
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Clear,
                    contentDescription = "清除上下文",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    isStreaming: Boolean,
    onSelectDisambiguation: (DisambiguationOption) -> Unit,
    onOpenWikiEntry: (String, String?) -> Unit,
) {
    val isUser = message.role == ChatRole.USER
    val containerColor = if (isUser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (isUser) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Surface(
            color = containerColor,
            contentColor = contentColor,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.widthIn(max = 560.dp),
        ) {
            if (isUser) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            } else {
                AssistantMessageContent(
                    message = message,
                    isStreaming = isStreaming,
                    onSelectDisambiguation = onSelectDisambiguation,
                    onOpenWikiEntry = onOpenWikiEntry,
                )
            }
        }
    }
}

@Composable
private fun AssistantMessageContent(
    message: ChatMessage,
    isStreaming: Boolean,
    onSelectDisambiguation: (DisambiguationOption) -> Unit,
    onOpenWikiEntry: (String, String?) -> Unit,
) {
    val rawContent = message.content
    val messageId = message.id
    val parsed = remember(rawContent, isStreaming) {
        parseAssistantOutput(rawContent, isStreaming)
    }

    var isThinkingExpanded by remember(messageId) { mutableStateOf(false) }
    var wasThinkingInProgress by remember(messageId) { mutableStateOf(parsed.isThinkingInProgress) }

    LaunchedEffect(parsed.isThinkingInProgress) {
        if (wasThinkingInProgress && !parsed.isThinkingInProgress) {
            isThinkingExpanded = false
        }
        wasThinkingInProgress = parsed.isThinkingInProgress
    }

    val hideUntrustedText =
        message.verificationStatus == WikiReplyVerificationStatus.DEGRADED_TO_CARDS ||
                message.verificationStatus == WikiReplyVerificationStatus.FALLBACK_ON_ERROR

    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (parsed.hasThinking) {
            ThinkingHeader(
                isThinkingInProgress = parsed.isThinkingInProgress,
                isExpanded = isThinkingExpanded,
                onToggle = { isThinkingExpanded = !isThinkingExpanded },
            )

            AnimatedVisibility(
                visible = isThinkingExpanded && (parsed.thinkingContent.isNotEmpty() || !parsed.isThinkingInProgress),
            ) {
                ThinkingContentBlock(
                    text = parsed.thinkingContent.ifEmpty { "（无思考内容）" },
                )
            }
        }

        if (message.disambiguationOptions.isNotEmpty()) {
            Text(
                text = message.content.ifBlank { "检测到多条近似资料，请点选具体条目：" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                message.disambiguationOptions.forEach { option ->
                    AssistChip(
                        onClick = { onSelectDisambiguation(option) },
                        label = {
                            Text("${option.nameZh} · ${option.subtitle}", fontSize = 12.sp)
                        },
                    )
                }
            }
        } else {
            if (!hideUntrustedText) {
                val displayPayload = parsed.wikiReply?.let { payload ->
                    val overrideAnswer = message.verifiedAnswer
                    if (!isStreaming && overrideAnswer != null) {
                        payload.copy(answer = overrideAnswer)
                    } else {
                        payload
                    }
                }
                if (displayPayload != null) {
                    if (parsed.hasThinking) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    WikiReplyContent(
                        payload = displayPayload,
                        validEvidenceRefs = message.validEvidenceRefs,
                        isStreaming = isStreaming,
                    )
                } else if (!isStreaming && message.verifiedAnswer != null) {
                    Text(
                        text = message.verifiedAnswer,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                } else if (parsed.replyContent.isNotEmpty()) {
                    if (parsed.hasThinking) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Text(
                        text = parsed.replyContent,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            if (message.verificationStatus != null) {
                Spacer(modifier = Modifier.height(6.dp))
                VerificationStatusBadge(
                    status = message.verificationStatus,
                    note = message.verificationNote,
                )
            }

            if (message.cards.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    message.cards.forEach { card ->
                        AssistantWikiCardView(
                            card = card,
                            onOpenWikiEntry = onOpenWikiEntry,
                        )
                    }
                }
            }
        }

        message.debugSnapshot?.let { snapshot ->
            Spacer(modifier = Modifier.height(8.dp))
            DebugSnapshotAccordion(
                messageId = messageId,
                snapshot = snapshot,
            )
        }
    }
}

@Composable
private fun VerificationStatusBadge(
    status: WikiReplyVerificationStatus,
    note: String?,
) {
    val isWarning = status == WikiReplyVerificationStatus.DEGRADED_TO_CARDS ||
            status == WikiReplyVerificationStatus.FALLBACK_ON_ERROR ||
            status == WikiReplyVerificationStatus.PARTIAL_DEGRADED
    val containerColor = if (isWarning) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
    }
    val textColor = if (isWarning) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
    ) {
        Text(
            text = note ?: status.labelZh,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun AssistantWikiCardView(
    card: WikiAssistantCard,
    onOpenWikiEntry: (String, String?) -> Unit,
) {
    when (card) {
        is WikiAssistantCard.StratagemDirectionCard -> {
            WikiSurfaceCard(
                onClick = { onOpenWikiEntry(card.entryId, null) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WikiIconBadge(
                        iconKey = card.iconKey,
                        kind = cn.antares.helldiver_trainer.data.wiki.model.WikiKind.STRATAGEM,
                        size = 40.dp,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = card.nameZh,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            WikiKindBadge(
                                kind = cn.antares.helldiver_trainer.data.wiki.model.WikiKind.STRATAGEM,
                                extraLabel = card.categoryLabel,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        DirectionArrowRow(directions = card.directions, arrowSize = 18.dp)
                    }
                }
            }
        }

        is WikiAssistantCard.EntryAttributeCard -> {
            WikiSurfaceCard(
                onClick = { onOpenWikiEntry(card.entryId, null) },
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WikiIconBadge(iconKey = card.iconKey, kind = card.kind, size = 36.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = card.nameZh,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            Text(
                                text = card.subtitle,
                                color = Color.LightGray,
                                fontSize = 11.sp,
                            )
                        }
                        WikiKindBadge(kind = card.kind)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    card.facts.forEach { (label, value) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(text = label, color = Color.LightGray, fontSize = 12.sp)
                            Text(
                                text = value,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    card.verifiedPatch?.let { patch ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "核验补丁：$patch",
                            color = Color.LightGray,
                            fontSize = 10.sp,
                        )
                    }
                }
            }
        }

        is WikiAssistantCard.ComparisonCard -> {
            WikiSurfaceCard {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = card.leftNameZh,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier.clickable {
                                onOpenWikiEntry(
                                    card.leftEntryId,
                                    null,
                                )
                            },
                        )
                        Text(text = "VS", color = Color.LightGray, fontSize = 12.sp)
                        Text(
                            text = card.rightNameZh,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier.clickable {
                                onOpenWikiEntry(
                                    card.rightEntryId,
                                    null,
                                )
                            },
                        )
                    }
                    Text(
                        text = "${card.leftConfigLabel}  vs  ${card.rightConfigLabel}",
                        color = Color.LightGray,
                        fontSize = 11.sp,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    card.rows.forEach { row ->
                        Column(modifier = Modifier.padding(vertical = 3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(text = row.labelZh, color = Color.LightGray, fontSize = 12.sp)
                                Text(
                                    text = "${row.leftValue} / ${row.rightValue}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Text(
                                text = "差值：${row.diffDisplay}",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 11.sp,
                            )
                        }
                    }
                    val patchLine = if (card.patchMismatch) {
                        "补丁提示：${card.leftPatch ?: "待核验"} vs ${card.rightPatch ?: "待核验"}"
                    } else {
                        "核验补丁：${card.leftPatch ?: "待核验"}"
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = patchLine, color = Color.LightGray, fontSize = 10.sp)
                }
            }
        }

        is WikiAssistantCard.MatchupRecommendationCard -> {
            WikiSurfaceCard(
                onClick = { onOpenWikiEntry(card.enemyId, card.partId) },
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                    Text(
                        text = "${card.enemyNameZh} · ${card.partNameZh}（${card.partStateLabel}）",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                    Text(
                        text = "${card.goalLabel} · 补丁 ${card.targetPatch}",
                        color = Color.LightGray,
                        fontSize = 11.sp,
                    )
                    card.blockedNotice?.let { notice ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = notice,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp,
                        )
                    }
                    card.matchupSummary?.let { summary ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = summary,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                        )
                    }
                    if (card.items.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        card.items.forEach { item ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenWikiEntry(item.entryId, null) }
                                    .padding(vertical = 3.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${if (item.isCurated) "[推荐] " else ""}${item.weaponNameZh}",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                    )
                                    Text(
                                        text = item.verdictLabel,
                                        color = Color.White,
                                        fontSize = 11.sp,
                                    )
                                }
                                Text(
                                    text = "${item.configLabel}：${item.reasonZh}",
                                    color = Color.LightGray,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }
        }

        is WikiAssistantCard.CandidateEntryCard -> {
            WikiSurfaceCard(
                onClick = { onOpenWikiEntry(card.entryId, null) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WikiIconBadge(iconKey = card.iconKey, kind = card.kind, size = 36.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = card.nameZh,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                        card.summary?.let {
                            Text(text = it, color = Color.LightGray, fontSize = 11.sp)
                        }
                    }
                    WikiKindBadge(kind = card.kind)
                }
            }
        }
    }
}

@Composable
private fun DebugSnapshotAccordion(
    messageId: Long,
    snapshot: AssistantDebugSnapshot,
) {
    var expanded by remember(messageId) { mutableStateOf(false) }
    Column {
        Text(
            text = if (expanded) "收起调试信息 ▲" else "查看调试信息（${snapshot.intent.labelZh}）▼",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            modifier = Modifier
                .clickable { expanded = !expanded }
                .padding(vertical = 2.dp),
        )
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .background(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(6.dp),
                    )
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "意图: ${snapshot.intent.labelZh} | 绑定来源: ${snapshot.bindingSource} | 历史轮数: ${snapshot.trimmedHistoryTurns}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (snapshot.resolvedEntryIds.isNotEmpty()) {
                    Text(
                        text = "绑定条目: ${snapshot.resolvedEntryIds.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (snapshot.fuzzyMatches.isNotEmpty()) {
                    Text(
                        text = "模糊召回: ${snapshot.fuzzyMatches.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                snapshot.verificationSummary?.let { summary ->
                    Text(
                        text = "验真结果: $summary",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (snapshot.evidenceBlockText.isNotEmpty()) {
                    Text(
                        text = snapshot.evidenceBlockText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    )
                }
                if (snapshot.rawModelOutput.isNotEmpty()) {
                    Text(
                        text = "模型原始输出: ${snapshot.rawModelOutput}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WikiReplyContent(
    payload: WikiReplyPayload,
    validEvidenceRefs: List<String>,
    isStreaming: Boolean,
) {
    if (payload.answer.isNotEmpty()) {
        Text(
            text = payload.answer,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    } else if (isStreaming) {
        Text(
            text = "生成回复中...",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        )
    }

    val displayRefs =
        if (validEvidenceRefs.isNotEmpty()) validEvidenceRefs else payload.evidenceRefs
    if (payload.found != null || displayRefs.isNotEmpty() || payload.keywords.isNotEmpty()) {
        if (payload.answer.isNotEmpty() || isStreaming) {
            Spacer(modifier = Modifier.height(8.dp))
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            payload.found?.let { found ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (found) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                    },
                ) {
                    Text(
                        text = if (found) "命中知识库" else "未命中知识库",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (found) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            displayRefs.forEach { ref ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                ) {
                    Text(
                        text = "[$ref]",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            payload.keywords.forEach { keyword ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = "#$keyword",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ThinkingContentBlock(text: String) {
    Row(
        modifier = Modifier
            .padding(start = 6.dp, top = 6.dp, bottom = 2.dp)
            .height(IntrinsicSize.Min),
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(1.dp),
                ),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        )
    }
}

@Composable
private fun ThinkingHeader(
    isThinkingInProgress: Boolean,
    isExpanded: Boolean,
    onToggle: () -> Unit,
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
    )
    var dotCount by remember { mutableIntStateOf(1) }

    LaunchedEffect(isThinkingInProgress) {
        if (isThinkingInProgress) {
            while (true) {
                delay(350L.milliseconds)
                dotCount = (dotCount % 3) + 1
            }
        }
    }

    val headerColor = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = Modifier
            .clickable(onClick = onToggle)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isThinkingInProgress) {
            Text(
                text = "思考中",
                style = MaterialTheme.typography.labelMedium,
                color = headerColor,
            )
            Text(
                text = ".".repeat(dotCount),
                style = MaterialTheme.typography.labelMedium,
                color = headerColor,
                modifier = Modifier.width(18.dp),
            )
        } else {
            Text(
                text = "思考完成",
                style = MaterialTheme.typography.labelMedium,
                color = headerColor,
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = if (isExpanded) "收起思考过程" else "展开思考过程",
            tint = headerColor,
            modifier = Modifier
                .size(18.dp)
                .rotate(arrowRotation),
        )
    }
}
