# zlibx 原生重写分阶段计划 v2.1

**改动依据**：[对 v2.0 的评审](plan-review-v2.0.md)。v2.1 只做四类修改：修掉文档内的硬矛盾、把阶段顺序改成依赖正确的顺序、拆开体量过大的阶段、把「待评估」改成「已决策或待决策（带负责人和结论期限）」。技术路线与功能范围未变。

**基线**：Kotlin + Jetpack Compose + Material 3，Android-only；minSdk 33、targetSdk 37、compileSdk 37.1；Hilt；单模块分包；Flutter 版继续维护。
**applicationId**：`io.github.minglaiyo.zlibx` —— 与 Flutter 版不同，**不能覆盖升级**，用户迁移路径 = 导出备份 → 新 App 导入。

---

## 1. 原则

1. 一阶段一个可构建、可安装、可验证的增量，不攒大改动。
2. Flutter 版是行为基准：已验证的端点、请求头、下载逻辑、OPDS/Kindle 逻辑直接移植，不重新逆向。
3. 不以「页面完成」作为完成标准。每个阶段必须同时过数据、异常、兼容性、回归。
4. 风险最高的两件事前置验证：**备份格式**、**Anna 的 Cookie 能否交给 OkHttp**。结论出来前不排后续工期。
5. 不移植已明确不要的功能（见 §5）。
6. 触发构建前请示；推代码不受限。

---

## 2. 阶段与出口标准

| # | 阶段 | 主要内容 | 出口标准 |
|---|---|---|---|
| 0 | 骨架与门禁 | Gradle/Compose/Nav/M3、Hilt、DataStore、`AppError` 分类、`docs/build-matrix.md`、CI（单测 + lint + assembleDebug） | 空壳可装可导航；CI 全绿；主题与设置重启后保持；不提交任何密钥 |
| 1 | 网络地基 | OkHttp 客户端、Cookie Jar、拦截器、超时/重试/退避、错误映射、**可配置域名**、MockWebServer 契约测试 | 超时/429/5xx/解析失败四类样本通过；换 baseUrl 不改代码；日志不含 Cookie 与令牌 |
| 2 | 搜索 | eAPI / Anna / LibGen 三源、切换、搜索历史、关键词屏蔽（标题/作者/出版社）、请求取消 | 三源各有成功/空/超时样本；连续输入不串结果；屏蔽规则有单测；历史可增删清空 |
| 3 | 详情与下载 | 详情（id + 真 hash）、下载引擎状态机、三路下载、MediaStore/SAF 落盘、断点续传、失败重试 | 搜→详→下→打开全链路；杀进程可恢复；`.part` 不残留；磁盘满/权限失效正确失败；重复请求合并 |
| 4 | 账号与会话 | Cookie 登录、资料、额度、评论、退出、会话过期重登、Cookie 加密存储 | 登录/退出/过期恢复；额度以服务端响应为准；Cookie 不出现在日志；切账号会话隔离 |
| 5 | 书架与书单 | 本地域（下载记录、阅读状态）+ 账号域（收藏、我的书单、他人书单）、分页与缓存 | 重进页面数据正确；切账号不串数据；离线有缓存与错误态；分页无重复/漏项（或已知限制记录在案） |
| 6 | 阅读器 | foliate-js + WebView、TXT→EPUB、WebView 安全边界 | 目标格式可开；旋转/进程回收/大文件不崩；`file://` 与外部 Intent 被拒 |
| 7 | 局域网与 OPDS | HTTP 服务、token 门禁、私网来源校验、二维码、OPDS 端点、`ACCESS_LOCAL_NETWORK` 适配 | 电脑扫码可取文件；OPDS 客户端可订阅；非白名单来源被拒；Android 17 权限流程正确 |
| 8 | 设置与备份 | 外观、下载设置、BiometricPrompt 应用锁、加密备份/恢复（含老备份导入） | 备份往返一致；导入失败不损库；生物识别不可用时有回退；老备份样本可导入 |
| 9 | Kindle 与应用更新 | SMTP 发送、SHA-256 + 签名证书校验、PackageInstaller 安装 | 发送成功/失败路径；篡改包拒绝安装；保留系统安装确认 |
| 10 | 稳定性与发布 | 混沌测试（杀进程/断网/磁盘满）、兼容矩阵、性能基线、签名与发布材料 | 核心路径全绿；高优问题清零或有阻断结论；Release 可装可升级（升级 = 备份迁移） |

依赖关系注意：

- 阶段 4 必须在阶段 5 之前。收藏与书单是账号数据，没有会话既拿不到也验不了「账号隔离」。
- 阶段 5 的本地域可以先落地，账号域等阶段 4 完成后再接。
- 阶段 6 与阶段 7 分开：阅读器可以独立交付，局域网服务依赖阅读器与下载目录。

---

## 3. 关键实现约束（原 v2.0 已写、这里只补结论）

### 3.1 下载执行模型

- 用户在页面点下载 = 用户发起的传输：用前台服务 `dataSync`（或 `setUserInitiated(true)` 作业）承载实时传输。
- `dataSync` 前台服务在 Android 15+ 有 24 小时累计 6 小时上限；必须实现 `Service.onTimeout()`，超时写 `PAUSED(QUOTA_EXHAUSTED)` 并 `stopSelf()`。
- WorkManager 只负责恢复调度与退避排队，不承担实时执行保证。Android 16 起前台服务派发的作业还要遵守各自配额。
- 数据库是任务状态的唯一真相；Worker 幂等；临时文件 `.part` + 原子 `rename`；`If-Range` 带 ETag；落盘前用 `StatFs` 预检空间。

### 3.2 账号隔离

- 单库多租户：所有 DAO 第一个参数是 `DataScope`（匿名域固定 `local`），SQL 由 DAO 统一拼 `owner_id`，Repository 不暴露无 scope 的查询。
- 缓存键、图片目录、下载子目录都带 scope。切账号 = 切 scope + 清内存缓存，不删库。

### 3.3 备份

- 标准 ZIP 的 AES 实现（zip4j）固定 PBKDF2-HMAC-SHA1 / 1000 次，**无法满足 60 万次**。因此 60 万次 PBKDF2 只能配自定义容器：明文头（version、kdf、iterations、salt、nonce、manifest）+ 分块 AES-256-GCM，头部作 AAD。
- 先取 Flutter 版真实备份样本，确认其容器与 KDF，再定格式；老备份必须能导入，这是硬约束。
- 恢复流程：解密到临时文件 → 校验 manifest → 全部通过后再替换数据库。

### 3.4 WebView

- `WebViewAssetLoader`（`https://appassets.androidplatform.net/assets/web-reader/`），不用 `file://`。
- `allowFileAccess=false`、`allowContentAccess=false`、`allowFileAccessFromFileURLs=false`、`allowUniversalAccessFromFileURLs=false`、`javaScriptCanOpenWindowsAutomatically=false`。
- 只给阅读器注入窄接口桥；挑战页不注入。`onReceivedSslError` 一律 `cancel()`。
- `setDataDirectorySuffix` 是进程级的；要真隔离挑战页与阅读器，得放不同进程。

---

## 4. 测试与门禁

| 层级 | 手段 | 覆盖 |
|---|---|---|
| 单元 | JUnit + coroutines-test | 错误分类、退避、解析器、状态机、UseCase |
| 契约 | MockWebServer + 录制的真实响应 | 三源搜索、下载响应头、429/5xx |
| 数据库 | Room instrumented test | DAO、Migration、scope 隔离 |
| UI | Compose UI Test | 导航、空态/错误态、关键交互 |
| 设备 | 真机 + 模拟器矩阵 | API 33 / 35 / 36 / 37（模拟器），真机 13 与 15/16 |
| 混沌 | adb 杀进程、断网、填满磁盘 | 下载恢复、`.part` 清理、失败分类 |
| 性能 | Macrobenchmark + Baseline Profile | 冷启动 P90 ≤ 1.5s，书单首屏、搜索响应 |

质量门禁：可构建 + 本阶段自动化测试通过 + 关键路径真机验证 + 已知问题记录 + 功能对照表更新 + 无未解释的高严重度崩溃/数据丢失。

---

## 5. 不移植的功能

HTML 兜底、下载前选格式、搜索结果去重、详情页「其他版本」、多段并行下载、应用内阅读器（只做 foliate-js Web 阅读器）、`MANAGE_EXTERNAL_STORAGE`、额度重置时间显示、微信读书导入、朗读 TTS、关注作者、文件格式转换、高级搜索入口。

恢复其中任何一项都必须单独提需求和验收标准，不默认纳入。

---

## 6. 风险与决策记录

| 风险/决策 | 处理方式 | 状态 |
|---|---|---|
| compileSdk 必须 ≥ targetSdk | 固定 compileSdk 37.1 / targetSdk 37 | 已决策 |
| 新 applicationId 无覆盖升级 | 迁移走备份导出/导入，阶段 8 验「备份迁移」 | 已决策 |
| 红米 Note 12 Turbo 拿不到 Android 17 | 真机验 13/15，API 37 用模拟器验行为 | 已决策 |
| 备份容器格式 | 待取 Flutter 版真实样本后定 | **待决策（阻塞阶段 8）** |
| Anna 的 Cookie 能否交给 OkHttp | 阶段 3 前做 1 天 spike，结论写 `docs/spikes/` | **待验证（阻塞阶段 3 部分范围）** |
| 域名/镜像漂移 | baseUrl 可配置 + 内置候选 + 启动探测；不做证书固定 | 已决策 |
| 后台下载受限 | dataSync 6h 上限 + `onTimeout` + WorkManager 只做恢复 | 已决策 |
| 书单 offset 分页会漏项 | 窗口整段替换 + 本地去重；已知限制写文档 | 已决策 |
| 签名证书 | 独立 keystore，只进 CI Secret，不进仓库/聊天 | 已决策 |
