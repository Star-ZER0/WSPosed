# AGENTS.md

## Purpose

This file defines architecture boundaries, UI conventions, and verification steps for coding agents working under `manager/`.

Repository-wide commit, versioning, and translation rules live in the root [AGENTS.md](../AGENTS.md).

---

## Package Layout

Application code is rooted at `org.lsposed.manager`:

- `protocol/` — Binder transport and LSPosed daemon protocol (`ManagerConnection`, `ManagerClient`, transactions). Must not depend on UI or Wear Compose.
- `data/` — Data access, persistence, networking, and models, grouped by domain:
  - `data/model/` — Immutable domain & UI state models (`FrameworkModels`, `RepositoryModels`, `ManagerModels`).
  - `data/framework/` — LSPosed framework snapshot, module metadata, optimistic scope edits.
  - `data/repository/` — LSPosed module repository client, cache, parser, and facade (`ModuleRepository`).
  - `data/download/` — Download queue, history persistence, and foreground `DownloadService`.
  - `data/io/` — Backup codec, bounded streams, APK installer, and localized error messages.
- `ui/` — Presentation layer:
  - `ui/activity/` — Activity entry points (`MainActivity`, `UserUnlockGate`). Keep `MainActivity` at `org.lsposed.manager.ui.activity.MainActivity` for manifest and Baseline Profile stability.
  - `ui/navigation/` — Typed `NavKey` destinations (`Routes.kt`) and Wear navigation display/transitions (`Navigator.kt`).
  - `ui/viewmodel/` — `ManagerViewModel`, `ManagerActions`, and focused domain action coordinators (`FrameworkCoordinator`, `LogCoordinator`, `RepositoryCoordinator`, `ExportCoordinator`).
  - `ui/component/` — Reusable Wear OS UI primitives.
  - `ui/component/markdown/` — Markdown/HTML native document renderer (`NativeDocument`, `Document*`). Keep free of `androidx.wear.*` dependencies so it stays form-factor neutral.
  - `ui/component/settings/` — Settings layout groups and widgets (`LazySegmentedColumn`, `wearChoicePage`, `WearSettingsJumpPageWidget`, `WearSettingsSwitchWidget`, `WearSettingsTextFieldWidget`).
  - `ui/screen/` — Feature screens grouped by domain (`main/`, `module/`, `scope/`, `repository/`, `download/`, `logs/`, `settings/`, `search/`).
  - `ui/theme/` — Wear Material 3 theme and appearance preferences.

Keep `org.lsposed.manager.Constants` in the root package with its exact public static methods (invoked by the LSPosed framework class loader and kept via `proguard-rules.pro`).

---

## UI & Lint Conventions

Custom Android Lint rules in `manager/lint-rules/` enforce key UI invariants:

- **`DirectHorizontalPager` (Error)**: Always use `WearHorizontalPager` from `org.lsposed.manager.ui.component`; never call `HorizontalPager` directly.
- **`DirectWearScreenChrome` (Error)**: Always use `WearTimeText`, `WearHorizontalPageIndicator`, and `WearScrollIndicator` from `org.lsposed.manager.ui.component` to handle round and square watch faces consistently.
- **`WearPhoneComponentBoundary` (Error)**: Only import Wear Material 3 UI components from `androidx.wear.compose.material3` (shared `androidx.compose.material.icons` are allowed).
- **`EmptySegmentedRow` (Warning)**: Filter `entries` before passing them to `LazySegmentedColumn` / `SegmentedColumn` so hidden rows are not reserved.

Additional conventions:

- Do not hardcode user-visible strings in Kotlin/Compose; use Android string resources via `uiStrings()` / `stringResource`.
- Do not hand-edit generated `manager/app/src/main/res/values*/strings.xml`; sync upstream strings via `python3 tools/sync_translations.py`.
- Keep dependency direction `ui/screen -> ui/viewmodel -> data -> protocol`; never make `data/` or `protocol/` depend on `ui/`.

---

## Verification Workflow

Before completing any change under `manager/`, run from `manager/`:

```sh
./gradlew spotlessCheck --no-configuration-cache
./gradlew :lint-rules:test :app:lintDebug :app:assembleDebug
```

If formatting violations occur, run `./gradlew spotlessApply`, review the diff, and re-run `spotlessCheck`. For release changes, also verify `./gradlew :app:assembleRelease :app:verifyReleaseBaselineProfile`.
