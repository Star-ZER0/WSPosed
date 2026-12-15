#!/system/bin/sh

# Called in the launcher's subshell after a verified cache miss.
wearlspm_generate() {
    MODDIR=$WEARLSPM_DIR
    input_key=$WEARLSPM_KEY
    command -v timeout >/dev/null 2>&1 || {
        wearlspm_log 'automatic patch generation needs the timeout command'
        exit 1
    }
    umask 022
    mkdir -p "$MODDIR/cache" || exit 1
    work=$MODDIR/cache/.work-$$
    mkdir "$work" || exit 1
    cleanup() { rm -f "$work/override.dex" "$work/daemon.sha256" \
        "$work/override.sha256" "$work/generator.log"; rmdir "$work" 2>/dev/null || :; }
    trap cleanup EXIT
    trap 'exit 1' HUP INT TERM

    wearlspm_log "generating override for daemon $WEARLSPM_DAEMON_SHA"
    if ! timeout 90 /system/bin/app_process "-Djava.class.path=$MODDIR/patcher.jar" \
        -Xnoimage-dex2oat -Xmx128m /system/bin --nice-name=wearlspm-patcher DexPatch \
        "$LSPOSED_DIR/daemon.apk" "$MODDIR/bootstrap.dex" \
        "$work/override.dex" >"$work/generator.log" 2>&1; then
        # Rename our own temporary log; do not write through an existing log symlink.
        mv -f "$work/generator.log" "$MODDIR/cache/last-error.log"
        exit 1
    fi
    # Hash the current inputs again before publishing, including on a standalone run.
    if ! wearlspm_ready || ! wearlspm_cache_path ||
        [ "$WEARLSPM_KEY" != "$input_key" ] || [ ! -s "$work/override.dex" ]; then
        printf '%s\n' 'Input changed or generator output is incomplete.' >"$work/generator.log"
        mv -f "$work/generator.log" "$MODDIR/cache/last-error.log"
        exit 1
    fi
    printf '%s\n' "$WEARLSPM_DAEMON_SHA" >"$work/daemon.sha256"
    wearlspm_hash "$work/override.dex" >"$work/override.sha256" || exit 1
    chmod 0755 "$work"
    chmod 0444 "$work/override.dex"
    chcon -R u:object_r:system_file:s0 "$work" 2>/dev/null || :

    # Publish a complete directory only. Another launch may have finished first.
    wearlspm_cache_ready && exit 0
    if [ -e "$WEARLSPM_CACHE" ]; then
        # Preserve a damaged cache for diagnosis rather than reuse any of its files.
        mv "$WEARLSPM_CACHE" "$MODDIR/cache/rejected-$WEARLSPM_KEY-$$" || exit 1
    fi
    mv "$work" "$WEARLSPM_CACHE" || exit 1
    trap - EXIT
    wearlspm_log "override ready: $WEARLSPM_KEY"
}

# Direct invocation has no verified input state to reuse.
if [ "${0##*/}" = prepare.sh ]; then
    MODDIR=${0%/*}
    . "$MODDIR/common.sh"
    [ "$MODDIR" = "$WEARLSPM_DIR" ] || exit 1
    wearlspm_ready && wearlspm_cache_path || exit 1
    wearlspm_cache_ready || wearlspm_generate
fi
