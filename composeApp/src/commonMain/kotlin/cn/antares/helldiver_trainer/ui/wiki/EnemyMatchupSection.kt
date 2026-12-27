package cn.antares.helldiver_trainer.ui.wiki

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.antares.helldiver_trainer.data.wiki.model.AttackOption
import cn.antares.helldiver_trainer.data.wiki.model.AttackRef
import cn.antares.helldiver_trainer.data.wiki.model.ComponentMatchupResult
import cn.antares.helldiver_trainer.data.wiki.model.ConflictStatus
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartDetail
import cn.antares.helldiver_trainer.data.wiki.model.MatchVerdict
import cn.antares.helldiver_trainer.data.wiki.model.MatchupEvaluation
import cn.antares.helldiver_trainer.data.wiki.model.PartRecommendationResult
import cn.antares.helldiver_trainer.data.wiki.model.RecommendationGoal
import cn.antares.helldiver_trainer.data.wiki.model.ViableWeaponRecommendation
import cn.antares.helldiver_trainer.data.wiki.model.formatDisplay
import cn.antares.helldiver_trainer.viewmodel.WikiLoadState
import kotlin.math.roundToInt

private const val INITIAL_VIABLE_WEAPON_COUNT = 3

/**
 * 合并部位推荐结果中的全部可用武器（含原实证条目对应的计算结果，防止隐藏编辑推荐后遗漏最优武器）并按穿透与单发伤害排序。
 */
private fun collectAllViableWeapons(
    result: PartRecommendationResult,
): List<ViableWeaponRecommendation> {
    val curatedAsViable = result.curatedRecommendations.mapNotNull { curated ->
        val eval = curated.evaluation ?: return@mapNotNull null
        val verdict = eval.ruleResult.overallVerdict
        if (verdict != MatchVerdict.PENETRATES && verdict != MatchVerdict.REDUCED) {
            return@mapNotNull null
        }
        ViableWeaponRecommendation(
            attackOption = curated.attackOption,
            evaluation = eval,
        )
    }
    if (curatedAsViable.isEmpty()) return result.otherViableWeapons
    val seen = HashSet<AttackRef>()
    return (curatedAsViable + result.otherViableWeapons)
        .filter { seen.add(it.attackOption.ref) }
        .sortedWith(
            compareBy(
                { if (it.evaluation.ruleResult.overallVerdict == MatchVerdict.PENETRATES) 0 else 1 },
                { -(it.evaluation.ruleResult.totalPartDamagePerShot ?: -1.0) },
                { it.attackOption.ownerNameZh },
                { it.attackOption.ref.entryId },
                { it.attackOption.ref.configId },
                { it.attackOption.ref.attackId },
            ),
        )
}

/**
 * 部位武器推荐区块：支持切换推荐目的、展示外甲遮挡提示；
 * 默认仅在方框内渲染前 3 条可用武器，点击展开后在方框内通过有界高度的 LazyColumn 按视口虚拟化动态加载其余条目。
 */
@Composable
fun PartRecommendationSection(
    selectedPart: EnemyPartDetail?,
    goal: RecommendationGoal,
    recommendationState: WikiLoadState<PartRecommendationResult>?,
    onSelectGoal: (RecommendationGoal) -> Unit,
    onOpenRecommendedAttack: (AttackRef) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val partResult = (recommendationState as? WikiLoadState.Content)?.value
    var expanded by remember(
        selectedPart?.partId,
        goal,
        partResult?.partRef,
        partResult?.partState,
    ) { mutableStateOf(false) }

    val allViableWeapons = remember(partResult) {
        partResult?.let(::collectAllViableWeapons).orEmpty()
    }
    val hasMore = allViableWeapons.size > INITIAL_VIABLE_WEAPON_COUNT

    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "部位武器推荐${selectedPart?.let { " · ${it.nameZh}" } ?: ""}",
                    color = primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RecommendationGoal.entries.forEach { item ->
                    WikiFilterChip(
                        label = item.labelZh,
                        selected = goal == item,
                        onClick = { onSelectGoal(item) },
                    )
                }
            }

            when (recommendationState) {
                null -> {
                    Text("请先选择部位", color = Color.LightGray, fontSize = 13.sp)
                }

                is WikiLoadState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            color = primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                is WikiLoadState.Error -> {
                    WikiErrorBox(
                        message = recommendationState.message,
                        showRetry = !recommendationState.isUnsupportedVersion,
                        onRetry = onRetry,
                    )
                }

                is WikiLoadState.Content -> {
                    val result = recommendationState.value
                    if (!result.blockedNoticeZh.isNullOrBlank()) {
                        WarningBanner(text = result.blockedNoticeZh)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (allViableWeapons.isNotEmpty()) {
                                "可用武器（共 ${allViableWeapons.size} 项）"
                            } else {
                                "可用武器"
                            },
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (expanded && hasMore) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { expanded = false }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "收起",
                                    color = primary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ExpandLess,
                                    contentDescription = "收起可用武器列表",
                                    tint = primary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    if (allViableWeapons.isEmpty()) {
                        Text(
                            text = "当前条件下暂无匹配武器",
                            color = Color.LightGray,
                            fontSize = 12.sp,
                        )
                    } else if (!expanded || !hasMore) {
                        allViableWeapons.take(INITIAL_VIABLE_WEAPON_COUNT).forEach { item ->
                            ViableWeaponCard(
                                item = item,
                                onClick = { onOpenRecommendedAttack(item.attackOption.ref) },
                            )
                        }
                        if (hasMore) {
                            ViableWeaponsToggleRow(
                                label = "展开其余 ${allViableWeapons.size - INITIAL_VIABLE_WEAPON_COUNT} 项可用武器",
                                expanded = false,
                                onClick = { expanded = true },
                            )
                        }
                    } else {
                        val listState = rememberLazyListState()
                        LaunchedEffect(
                            selectedPart?.partId,
                            goal,
                            partResult?.partRef,
                            partResult?.partState,
                        ) {
                            listState.scrollToItem(0, 0)
                        }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                                .verticalLazyScrollbar(
                                    state = listState,
                                    thumbColor = primary,
                                ),
                            contentPadding = PaddingValues(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(
                                items = allViableWeapons,
                                key = { item ->
                                    val ref = item.attackOption.ref
                                    "viable_weapon_${ref.entryId}_${ref.configId}_${ref.attackId}"
                                },
                            ) { item ->
                                ViableWeaponCard(
                                    item = item,
                                    onClick = { onOpenRecommendedAttack(item.attackOption.ref) },
                                )
                            }
                        }
                        ViableWeaponsToggleRow(
                            label = "收起至前 $INITIAL_VIABLE_WEAPON_COUNT 项",
                            expanded = true,
                            onClick = { expanded = false },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 跨平台竖向滚动条绘制修饰符（适用于 `LazyColumn`），在列表内容超出视口高度时于右侧绘制圆角轨道与滑块。
 */
private fun Modifier.verticalLazyScrollbar(
    state: LazyListState,
    thumbColor: Color,
    trackColor: Color = WikiBorderColor.copy(alpha = 0.45f),
): Modifier = drawWithContent {
    drawContent()
    val layoutInfo = state.layoutInfo
    val totalItems = layoutInfo.totalItemsCount
    val visibleItems = layoutInfo.visibleItemsInfo
    if (totalItems <= 0 || visibleItems.isEmpty()) return@drawWithContent

    val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat()
    if (viewportHeight <= 0f) return@drawWithContent

    val spacing = layoutInfo.mainAxisItemSpacing.toFloat()
    val avgItemHeight = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
    val itemStep = (avgItemHeight + spacing).coerceAtLeast(1f)
    val estimatedContentHeight = totalItems * itemStep - spacing
    if (estimatedContentHeight <= viewportHeight + 1f) return@drawWithContent

    val firstVisible = visibleItems.first()
    val scrollOffset = (firstVisible.index * itemStep - firstVisible.offset)
        .coerceIn(0f, (estimatedContentHeight - viewportHeight).coerceAtLeast(1f))
    val maxScroll = (estimatedContentHeight - viewportHeight).coerceAtLeast(1f)
    val progress = (scrollOffset / maxScroll).coerceIn(0f, 1f)

    val barWidthPx = 4.dp.toPx()
    val cornerRadiusPx = 2.dp.toPx()
    val minThumbPx = 24.dp.toPx()
    val thumbHeightPx = (size.height * (viewportHeight / estimatedContentHeight))
        .coerceIn(minThumbPx, size.height)
    val thumbTopPx = progress * (size.height - thumbHeightPx)
    val barLeftPx = size.width - barWidthPx

    drawRoundRect(
        color = trackColor,
        topLeft = Offset(barLeftPx, 0f),
        size = Size(barWidthPx, size.height),
        cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
    )
    drawRoundRect(
        color = thumbColor,
        topLeft = Offset(barLeftPx, thumbTopPx),
        size = Size(barWidthPx, thumbHeightPx),
        cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
    )
}

@Composable
private fun ViableWeaponsToggleRow(
    label: String,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(WikiPanelBg)
            .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = primary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = label,
            tint = primary,
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * 敌人与武器/战备对位分析器：支持选择任意可用攻击方式（含战备武器配置），展示分伤害组件推算、实测记录、待复核冲突提示与历史补丁记录。
 */
@Composable
fun EnemyMatchupAnalyzerSection(
    availableAttacks: List<AttackOption>,
    selectedAttackRef: AttackRef?,
    matchupState: WikiLoadState<MatchupEvaluation>?,
    onSelectAttack: (AttackRef) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    var dropdownExpanded by remember { mutableStateOf(false) }
    val selectedOption = remember(availableAttacks, selectedAttackRef) {
        availableAttacks.firstOrNull { it.ref == selectedAttackRef }
            ?: availableAttacks.firstOrNull()
    }

    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "武器对位分析",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )

            if (availableAttacks.isEmpty()) {
                Text("暂无可对比的武器攻击方式", color = Color.LightGray, fontSize = 13.sp)
            } else {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(WikiPanelBg)
                            .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
                            .clickable { dropdownExpanded = true }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedOption?.let {
                                    "${it.ownerNameZh} · ${it.attackNameZh}"
                                } ?: "选择武器或战备攻击方式",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (selectedOption != null) {
                                Text(
                                    text = "${selectedOption.ownerKind.labelZh} · ${selectedOption.configLabelZh}",
                                    color = Color.LightGray,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ArrowDropDown,
                            contentDescription = "展开武器列表",
                            tint = Color.LightGray,
                        )
                    }

                    DropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false },
                        modifier = Modifier.background(WikiPanelBg),
                    ) {
                        availableAttacks.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = "${option.ownerNameZh} · ${option.attackNameZh}",
                                            color = Color.White,
                                            fontSize = 13.sp,
                                        )
                                        Text(
                                            text = "${option.ownerKind.labelZh} · ${option.configLabelZh}",
                                            color = Color.LightGray,
                                            fontSize = 11.sp,
                                        )
                                    }
                                },
                                onClick = {
                                    dropdownExpanded = false
                                    onSelectAttack(option.ref)
                                },
                            )
                        }
                    }
                }
            }

            when (matchupState) {
                null -> Unit

                is WikiLoadState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = primary, modifier = Modifier.size(28.dp))
                    }
                }

                is WikiLoadState.Error -> {
                    WikiErrorBox(
                        message = matchupState.message,
                        showRetry = !matchupState.isUnsupportedVersion,
                        onRetry = onRetry,
                    )
                }

                is WikiLoadState.Content -> {
                    val eval = matchupState.value
                    val rule = eval.ruleResult

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusTag(
                            text = rule.overallVerdict.labelZh,
                            tint = verdictColor(rule.overallVerdict, primary),
                        )
                        StatusTag(text = "规则推算", tint = Color(0xFF64B5F6))
                        if (eval.matchedEvidences.isNotEmpty()) {
                            StatusTag(text = "实测记录", tint = Color(0xFF81C784))
                        }
                        if (rule.overallVerdict == MatchVerdict.UNKNOWN || rule.missingReasons.isNotEmpty()) {
                            StatusTag(text = "待核验", tint = Color(0xFFFFB74D))
                        }
                    }

                    if (eval.conflictStatus == ConflictStatus.NEEDS_REVIEW) {
                        val evidenceVerdict =
                            eval.matchedEvidences.firstOrNull()?.verdict?.labelZh ?: "未知"
                        WarningBanner(
                            text = buildString {
                                append("待复核冲突：规则推算为「${rule.overallVerdict.labelZh}」，")
                                append("实测记录为「$evidenceVerdict」")
                                if (!eval.conflictReasonZh.isNullOrBlank()) {
                                    append("（${eval.conflictReasonZh}）")
                                }
                            },
                        )
                    }

                    if (rule.blockedByPartNamesZh.isNotEmpty()) {
                        Text(
                            text = "受保护部位阻挡：${rule.blockedByPartNamesZh.joinToString("、")}",
                            color = Color(0xFFFFB74D),
                            fontSize = 12.sp,
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(WikiPanelBg)
                            .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        MatchupMetricRow(
                            "单发部位伤害估算",
                            rule.totalPartDamagePerShot?.let { formatNumber(it) } ?: "待核验",
                        )
                        MatchupMetricRow(
                            "单发主生命伤害估算",
                            rule.totalMainDamagePerShot?.let { formatNumber(it) } ?: "待核验",
                        )
                        MatchupMetricRow(
                            "预计破甲发数",
                            rule.estimatedShotsToBreak?.let { "$it 发" } ?: "待核验",
                        )
                        MatchupMetricRow(
                            "预计击杀发数",
                            rule.estimatedShotsToKill?.let { "$it 发" } ?: "待核验",
                        )
                    }

                    if (rule.componentResults.isNotEmpty()) {
                        Text(
                            text = "伤害组件拆解",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        rule.componentResults.forEach { comp ->
                            ComponentResultCard(comp, primary)
                        }
                    }

                    if (eval.matchedEvidences.isNotEmpty()) {
                        HorizontalDivider(color = WikiBorderColor)
                        Text(
                            text = "当前版本实测记录（${eval.targetPatch}）",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        eval.matchedEvidences.forEach { ev ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(WikiPanelBg)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "${ev.verdict.labelZh} · ${ev.summaryZh}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                )
                                Text(
                                    text = "破甲: ${ev.shotsToBreak.formatDisplay()} | 击杀: ${ev.shotsToKill.formatDisplay()}",
                                    color = Color.LightGray,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }

                    if (eval.historicalEvidences.isNotEmpty()) {
                        HorizontalDivider(color = WikiBorderColor)
                        Text(
                            text = "历史版本记录",
                            color = Color.LightGray,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        eval.historicalEvidences.forEach { ev ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(WikiPanelBg.copy(alpha = 0.65f))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "补丁 ${ev.patchVersion} · ${ev.verdict.labelZh}",
                                    color = Color.LightGray,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = ev.summaryZh,
                                    color = Color.LightGray,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViableWeaponCard(
    item: ViableWeaponRecommendation,
    onClick: () -> Unit,
) {
    val option = item.attackOption
    val rule = item.evaluation.ruleResult
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(10.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${option.ownerNameZh} · ${option.attackNameZh}",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                val shotsHint = listOfNotNull(
                    rule.estimatedShotsToBreak?.let { "破甲约 $it 发" },
                    rule.estimatedShotsToKill?.let { "击杀约 $it 发" },
                ).joinToString(" | ")
                if (shotsHint.isNotEmpty()) {
                    Text(shotsHint, color = Color.LightGray, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.width(8.dp))
            StatusTag(
                text = rule.overallVerdict.labelZh,
                tint = verdictColor(rule.overallVerdict, primary),
            )
        }
    }
}

@Composable
private fun ComponentResultCard(
    comp: ComponentMatchupResult,
    primary: Color,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(WikiPanelBg)
            .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${comp.labelZh}（${comp.componentKind.labelZh}）",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            StatusTag(
                text = comp.verdict.labelZh,
                tint = verdictColor(comp.verdict, primary),
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "穿甲倍率: ${comp.armorMultiplier?.let { formatNumber(it) } ?: "待核验"}",
                color = Color.LightGray,
                fontSize = 11.sp,
            )
            comp.explosiveMultiplier?.let {
                Text(
                    text = "爆炸倍率: ${formatNumber(it)}",
                    color = Color.LightGray,
                    fontSize = 11.sp,
                )
            }
            Text(
                text = "部位伤害: ${comp.estimatedPartDamage?.let { formatNumber(it) } ?: "待核验"}",
                color = Color.LightGray,
                fontSize = 11.sp,
            )
            Text(
                text = "主伤: ${comp.estimatedMainDamage?.let { formatNumber(it) } ?: "待核验"}",
                color = Color.LightGray,
                fontSize = 11.sp,
            )
        }
        if (comp.missingReasons.isNotEmpty()) {
            Text(
                text = "缺失项：${comp.missingReasons.joinToString("、")}",
                color = Color(0xFFFFB74D),
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun WarningBanner(text: String) {
    val warnColor = Color(0xFFFFB74D)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(warnColor.copy(alpha = 0.14f))
            .border(1.dp, warnColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Warning,
            contentDescription = null,
            tint = warnColor,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(text = text, color = Color.White, fontSize = 12.sp)
    }
}

@Composable
private fun StatusTag(text: String, tint: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(tint.copy(alpha = 0.18f))
            .border(1.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            color = tint,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun MatchupMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Color.LightGray, fontSize = 12.sp)
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

private fun verdictColor(verdict: MatchVerdict, primary: Color): Color = when (verdict) {
    MatchVerdict.PENETRATES,
    MatchVerdict.STRIPS_ARMOR,
    MatchVerdict.KILLS,
        -> Color(0xFF81C784)

    MatchVerdict.REDUCED -> Color(0xFFFFB74D)
    MatchVerdict.RICOCHET,
    MatchVerdict.BLOCKED,
        -> Color(0xFFFF8A80)

    MatchVerdict.UNKNOWN -> primary
}

private fun formatNumber(value: Double): String {
    val rounded = (value * 100.0).roundToInt() / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
}
