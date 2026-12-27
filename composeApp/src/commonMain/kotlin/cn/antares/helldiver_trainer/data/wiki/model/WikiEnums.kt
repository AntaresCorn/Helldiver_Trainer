package cn.antares.helldiver_trainer.data.wiki.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 资料库条目的顶层分类，同时用于对应详情分片（Shard）的按需加载拆分。
 */
@Serializable
enum class WikiKind(val labelZh: String) {
    @SerialName("stratagem")
    STRATAGEM("战备"),

    @SerialName("weapon")
    WEAPON("武器"),

    @SerialName("enemy")
    ENEMY("敌人"),
}

/**
 * 战备指令的四个基本输入方向。
 */
@Serializable
enum class WikiDirection {
    UP,
    RIGHT,
    DOWN,
    LEFT,
}

/**
 * 战备所属的战术大类，用于目录筛选与二级过滤。
 */
@Serializable
enum class StratagemCategory(val labelZh: String) {
    @SerialName("eagle")
    EAGLE("飞鹰"),

    @SerialName("orbital")
    ORBITAL("轨道"),

    @SerialName("support_weapon")
    SUPPORT_WEAPON("支援武器"),

    @SerialName("backpack")
    BACKPACK("背包"),

    @SerialName("vehicle")
    VEHICLE("载具"),

    @SerialName("defensive")
    DEFENSIVE("防守"),

    @SerialName("mission")
    MISSION("任务"),
}

/**
 * 武器子类枚举，涵盖主武器、副武器及投掷物各细分类别。
 */
@Serializable
enum class WeaponClass(val labelZh: String) {
    @SerialName("assault_rifle")
    ASSAULT_RIFLE("突击步枪"),

    @SerialName("marksman_rifle")
    MARKSMAN_RIFLE("射手步枪"),

    @SerialName("submachine_gun")
    SUBMACHINE_GUN("冲锋枪"),

    @SerialName("shotgun")
    SHOTGUN("霰弹枪"),

    @SerialName("explosive")
    EXPLOSIVE("爆炸武器"),

    @SerialName("energy_based")
    ENERGY_BASED("能量武器"),

    @SerialName("sniper_rifle")
    SNIPER_RIFLE("狙击步枪"),

    @SerialName("pistol")
    PISTOL("手枪"),

    @SerialName("melee")
    MELEE("近战"),

    @SerialName("standard")
    STANDARD("标准"),

    @SerialName("special")
    SPECIAL("特殊"),
}

/**
 * 武器装备槽位，并通过 [allowedClasses] 约束各槽位下允许联动的武器子类。
 */
@Serializable
enum class WeaponSlot(val labelZh: String) {
    @SerialName("primary")
    PRIMARY("主武器"),

    @SerialName("secondary")
    SECONDARY("副武器"),

    @SerialName("throwable")
    THROWABLE("投掷物");

    /**
     * 返回当前装备槽位下合法的二级武器子类列表，用于筛选栏的槽位-子类二级联动。
     */
    fun allowedClasses(): List<WeaponClass> = when (this) {
        PRIMARY -> listOf(
            WeaponClass.ASSAULT_RIFLE,
            WeaponClass.MARKSMAN_RIFLE,
            WeaponClass.SUBMACHINE_GUN,
            WeaponClass.SHOTGUN,
            WeaponClass.EXPLOSIVE,
            WeaponClass.ENERGY_BASED,
            WeaponClass.SNIPER_RIFLE,
            WeaponClass.SPECIAL,
        )

        SECONDARY -> listOf(
            WeaponClass.PISTOL,
            WeaponClass.MELEE,
            WeaponClass.SPECIAL,
        )

        THROWABLE -> listOf(
            WeaponClass.STANDARD,
            WeaponClass.SPECIAL,
        )
    }
}

/**
 * 武器穿甲筛选条件枚举，用于资料库列表与检索按穿甲档位过滤武器。
 */
@Serializable
enum class WeaponApFilter(val labelZh: String) {
    @SerialName("unarmored_only")
    UNARMORED_ONLY("无甲 AP0-1"),

    @SerialName("light_plus")
    LIGHT_PLUS("轻穿 AP2+"),

    @SerialName("medium_plus")
    MEDIUM_PLUS("中穿 AP3+"),

    @SerialName("heavy_plus")
    HEAVY_PLUS("重穿 AP4+"),

    @SerialName("anti_tank_plus")
    ANTI_TANK_PLUS("反坦 AP5+"),
}

/**
 * 敌人所属阵营。
 */
@Serializable
enum class EnemyFaction(val labelZh: String) {
    @SerialName("terminid")
    TERMINID("终结族"),

    @SerialName("automaton")
    AUTOMATON("机器人"),

    @SerialName("illuminate")
    ILLUMINATE("光能者"),
}

/**
 * 敌人体型等级，用于筛选与威胁分级展示。
 */
@Serializable
enum class EnemySizeClass(val labelZh: String) {
    @SerialName("small")
    SMALL("小型"),

    @SerialName("medium")
    MEDIUM("中型"),

    @SerialName("heavy")
    HEAVY("重型"),

    @SerialName("massive")
    MASSIVE("巨型"),
}

/**
 * 资料条目间的有向关联类型，正反向语义在仓库层统一映射为中文标签。
 */
@Serializable
enum class WikiRelationType {
    @SerialName("calls_in")
    CALLS_IN,

    @SerialName("variant_of")
    VARIANT_OF,
}

/**
 * 数值事实字段的四态可用性标记，区分真实未知、不适用与无限制，避免与 0 或 null 混淆。
 */
@Serializable
enum class WikiFactStatus {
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
enum class DamageComponentKind(val labelZh: String) {
    @SerialName("direct")
    DIRECT("直击"),

    @SerialName("explosive")
    EXPLOSIVE("爆炸"),

    @SerialName("fire")
    FIRE("火焰"),

    @SerialName("status")
    STATUS("状态"),
}

@Serializable
enum class EnemyPartState(val labelZh: String) {
    @SerialName("intact")
    INTACT("完好"),

    @SerialName("broken")
    BROKEN("破甲后"),
}

@Serializable
enum class RecommendationGoal(val labelZh: String) {
    @SerialName("strip_armor")
    STRIP_ARMOR("破除外甲"),

    @SerialName("kill")
    KILL("直接击杀"),

    @SerialName("disable_ability")
    DISABLE_ABILITY("限制能力"),

    @SerialName("attack_exposed")
    ATTACK_EXPOSED("攻击暴露肉体"),
}

@Serializable
enum class PartBreakEffectType(val labelZh: String) {
    @SerialName("expose_part")
    EXPOSE_PART("暴露内部部位"),

    @SerialName("disable_ability")
    DISABLE_ABILITY("失去能力"),

    @SerialName("bleed_out")
    BLEED_OUT("流血延迟死亡"),

    @SerialName("fatal")
    FATAL("立即致死"),
}

@Serializable
enum class MatchVerdict(val labelZh: String) {
    @SerialName("penetrates")
    PENETRATES("有效穿透"),

    @SerialName("reduced")
    REDUCED("等甲折减"),

    @SerialName("ricochet")
    RICOCHET("跳弹无法穿透"),

    @SerialName("strips_armor")
    STRIPS_ARMOR("可破除外甲"),

    @SerialName("kills")
    KILLS("可击杀"),

    @SerialName("blocked")
    BLOCKED("受外甲阻挡"),

    @SerialName("unknown")
    UNKNOWN("待核验"),
}

@Serializable
enum class ConflictStatus(val labelZh: String) {
    NONE("一致"),
    NEEDS_REVIEW("待复核"),
}

/**
 * 敌人攻击分量的伤害类型枚举。
 */
@Serializable
enum class EnemyDamageType(val labelZh: String) {
    @SerialName("melee")
    MELEE("近战"),

    @SerialName("ballistic")
    BALLISTIC("实弹"),

    @SerialName("energy")
    ENERGY("能量"),

    @SerialName("explosive")
    EXPLOSIVE("爆炸"),

    @SerialName("acid")
    ACID("酸液"),

    @SerialName("fire")
    FIRE("火焰"),

    @SerialName("arc")
    ARC("电击"),

    @SerialName("gas")
    GAS("毒气"),

    @SerialName("status")
    STATUS("状态效果"),

    @SerialName("special")
    SPECIAL("特殊"),
}

/**
 * 条目版本变更记录的类型枚举。
 */
@Serializable
enum class WikiChangeType(val labelZh: String) {
    @SerialName("change")
    CHANGE("改动"),

    @SerialName("fix")
    FIX("修复"),

    @SerialName("buff")
    BUFF("加强"),

    @SerialName("nerf")
    NERF("削弱"),

    @SerialName("added")
    ADDED("新增"),
}

/**
 * 将游戏难度等级（1..10）格式化为中文难度名称；超出范围时返回原始数字字符串。
 */
fun formatHelldiversDifficulty(level: Int): String = when (level) {
    1 -> "1 - 易如反掌"
    2 -> "2 - 简单"
    3 -> "3 - 中等"
    4 -> "4 - 充满挑战"
    5 -> "5 - 困难"
    6 -> "6 - 极难"
    7 -> "7 - 自杀任务"
    8 -> "8 - 不可能"
    9 -> "9 - 绝地潜兵"
    10 -> "10 - 超级绝地潜兵"
    else -> "$level"
}
