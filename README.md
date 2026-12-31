# WSPosed

[![Latest Release](https://img.shields.io/github/v/release/Star-ZER0/WSPosed?color=orange&label=Download)](https://github.com/Star-ZER0/WSPosed/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Star-ZER0/WSPosed/total?color=yellow&label=Downloads)](https://github.com/Star-ZER0/WSPosed/releases)
[![Telegram](https://img.shields.io/badge/Follow-Telegram-blue.svg?logo=telegram)](https://t.me/WSPosedGroup)

本仓库合并了 WearLSPosedManager 和 Zygisk-WearLSPM，共用一套 Gradle 构建。管理器支持圆屏和方屏 Wear OS 设备。独立运行 APK 可以浏览仓库和离线说明，框架管理功能需要配套模块和兼容的 LSPosed 环境。

| 目录 | 用途 |
| --- | --- |
| `app/` | 管理器、资源和单元测试 |
| `baselineprofile/` | 启动路径的 Baseline Profile 采集测试 |
| `lint-rules/` | 管理器的 Android Lint 规则和回归测试 |
| `zygisk/module/` | 模块文件、Android 引导代码和模块内容导出任务 |
| `zygisk/patcher/` | 随模块分发的 `patcher.jar` |
| `zygisk/buildSrc/` | DEX 构建和校验清单生成 |
| `tools/package.py` | 汇总构建产物、读取 APK 版本和最终 ZIP 打包 |
| `out/` | Manager APK、编译后的模块目录和最终 ZIP（不提交到 Git） |

## 本地构建

`gradle/` 管理应用依赖和共享插件，`zygisk/gradle/` 管理打包工具依赖。两者共用根项目的 Gradle 设置。在根目录运行 `./gradlew wrapper` 可同步更新两份 Wrapper。

使用 JDK 21、Android SDK Platform 37.0 和 37.1、Build Tools 37.0.0。设置 `ANDROID_HOME` 或在根目录的 `local.properties` 中指定 `sdk.dir`。

在仓库根目录运行以下命令。APP 与模块可以由不同进程并行构建，分别写入 `out/manager.apk` 和 `out/module/`，互不覆盖。

```sh
./gradlew :app:assembleDebug :module:exportModule
python3 tools/package.py --target all
```

`:app:assembleDebug` 将 APK 命名为 `manager.apk` 并导出到 `out/`。`:module:exportModule` 只编译引导代码和 DEX 引擎，将模块文件、`patcher.jar`、`bootstrap.dex` 和 `engine.sha256` 导出到 `out/module/`，不接收 APK，也不创建 ZIP。`python3 tools/package.py --target all` 将两者合并为 `out/WSPosed-v<versionName>.zip`，ZIP 根目录包含 `manager.apk`，其中的模块版本名和版本号取自该 APK。打包时检查引擎校验清单并验证内嵌 APK。

仅构建 Manager：

```sh
./gradlew :app:assembleDebug
python3 tools/package.py --target manager
```

仅构建 Zygisk（不会编译或下载 Manager）：

```sh
./zygisk/gradlew -p zygisk :module:exportModule
python3 tools/package.py --target zygisk
```

仅构建 Zygisk 时，最终打包步骤生成 `out/WSPosed-v<moduleVersion>-template.zip`，版本取自 `module.prop`，不包含 APK。该模板需补入 `manager.apk` 后才能安装；Gradle 本身只导出目录。两种 Gradle 入口都把模块内容写入仓库根目录的 `out/module/`。

运行 `./gradlew :app:lintDebug :app:testDebugUnitTest :lint-rules:test` 检查管理器。运行 `python3 -m unittest discover -s tools -p 'test_*.py'` 检查最终打包工具。

## Baseline Profile

普通构建使用 `app/src/main/generated/baselineProfiles/baseline-prof.txt`，无需连接设备。初始规则按应用启动代码编写，覆盖 `WearApplication`、`MainActivity` 和解锁检查。

更新规则时，连接已解锁的 Android 13 或更高版本测试设备，在仓库根目录运行 `./gradlew :app:generateBaselineProfile`。`:baselineprofile` 通过 `BaselineProfileRule` 采集启动过程。审查同一目录下生成的 `baseline-prof.txt` 和 `startup-prof.txt`，随应用变更一同提交。

`:app:verifyReleaseBaselineProfile` 检查本次 Release APK 的 `assets/dexopt/baseline.prof` 和 `baseline.profm`，对照 DEX 解码规则。缺少应用规则、只有依赖库规则，或未包含 `MainActivity.onCreate` 时，检查失败。该检查由 `:app:check` 和 Release 工作流的检查测试 job 执行，APP 构建 job 只负责产出 APK。

## 管理器 Lint

在仓库根目录运行 `./gradlew :lint-rules:test :app:lintDebug`。检查报告位于 `app/build/reports/lint-results-debug.html`。

| 规则 | 级别 | 写法 |
| --- | --- | --- |
| `DirectHorizontalPager` | 错误 | 使用 `WearHorizontalPager`，由当前列表处理表冠滚动。 |
| `DirectWearScreenChrome` | 错误 | 使用 `WearTimeText`、`WearHorizontalPageIndicator` 和 `WearScrollIndicator` 适配圆屏与方屏。 |
| `WearPhoneComponentBoundary` | 错误 | 从 `androidx.wear.compose.material3` 导入组件。可使用 `androidx.compose.material.icons` 下的共享图标。 |
| `EmptySegmentedRow` | 警告 | 在传入 `LazySegmentedColumn` 或 `SegmentedColumn` 前过滤 `entries`，避免为隐藏项预留空行。行内可按条件切换文案和点击行为。 |

## GitHub Actions

三个工作流共用 [build.yml](.github/workflows/build.yml) 的构建和打包逻辑。在 GitHub Actions 中选择工作流，点击 **Run workflow** 即可手动构建。

| 工作流 | 构建内容 |
| --- | --- |
| [Build Manager and Module](.github/workflows/build.yml) | 默认并行运行 APP 构建、Zygisk 构建、Lint 和单元测试三个 job；构建完成后，由独立打包 job 下载两份产物到 `out/`，输出 `manager.apk` 和安装 ZIP。推送分支时自动构建 Debug，创建 `v` 开头的标签时自动构建 Release。手动运行也可选择单独构建 Manager 或 Zygisk。 |
| [Build Manager](.github/workflows/manager.yml) | 跳过 Zygisk 构建 job，保留 APP 构建、检查测试和最终打包 job；输出 `manager.apk`。 |
| [Build Zygisk](.github/workflows/zygisk.yml) | 跳过 APP 构建和检查测试 job，保留 Zygisk 构建和最终打包 job；输出模板 ZIP，不再查找或下载其他构建的 APK。 |

APP、Zygisk 和检查测试 job 没有相互依赖，分别在独立运行器上执行。打包 job 只等待本次选择的构建 job 成功，检查测试在旁边独立运行，失败会使整个工作流失败，报告作为 `check-reports` 上传。中间产物以 `manager-build` 和 `zygisk-build` 传递给打包 job，最终 APK 和 ZIP 单独上传。

Release 构建需要在仓库的 Actions Secrets 中配置 `KEYSTORE_BASE64`（Base64 编码的密钥库）、`KEYSTORE_PASSWORD`、`KEY_ALIAS` 和 `KEY_PASSWORD`。APP 构建 job 在上传中间产物前签名并验证 `out/manager.apk`，打包 job 使用该已签名 APK。

本地运行 `./gradlew :app:assembleRelease` 会导出未签名的 `out/manager.apk`，需先自行签名，再运行最终打包脚本。可另行运行 `./gradlew :app:verifyReleaseBaselineProfile` 检查 Baseline Profile。
