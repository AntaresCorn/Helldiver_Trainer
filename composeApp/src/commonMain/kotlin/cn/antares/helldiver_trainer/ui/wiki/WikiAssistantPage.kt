package cn.antares.helldiver_trainer.ui.wiki

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.antares.helldiver_trainer.NavRoute
import cn.antares.helldiver_trainer.ai.ChatMessage
import cn.antares.helldiver_trainer.ai.ChatRole
import cn.antares.helldiver_trainer.ai.LocalModelManager
import cn.antares.helldiver_trainer.ai.LocalModelState
import cn.antares.helldiver_trainer.ai.ModelDownloadStatus
import cn.antares.helldiver_trainer.ai.ModelLoadStatus
import cn.antares.helldiver_trainer.ai.WikiAssistantSessionManager
import cn.antares.helldiver_trainer.bridge.PlatformBackHandler
import cn.antares.helldiver_trainer.data.wiki.assistant.DisambiguationOption
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiQuestionContext
import cn.antares.helldiver_trainer.ui.LocalNavController
import cn.antares.helldiver_trainer.util.widget.SuperButton
import cn.antares.helldiver_trainer.util.widget.SuperCircleButton
import cn.antares.helldiver_trainer.util.widget.SuperScaffoldTopBar
import org.koin.compose.koinInject

/**
 * 资料库正式 AI 多轮问答页面。
 * 复用 [WikiAssistantSessionManager] 中的对话与本地模型挂载状态，支持证据验真、消歧点选与条目回跳。
 */
@Composable
fun WikiAssistantPage(
    onNavigateToSettings: () -> Unit,
    sessionManager: WikiAssistantSessionManager = koinInject(),
    localModelManager: LocalModelManager = koinInject(),
) {
    val navController = LocalNavController.current
    val sessionState by sessionManager.state.collectAsState()
    val localModelState by localModelManager.state.collectAsState()
    var inputText by rememberSaveable { mutableStateOf("") }
    val keyboardController = LocalSoftwareKeyboardController.current

    val navigateBack: () -> Unit = {
        navController.navigateUp()
    }

    PlatformBackHandler(enabled = true, onBack = navigateBack)

    val onOpenWikiEntry: (String, String?) -> Unit = { entryId, partId ->
        navController.navigate(
            NavRoute.RouteList.Wiki(
                initialEntryId = entryId,
                initialPartId = partId,
            ),
        ) {
            launchSingleTop = true
        }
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

    val lastMessageLength = sessionState.messages.lastOrNull()?.content?.length ?: 0
    LaunchedEffect(sessionState.messages.size) {
        if (sessionState.messages.isNotEmpty()) {
            shouldAutoScroll = true
            listState.animateScrollToItem(sessionState.messages.size)
        }
    }
    LaunchedEffect(lastMessageLength, sessionState.isGenerating) {
        if (sessionState.messages.isNotEmpty() &&
            shouldAutoScroll &&
            !listState.isScrollInProgress
        ) {
            listState.scrollToItem(sessionState.messages.size)
        }
    }

    val submitInput: () -> Unit = {
        val trimmed = inputText.trim()
        if (trimmed.isNotEmpty() &&
            localModelState.status == ModelLoadStatus.LOADED &&
            !sessionState.isGenerating
        ) {
            keyboardController?.hide()
            sessionManager.sendFollowUp(trimmed)
            inputText = ""
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    navigateBack()
                    true
                } else {
                    false
                }
            },
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize().padding(top = 20.dp, start = 20.dp, end = 20.dp),
            topBar = {
                SuperScaffoldTopBar(
                    title = "资料库问答",
                    onBack = navigateBack,
                ) {
                    if (sessionState.messages.isNotEmpty() && !sessionState.isGenerating) {
                        SuperCircleButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = "清空对话",
                            onClick = sessionManager::clearSession,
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
                if (localModelState.status != ModelLoadStatus.LOADED) {
                    val isModelDownloaded = remember(localModelState) {
                        localModelManager.isModelDownloaded()
                    }
                    ModelMountStatusBanner(
                        localModelState = localModelState,
                        isModelDownloaded = isModelDownloaded,
                        onNavigateToSettings = onNavigateToSettings,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

                val activeContext = sessionState.activeContext
                if (activeContext != null) {
                    ActiveContextBanner(
                        context = activeContext,
                        onClear = sessionManager::clearContext,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                sessionState.wikiInitError?.let { errorMsg ->
                    Text(
                        text = "资料库索引异常：$errorMsg",
                        color = Color(0xFFFF8A80),
                        fontSize = 12.sp,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    if (sessionState.messages.isEmpty()) {
                        Text(
                            text = "在下方输入问题，基于离线资料库继续提问。",
                            color = Color.LightGray,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 16.dp),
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
                                items = sessionState.messages,
                                key = { _, item -> item.id },
                            ) { index, message ->
                                val isStreamingLast =
                                    sessionState.isGenerating &&
                                            index == sessionState.messages.lastIndex
                                AssistantChatBubble(
                                    message = message,
                                    isStreaming = isStreamingLast,
                                    onSelectDisambiguation = { option ->
                                        sessionManager.selectDisambiguationOption(
                                            messageId = message.id,
                                            option = option,
                                        )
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
                    val inputEnabled =
                        localModelState.status == ModelLoadStatus.LOADED && !sessionState.isGenerating
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier
                            .weight(1f)
                            .onPreviewKeyEvent { event ->
                                if (
                                    event.type == KeyEventType.KeyDown &&
                                    (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                                    !event.isShiftPressed
                                ) {
                                    submitInput()
                                    true
                                } else {
                                    false
                                }
                            },
                        placeholder = {
                            Text(
                                text = "输入追问内容...",
                                color = Color.LightGray,
                                fontSize = 13.sp,
                            )
                        },
                        enabled = inputEnabled,
                        singleLine = false,
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitInput() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = WikiCardBg,
                            unfocusedContainerColor = WikiCardBg,
                            disabledContainerColor = WikiCardBg.copy(alpha = 0.6f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            disabledTextColor = Color.LightGray,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = WikiBorderColor,
                            disabledBorderColor = WikiBorderColor.copy(alpha = 0.5f),
                            cursorColor = MaterialTheme.colorScheme.primary,
                        ),
                        shape = RoundedCornerShape(10.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    if (sessionState.isGenerating) {
                        OutlinedButton(
                            onClick = sessionManager::cancelGeneration,
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = WikiCardBg,
                                contentColor = MaterialTheme.colorScheme.primary,
                            ),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "停止", fontSize = 14.sp)
                        }
                    } else {
                        SuperButton(
                            text = "发送",
                            icon = Icons.AutoMirrored.Rounded.Send,
                            enable = localModelState.status == ModelLoadStatus.LOADED &&
                                    inputText.isNotBlank(),
                            onClick = submitInput,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelMountStatusBanner(
    localModelState: LocalModelState,
    isModelDownloaded: Boolean,
    onNavigateToSettings: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val (showProgress, message, actionText) = when {
        localModelState.downloadStatus == ModelDownloadStatus.DOWNLOADING -> {
            val totalBytes = localModelState.totalBytes.takeIf { it > 0L }
                ?: localModelState.downloadingSpec?.sizeBytes
                ?: localModelState.recommendedSpec.sizeBytes
            val percent = if (totalBytes > 0L) {
                ((localModelState.downloadedBytes.coerceIn(0L, totalBytes) * 100L) / totalBytes)
                    .toInt()
                    .coerceIn(0, 100)
            } else {
                0
            }
            Triple(true, "本地模型正在下载（$percent%）...", "查看进度")
        }

        localModelState.downloadStatus == ModelDownloadStatus.VERIFYING -> {
            Triple(true, "本地模型正在校验完整性...", "查看进度")
        }

        !isModelDownloaded -> {
            Triple(false, "尚未下载本地离线模型，请前往设置页下载后再使用 AI 问答", "前往设置")
        }

        localModelState.status == ModelLoadStatus.LOADING -> {
            Triple(true, "本地模型正在挂载中，完成后即可继续提问...", null)
        }

        else -> {
            Triple(false, "本地模型尚未挂载，请前往设置页开启“挂载本地模型”", "前往设置")
        }
    }

    WikiSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showProgress) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = primary,
                )
            }
            Text(
                text = message,
                color = if (showProgress) Color.LightGray else Color.White,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            if (actionText != null) {
                SuperButton(
                    text = actionText,
                    icon = Icons.Rounded.Settings,
                    onClick = onNavigateToSettings,
                )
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
        color = WikiPanelBg,
        border = BorderStroke(1.dp, WikiBorderColor),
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
                color = Color.LightGray,
                fontSize = 12.sp,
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
                    tint = Color.LightGray,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun AssistantChatBubble(
    message: ChatMessage,
    isStreaming: Boolean,
    onSelectDisambiguation: (DisambiguationOption) -> Unit,
    onOpenWikiEntry: (String, String?) -> Unit,
) {
    val isUser = message.role == ChatRole.USER
    val primary = MaterialTheme.colorScheme.primary
    val containerColor = if (isUser) primary.copy(alpha = 0.14f) else WikiCardBg
    val border = if (isUser) {
        BorderStroke(1.dp, primary.copy(alpha = 0.55f))
    } else {
        BorderStroke(1.dp, WikiBorderColor)
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Surface(
            color = containerColor,
            contentColor = Color.White,
            shape = RoundedCornerShape(12.dp),
            border = border,
            modifier = Modifier.widthIn(max = 560.dp),
        ) {
            if (isUser) {
                Text(
                    text = message.content,
                    color = Color.White,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            } else {
                AssistantMessageBody(
                    message = message,
                    isStreaming = isStreaming,
                    onSelectDisambiguation = onSelectDisambiguation,
                    onOpenWikiEntry = onOpenWikiEntry,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
    }
}
