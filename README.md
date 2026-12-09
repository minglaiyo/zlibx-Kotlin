# zlibx（Kotlin 原生版）

zlibx 的 Android 原生重写，Kotlin + Jetpack Compose + Material 3。
与 Flutter 版**分仓库**并行：Flutter 版继续维护，原生版按阶段追平后再决定去留。

- 当前阶段：**阶段 0（骨架与门禁）**
- `applicationId`：`io.github.minglaiyo.zlibx`（与 Flutter 版不同，不能覆盖安装）
- 技术基线：minSdk 33 / targetSdk 37 / compileSdk 37.1，Hilt，单模块分包

## 构建

```bash
# 需要 JDK 17+（CI 用 21）与 Android SDK Platform 37.1
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

## 文档

| 文档 | 内容 |
|---|---|
| [docs/plan.md](docs/plan.md) | 修订后的分阶段计划（v2.1），阶段顺序与出口标准 |
| [docs/plan-review-v2.0.md](docs/plan-review-v2.0.md) | 对 v2.0 计划的评审：问题清单与修改理由 |
| [docs/adr/0001-baseline.md](docs/adr/0001-baseline.md) | 项目基线决策记录 |
| [docs/build-matrix.md](docs/build-matrix.md) | 实际可解析的版本组合与构建耗时 |

## 目录

```text
app/src/main/java/io/github/minglaiyo/zlibx/
  app/                # Application、入口、导航
  core/common/        # AppError / AppResult / Backoff
  core/datastore/     # DataStore 设置
  core/designsystem/  # Material 3 主题与通用组件
  feature/search/     # 占位（阶段 2）
  feature/library/    # 占位（阶段 4）
  feature/settings/   # 主题、动态取色、仅 Wi-Fi 下载
```

## 约定

- 触发构建前先确认；推代码不受限。
- 不提交签名密钥、`local.properties`、keystore 凭据。
- 每个阶段的完成标准是「CI 绿 + 真机/模拟器验证 + 文档更新」，不是「页面画完」。
