# Wear LSPosed Manager

本仓库合并了 WearLSPosedManager 和 Zygisk-WearLSPM，共用一套 Gradle 构建。管理器支持圆屏和方屏 Wear OS 设备。独立运行 APK 可以浏览仓库和离线说明，框架管理功能需要配套模块和兼容的 LSPosed 环境。

| 目录 | 用途 |
| --- | --- |
| `manager/` | Wear OS 管理器、资源和单元测试 |
| `zygisk/module/` | 模块文件、Android 引导代码和 ZIP 打包任务 |
| `zygisk/patcher/` | 随模块分发的 `patcher.jar` |
| `zygisk/buildSrc/` | DEX 构建、APK 版本读取和校验清单生成 |

## 本地构建

`manager/gradle/` 管理应用依赖和共享插件，`zygisk/gradle/` 管理打包工具依赖。两者共用根项目的 Gradle 设置。在根目录运行 `./gradlew wrapper` 可同步更新两份 Wrapper。

使用 JDK 21、Android SDK Platform 37.0 和 37.1、Build Tools 37.0.0。设置 `ANDROID_HOME` 或在根目录的 `local.properties` 中指定 `sdk.dir`。

在仓库根目录依次运行以下命令。

```sh
./gradlew :manager:assembleDebug
./gradlew :module:packageModule -PmanagerApk=manager/build/outputs/apk/debug/manager-debug.apk
```

管理器输出到 `manager/build/outputs/apk/debug/manager-debug.apk`。模块输出到 `dist/WearLSPM-v<versionName>.zip`，其中的 `manager.apk` 来自上一步，模块版本名和版本号取自该 APK。

运行 `./gradlew :manager:testDebugUnitTest :module:check` 检查管理器和模块。

## GitHub Actions

`Build Manager and Module` 在分支推送时构建 Debug，创建 `v` 开头的标签时构建 Release。手动运行可选择构建类型。工作流会比对模块内外的 APK，并分别上传 APK 和模块 ZIP。

Release 构建需要在仓库的 Actions Secrets 中配置 `KEYSTORE_BASE64`（Base64 编码的密钥库）、`KEYSTORE_PASSWORD`、`KEY_ALIAS` 和 `KEY_PASSWORD`。工作流会先签名并验证 APK，再打包模块。本地运行 `./gradlew :manager:assembleRelease` 会生成 `manager/build/outputs/apk/release/manager-release-unsigned.apk`。
