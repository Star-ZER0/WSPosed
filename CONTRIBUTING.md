# Contributing to WSPosed

Thank you for contributing to WSPosed!

## Translations

Except for Wear OS-specific copy, all application strings and translations come verbatim from [LSPosed_translations](https://github.com/LSPosed/LSPosed_translations).

- Do not manually edit generated `manager/app/src/main/res/values*/strings.xml` files.
- Maintain local-to-upstream string key mappings in `tools/translations.json`.
- Run `python3 tools/sync_translations.py --update` to refresh upstream strings and commit `tools/translations.rev` together with the generated resources.

## Reporting Bugs

Before opening an issue:

- Confirm you are testing on the latest CI or release build.
- Choose the appropriate issue template and check for duplicates.
- Include your device model, Wear OS version, LSPosed build, and Root solution.
- Attach exported manager logs or `adb logcat -d -s WSPosed` output.

## Pull Requests & Code Style

- Follow the Atomic Commit, Conventional Commits (English commit messages), and Semantic Versioning rules in [AGENTS.md](AGENTS.md).
- Follow the Manager architecture and UI conventions in [manager/AGENTS.md](manager/AGENTS.md).
- Before opening a PR, verify formatting, Lint, and builds:
  ```sh
  cd manager && ./gradlew spotlessCheck :lint-rules:test :app:lintDebug :app:assembleDebug
  cd ../zygisk && ./gradlew :module:check :patcher:check :module:exportModule
  python3 -m unittest discover -s tools -p 'test_*.py'
  ```
