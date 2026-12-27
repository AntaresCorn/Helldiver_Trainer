package cn.antares.helldiver_trainer.ui.wiki

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.antares.helldiver_trainer.ai.ChatMessage
import cn.antares.helldiver_trainer.data.wiki.assistant.DisambiguationOption
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantCard
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyPayload
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerificationStatus
import cn.antares.helldiver_trainer.data.wiki.assistant.parseAssistantOutput
import cn.antares.helldiver_trainer.data.wiki.model.WikiKind
import cn.antares.helldiver_trainer.util.widget.SuperButton
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

private val WarningTintColor = Color(0xFFFF8A80)

/**
 * 资料库搜索结果上方展示的 AI 概览卡片，视觉上通过主题黄色细边框与普通检索结果区分。
 */
@Composable
fun WikiSearchAiOverviewCard(
    query: String,
    message: ChatMessage,
    isStreaming: Boolean,
    onSelectDisambiguation: (DisambiguationOption) -> Unit,
    onOpenWikiEntry: (String, String?) -> Unit,
    onStopGenerating: () -> Unit,
    onDismiss: () -> Unit,
    onContinueQuery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = WikiCardBg,
        border = BorderStroke(1.dp, primary.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "AI 概览",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (isStreaming || message.waitingForModelMount) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = primary,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (isStreaming) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = WikiPanelBg,
                            border = BorderStroke(1.dp, primary.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onStopGenerating),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = null,
                                    tint = primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "停止",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭 AI 概览",
                            tint = Color.LightGray,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (query.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "“$query”",
                    color = Color.LightGray,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            AssistantMessageBody(
                message = message,
                isStreaming = isStreaming,
                onSelectDisambiguation = onSelectDisambiguation,
                onOpenWikiEntry = onOpenWikiEntry,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = WikiBorderColor)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                SuperButton(
                    text = "继续查询",
                    icon = Icons.AutoMirrored.Rounded.Chat,
                    onClick = onContinueQuery,
                )
            }
        }
    }
}

/**
 * 资料库 AI 助手消息正文，同时供搜索结果 AI 概览卡片与正式问答页气泡复用。
 */
@Composable
fun AssistantMessageBody(
    message: ChatMessage,
    isStreaming: Boolean,
    onSelectDisambiguation: (DisambiguationOption) -> Unit,
    onOpenWikiEntry: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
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

    Column(modifier = modifier) {
        if (message.waitingForModelMount) {
            WaitingForModelMountNotice()
            if (message.cards.isNotEmpty() || parsed.hasThinking || message.disambiguationOptions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        if (parsed.hasThinking) {
            ThinkingHeader(
                isThinkingInProgress = parsed.isThinkingInProgress,
                isExpanded = isThinkingExpanded,
                onToggle = { isThinkingExpanded = !isThinkingExpanded },
            )

            AnimatedVisibility(
                visible = isThinkingExpanded &&
                        (parsed.thinkingContent.isNotEmpty() || !parsed.isThinkingInProgress),
            ) {
                ThinkingContentBlock(
                    text = parsed.thinkingContent.ifEmpty { "（无思考内容）" },
                )
            }
        }

        if (message.disambiguationOptions.isNotEmpty()) {
            if (parsed.hasThinking) {
                Spacer(modifier = Modifier.height(8.dp))
            }
            Text(
                text = message.content.ifBlank { "检测到多条近似资料，请点选具体条目：" },
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                message.disambiguationOptions.forEach { option ->
                    DisambiguationOptionChip(
                        option = option,
                        onClick = { onSelectDisambiguation(option) },
                    )
                }
            }
        } else {
            var hasBodyContent = false
            if (isStreaming) {
                if (!parsed.isThinkingInProgress) {
                    if (parsed.hasThinking) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Text(
                        text = "正在生成回答...",
                        color = Color.LightGray,
                        fontSize = 13.sp,
                    )
                    hasBodyContent = true
                }
            } else if (!hideUntrustedText) {
                val displayPayload = parsed.wikiReply?.let { payload ->
                    val overrideAnswer = message.verifiedAnswer
                    if (overrideAnswer != null) {
                        payload.copy(answer = overrideAnswer)
                    } else {
                        payload
                    }
                }
                when {
                    displayPayload != null -> {
                        if (parsed.hasThinking) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        WikiReplyContent(
                            payload = displayPayload,
                            validEvidenceRefs = message.validEvidenceRefs,
                        )
                        hasBodyContent = true
                    }

                    message.verifiedAnswer != null -> {
                        if (parsed.hasThinking) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        Text(
                            text = message.verifiedAnswer,
                            color = Color.White,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                        hasBodyContent = true
                    }

                    parsed.replyContent.isNotEmpty() -> {
                        if (parsed.hasThinking) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        Text(
                            text = parsed.replyContent,
                            color = Color.White,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                        hasBodyContent = true
                    }
                }
            }

            if (!isStreaming &&
                !hasBodyContent &&
                message.cards.isEmpty() &&
                !message.waitingForModelMount &&
                !message.verificationNote.isNullOrBlank()
            ) {
                Text(
                    text = message.verificationNote,
                    color = WarningTintColor,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                hasBodyContent = true
            }

            if (message.cards.isNotEmpty()) {
                if (hasBodyContent || parsed.hasThinking) {
                    Spacer(modifier = Modifier.height(8.dp))
                }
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
    }
}

@Composable
private fun WaitingForModelMountNotice() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = WikiPanelBg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "本地模型正在挂载中，挂载完成后将自动生成回答...",
                color = Color.LightGray,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DisambiguationOptionChip(
    option: DisambiguationOption,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(WikiPanelBg)
            .border(1.dp, WikiBorderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = "${option.nameZh} · ${option.subtitle}",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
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
                        kind = WikiKind.STRATAGEM,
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
                                kind = WikiKind.STRATAGEM,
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
                                onOpenWikiEntry(card.leftEntryId, null)
                            },
                        )
                        Text(text = "VS", color = Color.LightGray, fontSize = 12.sp)
                        Text(
                            text = card.rightNameZh,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier.clickable {
                                onOpenWikiEntry(card.rightEntryId, null)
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
                            color = WarningTintColor,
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
private fun WikiReplyContent(
    payload: WikiReplyPayload,
    validEvidenceRefs: List<String>,
) {
    val primary = MaterialTheme.colorScheme.primary
    if (payload.answer.isNotEmpty()) {
        Text(
            text = payload.answer,
            color = Color.White,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }

    val displayRefs =
        if (validEvidenceRefs.isNotEmpty()) validEvidenceRefs else payload.evidenceRefs
    val showFoundChip = payload.found == true
    if (showFoundChip || displayRefs.isNotEmpty() || payload.keywords.isNotEmpty()) {
        if (payload.answer.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showFoundChip) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, primary.copy(alpha = 0.45f)),
                ) {
                    Text(
                        text = "命中知识库",
                        color = primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            displayRefs.forEach { ref ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = primary.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, primary.copy(alpha = 0.5f)),
                ) {
                    Text(
                        text = "[$ref]",
                        color = primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            payload.keywords.forEach { keyword ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = WikiPanelBg,
                    border = BorderStroke(1.dp, WikiBorderColor),
                ) {
                    Text(
                        text = "#$keyword",
                        color = Color.LightGray,
                        fontSize = 11.sp,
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
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(1.dp),
                ),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            color = Color.LightGray,
            fontSize = 12.sp,
            lineHeight = 17.sp,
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

    val headerColor = Color.LightGray

    Row(
        modifier = Modifier
            .clickable(onClick = onToggle)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isThinkingInProgress) {
            Text(
                text = "思考中",
                color = headerColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = ".".repeat(dotCount),
                color = headerColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.width(18.dp),
            )
        } else {
            Text(
                text = "思考完成",
                color = headerColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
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
