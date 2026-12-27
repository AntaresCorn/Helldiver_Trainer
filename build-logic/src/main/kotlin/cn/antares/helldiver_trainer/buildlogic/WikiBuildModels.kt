package cn.antares.helldiver_trainer.buildlogic

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File

/**
 * 来源登记文件 `sources.json` 的根反序列化模型。
 */
@Serializable
data class SourcesFile(
    val sources: List<WikiSourceRecord> = emptyList(),
)

/**
 * 单条数据来源记录，用于追溯条目的版本与出处。
 */
@Serializable
data class WikiSourceRecord(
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

@Serializable
data class WikiAliasRecord(
    val locale: String,
    val text: String,
)

@Serializable
data class WikiRelationInput(
    val type: String,
    val targetId: String,
    val sourceId: String? = null,
    val condition: String? = null,
)

@Serializable
enum class FactStatus {
    @SerialName("known")
    KNOWN,

    @SerialName("unknown")
    UNKNOWN,

    @SerialName("not_applicable")
    NOT_APPLICABLE,

    @SerialName("unlimited")
    UNLIMITED,
}

@Serializable
data class WikiFactRecord<T>(
    val status: FactStatus = FactStatus.UNKNOWN,
    val value: T? = null,
    val unit: String? = null,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
    val condition: String? = null,
) {
    companion object {
        fun <T> unknown(): WikiFactRecord<T> = WikiFactRecord(status = FactStatus.UNKNOWN)
    }
}

@Serializable
data class StratagemTrainingMeta(
    val legacyId: String,
    val order: Int,
)

@Serializable
data class WeaponProfileInput(
    val configurations: List<WeaponConfigInput> = emptyList(),
)

@Serializable
data class StratagemInputData(
    val category: String,
    val directions: List<String> = emptyList(),
    val callInSeconds: WikiFactRecord<Double> = WikiFactRecord.unknown(),
    val cooldownSeconds: WikiFactRecord<Double> = WikiFactRecord.unknown(),
    val uses: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val unlockRequirement: String? = null,
    val training: StratagemTrainingMeta? = null,
    val weaponProfile: WeaponProfileInput? = null,
)

@Serializable
data class WeaponProjectileMetricsInput(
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

typealias WeaponProjectileMetricsOutput = WeaponProjectileMetricsInput

@Serializable
data class WeaponSpecialDeliveryMetricsInput(
    val rangeMeters: Double? = null,
    val falloffStartMeters: Double? = null,
    val falloffReverseStartMeters: Double? = null,
    val aimAngleDegrees: Double? = null,
    val spreadRangeMeters: Double? = null,
    val chainAngleDegrees: Double? = null,
    val chainLengthMeters: Double? = null,
    val splits: Int? = null,
)

typealias WeaponSpecialDeliveryMetricsOutput = WeaponSpecialDeliveryMetricsInput

@Serializable
data class WeaponStatusApplicationInput(
    val statusId: String,
    val labelZh: String,
    val value: Double,
)

typealias WeaponStatusApplicationOutput = WeaponStatusApplicationInput

@Serializable
data class WeaponRecoilProfileInput(
    val driftX: Double? = null,
    val driftY: Double? = null,
    val climbX: Double? = null,
    val climbY: Double? = null,
    val spreadX: Double? = null,
    val spreadY: Double? = null,
)

typealias WeaponRecoilProfileOutput = WeaponRecoilProfileInput

@Serializable
data class WeaponHeatProfileInput(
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

typealias WeaponHeatProfileOutput = WeaponHeatProfileInput

@Serializable
data class WeaponChargeProfileInput(
    val stagesSeconds: List<Double> = emptyList(),
    val velocityMultiplierMin: Double? = null,
    val velocityMultiplierMax: Double? = null,
    val damageMultiplierMin: Double? = null,
    val damageMultiplierMax: Double? = null,
    val hasOverchargeSelfDestruct: Boolean = false,
)

typealias WeaponChargeProfileOutput = WeaponChargeProfileInput

@Serializable
data class WeaponProcurementInput(
    val sourceZh: String? = null,
    val warbondNameZh: String? = null,
    val warbondPage: Int? = null,
    val costTextZh: String? = null,
    val currencyType: String? = null,
    val costAmount: Int? = null,
    val notesZh: String? = null,
    val sourceId: String? = null,
)

typealias WeaponProcurementOutput = WeaponProcurementInput

@Serializable
data class WeaponAttachmentMountInput(
    val slot: String,
    val attachmentId: String,
    val variantId: String = "default",
    val unlockLevel: Int? = null,
    val costRequisition: Int? = null,
    val isBuiltIn: Boolean = false,
    val isDefault: Boolean = false,
)

typealias WeaponAttachmentMountOutput = WeaponAttachmentMountInput

@Serializable
data class AttachmentSlotMetaInput(
    val slotId: String,
    val labelZh: String,
    val order: Int,
)

typealias AttachmentSlotMetaOutput = AttachmentSlotMetaInput

@Serializable
data class WeaponAttachmentVariantInput(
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

typealias WeaponAttachmentVariantOutput = WeaponAttachmentVariantInput

@Serializable
data class WeaponAttachmentDefinitionInput(
    val attachmentId: String,
    val slot: String,
    val nameZh: String,
    val nameEn: String? = null,
    val descriptionZh: String? = null,
    val imageAssetKey: String? = null,
    val sourceId: String? = null,
    val variants: List<WeaponAttachmentVariantInput> = emptyList(),
)

typealias WeaponAttachmentDefinitionOutput = WeaponAttachmentDefinitionInput

@Serializable
data class WeaponAttachmentsFileInput(
    val slots: List<AttachmentSlotMetaInput> = emptyList(),
    val attachments: List<WeaponAttachmentDefinitionInput> = emptyList(),
)

@Serializable
data class WeaponAttachmentsFileOutput(
    val slots: List<AttachmentSlotMetaOutput> = emptyList(),
    val attachments: List<WeaponAttachmentDefinitionOutput> = emptyList(),
    val sources: Map<String, WikiSourceRecord> = emptyMap(),
)

@Serializable
data class WeaponDamageComponentInput(
    val componentId: String,
    val labelZh: String,
    val componentKind: String,
    val normalDamage: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val durableDamage: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val armorPenetration: WikiFactRecord<Int> = WikiFactRecord.unknown(),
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
    val demolitionForce: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val staggerForce: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val pushForce: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val shockwaveRadiusMeters: Double? = null,
    val explosionFalloffMode: String? = null,
    val aoeDurationSeconds: Double? = null,
    val hitsPerSecond: Double? = null,
    val projectileMetrics: WeaponProjectileMetricsInput? = null,
    val specialDeliveryMetrics: WeaponSpecialDeliveryMetricsInput? = null,
    val inflictedStatusEffects: List<WeaponStatusApplicationInput> = emptyList(),
)

typealias WeaponDamageComponentOutput = WeaponDamageComponentInput

@Serializable
data class WeaponAttackInput(
    val attackId: String,
    val nameZh: String,
    val damage: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val armorPenetration: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val components: List<WeaponDamageComponentInput> = emptyList(),
)

@Serializable
data class WeaponConfigInput(
    val configId: String,
    val labelZh: String,
    val modelCode: String? = null,
    val magazineCapacity: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val fireRateRpm: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val fireModes: List<String> = emptyList(),
    val attacks: List<WeaponAttackInput> = emptyList(),
    val roundType: String? = null,
    val chamberCapacity: Int? = null,
    val startingReserve: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val maxReserve: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val supplyBoxRefill: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val ammoBoxRefill: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val reloadTimeSeconds: WikiFactRecord<Double> = WikiFactRecord.unknown(),
    val tacticalReloadTimeSeconds: WikiFactRecord<Double> = WikiFactRecord.unknown(),
    val roundsReloadFirstSeconds: Double? = null,
    val roundsReloadEachSeconds: Double? = null,
    val roundsReloadFullSeconds: Double? = null,
    val ergonomics: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val sway: WikiFactRecord<Double> = WikiFactRecord.unknown(),
    val recoilPanel: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val recoilProfile: WeaponRecoilProfileInput? = null,
    val noiseLevel: String? = null,
    val scopeOptionsMeters: List<Int> = emptyList(),
    val staminaCostRatio: Double? = null,
    val fuseSeconds: WikiFactRecord<Double> = WikiFactRecord.unknown(),
    val cookable: Boolean? = null,
    val heatProfile: WeaponHeatProfileInput? = null,
    val chargeProfile: WeaponChargeProfileInput? = null,
)

typealias WeaponConfigOutput = WeaponConfigInput

@Serializable
data class WeaponInputData(
    val slot: String,
    val weaponClass: String,
    val configurations: List<WeaponConfigInput> = emptyList(),
    val weaponTraits: List<String> = emptyList(),
    val procurement: WeaponProcurementInput? = null,
    val functionalityParagraphs: List<String> = emptyList(),
    val tacticalTips: List<EnemyTacticalTipRecord> = emptyList(),
    val knownIssues: List<String> = emptyList(),
    val attachments: List<WeaponAttachmentMountInput> = emptyList(),
)

typealias WeaponDetailOutput = WeaponInputData

@Serializable
data class EnemyHealthPoolInput(
    val poolId: String,
    val labelZh: String,
    val maxHealth: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val bleedHealth: Int? = null,
    val bleedRatePerSecond: Double? = null,
    val isMain: Boolean = false,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

@Serializable
data class EnemyHealthPoolOverrideInput(
    val poolId: String,
    val labelZh: String? = null,
    val maxHealth: WikiFactRecord<Int>? = null,
    val bleedHealth: Int? = null,
    val bleedRatePerSecond: Double? = null,
    val isMain: Boolean? = null,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
    val isNewPool: Boolean = false,
)

@Serializable
data class PartBreakEffectInput(
    val effectType: String,
    val targetPartId: String? = null,
    val descriptionZh: String,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

@Serializable
data class EnemyPartInput(
    val partId: String,
    val nameZh: String,
    val armor: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val notes: String? = null,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
    val healthPoolRef: String? = null,
    val durability: WikiFactRecord<Double> = WikiFactRecord.unknown(),
    val toMainRatio: WikiFactRecord<Double> = WikiFactRecord.unknown(),
    val damageCapToMain: Boolean = false,
    val explosionResistance: WikiFactRecord<Double> = WikiFactRecord.unknown(),
    val protectedByPartIds: List<String> = emptyList(),
    val onBreak: List<PartBreakEffectInput> = emptyList(),
)

/**
 * 敌人派生型对基础型部位的局部覆写或新增定义。
 *
 * 仅当所属敌人声明了 `extends` 时允许使用：
 * - `isNewPart = false`：按 `partId` 局部覆写基础型中已存在部位的非空字段；
 * - `isNewPart = true`：在基础型部位列表末尾追加全新部位（此时 `nameZh` 必填）。
 */
@Serializable
data class EnemyPartOverrideInput(
    val partId: String,
    val nameZh: String? = null,
    val armor: WikiFactRecord<Int>? = null,
    val notes: String? = null,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
    val isNewPart: Boolean = false,
    val healthPoolRef: String? = null,
    val durability: WikiFactRecord<Double>? = null,
    val toMainRatio: WikiFactRecord<Double>? = null,
    val damageCapToMain: Boolean? = null,
    val explosionResistance: WikiFactRecord<Double>? = null,
    val protectedByPartIds: List<String>? = null,
    val onBreak: List<PartBreakEffectInput>? = null,
)

@Serializable
data class WikiQuoteRecord(
    val textZh: String,
    val attributionZh: String? = null,
    val sourceId: String? = null,
)

@Serializable
data class WikiChangeLogRecord(
    val patchVersion: String,
    val date: String? = null,
    val changeType: String,
    val descriptionZh: String,
    val sourceId: String? = null,
)

@Serializable
data class ElementalDefaultRecord(
    val elementId: String,
    val labelZh: String,
    val defaultMultiplier: Double = 1.0,
)

@Serializable
data class StatusEffectDefaultRecord(
    val statusId: String,
    val labelZh: String,
    val minThreshold: Double,
    val maxThreshold: Double,
    val damageMultiplier: Double = 1.0,
    val durationMultiplier: Double = 1.0,
)

@Serializable
data class StatusEffectBaselineRecord(
    val baselineId: String,
    val labelZh: String,
    val entries: List<StatusEffectDefaultRecord> = emptyList(),
)

@Serializable
data class EnemyDefaultsFile(
    val elementalDefaults: List<ElementalDefaultRecord> = emptyList(),
    val statusBaselines: List<StatusEffectBaselineRecord> = emptyList(),
    val statusFormulaNoteZh: String = "",
    val partTableFootnotesZh: List<String> = emptyList(),
    val sourceId: String,
)

@Serializable
data class EnemyDefaultsOutput(
    val elementalDefaults: List<ElementalDefaultRecord> = emptyList(),
    val statusBaselines: List<StatusEffectBaselineRecord> = emptyList(),
    val statusFormulaNoteZh: String = "",
    val partTableFootnotesZh: List<String> = emptyList(),
    val sources: Map<String, WikiSourceRecord> = emptyMap(),
)

@Serializable
data class EnemySpawningRuleRecord(
    val minDifficulty: Int? = null,
    val textZh: String,
)

@Serializable
data class EnemySpawningRecord(
    val summaryParagraphs: List<String> = emptyList(),
    val spawnTags: List<String> = emptyList(),
    val difficultyRules: List<EnemySpawningRuleRecord> = emptyList(),
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

@Serializable
data class EnemyBehaviorRecord(
    val paragraphs: List<String> = emptyList(),
    val traits: List<String> = emptyList(),
    val canCallReinforcements: Boolean? = null,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

@Serializable
data class ElementalMultiplierOverrideRecord(
    val elementId: String,
    val multiplier: Double,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

@Serializable
data class EnemyElementalProfileRecord(
    val useDefaultBaseline: Boolean = true,
    val overrides: List<ElementalMultiplierOverrideRecord> = emptyList(),
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

@Serializable
data class StatusEffectOverrideRecord(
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

@Serializable
data class EnemyStatusEffectProfileRecord(
    val baselineId: String,
    val overrides: List<StatusEffectOverrideRecord> = emptyList(),
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

@Serializable
data class EnemyAttackComponentRecord(
    val componentId: String,
    val labelZh: String? = null,
    val damageType: String,
    val standardDamage: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val durableDamage: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val armorPenetrationAngles: List<Int> = emptyList(),
    val staggerForce: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val pushForce: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val demolitionForce: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val innerRadiusMeters: Double? = null,
    val outerRadiusMeters: Double? = null,
    val shockwaveRadiusMeters: Double? = null,
    val damageSummaryZh: String? = null,
    val inflictedStatusEffects: List<String> = emptyList(),
    val notes: String? = null,
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

@Serializable
data class EnemyAttackRecord(
    val attackId: String,
    val nameZh: String,
    val imageAssetKey: String? = null,
    val descriptionZh: String? = null,
    val isPrimary: Boolean = false,
    val components: List<EnemyAttackComponentRecord> = emptyList(),
    val sourceId: String? = null,
    val verifiedPatch: String? = null,
)

@Serializable
data class EnemyTacticalTipRecord(
    val textZh: String,
    val subTips: List<String> = emptyList(),
    val relatedEntryIds: List<String> = emptyList(),
    val sourceId: String? = null,
)

@Serializable
data class EnemyInputData(
    val faction: String,
    val sizeClass: String,
    val familyKey: String,
    val extends: String? = null,
    val mainPoolId: String? = null,
    val pools: List<EnemyHealthPoolInput> = emptyList(),
    val poolOverrides: List<EnemyHealthPoolOverrideInput> = emptyList(),
    val parts: List<EnemyPartInput> = emptyList(),
    val partOverrides: List<EnemyPartOverrideInput> = emptyList(),
    val subFactionZh: String? = null,
    val infoboxDescriptionZh: String? = null,
    val minDifficulty: WikiFactRecord<Int>? = null,
    val staggerThreshold: WikiFactRecord<Int>? = null,
    val pushThreshold: WikiFactRecord<Int>? = null,
    val spawning: EnemySpawningRecord? = null,
    val behavior: EnemyBehaviorRecord? = null,
    val elementalProfile: EnemyElementalProfileRecord? = null,
    val statusEffectProfile: EnemyStatusEffectProfileRecord? = null,
    val attacks: List<EnemyAttackRecord> = emptyList(),
    val replaceAttacks: Boolean = false,
    val tacticalTips: List<EnemyTacticalTipRecord> = emptyList(),
    val replaceTacticalTips: Boolean = false,
)

/**
 * 单个 Wiki 条目的原始输入模型，对应 JSON 中的一条战备、武器或敌人定义。
 */
@Serializable
data class WikiEntryInput(
    val entryId: String,
    val kind: String,
    val nameZh: String,
    val nameEn: String? = null,
    val aliases: List<WikiAliasRecord> = emptyList(),
    val summary: String? = null,
    val iconKey: String? = null,
    val sourceId: String,
    val verifiedPatch: String? = null,
    val stratagem: StratagemInputData? = null,
    val weapon: WeaponInputData? = null,
    val enemy: EnemyInputData? = null,
    val relations: List<WikiRelationInput> = emptyList(),
    val portraitAssetKey: String? = null,
    val quote: WikiQuoteRecord? = null,
    val overviewZh: String? = null,
    val changeHistory: List<WikiChangeLogRecord> = emptyList(),
)

@Serializable
data class WikiEntryListFile(
    val entries: List<WikiEntryInput> = emptyList(),
)

/**
 * 携带源文件路径与目录预期分类信息的已加载条目包装类。
 *
 * `expected*` 字段由文件所处的目录及文件名推导，用于校验条目的 `category` / `slot` / `weaponClass` /
 * `faction` / `sizeClass` 是否与其磁盘存放路径严格一致。
 */
data class LoadedEntry(
    val relativePath: String,
    val expectedStratagemCategory: String? = null,
    val expectedWeaponSlot: String? = null,
    val expectedWeaponClass: String? = null,
    val expectedEnemyFaction: String? = null,
    val expectedEnemySizeClass: String? = null,
    val entry: WikiEntryInput,
)

// --- 二期解剖、规则、实测与推荐模型 ---

@Serializable
data class AnatomyHitMapRecord(
    val width: Int,
    val height: Int,
    val partPalette: List<String> = emptyList(),
    val intactRle: List<Int> = emptyList(),
    val brokenRle: List<Int> = emptyList(),
)

@Serializable
data class AnatomyViewRecord(
    val viewId: String,
    val labelZh: String,
    val defaultAssetKey: String,
    val partAssets: Map<String, String> = emptyMap(),
    val partOverlayAssets: Map<String, String> = emptyMap(),
    val assetRevision: String,
    val width: Int,
    val height: Int,
    val sourceId: String,
    val hitMap: AnatomyHitMapRecord? = null,
)

@Serializable
data class EnemyAnatomyFile(
    val enemyId: String,
    val defaultViewId: String,
    val views: List<AnatomyViewRecord> = emptyList(),
)

@Serializable
data class EnemyAnatomyOutput(
    val enemyId: String,
    val defaultViewId: String,
    val views: List<AnatomyViewRecord> = emptyList(),
    val sources: Map<String, WikiSourceRecord> = emptyMap(),
)

@Serializable
data class DamageRuleSetRecord(
    val patchVersion: String,
    val penetrateMultiplier: Double,
    val equalArmorMultiplier: Double,
    val ricochetMultiplier: Double,
    val notes: String? = null,
    val sourceId: String,
)

@Serializable
data class DamageRulesFile(
    val ruleSets: List<DamageRuleSetRecord> = emptyList(),
)

@Serializable
data class DamageRulesOutput(
    val ruleSets: List<DamageRuleSetRecord> = emptyList(),
    val sources: Map<String, WikiSourceRecord> = emptyMap(),
)

@Serializable
data class AttackRefRecord(
    val entryId: String,
    val configId: String,
    val attackId: String,
)

@Serializable
data class MatchEvidenceRecord(
    val evidenceId: String,
    val enemyId: String,
    val partId: String,
    val partState: String,
    val attackRef: AttackRefRecord,
    val hitCondition: String? = null,
    val verdict: String,
    val shotsToBreak: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val shotsToKill: WikiFactRecord<Int> = WikiFactRecord.unknown(),
    val summaryZh: String,
    val patchVersion: String,
    val sourceId: String,
)

@Serializable
data class MatchEvidenceFile(
    val evidences: List<MatchEvidenceRecord> = emptyList(),
)

@Serializable
data class MatchEvidencePackOutput(
    val evidences: List<MatchEvidenceRecord> = emptyList(),
    val byEnemyPart: Map<String, List<String>> = emptyMap(),
    val byAttackRef: Map<String, List<String>> = emptyMap(),
    val sources: Map<String, WikiSourceRecord> = emptyMap(),
)

@Serializable
data class PartRecommendationRecord(
    val recId: String,
    val enemyId: String,
    val partId: String,
    val partState: String,
    val goal: String,
    val attackRef: AttackRefRecord,
    val priorityOrder: Int,
    val condition: String? = null,
    val reasonZh: String,
    val evidenceIds: List<String> = emptyList(),
    val patchVersion: String,
    val sourceId: String,
)

@Serializable
data class PartRecommendationsFile(
    val recommendations: List<PartRecommendationRecord> = emptyList(),
)

@Serializable
data class PartRecommendationsPackOutput(
    val recommendations: List<PartRecommendationRecord> = emptyList(),
    val byGroupKey: Map<String, List<String>> = emptyMap(),
    val sources: Map<String, WikiSourceRecord> = emptyMap(),
)

/**
 * 通过 [WikiValidator.loadAndValidate] 全量校验后的只读构建中间产物，直接供 [WikiGenerator] 消费。
 */
data class ValidatedContent(
    val sourcesById: Map<String, WikiSourceRecord>,
    val entries: List<LoadedEntry>,
    val expandedEnemyPartsById: Map<String, List<EnemyPartInput>>,
    val expandedEnemyPoolsById: Map<String, List<EnemyHealthPoolInput>>,
    val expandedEnemyMainPoolIdById: Map<String, String?>,
    val availableIconKeys: Set<String>,
    val damageRules: List<DamageRuleSetRecord>,
    val anatomiesByEnemyId: Map<String, EnemyAnatomyFile>,
    val anatomyAssetFilesByKey: Map<String, File>,
    val evidences: List<MatchEvidenceRecord>,
    val recommendations: List<PartRecommendationRecord>,
    val enemyDefaults: EnemyDefaultsFile? = null,
    val portraitAssetFilesByKey: Map<String, File> = emptyMap(),
    val enemyWeaponAssetFilesByKey: Map<String, File> = emptyMap(),
    val expandedEnemyDetailsById: Map<String, EnemyDetailOutput> = emptyMap(),
    val weaponAttachments: WeaponAttachmentsFileInput? = null,
    val weaponAssetFilesByKey: Map<String, File> = emptyMap(),
    val weaponAttachmentAssetFilesByKey: Map<String, File> = emptyMap(),
)

// --- 输出 JSON 模型（写入 composeResources/files/wiki/） ---

/**
 * 离线包清单文件 `manifest.json` 的输出模型，记录版本、条目总数以及索引与分片资源路径。
 */
@Serializable
data class WikiManifestOutput(
    val schemaVersion: Int,
    val packVersion: String,
    val generatedFromAppVersion: String,
    val entryCount: Int,
    val indexPath: String,
    val detailPaths: Map<String, String>,
    val rulesPath: String,
    val anatomyPaths: Map<String, String> = emptyMap(),
    val anatomyAssetPaths: Map<String, String> = emptyMap(),
    val evidencePath: String,
    val recommendationsPath: String,
    val enemyDefaultsPath: String? = null,
    val portraitAssetPaths: Map<String, String> = emptyMap(),
    val enemyWeaponAssetPaths: Map<String, String> = emptyMap(),
    val weaponAttachmentsPath: String? = null,
    val weaponAssetPaths: Map<String, String> = emptyMap(),
    val weaponAttachmentAssetPaths: Map<String, String> = emptyMap(),
)

@Serializable
data class NormalizedTextPairOutput(
    val text: String,
    val compact: String,
)

@Serializable
data class WikiIndexItemOutput(
    val entryId: String,
    val kind: String,
    val nameZh: String,
    val nameEn: String? = null,
    val summary: String? = null,
    val iconKey: String? = null,
    val portraitAssetKey: String? = null,
    val stratagemCategory: String? = null,
    val weaponSlot: String? = null,
    val weaponClass: String? = null,
    val enemyFaction: String? = null,
    val enemySizeClass: String? = null,
    val modelCodes: List<String> = emptyList(),
    val directions: List<String> = emptyList(),
    val trainingOrder: Int? = null,
    val normalizedNameZh: String,
    val normalizedNameZhCompact: String,
    val normalizedNameEn: String? = null,
    val normalizedNameEnCompact: String? = null,
    val normalizedAliases: List<NormalizedTextPairOutput> = emptyList(),
    val normalizedModelCodes: List<NormalizedTextPairOutput> = emptyList(),
    val weaponMaxAp: Int? = null,
    val weaponTraits: List<String> = emptyList(),
    val hasAttachments: Boolean = false,
)

@Serializable
data class WikiIndexRelationOutput(
    val ownerEntryId: String,
    val targetEntryId: String,
    val relationType: String,
    val isReverse: Boolean,
    val condition: String? = null,
    val sourceId: String? = null,
)

/**
 * 全量搜索索引文件 `index.json` 的输出模型，包含轻量条目摘要与双向展开后的关系列表。
 */
@Serializable
data class WikiIndexOutput(
    val entries: List<WikiIndexItemOutput>,
    val relations: List<WikiIndexRelationOutput>,
)

@Serializable
data class EnemyDetailOutput(
    val faction: String,
    val sizeClass: String,
    val familyKey: String,
    val mainPoolId: String? = null,
    val pools: List<EnemyHealthPoolInput> = emptyList(),
    val parts: List<EnemyPartInput>,
    val subFactionZh: String? = null,
    val infoboxDescriptionZh: String? = null,
    val minDifficulty: WikiFactRecord<Int>? = null,
    val staggerThreshold: WikiFactRecord<Int>? = null,
    val pushThreshold: WikiFactRecord<Int>? = null,
    val spawning: EnemySpawningRecord? = null,
    val behavior: EnemyBehaviorRecord? = null,
    val elementalProfile: EnemyElementalProfileRecord? = null,
    val statusEffectProfile: EnemyStatusEffectProfileRecord? = null,
    val attacks: List<EnemyAttackRecord> = emptyList(),
    val tacticalTips: List<EnemyTacticalTipRecord> = emptyList(),
)

@Serializable
data class WikiEntryDetailOutput(
    val entryId: String,
    val kind: String,
    val nameZh: String,
    val nameEn: String? = null,
    val aliases: List<WikiAliasRecord> = emptyList(),
    val summary: String? = null,
    val iconKey: String? = null,
    val portraitAssetKey: String? = null,
    val quote: WikiQuoteRecord? = null,
    val overviewZh: String? = null,
    val changeHistory: List<WikiChangeLogRecord> = emptyList(),
    val sourceId: String,
    val verifiedPatch: String? = null,
    val stratagem: StratagemInputData? = null,
    val weapon: WeaponInputData? = null,
    val enemy: EnemyDetailOutput? = null,
)

/**
 * 按条目类型（`stratagem` / `weapon` / `enemy`）拆分的详情分片文件 `details/<kind>.json` 输出模型，
 * 仅打包该分片实际引用的来源记录以控制运行时加载体积。
 */
@Serializable
data class WikiDetailShardOutput(
    val kind: String,
    val entries: Map<String, WikiEntryDetailOutput>,
    val sources: Map<String, WikiSourceRecord>,
)
