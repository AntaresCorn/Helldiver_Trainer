# Helldiver Trainer 离线数据库（Wiki）人工更新指南

本手册用于日常手动新增、修正或随游戏补丁更新战备、武器、敌人与来源数据。所有数据只需改 `wiki-content/`
下的 JSON，构建时会自动校验并同步生成离线 Wiki 数据包与训练器清单。

---

## 1. 目录分工：改哪里，别改哪里

### 可以并应该手动修改的目录

```text
wiki-content/
├── sources.json                # 资料来源登记表（新增出处先来这里登记，wiki_gg 须填 url 与 license）
├── rules/
│   ├── damage_rules.json       # 按游戏补丁维护穿甲阶梯系数
│   └── enemy_defaults.json     # 敌人通用元素默认倍率、小型异常状态基线及部位表附注
├── anatomy/                    # 敌人多视角部位图映射与 RLE 像素命中表（<enemyId>.json）
├── assets/
│   ├── anatomy/                # 敌人各视角各部位 WebP 图片（<= 1200x900，<= 350 KB，严禁 SVG）
│   ├── portraits/              # 敌人“身份证”立绘 WebP（<= 640x640，<= 150 KB，严禁 SVG）
│   └── enemy_weapons/          # 敌人武器配置插图 WebP（<= 640x640，<= 150 KB，严禁 SVG）
├── matchups/
│   ├── evidence.json           # 实测事实表 MatchEvidence
│   └── recommendations.json    # 按部位状态与玩家目的分组推荐表 PartRecommendation
├── stratagems/                 # 战备（3层，按 7 个分类拆文件，顶层 {"entries": [...]}）
│   ├── eagle.json              # category = "eagle"（飞鹰）
│   ├── orbital.json            # category = "orbital"（轨道）
│   ├── support_weapon.json     # category = "support_weapon"（支援武器，留在战备目录下）
│   ├── backpack.json           # category = "backpack"（背包）
│   ├── vehicle.json            # category = "vehicle"（载具）
│   ├── defensive.json          # category = "defensive"（防守）
│   └── mission.json            # category = "mission"（任务）
├── weapons/                    # 武器（4层，weapons/<slot>/<weaponClass>.json，顶层 {"entries": [...]}）
│   ├── primary/                # 主武器：assault_rifle / marksman_rifle / submachine_gun / shotgun / explosive / energy_based / special
│   ├── secondary/              # 副武器：pistol / melee / special
│   └── throwable/              # 投掷物：standard / special
└── enemies/                    # 敌人（4层，enemies/<faction>/<sizeClass>.json，顶层 {"entries": [...]}）
    ├── terminid/               # 终结族：small.json / medium.json / heavy.json / massive.json
    ├── automaton/              # 机器人：small.json / medium.json / heavy.json / massive.json
    └── illuminate/             # 光能者：small.json / medium.json / heavy.json / massive.json
```

- **图标文件存放位置**：`composeApp/src/commonMain/moko-resources/images/*.svg`
    - 放入 `my_new_icon.svg` 后，JSON 中的 `"iconKey"` 就填 `"my_new_icon"`（不带 `.svg` 后缀）。

### 绝对不要手改的目录和文件

- `composeApp/src/commonMain/composeResources/files/wiki/`（`manifest.json`、`index.json`、
  `details/*.json`、`rules.json`、`enemy_defaults.json`、`anatomy/*.json`、`anatomy_assets/*.webp`、
  `media_assets/`、`matchups/*.json`）：构建时全量覆盖生成，且已加入 `.gitignore`。
- `composeApp/build/generated/wiki/kotlin/`（`GeneratedStratagemCatalog.kt`、`WikiIconRegistry.kt`
  ）：构建时自动生成。
- `composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/util/StratagemStore.kt`：只负责读取生成的清单，
  **不再手写战备**。

> **重要提醒**：`WikiValidator` 使用严格 JSON 解析（`ignoreUnknownKeys = false`）， **不要在 JSON
里自行发明未定义的字段名**，也不要把注释写进 JSON，否则构建校验会直接报错。

---

## 2. 字段与合法枚举速查表

| 字段                         | 合法值                                                                                                                                                                                                                                                                                                                   | 说明                                                                                                                                             |
|------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------|
| `sources[].sourceType`       | `project_migration`、`wiki_gg`、`patch_notes`、`official`                                                                                                                                                                                                                                                                | 来源类型；`wiki_gg` 必须填写 `url` 与 `license`（如 `CC BY-SA 4.0` / `CC BY-NC-SA 4.0`）及 `attribution`                                         |
| `kind`                       | `stratagem`、`weapon`、`enemy`                                                                                                                                                                                                                                                                                           | 条目大类                                                                                                                                         |
| `components[].componentKind` | `direct`、`explosive`、`fire`、`status`                                                                                                                                                                                                                                                                                  | 武器攻击分量类型（用于多分量穿甲与爆炸抗性拆解）                                                                                                 |
| `onBreak[].effectType`       | `expose_part`、`disable_ability`、`bleed_out`、`fatal`                                                                                                                                                                                                                                                                   | 部位破坏效果；`expose_part` 必须填写 `targetPartId`                                                                                              |
| `partState`                  | `intact`（完好）、`broken`（破甲后）                                                                                                                                                                                                                                                                                     | 部位状态（用于实测记录与推荐分组；解剖图鉴通过 `hitMap.intactRle` / `brokenRle` 区分点击区）                                                     |
| `goal`                       | `strip_armor`（破除外甲）、`kill`（直接击杀）、`disable_ability`（限制能力）、`attack_exposed`（攻击暴露肉体）                                                                                                                                                                                                           | 推荐目标分组                                                                                                                                     |
| `verdict`                    | `penetrates`、`reduced`、`ricochet`、`strips_armor`、`kills`、`blocked`、`unknown`                                                                                                                                                                                                                                       | 实测/推算结论枚举                                                                                                                                |
| `stratagem.category`         | `eagle`、`orbital`、`support_weapon`、`backpack`、`vehicle`、`defensive`、`mission`                                                                                                                                                                                                                                      | **必须与所在 `.json` 文件名完全一致**                                                                                                            |
| `stratagem.directions`       | `UP`、`RIGHT`、`DOWN`、`LEFT`                                                                                                                                                                                                                                                                                            | 非空数组，按实际按键顺序填写                                                                                                                     |
| `weapon.slot`                | `primary`、`secondary`、`throwable`                                                                                                                                                                                                                                                                                      | 主武器 / 副武器 / 投掷物（**支援武器在 `stratagems/support_weapon.json` 维护**）；**必须与所在子目录名一致**                                     |
| `weapon.weaponClass`         | `primary`：`assault_rifle`（突击步枪）、`marksman_rifle`（射手步枪）、`submachine_gun`（冲锋枪）、`shotgun`（霰弹枪）、`explosive`（爆炸武器）、`energy_based`（能量武器）、`special`（特殊）<br>`secondary`：`pistol`（手枪）、`melee`（近战）、`special`（特殊）<br>`throwable`：`standard`（标准）、`special`（特殊） | **必须与所在 `.json` 文件名一致**                                                                                                                |
| `enemy.faction`              | `terminid`、`automaton`、`illuminate`                                                                                                                                                                                                                                                                                    | 终结族 / 机器人 / 光能者；**必须与所在子目录名一致**                                                                                             |
| `enemy.sizeClass`            | `small`（小型）、`medium`（中型）、`heavy`（重型）、`massive`（巨型）                                                                                                                                                                                                                                                    | **必须与所在 `.json` 文件名一致**                                                                                                                |
| `relations[].type`           | `calls_in`（仅 `stratagem -> weapon`）、`variant_of`（同类 `weapon -> weapon` 或 `enemy -> enemy`）                                                                                                                                                                                                                      | 禁止自指与成环；**单向录入即可，构建时自动生成反向链接**                                                                                         |
| `changeHistory[].changeType` | `change`、`fix`、`buff`、`nerf`、`added`                                                                                                                                                                                                                                                                                 | 条目历史版本改动类型枚举                                                                                                                         |
| `enemy.attacks[].components[].damageType` | `melee`、`ballistic`、`energy`、`explosive`、`acid`、`fire`、`arc`、`gas`、`status`、`special`                                                                                                                                                                                                       | 敌人攻击分量伤害类型枚举                                                                                                                         |
| `enemy.minDifficulty` / `spawning.difficultyRules[].minDifficulty` | `1..10` 整数                                                                                                                                                                                                                                                                             | `enemy.minDifficulty` 为四态 `WikiFact<Int>`（`known` 时须在 `1..10`）；`difficultyRules[].minDifficulty` 为可空整数（`1..10`）                  |
| `armorPenetrationAngles`     | 为空数组 `[]` 或长度 `3..4` 的整数数组（每项 `0..10`）                                                                                                                                                                                                                                   | 敌人攻击分量多角度入射穿甲等级（爆炸常见 3 档如 `[6,5,6]`，近战/直击常见 4 档如 `[2,0,0,0]`）                                                    |
| `enemy.attacks[].components[]` 扩展字段 | `damageSummaryZh`（可选文本）、`shockwaveRadiusMeters`（非负浮点）、`inflictedStatusEffects`（字符串数组）                                                                                                                                                                       | 用于表达每秒持续伤害（如 `"标准 3/s、耐久 0/s（持续 4 秒）"`）、爆炸冲击波半径及附加异常状态说明                                                 |
| `portraitAssetKey` / `attacks[].imageAssetKey` | 不含 `.webp` 的资产文件名                                                                                                                                                                                                                                                          | `portraitAssetKey` 对应 `assets/portraits/*.webp`；`attacks[].imageAssetKey` 对应 `assets/enemy_weapons/*.webp`（均 `<= 640×640`、`<= 150 KB`）  |
| `statusEffectProfile.overrides[]` | `isExtra`（默认 `false`）、`immune`（默认 `false`）、`labelZh`、`minThreshold`、`maxThreshold`、`damageMultiplier`、`durationMultiplier`                                                                                                                                          | `isExtra=true` 表示基线外额外异常状态行，`statusId` 不得与基线重复且**必须提供**非空 `labelZh`、`minThreshold`、`maxThreshold`；`immune=true` 在 UI 渲染为“免疫” |
| 数值四态 `status`            | `known`、`unknown`、`not_applicable`、`unlimited`                                                                                                                                                                                                                                                                        | `known` 必须填非负 `value`；其他三态 **不能写 `value`**（或必须为 `null`）；`unlimited` 仅允许用于 `stratagem.uses` 与 `weapon.magazineCapacity` |

### 数值字段常用写法

```json
{ "status": "known", "value": 180.0, "unit": "seconds" }
{ "status": "unknown" }
{ "status": "not_applicable" }
{ "status": "unlimited" }
```

- 常用单位渲染约定：`seconds` 显示为 `秒`，`rounds` 显示为 `发`，`rpm` 显示为 `发/分`，其他字符串原样拼在数值后。
- 若某个具体数值的出处或核验补丁与条目默认不同，可在该数值对象内覆盖 `sourceId`、`verifiedPatch`、
  `condition`：

```json
{
  "status": "known",
  "value": 10,
  "unit": "rounds",
  "sourceId": "wikigg_autocannon",
  "verifiedPatch": "01.001.200",
  "condition": "双发弹夹装填"
}
```

---

## 3. 九类常见更新操作步骤（SOP）

### 场景 1：新增一个战备

1. **放图标**：将 `.svg` 图标放入 `composeApp/src/commonMain/moko-resources/images/`（如
   `sw_new_gun.svg`）。
2. **登记来源**：若来源不是既有 `project_catalog_v1_8_0`，先在 `wiki-content/sources.json` 增加一条
   `sourceId`。
3. **加入对应分类文件**：打开 `wiki-content/stratagems/<category>.json`，在 `"entries"` 数组内追加一条。

**两条关键规则：**

- **想让该战备参与“战备英雄”训练**：填写 `training: { "legacyId": "...", "order": ... }`，且 `iconKey`
  必填、`legacyId` 全局唯一、`order` 必须接在现有最大序号后面（当前为 `114`，下一个是 `115`，必须 `1..N`
  连续不能跳号）。
- **只想在 Wiki 展示、不进训练器**（例如特殊剧情/临时战备）： **直接省略 `training` 字段**即可。

```json
{
  "entryId": "hd2.stratagem.sw_example",
  "kind": "stratagem",
  "nameZh": "示例支援武器",
  "nameEn": "Example Support Weapon",
  "aliases": [
    { "locale": "zh-CN", "text": "示例枪" }
  ],
  "summary": "一句话简介（仅作详情与列表卡片展示，不参与搜索）。",
  "iconKey": "sw_new_gun",
  "sourceId": "wikigg_example",
  "verifiedPatch": "01.002.000",
  "stratagem": {
    "category": "support_weapon",
    "directions": ["DOWN", "LEFT", "RIGHT", "UP"],
    "callInSeconds": { "status": "known", "value": 7.5, "unit": "seconds" },
    "cooldownSeconds": { "status": "known", "value": 480.0, "unit": "seconds" },
    "uses": { "status": "unlimited" },
    "unlockRequirement": "15级 / 10000申购点",
    "training": {
      "legacyId": "sw_34",
      "order": 115
    }
  },
  "relations": []
}
```

---

### 场景 2：新增一把武器（含改型关联）

1. 在 `wiki-content/sources.json` 登记来源（如 `wikigg_sickle`）。
2. 打开对应的 `wiki-content/weapons/<slot>/<weaponClass>.json`（例如主武器能量武器：
   `wiki-content/weapons/primary/energy_based.json`；副武器近战：`weapons/secondary/melee.json`；投掷物标准：
   `weapons/throwable/standard.json`），在 `"entries"` 数组内追加一条：

```json
{
  "entries": [
    {
      "entryId": "hd2.weapon.sickle",
      "kind": "weapon",
      "nameZh": "LAS-16 镰刀",
      "nameEn": "LAS-16 Sickle",
      "aliases": [
        { "locale": "zh-CN", "text": "镰刀" },
        { "locale": "en", "text": "Sickle" }
      ],
      "summary": "激光脉冲突击步枪，控制好散热即可无限续航。",
      "sourceId": "wikigg_sickle",
      "verifiedPatch": "01.002.000",
      "weapon": {
        "slot": "primary",
        "weaponClass": "energy_based",
        "configurations": [
          {
            "configId": "base",
            "labelZh": "基础配置",
            "modelCode": "LAS-16",
            "magazineCapacity": { "status": "not_applicable" },
            "fireRateRpm": { "status": "known", "value": 750, "unit": "rpm" },
            "fireModes": ["全自动"],
            "attacks": [
              {
                "attackId": "laser_pulse",
                "nameZh": "激光脉冲",
                "damage": { "status": "known", "value": 55 },
                "armorPenetration": { "status": "known", "value": 2 }
              }
            ]
          }
        ]
      },
      "relations": []
    }
  ]
}
```

- **如果是改型武器**（例如 `LAS-16` 的派生型）：在 `relations` 中加
  `{ "type": "variant_of", "targetId": "hd2.weapon.sickle" }`，详情页会自动双向显示“基础型号 /
  已收录变种”。
- **支援武器去哪里维护**：支援武器继续在 `wiki-content/stratagems/support_weapon.json` 维护，不放入
  `weapons/` 目录。
- **没有图标怎么办**：`iconKey` 可省略或写 `null`，UI 会自动显示默认武器图标。

---

### 场景 3：新增敌人或敌人变种

#### A. 新增基础型敌人（`schemaVersion = 3` 完整模板）

打开对应 `wiki-content/enemies/<faction>/<sizeClass>.json`（例如终结族小型：
`enemies/terminid/small.json`），在 `"entries"` 数组内追加一条。若包含立绘与武器插图，先按场景 9 准备好 WebP 资源；阵营图标可直接复用 `moko-resources` 里的 `"ic_terminid"`、`"ic_automaton"` 或 `"ic_illuminate"`。

```json
{
  "entryId": "hd2.enemy.example_bug",
  "kind": "enemy",
  "nameZh": "示例终结族",
  "nameEn": "Example Terminid",
  "aliases": [
    { "locale": "zh-CN", "text": "示例虫" }
  ],
  "summary": "一句话列表摘要。",
  "iconKey": "ic_terminid",
  "portraitAssetKey": "example_bug_portrait",
  "quote": {
    "textZh": "来自官方资料的背景引语。",
    "attributionZh": "《绝地潜兵2》官方资料"
  },
  "overviewZh": "详情页百科档案顶部的完整简介。",
  "changeHistory": [
    {
      "patchVersion": "1.001.100",
      "date": "2024-09-17",
      "changeType": "change",
      "descriptionZh": "生命值调整示例。"
    }
  ],
  "sourceId": "wikigg_example_bug",
  "verifiedPatch": "01.001.200",
  "enemy": {
    "faction": "terminid",
    "sizeClass": "small",
    "familyKey": "example_bug",
    "mainPoolId": "main",
    "pools": [
      {
        "poolId": "main",
        "labelZh": "主体血池",
        "maxHealth": { "status": "known", "value": 60 },
        "isMain": true
      },
      {
        "poolId": "head_pool",
        "labelZh": "头部血池",
        "maxHealth": { "status": "known", "value": 20 }
      }
    ],
    "parts": [
      {
        "partId": "main",
        "nameZh": "主体躯干",
        "healthPoolRef": "main",
        "armor": { "status": "known", "value": 0 },
        "durability": { "status": "known", "value": 0.0 },
        "toMainRatio": { "status": "known", "value": 1.0 },
        "explosionResistance": { "status": "known", "value": 0.0 },
        "onBreak": [
          { "effectType": "fatal", "descriptionZh": "主体血池归零立即击杀" }
        ]
      },
      {
        "partId": "head",
        "nameZh": "头部",
        "healthPoolRef": "head_pool",
        "armor": { "status": "known", "value": 0 },
        "durability": { "status": "known", "value": 0.0 },
        "toMainRatio": { "status": "known", "value": 1.0 },
        "damageCapToMain": true,
        "explosionResistance": { "status": "known", "value": 1.0 },
        "onBreak": [
          { "effectType": "fatal", "descriptionZh": "头部破坏立即击杀" }
        ]
      }
    ],
    "subFactionZh": "常规终结族",
    "infoboxDescriptionZh": "信息卡简要战术定位。",
    "minDifficulty": { "status": "known", "value": 1 },
    "staggerThreshold": { "status": "known", "value": 1 },
    "spawning": {
      "summaryParagraphs": ["全难度下在虫族入侵与巡逻队中生成。"],
      "spawnTags": ["全难度", "虫族入侵", "巡逻队"],
      "difficultyRules": [
        { "minDifficulty": 4, "textZh": "从 4 - 充满挑战 起，还会驻守次要特殊地点。" }
      ]
    },
    "behavior": {
      "paragraphs": ["靠近潜兵进行近战攻击，必要时可呼叫增援。"],
      "traits": ["翻越障碍", "呼叫增援"],
      "canCallReinforcements": true
    },
    "elementalProfile": {
      "useDefaultBaseline": true,
      "overrides": [
        { "elementId": "fire", "multiplier": 0.5 }
      ]
    },
    "statusEffectProfile": {
      "baselineId": "standard_small",
      "overrides": []
    },
    "attacks": [
      {
        "attackId": "claw_swipe",
        "nameZh": "抓挠",
        "imageAssetKey": "scavenger_tearing_pincers",
        "descriptionZh": "近距离挥爪攻击。",
        "isPrimary": true,
        "components": [
          {
            "componentId": "melee_claw",
            "labelZh": "近战抓挠",
            "damageType": "melee",
            "standardDamage": { "status": "known", "value": 40 },
            "durableDamage": { "status": "known", "value": 30 },
            "armorPenetrationAngles": [2, 0, 0, 0],
            "staggerForce": { "status": "known", "value": 10 },
            "pushForce": { "status": "known", "value": 5 },
            "demolitionForce": { "status": "known", "value": 10 }
          }
        ]
      }
    ],
    "tacticalTips": [
      {
        "textZh": "可使用漫游车或爆炸武器高效清理。",
        "subTips": ["优先击杀可呼叫增援的个体。"],
        "relatedEntryIds": ["hd2.stratagem.bp_guard_dog_rover"]
      }
    ]
  },
  "relations": []
}
```

#### B. 新增变种敌人（`extends` 继承与局部覆写边界）

以 `wiki-content/enemies/terminid/small.json` 中已落地的 `孢裂食腐虫`（`hd2.enemy.scavenger_spore_burst`）和 `毒瘴食腐虫`（`hd2.enemy.scavenger_noxious`）为例，变种通过 `enemy.extends` 继承基础型后按需覆写：

```json
{
  "entryId": "hd2.enemy.scavenger_spore_burst",
  "kind": "enemy",
  "nameZh": "孢裂食腐虫",
  "nameEn": "Spore Burst Scavenger",
  "summary": "孢裂变种中的食腐虫变体，死亡时会爆炸并释放酸液孢子云。",
  "iconKey": "ic_terminid",
  "portraitAssetKey": "scavenger_spore_burst_portrait",
  "overviewZh": "孢裂食腐虫是食腐虫在孢裂变种中的变体，属于小型终结族。",
  "changeHistory": [
    {
      "patchVersion": "1.003.000",
      "date": "2025-05-13",
      "changeType": "fix",
      "descriptionZh": "孢裂食腐虫现在可以正常攻击了。"
    }
  ],
  "sourceId": "wikigg_scavenger_spore_burst",
  "verifiedPatch": "01.003.000",
  "enemy": {
    "faction": "terminid",
    "sizeClass": "small",
    "familyKey": "scavenger",
    "extends": "hd2.enemy.scavenger",
    "subFactionZh": "孢裂变种",
    "minDifficulty": { "status": "known", "value": 2 },
    "statusEffectProfile": {
      "baselineId": "standard_small",
      "overrides": [
        {
          "statusId": "gloom_haze",
          "isExtra": true,
          "labelZh": "阴霾",
          "minThreshold": 0.0,
          "maxThreshold": 1.0,
          "damageMultiplier": 1.0,
          "durationMultiplier": 1.0
        }
      ]
    },
    "attacks": [
      {
        "attackId": "mycotic_explosion",
        "nameZh": "死亡时爆炸",
        "imageAssetKey": "mycotic_explosion",
        "isPrimary": false,
        "components": [
          {
            "componentId": "explosion",
            "labelZh": "孢子爆炸",
            "damageType": "explosive",
            "standardDamage": { "status": "known", "value": 25 },
            "durableDamage": { "status": "unknown" },
            "armorPenetrationAngles": [6, 5, 6],
            "innerRadiusMeters": 1.0,
            "outerRadiusMeters": 2.0,
            "shockwaveRadiusMeters": 2.5
          },
          {
            "componentId": "acid_splash",
            "labelZh": "酸液飞溅",
            "damageType": "status",
            "standardDamage": { "status": "unknown" },
            "durableDamage": { "status": "unknown" },
            "damageSummaryZh": "标准 3/s、耐久 0/s（持续 4 秒，酸液属性）",
            "armorPenetrationAngles": [1, 1, 1, 0],
            "inflictedStatusEffects": ["酸液飞溅（Acid Splash）"]
          }
        ]
      }
    ],
    "replaceAttacks": false,
    "tacticalTips": [
      {
        "textZh": "处于燃烧状态下死亡的孢裂变种不会释放孢子。",
        "relatedEntryIds": ["hd2.stratagem.sw_flamethrower"]
      }
    ],
    "replaceTacticalTips": true
  },
  "relations": [
    { "type": "variant_of", "targetId": "hd2.enemy.scavenger" }
  ]
}
```

**继承 / 不继承规则与避坑提醒：**

1. **绝不继承的顶层字段**：`portraitAssetKey`、`quote`、`overviewZh`、`changeHistory` **不会**从父级继承；变体若需展示立绘、引语、简介或更新历史，必须自行填写。
2. **血池与部位覆写**：`poolOverrides` / `partOverrides` 仅覆写基础型中已有 `poolId` / `partId` 的非空字段；新增全新血池/部位须设 `"isNewPool": true`（配 `labelZh`）或 `"isNewPart": true`（配 `nameZh`）。
3. **百科字段与列表合并**：
   - `subFactionZh`、`infoboxDescriptionZh`、`minDifficulty`、`staggerThreshold`、`pushThreshold`、`spawning`、`behavior`：子项填写即覆盖，省略则继承基础型。
   - `elementalProfile` / `statusEffectProfile`：省略则继承；若声明相同 `baselineId` 则按 `statusId`/`elementId` 合并 `overrides`，`isExtra = true` 可追加基线外状态（如孢裂食腐虫的 `gloom_haze`）。
   - `attacks`：`replaceAttacks = false`（默认）时按 `attackId` 追加或覆写父级招式（如孢裂食腐虫保留基础“抓挠”并追加“死亡时爆炸”）；`replaceAttacks = true` 时完全替换为自身列表（如 `毒瘴食腐虫` 替换为全新三招）。
   - `tacticalTips`：`replaceTacticalTips = true` 或自身 `tacticalTips` 非空时替换为自身列表，否则继承父级。
4. **未核验字段必须显式标 `unknown`（严禁脑补抄父级）**：例如 `毒瘴食腐虫` 在资料站尚缺精确最低难度与踉跄阈值时，必须显式写 `"minDifficulty": { "status": "unknown" }`、`"staggerThreshold": { "status": "unknown" }`，否则会错误继承基础型普通食腐虫的 `1` 而误导玩家。同时建议在 `relations` 中补充 `variant_of` 以便图鉴页展示变体画廊。

---

### 场景 4：游戏补丁更新已有数值

1. 在 `wiki-content/sources.json` 更新或新增本次补丁的来源条目（填好 `url`、`verifiedDate`、
   `defaultPatch`）。
2. 打开受影响的战备 / 武器 / 敌人 JSON：
    - 修改变化的数值或方向；
    - **只把已实际核验的条目**推进 `"verifiedPatch"`（如果只有某个别字段先按新补丁核验了，可只在该字段里覆写
      `"sourceId"` 和 `"verifiedPatch"`）；
    - 没有重新核验的条目不要动它的 `"verifiedPatch"`，保留历史标记。

---

### 场景 5：补充搜索别名与俗称

搜索只匹配 **正式中文名、英文名、型号（`modelCode`）、别名（`aliases`）与战备方向序列**（不搜 `summary`
简介文本）。

- **不需要手写的情况**：大小写差异、全半角、空格、中英文引号（`“”`）、点号（`.`）、连字符（`-`）在搜索时会自动忽略。例如
  `"AR-23"` 搜 `ar23`、`"“飞鹰”空袭"` 搜 `飞鹰空袭`、`"StA-X3 W.A.S.P.发射器"` 搜 `wasp`
  **都能直接命中，不用额外加别名**。
- **需要手写的情况**：玩家常用俗称、缩写或不含原字的昵称（例如 `"500kg"`、`“飞鹰500kg”`、`"大强袭"`、
  `"大牛"`），请加进 `"aliases"`：
  ```json
  "aliases": [
    { "locale": "zh-CN", "text": "500kg" },
    { "locale": "zh-CN", "text": "核弹" }
  ]
  ```

---

### 场景 6：为支援武器补充 `weaponProfile` 与多分量伤害

支援武器继续留在 `wiki-content/stratagems/support_weapon.json`，只需在 `stratagem` 下挂载
`weaponProfile`（内含 `configurations[]` 与 `attacks[].components[]`），即可自动参与搜索型号索引、对位推算与推荐：

```json
"weaponProfile": {
  "configurations": [
    {
      "configId": "aphet_mode",
      "labelZh": "穿甲高爆曳光弹（APHET）",
      "modelCode": "AC-8",
      "attacks": [
        {
          "attackId": "aphet_round",
          "nameZh": "20mm 穿甲高爆弹",
          "components": [
            {
              "componentId": "projectile",
              "labelZh": "弹头直击",
              "componentKind": "direct",
              "normalDamage": { "status": "known", "value": 325 },
              "durableDamage": { "status": "known", "value": 260 },
              "armorPenetration": { "status": "known", "value": 4 }
            },
            {
              "componentId": "blast",
              "labelZh": "命中爆炸（内圈）",
              "componentKind": "explosive",
              "normalDamage": { "status": "known", "value": 150 },
              "durableDamage": { "status": "known", "value": 150 },
              "armorPenetration": { "status": "known", "value": 3 },
              "innerRadiusMeters": 2.0,
              "outerRadiusMeters": 4.0
            }
          ]
        }
      ]
    }
  ]
}
```

---

### 场景 7：新增敌人多视角部位 WebP 与绿色区域映射

1. **准备图片**：将视角底图、高亮蒙版与独立部位图压缩为 **`.webp`** 放入
   `wiki-content/assets/anatomy/<enemySlug>_<viewId>_<partId>.webp`（ **严禁 `.svg`**，分辨率
   `<= 1200×900`，单张体积 `<= 350 KB`）。同视角部位推荐采用 `900×600` 共享底图配合 `VP8L` 无损透明高亮蒙版（`*_mask.webp`）；剥甲后或独立机位部位则直接提供完整整图。
2. **编写解剖描述**：新建 `wiki-content/anatomy/<enemyId>.json`（文件名必须等于 `enemyId`）：
    - `defaultAssetKey`：默认展示的 WebP `assetKey`，其宽高比须与 `views[].width` / `height` 一致；
    - `partAssets`：`<partId> -> <assetKey>` 非空映射表（须与视角声明宽高比一致；同视角共用底图时可指向共享底图 `assetKey`，独立整图则指向对应整图）；
    - `partOverlayAssets`（可选）：`<partId> -> <overlayAssetKey>` 高亮蒙版映射表；凡在 `partOverlayAssets` 中声明的 `partId` 必须同时存在于 `partAssets` 中，且蒙版 WebP 宽高比须与视角声明一致（剥甲等独立整图无需配置此项）；
    - `hitMap`（可选）：由离线脚本识别原图亮绿色区域生成的 `width x height`（`1..600`，常用 `150x100`）调色板 `partPalette` 与 `intactRle`/`brokenRle` 透明点击映射层（`0` 为空白，`1..N` 对应 `partPalette`，偶数长度 `[值, 连续像素数, ...]` 且总和等于 `width * height`）；若主体图仅含 `MAIN` 文字而无具体绿色高亮区域，则不写入 `hitMap`，仅保留 `partAssets["main"]` 供列表点击切换。

---

### 场景 8：维护补丁规则表、实测记录与分组推荐

1. **补丁规则**：在 `wiki-content/rules/damage_rules.json` 按 `patchVersion` 维护
   `penetrateMultiplier`、`equalArmorMultiplier`、`ricochetMultiplier`。
2. **实测事实**：在 `wiki-content/matchups/evidence.json` 登记 `MatchEvidence`（`attackRef` 可指向
   `weapon` 或挂载 `weaponProfile` 的 `stratagem`；`patchVersion` 必须已在 `damage_rules.json` 中定义）。
3. **分组推荐**：在 `wiki-content/matchups/recommendations.json` 按
   `(enemyId, partId, partState, goal)` 登记编辑实证推荐与 `priorityOrder`
   （若同补丁同条件下实测与规则推算冲突，对位引擎会自动标记“待复核”并从推荐列表中剔除）。

---

### 场景 9：维护敌人立绘、武器插图 WebP 与通用元素/异常状态基线（`enemy_defaults.json`）

1. **转换与放置立绘 / 敌人武器插图**：
   - **立绘**：放入 `wiki-content/assets/portraits/<portraitAssetKey>.webp`，在条目顶层写 `"portraitAssetKey"`。录入后将自动用于**敌人列表卡片、详情顶部档案卡、独立变体画廊及「解剖与对位」/「说明与关联」关联卡片**（未录入时自动回退阵营 `iconKey`）。
   - **敌人武器插图**：放入 `wiki-content/assets/enemy_weapons/<imageAssetKey>.webp`，在 `enemy.attacks[].imageAssetKey` 引用。
   - **硬性规格**：**严禁 `.svg`**，仅允许 `.webp`，硬上限分辨率 **`<= 640×640`**（推荐 **`320×320`**）、单张体积 **`<= 150 KB`**。可使用 `ffmpeg` 保持透明通道等比缩放导出：
     ```powershell
     ffmpeg -i input.png -vf "scale='min(320,iw)':'min(320,ih)':force_original_aspect_ratio=decrease" -c:v libwebp -quality 85 -compression_level 6 output.webp
     ```
2. **维护 `wiki-content/rules/enemy_defaults.json`**：
   - `elementalDefaults[]`：定义通用元素伤害默认倍率（`elementId`、`labelZh`、`defaultMultiplier`）。
   - `statusBaselines[]`：按 `baselineId`（当前为 `standard_small`）定义通用异常状态阈值与倍率（`statusId`、`labelZh`、`minThreshold`、`maxThreshold`、`damageMultiplier`、`durationMultiplier`）。
   - `statusFormulaNoteZh` 与 `partTableFootnotesZh[]`：分别控制异常状态触发概率说明与部位数据表底部 6 条通用附注；顶层须填写已在 `sources.json` 登记的 `sourceId`。
   - **基线 vs 差异覆写原则**：仅将全阵营/全体型档位共用的默认值放入 `enemy_defaults.json`；单个敌人的特殊抗性（如 `fire` `0.5`）或专属状态（如 `gloom_haze` + `"isExtra": true`）一律写在各自条目 `elementalProfile.overrides` / `statusEffectProfile.overrides` 中。

---

## 4. 改完后如何校验与预览

1. **快速校验 JSON 并重新生成离线包**（改完内容源后必跑，几秒内即可暴露格式/引用/图标/重复错误）：
   ```powershell
   .\gradlew.bat :composeApp:generateWikiAssets
   ```
2. **跑全量单测与双端编译**：
   ```powershell
   .\gradlew.bat :build-logic:test :composeApp:desktopTest :composeApp:testAndroidHostTest :desktopApp:compileKotlin :androidApp:compileDebugKotlin
   ```
3. **启动桌面端直观检查 UI 效果**：
   ```powershell
   .\gradlew.bat :desktopApp:hotRun --auto
   ```

---

## 5. 常见构建报错排查

| 报错关键词                                                             | 常见原因                                                                                                    | 解决方法                                                                          |
|------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------|
| `Encountered an unknown key '...'`                                     | JSON 里写了未定义的字段名或拼错了字段名                                                                     | 对照第 2/3 节模板核对拼写                                                         |
| `条目的 category (...) 与所在文件 (...json) 不一致`                    | 战备分类与文件名不匹配（同样适用于武器的 `slot`/`weaponClass` 与敌人的 `faction`/`sizeClass` 目录及文件名） | 移到对应的目录/文件或修正字段值                                                   |
| `武器子类文件名 (...) 不属于槽位 ...`                                  | 槽位与子类组合非法（例如把 `melee.json` 放进 `throwable/`）                                                 | 参照第 2 节各槽位合法子类列表调整                                                 |
| `未登记的 sourceId: ...`                                               | 引用了 `sources.json` 中不存在的 `sourceId`                                                                 | 先在 `wiki-content/sources.json` 登记该 `sourceId`                                |
| `moko-resources 中不存在图标: ...`                                     | 拼错了 `iconKey` 或忘记把 `.svg` 放进资源目录                                                               | 核对 `composeApp/src/commonMain/moko-resources/images/` 下的文件名（不含 `.svg`） |
| `training.order 必须从 1 连续编号至 N`                                 | 删除或插入可训练战备后序号断号或重复                                                                        | 检查所有带 `training` 的战备，确保 `order` 为连续的 `1..N`                        |
| `status=known 时 value 不能为空` / `非 known 状态时 value 必须为 null` | `known` 忘了填 `value`，或 `unknown` 多写了 `value`                                                         | 检查 `WikiFact` 四态结构                                                          |
| `覆写目标部位在基础型中不存在`                                         | `partOverrides` 写错了 `partId`，或新增部位漏了 `"isNewPart": true`                                         | 核对基础型 `parts[].partId` 或补充 `"isNewPart": true`                            |
| `严禁使用 SVG 作为图片资产` / `WebP 分辨率 ... 超出上限`               | `assets/anatomy/`、`assets/portraits/` 或 `assets/enemy_weapons/` 放入了 `.svg`、非 `.webp` 或分辨率/体积超出对应目录上限（解剖 `1200×900` / `350 KB`；立绘与武器 `640×640` / `150 KB`） | 按场景 7 / 场景 9 的 `ffmpeg` 命令转为合规 `.webp` 并压缩体积                     |
| `部位图片 WebP 不存在或未通过校验` / `部位蒙版图片 WebP 不存在或未通过校验` / `partAssets 引用的部位不存在` / `partOverlayAssets 引用的部位不存在` / `partOverlayAssets 引用的部位必须在 partAssets 中声明底图` / `声明宽高比 ... 不一致` | `anatomy/<enemyId>.json` 引用的底图或蒙版 WebP 缺失、部位 ID 拼错、`partOverlayAssets` 未在 `partAssets` 声明底图或图片宽高比与视角声明不一致 | 核对 `assets/anatomy/` 文件名、展开后的 `parts[].partId`、`partAssets` 与 `partOverlayAssets` 对应关系及 `width`/`height` 比例 |
| `RLE 像素总数 (...) 与 hitMap 尺寸 (...) 不一致` / `RLE 部位索引越界` / `hitMap 尺寸 ... 必须在 1..600 范围内` | `hitMap` 的 `intactRle`/`brokenRle` 游程总和、调色板索引或尺寸不合法                                        | 检查 `partPalette`（`0` 为空白，`1..N` 对应部位）及各段游程之和是否等于 `width * height`                          |
| `wiki_gg 来源必须填写协议 license`                                     | `sources.json` 中 `wiki_gg` 条目缺少 `license` 或 `url`                                                     | 补齐 `url` 与 `license`（如 `CC BY-SA 4.0`）                                      |
| `patchVersion 未在 damage_rules.json 中定义`                           | `evidence.json` 或 `recommendations.json` 使用了未登记的补丁号                                              | 先在 `wiki-content/rules/damage_rules.json` 增加对应 `patchVersion`               |
| `assets/portraits 中不存在立绘 WebP` / `assets/enemy_weapons 中不存在武器 WebP` | 拼错了 `portraitAssetKey` 或 `attacks[].imageAssetKey`，或忘记把 `.webp` 放进对应目录                      | 核对 `wiki-content/assets/portraits/` 或 `enemy_weapons/` 下的文件名（不含 `.webp`） |
| `armorPenetrationAngles 为空或长度必须为 3..4` / `每项必须在 0..10 范围内` | 敌人攻击分量的多角度穿甲数组长度不是 3 或 4，或数值越界                                                     | 保持空数组 `[]`（未知）或填写 3~4 个 `0..10` 整数                                 |
| `minDifficulty 必须在 1..10 范围内`                                    | `enemy.minDifficulty` 或 `spawning.difficultyRules[].minDifficulty` 超出绝地潜兵难度范围 `1..10`            | 修改为 `1..10` 整数，未知请用 `{"status": "unknown"}`                             |
| `tacticalTips.relatedEntryIds` 目标不存在                              | 战术建议引用的 `entryId` 拼写错误或尚未收录                                                                 | 核对目标条目的 `entryId` 或先录入该关联条目                                       |
| `声明 ... 时必须存在 rules/enemy_defaults.json` / `elementId 在 enemy_defaults.json 中不存在` / `baselineId 在 enemy_defaults.json 中不存在` / `statusId (...) 在基线 ... 中不存在` | 缺失 `enemy_defaults.json`，或条目中引用了未在通用基线中定义的 `elementId` / `baselineId` / `statusId`       | 核对 `enemy_defaults.json` 中的 ID；基线外专属状态须加 `"isExtra": true`          |
| `isExtra=true 时必须提供非空 labelZh` / `必须提供 minThreshold` / `必须提供 maxThreshold` / `不得与基线 ... 已有项重复` | 额外异常状态行缺少必填字段，或 `statusId` 与基线重复 / `minThreshold > maxThreshold`                          | 补全 `labelZh`、`minThreshold`、`maxThreshold` 并保证 `minThreshold <= maxThreshold` |
