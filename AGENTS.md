# 提交与版本规范

## 以 Atomic Commit 划分变更

每个提交只解决一个问题或实现一项功能，确保可以独立审查和回滚。将直接相关的代码、测试和文档放在同一提交中，将无关的重构、格式调整或其他功能拆成独立提交。

## 以 Conventional Commits 描述变更

提交信息必须使用英文撰写，包括标题和正文。标题必须使用 `变更类型(作用域): 提交信息` 格式。使用英文半角括号和冒号，冒号后留一个空格。

变更类型如 `init`、`fix`、`feat` 等。提交信息应简要说明本次变更。

作用域尽量细分到 `manager` 或 `zygisk` 下一级，采用 `模块/子模块` 格式。UI 相关变更统一使用 `manager/ui`。跨多个子模块的变更可使用 `manager` 或 `zygisk`，项目级变更使用 `all`。

破坏性变更在作用域后的冒号前加 `!`，或在提交信息末尾使用 `BREAKING CHANGE: ` 说明不兼容之处。

### 示例

- `init(all): First version`
- `fix(manager/ui): Prevent an out-of-bounds page index when the framework disconnects`
- `fix(manager/data): Preserve cached modules when a refresh fails`
- `feat(zygisk/build): Support building a template without the Manager APK`

## 版本号遵循 Semantic Versioning

版本号采用 `MAJOR.MINOR.PATCH`（主版本号.次版本号.修订号）。从 `1.0.0` 起，按本次发布对公共接口影响最大的一项变更确定递增级别。

- `MAJOR`：引入不向后兼容的变更，例如 `1.2.3` → `2.0.0`。
- `MINOR`：新增向后兼容的功能或将公共接口标记为弃用，例如 `1.2.3` → `1.3.0`。
- `PATCH`：仅修复问题且保持向后兼容，例如 `1.2.3` → `1.2.4`。

`0.y.z` 表示初始开发阶段，公共接口尚未稳定。

## 应用文案与翻译

除手表特有的文案外，APP 的所有文案及翻译必须原样取自 [LSPosed_translations](https://github.com/LSPosed/LSPosed_translations)，不得自行修改、缩写或重译。缺少通用文案时应先在上游补充。手表专用文案单独维护在 `manager/src/main/res/values*/wear_strings.xml`。

在 `tools/translations.json` 中维护本地资源名到上游资源名的映射。运行 `python3 tools/sync_translations.py --update` 同步上游，审查并一同提交 `tools/translations.rev` 和生成的 `mobile_strings.xml`。不带参数时按已固定的提交重新生成。禁止手动编辑生成文件。正常构建使用已提交的资源，无需联网同步。
