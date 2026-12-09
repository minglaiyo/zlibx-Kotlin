# zlibx Kotlin 原生重写计划 v2.0 评审

**评审对象**：`zlibx-Kotlin-原生重写分阶段实施计划-v2.0.md`
**对照版本**：`zlibx 原生重写分阶段计划.md`（v1）
**目标仓库**：`github.com/minglaiyo/zlibx-Kotlin`（当前为空仓库）
**已定项目决策**：`applicationId = io.github.minglaiyo.zlibx`、DI 用 Hilt
**日期**：2026-12-09

---

## 0. 总体结论

技术路线没有方向性问题：Compose + 单 Activity、Room + Paging、独立下载引擎、foliate-js 跑 WebView、Flutter 版保留做行为基准，这几条都对，而且 v2.0 相对 v1 把「页面完成 ≠ 功能完成」写清楚了，这是最有价值的一处修订。

但 v2.0 目前**不能直接照着开工**，有 4 个 P0 级问题会在阶段 0 或阶段 3 就把人卡住，其中两个是文档内部自相矛盾，两个是验收条件在当前条件下无法执行。

| 维度 | 评级 | 说明 |
|---|---|---|
| 技术选型 | 好 | 无过时或明显错配的组件；Hilt/Compose/Room/Paging 组合成熟 |
| 文档一致性 | 差 | SDK 版本表述矛盾、阶段总数对不上、v1/v2 两版并存（minSdk 29 vs 33） |
| 阶段划分 | 中 | 顺序有一处依赖倒置，阶段 5/6 体量过大，风险项没有前置 spike |
| 可验收性 | 中偏弱 | 有验收条目，但设备矩阵不可执行、缺 CI 门禁、缺契约测试样本 |
| 风险覆盖 | 中 | 覆盖了已知坑（hash、DDoS-Guard、后台限制），但漏了域名漂移等最常出事的点 |

---

## 1. P0：开工前必须改掉

### 1.1 `compileSdk` 与 `targetSdk 37` 自相矛盾

原文 §2.1：

> `compileSdk`　采用开发时可用的稳定 SDK　不要为了追新使用未经验证的预览 SDK

`targetSdk` 不可能高于 `compileSdk`，AGP 会直接报错。而且当前 Compose 已经把这个下限顶死了：

> Compose BOM `2026.11.01`（核心 1.13）要求 **Kotlin 2.2+ 和 compileSdk 37.1**。

也就是说 targetSdk 37 的前提是 compileSdk ≥ 37，Compose 最新稳定版还要求 37.1。这一行必须改成硬值，否则阶段 0 建工程时就要临场拍板，和「阶段 0 只搭骨架不拍决策」的初衷相反。

**建议改写**：

```
compileSdk  37（若采用 Compose BOM 2026.11.x，则 37.1）
targetSdk   37
minSdk      33
```

同时把「正式发布前核实 SDK 与平台政策」保留，但明确它约束的是**是否升到 38**，不是本次是否用 37。

### 1.2 阶段 3 与阶段 4 顺序倒置

阶段 3 要交付「收藏（按账号隔离）、我的书单、他人书单」，验收标准是「账号切换不串数据」；而登录在阶段 4。收藏和书单在 Z-Library 是**账号数据**，没有会话就拿不到，更无法验证隔离。

这不是排期偏好问题，是依赖倒置：阶段 3 的验收项在阶段 4 之前不可执行。

**建议顺序**：

| 新序 | 阶段 | 相对原计划 |
|---|---|---|
| 3 | 账号与会话（Cookie 登录、资料、额度、退出） | 原阶段 4 前移 |
| 4 | 书架与书单（匿名本地域 + 账号远端域） | 原阶段 3 后移，并拆出本地部分 |

如果不想动顺序，替代方案是把阶段 3 缩到**纯本地**：下载记录、阅读状态、本地书架，收藏/书单整体推到阶段 4 之后。但这样阶段 3 的验收价值会明显变低。

### 1.3 验收设备矩阵不可执行

v1 写的是「每阶段真机验证（红米 Note 12 Turbo，Android 17）」。这台机器 2023 年发布、出厂 Android 13，官方大版本更新基本到 Android 15/16 为止，**大概率拿不到 Android 17**。v2.0 改成「建立 Android 13–17 设备/模拟器验证矩阵」，方向对了，但没有给出可执行的构成。

**建议明确写死**：

- 真机：Android 13 一台（旧机）、Android 15/16 一台（主力机，即 Note 12 Turbo 的实际版本）
- 模拟器：API 33 / 35 / 36 / 37 四档，跑 Gradle Managed Devices，纳入 CI 冒烟
- Android 17 的**新行为**（本地网络权限、强制大屏适配、默认证书透明度、内存超限杀进程）只能在 API 37 模拟器 + 后续新真机上验证，写清楚「模拟器验证行为、真机验证手感」的分工

否则阶段 5（`ACCESS_LOCAL_NETWORK`）和阶段 7（兼容性）都无法结项。

### 1.4 新 `applicationId` 与「从旧版本升级」冲突

阶段 8 要求「从旧原生版本升级的数据库迁移验证」，但 §16 又要求新仓库独立 `applicationId`。两者不能同时成立：

- 同 `applicationId` + 同签名 → 可覆盖安装、可继承 `/data/data` 下的数据库，但会和 Flutter 版抢同一个包，且必须复用签名证书（与「不复用 Flutter 版 keystore」冲突）
- 不同 `applicationId` → 两个 App 并存，**没有任何数据库迁移路径**，用户数据只能走备份导出/导入

按已定的 `io.github.minglaiyo.zlibx`，实际走的是第二条。那么：

1. 阶段 8 的「升级迁移」应改为「备份导入迁移」，且必须用真实的 Flutter 版备份文件做样本
2. **备份格式兼容从阶段 6 提前为阶段 0/1 的约束**——它决定了数据模型和文件格式，不能等做到设置页才定
3. 需要在文档里明确写出「Flutter 版用户迁移路径 = 导出备份 → 新 App 导入」，这是产品级决策，不是实现细节

---

## 2. 逐阶段意见

| 阶段 | 判断 | 主要问题 | 建议 |
|---|---|---|---|
| 0 骨架 | 合理，但偏空 | 验收只有「能装能跑 CI 绿」，没有质量门禁；`downloadengine` 放包内却又说「独立模块管理」 | 加 lint / 单测 / 依赖校验到 CI；把「下载引擎接口 + 状态机骨架 + 一个 MockWebServer 跑通的假下载」放进阶段 0，风险前置 |
| 1 搜索 | 范围清楚 | 缺「域名/镜像配置」；缺三源并发与取消的具体策略；缺契约测试样本 | 见 §3.1、§4 |
| 2 详情与下载 | **风险最集中** | 详情 + 三条下载路径 + 落盘 + 分组 + 重试全塞一起；Anna 路径依赖未验证的 Cookie 交接 | 先做 2 天 spike（eAPI 下载 + Anna Cookie 交接各半天），结论出来再定阶段范围；下载引擎与 UI 分开提交 |
| 3 书架书单 | 依赖倒置 | 见 §1.2 | 前移账号 |
| 4 账号 | 合理 | `AccountEntity` 说「不明文保存密码」，但 Cookie 登录根本不存密码，表述误导 | 改成「不存储密码；仅保存会话 Cookie 与账号标识，Cookie 存 Keystore 包装的 AES-GCM」 |
| 5 Web 服务与阅读器 | **体量过大** | 局域网 HTTP 服务、OPDS、二维码、读者器、TXT→EPUB 五件事挤在一个阶段，任一件都能独立失败 | 拆成 5a 阅读器（先做，价值最高）、5b 局域网 + OPDS |
| 6 设置备份更新 | **体量过大** | 备份/恢复、Kindle SMTP、应用内更新、生物识别、随机推荐，全是独立子系统 | 拆成 6a 设置+应用锁、6b 备份、6c Kindle+更新 |
| 7 稳定性 | 合理 | 缺混沌测试（杀进程、断网、磁盘满）、缺性能基线指标 | 见 §5 |
| 8 发布 | 合理 | 受 §1.4 影响 | 改为「备份迁移验证」 |

---

## 3. 关键技术点的不同意见

### 3.1 下载引擎：WorkManager 那句话太软，等于没决策

原文 §7.3 只说「必须依据用户可见体验、后台限制和目标版本评估」，但没有给出结论。实际上 Android 15 起 `dataSync` 前台服务有硬上限：

> 应用以 Android 15+ 为目标时，`dataSync` / `mediaProcessing` 前台服务在任意 24 小时内累计最多运行 6 小时，超时回调 `Service.onTimeout()`，几秒内不 `stopSelf()` 就抛 `RemoteServiceException`。

Android 16 又加了一层：从前台服务里派发的后台作业（含 WorkManager、DownloadManager）必须遵守各自的运行时配额，只有「用户发起的数据传输作业」不受普通配额限制。

**建议直接写进文档的结论**：

1. 触发条件：用户在页面上点了下载 → 这是**用户发起的传输**，用 `JobInfo.Builder.setUserInitiated(true)`（API 34+）或前台服务 `dataSync`，不用普通 WorkManager 链
2. WorkManager 只承担两件事：进程被杀后的**恢复调度**、失败退避重试的**排队**，不承担实时执行保证
3. 实现 `Service.onTimeout()`，超时后写 `PAUSED(reason = QUOTA_EXHAUSTED)` 并停服，不要硬撑
4. 数据库是唯一真相：`DownloadTaskEntity.state` 只由状态机写，Worker 必须幂等（同 `taskId` 重复执行不产生第二份文件）
5. 临时文件用 `*.part` + 完成后原子 `rename`；`Range` 续传必须带 `If-Range`（ETag），服务端不支持 Range 就整段重下并明确告知
6. 落盘前用 `StatFs` 预检剩余空间（按 `Content-Length × 1.1`），不足直接进 `FAILED(NO_SPACE)`，不要写到一半才炸
7. 重复请求合并键：`(source, remoteBookId, format, targetDir)`，而不是随机 UUID

### 3.2 书单分页：Paging 3 + RemoteMediator 可能过度设计

远端书单如果服务端是 offset 分页、且列表顺序会变（新增/删除后重排），`RemoteMediator` 的 append-only 假设会产生重复项和分页边界错乱——这正是计划里担心的「书单缓存不完整」，但换成 Paging 3 并不能自动解决。

**建议**：

- 收藏、下载记录、阅读历史（纯本地）→ Room + Paging 3，`PagingSource` 直接查库，简单可靠
- 他人书单（远端、会重排）→ 不用 `RemoteMediator`，改为「整窗替换」：每次拉取当前窗口 N 条，写库时按 `(booklistId, remoteBookId)` upsert，页面按 `position` 排序并本地去重；滚动到窗口边界时拉下一段并替换窗口
- 稳定排序键必须落库：`BooklistItemEntity(booklistId, remoteBookId, position, updatedAt)`，主键 `(booklistId, remoteBookId)`，`position` 上建索引
- 如果服务端只能 offset 分页，就要接受「翻页期间有新书插入会漏一条」，此时用「下拉刷新重置整窗」兜底，并在文档里写明这个已知限制，而不是假装能解决

### 3.3 备份：加密 ZIP + PBKDF2 60 万次，生态里没有现成实现

这是全篇最容易返工的一处。Java/Kotlin 生态里能写 AES ZIP 的库（zip4j 等）用的是 **WinZip AES 规范：PBKDF2-HMAC-SHA1、1000 次迭代**，迭代次数不可配置。想要 60 万次，就必须放弃标准 ZIP 容器。

两条路，必须现在选一条：

| 方案 | 做法 | 代价 |
|---|---|---|
| A. 自定义容器（推荐） | 文件头明文存 `{version, kdf, iterations, salt, nonce, manifest}`，正文按 1 MiB 分块 AES-256-GCM 流式加密，块序号进 nonce，文件头做 AAD | 不能再用 zip 工具打开；需要自己写读写与版本迁移 |
| B. 标准 ZIP + 弱 KDF | 用 zip4j AES-256，接受 1000 次 PBKDF2-HMAC-SHA1 | 与「沿用现有方案 / 60 万次」不符，除非 Flutter 版本来就是这么做的 |

**但真正的约束是向后兼容**：计划要求「老备份导入必须建立真实样本回归测试」。所以第一步不是选算法，而是**把 Flutter 版真实产出的备份文件拿到手，拆开看它到底用了什么容器、什么 KDF、整包还是逐文件加密**。在拿到样本之前，任何格式设计都是猜。

另外还有两个坑要写进文档：

- 加密前先 `fsync`，恢复时先解密到临时文件并校验 manifest 的 SHA-256，全部通过后再替换数据库；不能边解边写现有库
- 超过 4 GiB 要处理 ZIP64 或分块，别到用户备份大书库时才炸

### 3.4 Anna's Archive：Cookie 交接被低估了

计划写「验证成功后的 Cookie/会话如何交给网络层，必须经过设计和测试」，但没有给出设计，也没有给它排独立验证时间。DDoS-Guard 这类挑战通常同时校验 Cookie、UA、TLS 指纹和 JS 环境，**拿到 Cookie 不等于 OkHttp 能过**。

**建议**：

1. 定一个 `WebViewSessionStore`：按 host 存 `CookieManager.getCookie(url)` 的结果 + 当时使用的 UA，网络层构造请求时成对注入（Cookie 和 UA 必须同源，混用必 403）
2. 下载前先发一次轻量探测（HEAD 或 Range: bytes=0-0），探测返回 403/挑战页就降级到 WebView 内下载，而不是让用户看着进度条卡住
3. `cf_clearance` 类 Cookie 有 TTL 且绑定 IP，文档里要写明「过期后重新走一次验证」的交互，不能默默失败
4. 这条路径单独做 spike，结论（可行/不可行/只能 WebView 下载）写进 `docs/`，再决定它在阶段 2 里占多少工作量

### 3.5 WebView 安全：方向对，缺具体开关

计划列的要求都是对的，但落到代码需要指名到 API，否则实现时容易漏：

- 用 `WebViewAssetLoader` 走 `https://appassets.androidplatform.net/assets/...` 加载 `assets/web-reader/`，不要用 `file://`
- `settings.allowFileAccess = false`、`allowContentAccess = false`、`allowFileAccessFromFileURLs = false`、`allowUniversalAccessFromFileURLs = false`、`javaScriptCanOpenWindowsAutomatically = false`
- 只注入一个窄接口的 `@JavascriptInterface` 对象，且只在阅读器 WebView 上 `addJavascriptInterface`；挑战页 WebView 不注入任何桥
- `shouldOverrideUrlLoading` 白名单 + 外部 Intent 白名单（`intent:` scheme 必须显式拒绝）
- `onReceivedSslError` 一律 `cancel()`，不提供「继续」按钮
- 挑战页与阅读器用 `WebView.setDataDirectorySuffix()` 隔离存储——注意它是**进程级**的，真要隔离得放不同进程，这一点要在文档里说清楚，否则写了等于没写

### 3.6 账号隔离：靠「记得加 where」一定会漏

计划要求「实体必须关联 accountId」，这是必要条件但不是充分条件。建议在数据层加一层强制：

- 所有 DAO 方法第一个参数是 `scope: DataScope`（`ownerId` 的 value class，匿名用户用固定常量 `"local"`），SQL 由 DAO 统一拼 `WHERE owner_id = :scope`，Repository 不暴露无 scope 的查询
- 单库多租户，不要一账号一库（迁移和事务会失控）
- 缓存键、图片缓存目录、下载子目录都带上 scope
- 换账号 = 切 `DataScope` + 清内存缓存，不做数据库删除

### 3.7 应用内更新：两个版本相关的新约束

- Android 17 默认开启证书透明度。如果更新包下载走自建/镜像域名，证书必须能过 CT 日志检查；同理，**不要给 Z-Library 镜像做证书固定（pinning）**——域名一换就全挂，这是这类 App 的常见死法
- 校验签名用 `PackageManager.getPackageArchiveInfo(path, GET_SIGNING_CERTIFICATES)` 比对当前包签名摘要，不要只校验 SHA-256；安装走 `PackageInstaller` 会话，`REQUEST_INSTALL_PACKAGES` 必须声明，且必须保留系统确认弹窗

---

## 4. 计划里没有、但一定会咬人的东西

| 缺口 | 为什么会出事 | 建议 |
|---|---|---|
| **域名/镜像漂移** | Z-Library 个人域名、Anna 镜像、LibGen 镜像都会失效或换域；计划全文没有一处提到可配置域名 | 设置里做「服务地址」配置 + 内置候选列表 + 启动探测；网络层按 source 持有 baseUrl，禁止硬编码 |
| 统一错误分类 | 只写了「统一错误类型」，没有分类法和可重试性矩阵 | 定 `AppError`：`Network(Timeout/NoRoute/Tls/Http(code)/RateLimited)`、`Parse`、`Auth(Expired/Challenge)`、`Storage(NoSpace/Permission/Conflict)`、`Cancelled`、`Unknown`；每类标注是否可重试、给什么文案 |
| 日志与诊断 | release 静默日志 = 线上问题无从下手；接第三方又要写隐私说明 | 本地环形日志（脱敏后）+ 设置页「导出诊断包」，不上传 |
| 并发与限速 | 三源同时搜、多任务同时下、封面批量加载，容易触发限流 | 搜索每源 1 并发、下载全局 2 并发、图片 6 并发；429 读 `Retry-After`，无则指数退避上限 60s |
| 大屏/折叠 | Android 17 对 `smallestWidth ≥ 600dp` 强制可调整大小、忽略方向与宽高比限制 | 阶段 0 就用 `WindowSizeClass` 搭壳，别等到发布前改布局 |
| 冷启动 | Compose 首帧在低端机上容易超 1s | 阶段 7 加 Baseline Profile + Macrobenchmark，指标写进验收（冷启动 P90 ≤ 1.5s） |
| 依赖版本策略 | v2.0 没写版本管理方式，容易各阶段各升一次 | Version Catalog + 阶段 0 产出 `docs/build-matrix.md`，记录「实际可解析」的组合与构建耗时 |
| 落盘位置 | MediaStore Downloads vs SAF 目录，决定「文件在哪、用户怎么找、卸载是否保留」 | 阶段 0 定：默认 `MediaStore.Downloads/zlibx/`，可选 SAF 目录；文件名规则 `作者 - 书名.epub`，冲突加 `(1)` |
| 时间语义 | 「下载记录按日期分组」跨时区/跨零点会错位 | 存 `completedAtEpochMs` + `zoneOffset`，分组在展示层算，不存日期字符串 |
| 搜索历史 | 没有去重与容量上限，长期使用会膨胀 | FTS4 表 + 同词条更新 `lastUsedAt`，上限 200 条，超出 LRU 淘汰 |
| 缓存清理 | 封面缓存无上限，书库大了能吃掉几个 G | 封面缓存 200 MB 上限、LRU；`AppCacheEntity` 明确 TTL |
| 许可证与分发 | foliate-js 是 MIT，需保留版权声明；GitHub Release 分发此类客户端有被下架的先例 | `docs/third-party-licenses.md`；发布渠道与风险在 `docs/` 记一笔 |

---

## 5. 建议的修订阶段表

保持「一阶段一可构建增量」的原则，按依赖重排并拆开过大阶段：

| # | 阶段 | 主要内容 | 出口标准（自动化 + 手工） |
|---|---|---|---|
| 0 | 骨架与门禁 | Gradle/Compose/Nav/M3、Hilt、DataStore、错误类型、`docs/build-matrix.md`、CI（lint + 单测 + assembleDebug） | 空壳可装可导航；CI 全绿；模拟器 API 33/37 冒烟通过 |
| 1 | 网络地基 | OkHttp 客户端、Cookie Jar、拦截器、错误分类、域名配置、MockWebServer 契约测试 | 超时/429/5xx/解析失败四类样本测试通过；换 baseUrl 不改代码 |
| 2 | 搜索 | 三源搜索、切换、历史、关键词屏蔽、取消与竞态 | 三源各有成功/空/超时样本；连续输入不串结果 |
| 3 | 详情与下载 | 详情、下载引擎状态机、eAPI/LibGen/Anna 三路、MediaStore 落盘、断点续传 | 搜→详→下→打开；杀进程可恢复；`.part` 不残留；磁盘满正确失败 |
| 4 | 账号与会话 | Cookie 登录、资料、额度、评论、退出、Cookie 加密存储 | 登录/过期/重登；额度以服务端为准；账号切换会话隔离 |
| 5 | 书架与书单 | 本地域（下载记录/阅读状态）+ 账号域（收藏/书单/他人书单）、分页与缓存 | 重进页面数据正确；切账号不串；离线有缓存与错误态 |
| 6 | 阅读器 | foliate-js + WebView、TXT→EPUB、安全边界 | 三种格式开书；旋转/回收/大文件不崩 |
| 7 | 局域网与 OPDS | HTTP 服务、token、路径穿越防护、二维码、OPDS、`ACCESS_LOCAL_NETWORK` | 电脑扫码可取文件；OPDS 客户端可订阅；非白名单来源被拒 |
| 8 | 设置与备份 | 外观、下载设置、应用锁、加密备份/恢复（含老备份导入） | 备份往返一致；导入失败不损库；生物识别回退可用 |
| 9 | Kindle 与更新 | SMTP、SHA-256 + 签名校验、PackageInstaller | 发送成功/失败；篡改包拒绝安装 |
| 10 | 稳定性与发布 | 混沌测试、兼容矩阵、性能基线、签名与发布材料 | 核心路径全绿；高优问题清零；Release 可装可升级 |

如果一定要压到 8 个阶段，把 1 并入 0、9 并入 8，但**不要**把阅读器和局域网合并，也不要把备份和更新合并。

---

## 6. 阶段 0 需要落成 ADR 的决策

| 决策 | 建议值 | 备注 |
|---|---|---|
| minSdk | 33 | 先用 Flutter 版真实安装分布验证覆盖损失，再签死 |
| compileSdk / targetSdk | 37.1 / 37 | 由 Compose BOM 2026.11.x 倒推 |
| applicationId | `io.github.minglaiyo.zlibx` | 已定；意味着不做覆盖升级，只做备份迁移 |
| DI | Hilt | 已定；注意 `@HiltWorker` + `HiltWorkerFactory` 需要自定义 `Configuration.Provider` |
| 模块化 | 单模块分包 | 已定；`downloadengine` 明确为包而非 Gradle 模块，或反之，别两头说法 |
| 备份容器 | 待定（先取 Flutter 版样本） | 决定后不可再改，涉及版本迁移 |
| 落盘位置 | MediaStore Downloads（默认）+ 可选 SAF | 影响权限申请与文件可见性 |
| WebView 隔离 | 挑战页/阅读器分进程 | 否则 `setDataDirectorySuffix` 形同虚设 |
| 域名来源 | 内置候选 + 用户可配 | 决定网络层接口形状 |

---

## 7. 可直接替换原文的段落

**§2.1 表格**

> `minSdk` **33**（Android 13）；`targetSdk` **37**（Android 17）；`compileSdk` **37.1**（Compose BOM 2026.11.x 的硬性要求）。三者同时锁定，不单独漂移；升 targetSdk 必须同时升 compileSdk 并单独提交。

**§13 阶段 3/4**

> 阶段 3 账号与会话：Cookie 登录、资料、额度、评论、退出。阶段 4 书架与书单：本地域（下载记录、阅读状态）与账号域（收藏、书单、他人书单）分开实现，账号域依赖阶段 3 的会话。

**§7.3**

> 下载执行以「用户发起的传输」为准：前台服务 `dataSync` 或 `setUserInitiated(true)` 的作业承载实时传输，WorkManager 只负责恢复调度与退避重试。必须实现 `Service.onTimeout()`，超时写 `PAUSED(QUOTA_EXHAUSTED)` 并停止前台服务。数据库是任务状态唯一真相，Worker 幂等。

---

## 8. 一句话建议

先花半天把两件事验证掉——**Flutter 版备份文件的真实格式**、**Anna 的 Cookie 能否交给 OkHttp**——这两个结论会同时改掉数据模型、阶段 2 的工作量和阶段 8 的验收方式。其余部分按 §5 的顺序推进即可。
