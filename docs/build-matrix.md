# 构建版本矩阵

记录「实际可解析、实际构建通过」的组合，而不是「想要用的版本」。
每次升级 AGP / Kotlin / Compose BOM 都要更新本表，并附构建耗时。

## 当前基线（阶段 0）

| 组件 | 版本 | 备注 |
|---|---|---|
| JDK | 21（CI）/ 20（本地验证环境） | AGP 9 要求 17+ |
| Gradle | 9.9.3（wrapper） | |
| AGP | 9.5.3 | AGP 9 内置 Kotlin，不再 apply `org.jetbrains.kotlin.android` |
| Kotlin / KGP | 2.4.20 | 由 `org.jetbrains.kotlin.plugin.compose` 声明版本反推 |
| KSP | 2.3.15 | KSP 2.3+ 与 Kotlin 版本解耦 |
| Compose BOM | 2026.12.00 | 要求 compileSdk 37.1 |
| compileSdk / targetSdk / minSdk | 37.1 / 37 / 33 | |
| Hilt | 2.61 | KSP 编译器 |
| androidx.core | 1.19.1 | |
| activity-compose | 1.13.0 | |
| lifecycle | 2.11.1 | |
| navigation-compose | 2.10.2 | |
| datastore-preferences | 1.3.0 | |
| hilt-navigation-compose | 1.4.0 | |

## 构建耗时

| 场景 | 命令 | 耗时 |
|---|---|---|
| 冷构建（首次含依赖下载） | `./gradlew assembleDebug` | 2m04s |
| 增量构建 | `./gradlew assembleDebug` | 9s |
| 单测 | `./gradlew testDebugUnitTest` | 11s |
| Lint | `./gradlew lintDebug` | 1m07s |

## 已知约束

- `compileSdkMinor = 1` 是 AGP 9 的写法；若降级到 AGP 8.x，需要改回 `compileSdk = 37` 并确认 Compose BOM 是否仍要求 37.1。
- 升 Compose BOM 前先看它要求的 Kotlin 与 compileSdk 下限，三者要一起动。
