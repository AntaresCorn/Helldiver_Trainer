# Helldiver Trainer 离线数据库（Wiki）维护与更新手册

本手册用于新增、修正或随游戏补丁更新战备、武器、敌人、解剖图与来源数据。只需修改 `wiki-content/` 下的
JSON 与 WebP 资产，构建期由 `build-logic` 自动校验并同步生成离线数据包（当前 `schemaVersion = 4`，`314`
条目、`20.71 MiB`）与训练器清单。架构详情见 [wiki-design.md](./wiki-design.md)。

---

## 1. 目录分工

### 可手动修改的目录

```text
wiki-content/
├── sources.json                   # 来源登记表（当前 205 条；wiki_gg 须填 url、license 与 attribution）
├── rules/
│   ├── damage_rules.json          # 按补丁号维护穿甲阶梯系数（01.008.001 / 01.001.200 / 01.000.400）
│   ├── enemy_defaults.json        # 9 元素默认倍率、statusBaselines（standard_small / explicit_only）与 6 条部位附注
│   └── weapon_attachments.json    # 武器自定义配件库（4 槽位、34 配件及分武器变体修正值）
├── anatomy/                       # 敌人多视角映射与 RLE 热区（<enemyId>.json，当前 86 份）
├── assets/
│   ├── anatomy/                   # 解剖底图/无损蒙版/独立整图 WebP（<= 1200×900，<= 350 KB，严禁 SVG）
│   ├── portraits/                 # 敌人透明立绘 WebP（<= 640×640，<= 150 KB，推荐 320px q72，严禁 SVG）
│   ├── enemy_weapons/             # 敌人武器插图 WebP（<= 640×640，<= 150 KB，推荐 320px q72，严禁 SVG）
│   ├── weapons/                   # 玩家武器高清透明渲染图 WebP（<= 640×640，<= 150 KB，推荐主/副 640×360、投掷 360×360 q75）
│   └── weapon_attachments/        # 武器配件透明图标 WebP（<= 256×256，<= 60 KB，推荐 128×128 q72）
├── matchups/
│   ├── evidence.json              # 实测事实表 MatchEvidence
│   └── recommendations.json       # 按 (partState, goal) 分组推荐表
├── stratagems/<category>.json     # 7 类战备（eagle/orbital/support_weapon/backpack/vehicle/defensive/mission）
├── weapons/<slot>/<class>.json    # 13 文件、111 把武器（primary / secondary / throwable；支援武器暂留 stratagems/support_weapon.json）
└── enemies/<faction>/<size>.json  # 12 文件、89 个敌人（terminid / automaton / illuminate × small / medium / heavy / massive）
```

- **矢量图标（`iconKey`）**：放 `composeApp/src/commonMain/moko-resources/images/<iconKey>.svg`
  ；敌人阵营可直接复用 `ic_terminid`、`ic_automaton`、`ic_illuminate`。

### 严禁手改的生成产物

- `composeApp/src/commonMain/composeResources/files/wiki/`（构建期全量覆写，已 `.gitignore`）
- `composeApp/build/generated/wiki/kotlin/`（`GeneratedStratagemCatalog.kt`、`WikiIconRegistry.kt`）
- `composeApp/.../util/StratagemStore.kt`（仅委托生成清单，不再手写战备）

> `WikiValidator` 启用 `ignoreUnknownKeys = false`， **禁止新增未定义字段或 JSON 注释**。

---

## 2. 枚举与数值写法速查

| 字段                                      | 合法值                                                                                                                                                                                                                                                                                                                                              | 关键约束                                                                                                                                                                                             |
|-------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `sources[].sourceType`                    | `project_migration`、`wiki_gg`、`patch_notes`、`official`                                                                                                                                                                                                                                                                                           | `wiki_gg` 必填 `url`、`license`（如 `CC BY-SA 4.0`）与 `attribution`                                                                                                                                 |
| `kind`                                    | `stratagem`、`weapon`、`enemy`                                                                                                                                                                                                                                                                                                                      | 与载荷对象互斥对应                                                                                                                                                                                   |
| `stratagem.category`                      | `eagle`、`orbital`、`support_weapon`、`backpack`、`vehicle`、`defensive`、`mission`                                                                                                                                                                                                                                                                 | 须与文件名一致；`directions` 仅含 `UP`/`RIGHT`/`DOWN`/`LEFT`                                                                                                                                         |
| `weapon.slot` / `weaponClass`             | `primary`: `assault_rifle`/`marksman_rifle`/`submachine_gun`/`shotgun`/`explosive`/`energy_based`/`sniper_rifle`/`special`<br>`secondary`: `pistol`/`melee`/`special`<br>`throwable`: `standard`/`special`                                                                                                                                          | 须与目录名、文件名一致                                                                                                                                                                               |
| `weapon` 扩展枚举                         | `roundType`: `mags`/`rounds`/`heat`/`throwable`/`melee`<br>`deliveryType`: `projectile`/`explosion`/`beam`/`arc`/`spray`/`melee`/`status`/`shrapnel`<br>`noiseLevel`: `none`/`supressor_small`/`weapon_small`/`weapon_medium`/`weapon_large`/`explosion_small`/`explosion_large`<br>配件 `slot`: `optics`/`muzzle`/`underbarrel`/`magazine`/`other` | `pelletCount >= 1`；`armorPenetrationAngles` 空或 `3..4` 档（`0..10`）；爆炸半径 `inner <= outer <= shockwave`；`attachments[]` 须引用 `weapon_attachments.json` 中已定义 `attachmentId`/`variantId` |
| `enemy.faction` / `sizeClass`             | `terminid`/`automaton`/`illuminate` × `small`/`medium`/`heavy`/`massive`                                                                                                                                                                                                                                                                            | 须与目录名、文件名一致                                                                                                                                                                               |
| `relations[].type`                        | `calls_in`（`stratagem -> weapon`）、`variant_of`（同类指向）                                                                                                                                                                                                                                                                                       | 禁自指与成环；单向录入即可，构建期自动展开反向边                                                                                                                                                     |
| `components[].componentKind`              | `direct`、`explosive`、`fire`、`status`                                                                                                                                                                                                                                                                                                             | 武器/支援武器多分量拆解                                                                                                                                                                              |
| `enemy.attacks[].components[].damageType` | `melee`、`ballistic`、`energy`、`explosive`、`acid`、`fire`、`arc`、`gas`、`status`、`special`                                                                                                                                                                                                                                                      | `armorPenetrationAngles` 须为空 `[]` 或长度 `3..4`（项值 `0..10`）；支持 `damageSummaryZh`、`shockwaveRadiusMeters`、`inflictedStatusEffects`                                                        |
| `onBreak[].effectType`                    | `expose_part`、`disable_ability`、`bleed_out`、`fatal`                                                                                                                                                                                                                                                                                              | `expose_part` 必填 `targetPartId`；保护链与 `onBreak` 禁止成环                                                                                                                                       |
| `partState` / `goal` / `verdict`          | `intact`/`broken`；`strip_armor`/`kill`/`disable_ability`/`attack_exposed`；`penetrates`/`reduced`/`ricochet`/`strips_armor`/`kills`/`blocked`/`unknown`                                                                                                                                                                                            | 对位实测与分组推荐枚举                                                                                                                                                                               |
| `changeHistory[].changeType`              | `change`、`fix`、`buff`、`nerf`、`added`                                                                                                                                                                                                                                                                                                            | `patchVersion` 与 `descriptionZh` 不可为空                                                                                                                                                           |
| `minDifficulty`                           | `1..10` 整数                                                                                                                                                                                                                                                                                                                                        | `enemy.minDifficulty` 为 `WikiFact<Int>`；`spawning.difficultyRules[].minDifficulty` 为可空整数                                                                                                      |
| `statusEffectProfile.overrides[]`         | `isExtra`、`immune`、`labelZh`、`minThreshold`、`maxThreshold`、`damageMultiplier`、`durationMultiplier`                                                                                                                                                                                                                                            | `isExtra=true` 须填非空 `labelZh`、`minThreshold`、`maxThreshold` 且不与基线重复；`min <= max`                                                                                                       |
| 四态 `WikiFact.status`                    | `known`、`unknown`、`not_applicable`、`unlimited`                                                                                                                                                                                                                                                                                                   | 仅 `known` 带非负 `value`；`unlimited` 仅限 `stratagem.uses` 与 `weapon.magazineCapacity`                                                                                                            |

- **数值写法与局部溯源**：`{"status":"known","value":180.0,"unit":"seconds"}`（`seconds`→`秒`、
  `rounds`→`发`、`rpm`→`发/分`），可按需附加 `sourceId`、`verifiedPatch`、`condition`；未核验写
  `{"status":"unknown"}`。

---

## 3. 常见更新操作步骤（SOP）

### 3.1 新增战备（含支援武器 `weaponProfile`）

1. 将 `.svg` 图标放入 `moko-resources/images/`，在 `sources.json` 登记来源，并在
   `stratagems/<category>.json` 追加条目。
2. 参与“战备英雄”训练须填 `iconKey` 及 `training: {"legacyId":"...","order":115}`（`order` 须从
   `1..N` 连续，当前最大 `114`）；仅 Wiki 展示则省略 `training`。
3. 支援武器/攻击型战备可在 `stratagem` 下挂载
   `weaponProfile.configurations[].attacks[].components[]` 直接参与型号检索与对位推算（示例见
   `stratagems/support_weapon.json` 中 `hd2.stratagem.autocannon`）。

```json
{
  "entryId": "hd2.stratagem.sw_example",
  "kind": "stratagem",
  "nameZh": "示例支援武器",
  "nameEn": "Example Support Weapon",
  "aliases": [{ "locale": "zh-CN", "text": "示例枪" }],
  "summary": "一句话简介（仅展示，不参与搜索）。",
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
    "training": { "legacyId": "sw_34", "order": 115 }
  },
  "relations": []
}
```

### 3.2 新增武器、改型与配件改装

1. 在 `sources.json` 登记来源，将高清透明渲染图（`wp_<slug>.webp`，主/副 `<= 640×360 q75`，投掷
   `<= 360×360 q75`）放入 `wiki-content/assets/weapons/`。
2. 打开 `weapons/<slot>/<weaponClass>.json` 追加条目，顶层复用 `portraitAssetKey`、`quote`、
   `overviewZh`、`changeHistory`；改型武器在 `relations` 添加
   `{"type":"variant_of","targetId":"<基础型entryId>"}`。
3. 多弹种/蓄力/过热阶梯在 `configurations[].attacks[]` 拆分，下挂副武器拆分为 `base` + `underbarrel`
   多配置；霰弹枪按单弹丸伤填 `normalDamage`/`durableDamage` 并设 `pelletCount`，破片分量加
   `"isShrapnel": true`（防止虚高保底直击估算）。
4. 若支持配件改装，先在 `rules/weapon_attachments.json` 登记配件与变体（图标放
   `assets/weapon_attachments/<key>.webp`，`<= 128×128 q72`），再在武器的 `weapon.attachments[]` 中按
   `attachmentId + variantId` 挂载。

```powershell
# 主/副武器渲染图（投掷物将 640:360 改为 360:360）
ffmpeg -i input.png -vf "scale='min(640,iw)':'min(360,ih)':force_original_aspect_ratio=decrease:flags=lanczos" -c:v libwebp -quality 75 -compression_level 6 wp_example.webp
# 武器配件图标
ffmpeg -i input.png -vf "scale='min(128,iw)':'min(128,ih)':force_original_aspect_ratio=decrease:flags=lanczos" -c:v libwebp -quality 72 -compression_level 6 att_example.webp
```

### 3.3 新增或更新敌人（基础型、变种与多表敌人）

1. 先在 `sources.json` 登记来源，并按 3.5 / 3.6 备好立绘、武器插图与解剖资源。
2. 在 `enemies/<faction>/<sizeClass>.json` 中录入条目（ **推荐新条目采用自包含显式字段 +
   `relations: variant_of`**，防止误继承父级未核验数值；若复用既有 `extends`，须牢记
   `portraitAssetKey`/`quote`/`overviewZh`/`changeHistory` **绝不继承**，且缺失的 `minDifficulty`/
   `staggerThreshold` 须显式标 `{"status":"unknown"}`）。
3. **关键数值细则**：
    - `pools[].maxHealth` 须为正整数；有流血速率时写 `bleedHealth` + `bleedRatePerSecond > 0`；维基标
      `[-0/s]` 的纯附加体质血池 **仅写 `bleedHealth` 并省略 `bleedRatePerSecond`**（填 `0.0`
      会触发校验失败）。
    - `durability`、`explosionResistance` 取值 `0.0..1.0`；跨难度浮动血量/护甲将默认值填主字段并在
      `condition` 与 `notes` 注明高难档位。
    - 多形态/双血池敌人（如无票者轻/中/重三表、坦克车体+炮塔双主体、移动工厂/猎杀器破甲前后双表）全部完整收纳进同一条目的
      `pools`/`parts` 并以前缀区分名称与 `partId`。
    - `statusEffectProfile`：与 17 项小型表一致（或仅追加少量额外行）时用
      `baselineId: "standard_small"`；其余独特接收槽组合一律用 `baselineId: "explicit_only"` 并以
      `isExtra: true` 精确列出游戏实际状态槽，禁止臆造未配置状态；无状态接收器的舰船单位（如运输舰/穿梭舰/统御舰/航母/巡洋舰）置为
      `null`。

```json
{
  "entryId": "hd2.enemy.example_bug",
  "kind": "enemy",
  "nameZh": "示例敌人",
  "nameEn": "Example Enemy",
  "aliases": [{ "locale": "en", "text": "Example Enemy" }],
  "summary": "列表卡片一句话摘要。",
  "iconKey": "ic_terminid",
  "portraitAssetKey": "example_bug_portrait",
  "quote": { "textZh": "官方引语。", "attributionZh": "官方资料" },
  "overviewZh": "百科档案顶部完整简介。",
  "changeHistory": [
    { "patchVersion": "1.001.100", "date": "2024-09-17", "changeType": "change", "descriptionZh": "生命值调整。" }
  ],
  "sourceId": "wikigg_example_bug",
  "verifiedPatch": "01.001.200",
  "enemy": {
    "faction": "terminid",
    "sizeClass": "small",
    "familyKey": "example_bug",
    "mainPoolId": "main",
    "pools": [
      { "poolId": "main", "labelZh": "主体血池", "maxHealth": { "status": "known", "value": 60 }, "isMain": true },
      { "poolId": "head_pool", "labelZh": "头部血池", "maxHealth": { "status": "known", "value": 20 } }
    ],
    "parts": [
      {
        "partId": "main",
        "nameZh": "主体",
        "healthPoolRef": "main",
        "armor": { "status": "known", "value": 0 },
        "durability": { "status": "known", "value": 0.0 },
        "toMainRatio": { "status": "known", "value": 1.0 },
        "explosionResistance": { "status": "known", "value": 0.0 },
        "onBreak": [{ "effectType": "fatal", "descriptionZh": "主体归零击杀" }]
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
        "onBreak": [{ "effectType": "fatal", "descriptionZh": "头部破坏击杀" }]
      }
    ],
    "subFactionZh": "孢裂变种",
    "infoboxDescriptionZh": "信息卡简述。",
    "minDifficulty": { "status": "known", "value": 1 },
    "staggerThreshold": { "status": "known", "value": 1 },
    "spawning": {
      "summaryParagraphs": ["全难度下在巡逻队与增援中出现。"],
      "spawnTags": ["全难度", "巡逻队"],
      "difficultyRules": [{ "minDifficulty": 4, "textZh": "难度 4 起驻守次要特殊地点。" }]
    },
    "behavior": { "paragraphs": ["近身攻击并可呼叫增援。"], "traits": ["呼叫增援"], "canCallReinforcements": true },
    "elementalProfile": { "useDefaultBaseline": true, "overrides": [{ "elementId": "fire", "multiplier": 0.5 }] },
    "statusEffectProfile": { "baselineId": "standard_small", "overrides": [] },
    "attacks": [
      {
        "attackId": "claw_swipe",
        "nameZh": "抓挠",
        "imageAssetKey": "scavenger_tearing_pincers",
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
      { "textZh": "使用爆炸武器可高效清群。", "subTips": [], "relatedEntryIds": ["hd2.stratagem.bp_guard_dog_rover"] }
    ]
  },
  "relations": []
}
```

### 3.4 补丁更新与搜索别名

- **补丁更新**：在 `sources.json` 更新/登记新补丁来源，仅推进 **已实测/已核验**条目的 `verifiedPatch`
  （或单字段级 `verifiedPatch`），未核验条目保留旧标记。
- **搜索别名**：大小写、全半角、空格、中英文引号/点号/连字符已自动归一化（如 `ar23`、`wasp`、`飞鹰空袭`
  均免手写）；仅将玩家俗称/缩写（如 `500kg`、`大牛`、`浩劫屠夫`）加入 `aliases`。

### 3.5 立绘、敌人武器插图与 `enemy_defaults.json`

- **资产路径与规格**（硬上限 `<= 640×640`、`<= 150 KB`， **严禁 `.svg`**；推荐导出 `<= 320×320 q72`）：
    - 立绘：`wiki-content/assets/portraits/<portraitAssetKey>.webp`
      （自动用于列表、详情顶部档案卡、变体画廊与全部关联卡片；缺失回退阵营图标）。
    - 敌人武器图：`wiki-content/assets/enemy_weapons/<imageAssetKey>.webp`（供
      `attacks[].imageAssetKey` 引用）。
  ```powershell
  ffmpeg -i input.png -vf "scale='min(320,iw)':'min(320,ih)':force_original_aspect_ratio=decrease:flags=lanczos" -c:v libwebp -quality 72 -compression_level 6 output.webp
  ```
- **`rules/enemy_defaults.json`**：维护全局 9 元素默认值、`statusBaselines`（`standard_small` 与
  `explicit_only`）、公式说明与 6 条部位附注；单敌人差异一律写在条目自身的 `overrides` 中。

### 3.6 敌人解剖图（底图+无损蒙版）与 RLE 热区

1. **WebP 规范（`wiki-content/assets/anatomy/*.webp`）**：硬上限 `<= 1200×900`、`<= 350 KB/张`， **严禁
   `.svg`**。
    - **同视角同机位部位**：推荐用 `900×600 q68` 共享无高亮底图（`<slug>_<view>_base.webp`）+ `900×600`
      无损 `VP8L` 透明高亮蒙版（`<slug>_<view>_<partId>_mask.webp`，
      `-c:v libwebp -lossless 1 -compression_level 6`，单张仅 `~1 KB`）。
    - **剥甲露肉或独立机位部位**：直接保存为 `900×600 q68` 独立整图（`<slug>_<view>_<partId>.webp`
      ），无需填 `partOverlayAssets`。
2. **解剖 JSON（`wiki-content/anatomy/<enemyId>.json`）**：
    - `defaultAssetKey` 与 `partAssets`（`<partId> -> <assetKey>`）须与 `views[].width/height` 宽高比一致；
    - `partOverlayAssets`（可选）：`<partId> -> <maskAssetKey>`，其 `partId` 须同时存在于 `partAssets`
      中且宽高比一致；
    - `hitMap`（可选，常用 `150×100`）：`partPalette` 与偶数长度 `intactRle`/`brokenRle`（`0` 为空白，
      `1..N` 对应 `partPalette`，总像素数等于 `width * height`）。

### 3.7 补丁规则、实测记录与推荐表

- `rules/damage_rules.json`：按 `patchVersion` 维护 `penetrateMultiplier`/`equalArmorMultiplier`/
  `ricochetMultiplier`。
- `matchups/evidence.json`：登记实测（`patchVersion` 须已在 `damage_rules.json` 定义，`attackRef`
  可指向武器或带 `weaponProfile` 的战备）。
- `matchups/recommendations.json`：按 `(enemyId, partId, partState, goal)` 与 `priorityOrder`
  维护推荐（与同补丁规则冲突的实测会被引擎自动标记待复核并剔除出推荐）。

---

## 4. 校验、测试与预览命令

```powershell
# 1. 快速校验 JSON/WebP 并重生成离线包
.\gradlew.bat :composeApp:generateWikiAssets --rerun-tasks --console=plain

# 2. 全量单测与双端编译（不自动实机安装）
.\gradlew.bat :build-logic:test :composeApp:desktopTest :composeApp:testAndroidHostTest :desktopApp:jar :androidApp:processDebugMainManifest --console=plain

# 3. 桌面端热重载直观预览 UI
.\gradlew.bat :desktopApp:hotRun --auto
```

---

## 5. 常见构建报错速查

| 报错关键词                                                                                                                    | 原因与修复                                                                                                                     |
|-------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------|
| `Encountered an unknown key '...'`                                                                                            | 字段拼写错误或使用了未定义字段，对照第 2/3 节核对                                                                              |
| `与所在文件/目录不一致` / `不属于槽位`                                                                                        | 战备 `category`、武器 `slot`/`weaponClass`、敌人 `faction`/`sizeClass` 与目录/文件名不匹配                                     |
| `未登记的 sourceId` / `wiki_gg 来源必须填写协议 license`                                                                      | 先在 `sources.json` 补全登记及 `url`、`license`                                                                                |
| `moko-resources 中不存在图标`                                                                                                 | 核对 `moko-resources/images/<iconKey>.svg` 文件名（不含 `.svg`）                                                               |
| `training.order 必须从 1 连续编号至 N`                                                                                        | 检查所有带 `training` 的战备序号是否连续无跳号/重复                                                                            |
| `status=known 时 value 不能为空` / `非 known 状态时 value 必须为 null`                                                        | 按四态约束修复 `WikiFact`                                                                                                      |
| `bleedRatePerSecond 必须大于 0`                                                                                               | 维基 `[-0/s]` 体质血池请省略 `bleedRatePerSecond`（不要写 `0.0`）                                                              |
| `覆写目标部位在基础型中不存在`                                                                                                | 检查 `partOverrides` 的 `partId`，新增部位须加 `"isNewPart": true`                                                             |
| `严禁使用 SVG 作为图片资产` / `超出上限`                                                                                      | 转为合规 `.webp`（解剖 `<= 1200×900` & `350 KB`；立绘/武器 `<= 640×640` & `150 KB`）                                           |
| `部位图片/蒙版图片 WebP 不存在` / `partOverlayAssets 引用的部位必须在 partAssets 中声明底图` / `宽高比不一致`                 | 核对 `assets/anatomy/` 文件名、`partAssets` 与 `partOverlayAssets` 对应关系及同视角 `width/height` 比例                        |
| `RLE 像素总数不一致` / `RLE 部位索引越界` / `hitMap 尺寸`                                                                     | 核对 `partPalette` 索引（`0..N`）、尺寸 `1..600` 及游程之和 `== width * height`                                                |
| `assets/portraits 中不存在立绘 WebP` / `assets/weapons 中不存在武器 WebP` / `assets/weapon_attachments 中不存在配件图标 WebP` | 核对资产文件名（不含 `.webp`）、尺寸与体积上限及目录位置                                                                       |
| `weapon_attachments.json` 配件/变体不存在 / `pelletCount` / 爆炸半径顺序错误                                                  | 核对 `attachmentId`/`variantId` 是否在 `rules/weapon_attachments.json` 注册、`pelletCount >= 1`、`inner <= outer <= shockwave` |
| `armorPenetrationAngles ... 3..4` / `minDifficulty ... 1..10`                                                                 | 穿甲数组留空 `[]` 或填 3–4 个 `0..10` 整数；难度填 `1..10` 或 `unknown`                                                        |
| `patchVersion 未在 damage_rules.json 中定义` / `tacticalTips.relatedEntryIds 目标不存在`                                      | 先在 `damage_rules.json` 补齐补丁号或核对目标 `entryId`                                                                        |
| `enemy_defaults.json` 相关（`elementId`/`baselineId`/`statusId` 不存在、`isExtra=true` 缺字段、`min > max`）                  | 核对 `rules/enemy_defaults.json`；基线外状态须设 `isExtra=true` 并填 `labelZh`/`minThreshold`/`maxThreshold`                   |
