#!/system/bin/sh

WEARLSPM_DIR=/data/adb/modules/zygisk_wearlspm
LSPOSED_DIR=/data/adb/modules/zygisk_lsposed

wearlspm_log() {
    log -p i -t WearLSPM "$*" 2>/dev/null || :
}

wearlspm_hash() {
    digest=$(sha256sum "$@" 2>/dev/null) || return 1
    digest=${digest%% *}
    [ ${#digest} -eq 64 ] && printf '%s\n' "$digest"
}

wearlspm_preflight() {
    WEARLSPM_ERROR=
    if ! wearlspm_paths_ready; then
        WEARLSPM_ERROR='module paths are missing, redirected or not regular files'
    elif [ -e "$WEARLSPM_DIR/disable" ] || [ -e "$WEARLSPM_DIR/remove" ]; then
        WEARLSPM_ERROR='WearLSPM is disabled or pending removal'
    elif [ -e "$LSPOSED_DIR/disable" ] || [ -e "$LSPOSED_DIR/remove" ]; then
        WEARLSPM_ERROR='LSPosed is disabled or pending removal'
    elif [ ! -s "$WEARLSPM_DIR/manager.apk" ]; then
        WEARLSPM_ERROR="missing $WEARLSPM_DIR/manager.apk"
    elif [ ! -s "$LSPOSED_DIR/daemon.apk" ]; then
        WEARLSPM_ERROR='daemon.apk is missing'
    fi
    [ -z "$WEARLSPM_ERROR" ]
}

wearlspm_ready() {
    wearlspm_preflight || return 1
    if ! wearlspm_engine_ready; then
        WEARLSPM_ERROR='patcher or bootstrap checksum mismatch'
        return 1
    fi
}

# Refuse redirected module roots and files before writing caches, changing file
# labels or mounting the launcher. Nothing may resolve to a system/config path.
wearlspm_paths_ready() {
    for directory in "$WEARLSPM_DIR" "$LSPOSED_DIR"; do
        [ -d "$directory" ] && [ "$(readlink -f "$directory")" = "$directory" ] || return 1
    done
    for file in "$WEARLSPM_DIR/manager.apk" "$WEARLSPM_DIR/patcher.jar" \
        "$WEARLSPM_DIR/bootstrap.dex" "$WEARLSPM_DIR/engine.sha256" \
        "$WEARLSPM_DIR/common.sh" "$WEARLSPM_DIR/app_process" \
        "$WEARLSPM_DIR/prepare.sh" "$LSPOSED_DIR/daemon.apk" "$LSPOSED_DIR/lspd"; do
        [ -f "$file" ] && [ ! -L "$file" ] || return 1
    done
    [ ! -L "$WEARLSPM_DIR/cache" ] || return 1
    [ ! -e "$WEARLSPM_DIR/cache" ] || [ -d "$WEARLSPM_DIR/cache" ]
}

wearlspm_engine_ready() {
    # Hash only the two fixed paths and compare the entire manifest byte for byte.
    engine_sums=$(sha256sum "$WEARLSPM_DIR/patcher.jar" "$WEARLSPM_DIR/bootstrap.dex" 2>/dev/null) || return 1
    {
        read -r WEARLSPM_PATCHER_SHA engine_file &&
            read -r WEARLSPM_BOOTSTRAP_SHA engine_file
    } <<EOF || return 1
$engine_sums
EOF
    [ ${#WEARLSPM_PATCHER_SHA} -eq 64 ] && [ ${#WEARLSPM_BOOTSTRAP_SHA} -eq 64 ] || return 1
    printf '%s  patcher.jar\n%s  bootstrap.dex\n' "$WEARLSPM_PATCHER_SHA" "$WEARLSPM_BOOTSTRAP_SHA" |
        cmp -s "$WEARLSPM_DIR/engine.sha256" -
}

# Reuse the engine digests just verified by wearlspm_ready.
wearlspm_cache_path() {
    WEARLSPM_DAEMON_SHA=$(wearlspm_hash "$LSPOSED_DIR/daemon.apk") || return 1
    WEARLSPM_KEY=$(printf '%s\n' "$WEARLSPM_DAEMON_SHA" \
        "$WEARLSPM_PATCHER_SHA" "$WEARLSPM_BOOTSTRAP_SHA" | wearlspm_hash) || return 1
    WEARLSPM_CACHE=$WEARLSPM_DIR/cache/$WEARLSPM_KEY
}

wearlspm_cache_ready() {
    [ ! -L "$WEARLSPM_CACHE" ] &&
        [ ! -L "$WEARLSPM_CACHE/override.dex" ] &&
        [ ! -L "$WEARLSPM_CACHE/daemon.sha256" ] &&
        [ ! -L "$WEARLSPM_CACHE/override.sha256" ] &&
        [ -s "$WEARLSPM_CACHE/override.dex" ] &&
        [ "$(cat "$WEARLSPM_CACHE/daemon.sha256" 2>/dev/null)" = "$WEARLSPM_DAEMON_SHA" ] &&
        override_sha=$(wearlspm_hash "$WEARLSPM_CACHE/override.dex") &&
        [ "$override_sha" = "$(cat "$WEARLSPM_CACHE/override.sha256" 2>/dev/null)" ]
}

