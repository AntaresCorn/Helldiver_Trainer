package cn.antares.helldiver_trainer.data.wiki.model

import kotlinx.serialization.Serializable

/**
 * 资料条目或字段所引用的原始出处元数据，用于详情页展示与核验溯源。
 */
@Serializable
data class WikiSource(
    val sourceId: String,
    val title: String,
    val sourceType: String,
    val location: String? = null,
    val url: String? = null,
    val verifiedDate: String? = null,
    val defaultPatch: String? = null,
    val license: String? = null,
    val attribution: String? = null,
)

/**
 * 资料条目的已核验别名（按语言区域区分），同时参与检索匹配与详情展示。
 */
@Serializable
data class WikiAlias(
    val locale: String,
    val text: String,
)

/**
 * 离线资料包根清单（`manifest.json`），描述数据协议版本、目录索引路径及各分类详情分片路径。
 */
@Serializable
data class WikiManifest(
    val schemaVersion: Int,
    val packVersion: String,
    val generatedFromAppVersion: String,
    val entryCount: Int,
    val indexPath: String,
    val detailPaths: Map<WikiKind, String>,
    val rulesPath: String = "files/wiki/rules.json",
    val anatomyPaths: Map<String, String> = emptyMap(),
    val anatomyAssetPaths: Map<String, String> = emptyMap(),
    val evidencePath: String = "files/wiki/matchups/evidence.json",
    val recommendationsPath: String = "files/wiki/matchups/recommendations.json",
    val enemyDefaultsPath: String? = null,
    val portraitAssetPaths: Map<String, String> = emptyMap(),
    val enemyWeaponAssetPaths: Map<String, String> = emptyMap(),
    val weaponAttachmentsPath: String? = null,
    val weaponAssetPaths: Map<String, String> = emptyMap(),
    val weaponAttachmentAssetPaths: Map<String, String> = emptyMap(),
)

/**
 * 规范化检索文本对：保留折叠空格后的 [text] 与去除全部空白的 [compact]，
 * 兼顾分词语境与无空格连写（如型号/中文简称）的精确及子串匹配。
 */
@Serializable
data class NormalizedTextPair(
    val text: String,
    val compact: String,
)

/**
 * 轻量级目录索引条目，在初始化时全量加载入内存。
 *
 * 仅携带列表筛选、排序与多档搜索所需的元数据及构建期预规范化文本，
 * 大体积数值与明细则下沉至按需加载的 [WikiDetailShard] 中。
 */
@Serializable
data class WikiIndexItem(
    val entryId: String,
    val kind: WikiKind,
    val nameZh: String,
    val nameEn: String? = null,
    val summary: String? = null,
    val iconKey: String? = null,
    val portraitAssetKey: String? = null,
    val stratagemCategory: StratagemCategory? = null,
    val weaponSlot: WeaponSlot? = null,
    val weaponClass: WeaponClass? = null,
    val enemyFaction: EnemyFaction? = null,
    val enemySizeClass: EnemySizeClass? = null,
    val modelCodes: List<String> = emptyList(),
    val directions: List<WikiDirection> = emptyList(),
    val trainingOrder: Int? = null,
    val normalizedNameZh: String,
    val normalizedNameZhCompact: String,
    val normalizedNameEn: String? = null,
    val normalizedNameEnCompact: String? = null,
    val normalizedAliases: List<NormalizedTextPair> = emptyList(),
    val normalizedModelCodes: List<NormalizedTextPair> = emptyList(),
    val weaponMaxAp: Int? = null,
    val weaponTraits: List<String> = emptyList(),
    val hasAttachments: Boolean = false,
)

/**
 * 索引包中预展开的有向关联边，支持正反向快速查询而无需加载详情分片。
 */
@Serializable
data class WikiIndexRelation(
    val ownerEntryId: String,
    val targetEntryId: String,
    val relationType: WikiRelationType,
    val isReverse: Boolean,
    val condition: String? = null,
    val sourceId: String? = null,
)

/**
 * 离线资料库目录索引包（`index.json`），汇总全部索引条目与预展开关联边。
 */
@Serializable
data class WikiIndexPack(
    val entries: List<WikiIndexItem> = emptyList(),
    val relations: List<WikiIndexRelation> = emptyList(),
)

/**
 * 战备与练习模式（旧版战备 ID 与排序序号）的映射信息。
 */
@Serializable
data class StratagemTrainingInfo(
    val legacyId: String,
    val order: Int,
)

@Serializable
data class WeaponProfileDetail(
    val configurations: List<WeaponConfigDetail> = emptyList(),
)

/**
 * 战备类条目的专有详情数据。
 */
@Serializable
data class StratagemDetail(
    val category: StratagemCategory,
    val directions: List<WikiDirection> = emptyList(),
    val callInSeconds: WikiFact<Double> = WikiFact.unknown(),
    val cooldownSeconds: WikiFact<Double> = WikiFact.unknown(),
    val uses: WikiFact<Int> = WikiFact.unknown(),
    val unlockRequirement: String? = null,
    val training: StratagemTrainingInfo? = null,
    val weaponProfile: WeaponProfileDetail? = null,
)

/**
 * 武器弹道与弹体物理参数。
 */
@Serializable
data class WeaponProjectileMetrics(
    val caliberMm: Double? = null,
    val velocityMps: Double? = null,
    val massGrams: Double? = null,
    val gravity: Double? = null,
    val drag: Double? = null,
    val penetrationSlow: Double? = null,
    val armingDistanceMeters: Double? = null,
    val proximityRadiusMeters: Double? = null,
    val explosionDelaySeconds: Double? = null,
    val lifetimeSeconds: Double? = null,
)

/**
 * 武器特殊投射机制参数（光束 / 电弧 / 喷射）。
 */
@Serializable
data class WeaponSpecialDeliveryMetrics(
    val rangeMeters: Double? = null,
    val falloffStartMeters: Double? = null,
    val falloffReverseStartMeters: Double? = null,
    val aimAngleDegrees: Double? = null,
    val spreadRangeMeters: Double? = null,
    val chainAngleDegrees: Double? = null,
    val chainLengthMeters: Double? = null,
    val splits: Int? = null,
)

/**
 * 武器伤害分量施加的异常状态强度。
 */
@Serializable
data class WeaponStatusApplication(
    val statusId: String,
    val labelZh: String,
    val value: Double,
)

@Serializable
data class WeaponDamageComponentDetail(
    val componentId: String,
    val labelZh: String,
    val componentKind: DamageComponentKind,
    val normalDamage: WikiFact<Int> = WikiFact.unknown(),
    val durableDamage: WikiFact<Int> = WikiFact.unknown(),
    val armorPenetration: WikiFact<Int> = WikiFact.unknown(),
    val innerRadiusMeters: Double? = null,
    val outerRadiusMeters: Double? = null,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
    val condition: String? = null,
    val deliveryType: String? = null,
    val element: String? = null,
    val pelletCount: Int = 1,
    val isShrapnel: Boolean = false,
    val armorPenetrationAngles: List<Int> = emptyList(),
    val demolitionForce: WikiFact<Int> = WikiFact.unknown(),
    val staggerForce: WikiFact<Int> = WikiFact.unknown(),
    val pushForce: WikiFact<Int> = WikiFact.unknown(),
    val shockwaveRadiusMeters: Double? = null,
    val explosionFalloffMode: String? = null,
    val aoeDurationSeconds: Double? = null,
    val hitsPerSecond: Double? = null,
    val projectileMetrics: WeaponProjectileMetrics? = null,
    val specialDeliveryMetrics: WeaponSpecialDeliveryMetrics? = null,
    val inflictedStatusEffects: List<WeaponStatusApplication> = emptyList(),
)

/**
 * 武器单种攻击模式的伤害与穿甲数值事实。
 */
@Serializable
data class WeaponAttackDetail(
    val attackId: String,
    val nameZh: String,
    val damage: WikiFact<Int> = WikiFact.unknown(),
    val armorPenetration: WikiFact<Int> = WikiFact.unknown(),
    val components: List<WeaponDamageComponentDetail> = emptyList(),
)

/**
 * 武器后坐力与散布曲线参数。
 */
@Serializable
data class WeaponRecoilProfile(
    val driftX: Double? = null,
    val driftY: Double? = null,
    val climbX: Double? = null,
    val climbY: Double? = null,
    val spreadX: Double? = null,
    val spreadY: Double? = null,
)

/**
 * 能量/激光武器散热器热量与冷却参数。
 */
@Serializable
data class WeaponHeatProfile(
    val overheatTemp: Double? = null,
    val chargeTimeSeconds: Double? = null,
    val heatPerShot: Double? = null,
    val heatPerSecond: Double? = null,
    val coolRateNormal: Double? = null,
    val coolRateCold: Double? = null,
    val coolRateHot: Double? = null,
    val overheatCoolRate: Double? = null,
    val needsReloadOnOverheat: Boolean? = null,
)

/**
 * 蓄力武器充能阶段与倍率参数。
 */
@Serializable
data class WeaponChargeProfile(
    val stagesSeconds: List<Double> = emptyList(),
    val velocityMultiplierMin: Double? = null,
    val velocityMultiplierMax: Double? = null,
    val damageMultiplierMin: Double? = null,
    val damageMultiplierMax: Double? = null,
    val hasOverchargeSelfDestruct: Boolean = false,
)

/**
 * 武器单一形态或弹药配置（如不同开火模式/装填构型）的规格明细。
 */
@Serializable
data class WeaponConfigDetail(
    val configId: String,
    val labelZh: String,
    val modelCode: String? = null,
    val magazineCapacity: WikiFact<Int> = WikiFact.unknown(),
    val fireRateRpm: WikiFact<Int> = WikiFact.unknown(),
    val fireModes: List<String> = emptyList(),
    val attacks: List<WeaponAttackDetail> = emptyList(),
    val roundType: String? = null,
    val chamberCapacity: Int? = null,
    val startingReserve: WikiFact<Int> = WikiFact.unknown(),
    val maxReserve: WikiFact<Int> = WikiFact.unknown(),
    val supplyBoxRefill: WikiFact<Int> = WikiFact.unknown(),
    val ammoBoxRefill: WikiFact<Int> = WikiFact.unknown(),
    val reloadTimeSeconds: WikiFact<Double> = WikiFact.unknown(),
    val tacticalReloadTimeSeconds: WikiFact<Double> = WikiFact.unknown(),
    val roundsReloadFirstSeconds: Double? = null,
    val roundsReloadEachSeconds: Double? = null,
    val roundsReloadFullSeconds: Double? = null,
    val ergonomics: WikiFact<Int> = WikiFact.unknown(),
    val sway: WikiFact<Double> = WikiFact.unknown(),
    val recoilPanel: WikiFact<Int> = WikiFact.unknown(),
    val recoilProfile: WeaponRecoilProfile? = null,
    val noiseLevel: String? = null,
    val scopeOptionsMeters: List<Int> = emptyList(),
    val staminaCostRatio: Double? = null,
    val fuseSeconds: WikiFact<Double> = WikiFact.unknown(),
    val cookable: Boolean? = null,
    val heatProfile: WeaponHeatProfile? = null,
    val chargeProfile: WeaponChargeProfile? = null,
)

/**
 * 武器获取途径与售价/债券信息。
 */
@Serializable
data class WeaponProcurement(
    val sourceZh: String? = null,
    val warbondNameZh: String? = null,
    val warbondPage: Int? = null,
    val costTextZh: String? = null,
    val currencyType: String? = null,
    val costAmount: Int? = null,
    val notesZh: String? = null,
    val sourceId: String? = null,
)

/**
 * 武器可挂载的配件槽位绑定条目。
 */
@Serializable
data class WeaponAttachmentMount(
    val slot: String,
    val attachmentId: String,
    val variantId: String = "default",
    val unlockLevel: Int? = null,
    val costRequisition: Int? = null,
    val isBuiltIn: Boolean = false,
    val isDefault: Boolean = false,
)

/**
 * 武器类条目的专有详情数据，包含槽位、子类、多配置列表及获取/机制/配件明细。
 */
@Serializable
data class WeaponDetail(
    val slot: WeaponSlot,
    val weaponClass: WeaponClass,
    val configurations: List<WeaponConfigDetail> = emptyList(),
    val weaponTraits: List<String> = emptyList(),
    val procurement: WeaponProcurement? = null,
    val functionalityParagraphs: List<String> = emptyList(),
    val tacticalTips: List<EnemyTacticalTip> = emptyList(),
    val knownIssues: List<String> = emptyList(),
    val attachments: List<WeaponAttachmentMount> = emptyList(),
)

/**
 * 武器配件槽位元数据。
 */
@Serializable
data class AttachmentSlotMeta(
    val slotId: String,
    val labelZh: String,
    val order: Int = 0,
)

/**
 * 武器配件的具体变体参数明细。
 */
@Serializable
data class WeaponAttachmentVariant(
    val variantId: String,
    val labelZh: String? = null,
    val ergonomicsDelta: String? = null,
    val swayDelta: String? = null,
    val horizontalRecoilDelta: String? = null,
    val verticalRecoilDelta: String? = null,
    val horizontalSpreadDelta: String? = null,
    val verticalSpreadDelta: String? = null,
    val magCapacity: Int? = null,
    val startMagazines: Int? = null,
    val maxMagazines: Int? = null,
    val fullReloadTimeText: String? = null,
    val partialReloadTimeText: String? = null,
    val fireRateRpm: Int? = null,
    val opticRangeMeters: String? = null,
    val heatsinkOverheat: Int? = null,
    val heatsinkCooldown: Double? = null,
    val heatsinkTempPerShot: Double? = null,
    val heatsinkTempPerSecond: Double? = null,
    val functionalityZh: String? = null,
)

/**
 * 全局武器配件库中的单个配件定义。
 */
@Serializable
data class WeaponAttachmentDefinition(
    val attachmentId: String,
    val slot: String,
    val nameZh: String,
    val nameEn: String? = null,
    val descriptionZh: String? = null,
    val imageAssetKey: String? = null,
    val sourceId: String? = null,
    val variants: List<WeaponAttachmentVariant> = emptyList(),
)

/**
 * 独立武器配件库资源包（`weapon_attachments.json`）。
 */
@Serializable
data class WeaponAttachmentsPack(
    val slots: List<AttachmentSlotMeta> = emptyList(),
    val attachments: List<WeaponAttachmentDefinition> = emptyList(),
)

@Serializable
data class EnemyHealthPoolDetail(
    val poolId: String,
    val labelZh: String,
    val maxHealth: WikiFact<Int> = WikiFact.unknown(),
    val bleedHealth: Int? = null,
    val bleedRatePerSecond: Double? = null,
    val isMain: Boolean = false,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

@Serializable
data class PartBreakEffectDetail(
    val effectType: PartBreakEffectType,
    val targetPartId: String? = null,
    val descriptionZh: String,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

/**
 * 敌人单个部位的护甲等级、弱点说明及独立溯源信息。
 */
@Serializable
data class EnemyPartDetail(
    val partId: String,
    val nameZh: String,
    val armor: WikiFact<Int> = WikiFact.unknown(),
    val notes: String? = null,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
    val healthPoolRef: String? = null,
    val durability: WikiFact<Double> = WikiFact.unknown(),
    val toMainRatio: WikiFact<Double> = WikiFact.unknown(),
    val damageCapToMain: Boolean = false,
    val explosionResistance: WikiFact<Double> = WikiFact.unknown(),
    val protectedByPartIds: List<String> = emptyList(),
    val onBreak: List<PartBreakEffectDetail> = emptyList(),
)

/**
 * 条目引言或背景摘录。
 */
@Serializable
data class WikiQuote(
    val textZh: String,
    val attributionZh: String? = null,
    val sourceId: String? = null,
)

/**
 * 条目历史版本变更记录。
 */
@Serializable
data class WikiChangeLogItem(
    val patchVersion: String,
    val date: String? = null,
    val changeType: WikiChangeType,
    val descriptionZh: String,
    val sourceId: String? = null,
)

/**
 * 默认元素伤害倍率定义。
 */
@Serializable
data class ElementalDefault(
    val elementId: String,
    val labelZh: String,
    val defaultMultiplier: Double = 1.0,
)

/**
 * 状态效果基线单行默认值。
 */
@Serializable
data class StatusEffectDefault(
    val statusId: String,
    val labelZh: String,
    val minThreshold: Double,
    val maxThreshold: Double,
    val damageMultiplier: Double = 1.0,
    val durationMultiplier: Double = 1.0,
)

/**
 * 一组状态效果默认阈值基线。
 */
@Serializable
data class StatusEffectBaseline(
    val baselineId: String,
    val labelZh: String,
    val entries: List<StatusEffectDefault> = emptyList(),
)

/**
 * 解析后的敌人元素倍率行，供详情页与问答引擎使用。
 */
data class ResolvedElementalMultiplier(
    val elementId: String,
    val labelZh: String,
    val multiplier: Double,
    val isCustom: Boolean,
)

/**
 * 解析后的敌人异常状态抗性行，供详情页与问答引擎使用。
 */
data class ResolvedStatusEffectRow(
    val statusId: String,
    val labelZh: String,
    val minThreshold: Double,
    val maxThreshold: Double,
    val damageMultiplier: Double,
    val durationMultiplier: Double,
    val immune: Boolean,
    val isCustom: Boolean,
    val isExtra: Boolean,
)

/**
 * 离线敌人默认元素倍率与状态基线配置包（`enemy_defaults.json`）。
 */
@Serializable
data class EnemyDefaultsPack(
    val elementalDefaults: List<ElementalDefault> = emptyList(),
    val statusBaselines: List<StatusEffectBaseline> = emptyList(),
    val statusFormulaNoteZh: String = "",
    val partTableFootnotesZh: List<String> = emptyList(),
    val sources: Map<String, WikiSource> = emptyMap(),
) {
    /**
     * 基于敌人声明的 [EnemyElementalProfile] 解析元素倍率表；未声明时返回空列表，不臆造默认值。
     */
    fun resolveElementalMultipliers(
        profile: EnemyElementalProfile?,
    ): List<ResolvedElementalMultiplier> {
        if (profile == null) return emptyList()
        val defaultsById = elementalDefaults.associateBy { it.elementId }
        val overridesById = profile.overrides.associateBy { it.elementId }
        if (!profile.useDefaultBaseline) {
            return profile.overrides.map { ov ->
                ResolvedElementalMultiplier(
                    elementId = ov.elementId,
                    labelZh = defaultsById[ov.elementId]?.labelZh ?: ov.elementId,
                    multiplier = ov.multiplier,
                    isCustom = true,
                )
            }
        }
        val baseRows = elementalDefaults.map { def ->
            val ov = overridesById[def.elementId]
            val finalMultiplier = ov?.multiplier ?: def.defaultMultiplier
            ResolvedElementalMultiplier(
                elementId = def.elementId,
                labelZh = def.labelZh,
                multiplier = finalMultiplier,
                isCustom = ov != null || finalMultiplier != def.defaultMultiplier,
            )
        }
        val extraOverrides = profile.overrides
            .filter { it.elementId !in defaultsById }
            .map { ov ->
                ResolvedElementalMultiplier(
                    elementId = ov.elementId,
                    labelZh = ov.elementId,
                    multiplier = ov.multiplier,
                    isCustom = true,
                )
            }
        return baseRows + extraOverrides
    }

    /**
     * 基于敌人声明的 [EnemyStatusEffectProfile] 解析异常状态抗性表；未声明时返回空列表，不臆造默认值。
     */
    fun resolveStatusEffects(
        profile: EnemyStatusEffectProfile?,
    ): List<ResolvedStatusEffectRow> {
        if (profile == null) return emptyList()
        val baseline = statusBaselines.firstOrNull { it.baselineId == profile.baselineId }
        val nonExtraOverrides = profile.overrides
            .filter { !it.isExtra }
            .associateBy { it.statusId }
        val baseRows = baseline?.entries.orEmpty().map { entry ->
            val ov = nonExtraOverrides[entry.statusId]
            ResolvedStatusEffectRow(
                statusId = entry.statusId,
                labelZh = ov?.labelZh?.takeIf { it.isNotBlank() } ?: entry.labelZh,
                minThreshold = ov?.minThreshold ?: entry.minThreshold,
                maxThreshold = ov?.maxThreshold ?: entry.maxThreshold,
                damageMultiplier = ov?.damageMultiplier ?: entry.damageMultiplier,
                durationMultiplier = ov?.durationMultiplier ?: entry.durationMultiplier,
                immune = ov?.immune ?: false,
                isCustom = ov != null,
                isExtra = false,
            )
        }
        val extraRows = profile.overrides
            .filter { it.isExtra }
            .map { extra ->
                ResolvedStatusEffectRow(
                    statusId = extra.statusId,
                    labelZh = extra.labelZh?.takeIf { it.isNotBlank() } ?: extra.statusId,
                    minThreshold = extra.minThreshold ?: 0.0,
                    maxThreshold = extra.maxThreshold ?: 0.0,
                    damageMultiplier = extra.damageMultiplier ?: 1.0,
                    durationMultiplier = extra.durationMultiplier ?: 1.0,
                    immune = extra.immune,
                    isCustom = true,
                    isExtra = true,
                )
            }
        return baseRows + extraRows
    }
}

/**
 * 敌人按难度划分的生成规则。
 */
@Serializable
data class EnemySpawningRule(
    val minDifficulty: Int? = null,
    val textZh: String,
)

/**
 * 敌人生成与出现条件说明。
 */
@Serializable
data class EnemySpawning(
    val summaryParagraphs: List<String> = emptyList(),
    val spawnTags: List<String> = emptyList(),
    val difficultyRules: List<EnemySpawningRule> = emptyList(),
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

/**
 * 敌人行为习性与增援机制说明。
 */
@Serializable
data class EnemyBehavior(
    val paragraphs: List<String> = emptyList(),
    val traits: List<String> = emptyList(),
    val canCallReinforcements: Boolean? = null,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

/**
 * 单个元素伤倍率覆写项。
 */
@Serializable
data class ElementalMultiplierOverride(
    val elementId: String,
    val multiplier: Double,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

/**
 * 敌人元素伤害倍率配置。
 */
@Serializable
data class EnemyElementalProfile(
    val useDefaultBaseline: Boolean = true,
    val overrides: List<ElementalMultiplierOverride> = emptyList(),
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

/**
 * 单项异常状态阈值/倍率覆写或额外条目。
 */
@Serializable
data class StatusEffectOverride(
    val statusId: String,
    val minThreshold: Double? = null,
    val maxThreshold: Double? = null,
    val damageMultiplier: Double? = null,
    val durationMultiplier: Double? = null,
    val immune: Boolean = false,
    val isExtra: Boolean = false,
    val labelZh: String? = null,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

/**
 * 敌人异常状态抗性配置。
 */
@Serializable
data class EnemyStatusEffectProfile(
    val baselineId: String,
    val overrides: List<StatusEffectOverride> = emptyList(),
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

/**
 * 敌人单段攻击伤害分量定义。
 */
@Serializable
data class EnemyAttackComponent(
    val componentId: String,
    val labelZh: String? = null,
    val damageType: EnemyDamageType,
    val standardDamage: WikiFact<Int> = WikiFact.unknown(),
    val durableDamage: WikiFact<Int> = WikiFact.unknown(),
    val armorPenetrationAngles: List<Int> = emptyList(),
    val staggerForce: WikiFact<Int> = WikiFact.unknown(),
    val pushForce: WikiFact<Int> = WikiFact.unknown(),
    val demolitionForce: WikiFact<Int> = WikiFact.unknown(),
    val innerRadiusMeters: Double? = null,
    val outerRadiusMeters: Double? = null,
    val shockwaveRadiusMeters: Double? = null,
    val damageSummaryZh: String? = null,
    val inflictedStatusEffects: List<String> = emptyList(),
    val notes: String? = null,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

/**
 * 敌人攻击方式或武器条目。
 */
@Serializable
data class EnemyAttack(
    val attackId: String,
    val nameZh: String,
    val imageAssetKey: String? = null,
    val descriptionZh: String? = null,
    val isPrimary: Boolean = false,
    val components: List<EnemyAttackComponent> = emptyList(),
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

/**
 * 敌人战术应对要点。
 */
@Serializable
data class EnemyTacticalTip(
    val textZh: String,
    val subTips: List<String> = emptyList(),
    val relatedEntryIds: List<String> = emptyList(),
    val sourceId: String? = null,
)

/**
 * 敌人类条目的专有详情数据，包含阵营、体型、族系键、分部位数据及生成/行为/抗性/攻击/战术等完整信息。
 */
@Serializable
data class EnemyDetail(
    val faction: EnemyFaction,
    val sizeClass: EnemySizeClass,
    val familyKey: String,
    val mainPoolId: String? = null,
    val pools: List<EnemyHealthPoolDetail> = emptyList(),
    val parts: List<EnemyPartDetail> = emptyList(),
    val subFactionZh: String? = null,
    val infoboxDescriptionZh: String? = null,
    val minDifficulty: WikiFact<Int>? = null,
    val staggerThreshold: WikiFact<Int>? = null,
    val pushThreshold: WikiFact<Int>? = null,
    val spawning: EnemySpawning? = null,
    val behavior: EnemyBehavior? = null,
    val elementalProfile: EnemyElementalProfile? = null,
    val statusEffectProfile: EnemyStatusEffectProfile? = null,
    val attacks: List<EnemyAttack> = emptyList(),
    val tacticalTips: List<EnemyTacticalTip> = emptyList(),
)

/**
 * 资料条目完整详情模型，按 [kind] 携带对应的 [stratagem]、[weapon] 或 [enemy] 专有载荷。
 */
@Serializable
data class WikiEntryDetail(
    val entryId: String,
    val kind: WikiKind,
    val nameZh: String,
    val nameEn: String? = null,
    val aliases: List<WikiAlias> = emptyList(),
    val summary: String? = null,
    val iconKey: String? = null,
    val portraitAssetKey: String? = null,
    val quote: WikiQuote? = null,
    val overviewZh: String? = null,
    val changeHistory: List<WikiChangeLogItem> = emptyList(),
    val sourceId: String,
    val verifiedPatch: String? = null,
    val stratagem: StratagemDetail? = null,
    val weapon: WeaponDetail? = null,
    val enemy: EnemyDetail? = null,
)

/**
 * 按 [WikiKind] 拆分的详情分片文件模型，在查看对应分类条目详情时按需懒加载。
 */
@Serializable
data class WikiDetailShard(
    val kind: WikiKind,
    val entries: Map<String, WikiEntryDetail> = emptyMap(),
    val sources: Map<String, WikiSource> = emptyMap(),
)

/**
 * 仓库层返回给 UI 的条目详情聚合包，同时附带当前分片内的来源字典以便解析溯源文案。
 */
data class WikiEntryBundle(
    val detail: WikiEntryDetail,
    val sources: Map<String, WikiSource>,
)

/**
 * 面向界面展示的关联条目模型，已将正反向关系映射为中文标签 [labelZh] 并关联目标索引项。
 */
data class WikiRelatedItem(
    val relationType: WikiRelationType,
    val isReverse: Boolean,
    val labelZh: String,
    val target: WikiIndexItem,
    val condition: String? = null,
    val sourceId: String? = null,
)

/**
 * 搜索命中原因分级枚举，用于界面展示命中依据并直观反映匹配权重。
 */
enum class WikiMatchReason(val labelZh: String) {
    CATALOG("目录"),
    EXACT_NAME("名称精确命中"),
    EXACT_MODEL("型号精确命中"),
    DIRECTION_EXACT("方向精确命中"),
    EXACT_ALIAS("别名精确命中"),
    PREFIX("前缀命中"),
    SUBSTRING("关键词命中"),
    DIRECTION_SUBSEQUENCE("方向序列命中"),
}

/**
 * 资料库查询请求参数，支持关键词/方向输入及按分类、槽位、阵营等维度的组合筛选。
 */
data class WikiSearchRequest(
    val text: String = "",
    val kind: WikiKind? = null,
    val stratagemCategory: StratagemCategory? = null,
    val weaponSlot: WeaponSlot? = null,
    val weaponClass: WeaponClass? = null,
    val enemyFaction: EnemyFaction? = null,
    val enemySizeClass: EnemySizeClass? = null,
    val weaponApFilter: WeaponApFilter? = null,
    val weaponTrait: String? = null,
)

/**
 * 单条搜索命中结果，捆绑索引条目与对应的 [matchReason]。
 */
data class WikiSearchHit(
    val item: WikiIndexItem,
    val matchReason: WikiMatchReason,
)
