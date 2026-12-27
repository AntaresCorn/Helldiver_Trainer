# Helldiver Trainer 游戏资料库（Wiki）架构与现状设计

本文档面向 Android 与 Desktop（JVM）双端，记录《Helldivers 2》离线游戏资料库（`schemaVersion = 4`）的
**当前架构、数据与媒体资产基线、核心引擎及工程约束**
。日常人工维护条目的操作步骤见 [wiki-update-guide.md](./wiki-update-guide.md)。

---

## 1. 核心原则与当前状态基线

### 1.1 架构原则

- **一次录入，多处复用**：战备、武器、敌人、解剖图与对位数据统一维护于 `wiki-content/`；构建期由
  `build-logic` 校验并同步产出 **训练器静态清单**与 **Wiki 离线数据包**；检索、交互图鉴、对位推算与本地
  AI 问答共享同一 `WikiRepository` 接口。
- **平台严格隔离**：业务逻辑、模型、检索引擎、对位引擎与 AI 编排全在 `:composeApp` 的 `commonMain`
  ；返回键、全屏、本地模型私有存储与计费网络检测通过 `bridge/` 隔离。

### 1.2 技术栈基线（`gradle/libs.versions.toml`）

- 应用版本：`1.8.0`（`versionCode = 11`），Android `minSdk = 26` / `targetSdk = 37`
- 框架与注入：Kotlin `2.5.0`、AGP `9.5.3`（`androidKotlinMultiplatformLibrary`）、Compose Multiplatform
  `1.13.0`、Navigation Compose `2.10.0`、Koin `4.2.2`
- 数据、网络与资源：`kotlinx-serialization` `1.13.0`、`kotlinx-coroutines` `1.11.0`、Ktor `3.6.3`
  、Ktorfit `2.7.5`、`moko-resources` `0.27.1`
- 本地 AI：Koog `1.5.0`、Llamatik `2.7.0`（默认随发版绑定 `MiniCPM5-2B-Q4_K_M.gguf`，存应用私有目录，Android
  零外部存储权限）

### 1.3 当前数据与离线包基线（`schemaVersion = 4` / `packVersion = 4.0.0`）

| 维度           | 当前实测基线                                                            | 说明                                                                                                                                                                                                           |
|----------------|-------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **总条目数**   | **314 条**                                                              | `114` 战备（`training.order` `1..114`）+ **111 武器**（主武器 `59` / 副武器 `27` / 投掷物 `25`；支援武器待后续战备板块统一改造）+ **89 敌人**（终结族 `32` / 机器人 `41` / 光能者 `16`）                       |
| **来源与规则** | `205` 来源 / `3` 补丁规则 / `2` 状态基线 / `34` 配件                    | `sources.json` 全量登记 `CC BY-SA 4.0`；`damage_rules.json` 含 `01.008.001`、`01.001.200` 与 `01.000.400`；`weapon_attachments.json` 收录 `4` 槽位 `34` 种配件（`60` 把武器共 `589` 挂载）                     |
| **交互解剖图** | **86 套** / **239 视角** / **1,652 WebP**                               | 采用底图复用+无损蒙版方案（`900×600` 共享底图 + `VP8L` 高亮蒙版 + 少数独立剥甲/特写图，`150×100` RLE 热区）；维基仅占位图的 `舰队航母`/`围攻巡洋舰`/`粉碎者` 跳过解剖图                                        |
| **媒体插图**   | **87 立绘** + **128 敌人武器图** + **111 武器渲染图** + **30 配件图标** | 敌人立绘与武器图 `<= 320px q72`；主/副武器渲染图 `<= 640×360 q75`（投掷 `<= 360×360 q75`），配件图标 `<= 128×128 q72`（全透明 WebP）                                                                           |
| **对位样本**   | `6` 实测（`evidence.json`）+ `8` 推荐                                   | 覆盖强袭虫、巨兽级强袭虫、巨型碾压者、食腐虫；对位引擎原生支持多弹丸（`pelletCount`）与破片（`isShrapnel`）分离推算                                                                                            |
| **离线包体积** | **20.71 MiB**（0 未引用冗余文件）                                       | `anatomy_assets/` `13.21 MiB`、`details/` `2.83 MiB`、`portraits/` `1.33 MiB`、`anatomy/` `1.20 MiB`、`weapons/` `0.84 MiB`、`enemy_weapons/` `0.73 MiB`、根 JSON `0.51 MiB`、`weapon_attachments/` `0.06 MiB` |
| **单元测试**   | `build-logic` **27 用例**；双端各 **143 用例**                          | `build-logic` 4 套件 + `composeApp` 21 套件（Desktop 与 Android Host 全部通过）                                                                                                                                |

> **后续按需演进**：独立资料包在线热更新（按 `schemaVersion` +
> 哈希原子切换与回退）与武器/战备词条进一步扩充按需启动；收藏与训练器战备勾选已在 `SharedKVManager`
> 与资料包解耦。

---

## 2. 整体架构与模块分布

```mermaid
flowchart LR
    Src["wiki-content/ (JSON + WebP)"] --> BL["build-logic (WikiValidator + WikiGenerator)"]
    BL --> GenKt["GeneratedStratagemCatalog & WikiIconRegistry"]
    BL --> Pack["composeResources/files/wiki/ (schemaVersion=4, 20.71 MiB)"]
    GenKt --> Trainer["StratagemStore / 训练器"]
    Pack --> DS["ComposeResourceWikiDataSource"]
    DS --> Repo["WikiRepositoryImpl (Single-flight 缓存)"]
    Repo --> Search["WikiSearchEngine"]
    Repo --> Matchup["WikiMatchupEngine"]
    Repo --> Assist["WikiAssistantEngine + Parser + Verifier"]
    Search --> WikiVM["WikiViewModel → WikiPage"]
    Matchup --> WikiVM
    Assist --> Session["WikiAssistantSessionManager (Koin 单例)"]
    Reg["LocalModelRegistry"] --> ModelMgr["LocalModelManager (设置页下载/挂载)"]
    DL["KtorModelDownloader (ModelScope / HF-Mirror)"] --> ModelMgr
    ModelMgr --> LLM["LlamatikLLMClient"]
    ModelMgr --> Session
    LLM --> Session
    Session --> WikiSearchAI["WikiPage 搜索框 AI 概览"]
    Session --> ChatUI["WikiAssistantPage (多轮问答)"]
```

| 层级               | 路径                                                                         | 职责                                                                                                                                                                                                                                                                                       |
|--------------------|------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **构建插件**       | `build-logic/src/main/kotlin/.../buildlogic/`（7 文件）                      | `WikiGeneratePlugin`、`WikiGenerateTask`、`WikiValidator`、`WikiAnatomyValidation`、`WikiGenerator`、`WikiBuildModels`、`WikiTextNormalizerBuild`                                                                                                                                          |
| **内容源**         | `wiki-content/`                                                              | `sources.json`、`rules/`（含 `weapon_attachments.json`）、`stratagems/`（7 文件）、`weapons/`（13 文件，111 把）、`enemies/{terminid,automaton,illuminate}/`（12 文件，89 个）、`anatomy/`（86 JSON）、`assets/{anatomy,portraits,enemy_weapons,weapons,weapon_attachments}/`、`matchups/` |
| **离线数据层**     | `composeApp/.../data/wiki/`（20 文件）                                       | `model/`、`datasource/`、`repository/`（`SUPPORTED_SCHEMA_VERSION = 4`）、`search/`、`anatomy/AnatomyGeometry.kt`、`matchup/WikiMatchupEngine.kt`、`assistant/`（5 文件）                                                                                                                  |
| **Wiki UI 与状态** | `composeApp/.../ui/wiki/`（12 文件）、`viewmodel/WikiViewModel.kt`           | `WikiPage`、`WikiHomePane`、`WikiListPane`、`WikiDetailPane`、`WikiComponents`（含 `WikiBitmapCache`）、`WeaponEncyclopediaSection`、`WeaponDataMatchupSection`、`EnemyEncyclopediaSection`、`EnemyAnatomySection`、`EnemyMatchupSection`、`WikiAssistantComponents`、`WikiAssistantPage`  |
| **本地 AI 与更新** | `ai/`（5 文件）、`data/AppUpdateRepositoryImpl.kt`、`ui/SettingsFragment.kt` | 模型注册表、双源断点续传下载、私有目录模型管理、JSON 流式防复读、跨页共享会话；安装包 CNB 主 / GitHub 备双源更新                                                                                                                                                                           |
| **平台桥接**       | `bridge/{BackHandler,Fullscreen,ModelStorage}.kt`、`util/StratagemStore.kt`  | 返回键、按路由全屏、应用私有目录/SHA-256/计费网络桥接、训练器同步兼容门面                                                                                                                                                                                                                  |

---

## 3. 数据契约与构建管线（`schemaVersion = 4`）

### 3.1 构建期产物与强校验

- **`WikiGenerateTask`** 声明为 `@CacheableTask`（任务内不访问 `Project`，兼容 Gradle Configuration
  Cache），自动挂载于 `compileKotlin*`、`ksp*` 与 Compose 资源任务之前，产出：
    1. `GeneratedStratagemCatalog.kt`（供 `StratagemStore.getAllStratagems()` 同步读取；
       `SharedKVManager` 读取旧存档时自动把历史重复项 `sw_6` 归一化为 `sw_1`）；
    2. `WikiIconRegistry.kt`（直连 `MR.images.*`）；
    3. `composeResources/files/wiki/`（已加入 `.gitignore`，不覆盖默认 `composeResources` 源集）：
       `manifest.json`、`index.json`、`details/{stratagem,weapon,enemy}.json`、`rules.json`、
       `enemy_defaults.json`、`weapon_attachments.json`、`anatomy/*.json`、`anatomy_assets/*.webp`、
       `media_assets/{portraits,enemy_weapons,weapons,weapon_attachments}/*.webp`、`matchups/*.json`。
- **`WikiValidator`** 使用 `ignoreUnknownKeys = false` 严格校验：目录/文件名与枚举一致、
  `moko-resources/images/*.svg` 图标存在、引用目标与来源存在（`wiki_gg` 必填 `url` 与 `license`
  ）、关系与继承无环、`training.order` 连续 `1..N`、`WikiFact` 四态互斥。

### 3.2 核心数据建模约定

- **四态数值 `WikiFact<T>`**：`known`（必带非负 `value`）、`unknown`（待核验，严禁填 `0`）、
  `not_applicable`、`unlimited`（仅限 `stratagem.uses` 与 `weapon.magazineCapacity`）。
- **武器全量百科与独立配件库（`schemaVersion = 4`）**：
    - `weapons/<slot>/<weaponClass>.json`（13 文件、111 把非支援武器；主武器新增 `sniper_rifle`
      狙击步枪子类），复用顶层 `portraitAssetKey`（映射 `assets/weapons/`）、`quote`、`overviewZh`、
      `changeHistory`；
    - `weapon` 扩展 `weaponTraits`、`procurement`（战争债券/页码/价格）、`functionalityParagraphs`、
      `tacticalTips`（`relatedEntryIds` 跨表校验）、`knownIssues`、`attachments[]`（按
      `attachmentId + variantId` 引用全局配件库）；
    - `configurations[]` 扩展装填方式/换弹耗时（空仓/战术/单发）、备弹与补给回弹、人机/晃动/后坐力剖面/散布/声音档位/瞄具倍距、散热器（
      `heatProfile`）、蓄力（`chargeProfile`）、投掷引信与近战耐力；下挂武器拆分为 `base` + `underbarrel`
      多配置；
    - `components[]` 扩展 `deliveryType`、`element`、`pelletCount`（多弹丸）、`isShrapnel`（破片标记）、
      `armorPenetrationAngles`（4 角度 `0..10`）、摧毁/踉跄/击退三力、弹道参数（`projectileMetrics`
      ）、三环爆炸（`inner/outer/shockwave`）、光束/电弧/喷射参数与施加状态列表；
    - `rules/weapon_attachments.json` 独立维护 4 槽位 34 种配件与分武器多变体修正值，构建期强校验所有武器挂载引用合法性。
- **支援武器**：当前仍保留在 `stratagems/support_weapon.json`，通过可选 `weaponProfile` 挂载多配置与多分量伤害（
  `direct`/`explosive`/`fire`/`status`），后续战备板块改造时可直接复用上述武器模型；
  `AttackRef(entryId, configId, attackId)` 统一索引普通武器与支援武器。
- **敌人完整百科与变体策略**：
    - 顶层支持 `portraitAssetKey`、`quote`、`overviewZh`、`changeHistory`（`change`/`fix`/`buff`/`nerf`/
      `added`）；`enemy` 含血池 `pools[]`（含非零 `bleedRatePerSecond` 流血速率或无速率附加体质血池）、部位
      `parts[]`（含 `durability`、`toMainRatio`、`damageCapToMain`、`explosionResistance`、
      `protectedByPartIds`、`onBreak[]`）、`subFactionZh`、`minDifficulty`（`1..10`）、`staggerThreshold`、
      `spawning`、`behavior`、`elementalProfile`、`statusEffectProfile`、`attacks`（含 `imageAssetKey`、
      `armorPenetrationAngles` 空或 `3..4` 档 `0..10`、`shockwaveRadiusMeters`、`damageSummaryZh`、
      `inflictedStatusEffects` 及 10 类 `damageType`）、`tacticalTips`（`relatedEntryIds` 校验站内存在）。
    - 变体通过单向 `relations: [{type: "variant_of", targetId}]` 驱动双向关联与变体画廊；批量录入优先采用
      **自包含显式字段**避免误继承；既有 `extends` 继承条目由 `expandEnemyDetails` 递归展平，其中
      `portraitAssetKey`/`quote`/`overviewZh`/`changeHistory` **绝不继承**，子项未核验的
      `minDifficulty`/`staggerThreshold` 须显式写 `{"status": "unknown"}`。
    - 多形态/多部位表敌人完整收纳进同一条目（如无票者按 `轻型-`/`中型-`/`重型-` 建 15 部位 + 6
      视角；侦察纵步者含纵步者+驾驶员 12 部位；3 款坦克建 `hull_main` 4000 与 `turret_main` 2100
      双主体血池；移动工厂/猎杀器/御门者/利维坦合并完好与破甲部位表）。
- **元素与异常状态基线（`rules/enemy_defaults.json`）**：提供 9 项默认元素倍率、两条状态基线（
  `standard_small` 17 行与 `explicit_only` 空基线，精确还原 `Module:EnemyStatus/data.json`
  每条目实际接收槽而不臆造行）与 6 条部位附注；未声明 `profile` 时运行时返回空列表。

### 3.3 媒体 WebP 规格与解剖图底图+蒙版架构

- **硬校验边界（`WikiAnatomyValidation`）**：解析 RIFF/WEBP 头（`VP8 `/`VP8L`/`VP8X`）， **严禁 `.svg`**：
    - `assets/anatomy/`：硬上限 `<= 1200×900`、`<= 350 KB/张`；实际采用 **`900×600 q68`
      同视角共享底图 + `900×600` 无损 `VP8L` 透明高亮蒙版（`partOverlayAssets`，均值 `< 1 KB`）**
      ，剥甲露肉/不同机位自动保留独立整图，整包解剖图体积压缩超 84%。
    - `assets/portraits/` 与 `assets/enemy_weapons/`：硬上限 `<= 640×640`、`<= 150 KB/张`，实际统一
      `<= 320×320 q72`（立绘保留透明通道）。
  - `assets/weapons/`：硬上限 `<= 640×640`、`<= 150 KB/张`，实际主/副武器 `<= 640×360 q75`、投掷物
    `<= 360×360 q75` 透明 WebP；`assets/weapon_attachments/` 硬上限 `<= 256×256`、`<= 60 KB/张`，实际
    `<= 128×128 q72` 透明 WebP。
- **视角一致性**：同一 `(enemyId, viewId)` 下 `defaultAssetKey`、`partAssets`、`partOverlayAssets`
  的宽高比须与声明 `width/height` 一致（误差 `<= 1e-3`），`partOverlayAssets` 的键须为 `partAssets`
  子集；可选 `hitMap`（常用 `150×100`）校验 `intactRle`/`brokenRle` 游程总和与调色板范围。

---

## 4. 离线检索、图鉴交互与对位引擎

### 4.1 检索与并发仓库

- **规范化与方向反查**：`WikiTextNormalizer` 归一化大小写/全半角/标点并生成紧凑串；
  `WikiDirectionParser` 支持 `↑↓←→`/`上下左右`/`WASD` 混合输入，要求 **全方向字符且长度 ≥ 3** 防普通词误判。
- **5 档排序（`WikiSearchEngine`）**：正式名/型号精确（100）> 方向精确（90）> 别名精确（80）> 前缀加权（60）>
  子串/方向子序列（40）。
- **Single-flight 缓存（`WikiRepositoryImpl`）**：先校验 `manifest.json` 的 `schemaVersion == 4`
  ；索引、分片、规则、`enemy_defaults`、`weapon_attachments`、解剖、对位与 WebP 字节均以 `Mutex + Deferred`
  合并并发 IO， **失败不缓存**支持重试；`readPortraitImageBytes` 优先查 `portraitAssetPaths`、未命中回退
  `weaponAssetPaths`，使全站列表与关联卡片透明展示武器渲染图。

### 4.2 双端 UI、2-Tab 敌人页与叠加解剖器

- **响应式布局**：`WikiPage` 显式按 `maxWidth >= 840.dp` 切单栏/双栏；深色背景卡片统一使用
  `WikiCardBg`/`WikiPanelBg` 加 `1.dp` 描边；`bridge/BackHandler`（Android 返回键 / Desktop `Esc`
  ）统一驱动详情栈、搜索与退出。
- **立绘全链路透传**：`WikiBitmapCache`（上限 64）与 `WikiWebpImage`
  负责后台解码缓存；敌人列表卡片、详情顶部“身份证”卡、变体画廊及全部关联卡片（`RelatedItemCard`）均优先渲染
  `portraitAssetKey` 并平滑回退阵营 `iconKey`。
- **2-Tab 武器详情页（`WeaponDetailTab`）与多维筛选**：列表端支持 `槽位 -> 子类（含狙击步枪）`、
  `WeaponApFilter`（`AP0-1 / AP2+ / AP3+ / AP4+ / AP5+`）与常用特质（含 `可改装`）筛选；详情顶部固定
  `WeaponProfileHeaderCard`（宽幅透明武器渲染图 + 4 格核心速览），下方切换 `百科与配件`
  （引语、简介、获取方式、运作机制、分槽位配件改装卡、战术信息、同系变体画廊、默认折叠历史）与 `数据与对位`
  （配置/攻击模式切换、操控/装填/备弹网格、散热/蓄力/引信/耐力专属卡、伤害分量与 4 角穿甲/弹道/爆炸三环剖面、以及支持从
  89 个敌人中任选目标部位实时推算的 **武器反向对位模拟器**）。
- **2-Tab 敌人详情页（`EnemyDetailTab`）**：顶部固定 `EnemyProfileHeaderCard`，下方切换 `百科档案`
  （默认，含引用、简介、生成、行为、部位速览、3×3 元素倍率、默认折叠异常状态表、武器配置、带跳转胶囊的战术信息、变体画廊、默认折叠历史）与
  `解剖与对位`（带 `partId` 深链自动切入；无解剖图敌人降级为提示横幅 + 部位列表交互）。
  `DetailStackEntry` 完整保留 Tab、视角、部位、破甲预览、推荐目的与选中武器。
- **零闪烁叠加解剖器（`EnemyAnatomyViewer`）**：共用单敌人 `bitmapCache` 分别解码底图
  `resolveAssetKey(partId)` 与可选蒙版 `resolveOverlayAssetKey(partId)`
  并同尺寸叠加绘制，同视角切部位无需重解码大图；透明点击层经
  `AnatomyGeometry` 做 `ContentScale.Fit` 逆变换查 `hitMap` RLE 切换部位。

### 4.3 对位推算与实测仲裁（`WikiMatchupEngine`）

- `INTACT` 状态下受 `protectedByPartIds` 保护的部位直接判 `BLOCKED`。
- 遍历 `components[]`，按 `rules/damage_rules.json` 判定穿甲系数（`AP > AV` → `1.0`、`AP == AV` →
  `0.65`、`AP < AV` → `0.0`），单发部位伤：
  $$\text{PartDamage} = \bigl ((1 - d) \cdot D_{\text{normal}} + d \cdot D_{\text{durable}}\bigr) \cdot m_{\text{armor}} \cdot m_{\text{explosive}}$$
  其中仅 `EXPLOSIVE` 乘 $m_{\text{explosive}} = 1 - \text{explosionResistance}$；非破片多弹丸分量（
  `pelletCount > 1 && !isShrapnel`）按全弹丸命中乘以 `pelletCount` 并在 `assumptions` 注明，破片分量（
  `isShrapnel = true`）仅单独输出单枚穿透/伤害供展示而不计入保底直击总伤；关键数值非 `KNOWN`
  时严禁强行估算发数。
- 支持 `damageCapToMain = true` 单发主伤封顶（截断至 `pool.maxHealth * toMainRatio`）与 `BLEED_OUT`
  流血致死时长推算（`ceil(bleedHealth / bleedRatePerSecond)`），均记入 `assumptions`。
- 仅采信同补丁、同条件 `MatchEvidence`；若与规则推算方向矛盾则标 `NEEDS_REVIEW` 并从推荐剔除；
  `recommendForPart` 严格按 `(partState, goal)` 输出编辑推荐与扫描全库得出的其他可用方案。

---

## 5. 本地 AI 问答、模型下载与安装包备源

### 5.1 离线优先问答链路（`data/wiki/assistant/` + `ai/`）

- **确定性解析与 7 类意图**：`WikiQuestionParser` 基于 `WikiIndexPack`
  词典做最长非重叠扫描抽取多实体、部位与状态，按“问句 → 详情页上下文 → 会话近史”消解目标；支持
  `DIRECTIONS`/`ATTRIBUTE`/`COMPARE`/`MATCHUP`/`RECOMMEND`/`CATALOG_LIST`/`EXPLAIN`
  。多变种歧义默认弹消歧胶囊（带明确对比词时直入 `COMPARE`）；对比严禁把 `unknown` 当 `0` 做减法。
- **短编号证据与 4K 预算**：`WikiAssistantEngine` 产出 5 类权威卡片及 Top 3–5 条 `[E1..En]` 证据（
  `injectOnDemandEnemyEvidences` 与 `injectOnDemandWeaponEvidences` 按关键词按需注入敌人与武器获取/换弹/人机/配件/历史字段，严守
  `MAX_EVIDENCE_COUNT = 5`、
  `MAX_EVIDENCE_CHARS = 1400`）；上下文裁剪为最近 2–3 轮摘要，为输出预留 1024 tokens。
- **JSON 防复读与五级验真**：`LlamatikLLMClient` 对 `MiniCPM5-2B` 闭合空思考块后走 GBNF
  `generateJsonStream` 并做句尾复读截断；`WikiReplyVerifier` 执行五级验真（`VERIFIED`/
  `PARTIAL_DEGRADED`/`DEGRADED_TO_CARDS`/`NOT_FOUND_VERIFIED`/`FALLBACK_ON_ERROR`
  ），权威数值与战备方向一律直绑卡片渲染。
- **搜索框概览与多轮问答闭环**：在 `WikiPage` 搜索框确认后，按模型状态静默/提示挂载/在列表上方插入
  `WikiSearchAiOverviewCard`（生成中隐藏未核验正文）；点击“继续查询”进入 `WikiAssistantPage`，与搜索页共享
  Koin 单例 `WikiAssistantSessionManager` 及 `LocalModelManager`。

### 5.2 模型管理与安装包双源更新

- **模型管理（`LocalModelRegistry` + `KtorModelDownloader` + `LocalModelManager`）**：随发版声明
  `ACTIVE_MODEL`（`MiniCPM5-2B-Q4_K_M.gguf`，精确字节与 SHA-256 校验）与 `LEGACY_MODELS`
  跨版本迁移；落盘至应用私有目录（Android `getExternalFilesDir("models")`，Desktop
  `%LOCALAPPDATA%/Helldiver_Trainer/models`）；独立无日志 `ModelDownloadHttpClient` 走 `ModelScope`
  （主）/`HF-Mirror`（备）流式 `.part` 断点续传与 64 KB 流式 SHA-256 校验后原子重命名，在
  `SettingsFragment` 统一管理。
- **安装包国内备源**：`AppUpdateRepositoryImpl` 优先访问 CNB 公开接口
  `https://cnb.cool/{repo}/-/releases/latest`（`Accept: application/json`，免 Token），失败回退 GitHub
  Releases API，按平台匹配 `.apk` / `-win-portable.zip`；`.github/workflows/syncReleaseToCnb.yml` 自动同步
  Release 并永久上传附件（`ttl=0`）。

---

## 6. 验证基线与高风险约束

### 6.1 推荐验证命令（不自动实机安装）

```powershell
.\gradlew.bat :composeApp:generateWikiAssets --rerun-tasks --console=plain
.\gradlew.bat :build-logic:test :composeApp:desktopTest :composeApp:testAndroidHostTest :desktopApp:jar :androidApp:processDebugMainManifest --console=plain
```

- `build-logic`： **4 suites / 27 tests**（`WikiValidatorAndGeneratorTest`、
  `WikiPhase2ValidatorAndGeneratorTest`、`WikiPhase3EnemyValidatorAndGeneratorTest`、
  `WikiPhase4WeaponValidatorAndGeneratorTest`）
- `composeApp`： **21 suites / 143 tests**（Desktop 与 Android Host 双端一致）

### 6.2 高风险避坑速查

| 风险点                                     | 强制规避措施                                                                                                                                                                       |
|--------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 覆盖 Compose Resources / 破坏 Config Cache | 严禁 `compose.resources.customDirectory`；`WikiGenerateTask` 保持 `@CacheableTask` 且不访问 `Project`                                                                              |
| Desktop 750dp 误判双栏 / 深色卡片扁平      | 显式按 `maxWidth >= 840.dp` 切双栏；卡片显式设 `0xFF2B2B2B`/`0xFF323232` 底色与描边                                                                                                |
| 图片格式与包体失控                         | 严禁 `.svg` 图片资产；解剖用 `900×600` 底图 + `partOverlayAssets` 无损蒙版（硬限 `1200×900` / `350 KB`），立绘与武器用 `<= 320px q72`（硬限 `640×640` / `150 KB`）                 |
| `unknown` 误算 / `extends` 静默继承        | 禁止将 `unknown` 当 `0`；`extends` 变体缺失的 `minDifficulty`/`staggerThreshold` 须显式写 `unknown`；无流血速率的体质血池（`[-0/s]`）须省略 `bleedRatePerSecond`（校验要求 `> 0`） |
| 关联卡片漏立绘 / 导航误卸载模型            | 所有 `RelatedItemCard` 透传 `onLoadPortraitBytes`；问答跳转仅用 `launchSingleTop = true`，模型由单例 `LocalModelManager` 持有                                                      |
| 大文件下载 OOM / 错页落盘                  | 下载器须用无 `Logging` 插件的 `ModelDownloadHttpClient` 流式写 `.part`，拒绝 HTML/JSON 错页并做 SHA-256 校验后原子落盘                                                             |
| CNB 接口鉴权错误                           | 客户端免密请求走 `https://cnb.cool/{repo}/-/releases/latest`，CI 预签名 `PUT` 不带 `Authorization` 且 `ttl=0`                                                                      |

---

## 7. 参考资料

- [Helldivers Wiki 中文站](https://helldivers.wiki.gg/zh/) | [英文主站](https://helldivers.wiki.gg/) | [伤害机制](https://helldivers.wiki.gg/zh/wiki/%E4%BC%A4%E5%AE%B3%E6%9C%BA%E5%88%B6) | [状态效果](https://helldivers.wiki.gg/zh/wiki/%E7%8A%B6%E6%80%81%E6%95%88%E6%9E%9C)
- 中文维基结构数据源：Cargo `Enemies`/`Weapons`/`Attachments`/`EquipmentTraits` 表、
  `Module:EnemyStatus/data.json`、`Module:Decodedata-Attacks/weapons data.json`（`01.008.001`）、
  `Module:Weapon Attach`、`Template:Infobox Weapon`/`Enemy`/`Anatomy Table`
