package cn.antares.helldiver_trainer.ui.wiki

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.antares.helldiver_trainer.data.wiki.model.ComponentMatchupResult
import cn.antares.helldiver_trainer.data.wiki.model.ConflictStatus
import cn.antares.helldiver_trainer.data.wiki.model.DamageComponentKind
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartState
import cn.antares.helldiver_trainer.data.wiki.model.MatchVerdict
import cn.antares.helldiver_trainer.data.wiki.model.MatchupEvaluation
import cn.antares.helldiver_trainer.data.wiki.model.WeaponAttackDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponChargeProfile
import cn.antares.helldiver_trainer.data.wiki.model.WeaponConfigDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponDamageComponentDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponDetail
import cn.antares.helldiver_trainer.data.wiki.model.WeaponHeatProfile
import cn.antares.helldiver_trainer.data.wiki.model.WikiEntryDetail
import cn.antares.helldiver_trainer.data.wiki.model.WikiFact
import cn.antares.helldiver_trainer.data.wiki.model.WikiFactStatus
import cn.antares.helldiver_trainer.data.wiki.model.WikiIndexItem
import cn.antares.helldiver_trainer.data.wiki.model.formatDisplay
import cn.antares.helldiver_trainer.util.widget.SuperButton
import cn.antares.helldiver_trainer.viewmodel.WikiLoadState
import kotlin.math.roundToInt

private val MatchupAmber = Color(0xFFFFB74D)
private val MatchupGreen = Color(0xFF81C784)
private val MatchupRed = Color(0xFFFF8A80)
private val MatchupBlue = Color(0xFF64B5F6)

private val QUICK_TARGET_ENEMY_IDS = listOf(
    "hd2.enemy.scavenger",
    "hd2.enemy.charger",
    "hd2.enemy.hulk_bruiser",
    "hd2.enemy.bile_titan",
)

/**
 * 武器「数据与对位」Tab 完整滚动视图。
 */
@Composable
fun WeaponDataMatchupTabContent(
    weapon: WeaponDetail,
    selectedConfigId: String?,
    selectedAttackId: String?,
    availableEnemies: List<WikiIndexItem>,
    targetEnemyId: String?,
    targetEnemyDetail: WikiEntryDetail?,
    targetPartId: String?,
    targetPartState: EnemyPartState,
    weaponMatchupState: WikiLoadState<MatchupEvaluation>?,
    onSelectConfig: (String) -> Unit,
    onSelectAttack: (String) -> Unit,
    onSelectTargetEnemy: (String) -> Unit,
    onSelectTargetPart: (String) -> Unit,
    onSelectTargetPartState: (EnemyPartState) -> Unit,
    onRetryMatchup: () -> Unit,
    onOpenEnemyAnatomy: (String, String?) -> Unit,
    sourcesSection: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        weaponDataMatchupItems(
            weapon = weapon,
            selectedConfigId = selectedConfigId,
            selectedAttackId = selectedAttackId,
            availableEnemies = availableEnemies,
            targetEnemyId = targetEnemyId,
            targetEnemyDetail = targetEnemyDetail,
            targetPartId = targetPartId,
            targetPartState = targetPartState,
            weaponMatchupState = weaponMatchupState,
            onSelectConfig = onSelectConfig,
            onSelectAttack = onSelectAttack,
            onSelectTargetEnemy = onSelectTargetEnemy,
            onSelectTargetPart = onSelectTargetPart,
            onSelectTargetPartState = onSelectTargetPartState,
            onRetryMatchup = onRetryMatchup,
            onOpenEnemyAnatomy = onOpenEnemyAnatomy,
            sourcesSection = sourcesSection,
        )
    }
}

/**
 * 将「数据与对位」Tab 的区块写入 [LazyListScope]。
 */
internal fun LazyListScope.weaponDataMatchupItems(
    weapon: WeaponDetail,
    selectedConfigId: String?,
    selectedAttackId: String?,
    availableEnemies: List<WikiIndexItem>,
    targetEnemyId: String?,
    targetEnemyDetail: WikiEntryDetail?,
    targetPartId: String?,
    targetPartState: EnemyPartState,
    weaponMatchupState: WikiLoadState<MatchupEvaluation>?,
    onSelectConfig: (String) -> Unit,
    onSelectAttack: (String) -> Unit,
    onSelectTargetEnemy: (String) -> Unit,
    onSelectTargetPart: (String) -> Unit,
    onSelectTargetPartState: (EnemyPartState) -> Unit,
    onRetryMatchup: () -> Unit,
    onOpenEnemyAnatomy: (String, String?) -> Unit,
    sourcesSection: @Composable () -> Unit,
) {
    val activeConfig = weapon.configurations.firstOrNull { it.configId == selectedConfigId }
        ?: weapon.configurations.firstOrNull()
    val activeAttack = activeConfig?.attacks?.firstOrNull { it.attackId == selectedAttackId }
        ?: activeConfig?.attacks?.firstOrNull()

    if (activeConfig != null) {
        item(key = "weapon_config_attack_selector") {
            WeaponConfigAttackSelectorCard(
                configurations = weapon.configurations,
                activeConfig = activeConfig,
                activeAttack = activeAttack,
                onSelectConfig = onSelectConfig,
                onSelectAttack = onSelectAttack,
            )
        }
        item(key = "weapon_handling_ammo") {
            WeaponHandlingAndAmmoCard(config = activeConfig)
        }
        if (hasSpecialMechanics(activeConfig)) {
            item(key = "weapon_special_mechanics") {
                WeaponSpecialMechanicsCard(config = activeConfig)
            }
        }
        if (activeAttack != null) {
            item(key = "weapon_damage_components") {
                WeaponDamageComponentsCard(attack = activeAttack)
            }
        }
    }

    item(key = "weapon_reverse_matchup") {
        WeaponReverseMatchupCard(
            availableEnemies = availableEnemies,
            targetEnemyId = targetEnemyId,
            targetEnemyDetail = targetEnemyDetail,
            targetPartId = targetPartId,
            targetPartState = targetPartState,
            weaponMatchupState = weaponMatchupState,
            onSelectTargetEnemy = onSelectTargetEnemy,
            onSelectTargetPart = onSelectTargetPart,
            onSelectTargetPartState = onSelectTargetPartState,
            onRetryMatchup = onRetryMatchup,
            onOpenEnemyAnatomy = onOpenEnemyAnatomy,
        )
    }

    item(key = "weapon_data_sources") {
        sourcesSection()
    }

    item(key = "weapon_data_bottom_spacer") {
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun WeaponConfigAttackSelectorCard(
    configurations: List<WeaponConfigDetail>,
    activeConfig: WeaponConfigDetail,
    activeAttack: WeaponAttackDetail?,
    onSelectConfig: (String) -> Unit,
    onSelectAttack: (String) -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "配置 / 弹药与攻击模式",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )

            if (configurations.size > 1) {
                Text(text = "武器配置 / 形态", color = Color.LightGray, fontSize = 12.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    configurations.forEach { cfg ->
                        WikiFilterChip(
                            label = cfg.labelZh,
                            selected = cfg.configId == activeConfig.configId,
                            onClick = { onSelectConfig(cfg.configId) },
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = activeConfig.labelZh,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    activeConfig.modelCode?.takeIf { it.isNotBlank() }?.let { code ->
                        MatchupStatusTag(text = code, tint = MatchupBlue)
                    }
                }
            }

            if (activeConfig.attacks.isNotEmpty()) {
                Text(text = "攻击模式 / 蓄力档位", color = Color.LightGray, fontSize = 12.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    activeConfig.attacks.forEach { atk ->
                        WikiFilterChip(
                            label = atk.nameZh,
                            selected = atk.attackId == activeAttack?.attackId,
                            onClick = { onSelectAttack(atk.attackId) },
                        )
                    }
                }
            }

            if (activeConfig.fireModes.isNotEmpty() || !activeConfig.roundType.isNullOrBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    activeConfig.roundType?.takeIf { it.isNotBlank() }?.let { rt ->
                        MatchupStatusTag(text = "装填：$rt", tint = MatchupBlue)
                    }
                    activeConfig.fireModes.forEach { mode ->
                        MatchupStatusTag(text = mode, tint = primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun WeaponHandlingAndAmmoCard(config: WeaponConfigDetail) {
    val primary = MaterialTheme.colorScheme.primary
    val recoil = config.recoilProfile

    val handlingMetrics = buildList {
        config.ergonomics.takeIfDisplayable()?.let { add("人机工效" to it) }
        config.sway.takeIfDisplayable()?.let { add("晃动系数" to it) }
        config.recoilPanel.takeIfDisplayable()?.let { add("面板后坐力" to it) }
        if (recoil != null) {
            if (recoil.driftX != null || recoil.driftY != null) {
                add(
                    "漂移 (X / Y)" to "${recoil.driftX?.let(::formatCleanDouble) ?: "-"} / ${
                        recoil.driftY?.let(::formatCleanDouble) ?: "-"
                    }",
                )
            }
            if (recoil.climbX != null || recoil.climbY != null) {
                add(
                    "爬升 (X / Y)" to "${recoil.climbX?.let(::formatCleanDouble) ?: "-"} / ${
                        recoil.climbY?.let(::formatCleanDouble) ?: "-"
                    }",
                )
            }
            if (recoil.spreadX != null || recoil.spreadY != null) {
                add(
                    "散布 (水平 / 垂直)" to "${recoil.spreadX?.let(::formatCleanDouble) ?: "-"} / ${
                        recoil.spreadY?.let(::formatCleanDouble) ?: "-"
                    }",
                )
            }
        }
        config.noiseLevel?.takeIf { it.isNotBlank() }?.let {
            add("声音档位" to translateNoiseLevel(it))
        }
        if (config.scopeOptionsMeters.isNotEmpty()) {
            add("瞄具倍距" to config.scopeOptionsMeters.joinToString(" / ") { "${it}m" })
        }
    }

    val ammoAndReloadMetrics = buildList {
        config.fireRateRpm.takeIfDisplayable()?.let { add("射速" to it) }
        if (config.magazineCapacity.status == WikiFactStatus.KNOWN &&
            config.magazineCapacity.value != null
        ) {
            val chamberText =
                config.chamberCapacity?.takeIf { it > 0 }?.let { " (+$it 膛内)" }.orEmpty()
            add("弹匣容量" to "${config.magazineCapacity.value} 发$chamberText")
        } else {
            config.magazineCapacity.takeIfDisplayable()?.let { add("弹匣容量" to it) }
        }
        config.startingReserve.takeIfDisplayable()?.let { add("初始备弹" to it) }
        config.maxReserve.takeIfDisplayable()?.let { add("最大备弹" to it) }
        config.supplyBoxRefill.takeIfDisplayable()?.let { add("补给箱回弹" to it) }
        config.ammoBoxRefill.takeIfDisplayable()?.let { add("弹药箱回弹" to it) }
        config.reloadTimeSeconds.takeIfDisplayable()?.let { add("空仓换弹" to it) }
        config.tacticalReloadTimeSeconds.takeIfDisplayable()?.let { add("战术换弹" to it) }
        config.roundsReloadFirstSeconds?.let {
            add("单发装填(首颗)" to "${formatCleanDouble(it)} 秒")
        }
        config.roundsReloadEachSeconds?.let {
            add("单发装填(每颗)" to "${formatCleanDouble(it)} 秒")
        }
        config.roundsReloadFullSeconds?.let {
            add("单发装填(全满)" to "${formatCleanDouble(it)} 秒")
        }
    }

    if (handlingMetrics.isEmpty() && ammoAndReloadMetrics.isEmpty()) return

    WikiSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "操控、装填与弹药储备",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )

            if (handlingMetrics.isNotEmpty()) {
                Text(text = "操控与弹道散布", color = Color.LightGray, fontSize = 12.sp)
                MetricGrid(items = handlingMetrics)
            }

            if (handlingMetrics.isNotEmpty() && ammoAndReloadMetrics.isNotEmpty()) {
                HorizontalDivider(color = WikiBorderColor)
            }

            if (ammoAndReloadMetrics.isNotEmpty()) {
                Text(text = "弹药、补给与换弹耗时", color = Color.LightGray, fontSize = 12.sp)
                MetricGrid(items = ammoAndReloadMetrics)
            }
        }
    }
}

@Composable
private fun WeaponSpecialMechanicsCard(config: WeaponConfigDetail) {
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "专属机制参数",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )

            config.heatProfile?.let { heat ->
                HeatProfileBlock(heat)
            }
            config.chargeProfile?.let { charge ->
                ChargeProfileBlock(charge)
            }
            if (config.fuseSeconds.status == WikiFactStatus.KNOWN || config.cookable != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(WikiPanelBg)
                        .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "投掷引信机制",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (config.fuseSeconds.status == WikiFactStatus.KNOWN) {
                        DataRow("引信时间", config.fuseSeconds.formatDisplay())
                    }
                    config.cookable?.let { canCook ->
                        DataRow(
                            "温雷机制",
                            if (canCook) "可温雷（捏雷可缩短落地引爆延迟）" else "不可温雷",
                        )
                    }
                }
            }
            config.staminaCostRatio?.let { ratio ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(WikiPanelBg)
                        .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "近战消耗",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    DataRow("每次攻击耐力消耗", "${formatCleanDouble(ratio * 100.0)}%")
                }
            }
        }
    }
}

@Composable
private fun HeatProfileBlock(heat: WeaponHeatProfile) {
    val metrics = buildList {
        heat.overheatTemp?.let { add("过热阈值" to formatCleanDouble(it)) }
        heat.chargeTimeSeconds?.let { add("预热时间" to "${formatCleanDouble(it)} 秒") }
        heat.heatPerShot?.let { add("单发产热" to formatCleanDouble(it)) }
        heat.heatPerSecond?.let { add("每秒产热" to formatCleanDouble(it)) }
        heat.coolRateNormal?.let { add("常温冷却" to "${formatCleanDouble(it)}/秒") }
        heat.coolRateCold?.let { add("极寒冷却" to "${formatCleanDouble(it)}/秒") }
        heat.coolRateHot?.let { add("炎热冷却" to "${formatCleanDouble(it)}/秒") }
        heat.overheatCoolRate?.let { add("过热冷却" to "${formatCleanDouble(it)}/秒") }
        heat.needsReloadOnOverheat?.let {
            add("过热处理" to if (it) "必须更换散热器" else "可自动冷却恢复")
        }
    }
    if (metrics.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(WikiPanelBg)
            .border(1.dp, MatchupAmber.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "散热器温控参数",
            color = MatchupAmber,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
        MetricGrid(items = metrics, cellBackgroundColor = WikiCardBg)
    }
}

@Composable
private fun ChargeProfileBlock(charge: WeaponChargeProfile) {
    val metrics = buildList {
        if (charge.stagesSeconds.isNotEmpty()) {
            add("蓄力阶段" to charge.stagesSeconds.joinToString(" → ") { "${formatCleanDouble(it)}s" })
        }
        if (charge.velocityMultiplierMin != null || charge.velocityMultiplierMax != null) {
            val minV = charge.velocityMultiplierMin?.let(::formatCleanDouble) ?: "-"
            val maxV = charge.velocityMultiplierMax?.let(::formatCleanDouble) ?: "-"
            add("初速倍率" to "${minV}x ~ ${maxV}x")
        }
        if (charge.damageMultiplierMin != null || charge.damageMultiplierMax != null) {
            val minD = charge.damageMultiplierMin?.let(::formatCleanDouble) ?: "-"
            val maxD = charge.damageMultiplierMax?.let(::formatCleanDouble) ?: "-"
            add("伤害倍率" to "${minD}x ~ ${maxD}x")
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(WikiPanelBg)
            .border(1.dp, MatchupBlue.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "蓄力区间与倍率",
                color = MatchupBlue,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (charge.hasOverchargeSelfDestruct) {
                MatchupStatusTag(text = "过充会自爆", tint = MatchupRed)
            }
        }
        if (metrics.isNotEmpty()) {
            MetricGrid(items = metrics, cellBackgroundColor = WikiCardBg)
        }
    }
}

@Composable
private fun WeaponDamageComponentsCard(attack: WeaponAttackDetail) {
    val primary = MaterialTheme.colorScheme.primary
    WikiSurfaceCard(modifier = Modifier.fillMaxWidth()) {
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
                    text = "伤害分量与弹道剖面 · ${attack.nameZh}",
                    color = primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (attack.components.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(WikiPanelBg)
                        .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    DataRow("面板伤害", attack.damage.formatDisplay())
                    DataRow("穿甲等级", attack.armorPenetration.formatDisplay())
                }
            } else {
                attack.components.forEach { comp ->
                    WeaponDamageComponentBox(comp = comp, primary = primary)
                }
            }
        }
    }
}

@Composable
private fun WeaponDamageComponentBox(
    comp: WeaponDamageComponentDetail,
    primary: Color,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(WikiPanelBg)
            .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = comp.labelZh,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            MatchupStatusTag(text = comp.componentKind.labelZh, tint = primary)
            comp.deliveryType?.takeIf { it.isNotBlank() }?.let { dt ->
                MatchupStatusTag(text = translateDeliveryType(dt), tint = MatchupBlue)
            }
            comp.element?.takeIf { it.isNotBlank() }?.let { el ->
                MatchupStatusTag(text = translateElement(el), tint = MatchupAmber)
            }
            if (comp.pelletCount > 1) {
                MatchupStatusTag(text = "×${comp.pelletCount} 弹丸", tint = MatchupGreen)
            }
            if (comp.isShrapnel) {
                MatchupStatusTag(text = "破片", tint = MatchupRed)
            }
        }

        if (comp.componentKind != DamageComponentKind.STATUS) {
            val baseMetrics = buildList {
                add("常规伤害" to comp.normalDamage.formatDisplay())
                add("耐久伤害" to comp.durableDamage.formatDisplay())
                if (comp.armorPenetrationAngles.isEmpty()) {
                    add("穿甲等级" to comp.armorPenetration.formatDisplay())
                }
                comp.demolitionForce.takeIfDisplayable()?.let { add("摧毁力" to it) }
                comp.staggerForce.takeIfDisplayable()?.let { add("踉跄力" to it) }
                comp.pushForce.takeIfDisplayable()?.let { add("击退力" to it) }
                comp.hitsPerSecond?.let { add("命中频率" to "${formatCleanDouble(it)} 次/秒") }
            }
            MetricGrid(items = baseMetrics, cellBackgroundColor = WikiCardBg)
        }

        if (comp.armorPenetrationAngles.isNotEmpty()) {
            val angleLabels = listOf("直射", "小角", "大角", "极角")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                comp.armorPenetrationAngles.forEachIndexed { idx, apVal ->
                    val label = angleLabels.getOrElse(idx) { "角度${idx + 1}" }
                    val (_, tint) = weaponApLabelAndTint(apVal)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(WikiCardBg)
                            .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                            .padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(label, color = Color.LightGray, fontSize = 10.sp)
                        Text(
                            text = "AP$apVal",
                            color = tint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        val explosionMetrics = buildList {
            comp.innerRadiusMeters?.let { add("内环满伤半径" to "${formatCleanDouble(it)} m") }
            comp.outerRadiusMeters?.let { add("外环衰减半径" to "${formatCleanDouble(it)} m") }
            comp.shockwaveRadiusMeters?.let { add("冲击波半径" to "${formatCleanDouble(it)} m") }
            comp.explosionFalloffMode?.takeIf { it.isNotBlank() }?.let {
                add("衰减曲线" to it)
            }
            comp.aoeDurationSeconds?.let { add("持续时间" to "${formatCleanDouble(it)} 秒") }
        }
        if (explosionMetrics.isNotEmpty()) {
            HorizontalDivider(color = WikiBorderColor)
            Text(text = "范围爆炸 / 区域参数", color = Color.LightGray, fontSize = 11.sp)
            MetricGrid(items = explosionMetrics, cellBackgroundColor = WikiCardBg)
        }

        comp.projectileMetrics?.let { proj ->
            val projMetrics = buildList {
                proj.caliberMm?.let { add("口径" to "${formatCleanDouble(it)} mm") }
                proj.velocityMps?.let { add("初速" to "${formatCleanDouble(it)} m/s") }
                proj.massGrams?.let { add("弹重" to "${formatCleanDouble(it)} g") }
                proj.gravity?.let { add("重力系数" to formatCleanDouble(it)) }
                proj.drag?.let { add("空气阻力" to formatCleanDouble(it)) }
                proj.penetrationSlow?.let { add("穿甲减速" to formatCleanDouble(it)) }
                proj.armingDistanceMeters?.let { add("保险距离" to "${formatCleanDouble(it)} m") }
                proj.proximityRadiusMeters?.let { add("近炸半径" to "${formatCleanDouble(it)} m") }
                proj.explosionDelaySeconds?.let { add("引爆延迟" to "${formatCleanDouble(it)} 秒") }
                proj.lifetimeSeconds?.let { add("弹体存续" to "${formatCleanDouble(it)} 秒") }
            }
            if (projMetrics.isNotEmpty()) {
                HorizontalDivider(color = WikiBorderColor)
                Text(text = "弹道物理参数", color = Color.LightGray, fontSize = 11.sp)
                MetricGrid(items = projMetrics, cellBackgroundColor = WikiCardBg)
            }
        }

        comp.specialDeliveryMetrics?.let { sp ->
            val spMetrics = buildList {
                sp.rangeMeters?.let { add("有效射程" to "${formatCleanDouble(it)} m") }
                sp.falloffStartMeters?.let { add("衰减起点" to "${formatCleanDouble(it)} m") }
                sp.falloffReverseStartMeters?.let {
                    add(
                        "近距增强/反向衰减" to "${
                            formatCleanDouble(
                                it,
                            )
                        } m",
                    )
                }
                sp.aimAngleDegrees?.let { add("散布/锥角" to "${formatCleanDouble(it)}°") }
                sp.spreadRangeMeters?.let { add("扩散范围" to "${formatCleanDouble(it)} m") }
                sp.chainAngleDegrees?.let { add("电弧跳弹角" to "${formatCleanDouble(it)}°") }
                sp.chainLengthMeters?.let { add("连锁跳跃距离" to "${formatCleanDouble(it)} m") }
                sp.splits?.let { add("分裂次数" to "$it 次") }
            }
            if (spMetrics.isNotEmpty()) {
                HorizontalDivider(color = WikiBorderColor)
                Text(text = "光束 / 电弧 / 喷射参数", color = Color.LightGray, fontSize = 11.sp)
                MetricGrid(items = spMetrics, cellBackgroundColor = WikiCardBg)
            }
        }

        if (comp.inflictedStatusEffects.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                comp.inflictedStatusEffects.forEach { st ->
                    MatchupStatusTag(
                        text = "${st.labelZh} +${formatCleanDouble(st.value)}",
                        tint = MatchupAmber,
                    )
                }
            }
        }

        comp.condition?.takeIf { it.isNotBlank() }?.let { cond ->
            Text(
                text = "触发条件：$cond",
                color = Color.LightGray,
                fontSize = 11.sp,
            )
        }
    }
}

/**
 * 武器反向对位模拟器卡片：选定目标敌人与部位，实时计算单发伤害、破甲/击杀发数并提供跳转敌人解剖页按钮。
 */
@Composable
fun WeaponReverseMatchupCard(
    availableEnemies: List<WikiIndexItem>,
    targetEnemyId: String?,
    targetEnemyDetail: WikiEntryDetail?,
    targetPartId: String?,
    targetPartState: EnemyPartState,
    weaponMatchupState: WikiLoadState<MatchupEvaluation>?,
    onSelectTargetEnemy: (String) -> Unit,
    onSelectTargetPart: (String) -> Unit,
    onSelectTargetPartState: (EnemyPartState) -> Unit,
    onRetryMatchup: () -> Unit,
    onOpenEnemyAnatomy: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    var pickerExpanded by remember { mutableStateOf(false) }
    var searchKeyword by remember { mutableStateOf("") }

    val quickEnemies = remember(availableEnemies) {
        val byId = availableEnemies.associateBy { it.entryId }
        QUICK_TARGET_ENEMY_IDS.mapNotNull { byId[it] }
    }
    val selectedEnemyIndex = remember(availableEnemies, targetEnemyId) {
        availableEnemies.firstOrNull { it.entryId == targetEnemyId }
    }
    val filteredEnemies = remember(availableEnemies, searchKeyword) {
        val q = searchKeyword.trim().lowercase()
        if (q.isEmpty()) {
            availableEnemies
        } else {
            availableEnemies.filter { enemy ->
                enemy.nameZh.lowercase().contains(q) ||
                        (enemy.nameEn?.lowercase()?.contains(q) == true) ||
                        enemy.entryId.lowercase().contains(q) ||
                        enemy.normalizedNameZhCompact.contains(q) ||
                        (enemy.normalizedNameEnCompact?.contains(q) == true)
            }
        }
    }
    val enemyParts = targetEnemyDetail?.enemy?.parts.orEmpty()

    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "武器反向对位模拟器",
                color = primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )

            if (availableEnemies.isEmpty()) {
                Text("暂无可用的敌人索引数据", color = Color.LightGray, fontSize = 13.sp)
            } else {
                if (quickEnemies.isNotEmpty()) {
                    Text(text = "常用靶标", color = Color.LightGray, fontSize = 12.sp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickEnemies.forEach { enemy ->
                            WikiFilterChip(
                                label = enemy.nameZh,
                                selected = enemy.entryId == targetEnemyId,
                                onClick = {
                                    pickerExpanded = false
                                    onSelectTargetEnemy(enemy.entryId)
                                },
                            )
                        }
                    }
                }

                // 敌人下拉选择触发器
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(WikiPanelBg)
                        .border(
                            1.dp,
                            if (pickerExpanded) primary else WikiBorderColor,
                            RoundedCornerShape(8.dp),
                        )
                        .clickable { pickerExpanded = !pickerExpanded }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedEnemyIndex?.nameZh ?: "选择目标敌人",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (selectedEnemyIndex != null) {
                            val sub = listOfNotNull(
                                selectedEnemyIndex.enemyFaction?.labelZh,
                                selectedEnemyIndex.enemySizeClass?.labelZh,
                                selectedEnemyIndex.nameEn,
                            ).joinToString(" · ")
                            Text(
                                text = sub,
                                color = Color.LightGray,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = "展开敌人列表",
                        tint = Color.LightGray,
                    )
                }

                if (pickerExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(WikiPanelBg)
                            .border(1.dp, primary.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = searchKeyword,
                            onValueChange = { searchKeyword = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    "筛选敌人名称（支持中英文）",
                                    color = Color.LightGray,
                                    fontSize = 12.sp,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            trailingIcon = {
                                if (searchKeyword.isNotEmpty()) {
                                    IconButton(onClick = { searchKeyword = "" }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Clear,
                                            contentDescription = "清空",
                                            tint = Color.LightGray,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = WikiCardBg,
                                unfocusedContainerColor = WikiCardBg,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = primary,
                                unfocusedBorderColor = WikiBorderColor,
                                cursorColor = primary,
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (filteredEnemies.isEmpty()) {
                                Text(
                                    text = "未找到匹配敌人",
                                    color = Color.LightGray,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(8.dp),
                                )
                            } else {
                                filteredEnemies.forEach { enemy ->
                                    val isSelected = enemy.entryId == targetEnemyId
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                if (isSelected) primary.copy(alpha = 0.16f) else WikiCardBg,
                                            )
                                            .clickable {
                                                pickerExpanded = false
                                                searchKeyword = ""
                                                onSelectTargetEnemy(enemy.entryId)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = enemy.nameZh,
                                                color = if (isSelected) primary else Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            val meta = listOfNotNull(
                                                enemy.enemyFaction?.labelZh,
                                                enemy.enemySizeClass?.labelZh,
                                                enemy.nameEn,
                                            ).joinToString(" · ")
                                            if (meta.isNotEmpty()) {
                                                Text(
                                                    text = meta,
                                                    color = Color.LightGray,
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (enemyParts.isNotEmpty()) {
                    Text(text = "目标部位", color = Color.LightGray, fontSize = 12.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        enemyParts.forEach { part ->
                            val apText =
                                if (part.armor.status == WikiFactStatus.KNOWN && part.armor.value != null) {
                                    " AV${part.armor.value}"
                                } else {
                                    ""
                                }
                            WikiFilterChip(
                                label = "${part.nameZh}$apText",
                                selected = part.partId == targetPartId,
                                onClick = { onSelectTargetPart(part.partId) },
                            )
                        }
                    }

                    Text(text = "目标部位状态", color = Color.LightGray, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EnemyPartState.entries.forEach { st ->
                            WikiFilterChip(
                                label = st.labelZh,
                                selected = st == targetPartState,
                                onClick = { onSelectTargetPartState(st) },
                            )
                        }
                    }
                }
            }

            when (weaponMatchupState) {
                null -> Unit

                is WikiLoadState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = primary, modifier = Modifier.size(28.dp))
                    }
                }

                is WikiLoadState.Error -> {
                    WikiErrorBox(
                        message = weaponMatchupState.message,
                        showRetry = !weaponMatchupState.isUnsupportedVersion,
                        onRetry = onRetryMatchup,
                    )
                }

                is WikiLoadState.Content -> {
                    val eval = weaponMatchupState.value
                    val rule = eval.ruleResult

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MatchupStatusTag(
                            text = rule.overallVerdict.labelZh,
                            tint = matchupVerdictColor(rule.overallVerdict, primary),
                        )
                        MatchupStatusTag(text = "规则推算", tint = MatchupBlue)
                        if (eval.matchedEvidences.isNotEmpty()) {
                            MatchupStatusTag(text = "实测记录", tint = MatchupGreen)
                        }
                        if (rule.overallVerdict == MatchVerdict.UNKNOWN || rule.missingReasons.isNotEmpty()) {
                            MatchupStatusTag(text = "待核验", tint = MatchupAmber)
                        }
                    }

                    if (eval.conflictStatus == ConflictStatus.NEEDS_REVIEW) {
                        val evidenceVerdict =
                            eval.matchedEvidences.firstOrNull()?.verdict?.labelZh ?: "未知"
                        MatchupWarningBanner(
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
                            color = MatchupAmber,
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
                        DataRow(
                            "单发部位伤害估算",
                            rule.totalPartDamagePerShot?.let { formatMatchupNumber(it) }
                                ?: "待核验",
                        )
                        DataRow(
                            "单发主体伤害估算",
                            rule.totalMainDamagePerShot?.let { formatMatchupNumber(it) }
                                ?: "待核验",
                        )
                        DataRow(
                            "预计破甲发数",
                            rule.estimatedShotsToBreak?.let { "$it 发" } ?: "待核验",
                        )
                        DataRow(
                            "预计击杀发数",
                            rule.estimatedShotsToKill?.let { "$it 发" } ?: "待核验",
                        )
                    }

                    if (rule.assumptions.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MatchupBlue.copy(alpha = 0.10f))
                                .border(
                                    1.dp,
                                    MatchupBlue.copy(alpha = 0.35f),
                                    RoundedCornerShape(8.dp),
                                )
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MatchupBlue,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "推算说明",
                                    color = MatchupBlue,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            rule.assumptions.forEach { note ->
                                Text(
                                    text = "• $note",
                                    color = Color.White.copy(alpha = 0.88f),
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                )
                            }
                        }
                    }

                    if (rule.componentResults.isNotEmpty()) {
                        Text(
                            text = "各分量对位明细",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        rule.componentResults.forEach { comp ->
                            WeaponMatchupComponentCard(comp = comp, primary = primary)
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
                }
            }

            if (targetEnemyId != null) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    SuperButton(
                        text = "前往敌人解剖页",
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        onClick = { onOpenEnemyAnatomy(targetEnemyId, targetPartId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun WeaponMatchupComponentCard(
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
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${comp.labelZh}（${comp.componentKind.labelZh}）",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (comp.pelletCount > 1) {
                    MatchupStatusTag(text = "×${comp.pelletCount}", tint = MatchupBlue)
                }
                if (comp.isShrapnel) {
                    MatchupStatusTag(text = "破片", tint = MatchupRed)
                }
            }
            MatchupStatusTag(
                text = comp.verdict.labelZh,
                tint = matchupVerdictColor(comp.verdict, primary),
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "穿甲倍率: ${comp.armorMultiplier?.let { formatMatchupNumber(it) } ?: "待核验"}",
                color = Color.LightGray,
                fontSize = 11.sp,
            )
            comp.explosiveMultiplier?.let {
                Text(
                    text = "爆炸倍率: ${formatMatchupNumber(it)}",
                    color = Color.LightGray,
                    fontSize = 11.sp,
                )
            }
            Text(
                text = "部位伤害: ${comp.estimatedPartDamage?.let { formatMatchupNumber(it) } ?: "待核验"}",
                color = Color.LightGray,
                fontSize = 11.sp,
            )
            Text(
                text = "主伤: ${comp.estimatedMainDamage?.let { formatMatchupNumber(it) } ?: "待核验"}",
                color = Color.LightGray,
                fontSize = 11.sp,
            )
        }
        if (comp.missingReasons.isNotEmpty()) {
            Text(
                text = "缺失项：${comp.missingReasons.joinToString("、")}",
                color = MatchupAmber,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun MetricGrid(
    items: List<Pair<String, String>>,
    cellBackgroundColor: Color = WikiPanelBg,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { pairRow ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pairRow.forEach { (label, value) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(cellBackgroundColor)
                            .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(label, color = Color.LightGray, fontSize = 10.sp)
                        Text(
                            text = value,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (pairRow.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MatchupWarningBanner(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MatchupAmber.copy(alpha = 0.14f))
            .border(1.dp, MatchupAmber.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Warning,
            contentDescription = null,
            tint = MatchupAmber,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(text = text, color = Color.White, fontSize = 12.sp)
    }
}

@Composable
private fun MatchupStatusTag(text: String, tint: Color) {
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
private fun DataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Color.LightGray, fontSize = 12.sp)
        Spacer(Modifier.width(8.dp))
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

private fun hasSpecialMechanics(config: WeaponConfigDetail): Boolean =
    config.heatProfile != null ||
            config.chargeProfile != null ||
            config.fuseSeconds.status == WikiFactStatus.KNOWN ||
            config.cookable != null ||
            config.staminaCostRatio != null

private fun <T> WikiFact<T>.takeIfDisplayable(): String? = when (status) {
    WikiFactStatus.KNOWN, WikiFactStatus.UNKNOWN, WikiFactStatus.UNLIMITED -> formatDisplay()
    WikiFactStatus.NOT_APPLICABLE -> null
}

private fun translateNoiseLevel(raw: String): String = when (raw.trim().lowercase()) {
    "silent", "suppressed" -> "消音（极低警觉半径）"
    "quiet", "low" -> "低噪音（近距警觉）"
    "medium", "moderate" -> "中等枪声（常规警觉）"
    "loud", "high" -> "高响度（远距警觉）"
    "very_loud", "extreme" -> "极高响度（大范围警觉）"
    else -> raw
}

private fun translateDeliveryType(raw: String): String = when (raw.trim().lowercase()) {
    "projectile", "ballistic" -> "弹道射弹"
    "beam", "laser" -> "持续光束"
    "arc" -> "电弧连锁"
    "explosion", "aoe" -> "范围爆炸"
    "spray", "stream" -> "喷射流"
    "melee" -> "近战挥砍"
    else -> raw
}

private fun translateElement(raw: String): String = when (raw.trim().lowercase()) {
    "ballistic", "kinetic" -> "实弹"
    "energy", "laser", "plasma" -> "能量"
    "explosive" -> "爆炸"
    "fire", "incendiary" -> "火焰"
    "acid", "caustic" -> "酸液/腐蚀"
    "arc", "electric" -> "电击"
    "gas" -> "毒气"
    else -> raw
}

private fun matchupVerdictColor(verdict: MatchVerdict, primary: Color): Color = when (verdict) {
    MatchVerdict.PENETRATES,
    MatchVerdict.STRIPS_ARMOR,
    MatchVerdict.KILLS,
        -> MatchupGreen

    MatchVerdict.REDUCED -> MatchupAmber
    MatchVerdict.RICOCHET,
    MatchVerdict.BLOCKED,
        -> MatchupRed

    MatchVerdict.UNKNOWN -> primary
}

private fun formatMatchupNumber(value: Double): String {
    val rounded = (value * 100.0).roundToInt() / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
}
