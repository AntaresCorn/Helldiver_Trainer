# Helldiver Trainer 游戏资料库第三期详细设计方案

本文档对应总方案 [wiki-design.md](./wiki-design.md) 中的 **第三期：本地 Agent 问答接入**，承接一期基础离线
Wiki（[wiki-phase1-design.md](./wiki-phase1-design.md)
）与二期敌人图鉴及对位分析（[wiki-phase2-design.md](./wiki-phase2-design.md)），结合当前仓库技术栈（Kotlin
`2.5.0`、AGP `9.5.3` / `androidKotlinMultiplatformLibrary`、Compose Multiplatform `1.13.0`、Koin
`4.2.2`、Koog `1.4.0`、Llamatik `2.6.0`、Navigation Compose `2.10.0`、`kotlinx.serialization` `1.13.0`、
`kotlinx.coroutines` `1.11.0`）与现网已有 `LlamatikLLMClient` / `LlamatikTestViewModel`
实现，给出可直接落地的第三期工程设计与测试验收方案。

---

## 1. 三期范围、已拍板决策与改造清单

### 1.1 本期交付与明确边界

- **三期核心交付**：
    1. **确定性问答解析与实体路由层（`data/wiki/assistant/`）**：基于 `WikiIndexPack`
       的规范化名称、别名与型号做最长匹配多实体抽取，结合详情页上下文做代词消解；按 6 类玩家意图调用
       `WikiRepository`（含二期 `evaluateMatchup` / `recommendForPart`）直出权威结构化卡片并组装 Top
       3～5 条短编号证据（`[E1]`..`[E5]`）。
    2. **4K 上下文预算控制与轻量化 Schema**：升级 `LlamatikTestViewModel` 的 `WIKI_JSON_SCHEMA`（
       `answer` / `found` / `evidenceRefs`，可选保留 `keywords` 便于调试观察），不要求 2B 小模型复写长
       `entryId`；仅保留最近 2～3 轮压缩对话指代摘要，禁止回传旧证据与 `<think>`。
    3. **客户端严格验真与分级降级**：流结束后逐一校验 `evidenceRefs`
       是否存在于本轮注入证据集合；战备方向键与对比数值一律以应用侧卡片为准；发生引用越界、JSON
       损坏或运行中生成异常时自动降级展示权威候选卡片与原始字段。
    4. **`LlamatikLLMClient` JSON 分支加固**：补齐 `LlamaBridge.generateJsonStreamWithContext(...)`
       分支的尾部精确重复保护、异常收尾与流取消处理，避免静默截断。
    5. **`LlamatikTestPage` 联调演进与双向路由打通**：保留测试页作为三期联调载体，支持从 Wiki
       详情页“问一问”携带 `entryId + partId + partState + goal` 进入提问，并支持点击问答结果卡片跳转回
       `WikiPage` 对应条目与部位。
- **本期不做（明确边界）**：
    - **暂不新建独立正式问答页**：所有三期功能先在现有 `LlamatikTestPage` / `LlamatikTestViewModel`
      内演进打磨，不调整主页正式功能入口定位。
    - **未加载本地模型时不提供问答功能**
      ：保持输入框与发送按钮禁用，不开放“无模型纯规则问答”；待模型加载完成后开放提问（运行中发生异常或验真失败时仍对单轮结果安全降级）。
    - **不改变模型文件存储方案**：继续沿用 `ModelStorage.kt` 的
      `Downloads/Qwen3.5-2B-UD-Q4_K_XL.gguf` 路径与权限校验机制，本期不做文件选择器或远端模型下载。
    - **不依赖 2B 模型自主 Tool Calling**：继续通过 Koog
      `PromptExecutor.executeStreaming(..., tools = emptyList())` 调用本地模型，仅作“基于确定性证据的短解释”。
    - **不改变 `schemaVersion = 2` 离线资料包与训练器清单**：`WikiManifest`、`WikiRepository`
      现有二期方法签名与 `StratagemStore.getAllStratagems()` 保持向后兼容。

### 1.2 已拍板决策与现状对齐

1. **对齐二期方案 A（支援武器单条目 + `weaponProfile`）**：
    -
    当前离线包 [index.json](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/composeResources/files/wiki/index.json)
    共 **122** 条（战备 114、武器 4、敌人 4），其中机炮已采用战备单条目 `hd2.stratagem.autocannon` 内置
    `weaponProfile`（含 `aphet_mode` 与 `flak_mode` 等配置）， **不存在独立 `hd2.weapon.autocannon` 与
    `calls_in` 关系**。
    - 三期问答因此修正验收基线：
        - 多实体歧义胶囊使用真实存在的 `解放者`（`hd2.weapon.liberator` vs
          `hd2.weapon.liberator_penetrator`）与 `强袭虫`（`hd2.enemy.charger` vs
          `hd2.enemy.charger_behemoth`）；
        - 问 `机炮` 时按意图区分战备呼叫指令（`directions`）与内置 `weaponProfile` 弹药/穿甲配置。
2. **对齐 `LlamatikLLMClient` 现状**：
    - [LlamatikLLMClient.kt](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/ai/LlamatikLLMClient.kt)
      默认模型为 `LlamatikModels.Qwen35_2B`（`contextLength = 4096`、`maxOutputTokens = 1024`）。
    - 当 `prompt.params.schema` 为 `LLMParams.Schema.JSON` 时，客户端已直接调用底层原生 JSON Grammar
      约束接口 `LlamaBridge.generateJsonStreamWithContext(...)`（L241–250），而非单纯靠 System Prompt
      软约束；无 Schema 分支（L251–332）才走 `applyChatTemplate + generateStream` 与 `<think>` 防死循环收敛。
    - 现有 `findThinkingLoopCutoff` 与续写仅保护无 Schema 分支；三期需为 JSON 分支补齐流式尾部重复检测与取消收尾保护。
3. **保留 `LlamatikTestPage` + 无模型门禁**：
    - 未加载模型时在界面保留禁用输入门禁；若从 Wiki
      详情页携带上下文跳入而模型尚未加载，页面先挂载并展示“当前提问上下文标签”（可手动清除），待加载模型后即可直接围绕该上下文提问。
4. **短编号验真减负原则**：
    - 不要求 2B 模型输出长字符串 `entryId`（如 `hd2.stratagem.sw_expendable_anti_tank`
      ），避免拼写轻微偏差导致整轮降级；模型只需输出短编号 `evidenceRefs`（如 `["E1", "E2"]`），客户端据此反查权威
      `entryIds` 与待渲染卡片。

### 1.3 涉及文件与改造清单

| 类型                | 路径 / 模块                                                                                                                                                            | 职责说明                                                                                      |
|---------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| 新增领域模型        | `composeApp/src/commonMain/kotlin/.../data/wiki/assistant/WikiAssistantModels.kt`                                                                                      | 上下文 `WikiQuestionContext`、意图枚举、抽取结果、消歧胶囊、权威卡片与短编号证据模型          |
| 新增实体与意图解析  | `composeApp/src/commonMain/kotlin/.../data/wiki/assistant/WikiQuestionParser.kt`                                                                                       | 基于 `WikiIndexPack` 的最长非重叠实体抽取、部位词识别、代词绑定与意图路由                     |
| 新增助手协调引擎    | `composeApp/src/commonMain/kotlin/.../data/wiki/assistant/WikiAssistantEngine.kt`                                                                                      | 调用 `WikiRepository` 构建消歧项、权威卡片、多实体同配置对比及 Top 3～5 短编号证据包          |
| 新增客户端验真器    | `composeApp/src/commonMain/kotlin/.../data/wiki/assistant/WikiReplyVerifier.kt`                                                                                        | 校验 `evidenceRefs`、过滤或整轮降级越界引用、按预算裁剪多轮历史摘要                           |
| 修改 LLM 客户端     | `composeApp/src/commonMain/kotlin/.../ai/LlamatikLLMClient.kt`                                                                                                         | 为 `generateJsonStreamWithContext` 分支补齐尾部重复截断与异常/取消收尾保护                    |
| 修改路由与导航      | `composeApp/src/commonMain/kotlin/.../NavRoute.kt`、`ui/MainFragment.kt`                                                                                               | 双向扩展 `LlamatikTestPage`（带上下文）与 `Wiki`（带初始条目/部位）路由及状态刷新策略         |
| 修改 DI 配置        | `composeApp/src/commonMain/kotlin/.../di/KoinModules.kt`                                                                                                               | 注册 `WikiAssistantEngine`（或直接向 `LlamatikTestViewModel` 注入 `WikiRepository`）          |
| 修改 Wiki 页面与 VM | `composeApp/src/commonMain/kotlin/.../viewmodel/WikiViewModel.kt`、`ui/wiki/WikiPage.kt`、`ui/wiki/WikiDetailPane.kt`                                                  | 支持带初始 `entryId/partId` 打开目标条目，详情顶栏增加“问一问”上下文透传入口                  |
| 修改测试页 VM 与 UI | `composeApp/src/commonMain/kotlin/.../viewmodel/LlamatikTestViewModel.kt`、`ui/LlamatikTestPage.kt`                                                                    | 升级 `WIKI_JSON_SCHEMA`、流式解析、历史预算裁剪、上下文标签、消歧胶囊、卡片展示与可折叠调试区 |
| 新增/扩展单测       | `composeApp/src/commonTest/kotlin/.../wiki/assistant/`、`viewmodel/LlamatikOutputParserTest.kt`、`viewmodel/LlamatikTestViewModelTest.kt`、`wiki/WikiViewModelTest.kt` | 覆盖实体抽取、消歧、对比、`unknown` 兜底、Fake `PromptExecutor` 验真降级、历史裁剪与深链跳转  |

---

## 2. 整体架构与数据流

### 2.1 目标目录树

```text
composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/
├── NavRoute.kt                                  # 双向参数路由: Wiki(...) 与 LlamatikTestPage(...)
├── ai/
│   └── LlamatikLLMClient.kt                     # 补齐 JSON 分支尾部重复与异常收尾保护
├── data/wiki/
│   ├── repository/
│   │   └── WikiRepository.kt                    # 复用一期检索/详情与二期图鉴/对位/推荐接口
│   └── assistant/                               # 三期新增纯 Kotlin 问答辅助域（零 UI/平台依赖）
│       ├── WikiAssistantModels.kt               # 上下文、意图、证据、权威卡片、验真状态模型
│       ├── WikiQuestionParser.kt                # 词典扫描多实体抽取、代词消解与意图分类
│       ├── WikiAssistantEngine.kt               # 查数/对比/对位证据打包与消歧触发
│       └── WikiReplyVerifier.kt                 # evidenceRefs 验真、分级降级与 4K 历史裁剪
├── di/KoinModules.kt                            # 注入 WikiAssistantEngine / WikiRepository
├── ui/
│   ├── LlamatikTestPage.kt                      # 保留测试页: 门禁 + 上下文标签 + 胶囊 + 卡片 + 调试区
│   ├── MainFragment.kt                          # 区分无参恢复与从详情带参跳转的导航选项
│   └── wiki/
│       ├── WikiPage.kt                          # 透传初始条目参数 & 详情“问一问”跳转
│       └── WikiDetailPane.kt                    # 详情区辅助透传当前部位现场
└── viewmodel/
    ├── WikiViewModel.kt                         # 支持 initialEntryId / initialPartId 自动落位
    └── LlamatikTestViewModel.kt                 # 编排检索出卡、4K Prompt 组装、流解析与验真降级
```

### 2.2 请求执行流向

```mermaid
flowchart TD
    Gate["门禁检查: 模型已加载且输入非空?"] -->|" 否 "| Disabled["禁用发送, 保留上下文预览"]
    Gate -->|" 是 "| Parse["WikiQuestionParser: 实体抽取 + 上下文消解 + 意图路由"]
    Parse -->|" 命中多个同名/同族变种 "| Disambig["直接弹出消歧胶囊 (不调用 LLM)"]
    Disambig -->|" 用户点选目标条目 "| Prepare
    Parse -->|" 实体明确或无明确歧义 "| Prepare["WikiAssistantEngine: 查 WikiRepository / 二期对位引擎"]
    Prepare --> Cards["生成权威结构化卡片 + Top 3~5 短编号证据 (E1..En)"]
    Cards --> Budget["WikiReplyVerifier: 裁剪至最近 2~3 轮摘要, 组装 Prompt + JSON Schema"]
    Budget --> LLM["PromptExecutor.executeStreaming -> LlamatikLLMClient"]
    LLM -->|" 生成成功 "| Verify["客户端验真: 校验 evidenceRefs 集合与 JSON 完整性"]
    LLM -->|" 异常或取消 "| Fallback["安全降级: 仅展示权威卡片与原始字段"]
    Verify -->|" 全部合法 "| RenderOk["渲染模型解释 + 引用角标 + 权威卡片"]
    Verify -->|" 越界或 JSON 损坏 "| Fallback
    RenderOk -->|" 点击卡片 "| NavWiki["NavRoute.Wiki(initialEntryId, initialPartId)"]
    Fallback -->|" 点击卡片 "| NavWiki
```

---

## 3. 确定性解析层：实体抽取、上下文消解与意图路由

### 3.1 为什么不能直接把问句丢给 `WikiSearchEngine`

现有 [WikiSearchEngine.kt](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/data/wiki/search/WikiSearchEngine.kt)
面向词条级关键词查询（要求输入整体作为名称/型号/别名的精确、前缀或子串匹配）。若直接将自然语言问句（如
`"飞鹰空袭怎么按"` 或 `"两把解放者的弹匣差多少"`）送入 `search()`，由于问句包含 `"怎么按"`、`"两把"`、
`"的弹匣差多少"` 等非索引字符，规范化后的子串匹配将直接返回空列表（0 命中）。

因此必须在 `WikiSearchEngine` 之外增加轻量的确定性解析层 `WikiQuestionParser`，直接利用内存中常驻的
`WikiIndexPack`（当前仅 122 条，未来数百条亦可毫秒级扫描）从问句中 **反查出包含的实体与部位**。

### 3.2 词典扫描与多实体抽取算法

1. **词典构建（内存缓存）**：
    - 首次使用时（在 `WikiRepository.ensureInitialized()` 成功后）从全量 `WikiIndexItem` 构建倒排规范化词表
      `List<EntityTermEntry>`，每项记录 `compactTerm`、`entryId`、`kind`、`sourceWeight`（正式中/英文名 >
      型号 > 别名）及 `termLength`。
    - 为避免单字噪声误命中（如敌人别名 `"牛"`、`""` 或方向词），约定：
      **单字中文词条/别名仅在全词相等或带常见修饰边界时参与抽取；ASCII 词条长度 `< 2`
      不参与无边界子串扫描**；按 `compactTerm.length` 从长到短、`sourceWeight` 从高到低排序。
    - 对于含方向序列的纯方向提问（如 `"↑→↓→ 是什么"`
      ），先提取片段后调用 [WikiDirectionParser.parseOrNull](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/data/wiki/search/WikiDirectionParser.kt)
      匹配相同 `directions` 的战备条目。
2. **最长非重叠匹配与同族/多实体聚合**：
    -
    将用户输入经 [WikiTextNormalizer.normalize](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/data/wiki/search/WikiTextNormalizer.kt)
    转为 `compact` 文本，从左到右做最长非重叠跨度扫描：
        - 同一跨度若同时对应多条实体（例如 `"解放者"` 同时关联 `AR-23 解放者` 与 `AR-23P 穿甲解放者`
          ，或作为前缀同时命中基础型与 `variant_of` 变种），保留为一组
          `EntityCandidateGroup(spanText, candidates)`。
        - 若问句出现多个不同跨度命中不同实体（如 `"机炮能打强袭虫吗"` 同时抽出
          `hd2.stratagem.autocannon` 与 `hd2.enemy.charger`），全部保留在有序命中列表中，供后续对比或对位分析使用。
3. **家族歧义 vs 明确对比区分**：
    - 当用户仅提到家族简称（如 `"解放者"`、`"强袭虫"`）且问句包含 **多实体对比触发词**（`"两把"`、
      `"区别"`、`"差多少"`、`"对比"`、`"哪个"`、`"比较"`、`"vs"`）时， **不弹消歧胶囊**，直接将该族系下候选实体（2
      条及以上）送入 `COMPARE` 意图。
    - 当用户仅提到家族简称且 **不是对比意图**（如 `"解放者弹匣多少"`、`"强袭虫弱点在哪"`
      ）时，触发消歧胶囊，先让玩家一键点选具体型号（例如 `AR-23 解放者` 或 `AR-23P 穿甲解放者`）。

### 3.3 上下文指代绑定（`WikiQuestionContext`）

```kotlin
data class WikiQuestionContext(
    val entryId: String? = null,
    val entryNameZh: String? = null,
    val entryKind: WikiKind? = null,
    val partId: String? = null,
    val partNameZh: String? = null,
    val partState: EnemyPartState? = null,
    val goal: RecommendationGoal? = null,
)
```

- **来源优先级**：
    1. **显式抽取实体**：问句中已明确命中的实体优先级最高；若同时在上下文存在且问句另包含一个部位/武器，则合并组合（例如在
       `强袭虫` 详情页问 `"机炮打它头怎么样"`，抽取 `机炮`，代词 `"它"` 绑定上下文 `强袭虫`，`"头"` 匹配
       `EnemyDetail.parts` 中的头部 `partId`）。
    2. **详情页传入上下文（`activeContext`）**：当问句出现指代词（`"它"`、`"这把"`、`"这个"`、`"当前"`、
       `"上面"`）或未抽取到任何主实体时，回退绑定 `activeContext`。
    3. **会话最近已确认实体（`lastResolvedEntryIds`）**：连续追问时若无 `activeContext`（例如从主页进入测试页先问
       `"飞鹰空袭怎么按"`，下一句问 `"它的冷却时间呢"`），绑定上一轮最终确认的条目 ID。
- **破甲态与部位词解析**：若已绑定敌人条目，加载其 `EnemyDetail.parts`，用规范化子串匹配部位名称（如
  `"前腿外甲"`、`"头部甲壳"`、`"臀部"`），同时识别 `"破甲后"` / `"打掉外甲后"` 切换为
  `EnemyPartState.BROKEN`，识别 `"破甲"` / `"击杀"` / `"打暴露"` / `"断肢/限制"` 映射至
  `RecommendationGoal`。

### 3.4 意图枚举与路由规则（`WikiQuestionIntent`）

| 意图枚举     | 触发特征（中文/英文关键词规则）                                                                                            | 最小输入要求                                                       | 产出结构化卡片 & 证据来源                                                                             |
|--------------|----------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------|
| `DIRECTIONS` | `"怎么按"`、`"指令"`、`"方向"`、`"按键"`、`"呼叫码"`、`"手搓"`、纯方向输入反查                                             | 至少 1 个 `STRATAGEM` 条目                                         | 战备方向卡（直接引用 `StratagemDetail.directions` 渲染箭头）+ 1 条指令证据                            |
| `ATTRIBUTE`  | `"冷却"`、`"呼叫时间"`、`"次数"`、`"解锁"`、`"弹匣"`、`"射速"`、`"伤害"`、`"穿甲"`、`"护甲"`、`"耐久"`、`"血量"`、`"多少"` | 至少 1 个条目（支援武器自动读取 `weaponProfile`）                  | 属性摘要卡（`WikiFact.formatDisplay()` 渲染，标出四态与 `verifiedPatch`）                             |
| `COMPARE`    | `"差多少"`、`"对比"`、`"比较"`、`"区别"`、`"哪个高"`、`"哪个好"`、`"vs"`                                                   | ≥ 2 个同类型条目（或单个歧义组自动展开出 ≥ 2 个同家族成员）        | 同配置数值对比表卡 + 双方原始字段与差值证据                                                           |
| `MATCHUP`    | 同时存在（攻击方武器/支援武器 + 敌人/部位），或问 `"能打穿"`、`"几枪"`、`"打得动"`、`"破甲吗"`                             | 1 个攻击方条目 + 1 个敌人条目（未指明部位时取默认/首要部位并提示） | 调用 `WikiRepository.evaluateMatchup` 生成分分量判定卡（含实测冲突提示）                              |
| `RECOMMEND`  | `"用什么打"`、`"推荐"`、`"拿什么破"`、`"什么武器克"`、`"怎么打"`                                                           | 1 个敌人条目（优先使用上下文 `partId`、`partState`、`goal`）       | 调用 `WikiRepository.recommendForPart` 生成编辑实证推荐卡 + 其他可用武器摘要                          |
| `EXPLAIN`    | 未命中以上特定查询词的综合问答（`"怎么样"`、`"干嘛用的"`、`"介绍"`、`"机制"`）                                             | 已绑定实体（或全文扫描兜底）                                       | 条目概览卡 + 关键字段摘要证据；未命中任何实体时返回空证据，允许模型说明“未在离线资料库中找到对应条目” |

### 3.5 多实体同配置对比与四态数值规则

针对“两把解放者的弹匣差多少”及武器/支援武器对比场景：

1. **配置对齐口径**：
    - 从 `WeaponDetail.configurations` 或支援武器 `StratagemDetail.weaponProfile.configurations`
      中优先选取 `configId == "base"`；若无 `base`，取第一个配置并在卡片与证据中显式写出
      `config.labelZh` 与 `modelCode`（防止跨不同弹匣配件/射击模式直接相减）。
2. **四态守则与差值计算**：
    - 仅当对比双方的对应 `WikiFact<Int>` / `WikiFact<Double>` **均为 `WikiFactStatus.KNOWN` 且
      `unit` 一致**时，才由应用侧计算差值（如 `45 - 30 = +15 发`）并写入证据。
    - 只要任一侧为 `UNKNOWN`、`NOT_APPLICABLE` 或 `UNLIMITED`，差值字段显式标为 `"无法直接计算（含待核验/不适用项）"`
      ，绝不允许当成 `0` 参与运算，同时完整展示双方的 `formatDisplay()`。
3. **补丁版本差异提示**：
    - 若两侧条目的 `verifiedPatch` 不一致（或某一方为 `null`），在对比卡片底部与注入证据中同时标注各自
      `verifiedPatch`（如 `01.001.200 vs 待核验`），提醒玩家注意补丁时效。

---

## 4. 结构化证据打包、Prompt 协议与客户端验真

### 4.1 短编号证据协议（`WikiEvidenceItem` & `WikiEvidenceBundle`）

为降低 2B 模型输出幻觉与 ID 拼写错误率，客户端在调用 `PromptExecutor` 前先构造至多 **5** 条（推荐 3～5
条）短编号证据：

```kotlin
data class WikiEvidenceItem(
    val refId: String,            // 固定短编号: "E1" .. "E5"
    val entryId: String,          // 关联条目全局 ID（仅客户端保存，不要求模型在 JSON 中回写）
    val entryNameZh: String,
    val fieldLabel: String,       // 如 "呼叫指令"、"基础配置弹匣容量"、"部位推荐（破除外甲）"
    val displayValue: String,     // 已经过 WikiFact.formatDisplay() 或引擎转换的权威字符串
    val isUnknown: Boolean = false,
    val condition: String? = null,
    val verifiedPatch: String? = null,
    val sourceId: String? = null,
)
```

**注入 Prompt 的紧凑文本示例**：

- **场景 A（战备指令 + 含 unknown 字段）**：
  ```text
  [当前已绑定证据（严禁编造证据外数字或箭头）]
  [E1] “飞鹰”空袭 (hd2.stratagem.eagle_airstrike) | 呼叫指令: ↑ → ↓ → | 补丁: 待核验
  [E2] “飞鹰”空袭 (hd2.stratagem.eagle_airstrike) | 冷却时间: 待核验（严禁猜测） | 呼叫时间: 待核验（严禁猜测）
  ```
- **场景 B（支援武器 `weaponProfile` 查询）**：
  ```text
  [E1] 机炮 (hd2.stratagem.autocannon) | 呼叫指令: ↓ ← ↓ ↑ ↑ → | 补丁: 01.001.200
  [E2] 机炮 (hd2.stratagem.autocannon) | 配置[穿甲高爆曳光弹（APHET）]: 弹匣 10 发, 射速 190 发/分, 直击穿甲 AP4 | 补丁: 01.001.200
  ```
- **场景 C（两把解放者对比）**：
  ```text
  [E1] AR-23 解放者 (hd2.weapon.liberator) | 配置[基础配置（45发弹匣）]: 弹匣容量 45 发, 射速 640 发/分 | 补丁: 01.001.200
  [E2] AR-23P 穿甲解放者 (hd2.weapon.liberator_penetrator) | 配置[基础配置（45发弹匣）]: 弹匣容量 45 发, 射速 640 发/分 | 补丁: 01.001.200
  [E3] 同配置数值对比 | 弹匣容量差值: 0 发（均为 45 发） | 补丁一致: 01.001.200
  ```
- **场景 D（二期强袭虫部位推荐上下文）**：
  ```text
  [E1] 强袭虫·前腿外甲 (hd2.enemy.charger / left_front_leg_plate) | 状态: 完好 | 护甲: AP4 | 目的: 破除外甲 | 补丁: 01.001.200
  [E2] 推荐武器: 消耗性反坦克武器 EAT-17 (hd2.stratagem.sw_expendable_anti_tank) | 规则判定: 可破除外甲 (AP6) | 推荐理由: 一发即可剥离 AV4 重甲并暴露内部 AV2 腿部血肉
  [E3] 其它可用武器: AC-8 机炮 (hd2.stratagem.autocannon) | 规则判定: 等甲折减 (AP4)
  ```

### 4.2 4096 上下文窗口预算配额表

`LlamatikModels.Qwen35_2B` 总上下文上限为 **4096 tokens**，其中 `maxOutputTokens` 固定预留 **1024
tokens**，实际输入侧安全总上限按 **≤ 2800 tokens（约合中英混排 3200 字符安全线）** 控制，严防 KV Cache
溢出或推理截断：

| 组成部分                        | 预算配额（字符/条目上限）                        | 裁剪策略                                                                                                            |
|---------------------------------|--------------------------------------------------|---------------------------------------------------------------------------------------------------------------------|
| 系统提示词 `WIKI_SYSTEM_PROMPT` | ≤ 450 字符（约 250 tokens）                      | 固定精简规则，要求只基于 `[E1..En]` 回答，缺失写未核验                                                              |
| 对话历史摘要（History）         | **最近 2～3 轮（硬上限 3 轮，总计 ≤ 600 字符）** | **仅保留**：`用户问题（≤80字） + 绑定实体名 + 模型最终 answer（≤120字）`；**严禁回传旧轮 `<think>` 与旧轮证据文本** |
| 本轮注入证据块                  | **Top 3～5 条（总计 ≤ 1400 字符）**              | 超长时按证据优先级截断末尾低优先条目，但始终保留 `[E1]`                                                             |
| 用户当前问题                    | ≤ 300 字符                                       | 超长输入在组装 Prompt 前截尾并提示                                                                                  |
| 生成输出预留                    | `maxOutputTokens = 1024`                         | 与 `LlamatikModels.Qwen35_2B` 保持一致                                                                              |

### 4.3 升级版 `WIKI_JSON_SCHEMA` 与流式增量解析

将 [LlamatikTestViewModel.kt](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/viewmodel/LlamatikTestViewModel.kt)
中的 Schema 升级如下（去掉模型侧长 ID 负担，改用短引用 `evidenceRefs`；保留 `keywords` 作为可选调试观察字段）：

```json
{
  "type": "object",
  "properties": {
    "answer": { "type": "string" },
    "evidenceRefs": {
      "type": "array",
      "items": { "type": "string" }
    },
    "found": { "type": "boolean" },
    "keywords": {
      "type": "array",
      "items": { "type": "string" }
    }
  },
  "required": ["answer", "evidenceRefs", "found"]
}
```

对应模型与流式增量解析同步扩展：

- `WikiReplyPayload` 新增 `val evidenceRefs: List<String> = emptyList()`。
- `parseWikiReplyPayload` 在流式半截 JSON 分支（`candidate.startsWith("{")`）复用
  `extractStreamingJsonStringArray(candidate, "evidenceRefs")`，保证流式输出期间就能同步解析出合法引用编号，不回退闪烁原始
  JSON 大括号。

### 4.4 客户端验真与分级降级矩阵

所有最终对玩家展示的结论必须经过 `WikiReplyVerifier.verify(...)` 核验：

| 模型输出 / 运行状况            | 验真判定规则                                                                                                         | 最终 UI 呈现与状态 (`WikiReplyVerificationStatus`)                                                                                 |
|--------------------------------|----------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------|
| **1. 完全合法**                | JSON 解析成功、`found == true`、所有 `evidenceRefs`（非空或空但与空证据一致）均精确属于本轮注入的 `{E1..En}`         | `VERIFIED`：正常展示模型 `answer` + 命中的真实 `[E*]` 角标 + 应用侧权威卡片（方向键与数值仍取自卡片）                              |
| **2. 部分引用越界**            | 解析成功，但 `evidenceRefs` 中混入了不存在的编号（如注入 `E1..E2` 却输出 `["E1", "E9"]`）                            | `PARTIAL_DEGRADED`：**剔除无效引用**，保留合法引用对应的权威卡片；在气泡上明确标注“部分引用编号无效，已仅展示已核验内容与原始数据” |
| **3. 全部引用越界或伪造命中**  | 注入非空证据时模型输出 `evidenceRefs` 全不在合法集合内，或注入证据为空但模型强行声明 `found == true` 且编造数字/指令 | `DEGRADED_TO_CARDS`：屏蔽不可信的模型正文（或折叠收入调试区），**直接安全降级为应用侧权威候选卡片与原始字段**                      |
| **4. 合法未命中**              | 本轮未找到匹配条目/字段，且模型输出 `found == false`、`evidenceRefs == []`                                           | `NOT_FOUND_VERIFIED`：展示“离线资料库暂无对应记录 / 该字段待核验”及可选相关候选条                                                  |
| **5. JSON 损坏 / 异常 / 取消** | 流结束后 `wikiReply == null`、`answer` 为空、`PromptExecutor` 抛异常或生成被异常中断                                 | `FALLBACK_ON_ERROR`：**安全降级为应用侧检索到的候选条目卡片与原始字段**，并附上可读错误/降级提示                                   |

> **铁律**：无论是 `VERIFIED` 还是任何降级状态，
> **战备方向箭头图标序列、武器对比差值、部位护甲与穿甲判定徽章一律由应用侧权威卡片直接绑定仓库对象渲染**
> ，UI 永远不解析模型 `answer` 字符串里的文本箭头或数字作为数据来源。

### 4.5 `LlamatikLLMClient` JSON 分支加固要点

排查当前 [LlamatikLLMClient.kt](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/ai/LlamatikLLMClient.kt#L241-L250)
发现：当 `jsonSchema != null` 时直接调用 `LlamaBridge.generateJsonStreamWithContext(...)`，共用了
`genStream` 回调，但存在两处隐患需在三期 M2 补齐：

1. **重复输出止损**：`genStream` 内的循环检测仅在检测到 `<think>` 后才触发 `findThinkingLoopCutoff`，而
   JSON Schema 约束模式下模型可能不输出 `<think>` 直接在 `"answer"` 字段内陷入句尾复读。需在 JSON
   分支为累积文本增加 `hasTailExactRepetition` 检测（跳过前 80
   字符后持续滑窗检测），命中时立即中止生成并返回已截获内容，由客户端走解析与安全降级。
2. **`loopDetected` 静默吞回调保护**：当前 `genStream.onComplete` / `onError` 在
   `streamState.loopDetected && !streamState.userCancelled` 时会直接 `return`（依赖后续
   `generateStream` 二次续写）；若未来在 JSON 分支置位 `loopDetected` 但无二次续写逻辑，会跌入
   `finally` 直接发 `End`。因此在架构上应将“无 Schema 思考续写”与“JSON 模式尾部防复读截断”的状态标志显式隔离（如独立的
   `jsonRepetitionStopped` 标记），确保流总是以完整的 `StreamFrame.End` 正常闭合或明确关闭错误流。

---

## 5. 路由扩展、ViewModel 状态与 `LlamatikTestPage` 联调 UI 设计

### 5.1 `NavRoute` 双向参数扩展与导航栈约束

在 [NavRoute.kt](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/NavRoute.kt)
中扩展为可空参数路由（保持所有参数默认值为 `null`，确保已有无参调用零破坏兼容）：

```kotlin
@Serializable
data class LlamatikTestPage(
    val entryId: String? = null,
    val partId: String? = null,
    val partState: String? = null,
    val goal: String? = null,
) : RouteList()

@Serializable
data class Wiki(
    val initialEntryId: String? = null,
    val initialPartId: String? = null,
) : RouteList()
```

**导航状态与 `restoreState` 冲突规避**：

- [MainFragment.kt](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/ui/MainFragment.kt#L81-L87)
  从主页点击“Llamatik 测试”进入时继续传 `NavRoute.RouteList.LlamatikTestPage()`（全部为 `null`），可保留
  `launchSingleTop = true` 与 `restoreState = true`。
- 当从 `WikiPage` 详情页点击 **“问一问”** 带上下文跳转
  `LlamatikTestPage(entryId, partId, partState, goal)` 时， **禁止使用 `restoreState = true`**，并且
  `LlamatikTestPage` 组合层在参数发生变化时通过 `LaunchedEffect(entryId, partId, partState, goal)`
  调用 `vm.applyIncomingContext(...)` 刷新当前挂载的上下文（注意：不清空已加载的模型状态，模型由 Koin
  单例 `LlamatikLLMClient` 持有）。
- 当从 `LlamatikTestPage` 点击权威卡片跳往 `Wiki(initialEntryId, initialPartId)` 时，直接
  `navController.navigate(NavRoute.RouteList.Wiki(...))`，保证不与主页的 `saveState` 纠缠，退出 Wiki
  时能正常回到 `LlamatikTestPage`。

### 5.2 `WikiPage` / `WikiDetailPane` “问一问”透传与 `WikiViewModel` 初始打开

1. **`WikiPage` 详情页透传现场**：
    -
    在 [WikiPage.kt](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/ui/wiki/WikiPage.kt#L81-L84)
    的 `SuperScaffoldTopBar` 右侧操作槽（`actions`）中，当 `uiState.currentDetailEntry != null`
    （无论是窄屏进入详情，还是宽屏右侧已选中条目）时显示“问一问”按钮（图标或紧凑文字按钮）。
    - 点击时读取 `uiState.currentDetailEntry`：
        - `entryId = entry.entryId`
        - `partId = entry.selectedPartId`
        - `partState = entry.previewState.name`
        - `goal = entry.goal?.name`
          跳转至 `NavRoute.RouteList.LlamatikTestPage(...)`。
2. **`WikiViewModel` 初始定位支持**：
    -
    为 [WikiViewModel.kt](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/viewmodel/WikiViewModel.kt)
    增加 `openInitialTarget(entryId: String?, partId: String?)` 方法（仅首次生效，幂等去重）。
    - 当索引初始化完成（`indexState is WikiLoadState.Content`）且存在待打开的 `initialEntryId`
      时，自动压入目标 `DetailStackEntry` 并加载详情；若目标为敌人且附带 `partId`，在详情及解剖数据加载后自动调用
      `selectAnatomyPart(partId)` 选中对应部位。

### 5.3 `LlamatikTestViewModel` 状态扩展与依赖注入

1. **Koin DI
   接入（[KoinModules.kt](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/di/KoinModules.kt)）**：
    - 注册 `single { WikiAssistantEngine(get()) }` 与 `single { WikiReplyVerifier() }`（或由
      `WikiAssistantEngine` 持有解析与验真逻辑）。
    - `viewModelOf(::LlamatikTestViewModel)` 注入 `LlamatikLLMClient`、`PromptExecutor`、
      `WikiAssistantEngine`、`WikiRepository`。
2. **状态模型扩展**：
    - `LlamatikTestUiState` 新增：
        - `val activeContext: WikiQuestionContext? = null`：展示当前绑定的条目/部位现场，提供
          `clearContext()` 动作一键解绑。
        - `val isWikiReady: Boolean = false` / `val wikiInitError: String? = null`：在后台预热
          `WikiRepository.ensureInitialized()`（独立于模型加载状态；若资料包初始化失败提供提示）。
    - `ChatMessage` 新增（针对 `ASSISTANT` 消息与互动消息）：
        - `val disambiguationOptions: List<DisambiguationOption> = emptyList()`
          ：命中多条同家族/同名实体时展示可点击胶囊；用户点选后直接调用
          `selectDisambiguationOption(messageId, option)`，无需重新手打问题即可立即出卡并发起本轮解释。
        - `val cards: List<WikiAssistantCard> = emptyList()`
          ：应用侧生成的权威卡片（战备方向卡、属性卡、对比表卡、部位推荐/对位卡、候选条目卡）。
        - `val evidences: List<WikiEvidenceItem> = emptyList()`：本轮注入的 `[E1..En]`
          证据列表，用于校验角标点击溯源及调试面板展示。
        - `val verificationStatus: WikiReplyVerificationStatus? = null` 与
          `val verificationNote: String? = null`：标识已验真 / 部分引用过滤 / 已安全降级。
        - `val debugSnapshot: AssistantDebugSnapshot? = null`：记录识别到的意图、抽取到的实体
          ID、裁剪后的历史轮数与发给模型的紧凑证据文本，供调优查看。
3. **未加载模型门禁保留**：
    - `sendMessage()` 与输入框 `enabled` 条件严格保持
      `modelStatus == ModelLoadStatus.LOADED && !isGenerating`；
    - `applyIncomingContext(...)` 与 `clearContext()` **不受模型加载状态限制**
      ，允许用户从详情页带入上下文后先查看“当前上下文标签”，再点击加载模型并开始提问。

### 5.4 `LlamatikTestPage` 调试向 UI 组件布局

保留 [LlamatikTestPage.kt](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/ui/LlamatikTestPage.kt)
现有整体骨架与思考折叠交互，增量增加 4 个紧凑组件：

1. **顶部上下文提示条**（紧邻 `ModelControlCard` 下方，仅 `activeContext != null` 时显示）：显示
   `"当前上下文：强袭虫 · 前腿外甲（完好 / 破除外甲）"` 及 `"清除"` 按钮。
2. **消歧胶囊组**（`FlowRow`）：当存在歧义候选时在气泡内直接显示多个可点胶囊（附带分类/阵营副标签，如
   `AR-23 解放者 · 主武器` / `AR-23P 穿甲解放者 · 主武器`），点选即刻出答。
3. **权威结构化卡片区**：复用 Wiki
   现有图标与方向键渲染风格（[WikiComponents.kt](file:///c:/Users/za244/Helldiver_Trainer/composeApp/src/commonMain/kotlin/cn/antares/helldiver_trainer/ui/wiki/WikiComponents.kt)
   ），分别渲染：
    - 战备指令卡（图标 + 中文名 + 方向键箭头行）；
    - 属性/对比卡（字段名 + 双方四态展示 + 差值 + `verifiedPatch`）；
    - 部位对位/推荐卡（目标部位 + 推荐武器 + 判定徽章）；
    - 点击任意卡片触发 `onOpenWikiEntry(entryId, partId)` 跳转到 `NavRoute.RouteList.Wiki`。
4. **可折叠调试面板**（默认折叠，测试页专属）：展开后展示意图类型、实体绑定来源（显式抽取 / 上下文 /
   上轮指代）、注入给 2B 模型的 `[E1..En]` 原文与验真/降级原因，方便双端持续调参。

---

## 6. 测试矩阵、实施里程碑与高风险避坑清单

### 6.1 单元测试矩阵（`commonTest`）

| 测试文件                                    | 覆盖重点与验证断言                                                                                                                                                                                                                                                                                     |
|---------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `wiki/assistant/WikiQuestionParserTest.kt`  | 自然语言 `"飞鹰空袭怎么按"` 抽取 `hd2.stratagem.eagle_airstrike` + `DIRECTIONS`；`"机炮弹匣多少"` 抽取 `hd2.stratagem.autocannon` + `ATTRIBUTE`；`"解放者弹匣"` 触发歧义组；`"两把解放者的弹匣差多少"` 路由至 `COMPARE`（不弹消歧）；`"强袭虫"` 上下文 + `"用什么打前腿"` 绑定 `partId` 与 `RECOMMEND` |
| `wiki/assistant/WikiAssistantEngineTest.kt` | 飞鹰指令卡与仓库 `directions` 100% 一致；机炮自动读取 `weaponProfile` 弹匣与穿甲；两把解放者同配置对比计算差值；含 `unknown` 字段的战备冷却对比明确标“待核验”且不做减法；敌人部位上下文调通二期 `recommendForPart` 并产出 `[E1..En]` 证据                                                              |
| `wiki/assistant/WikiReplyVerifierTest.kt`   | 合法 `evidenceRefs` 全部通过（`VERIFIED`）；混入越界 `E9` 时过滤并标记降级（`PARTIAL_DEGRADED`）；全越界或未命中伪造命中降级为卡片（`DEGRADED_TO_CARDS`）；4K 历史裁剪保证最多保留 3 轮摘要且剔除 `<think>` 与旧证据                                                                                   |
| `viewmodel/LlamatikOutputParserTest.kt`     | 在原有测试基础上扩展 `evidenceRefs` 的完整 JSON 与流式半截数组增量解析用例                                                                                                                                                                                                                             |
| `viewmodel/LlamatikTestViewModelTest.kt`    | 使用 Fake `PromptExecutor` 注入测试：未加载模型拦截提问；加载后正常问答出卡+解释；消歧点选重答；JSON 损坏/执行抛异常时自动降级展示权威卡片；详情上下文传入与清除行为                                                                                                                                   |
| `wiki/WikiViewModelTest.kt`                 | 补充验证传入 `initialEntryId` 与 `initialPartId` 时索引就绪后自动落位详情栈与选中部位                                                                                                                                                                                                                  |

### 6.2 实施里程碑（M1–M4）

| 里程碑                                        | 交付内容                                                                                                                                         | 验收口径                                                                             |
|-----------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------|
| **M1：确定性解析与证据引擎**                  | 完成 `data/wiki/assistant/` 模型、解析器、引擎、验真与历史裁剪器                                                                                 | `commonTest` 新增解析/引擎/验真测试全部通过                                          |
| **M2：LLM 协议升级与客户端加固**              | 升级 `LlamatikTestViewModel` Schema/验真/历史裁剪；加固 `LlamatikLLMClient` JSON 分支重复保护                                                    | Fake `PromptExecutor` 单测与 `LlamatikOutputParserTest` 全绿                         |
| **M3：双向路由与 `LlamatikTestPage` 联调 UI** | 扩展 `NavRoute`、`KoinModules`、`WikiViewModel`、`WikiPage` 入口与 `LlamatikTestPage` 上下文/胶囊/卡片/调试面板                                  | 代码接入完整，无模型门禁与带参跳转逻辑清晰                                           |
| **M4：编译与全量单测回归**                    | 运行 `.\gradlew.bat :composeApp:testDesktopTest`（及 `commonTest`）、`:composeApp:compileKotlinDesktop`、`:desktopApp` 与 `:androidApp` 编译组装 | 全量单测与双端编译 0 报错（不自动实机安装），交由用户桌面/真机加载 `Qwen3.5-2B` 调优 |

**推荐的子母代理并行拆分方式**（进入编码阶段时）：

- **子代理 A（纯领域层）**：负责 M1 `data/wiki/assistant/` 全套实现及对应 `commonTest`。
- **子代理 B（AI 链路层）**：负责 M2 `LlamatikLLMClient.kt` JSON 分支加固与
  `LlamatikOutputParserTest.kt` 扩展。
- **母代理汇总整合**：待 A/B 完成后统一对接 M3（`KoinModules`、`NavRoute`、`WikiViewModel`、`WikiPage`、
  `LlamatikTestViewModel`、`LlamatikTestPage`）并执行 M4 全量回归。

### 6.3 高风险避坑清单

1. **禁止直接对整句提问调用 `WikiSearchEngine.search()`**：整句含助词与疑问词会导致 0 命中；必须先由
   `WikiQuestionParser` 基于规范化词表抽实体，再组装定向查询。
2. **严禁让 2B 模型输出 `entryId`**：长字符串 ID 极易出现漏字或拼接幻觉，模型侧一律只输出短编号
   `evidenceRefs`（`E1..E5`），其余全靠客户端通过 `evidenceRefs` 反查。
3. **不可漏掉 `LlamatikLLMClient` JSON 分支的尾部防复读**：`generateJsonStreamWithContext` 模式下
   Qwen3.5-2B 可能不输出 `<think>` 而直接在 JSON 字符串里反复复读，必须在该分支也启用尾部重复检测并保证流正确闭合。
4. **避免 `restoreState = true` 吞掉详情页带入的新上下文**：从 `WikiPage` 携带 `entryId/partId` 跳转到
   `LlamatikTestPage` 时不要传 `restoreState = true`，否则返回旧页面状态时新参数可能被忽略。
5. **警惕 `unknown` 字段诱导模型脑补数值**：由于目前 114 条战备中绝大多数冷却时间与次数为 `unknown`
   ，证据文本必须显式输出 `待核验（严禁猜测）`，并在对比逻辑中严禁将 `unknown` 当作 `0` 计算。
6. **避免模型生命周期与页面退出冲突**：`LlamatikLLMClient` 作为 Koin 单例持有本地模型实例；在
   `LlamatikTestViewModel.onCleared()` 中 **只取消当前生成流，不要 `unloadModel()`**
   （保持与现有代码一致），防止用户从测试页点击卡片跳转 `WikiPage` 再返回时被迫重新加载 1GB+ 模型文件。
