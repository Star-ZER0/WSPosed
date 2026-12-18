# WSPosed

本仓库合并了 WearLSPosedManager 和 Zygisk-WearLSPM，共用一套 Gradle 构建。管理器支持圆屏和方屏 Wear OS 设备。独立运行 APK 可以浏览仓库和离线说明，框架管理功能需要配套模块和兼容的 LSPosed 环境。

| 目录 | 用途 |
| --- | --- |
| `app/` | 管理器、资源和单元测试 |
| `baselineprofile/` | 启动路径的 Baseline Profile 采集测试 |
| `lint-rules/` | 管理器的 Android Lint 规则和回归测试 |
| `zygisk/module/` | 模块文件、Android 引导代码和 ZIP 打包任务 |
| `zygisk/patcher/` | 随模块分发的 `patcher.jar` |
| `zygisk/buildSrc/` | DEX 构建、APK 版本读取和校验清单生成 |

## 本地构建

`gradle/` 管理应用依赖和共享插件，`zygisk/gradle/` 管理打包工具依赖。两者共用根项目的 Gradle 设置。在根目录运行 `./gradlew wrapper` 可同步更新两份 Wrapper。

使用 JDK 21、Android SDK Platform 37.0 和 37.1、Build Tools 37.0.0。设置 `ANDROID_HOME` 或在根目录的 `local.properties` 中指定 `sdk.dir`。

在仓库根目录依次运行以下命令。

```sh
./gradlew :app:assembleDebug
./gradlew :module:packageModule -PmanagerApk=app/build/outputs/apk/debug/manager-debug.apk
```

管理器输出到 `app/build/outputs/apk/debug/manager-debug.apk`。模块输出到 `dist/WearLSPM-v<versionName>.zip`，其中的 `manager.apk` 来自上一步，模块版本名和版本号取自该 APK。

运行 `./gradlew :app:testDebugUnitTest :module:check` 检查管理器和模块。

## Baseline Profile

普通构建使用 `app/src/main/generated/baselineProfiles/baseline-prof.txt`，无需连接设备。初始规则按应用启动代码编写，覆盖 `WearApplication`、`MainActivity` 和解锁检查。

更新规则时，连接已解锁的 Android 13 或更高版本测试设备，在仓库根目录运行 `./gradlew :app:generateBaselineProfile`。`:baselineprofile` 通过 `BaselineProfileRule` 采集启动过程。审查同一目录下生成的 `baseline-prof.txt` 和 `startup-prof.txt`，随应用变更一同提交。

`:app:assembleRelease` 自动执行 `:app:verifyReleaseBaselineProfile`。检查会读取本次 APK 的 `assets/dexopt/baseline.prof` 和 `baseline.profm`，对照 DEX 解码规则。缺少应用规则、只有依赖库规则，或未包含 `MainActivity.onCreate` 时，构建失败。

## 管理器 Lint

在仓库根目录运行 `./gradlew :lint-rules:test :app:lintDebug`。检查报告位于 `app/build/reports/lint-results-debug.html`。

| 规则 | 级别 | 写法 |
| --- | --- | --- |
| `DirectHorizontalPager` | 错误 | 使用 `WearHorizontalPager`，由当前列表处理表冠滚动。 |
| `DirectWearScreenChrome` | 错误 | 使用 `WearTimeText`、`WearHorizontalPageIndicator` 和 `WearScrollIndicator` 适配圆屏与方屏。 |
| `WearPhoneComponentBoundary` | 错误 | 从 `androidx.wear.compose.material3` 导入组件。可使用 `androidx.compose.material.icons` 下的共享图标。 |
| `EmptySegmentedRow` | 警告 | 在传入 `LazySegmentedColumn` 或 `SegmentedColumn` 前过滤 `entries`，避免为隐藏项预留空行。行内可按条件切换文案和点击行为。 |

## GitHub Actions

在 GitHub Actions 中选择工作流，点击 **Run workflow** 即可手动构建 Debug 或 Release。

| 工作流 | 构建内容 |
| --- | --- |
| [Build Manager and Module](.github/workflows/build.yml) | 在同一台运行器上并行构建 Manager 和模块引擎，打包并校验内嵌 APK。推送分支时自动构建 Debug，创建 `v` 开头的标签时自动构建 Release。 |
| [Build Manager](.github/workflows/manager.yml) | 仅构建并上传 `manager-debug.apk` 或 `manager-release.apk`。 |
| [Build Zygisk](.github/workflows/zygisk.yml) | 默认打包已有的 Manager APK 并校验内容，也可生成不含 APK 的模板 ZIP。 |

单独运行 Build Zygisk 时，**Include Manager APK** 默认勾选。此工作流不会编译 Manager。

- 勾选后，**Manager APK build type** 决定下载 `manager-debug.apk` 还是 `manager-release.apk`。**Manager run ID** 留空时，工作流会使用当前分支最近上传且未过期的同类型 APK。找不到匹配的 APK 时构建失败，请先运行 Build Manager。
- 要使用指定构建的 APK，填入 Build Manager 或联合构建页面网址中 `/actions/runs/` 后面的数字，并选择与该次构建相同的类型。
- 取消勾选后，工作流会忽略构建类型和运行 ID，跳过 APK 查找和下载，生成 `WearLSPM-v<version>-template.zip`。模板无法直接安装，需先将 Manager APK 命名为 `manager.apk` 并放入 ZIP 根目录。

Release 构建需要在仓库的 Actions Secrets 中配置 `KEYSTORE_BASE64`（Base64 编码的密钥库）、`KEYSTORE_PASSWORD`、`KEY_ALIAS` 和 `KEY_PASSWORD`。工作流会先签名并验证 APK，再打包模块。本地运行 `./gradlew :app:assembleRelease` 会生成 `app/build/outputs/apk/release/manager-release-unsigned.apk`。
