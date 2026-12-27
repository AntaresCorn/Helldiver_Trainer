# Helldiver Trainer 游戏资料库（Wiki）设计与实施总结

本文档汇总并精简了原总设计及一至三期分期方案，面向 Android 与 Desktop（JVM）双端，记录《Helldivers 2》离线游戏资料库的**架构设计、一至三期实际落地成果与四期按需规划**。日常人工增改条目的操作步骤见 [wiki-update-guide.md](./wiki-update-guide.md)。

---

## 1. 目标、技术栈与分期进展

### 1.1 核心原则

- **一次录入，多处复用**：战备、武器、敌人、解剖图与对位数据统一在版本库 `wiki-content/` 下以 JSON 维护；构建期由 `build-logic` 校验并同时产出**训练器静态清单**与 **Wiki 离线数据包**；基础检索、交互图鉴与本地 AI 问答全部复用同一套 `WikiRepository` 接口。
- **平台隔离**：所有业务逻辑、数据模型、检索引擎、对位推算与问答编排均位于 `:composeApp` 的 `commonMain`，平台能力（系统返回、本地模型存储等）通过 `bridge/` 的 `expect`/`actual` 隔离。

### 1.2 当前技术栈基线（`gradle/libs.versions.toml`）

- 应用版本：`1.8.0`（`versionCode = 11`）
- 核心框架：Kotlin `2.5.0`、AGP `9.5.3`（`androidKotlinMultiplatformLibrary`）、Compose Multiplatform `1.13.0`、Navigation Compose `2.10.0`、Koin `4.2.2`
- 数据与资源：`kotlinx-serialization` `1.13.0`、`kotlinx-coroutines` `1.11.0`、`moko-resources` `0.27.1`
- 本地 AI：Koog `1.5.0`、Llamatik `2.7.0`（默认推荐模型由随 App 发版绑定的 `LocalModelRegistry` 声明，当前为 `MiniCPM5-2B-Q4_K_M.gguf`，存放于应用私有目录并实现 Android 零外部存储权限，通过 `ModelScope` 主源 / `HF-Mirror` 备源流式断点续传下载与 SHA-256 校验管理）

### 1.3 分期路线图与落地状态

| 阶段 | 状态 | 核心交付 | 明确边界（当期不做） | 当前落地基线 |
| --- | --- | --- | --- | --- |
| **第一期：离线基础 Wiki** | ✅ 已落地 | 战备库迁入单一 JSON 源并兼容老存档；补齐武器/敌人首批样本；离线检索、分类筛选、详情页与双端返回栈 | 敌人交互图鉴、伤害推算/推荐、本地 AI、热更新 | `114` 条可训练战备 + `4` 武器 + `4` 敌人（共 `122` 条）；`StratagemStore` 保持同步门面 |
| **第二期：敌人图鉴与对位分析** | ✅ 已落地 | 每部位独立 WebP + RLE 点击映射、多视角与破甲前后预览；多分量伤害/穿甲推算、实测冲突仲裁、按目的分组推荐 | 在线热更新、本地 AI 问答、改动训练器同步清单签名 | `schemaVersion = 2`（`packVersion = 2.0.0`）；`4` 敌人 / `9` 视角 / `41` 张 WebP；`2` 补丁规则集、`6` 实测、`8` 推荐 |
| **第三期：本地 Agent 问答与模型管理** | ✅ 已落地 | 问答能力迁入资料库搜索框（回车/确认在结果上方插入 AI 概览 + 点击“继续查询”无缝进入独立多轮问答页 `WikiAssistantPage`）；模型下载/挂载/切换收拢至设置页（`LocalModelRegistry` + `ModelDownloader` + `LocalModelManager`，应用私有目录零外部存储权限，`ModelScope` 主/`HF-Mirror` 备断点续传）；确定性多实体抽取、消歧、7 类意图直出权威卡片；短编号证据注入、客户端验真与分级降级 | 未下载模型时搜索栏静默不弹窗；不依赖小模型多轮 Tool Calling；不改 `schemaVersion = 2`；不自建配置服务器（随 App 发版切换模型） | `data/wiki/assistant/` 5 个核心模块 + `ai/` 5 个核心模块 + `5` 种权威卡片；`MiniCPM5-2B` JSON 流式防复读与双源断点续传下载 |
| **敌人百科档案升级（三期深化）** | ✅ 已落地 | 补齐透明 3D 立绘与武器插图 WebP 通道、通用元素/状态基线 + 差异覆写、完整百科字段与 `extends` 全字段展平边界、对位主伤封顶/流血推算、AI 按需注入新字段证据，以及「身份证档案卡 + 2-Tab」详情页 | 仅先完成食腐虫家族变体样本扩充，其余重/巨型敌人待后续按同规范逐批录入 | `schemaVersion = 3`（`packVersion = 3.0.0`）；新增 `孢裂食腐虫`、`毒瘴食腐虫` 变体（6 敌人、共 `124` 条）；`3` 立绘 + `2` 武器 WebP；`9` 元素 + `17` 状态基线 + `6` 部位附注 |
| **第四期：独立数据包更新** | ⏳ 按需规划 | 资料包与高清图鉴按需下载、版本兼容与哈希校验、原子切换与损坏回退 | 仅在包体增长或高频脱离发版更新时启动 | 收藏与训练勾选已在 `SharedKVManager` 解耦，仓库已具 `schemaVersion` 门禁 |

---

## 2. 整体架构与模块清单

```mermaid
flowchart LR
    Src["wiki-content/ (JSON + WebP)"] --> BL["build-logic (WikiValidator + WikiGenerator)"]
    BL --> GenKt["GeneratedStratagemCatalog & WikiIconRegistry"]
    BL --> Pack["composeResources/files/wiki/ (schemaVersion=3)"]
    GenKt --> Trainer["StratagemStore / 训练器"]
    Pack --> DS["ComposeResourceWikiDataSource"]
    DS --> Repo["WikiRepositoryImpl (Single-flight 缓存)"]
    Repo --> Search["WikiSearchEngine"]
    Repo --> Matchup["WikiMatchupEngine"]
    Repo --> Assist["WikiAssistantEngine + Parser + Verifier"]
    Search --> WikiVM["WikiViewModel → WikiPage"]
    Matchup --> WikiVM
    Assist --> Session["WikiAssistantSessionManager (Koin 单例)"]
    Reg["LocalModelRegistry (发版模型规格)"] --> ModelMgr["LocalModelManager (设置页下载/切换/挂载)"]
    DL["KtorModelDownloader (ModelScope / HF-Mirror)"] --> ModelMgr
    ModelMgr --> LLM["LlamatikLLMClient (按 PromptProfile 动态加载)"]
    ModelMgr --> Session
    LLM --> Session
    Session --> WikiSearchAI["WikiPage 搜索框 AI 概览"]
    Session --> ChatUI["WikiAssistantPage (继续多轮问答)"]
```

### 核心落地模块清单

| 模块层级 | 实际路径 | 职责摘要 |
| --- | --- | --- |
| **构建插件** | `build-logic/src/main/kotlin/.../buildlogic/`（7 文件） | `WikiGeneratePlugin`、`WikiGenerateTask`、`WikiValidator`、`WikiAnatomyValidation`、`WikiGenerator`、`WikiBuildModels`、`WikiTextNormalizerBuild` |
| **内容源** | `wiki-content/` | `sources.json`（14）、`stratagems/`（7 类 114 条）、`weapons/`（3 文件 4 条）、`enemies/`（3 文件 6 条）、`anatomy/`（4 JSON / 9 视角）、`assets/anatomy/`（41 WebP）、`assets/portraits/`（3 WebP）、`assets/enemy_weapons/`（2 WebP）、`rules/damage_rules.json`（2 补丁）、`rules/enemy_defaults.json`（9 元素 + 17 状态 + 6 附注）、`matchups/`（6 实测 + 8 推荐） |
| **离线数据层** | `composeApp/.../data/wiki/`（20 文件） | `model/`（6 文件）、`datasource/`（2）、`repository/`（2，含 `schemaVersion = 3` 与 `enemy_defaults`/媒体读取）、`search/`（3）、`anatomy/AnatomyGeometry.kt`、`matchup/WikiMatchupEngine.kt`、`assistant/`（5，含独立纯 Kotlin `WikiOutputParser`） |
| **Wiki UI 与状态** | `composeApp/.../ui/wiki/`（10 文件）、`viewmodel/WikiViewModel.kt` | `WikiPage`、`WikiHomePane`、`WikiListPane`、`WikiDetailPane`、`WikiComponents`（含 `WikiWebpImage` 内存解码缓存）、`EnemyEncyclopediaSection`、`EnemyAnatomySection`、`EnemyMatchupSection`、`WikiAssistantComponents`、`WikiAssistantPage` |
| **本地 AI 与会话编排** | `ai/LlamatikLLMClient.kt`、`ai/LocalModelRegistry.kt`、`ai/ModelDownloader.kt`、`ai/LocalModelManager.kt`、`ai/WikiAssistantSessionManager.kt`、`ui/SettingsFragment.kt` | 本地模型注册表、流式断点续传与 SHA-256 校验下载、应用私有目录模型管理与 `isModelDownloaded()` 门禁、JSON 流式防复读、跨页共享会话与 40ms 流式节流 |
| **平台与宿主集成** | `bridge/BackHandler.kt`、`bridge/Fullscreen.kt`、`bridge/ModelStorage.kt`、`MainActivity.kt`、`AndroidManifest.xml`、`NavRoute.kt`、`ui/App.kt`、`ui/MainFragment.kt`、`di/KoinModules.kt`、`util/StratagemStore.kt` | 跨平台返回、按路由全屏控制、应用私有模型存储与 SHA-256/计费网络桥接（Android 零外部存储权限）、Wiki 与问答页路由、Koin 注入、训练器兼容门面 |

---

## 3. 第一期实施总结：离线基础 Wiki 与战备迁移

### 3.1 战备库迁移与老存档兼容

- **数据清理与基线固化**：原 `StratagemStore.kt` 共 115 条战备，其中 `sw_1` 与 `sw_6` 完全重复（均为空爆火箭弹发射器）。迁移后移除 `sw_6`，固化 **114 条**可训练战备（飞鹰 8、轨道 12、支援武器 33、背包 14、载具 9、防守 19、任务 19），`training.order` 严格 `1..114` 连续。
- **合法共用放行**：`ms_13`（上传数据）与 `ms_18`（将绝地喷射舱连接至驱逐舰）共用 `iconKey` 与方向序列 `[LEFT, RIGHT, UP, UP, UP]`，校验器显式允许跨条目复用。
- **零破坏兼容**：
  - `StratagemStore.getAllStratagems()` 维持同步签名，作为薄门面委托给构建期生成的 `GeneratedStratagemCatalog.items`。
  - `SharedKVManager.getSelectedStratagemIDs()` 读取老存档时自动将历史 `sw_6` 归一化映射为 `sw_1` 并去重。
  - `GameViewModel.initStratagems()` 在已选战备集合为空或全部失效时自动回退至全量列表，避免除零崩溃。

### 3.2 内容模型与构建校验

- **统一实体与四态数值**：
  - 所有条目具全局稳定 `entryId`、`kind`（`stratagem`/`weapon`/`enemy`）、中英文名、别名、来源 `sourceId` 与 `verifiedPatch`。
  - 数值统一使用四态 `WikiFact<T>`：`known`（必带 `value` 与单位）、`unknown`（待核验，UI 标“待核验”，严禁填 `0`）、`not_applicable`（不适用）、`unlimited`（无限制）。
  - 关系支持 `calls_in`（`stratagem -> weapon`）与 `variant_of`（同 `kind`），构建期防环并自动展开反向链接；敌人变种通过 `extends` + `partOverrides` / `poolOverrides` 在构建期展平为完全自包含的血池与部位清单。
- **`build-logic` 三类产物与校验**：
  - `WikiGenerateTask` 采用 `@CacheableTask` 与属性声明（任务内不访问 `Project`），完全兼容 Gradle Configuration Cache，并挂载到 `compileKotlin*`、`ksp*` 与 Compose 资源准备任务之前。
  - 产出 `GeneratedStratagemCatalog.kt`、`WikiIconRegistry.kt`（直连 `MR.images.*`）以及受 `.gitignore` 忽略的 `composeResources/files/wiki/`（不覆盖 `composeResources` 默认源集）。
  - 校验器采用严格 JSON 解析（`ignoreUnknownKeys = false`），卡死字段拼写、目录/分类一致性、`moko-resources/images/*.svg` 图标存在性、引用完整性、关系与继承无环、`training.order` 连续性及 `WikiFact` 四态约束。

### 3.3 离线检索、并发仓库与双端 UI

- **规范化与方向反查**：`WikiTextNormalizer` 处理全半角、大小写、引号/点号/连字符并产出紧凑串（支持 `AR23`/`wasp`/`500kg` 等）；`WikiDirectionParser` 支持 `↑↓←→`、`上下左右`、`WASD` 混合输入，且强制**全部为方向字符且长度 ≥ 3**，防止 `wasp`/`sw`/`up` 误判。
- **5 档排序打分（`WikiSearchEngine`）**：正式名/型号精确（100）> 方向精确（90）> 别名精确（80）> 前缀含基础型号加权（60，确保 `AR-23` 排在 `AR-23P` 前）> 子串/方向子序列（40）；同分按名称与 `entryId` 稳定排序。
- **Single-flight 并发安全（`WikiRepositoryImpl`）**：`manifest.json` 先行校验 `schemaVersion`；索引与各分片加载均以 `Mutex + Deferred` 合并并发 IO，**失败状态绝不缓存**以支持重试恢复。
- **双端交互与返回链路**：
  - `WikiPage` 以 `BoxWithConstraints` 显式按 `maxWidth >= 840.dp` 切换单栏/左右分栏（避免 Desktop 默认 `750×530` 窗口被 `ScreenAdapter.isTwoPaneCandidate()` 误判为双栏）。
  - 适配 `ColorAndTheme.kt` 的 `Color.DarkGray` 全局背景，卡片/输入框/Chip 显式采用 `0xFF2B2B2B`/`0xFF323232` 底色加 `1.dp` 浅描边，维持层次对比度。
  - `bridge/BackHandler.kt` 封装 Android `BackHandler`，Desktop 由根容器拦截 `Key.Escape`，统一驱动 `WikiViewModel` 分层返回（弹详情栈 → 清查询回首页 → 退出资料库）。

---

## 4. 第二期实施总结：敌人交互图鉴与武器对位分析

### 4.1 关键落地决策

1. **支援武器建模采用方案 A（单条目内置 `weaponProfile`）**：支援武器继续保留在 `wiki-content/stratagems/support_weapon.json`，通过可选 `weaponProfile` 挂载多配置/多分量攻击（已落地 `hd2.stratagem.autocannon` 与 `hd2.stratagem.sw_expendable_anti_tank`），不拆分为独立武器条目；`AttackRef(entryId, configId, attackId)` 统一索引 `weapon` 与带 `weaponProfile` 的 `stratagem`。
2. **敌人图鉴采用“每部位独立 WebP + 可选共享底图叠加无损蒙版 + RLE 像素命中表”**：弃用早期的多边形与 Canvas 高亮方案，落地为每个视角维护 `defaultAssetKey`、`partAssets`（可选 `900×600` 共享视角底图或剥甲/独立角度整图，单张 `<= 1200×900`、`<= 350 KB`，严禁 `.svg`）、可选 `partOverlayAssets`（同视角部位的 `VP8L` 无损透明高亮蒙版，在共享底图之上叠加渲染以兼顾包体与零闪烁切换）与紧凑的 `AnatomyHitMap(width, height, partPalette, intactRle, brokenRle)`；点击透明交互层经 `AnatomyGeometry` 做 `ContentScale.Fit` 留白与缩放/平移逆变换后 O(1) 查表切换对应部位与蒙版，无 Canvas 绘制偏移风险，点击空白保留当前选中态。

### 4.2 数据契约升级（`schemaVersion = 2`）

- **离线包拓扑**：`manifest.json` 升级至 `schemaVersion = 2`（`packVersion = 2.0.0`），新增 `rulesPath`、`anatomyPaths`、`anatomyAssetPaths`、`evidencePath`、`recommendationsPath`；`index.json` 保持轻量，解剖数据、WebP、规则与对位表均按需懒加载并复用 Single-flight 缓存。
- **敌人血池与破甲模型**：`enemies/` 扩展 `mainPoolId`、`pools[]`（血量、流血）、部位 `healthPoolRef`、`durability`、`toMainRatio`、`damageCapToMain`、`explosionResistance`、`protectedByPartIds` 及 `onBreak[]`（`expose_part` / `disable_ability` / `bleed_out` / `fatal`）。`WikiAnatomyValidation` 校验 WebP 魔数头（`VP8`/`VP8L`/`VP8X`）、尺寸体积与 RLE 游程总像素数；`WikiValidator` 校验保护链与 `onBreak` 无环及 `wiki_gg` 来源必填 `url` 与 `license`。

### 4.3 对位推算、冲突仲裁与状态恢复

- **多分量规则推算（`WikiMatchupEngine.evaluateMatchup`）**：
  - `INTACT` 状态下存在 `protectedByPartIds` 时直接返回 `BLOCKED` 并提示阻挡外甲。
  - 遍历 `components[]`（`DIRECT`/`EXPLOSIVE`/`FIRE`/`STATUS`，兼容单层旧字段），按 `rules/damage_rules.json`（已内置 `01.001.200` 与 `01.000.400`）判定穿甲阶梯（`AP > AV` → `1.0`、`AP == AV` → `0.65`、`AP < AV` → `0.0`），并计算单发部位伤害：
    $$\text{PartDamage} = \bigl((1 - d) \cdot D_{\text{normal}} + d \cdot D_{\text{durable}}\bigr) \cdot m_{\text{armor}} \cdot m_{\text{explosive}}$$
    其中 $d$ 为部位耐久度，仅 `EXPLOSIVE` 分量乘以 $m_{\text{explosive}} = 1 - \text{explosionResistance}$。
  - **缺项保护**：任一有效分量关键数值非 `KNOWN` 时记录缺项，**严禁强行汇总破甲/击杀发数**。
- **实测仲裁与分组推荐（`recommendForPart`）**：
  - 仅采信同补丁、同条件的 `MatchEvidence`；当同补丁实测与规则推算存在方向性矛盾时标记 `ConflictStatus.NEEDS_REVIEW`（并存展示差异，同时从推荐列表自动剔除）；跨补丁记录归入历史参考不参与仲裁。
  - 推荐严格按 `(partState, goal)`（`STRIP_ARMOR`/`KILL`/`DISABLE_ABILITY`/`ATTACK_EXPOSED`）隔离，两段式输出：编辑实证推荐（`curatedRecommendations`）+ 扫描全量武器与支援武器筛选出的其他可用方案（`otherViableWeapons`）。
- **详情现场保留**：`WikiViewModel` 的 `DetailStackEntry` 完整记录 `viewId`、`selectedPartId`、`previewState`、`goal`、`selectedAttackRef` 与 `targetPatch`；切至 `BROKEN` 时按 `onBreak` 自动切换至暴露部位；从推荐卡跳入武器详情再返回时原样恢复图鉴现场。

---

## 5. 第三期实施总结：本地 Agent 问答接入

### 5.1 定位与架构原则

- 采用 **“应用侧确定性检索直出权威卡片 + 2B 本地模型仅基于短证据做轻量解释 + 客户端严格验真降级”** 模式，不依赖小模型多轮 Tool Calling。
- 原联调页 `LlamatikTestPage` / `LlamatikTestViewModel` 已退役并重构拆分为正式功能模块：
  - **模型下载与挂载收拢至设置页（`LocalModelRegistry` + `ModelDownloader` + `LocalModelManager` + `SettingsFragment`）**：模型已迁入应用私有目录（Android 零外部存储权限），通过随 App 发版绑定的 `LocalModelRegistry` 管理推荐模型（默认 `MiniCPM5-2B-Q4_K_M.gguf`，`contextLength = 4096`、`maxOutputTokens = 1024`）及版本迁移清理，并借助 `ModelScope`（主）/`HF-Mirror`（备）流式断点续传下载与 SHA-256 校验在设置页统一完成下载、挂载/卸载、删除与 `isModelDownloaded()` 检测，不改动 `schemaVersion = 2` 数据包。
  - **类 Google Search 交互（`WikiSearchBar` + `WikiListPane` + `WikiSearchAiOverviewCard`）**：输入时下方继续实时弹出离线检索条目；按回车（Android IME Search / Desktop `Enter`）或点击确认按钮后，根据模型状态处理——未下载模型时静默保留检索卡片，已下载未挂载时弹出前往设置页挂载的提示，挂载中则先展示离线权威卡片并在挂载完成后自动续跑，已挂载则在搜索结果列表上方插入暗色系“AI 概览”卡片。
  - **无缝衔接独立问答页（`WikiAssistantSessionManager` + `WikiAssistantPage`）**：点击 AI 概览底部的“继续查询”按钮进入 `NavRoute.RouteList.WikiAssistant`，直接共享同一会话状态流与上下文继续多轮追问，无需重复推理。
  - **精简正式 UI 呈现**：移除原测试页折叠调试区、隐藏流式阶段的未核验中间态（如“待核验”，生成期间统一显示“正在生成回答...”及权威卡片，核验完成后一次性呈现正文）、移除回答下方灰色状态框与“未命中知识库”灰色标签。

### 5.2 确定性解析与 7 类意图路由（`data/wiki/assistant/`）

- **词典最长匹配与多实体抽取（`WikiQuestionParser`）**：不将自然语言整句丢给 `WikiSearchEngine`，而是基于内存 `WikiIndexPack` 构建按长度与权重排序的词典做最长非重叠扫描，并兼顾纯方向反查与单字/短 ASCII 降噪。
- **上下文消解（`WikiQuestionContext`）**：按“问句显式实体 → 详情页带入的 `activeContext` → 会话近期已确认实体”优先级绑定目标，同时识别部位名、“破甲后”（`BROKEN`）与推荐目的词。
- **7 类意图（`WikiQuestionIntent`）与消歧规则**：
  - `DIRECTIONS`（查呼叫指令）、`ATTRIBUTE`（查条目属性，支援武器自动读 `weaponProfile`）、`COMPARE`（同配置对比）、`MATCHUP`（调二期 `evaluateMatchup`）、`RECOMMEND`（调二期 `recommendForPart`）、`CATALOG_LIST`（分类目录枚举）、`EXPLAIN`（综合解释）。
  - 命中多个同名/同族变种（如“解放者”“强袭虫”）时默认直接弹出消歧胶囊而不调用 LLM；若问句含明确对比词，则不弹消歧，直接将同族成员送入 `COMPARE`。
  - **四态对比红线**：仅当双方均 `KNOWN` 且单位一致时计算差值；含 `unknown`/`not_applicable`/`unlimited` 时明示无法计算，严禁按 `0` 做减法，并显式标出双方 `verifiedPatch` 差异。

### 5.3 短编号证据、4K 预算、JSON 加固与验真降级

- **短编号证据协议与预算**：`WikiAssistantEngine` 产出 5 类权威卡片（`StratagemDirectionCard`、`EntryAttributeCard`、`ComparisonCard`、`MatchupRecommendationCard`、`CandidateEntryCard`）及 Top 3–5 条短编号证据 `[E1..En]`（`unknown` 显式注明“待核验（严禁猜测）”）。对话历史由 `WikiReplyVerifier` 裁剪为最近 2–3 轮极简摘要（严禁回传旧证据与 `<think>`），保证在 4096 上下文内为输出预留 1024 tokens。
- **`WIKI_JSON_SCHEMA` 与 `LlamatikLLMClient` 加固**：
  - Schema 要求输出 `answer`、`evidenceRefs`（短编号数组，不让 2B 模型手写长 `entryId`）、`found` 及可选 `keywords`，并支持流式增量解析避免原始 JSON 闪烁。
  - 针对 `MiniCPM5-2B` 默认开启 Thinking 而 GBNF JSON Schema 要求首 token 为 `{` 的特性，`LlamatikLLMClient` 先通过 `LlamaBridge.applyChatTemplate`（或 `renderChatMlPrompt`）渲染多轮对话并用 `normalizeNoThinkJsonPrompt` 闭合空思考块，再调用 `LlamaBridge.generateJsonStream`；同时以独立 `jsonRepetitionStopped` 标志实现句尾复读截断与流安全闭合。
- **客户端五级验真（`WikiReplyVerifier`）**：`VERIFIED`（全合法） / `PARTIAL_DEGRADED`（过滤越界编号或未标编号） / `DEGRADED_TO_CARDS`（全越界或无证据伪造命中，屏蔽正文） / `NOT_FOUND_VERIFIED`（合法未命中并收束防域外长文） / `FALLBACK_ON_ERROR`（JSON 损坏或运行异常降级）。**渲染铁律**：战备箭头、对比数值与穿甲徽章一律直绑权威卡片渲染，绝不解析模型自由文本。

### 5.4 双向导航闭环与模型生命周期

- `WikiPage`（搜索框 AI 概览）与 `NavRoute.RouteList.WikiAssistant`（独立多轮问答页）共用 Koin 单例 `WikiAssistantSessionManager` 与 `LocalModelManager`：
  - 在 `WikiSearchAiOverviewCard` 内点击权威卡片直接调用 `WikiViewModel.openResultItem(entryId, isWideScreen, partId)` 落位详情与敌人部位；点击底部“继续查询”进入 `WikiAssistantPage` 承接当前会话继续追问。
  - 在 `WikiAssistantPage` 内点击权威卡片通过 `NavRoute.RouteList.Wiki(initialEntryId, initialPartId)` 跳回资料库并由 `WikiViewModel.openInitialTarget` 自动落位条目与敌人部位。
  - 当检测到已下载模型但未挂载时，通过 `NavRoute.navigateToSettings` 压栈跳转至独立设置页（`SettingsFragment(showBackBar = true)`）挂载，返回后直接回到原资料库/问答页；模型由单例 `LlamatikLLMClient` / `LocalModelManager` 持有，页面切换不会误卸载模型。

### 5.5 发版驱动的半动态模型下载、私有存储与跨版本迁移

- **声明式模型注册表（`LocalModelRegistry`）**：随 App 发版绑定 `ACTIVE_MODEL`（当前为 `minicpm5-2b-q4km-v1` / `MiniCPM5-2B-Q4_K_M.gguf`，实测精确大小 `1561318368` 字节、SHA-256 `ec2d5801640099e97d8d7e8003ad4d81f336e757811f03a26173dddf386602fd`）与 `LEGACY_MODELS`，免自建配置服务器且保证模型规格与 `LlamatikLLMClient` 的 `PromptProfile`（`MINICPM_NOTHINK_JSON` / `CHATML_STANDARD`）、`LocalModelConfig` 强一致；`WikiAssistantSessionManager` 通过 `localModelManager.currentLLModel()` 动态获取模型定义。
- **应用私有目录与 Android 零外部存储权限（`ModelStoragePlatform`）**：彻底移除旧 `Downloads/` 公共目录兼容以及 Android 清单中的 `MANAGE_EXTERNAL_STORAGE`、`READ_EXTERNAL_STORAGE`、`requestLegacyExternalStorage`（仅增补安装期自动授予的普通权限 `ACCESS_NETWORK_STATE` 用于计费网络提醒）。模型统一落盘至应用私有目录：Android 存 `getExternalFilesDir("models")`（回退 `filesDir/models`，依赖 `MainActivity.appContext` 避免重建空指针），Desktop 存 `%LOCALAPPDATA%/Helldiver_Trainer/models`（回退 `~/.helldiver_trainer/models`）。
- **大陆双源流式断点续传下载器（`KtorModelDownloader`）**：
  - 绑定独立无 `Logging` 插件的 `KoinQualifier.ModelDownloadHttpClient`（`followRedirects = true`、无限请求总超时），杜绝大文件响应体进日志引发 OOM。
  - 按 `ModelScope`（主）→ `HF-Mirror`（备）顺序自动切源；下载前校验可用空间（`所需增量 + 200 MB` 余量）；支持 `.part` + HTTP `Range`（`206` 追加 / `200` 重写 / `416` 校验或重下）、拒绝 `text/html`/`application/json` 错页伪装、取消/暂停保留 `.part`、64 KB 流式 SHA-256 校验通过后再原子重命名落盘。
- **跨版本升级迁移与设置页交互**：
  - `SharedKVManager` 持久化 `active_local_model_id`；`LocalModelManager.refreshLocalFiles()` 按 4 级解析：推荐模型已就绪 → 兼容旧模型保留挂载并提示“发现新推荐模型” → 不兼容旧模型拦截挂载并引导“先清理再下载” → 存在 `.part` 则回填断点进度供续传。
  - `SettingsFragment` 集成下载/暂停/续传/取消/删除/旧缓存一键清理、移动端或计费网络下载二次确认与挂载开关；`WikiAssistantPage` 横幅精准区分“下载中（进度%）/ 校验中 / 未下载 / 挂载中 / 已下载未挂载”。
- **后续发版换模型流程**：核实新量化文件在 ModelScope / HF-Mirror 的精确 `sizeBytes` 与 `sha256` → 在 `LocalModelRegistry` 更新 `ACTIVE_MODEL` 并将旧规格移入 `LEGACY_MODELS`（标明 `compatibleWithCurrentApp`）→ 按需在 `LlamatikLLMClient` 补齐对应 `PromptProfile` 并通过单测后随新版发布。

### 5.6 安装包国内备源（CNB + GitHub 双源容灾与自动同步）

- **客户端双源链路**：由 `LinkStore.CNB_REPO_SLUG` 集中配置镜像仓库路径（留空时零开销跳过）→ `AppUpdateRepositoryImpl` 优先请求 CNB 主站公开接口 `https://cnb.cool/{repo}/-/releases/latest`（携带 `Accept: application/json`，免 Token），失败或超时（共享 `HttpClient` 配置 5s 连接 / 8s 读写 / 10s 请求超时）自动降级回 GitHub Releases API。
- **平台直链匹配**：`selectPlatformInstallerAsset` 依据 `DevicePlatform` 自动挑选 Android `.apk` 或 Windows `-win-portable.zip`/`.zip` 直链，无匹配附件时回退对应源的 Release 页面，界面不暴露内部源名。
- **CI 自动同步**：`.github/workflows/syncReleaseToCnb.yml` 监听 `release: [published]` 及 `workflow_dispatch`，通过 `api.cnb.cool` 幂等创建/更新 Release 并三步预签名永久上传双端安装包（`ttl=0`）。
- **一次性启用步骤**：
  1. 在 `cnb.cool` 建公开仓并创建具备 `repo-code:rw` + `repo-release:rw` 权限的令牌；
  2. 在 GitHub Actions 配置 Variable `CNB_REPO` 与 Secret `CNB_TOKEN`；
  3. 在 `LinkStore.kt` 填写 `CNB_REPO_SLUG` 随版本发布（历史版本可用该工作流 `workflow_dispatch` 手动补推）。

---

## 6. 敌人百科档案升级（`schemaVersion = 3`）

在三期既有能力基础上，围绕敌人资料页信息完整性与条目可读性落地 `schemaVersion = 3`（`packVersion = 3.0.0`），并新增 `孢裂食腐虫`（`hd2.enemy.scavenger_spore_burst`）与 `毒瘴食腐虫`（`hd2.enemy.scavenger_noxious`）变体（全库扩充至 **6 敌人 / 共 124 条**）。

### 6.1 媒体 WebP 通道与双端缓存

- **构建期校验与打包**：`WikiAnatomyValidation` 对 `wiki-content/assets/portraits/`（立绘）与 `wiki-content/assets/enemy_weapons/`（敌人武器插图）执行 RIFF/WEBP 头解析（`VP8`/`VP8L`/`VP8X`），严格限制分辨率 **`<= 640×640`**、单张体积 **`<= 150 KB`**、**严禁 `.svg`**。`WikiGenerator` 将其输出至 `composeResources/files/wiki/media_assets/{portraits,enemy_weapons}/*.webp`，并在 `manifest.json` 中登记 `portraitAssetPaths` 与 `enemyWeaponAssetPaths`。
- **运行时加载与呈现**：`WikiRepository` 新增 `readPortraitImageBytes` 与 `readEnemyWeaponImageBytes`（Single-flight 缓存）；UI 层通过 `WikiComponents.kt` 中的 `WikiBitmapCache`（容量上限 `64`）与 `WikiWebpImage` 后台解码缓存避免滚动与切换重绘重复解码。**敌人列表卡片（`WikiIndexItemCard`）、详情顶部“身份证”档案卡（`EnemyProfileHeaderCard`）、变体画廊（`EnemyVariantsGalleryCard`）以及全部关联条目卡片（`RelatedItemCard`，含“解剖与对位”页签下的“说明与关联”与“其他关联条目”）**均优先渲染透明 3D 立绘（`portraitAssetKey`），缺失或加载失败时平滑回退阵营 `iconKey`。

### 6.2 通用基线 + 差异覆写（`rules/enemy_defaults.json`）

- 构建期校验并输出 `enemy_defaults.json`（登记于 `manifest.json` 的 `enemyDefaultsPath`），内置 **9 项元素默认倍率**（`elementalDefaults`）、**17 项小型异常状态基线**（`statusBaselines` 下的 `standard_small`）、阈值概率公式说明（`statusFormulaNoteZh`）及 **6 条部位表附注**（`partTableFootnotesZh`）。
- 运行时 `EnemyDefaultsPack` 提供 `resolveElementalMultipliers` 与 `resolveStatusEffects` 展开基线与 `overrides`（支持 `isExtra = true` 追加基线外额外异常状态行）；**未声明对应 `profile` 的条目返回空列表，保持待核验而不臆造默认值**。

### 6.3 完整百科字段与 `extends` 全字段展平边界

- **模型扩展**：条目顶层新增 `portraitAssetKey`、`quote`、`overviewZh`、`changeHistory`（`changeType` 枚举 `change`/`fix`/`buff`/`nerf`/`added`）；`enemy` 扩展 `subFactionZh`、`infoboxDescriptionZh`、`minDifficulty`（`1..10`）、`staggerThreshold`、`pushThreshold`、`spawning`（含 `difficultyRules` 难度 `1..10`）、`behavior`、`elementalProfile`、`statusEffectProfile`、`attacks`（含 `imageAssetKey`、为空或 `3..4` 档入射角穿甲 `armorPenetrationAngles` `0..10`、`shockwaveRadiusMeters` 与 10 种 `damageType`）、`tacticalTips`（含站内存在性校验跳转的 `relatedEntryIds`）。
- **`extends` 递归展平边界（`WikiValidator.expandEnemyDetails`）**：
  - **绝不继承的顶层叙事/媒体字段**：`portraitAssetKey`、`quote`、`overviewZh`、`changeHistory` 仅读取条目自身声明。
  - **递归合并字段**：`pools`/`poolOverrides` 与 `parts`/`partOverrides` 按 ID 覆写或追加；`subFactionZh`、`infoboxDescriptionZh`、`minDifficulty`、`staggerThreshold`、`pushThreshold`、`spawning`、`behavior` 子项非空即覆盖否则继承；`elementalProfile` 按 `elementId` 合并；`statusEffectProfile` 在 `baselineId` 一致时按 `statusId` 合并（否则整块替换）；`attacks` 默认按 `attackId` 追加/覆写，设为 `replaceAttacks = true` 时全量替换；`tacticalTips` 在 `replaceTacticalTips = true` 或子项非空时替换，否则继承。

### 6.4 对位引擎、AI 助手与详情页 2-Tab 升级

- **对位引擎补齐（`WikiMatchupEngine`）**：支持 `damageCapToMain = true` 的单发主伤封顶（若传导主伤超过 `pool.maxHealth * part.toMainRatio` 则截断并写入 `assumptions`）与 `PartBreakEffectType.BLEED_OUT` 流血致死时长推算（`ceil(bleedHealth / bleedRatePerSecond)` 秒并写入 `assumptions`）。
- **AI 助手按需注入（`WikiAssistantEngine`）**：`injectOnDemandEnemyEvidences` 按问句关键词（生成/难度、行为/增援、元素/异常、攻击/失衡、战术、历史）按需注入敌人新字段证据，严守 `MAX_EVIDENCE_COUNT = 5`、`MAX_EVIDENCE_CHARS = 1400` 与 `4096` 上下文预算。
- **双端 2-Tab 详情页与状态恢复**：
  - `WikiViewModel` 新增 `EnemyDetailTab`（`ENCYCLOPEDIA("百科档案")` / `ANATOMY_MATCHUP("解剖与对位")`）并写入 `DetailStackEntry`：普通进入默认落在 `百科档案`，携带 `partId` 深链进入自动切换至 `解剖与对位`，跳转关联条目后返回原样恢复 Tab 与部位现场；`WikiDetailBundle` 同步装载 `enemyDefaults` 与 `resolvedRelatedEntryNames`（由初始化索引缓存解析，零额外 IO）。
  - `WikiDetailPane` 顶部固定渲染 `EnemyProfileHeaderCard`（立绘、名称/别名、亚阵营/菌株、最低难度、主生命值、主要攻击、非 `100%` 元素倍率、踉跄阈值与增援特性），下方按 2-Tab 组织：`百科档案` 由 `EnemyEncyclopediaSection.kt` 承接引用语、完整简介、生成、行为模式、部位速览与切解剖入口、3×3 元素倍率、**默认折叠**的异常状态阈值表、武器配置（含插图、3/4 档穿甲与冲击波半径）、带站内跳转胶囊的战术信息、独立变体画廊及**默认折叠**的更改历史；`解剖与对位` 保留宽屏左图 46% / 右栏 54% 与窄屏吸顶解剖交互，无解剖图变体（如 `孢裂食腐虫`、`毒瘴食腐虫`）自动降级为提示横幅 + 直接点选部位完成推荐与对位推算。
  - `EnemyAnatomySection` 的 `EnemyPartRow` 新增 `poolsById` 展示部位血池 HP、致死/非致死徽章、传导上限、体质值（流血血量与速率）与百分比格式，并在部位列表下方补充默认折叠的 `EnemyPartTableFootnotesCard`（6 条部位机制附注）。

---

## 7. 第四期规划（按需）与内容治理

- **第四期独立资料包与热更新（尚未启动，按需落地）**：
  - 资料包与高清图鉴按需下载至临时目录 → 依次校验 `schemaVersion` 兼容性、文件哈希完整性及包内引用一致性 → 原子替换生效目录；任一步骤失败回退上一版可用离线包。
  - 玩家收藏与训练器战备勾选保存在 `SharedKVManager`，与资料包版本解耦。
- **版本与版权维护**：
  - 资料包版本号独立于游戏补丁号；游戏更新后仅修改受影响条目并推进其 `verifiedPatch`，未核验条目保留旧标记（切勿用代码日期冒充游戏补丁号）。
  - 条目描述尽量自写；引用或衍生 `helldivers.wiki.gg` 文本与图片时必须在 `sources.json` 登记 `url`、`license`（如 CC BY-SA / CC BY-NC-SA）与署名（仓库本身已切换为 `MITNC-1.1` 协议，资源版权与出处声明维护在 `README.md` 与 `sources.json`）。

---

## 8. 测试基线与高风险避坑清单

### 8.1 已落地单元测试与验证命令

- **`build-logic` 单测（3 套件 / 21 用例）**：`WikiValidatorAndGeneratorTest`、`WikiPhase2ValidatorAndGeneratorTest`、`WikiPhase3EnemyValidatorAndGeneratorTest`（校验规则、变种展平、WebP/RLE 校验、媒体通道、`enemy_defaults.json` 与 `schemaVersion = 3` 生成）。
- **`composeApp/src/commonTest`（21 套件 / 133 用例，Desktop 与 Android Host 双端全通过）**：
  - 一期：`SharedKVAndGameFallbackTest`、`WikiNormalizerAndParserTest`、`WikiSearchEngineTest`、`WikiRepositoryTest`、`WikiViewModelTest`
  - 二期：`AnatomyGeometryTest`、`WikiMatchupEngineTest`、`WikiRepositoryPhase2Test`、`WikiViewModelPhase2Test`
  - 三期与模型管理：`WikiQuestionParserTest`、`WikiAssistantEngineTest`、`WikiReplyVerifierTest`、`WikiOutputParserTest`、`WikiAssistantSessionManagerTest`、`LocalModelManagerTest`、`LocalModelRegistryTest`、`ModelDownloaderTest`、`LlamatikLLMClientPromptTest`
  - 三期敌人档案升级：`WikiRepositoryPhase3Test`
  - 安装包更新与双源容灾：`AppUpdateRepositoryTest`、`AppViewModelTest`
- **推荐验证命令**（遵循编译与单测优先、不自动实机安装原则）：
  ```powershell
  .\gradlew.bat :build-logic:test :composeApp:desktopTest :composeApp:testAndroidHostTest :desktopApp:jar :androidApp:processDebugMainManifest
  ```

### 8.2 高风险避坑清单

| 风险点 | 核心约束与规避措施 |
| --- | --- |
| 覆盖默认 Compose Resources | 严禁使用 `compose.resources.customDirectory`；生成产物写入受 `.gitignore` 忽略的 `composeResources/files/wiki/` |
| Configuration Cache 失效 | `WikiGenerateTask` 严格使用 `@CacheableTask` 与属性注解，任务内不访问 `Project` |
| Desktop 750dp 误触双栏 | Wiki 布局显式判断 `maxWidth >= 840.dp`，不调用 `ScreenAdapter.isTwoPaneCandidate()` |
| 深色主题卡片扁平化 | 显式设置 `0xFF2B2B2B`/`0xFF323232` 底色与浅描边，不依赖 `DarkGray` 下的 M3 tonal elevation |
| 图鉴体积与格式失控 | 严禁 `.svg` 底图或媒体插图；解剖 WebP 限制 `<= 1200×900`、`<= 350 KB/张`（推荐 `900×600` 共享视角底图 + `partOverlayAssets` 无损透明蒙版），立绘与敌人武器 WebP（`assets/portraits/`、`assets/enemy_weapons/`）限制 `<= 640×640`、`<= 150 KB/张`（推荐 `320×320`） |
| `unknown` 误算与推荐串台 | 对比与发数推算严禁将 `unknown` 当 `0`；严格隔离 `(partState, goal)` 与 `protectedByPartIds`，冲突项自动踢出推荐 |
| 变体静默继承未核验值 / 关联卡片漏显立绘 | 变体通过 `extends` 继承时，资料站未列的 `minDifficulty`/`staggerThreshold` 必须显式写 `{"status": "unknown"}` 覆盖，防止误继承基础型数值；所有关联卡片（`SummaryAndRelationsSection`/`EnemyOtherRelationsCard`/`RelatedItemCard`）均须透传 `onLoadPortraitBytes` 渲染 `portraitAssetKey` |
| 整句检索与长 ID 幻觉 | 问答严禁直接调用 `WikiSearchEngine.search(整句)`；模型仅输出短编号 `[E1..En]`，战备方向与数值由权威卡片直绑渲染 |
| 导航状态吞参 / 重载模型 | 跳往 `WikiAssistantPage` 仅使用 `launchSingleTop = true`；模型生命周期由 Koin 单例 `LocalModelManager` 持有，页面销毁绝不误触发 `unloadModel()` |
| 概览卡片视觉割裂与中间态闪屏 | 统一使用 `WikiCardBg`/`WikiPanelBg` 暗色系与主题黄色；流式阶段隐藏未核验正文并移除灰色状态框，核验通过后一次性展示 |
| 大文件下载复用带日志 `HttpClient` 导致 OOM | 严禁复用带 `LogLevel.BODY` 的共享 `HttpClient`；模型下载必须绑定独立无 `Logging` 插件的 `KoinQualifier.ModelDownloadHttpClient` 并通过 `prepareGet().execute` 流式写入 |
| 错页/损坏包误交原生引擎加载 | 下载器拦截 `text/html`/`application/json` 伪装响应，落盘前严格校验 `sizeBytes` 与 `SHA-256` 再原子重命名，防止坏文件传入 `LlamaBridge.initGenerateModel` |
| CNB 备源免密接口与预签名上传鉴权 | 客户端免 Token 检查更新必须走 `https://cnb.cool/{repo}/-/releases/latest`（`Accept: application/json`），切勿调需认证的 `api.cnb.cool`；CI 预签名 `PUT upload_url` 不可附带 `Authorization` 头且上传申请与确认均须 `ttl=0` |

---

## 9. 参考资料

- [Helldivers Wiki 首页](https://helldivers.wiki.gg/) | [Stratagems](https://helldivers.wiki.gg/wiki/Stratagems) | [Eagle Airstrike](https://helldivers.wiki.gg/wiki/Eagle_Airstrike)
- [AR-23 Liberator](https://helldivers.wiki.gg/wiki/Liberator) | [Charger](https://helldivers.wiki.gg/wiki/Charger) | [Caustic Charger](https://helldivers.wiki.gg/wiki/Caustic_Charger)
- 中文敌人百科范本：[食腐虫](https://helldivers.wiki.gg/zh/wiki/%E9%A3%9F%E8%85%90%E8%99%AB) | [孢裂食腐虫](https://helldivers.wiki.gg/zh/wiki/%E5%AD%A2%E8%A3%82%E9%A3%9F%E8%85%90%E8%99%AB) | [毒瘴食腐虫](https://helldivers.wiki.gg/zh/wiki/%E6%AF%92%E7%98%B4%E9%A3%9F%E8%85%90%E8%99%AB)
- [Damage 伤害机制](https://helldivers.wiki.gg/wiki/Damage) | [Breakable Armor Plating](https://helldivers.wiki.gg/wiki/Damage#Breakable_Armor_Plating) | [Getting Started（穿甲提示）](https://helldivers.wiki.gg/wiki/Getting_Started)
