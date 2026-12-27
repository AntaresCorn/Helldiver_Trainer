package cn.antares.helldiver_trainer.ui.wiki

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.antares.helldiver_trainer.data.wiki.model.WeaponAttachmentMount
import cn.antares.helldiver_trainer.data.wiki.model.WeaponAttachmentVariant
import cn.antares.helldiver_trainer.data.wiki.model.WeaponAttachmentsPack
import cn.antares.helldiver_trainer.data.wiki.model.WeaponClass
import cn.antares.helldiver_trainer.data.wiki.model.WeaponDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponProcurement
import cn.antares.helldiver_trainer.data.wiki.model.WeaponSlot
import cn.antares.helldiver_trainer.data.wiki.model.WikiEntryDetail
import cn.antares.helldiver_trainer.data.wiki.model.WikiFactStatus
import cn.antares.helldiver_trainer.data.wiki.model.WikiRelatedItem
import cn.antares.helldiver_trainer.data.wiki.model.WikiRelationType
import cn.antares.helldiver_trainer.data.wiki.model.WikiResult
import cn.antares.helldiver_trainer.data.wiki.model.formatDisplay

private val WeaponAmber = Color(0xFFFFB74D)
private val WeaponGreen = Color(0xFF81C784)
private val WeaponRed = Color(0xFFFF8A80)
private val WeaponBlue = Color(0xFF64B5F6)

/**
 * 武器详情页顶部固定档案卡（宽幅高清渲染图、基础身份标识、完整特质胶囊与 4 格核心速览）。
 */
@Composable
fun WeaponProfileHeaderCard(
    detail: WikiEntryDetail,
    weapon: WeaponDetail,
    onLoadPortraitBytes: suspend (String) -> WikiResult<ByteArray>,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val modelCodes = remember(weapon.configurations) {
        weapon.configurations
            .mapNotNull { it.modelCode?.takeIf { code -> code.isNotBlank() } }
            .distinct()
    }
    val quickStats = remember(weapon) { computeWeaponQuickStats(weapon) }

    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF23262B),
                                WikiPanelBg,
                            ),
                        ),
                    )
                    .border(1.dp, WikiBorderColor, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val portraitKey = detail.portraitAssetKey?.takeIf { it.isNotBlank() }
                if (portraitKey != null) {
                    WikiWebpImage(
                        cacheKey = "weapon:$portraitKey",
                        assetKey = portraitKey,
                        loadBytes = onLoadPortraitBytes,
                        contentDescription = detail.nameZh,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        fallback = {
                            WikiIconBadge(
                                iconKey = detail.iconKey,
                                kind = detail.kind,
                                size = 72.dp,
                            )
                        },
                    )
                } else {
                    WikiIconBadge(
                        iconKey = detail.iconKey,
                        kind = detail.kind,
                        size = 72.dp,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                        extraLabel = "${weapon.slot.labelZh} · ${weapon.weaponClass.labelZh}",
                    )
                    modelCodes.forEach { code ->
                        WeaponBadge(text = code, tint = WeaponBlue)
                    }
                    if (weapon.attachments.isNotEmpty()) {
                        WeaponBadge(text = "可改装", tint = primary)
                    }
                }
                if (weapon.weaponTraits.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        weapon.weaponTraits.forEach { trait ->
                            WeaponTagChip(text = trait)
                        }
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
            }

            HorizontalDivider(color = WikiBorderColor)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickStats.forEach { tile ->
                    WeaponQuickStatTile(
                        label = tile.label,
                        value = tile.value,
                        valueColor = tile.tint,
                        borderColor = tile.borderColor,
                    )
                }
            }
        }
    }
}

/**
 * 武器「百科与配件」Tab 完整滚动视图。
 */
@Composable
fun WeaponEncyclopediaTabContent(
    detail: WikiEntryDetail,
    weapon: WeaponDetail,
    related: List<WikiRelatedItem>,
    attachmentsPack: WeaponAttachmentsPack?,
    selectedAttachmentSlot: String?,
    resolvedRelatedEntryNames: Map<String, String>,
    onSelectAttachmentSlot: (String) -> Unit,
    onOpenRelated: (String) -> Unit,
    onLoadPortraitBytes: suspend (String) -> WikiResult<ByteArray>,
    onLoadAttachmentBytes: suspend (String) -> WikiResult<ByteArray>,
    sourcesSection: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        weaponEncyclopediaItems(
            detail = detail,
            weapon = weapon,
            related = related,
            attachmentsPack = attachmentsPack,
            selectedAttachmentSlot = selectedAttachmentSlot,
            resolvedRelatedEntryNames = resolvedRelatedEntryNames,
            onSelectAttachmentSlot = onSelectAttachmentSlot,
            onOpenRelated = onOpenRelated,
            onLoadPortraitBytes = onLoadPortraitBytes,
            onLoadAttachmentBytes = onLoadAttachmentBytes,
            sourcesSection = sourcesSection,
        )
    }
}

/**
 * 将「百科与配件」Tab 的卡片区块依次写入 [LazyListScope]，便于宽屏独立滚动或窄屏与头部联动滚动。
 */
internal fun LazyListScope.weaponEncyclopediaItems(
    detail: WikiEntryDetail,
    weapon: WeaponDetail,
    related: List<WikiRelatedItem>,
    attachmentsPack: WeaponAttachmentsPack?,
    selectedAttachmentSlot: String?,
    resolvedRelatedEntryNames: Map<String, String>,
    onSelectAttachmentSlot: (String) -> Unit,
    onOpenRelated: (String) -> Unit,
    onLoadPortraitBytes: suspend (String) -> WikiResult<ByteArray>,
    onLoadAttachmentBytes: suspend (String) -> WikiResult<ByteArray>,
    sourcesSection: @Composable () -> Unit,
) {
    val nonVariantRelated = related.filter { it.relationType != WikiRelationType.VARIANT_OF }
    val variants = related.filter { it.relationType == WikiRelationType.VARIANT_OF }

    if (detail.quote != null || !(detail.overviewZh ?: detail.summary).isNullOrBlank()) {
        item(key = "weapon_quote_overview") {
            WeaponQuoteAndOverviewCard(detail = detail)
        }
    }
    item(key = "weapon_procurement") {
        WeaponProcurementCard(procurement = weapon.procurement)
    }
    if (weapon.functionalityParagraphs.isNotEmpty()) {
        item(key = "weapon_functionality") {
            WeaponFunctionalityCard(paragraphs = weapon.functionalityParagraphs)
        }
    }
    if (weapon.attachments.isNotEmpty() && attachmentsPack != null) {
        item(key = "weapon_attachments") {
            WeaponAttachmentsCard(
                mounts = weapon.attachments,
                attachmentsPack = attachmentsPack,
                selectedSlot = selectedAttachmentSlot,
                onSelectSlot = onSelectAttachmentSlot,
                onLoadAttachmentBytes = onLoadAttachmentBytes,
            )
        }
    }
    if (weapon.tacticalTips.isNotEmpty()) {
        item(key = "weapon_tactical_tips") {
            EnemyTacticalInfoCard(
                tacticalTips = weapon.tacticalTips,
                resolvedRelatedEntryNames = resolvedRelatedEntryNames,
                onOpenRelated = onOpenRelated,
            )
        }
    }
    if (weapon.knownIssues.isNotEmpty()) {
        item(key = "weapon_known_issues") {
            WeaponKnownIssuesCard(issues = weapon.knownIssues)
        }
    }
    if (variants.isNotEmpty()) {
        item(key = "weapon_variants") {
            WeaponVariantsGalleryCard(
                variants = variants,
                onLoadPortraitBytes = onLoadPortraitBytes,
                onOpenRelated = onOpenRelated,
            )
        }
    }
    if (nonVariantRelated.isNotEmpty()) {
        item(key = "weapon_other_relations") {
            WeaponOtherRelationsCard(
                relations = nonVariantRelated,
                onOpenRelated = onOpenRelated,
                onLoadPortraitBytes = onLoadPortraitBytes,
            )
        }
    }
    if (detail.changeHistory.isNotEmpty()) {
        item(key = "weapon_change_history") {
            EnemyChangeHistoryCard(
                entryId = detail.entryId,
                changeHistory = detail.changeHistory,
            )
        }
    }
    item(key = "weapon_sources") {
        sourcesSection()
    }
    item(key = "weapon_enc_bottom_spacer") {
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun WeaponQuoteAndOverviewCard(detail: WikiEntryDetail) {
    val quote = detail.quote
    val overview = (detail.overviewZh ?: detail.summary)?.takeIf { it.isNotBlank() }
    if (quote == null && overview == null) return

    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = Modifier.fillMaxWidth()) {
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
                    text = "武器简介",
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

@Composable
private fun WeaponProcurementCard(procurement: WeaponProcurement?) {
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "获取方式",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            if (procurement == null) {
                Text("暂未收录获取途径（待核验）", color = Color.LightGray, fontSize = 13.sp)
            } else {
                procurement.sourceZh?.takeIf { it.isNotBlank() }?.let {
                    WeaponFieldRow("获取来源", it)
                }
                val warbondText = listOfNotNull(
                    procurement.warbondNameZh?.takeIf { it.isNotBlank() },
                    procurement.warbondPage?.let { "第 $it 页" },
                ).joinToString(" · ")
                if (warbondText.isNotEmpty()) {
                    WeaponFieldRow("战争债券", warbondText)
                }
                val costText = procurement.costTextZh?.takeIf { it.isNotBlank() }
                    ?: formatCurrencyCost(procurement.costAmount, procurement.currencyType)
                if (costText != null) {
                    WeaponFieldRow("解锁消耗", costText)
                }
                procurement.notesZh?.takeIf { it.isNotBlank() }?.let { notes ->
                    Text(
                        text = notes,
                        color = Color.LightGray,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun WeaponFunctionalityCard(paragraphs: List<String>) {
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "运作机制",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            paragraphs.forEach { para ->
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

/**
 * 武器自定义与配件改装卡片：按槽位切换展示武器可挂载配件及自动解析的属性修正标签。
 */
@Composable
fun WeaponAttachmentsCard(
    mounts: List<WeaponAttachmentMount>,
    attachmentsPack: WeaponAttachmentsPack,
    selectedSlot: String?,
    onSelectSlot: (String) -> Unit,
    onLoadAttachmentBytes: suspend (String) -> WikiResult<ByteArray>,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val slotMetaById = remember(attachmentsPack.slots) {
        attachmentsPack.slots.associateBy { it.slotId }
    }
    val attachmentsById = remember(attachmentsPack.attachments) {
        attachmentsPack.attachments.associateBy { it.attachmentId }
    }
    val ownedSlots = remember(mounts, slotMetaById) {
        mounts.map { it.slot }
            .distinct()
            .sortedBy { slotMetaById[it]?.order ?: Int.MAX_VALUE }
    }
    val activeSlot = selectedSlot?.takeIf { it in ownedSlots } ?: ownedSlots.firstOrNull()
    val slotMounts = remember(mounts, activeSlot) {
        if (activeSlot == null) emptyList() else mounts.filter { it.slot == activeSlot }
    }

    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Build,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "武器自定义与配件改装",
                    color = primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (ownedSlots.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ownedSlots.forEach { slotId ->
                        val label = slotMetaById[slotId]?.labelZh ?: slotId
                        WikiFilterChip(
                            label = label,
                            selected = slotId == activeSlot,
                            onClick = { onSelectSlot(slotId) },
                        )
                    }
                }
            }

            slotMounts.forEach { mount ->
                val def = attachmentsById[mount.attachmentId]
                val variant = def?.variants?.firstOrNull { it.variantId == mount.variantId }
                    ?: def?.variants?.firstOrNull()
                val modifiers = remember(variant) { parseAttachmentModifiers(variant) }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(WikiPanelBg)
                        .border(
                            1.dp,
                            if (mount.isDefault || mount.isBuiltIn) {
                                primary.copy(alpha = 0.45f)
                            } else {
                                WikiBorderColor
                            },
                            RoundedCornerShape(8.dp),
                        )
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        val imageKey = def?.imageAssetKey?.takeIf { it.isNotBlank() }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(WikiCardBg)
                                .border(1.dp, WikiBorderColor, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (imageKey != null) {
                                WikiWebpImage(
                                    cacheKey = "attachment:$imageKey",
                                    assetKey = imageKey,
                                    loadBytes = onLoadAttachmentBytes,
                                    contentDescription = def.nameZh,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .padding(3.dp),
                                    fallback = {
                                        Icon(
                                            imageVector = Icons.Rounded.Build,
                                            contentDescription = null,
                                            tint = primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Build,
                                    contentDescription = null,
                                    tint = primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = def?.nameZh ?: mount.attachmentId,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (!def?.nameEn.isNullOrBlank()) {
                                Text(
                                    text = def.nameEn,
                                    color = Color.LightGray,
                                    fontSize = 11.sp,
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (mount.isBuiltIn) {
                                    WeaponBadge(text = "内置", tint = WeaponBlue)
                                }
                                if (mount.isDefault) {
                                    WeaponBadge(text = "默认", tint = WeaponGreen)
                                }
                                mount.unlockLevel?.let { lvl ->
                                    WeaponBadge(text = "Lv.$lvl", tint = WeaponAmber)
                                }
                                mount.costRequisition?.let { cost ->
                                    WeaponBadge(text = "$cost 申购点", tint = Color.LightGray)
                                }
                                variant?.labelZh?.takeIf { it.isNotBlank() }?.let { vLabel ->
                                    WeaponTagChip(text = vLabel)
                                }
                            }
                        }
                    }

                    def?.descriptionZh?.takeIf { it.isNotBlank() }?.let { desc ->
                        Text(
                            text = desc,
                            color = Color.LightGray,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }

                    if (modifiers.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            modifiers.forEach { mod ->
                                WeaponBadge(text = mod.text, tint = mod.tint)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeaponKnownIssuesCard(issues: List<String>) {
    WikiSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = WeaponAmber,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "已知问题与注意事项",
                    color = WeaponAmber,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            issues.forEach { issue ->
                Text(
                    text = "• $issue",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
        }
    }
}

@Composable
private fun WeaponVariantsGalleryCard(
    variants: List<WikiRelatedItem>,
    onLoadPortraitBytes: suspend (String) -> WikiResult<ByteArray>,
    onOpenRelated: (String) -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "同系变体画廊",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                variants.forEach { rel ->
                    val target = rel.target
                    Column(
                        modifier = Modifier
                            .width(144.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(WikiPanelBg)
                            .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
                            .clickable { onOpenRelated(target.entryId) }
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val portraitKey = target.portraitAssetKey?.takeIf { it.isNotBlank() }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(WikiCardBg)
                                .border(1.dp, WikiBorderColor, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (portraitKey != null) {
                                WikiWebpImage(
                                    cacheKey = "weapon:$portraitKey",
                                    assetKey = portraitKey,
                                    loadBytes = onLoadPortraitBytes,
                                    contentDescription = target.nameZh,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(4.dp),
                                    fallback = {
                                        WikiIconBadge(
                                            iconKey = target.iconKey,
                                            kind = target.kind,
                                            size = 48.dp,
                                        )
                                    },
                                )
                            } else {
                                WikiIconBadge(
                                    iconKey = target.iconKey,
                                    kind = target.kind,
                                    size = 48.dp,
                                )
                            }
                        }
                        Text(
                            text = target.nameZh,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!target.nameEn.isNullOrBlank()) {
                            Text(
                                text = target.nameEn,
                                color = Color.LightGray,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        WeaponBadge(
                            text = rel.labelZh,
                            tint = if (rel.isReverse) primary else WeaponBlue,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeaponOtherRelationsCard(
    relations: List<WikiRelatedItem>,
    onOpenRelated: (String) -> Unit,
    onLoadPortraitBytes: suspend (String) -> WikiResult<ByteArray>,
) {
    WikiSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "关联战备与条目",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            relations.forEach { rel ->
                WikiSurfaceCard(
                    onClick = { onOpenRelated(rel.target.entryId) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val portraitKey = rel.target.portraitAssetKey?.takeIf { it.isNotBlank() }
                        if (portraitKey != null) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(WikiPanelBg)
                                    .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                WikiWebpImage(
                                    cacheKey = "portrait:$portraitKey",
                                    assetKey = portraitKey,
                                    loadBytes = onLoadPortraitBytes,
                                    contentDescription = rel.target.nameZh,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .padding(3.dp),
                                    fallback = {
                                        WikiIconBadge(
                                            iconKey = rel.target.iconKey,
                                            kind = rel.target.kind,
                                            size = 42.dp,
                                        )
                                    },
                                )
                            }
                        } else {
                            WikiIconBadge(
                                iconKey = rel.target.iconKey,
                                kind = rel.target.kind,
                                size = 36.dp,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = rel.labelZh,
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = rel.target.nameZh,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            if (rel.target.directions.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                DirectionArrowRow(
                                    directions = rel.target.directions,
                                    arrowSize = 14.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class WeaponQuickStat(
    val label: String,
    val value: String,
    val tint: Color = Color.White,
    val borderColor: Color = WikiBorderColor,
)

private fun computeWeaponQuickStats(weapon: WeaponDetail): List<WeaponQuickStat> {
    val firstCfg = weapon.configurations.firstOrNull()
    val firstAtk = firstCfg?.attacks?.firstOrNull()

    val pelletComp = firstAtk?.components?.firstOrNull { !it.isShrapnel && it.pelletCount > 1 }
    val damageValue = when {
        pelletComp != null &&
                pelletComp.normalDamage.status == WikiFactStatus.KNOWN &&
                pelletComp.normalDamage.value != null -> {
            "${pelletComp.normalDamage.value}×${pelletComp.pelletCount}"
        }

        firstAtk != null && firstAtk.damage.status == WikiFactStatus.KNOWN -> {
            firstAtk.damage.formatDisplay()
        }

        else -> "待核验"
    }

    val allAps = weapon.configurations.flatMap { cfg ->
        cfg.attacks.flatMap { atk ->
            buildList {
                if (atk.armorPenetration.status == WikiFactStatus.KNOWN && atk.armorPenetration.value != null) {
                    add(atk.armorPenetration.value)
                }
                atk.components.forEach { comp ->
                    if (comp.armorPenetration.status == WikiFactStatus.KNOWN && comp.armorPenetration.value != null) {
                        add(comp.armorPenetration.value)
                    }
                    comp.armorPenetrationAngles.maxOrNull()?.let(::add)
                }
            }
        }
    }
    val maxAp = allAps.maxOrNull()
    val (apValue, apTint) = if (maxAp != null) {
        weaponApLabelAndTint(maxAp)
    } else {
        "待核验" to Color.LightGray
    }

    val capacityStat = when {
        weapon.slot == WeaponSlot.THROWABLE -> {
            val start = firstCfg?.startingReserve?.formatDisplay() ?: "待核验"
            val max = firstCfg?.maxReserve?.formatDisplay() ?: "待核验"
            WeaponQuickStat(label = "携带量", value = "$start / 上限 $max")
        }

        weapon.weaponClass == WeaponClass.MELEE -> {
            val stamina = firstCfg?.staminaCostRatio?.let { "${formatCleanDouble(it * 100.0)}%" }
                ?: "待核验"
            WeaponQuickStat(label = "耐力消耗", value = stamina)
        }

        else -> {
            val mag = if (firstCfg?.magazineCapacity?.status == WikiFactStatus.KNOWN &&
                firstCfg.magazineCapacity.value != null
            ) {
                val chamber = firstCfg.chamberCapacity?.takeIf { it > 0 }?.let { "+$it" }.orEmpty()
                "${firstCfg.magazineCapacity.value}$chamber 发"
            } else {
                firstCfg?.magazineCapacity?.formatDisplay() ?: "待核验"
            }
            val reserve = if (firstCfg?.startingReserve?.status == WikiFactStatus.KNOWN ||
                firstCfg?.maxReserve?.status == WikiFactStatus.KNOWN
            ) {
                " · 备 ${firstCfg.startingReserve.formatDisplay()}/${firstCfg.maxReserve.formatDisplay()}"
            } else {
                ""
            }
            WeaponQuickStat(label = "弹容 / 备弹", value = "$mag$reserve")
        }
    }

    val cadenceStat = when {
        weapon.slot == WeaponSlot.THROWABLE -> {
            val fuse = firstCfg?.fuseSeconds?.formatDisplay() ?: "待核验"
            val cook = if (firstCfg?.cookable == true) " · 可温雷" else ""
            WeaponQuickStat(label = "引信", value = "$fuse$cook")
        }

        weapon.weaponClass == WeaponClass.MELEE -> {
            val modeText = firstCfg?.fireModes?.takeIf { it.isNotEmpty() }?.joinToString(" / ")
                ?: "近战攻击"
            WeaponQuickStat(label = "攻击模式", value = modeText)
        }

        else -> {
            val rpm = firstCfg?.fireRateRpm?.formatDisplay() ?: "待核验"
            val reload = firstCfg?.reloadTimeSeconds
                ?.takeIf { it.status == WikiFactStatus.KNOWN }
                ?.formatDisplay()
            WeaponQuickStat(
                label = "射速 / 换弹",
                value = if (reload != null) "$rpm · $reload" else rpm,
            )
        }
    }

    return listOf(
        WeaponQuickStat(label = "面板伤害", value = damageValue),
        WeaponQuickStat(
            label = "最高穿甲",
            value = apValue,
            tint = apTint,
            borderColor = if (maxAp != null) apTint.copy(alpha = 0.5f) else WikiBorderColor,
        ),
        capacityStat,
        cadenceStat,
    )
}

private data class AttachmentModifierBadge(
    val text: String,
    val tint: Color,
)

private fun parseAttachmentModifiers(variant: WeaponAttachmentVariant?): List<AttachmentModifierBadge> {
    if (variant == null) return emptyList()
    return buildList {
        variant.ergonomicsDelta?.takeIf { it.isNotBlank() }?.let { delta ->
            add(AttachmentModifierBadge("人机 $delta", deltaColor(delta, positiveIsGood = true)))
        }
        variant.swayDelta?.takeIf { it.isNotBlank() }?.let { delta ->
            add(AttachmentModifierBadge("晃动 $delta", deltaColor(delta, positiveIsGood = false)))
        }
        variant.horizontalRecoilDelta?.takeIf { it.isNotBlank() }?.let { delta ->
            add(
                AttachmentModifierBadge(
                    "水平后坐力 $delta",
                    deltaColor(delta, positiveIsGood = false),
                ),
            )
        }
        variant.verticalRecoilDelta?.takeIf { it.isNotBlank() }?.let { delta ->
            add(
                AttachmentModifierBadge(
                    "垂直后坐力 $delta",
                    deltaColor(delta, positiveIsGood = false),
                ),
            )
        }
        variant.horizontalSpreadDelta?.takeIf { it.isNotBlank() }?.let { delta ->
            add(
                AttachmentModifierBadge(
                    "水平散布 $delta",
                    deltaColor(delta, positiveIsGood = false),
                ),
            )
        }
        variant.verticalSpreadDelta?.takeIf { it.isNotBlank() }?.let { delta ->
            add(
                AttachmentModifierBadge(
                    "垂直散布 $delta",
                    deltaColor(delta, positiveIsGood = false),
                ),
            )
        }
        variant.magCapacity?.let {
            add(AttachmentModifierBadge("弹容 $it 发", WeaponBlue))
        }
        variant.startMagazines?.let {
            add(AttachmentModifierBadge("初始备弹 $it 匣", WeaponBlue))
        }
        variant.maxMagazines?.let {
            add(AttachmentModifierBadge("最大备弹 $it 匣", WeaponBlue))
        }
        variant.fullReloadTimeText?.takeIf { it.isNotBlank() }?.let {
            add(AttachmentModifierBadge("全换 $it", WeaponAmber))
        }
        variant.partialReloadTimeText?.takeIf { it.isNotBlank() }?.let {
            add(AttachmentModifierBadge("战术换弹 $it", WeaponAmber))
        }
        variant.fireRateRpm?.let {
            add(AttachmentModifierBadge("射速 $it RPM", WeaponBlue))
        }
        variant.opticRangeMeters?.takeIf { it.isNotBlank() }?.let {
            add(AttachmentModifierBadge("瞄具倍距 $it", WeaponBlue))
        }
        variant.heatsinkOverheat?.let {
            add(AttachmentModifierBadge("过热上限 $it", WeaponAmber))
        }
        variant.heatsinkCooldown?.let {
            add(AttachmentModifierBadge("冷却 ${formatCleanDouble(it)}/s", WeaponGreen))
        }
        variant.heatsinkTempPerShot?.let {
            add(AttachmentModifierBadge("单发升温 ${formatCleanDouble(it)}", WeaponAmber))
        }
        variant.heatsinkTempPerSecond?.let {
            add(AttachmentModifierBadge("每秒升温 ${formatCleanDouble(it)}", WeaponAmber))
        }
        variant.functionalityZh?.takeIf { it.isNotBlank() }?.let {
            add(AttachmentModifierBadge("功能：$it", WeaponBlue))
        }
    }
}

private fun deltaColor(delta: String, positiveIsGood: Boolean): Color {
    val trimmed = delta.trim()
    val num = trimmed.removeSuffix("%").toDoubleOrNull()
    if (num == null || num == 0.0) return Color.LightGray
    val isPositive = num > 0.0
    return if (isPositive == positiveIsGood) WeaponGreen else WeaponRed
}

private fun formatCurrencyCost(amount: Int?, currencyType: String?): String? {
    if (amount == null && currencyType.isNullOrBlank()) return null
    val currencyZh = when (currencyType?.lowercase()) {
        "medals", "medal" -> "奖章"
        "super_credits", "sc" -> "超级点券"
        "requisition", "req" -> "申购点"
        "free" -> "免费解锁"
        null -> ""
        else -> currencyType
    }
    return when {
        currencyType?.lowercase() == "free" -> "免费解锁"
        amount != null && currencyZh.isNotBlank() -> "$amount $currencyZh"
        amount != null -> "$amount"
        else -> currencyZh
    }
}

@Composable
private fun WeaponQuickStatTile(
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
private fun WeaponBadge(text: String, tint: Color) {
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
private fun WeaponTagChip(text: String) {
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
private fun WeaponFieldRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Color.LightGray, fontSize = 13.sp)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
        )
    }
}
