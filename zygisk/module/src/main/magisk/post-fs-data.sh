#!/system/bin/sh

MODDIR=${0%/*}
. "$MODDIR/common.sh"
[ "$MODDIR" = "$WEARLSPM_DIR" ] || exit 0

# Check paths now. The launcher verifies the engine before its first use.
if ! wearlspm_preflight; then
    wearlspm_log "inactive: $WEARLSPM_ERROR"
    exit 0
fi

bridge=$WEARLSPM_DIR/app_process
if grep -Fq "$bridge" "$LSPOSED_DIR/lspd"; then
    wearlspm_log 'launcher bridge is already mounted'
    exit 0
fi

# Keep the currently installed launcher's flags and shell logic. Only redirect
# its single literal app_process invocation; do not execute it at boot here.
if [ "$(grep -o '/system/bin/app_process' "$LSPOSED_DIR/lspd" | wc -l)" -ne 1 ] ||
    ! grep -q '^[[:space:]]*exec[[:space:]][[:space:]]*/system/bin/app_process[[:space:]]' "$LSPOSED_DIR/lspd"; then
    wearlspm_log 'inactive: unrecognized lspd app_process invocation'
    exit 0
fi
mkdir -p "$MODDIR/cache" || exit 0
launcher=$MODDIR/cache/lspd
[ ! -L "$launcher.new" ] && [ ! -e "$launcher.new" ] || {
    wearlspm_log 'inactive: stale or redirected launcher staging file'
    exit 0
}
sed "s|/system/bin/app_process|$bridge|" "$LSPOSED_DIR/lspd" >"$launcher.new" || exit 0
sh -n "$launcher.new" || exit 0
chmod 0755 "$launcher.new" || exit 0
chcon u:object_r:system_file:s0 "$launcher.new" 2>/dev/null || :
mv "$launcher.new" "$launcher" || exit 0

if mount -o bind "$launcher" "$LSPOSED_DIR/lspd"; then
    wearlspm_log 'launcher bridge mounted; automatic patching will run when LSPosed starts'
else
    wearlspm_log 'inactive: could not bind the lspd launcher'
fi

