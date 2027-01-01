# WSPosed

[![Latest Release](https://img.shields.io/github/v/release/Star-ZER0/WSPosed?color=orange&label=Download)](https://github.com/Star-ZER0/WSPosed/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Star-ZER0/WSPosed/total?color=yellow&label=Downloads)](https://github.com/Star-ZER0/WSPosed/releases)
[![Telegram](https://img.shields.io/badge/Follow-Telegram-blue.svg?logo=telegram)](https://t.me/WSPosedGroup)

面向 Wear OS 手表的 LSPosed 管理器与配套 Zygisk 寄生模块。WSPosed 仅替换管理器，不做其他操作。

- **手表原生交互**：基于 Wear Compose Material 3 构建，适配圆屏与方屏，支持表冠滚动、手势返回与页面缩放。
- **完整框架管理**：支持查看框架状态、启停模块、配置作用域（含多用户与推荐作用域）、备份与恢复（LSPosed v3 格式）、查看与导出日志、管理模块仓库与下载。
- **寄生模式接入**：配套 Zygisk 模块在开机阶段自动通过缓存的 DEX 覆盖适配 LSPosed 守护进程，并提供模块 Action 入口，无需拨号盘即可唤起管理器。
- **独立运行模式**：未安装框架或仅安装 `manager.apk` 时，仍可离线浏览说明与在线浏览模块仓库。

---

## 目录

- [环境要求](#环境要求)
- [安装与使用](#安装与使用)
- [仓库结构](#仓库结构)
- [本地构建](#本地构建)
- [测试与代码检查](#测试与代码检查)
- [Baseline Profile](#baseline-profile)
- [翻译同步](#翻译同步)
- [GitHub Actions](#github-actions)
- [提交规范与许可证](#提交规范与许可证)

---

## 环境要求

| 项目 | 要求 |
| --- | --- |
| 系统版本 | Android 9 (API 28) 及以上 Wear OS 设备 |
| Root 与框架 | 已安装并启用 **Zygisk LSPosed**（需协议兼容版本：Build 7921 / 7954 / 7971，API 102） |
| 刷入方式 | 需在系统运行状态下通过 Root 管理器刷入模块（不支持 Recovery 刷入） |

---

## 安装与使用

1. 前往 [Releases](https://github.com/Star-ZER0/WSPosed/releases/latest) 下载最新的 `WSPosed-v<version>.zip`。
2. 确认设备已安装并启用 Zygisk LSPosed，且无待处理的 LSPosed 更新或卸载操作。
3. 在 Root 管理器中刷入 `WSPosed-v<version>.zip`。刷入脚本会自动校验引擎文件（`patcher.jar`、`bootstrap.dex`）的 SHA-256 校验和，并安装内置的 `manager.apk`。
4. **重启设备**以激活模块。首次启动会自动检查并生成适配缓存。
5. 重启后可通过手表应用列表或 Root 管理器中的模块 **Action** 打开 WSPosed。

> [!TIP]
> 如需排查模块启动与缓存生成问题，可通过 ADB 查看日志：
> ```sh
> adb logcat -d -s WSPosed
> ```

---

## 仓库结构

| 目录 / 文件 | 说明 |
| --- | --- |
| `manager/` | 独立的 Wear OS 管理器 Gradle 工程（含 `.editorconfig`、Spotless、`sign.example.properties` 与 `AGENTS.md`） |
| `manager/app/` | Wear OS 管理器源码、资源（按 `protocol/`、`data/<domain>/`、`ui/{activity,navigation,viewmodel,component,screen,theme}/` 分层） |
| `manager/baselineprofile/` | 应用启动路径的 Baseline Profile 采集测试 |
| `manager/lint-rules/` | 管理器的自定义 Android Lint 规则 |
| `zygisk/` | 独立的 Zygisk 模块 Gradle 工程 |
| `zygisk/module/` | Zygisk 模块脚本、Android 引导代码与模块导出任务 |
| `zygisk/patcher/` | 随模块分发的 `patcher.jar` |
| `zygisk/buildSrc/` | DEX 构建与 `engine.sha256` 校验清单生成插件 |
| `tools/package.py` | 汇总构建产物、读取 APK 版本并打包最终 ZIP |
| `tools/sync_translations.py` | 从 `LSPosed_translations` 同步多语言文案 |
| `justfile` | 仓库根目录的统一构建、格式化与检查入口 |
| `out/` | 构建输出目录（`manager.apk`、`module/` 与最终 ZIP，不提交至 Git） |

---

## 本地构建

### 构建环境

- **JDK**：21
- **Android SDK**：Platform `37.0` 和 `37.1`、Build Tools `37.0.0`
- **Python**：3（用于打包脚本与翻译同步）
- **just**（可选）：用于通过根目录 [justfile](justfile) 一键执行构建与检查命令
- 通过环境变量 `ANDROID_HOME` 或各子工程下的 `local.properties` 中的 `sdk.dir` 指定 Android SDK 路径。

`manager/` 与 `zygisk/` 是相互独立的 Gradle 工程，构建产物分别输出至仓库根目录的 `out/manager.apk` 与 `out/module/`，互不覆盖。

### 完整构建（Manager + Zygisk 模块）

```sh
# 使用 justfile 一键构建并打包
just build

# 或手动分别构建
(cd manager && ./gradlew :app:assembleDebug)
(cd zygisk && ./gradlew :module:exportModule)
python3 tools/package.py --target all
```

- `:app:assembleDebug`：编译并将 APK 导出为 `out/manager.apk`。
- `:module:exportModule`：编译引导代码与 DEX 引擎，将模块文件、`patcher.jar`、`bootstrap.dex` 与 `engine.sha256` 导出至 `out/module/`（不打包 ZIP，也不包含 APK）。
- `python3 tools/package.py --target all`：校验引擎清单与内嵌 APK，将两者合并打包为 `out/WSPosed-v<versionName>.zip`（模块版本名与版本号自动取自 `manager.apk`）。

### 单独构建

仅构建 Manager APK：

```sh
(cd manager && ./gradlew :app:assembleDebug)
python3 tools/package.py --target manager
```

仅构建 Zygisk 模块模板（不编译或下载 Manager）：

```sh
(cd zygisk && ./gradlew :module:exportModule)
python3 tools/package.py --target zygisk
```

仅构建 Zygisk 时会生成 `out/WSPosed-v<moduleVersion>-template.zip`（版本取自 `module.prop`，不含 `manager.apk`），需手动将 `manager.apk` 补入 ZIP 根目录后方可安装。

### Release 构建与签名

复制 `manager/sign.example.properties` 为 `manager/sign.properties` 并填入签名信息（或通过 Gradle `-PKEYSTORE_FILE=...` 等参数传入），构建阶段将由 `org.lsposed.lsplugin.apksign` 自动完成签名：

```sh
(cd manager && ./gradlew :app:assembleRelease :app:verifyReleaseBaselineProfile)
(cd zygisk && ./gradlew :module:exportModule)
python3 tools/package.py --target all
```

未配置签名信息时，`:app:assembleRelease` 仍可生成未签名的 `out/manager.apk`，随后可自行使用 `apksigner` 签名再打包。版本号默认从 Git 提交数与 Tag 自动派生，也可通过 `-PVERSION_NAME=...` / `-PVERSION_CODE=...` 显式覆盖。

---

## 测试与代码检查

在仓库根目录执行 `just check`，或分别执行：

```sh
# 管理器代码格式、Lint 与单元测试
(cd manager && ./gradlew spotlessCheck :lint-rules:test :app:lintDebug :app:testDebugUnitTest)

# 自动格式化管理器 Kotlin / Gradle 代码
(cd manager && ./gradlew spotlessApply)

# Zygisk 模块与 patcher 检查
(cd zygisk && ./gradlew :module:check :patcher:check)

# 打包工具单元测试
python3 -m unittest discover -s tools -p 'test_*.py'
```

Lint HTML 报告位于 `manager/app/build/reports/lint-results-debug.html`。

### 管理器自定义 Lint 规则

| 规则 ID | 级别 | 约束说明 |
| --- | --- | --- |
| `DirectHorizontalPager` | Error | 使用 `WearHorizontalPager`，确保由当前列表正确接管表冠滚动。 |
| `DirectWearScreenChrome` | Error | 使用 `WearTimeText`、`WearHorizontalPageIndicator` 和 `WearScrollIndicator` 统一适配圆屏与方屏。 |
| `WearPhoneComponentBoundary` | Error | 仅从 `androidx.wear.compose.material3` 导入 UI 组件（允许使用 `androidx.compose.material.icons` 共享图标）。 |
| `EmptySegmentedRow` | Warning | 在传入 `LazySegmentedColumn` 或 `SegmentedColumn` 前先过滤 `entries`，避免为隐藏项预留空行。 |

---

## Baseline Profile

- **日常构建**：直接使用已提交的 `manager/app/src/main/generated/baselineProfiles/baseline-prof.txt`，无需连接设备。
- **采集更新**：连接已解锁的 Android 13+ 测试设备，在 `manager/` 目录运行：
  ```sh
  ./gradlew :app:generateBaselineProfile
  ```
  `:baselineprofile` 会通过 `BaselineProfileRule` 采集启动路径，审查同一目录下生成的 `baseline-prof.txt` 与 `startup-prof.txt` 后随应用变更一同提交。
- **Release 校验**：`:app:verifyReleaseBaselineProfile` 会解码校验 Release APK 中的 `assets/dexopt/baseline.prof` 与 `baseline.profm`，确保包含应用规则及 `MainActivity.onCreate` 启动入口。该任务由 `:app:check` 与 CI 检查 job 自动执行。

---

## 翻译同步

除手表特有文案外，管理器所有文案与多语言翻译均原样取自 [LSPosed_translations](https://github.com/LSPosed/LSPosed_translations)，映射关系维护于 `tools/translations.json`。

```sh
# 按当前锁定的 tools/translations.rev 重新生成
python3 tools/sync_translations.py

# 拉取上游最新翻译并更新 tools/translations.rev
python3 tools/sync_translations.py --update
```

> [!NOTE]
> 请勿手动编辑 `manager/app/src/main/res/values*/strings.xml`。日常构建直接使用仓库中已提交的资源文件，无需联网。

---

## GitHub Actions

仓库工作流均按职责拆分，可在 Actions 页面手动触发：

| 工作流 | 说明 |
| --- | --- |
| [Build Manager and Module](.github/workflows/build.yml) | 并行运行 Manager 构建、Zygisk 构建与检查任务，完成后汇总打包 `manager.apk` 与可刷入 ZIP；支持 `push`（按路径过滤）与 `pull_request`。 |
| [Lints Check](.github/workflows/lints-check.yml) | 在每次 `push` 与 `pull_request` 上运行 ShellCheck、CRLF 换行符检查、工具单测、Spotless 格式检查与 Manager Lint。 |
| [Release](.github/workflows/release.yml) | 推送 `v*` 标签自动触发 Release 构建并发布 GitHub Release（自动识别带 `-` 的预发布标签）。 |
| [Build Manager](.github/workflows/manager.yml) | 仅构建并检查 Manager，输出 `manager.apk`。 |
| [Build Zygisk](.github/workflows/zygisk.yml) | 仅构建 Zygisk 模块并输出模板 ZIP。 |

Release 构建需在仓库 Actions Secrets 中配置：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。

---

## 提交规范与许可证

- 贡献代码请遵循 [AGENTS.md](AGENTS.md)、[manager/AGENTS.md](manager/AGENTS.md) 与 [CONTRIBUTING.md](CONTRIBUTING.md) 中的规范。
- 交流与反馈请加入 [Telegram 群组](https://t.me/WSPosedGroup)。
- 本项目基于 [GPL-3.0](LICENSE) 许可证开源。
