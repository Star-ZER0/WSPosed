alias bm := build-manager
alias bz := build-zygisk

build-manager:
    cd manager && ./gradlew :app:assembleDebug

build-manager-release:
    cd manager && ./gradlew :app:assembleRelease

build-zygisk:
    cd zygisk && ./gradlew :module:exportModule

build: build-manager build-zygisk
    python3 tools/package.py --target all

build-release: build-manager-release build-zygisk
    python3 tools/package.py --target all

package target="all":
    python3 tools/package.py --target {{target}}

format:
    cd manager && ./gradlew spotlessApply

check-format:
    cd manager && ./gradlew spotlessCheck --no-configuration-cache

check-manager:
    cd manager && ./gradlew spotlessCheck :lint-rules:test :app:lintDebug :app:testDebugUnitTest

check-zygisk:
    cd zygisk && ./gradlew :module:check :patcher:check

check-tools:
    python3 -m unittest discover -s tools -p 'test_*.py'

check: check-tools check-manager check-zygisk

sync-translations:
    python3 tools/sync_translations.py

update-translations:
    python3 tools/sync_translations.py --update
