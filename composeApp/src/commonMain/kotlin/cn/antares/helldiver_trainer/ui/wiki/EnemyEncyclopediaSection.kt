package cn.antares.helldiver_trainer.ui.wiki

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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.antares.helldiver_trainer.data.wiki.model.EnemyAttack
import cn.antares.helldiver_trainer.data.wiki.model.EnemyAttackComponent
import cn.antares.helldiver_trainer.data.wiki.model.EnemyBehavior
import cn.antares.helldiver_trainer.data.wiki.model.EnemyDefaultsPack
import cn.antares.helldiver_trainer.data.wiki.model.EnemyDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemyHealthPoolDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemySpawning
import cn.antares.helldiver_trainer.data.wiki.model.EnemyTacticalTip
import cn.antares.helldiver_trainer.data.wiki.model.PartBreakEffectType
import cn.antares.helldiver_trainer.data.wiki.model.ResolvedElementalMultiplier
import cn.antares.helldiver_trainer.data.wiki.model.ResolvedStatusEffectRow
import cn.antares.helldiver_trainer.data.wiki.model.WikiChangeLogItem
import cn.antares.helldiver_trainer.data.wiki.model.WikiChangeType
import cn.antares.helldiver_trainer.data.wiki.model.WikiEntryDetail
import cn.antares.helldiver_trainer.data.wiki.model.WikiFact
import cn.antares.helldiver_trainer.data.wiki.model.WikiFactStatus
import cn.antares.helldiver_trainer.data.wiki.model.WikiRelatedItem
import cn.antares.helldiver_trainer.data.wiki.model.WikiRelationType
import cn.antares.helldiver_trainer.data.wiki.model.WikiResult
import cn.antares.helldiver_trainer.data.wiki.model.formatDisplay
import cn.antares.helldiver_trainer.data.wiki.model.formatHelldiversDifficulty
import cn.antares.helldiver_trainer.util.widget.SuperButton
import kotlin.math.roundToInt

private val AmberHighlight = Color(0xFFFFB74D)
private val GreenHighlight = Color(0xFF81C784)
private val RedHighlight = Color(0xFFFF8A80)
private val BlueHighlight = Color(0xFF64B5F6)

/**
 * 敌人详情页顶部固定档案卡（对应 Infobox + “身份证”立绘 + 核心属性速览）。
 */
@Composable
fun EnemyProfileHeaderCard(
    detail: WikiEntryDetail,
    enemy: EnemyDetail,
    enemyDefaults: EnemyDefaultsPack?,
    isWideScreen: Boolean,
    onLoadPortraitBytes: suspend (String) -> WikiResult<ByteArray>,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val portraitSize = if (isWideScreen) 92.dp else 76.dp
    val mainPool = remember(enemy.mainPoolId, enemy.pools) {
        enemy.pools.firstOrNull { it.poolId == enemy.mainPoolId }
            ?: enemy.pools.firstOrNull { it.isMain }
    }
    val primaryAttack = remember(enemy.attacks) {
        enemy.attacks.firstOrNull { it.isPrimary } ?: enemy.attacks.firstOrNull()
    }
    val specialElementals = remember(enemyDefaults, enemy.elementalProfile) {
        enemyDefaults?.resolveElementalMultipliers(enemy.elementalProfile)
            ?.filter { it.isCustom || it.multiplier != 1.0 }
            .orEmpty()
    }

    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val portraitKey = detail.portraitAssetKey
                if (portraitKey != null) {
                    Box(
                        modifier = Modifier
                            .size(portraitSize)
                            .clip(RoundedCornerShape(10.dp))
                            .background(WikiPanelBg)
                            .border(1.dp, WikiBorderColor, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        WikiWebpImage(
                            cacheKey = "portrait:$portraitKey",
                            assetKey = portraitKey,
                            loadBytes = onLoadPortraitBytes,
                            contentDescription = detail.nameZh,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(portraitSize)
                                .padding(4.dp),
                            fallback = {
                                WikiIconBadge(
                                    iconKey = detail.iconKey,
                                    kind = detail.kind,
                                    size = portraitSize,
                                )
                            },
                        )
                    }
                } else {
                    WikiIconBadge(
                        iconKey = detail.iconKey,
                        kind = detail.kind,
                        size = portraitSize,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = detail.nameZh,
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!detail.nameEn.isNullOrBlank()) {
                        Text(
                            text = detail.nameEn,
                            color = Color.LightGray,
                            fontSize = 13.sp,
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        WikiKindBadge(
                            kind = detail.kind,
                            extraLabel = "${enemy.faction.labelZh} · ${enemy.sizeClass.labelZh}",
                        )
                        enemy.subFactionZh?.takeIf { it.isNotBlank() }?.let { sub ->
                            EnemyMetaBadge(text = sub, tint = AmberHighlight)
                        }
                        enemy.minDifficulty?.let { minDiff ->
                            val diffText =
                                if (minDiff.status == WikiFactStatus.KNOWN && minDiff.value != null) {
                                    "最低难度：${formatHelldiversDifficulty(minDiff.value)}"
                                } else {
                                    "最低难度：待核验"
                                }
                            EnemyMetaBadge(text = diffText, tint = BlueHighlight)
                        }
                    }
                    if (detail.aliases.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            detail.aliases.forEach { alias ->
                                Text(
                                    text = "别名: ${alias.text}",
                                    color = Color.LightGray,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                    val headerDesc = (enemy.infoboxDescriptionZh ?: detail.summary)
                        ?.takeIf { it.isNotBlank() }
                    if (headerDesc != null) {
                        Text(
                            text = headerDesc,
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
            }

            HorizontalDivider(color = WikiBorderColor)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickStatTile(
                    label = "主生命值",
                    value = formatHealthFact(mainPool?.maxHealth),
                    valueColor = Color.White,
                )
                QuickStatTile(
                    label = "主要攻击",
                    value = formatPrimaryAttackSummary(primaryAttack),
                    valueColor = Color.White,
                )
                val elementalText = when {
                    specialElementals.isNotEmpty() -> specialElementals.joinToString(" · ") {
                        "${it.labelZh} ${formatCleanDouble(it.multiplier)}x"
                    }

                    enemy.elementalProfile != null && enemyDefaults != null -> "默认 100%"
                    else -> "待核验"
                }
                QuickStatTile(
                    label = "特殊元素倍率",
                    value = elementalText,
                    valueColor = if (specialElementals.isNotEmpty()) AmberHighlight else Color.LightGray,
                    borderColor = if (specialElementals.isNotEmpty()) {
                        AmberHighlight.copy(alpha = 0.55f)
                    } else {
                        WikiBorderColor
                    },
                )
                QuickStatTile(
                    label = "踉跄阈值",
                    value = formatStaggerThreshold(enemy.staggerThreshold),
                    valueColor = Color.White,
                )
                if (enemy.behavior?.canCallReinforcements == true) {
                    QuickStatTile(
                        label = "战术特性",
                        value = "可呼叫增援",
                        valueColor = GreenHighlight,
                        borderColor = GreenHighlight.copy(alpha = 0.55f),
                    )
                }
                if (enemy.behavior?.canCallReinforcements == null &&
                    specialElementals.isEmpty() &&
                    enemy.staggerThreshold == null &&
                    mainPool == null
                ) {
                    QuickStatTile(
                        label = "家族",
                        value = enemy.familyKey,
                        valueColor = primary,
                    )
                }
            }
        }
    }
}

/**
 * 引用语与开篇简介卡片。
 */
@Composable
fun EnemyQuoteAndOverviewCard(
    detail: WikiEntryDetail,
    modifier: Modifier = Modifier,
) {
    val quote = detail.quote
    val overview = (detail.overviewZh ?: detail.summary)?.takeIf { it.isNotBlank() }
    if (quote == null && overview == null) return

    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (quote != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .clip(RoundedCornerShape(8.dp))
                        .background(WikiPanelBg)
                        .padding(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(primary, RoundedCornerShape(2.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = quote.textZh,
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 13.sp,
                            fontStyle = FontStyle.Italic,
                            lineHeight = 19.sp,
                        )
                        if (!quote.attributionZh.isNullOrBlank()) {
                            Text(
                                text = "—— ${quote.attributionZh}",
                                color = Color.LightGray,
                                fontSize = 11.sp,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            if (overview != null) {
                Text(
                    text = "单位概述",
                    color = primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = overview,
                    color = Color.White,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

/**
 * 敌人生成条件卡片。
 */
@Composable
fun EnemySpawningCard(
    spawning: EnemySpawning?,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "生成与出现条件",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            if (spawning == null) {
                Text("暂未收录生成条件（待核验）", color = Color.LightGray, fontSize = 13.sp)
            } else {
                if (spawning.spawnTags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        spawning.spawnTags.forEach { tag ->
                            EnemyTagChip(text = tag)
                        }
                    }
                }
                spawning.summaryParagraphs.forEach { para ->
                    Text(
                        text = para,
                        color = Color.White,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
                spawning.difficultyRules.forEach { rule ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(primary.copy(alpha = 0.12f))
                            .border(1.dp, primary.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (rule.minDifficulty != null) {
                            EnemyMetaBadge(
                                text = "${formatHelldiversDifficulty(rule.minDifficulty)} 起",
                                tint = primary,
                            )
                        }
                        Text(
                            text = rule.textZh,
                            color = Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 敌人行为模式卡片。
 */
@Composable
fun EnemyBehaviorCard(
    behavior: EnemyBehavior?,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "行为模式",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            if (behavior == null) {
                Text("暂未收录行为模式（待核验）", color = Color.LightGray, fontSize = 13.sp)
            } else {
                if (behavior.traits.isNotEmpty() || behavior.canCallReinforcements == true) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (behavior.canCallReinforcements == true) {
                            EnemyMetaBadge(text = "可呼叫增援", tint = GreenHighlight)
                        }
                        behavior.traits.forEach { trait ->
                            EnemyTagChip(text = trait)
                        }
                    }
                }
                behavior.paragraphs.forEach { para ->
                    Text(
                        text = "• $para",
                        color = Color.White,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            }
        }
    }
}

/**
 * 百科档案 Tab 内的部位速览卡片，紧凑展示血量、护甲与致死标记并提供切往「解剖与对位」Tab 的入口。
 */
@Composable
fun EnemyQuickPartsBridgeCard(
    parts: List<EnemyPartDetail>,
    poolsById: Map<String, EnemyHealthPoolDetail>,
    onOpenAnatomyTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "部位与护甲速览",
                    color = primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "共 ${parts.size} 个部位",
                    color = Color.LightGray,
                    fontSize = 12.sp,
                )
            }

            if (parts.isEmpty()) {
                Text("暂未收录部位数据（待核验）", color = Color.LightGray, fontSize = 13.sp)
            } else {
                parts.forEach { part ->
                    val pool = part.healthPoolRef?.let { poolsById[it] }
                    val isFatal = part.onBreak.any { it.effectType == PartBreakEffectType.FATAL }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(WikiPanelBg)
                            .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = part.nameZh,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            EnemyMetaBadge(
                                text = if (isFatal) "致死" else "非致死",
                                tint = if (isFatal) RedHighlight else Color.LightGray,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (pool != null) {
                                Text(
                                    text = formatHealthFact(pool.maxHealth),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                )
                            }
                            Text(
                                text = "AV ${part.armor.formatDisplay()}",
                                color = primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterEnd,
            ) {
                SuperButton(
                    text = "打开交互解剖与对位",
                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                    onClick = onOpenAnatomyTab,
                )
            }
        }
    }
}

/**
 * 3 列元素伤害倍率网格卡片。
 */
@Composable
fun EnemyElementalGridCard(
    enemy: EnemyDetail,
    enemyDefaults: EnemyDefaultsPack?,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val rows: List<ResolvedElementalMultiplier> = remember(enemyDefaults, enemy.elementalProfile) {
        enemyDefaults?.resolveElementalMultipliers(enemy.elementalProfile).orEmpty()
    }

    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "元素伤害倍率",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            if (enemy.elementalProfile == null || rows.isEmpty()) {
                Text(
                    text = "暂未收录元素伤害倍率（待核验）",
                    color = Color.LightGray,
                    fontSize = 13.sp,
                )
            } else {
                rows.chunked(3).forEach { chunk ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        chunk.forEach { item ->
                            val percentText = "${(item.multiplier * 100.0).roundToInt()}%"
                            val borderColor = if (item.isCustom) {
                                AmberHighlight.copy(alpha = 0.7f)
                            } else {
                                WikiBorderColor
                            }
                            val bgColor = if (item.isCustom) {
                                AmberHighlight.copy(alpha = 0.12f)
                            } else {
                                WikiPanelBg
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(bgColor)
                                    .border(1.dp, borderColor, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = item.labelZh,
                                    color = if (item.isCustom) AmberHighlight else Color.LightGray,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = percentText,
                                    color = if (item.isCustom) AmberHighlight else Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = if (item.isCustom) FontWeight.Bold else FontWeight.SemiBold,
                                )
                            }
                        }
                        repeat(3 - chunk.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * 异常状态阈值与倍率卡片（默认折叠）。
 */
@Composable
fun EnemyStatusEffectsCard(
    entryId: String,
    enemy: EnemyDetail,
    enemyDefaults: EnemyDefaultsPack?,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(entryId) { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    val profile = enemy.statusEffectProfile
    val rows: List<ResolvedStatusEffectRow> = remember(enemyDefaults, profile) {
        enemyDefaults?.resolveStatusEffects(profile).orEmpty()
    }
    val baselineLabel = remember(enemyDefaults, profile) {
        profile?.let { p ->
            enemyDefaults?.statusBaselines
                ?.firstOrNull { it.baselineId == p.baselineId }
                ?.labelZh
                ?: p.baselineId
        }
    }
    val diffCount = remember(rows) { rows.count { it.isCustom || it.isExtra } }

    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = rows.isNotEmpty()) { expanded = !expanded }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "异常状态阈值与倍率",
                        color = primary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (profile != null && rows.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            EnemyTagChip(text = "共 ${rows.size} 项")
                            baselineLabel?.let { EnemyTagChip(text = it) }
                            if (diffCount > 0) {
                                EnemyMetaBadge(
                                    text = "差异/新增 $diffCount 项",
                                    tint = AmberHighlight,
                                )
                            }
                        }
                    }
                }
                if (rows.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (expanded) "收起" else "展开",
                            color = Color.LightGray,
                            fontSize = 12.sp,
                        )
                        Icon(
                            imageVector = if (expanded) {
                                Icons.Rounded.ExpandLess
                            } else {
                                Icons.Rounded.ExpandMore
                            },
                            contentDescription = if (expanded) "收起" else "展开",
                            tint = Color.LightGray,
                        )
                    }
                }
            }

            if (profile == null || rows.isEmpty()) {
                Text(
                    text = "暂未收录异常状态数据（待核验）",
                    color = Color.LightGray,
                    fontSize = 13.sp,
                )
            } else if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(WikiPanelBg)
                        .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.05f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "异常状态",
                            color = Color.LightGray,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(2.2f),
                        )
                        TableCellHeader("最低", Modifier.weight(0.75f))
                        TableCellHeader("最高", Modifier.weight(0.75f))
                        TableCellHeader("伤倍", Modifier.weight(0.75f))
                        TableCellHeader("时倍", Modifier.weight(0.75f))
                    }
                    rows.forEachIndexed { idx, row ->
                        if (idx > 0) {
                            HorizontalDivider(color = WikiBorderColor)
                        }
                        val highlighted = row.isCustom || row.isExtra
                        val rowBg = if (highlighted) {
                            AmberHighlight.copy(alpha = 0.10f)
                        } else {
                            Color.Transparent
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(rowBg)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (row.isExtra) "${row.labelZh}（新增）" else row.labelZh,
                                color = if (highlighted) AmberHighlight else Color.White,
                                fontSize = 11.sp,
                                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(2.2f),
                            )
                            if (row.immune) {
                                Text(
                                    text = "免疫",
                                    color = RedHighlight,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(3.0f),
                                )
                            } else {
                                TableCellValue(
                                    formatCleanDouble(row.minThreshold),
                                    highlighted,
                                    Modifier.weight(0.75f),
                                )
                                TableCellValue(
                                    formatCleanDouble(row.maxThreshold),
                                    highlighted,
                                    Modifier.weight(0.75f),
                                )
                                TableCellValue(
                                    "${formatCleanDouble(row.damageMultiplier)}x",
                                    highlighted,
                                    Modifier.weight(0.75f),
                                )
                                TableCellValue(
                                    "${formatCleanDouble(row.durationMultiplier)}x",
                                    highlighted,
                                    Modifier.weight(0.75f),
                                )
                            }
                        }
                    }
                }
                val note = enemyDefaults?.statusFormulaNoteZh?.takeIf { it.isNotBlank() }
                if (note != null) {
                    Text(
                        text = note,
                        color = Color.LightGray,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                    )
                }
            }
        }
    }
}

/**
 * 敌人武器配置与攻击手段详情区。
 */
@Composable
fun EnemyWeaponrySection(
    attacks: List<EnemyAttack>,
    onLoadEnemyWeaponImageBytes: suspend (String) -> WikiResult<ByteArray>,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "武器配置与攻击方式",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            if (attacks.isEmpty()) {
                Text("暂未收录武器配置（待核验）", color = Color.LightGray, fontSize = 13.sp)
            } else {
                attacks.forEach { attack ->
                    EnemyAttackPanel(
                        attack = attack,
                        onLoadEnemyWeaponImageBytes = onLoadEnemyWeaponImageBytes,
                    )
                }
            }
        }
    }
}

@Composable
private fun EnemyAttackPanel(
    attack: EnemyAttack,
    onLoadEnemyWeaponImageBytes: suspend (String) -> WikiResult<ByteArray>,
) {
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(WikiPanelBg)
            .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val imageKey = attack.imageAssetKey
            if (imageKey != null) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(WikiCardBg)
                        .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    WikiWebpImage(
                        cacheKey = "enemy_weapon:$imageKey",
                        assetKey = imageKey,
                        loadBytes = onLoadEnemyWeaponImageBytes,
                        contentDescription = attack.nameZh,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(68.dp)
                            .padding(4.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = attack.nameZh,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (attack.isPrimary) {
                        EnemyMetaBadge(text = "主要攻击", tint = primary)
                    }
                }
                if (!attack.descriptionZh.isNullOrBlank()) {
                    Text(
                        text = attack.descriptionZh,
                        color = Color.LightGray,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
        }

        attack.components.forEach { comp ->
            EnemyAttackComponentBox(comp)
        }
    }
}

@Composable
private fun EnemyAttackComponentBox(component: EnemyAttackComponent) {
    val primary = MaterialTheme.colorScheme.primary
    val standardDamageText = if (component.standardDamage.status == WikiFactStatus.KNOWN) {
        component.standardDamage.formatDisplay()
    } else {
        component.damageSummaryZh ?: component.standardDamage.formatDisplay()
    }
    val apText = if (component.armorPenetrationAngles.isNotEmpty()) {
        component.armorPenetrationAngles.joinToString("/")
    } else {
        "待核验"
    }
    val radiusParts = listOfNotNull(
        component.innerRadiusMeters?.let { "内径 ${formatCleanDouble(it)}m" },
        component.outerRadiusMeters?.let { "外径 ${formatCleanDouble(it)}m" },
        component.shockwaveRadiusMeters?.let { "冲击波半径 ${formatCleanDouble(it)}m" },
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(WikiCardBg)
            .border(1.dp, WikiBorderColor, RoundedCornerShape(6.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EnemyMetaBadge(text = component.damageType.labelZh, tint = primary)
            if (!component.labelZh.isNullOrBlank()) {
                Text(
                    text = component.labelZh,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MetricInline("标准伤害", standardDamageText)
            MetricInline("耐久伤害", component.durableDamage.formatDisplay())
            MetricInline("穿甲", apText)
            MetricInline("踉跄强度", component.staggerForce.formatDisplay())
            MetricInline("击退强度", component.pushForce.formatDisplay())
            MetricInline("拆毁强度", component.demolitionForce.formatDisplay())
        }
        if (radiusParts.isNotEmpty()) {
            Text(
                text = radiusParts.joinToString(" · "),
                color = BlueHighlight,
                fontSize = 11.sp,
            )
        }
        if (component.inflictedStatusEffects.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(AmberHighlight.copy(alpha = 0.12f))
                    .border(1.dp, AmberHighlight.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "附加异常状态：${component.inflictedStatusEffects.joinToString("、")}",
                    color = AmberHighlight,
                    fontSize = 11.sp,
                )
            }
        }
        if (!component.notes.isNullOrBlank()) {
            Text(
                text = component.notes,
                color = Color.LightGray,
                fontSize = 11.sp,
            )
        }
    }
}

/**
 * 战术信息与可点击关联条目胶囊卡片。
 */
@Composable
fun EnemyTacticalInfoCard(
    tacticalTips: List<EnemyTacticalTip>,
    resolvedRelatedEntryNames: Map<String, String>,
    onOpenRelated: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "战术信息",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            if (tacticalTips.isEmpty()) {
                Text("暂未收录战术信息（待核验）", color = Color.LightGray, fontSize = 13.sp)
            } else {
                tacticalTips.forEach { tip ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "• ${tip.textZh}",
                            color = Color.White,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                        tip.subTips.forEach { sub ->
                            Text(
                                text = "◦ $sub",
                                color = Color.LightGray,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                modifier = Modifier.padding(start = 14.dp),
                            )
                        }
                        if (tip.relatedEntryIds.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(start = 14.dp, top = 2.dp),
                            ) {
                                tip.relatedEntryIds.forEach { id ->
                                    val displayName = resolvedRelatedEntryNames[id] ?: id
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(primary.copy(alpha = 0.14f))
                                            .border(
                                                1.dp,
                                                primary.copy(alpha = 0.6f),
                                                RoundedCornerShape(14.dp),
                                            )
                                            .clickable { onOpenRelated(id) }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = "↗ $displayName",
                                            color = primary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 变体画廊卡片：网格展示基础型号与已收录变种的立绘缩略图与跳转入口。
 */
@Composable
fun EnemyVariantsGalleryCard(
    related: List<WikiRelatedItem>,
    isWideScreen: Boolean,
    onLoadPortraitBytes: suspend (String) -> WikiResult<ByteArray>,
    onOpenRelated: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val variants = remember(related) {
        related.filter { it.relationType == WikiRelationType.VARIANT_OF }
    }
    if (variants.isEmpty()) return

    val primary = MaterialTheme.colorScheme.primary
    val columns = if (isWideScreen) 3 else 2

    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "变体画廊",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            variants.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEach { rel ->
                        val target = rel.target
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(WikiPanelBg)
                                .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
                                .clickable { onOpenRelated(target.entryId) }
                                .padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val portraitKey = target.portraitAssetKey
                            if (portraitKey != null) {
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(WikiCardBg)
                                        .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    WikiWebpImage(
                                        cacheKey = "portrait:$portraitKey",
                                        assetKey = portraitKey,
                                        loadBytes = onLoadPortraitBytes,
                                        contentDescription = target.nameZh,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .size(72.dp)
                                            .padding(4.dp),
                                        fallback = {
                                            WikiIconBadge(
                                                iconKey = target.iconKey,
                                                kind = target.kind,
                                                size = 72.dp,
                                            )
                                        },
                                    )
                                }
                            } else {
                                WikiIconBadge(
                                    iconKey = target.iconKey,
                                    kind = target.kind,
                                    size = 72.dp,
                                )
                            }
                            Text(
                                text = target.nameZh,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!target.nameEn.isNullOrBlank()) {
                                Text(
                                    text = target.nameEn,
                                    color = Color.LightGray,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            EnemyMetaBadge(
                                text = rel.labelZh,
                                tint = if (rel.isReverse) primary else BlueHighlight,
                            )
                        }
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * 条目版本更改历史卡片（默认折叠）。
 */
@Composable
fun EnemyChangeHistoryCard(
    entryId: String,
    changeHistory: List<WikiChangeLogItem>,
    modifier: Modifier = Modifier,
) {
    if (changeHistory.isEmpty()) return
    var expanded by remember(entryId) { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary

    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "更改历史（${changeHistory.size} 条）",
                    color = primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (expanded) "收起" else "展开",
                        color = Color.LightGray,
                        fontSize = 12.sp,
                    )
                    Icon(
                        imageVector = if (expanded) {
                            Icons.Rounded.ExpandLess
                        } else {
                            Icons.Rounded.ExpandMore
                        },
                        contentDescription = if (expanded) "收起" else "展开",
                        tint = Color.LightGray,
                    )
                }
            }
            if (expanded) {
                changeHistory.forEachIndexed { idx, item ->
                    if (idx > 0) {
                        HorizontalDivider(color = WikiBorderColor)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = item.patchVersion,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (!item.date.isNullOrBlank()) {
                                Text(
                                    text = item.date,
                                    color = Color.LightGray,
                                    fontSize = 11.sp,
                                )
                            }
                            EnemyMetaBadge(
                                text = item.changeType.labelZh,
                                tint = changeTypeColor(item.changeType, primary),
                            )
                        }
                        Text(
                            text = item.descriptionZh,
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickStatTile(
    label: String,
    value: String,
    valueColor: Color,
    borderColor: Color = WikiBorderColor,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(WikiPanelBg)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            color = Color.LightGray,
            fontSize = 10.sp,
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun EnemyMetaBadge(text: String, tint: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(tint.copy(alpha = 0.16f))
            .border(1.dp, tint.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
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
private fun EnemyTagChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(WikiPanelBg)
            .border(1.dp, WikiBorderColor, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun MetricInline(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = "$label:", color = Color.LightGray, fontSize = 11.sp)
        Text(
            text = value,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun TableCellHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Color.LightGray,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

@Composable
private fun TableCellValue(text: String, highlighted: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = if (highlighted) AmberHighlight else Color.White,
        fontSize = 11.sp,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

private fun formatHealthFact(fact: WikiFact<Int>?): String {
    if (fact == null) return "待核验"
    return if (fact.status == WikiFactStatus.KNOWN && fact.value != null && fact.unit.isNullOrBlank()) {
        "${fact.value} HP"
    } else {
        fact.formatDisplay()
    }
}

private fun formatStaggerThreshold(fact: WikiFact<Int>?): String {
    if (fact == null) return "待核验"
    return if (fact.status == WikiFactStatus.KNOWN && fact.value != null && fact.unit.isNullOrBlank()) {
        "${fact.value} 踉跄力"
    } else {
        fact.formatDisplay()
    }
}

private fun formatPrimaryAttackSummary(attack: EnemyAttack?): String {
    if (attack == null) return "待核验"
    val comp = attack.components.firstOrNull() ?: return attack.nameZh
    val dmgText = if (comp.standardDamage.status == WikiFactStatus.KNOWN) {
        comp.standardDamage.formatDisplay()
    } else {
        comp.damageSummaryZh ?: comp.standardDamage.formatDisplay()
    }
    return "${attack.nameZh} ($dmgText · ${comp.damageType.labelZh})"
}

private fun changeTypeColor(type: WikiChangeType, primary: Color): Color = when (type) {
    WikiChangeType.BUFF -> GreenHighlight
    WikiChangeType.NERF -> RedHighlight
    WikiChangeType.FIX -> BlueHighlight
    WikiChangeType.ADDED -> primary
    WikiChangeType.CHANGE -> AmberHighlight
}

internal fun formatCleanDouble(value: Double): String {
    val rounded = (value * 100.0).roundToInt() / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
}
