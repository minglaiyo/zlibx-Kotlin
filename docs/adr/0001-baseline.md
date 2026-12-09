# ADR 0001：项目基线

- 状态：已接受
- 日期：2026-12-10
- 相关：[计划 v2.1](../../docs/plan.md)

## 背景

Flutter 版 zlibx 已可用，但阅读器与下载链路在 Flutter 侧受插件与 WebView 集成方式限制，决定用 Kotlin 原生重写作为并行客户端。本 ADR 只记录会被后续阶段视为「不可随意推翻」的基线决策。

## 决策

| 项 | 决策 | 理由 | 被否决的选项 |
|---|---|---|---|
| 语言/UI | Kotlin + Jetpack Compose，单 Activity | 与 Flutter 版行为对齐成本最低；Compose 的 Compose UI Test 能覆盖导航与状态 | 多 Activity（返回栈与状态恢复更碎）；KMP（收益与风险不匹配） |
| minSdk | 33（Android 13） | 放弃 10–12L 的兼容分支，减少 MediaStore/SAF 与权限分支；实际覆盖率需用 Flutter 版安装分布复核 | 29（分支成本高）；31（收益不足以抵消测试矩阵成本） |
| compileSdk / targetSdk | 37.1 / 37 | Compose BOM 2026.11+ 硬性要求 compileSdk 37.1；targetSdk 不能高于 compileSdk | targetSdk 36（无法验证 Android 17 行为） |
| applicationId | `io.github.minglaiyo.zlibx` | 与 Flutter 版并存，互不干扰 | 复用 Flutter 包名（必须复用其签名，破坏「新仓库独立签名」原则） |
| 用户迁移 | 备份导出 → 新 App 导入 | 不同 applicationId 没有 `/data/data` 迁移路径 | 覆盖安装（需同包名同签名） |
| DI | Hilt | 官方方案，Compose/WorkManager 集成成熟；`@HiltWorker` 与 `HiltWorkerFactory` 可直接用于下载引擎 | Koin（运行期才报错）；手写容器（阶段 4 后会失控） |
| 模块化 | 单模块分包 | 阶段 0 拆 Gradle 模块只会拖慢构建、增加空模块 | 多模块（等到构建时间成为瓶颈再拆） |
| 设置存储 | DataStore Preferences | 结构化程度够用，写入原子 | SharedPreferences（无 Flow、易漏 `apply`） |
| 错误模型 | `AppError` 分类 + `AppResult` | UI 只消费分类，不解析异常字符串；可重试性由类型决定 | 直接抛异常（UI 层会散落 try/catch）；`kotlin.Result`（失败侧无分类） |
| 备份容器 | 未定（阻塞阶段 8） | 需要 Flutter 版真实样本才能定；标准 ZIP 的 AES 无法配置 60 万次 PBKDF2 | 直接沿用「加密 ZIP」表述（实现层面不存在这样的现成库） |

## 后果

- 所有阶段必须能通过 `testDebugUnitTest` + `lintDebug` + `assembleDebug`；CI 与本地命令一致。
- 任何 `targetSdk` 提升必须单独提交，并同时提升 `compileSdk`。
- 不提交 `local.properties`、keystore、`keystore.properties`；发布签名只经 CI Secret 注入。
- 新增依赖必须写入 `gradle/libs.versions.toml` 与 `docs/build-matrix.md`，不允许在模块内写死版本号。
