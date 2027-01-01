# WSPosed

一个面向 Wear OS 的 [LSPosed](https://github.com/LSPosed/LSPosed) 管理器与配套 Zygisk 寄生模块。

[![最新发行](https://img.shields.io/github/v/release/Star-ZER0/WSPosed?color=orange&label=Release&logo=github)](https://github.com/Star-ZER0/WSPosed/releases/latest)
[![最新 CI 构建（nightly.link）](https://img.shields.io/badge/nightly.link-%E6%9C%80%E6%96%B0%20CI%20%E6%9E%84%E5%BB%BA-800080)](https://nightly.link/Star-ZER0/WSPosed/workflows/build/main)
[![下载量](https://img.shields.io/github/downloads/Star-ZER0/WSPosed/total?color=yellow&label=Downloads)](https://github.com/Star-ZER0/WSPosed/releases)
[![群组](https://img.shields.io/badge/Follow-Telegram-blue.svg?logo=telegram)](https://t.me/WSPosedGroup)
[![License: GPL v3](https://img.shields.io/github/license/Star-ZER0/WSPosed?logo=gnu)](LICENSE)

## 特性

1. 基于 Wear Compose Material 3 的手表界面，适配圆屏与方屏。
2. 完整的 LSPosed 管理功能。
3. 配套 Zygisk 模块在开机阶段自动通过 DEX 缓存寄生接入 LSPosed。

## 兼容状态

- 支持 Android 9 (API 28) 及以上的 Wear OS 设备。
- 需要已安装并启用 Zygisk LSPosed（协议兼容版本：Build 7921 / 7954 / 7971，API 102）。

## 安装与使用

1. 前往 [Releases](https://github.com/Star-ZER0/WSPosed/releases/latest) 下载最新的 `WSPosed-v<version>.zip`。
2. 确认设备已安装并启用 Zygisk LSPosed。
3. 在 Root 管理器中刷入压缩包并重启设备。
4. 重启后通过手表应用列表或模块 Action 打开 WSPosed。

## 参与翻译

除手表专用文案外，WSPosed 的翻译全部取自 [LSPosed_translations](https://github.com/LSPosed/LSPosed_translations)。如需补充或修正通用翻译，请前往上游仓库提交。

## 许可证

本项目基于 [GPL-3.0](LICENSE) 许可证开源。

## 鸣谢

- [LSPosed](https://github.com/LSPosed/LSPosed)：上游框架与协议。
- [LSPosed_translations](https://github.com/LSPosed/LSPosed_translations)：多语言翻译来源。
