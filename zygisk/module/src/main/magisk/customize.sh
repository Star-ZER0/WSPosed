#!/system/bin/sh

wearlspm_print_version() {
    [ -f "$2/module.prop" ] && [ ! -L "$2/module.prop" ] || return 0
    while IFS='=' read -r key value; do
        case "$key" in
            version|versionCode) ui_print "  $1 $key=$value" ;;
        esac
    done < "$2/module.prop"
}

wearlspm_print_size() {
    size=$(stat -c %s "$1" 2>/dev/null) || size=unknown
    ui_print "  ${1##*/} ($size bytes)"
}

ui_print '- [1/6] Checking Android environment'
ui_print "  Boot mode=$BOOTMODE, API=$API, arch=${ARCH:-unknown}, 64-bit=${IS64BIT:-unknown}"
ui_print "  Installer Magisk API=${MAGISK_VER_CODE:-unknown}"
[ "$BOOTMODE" = true ] || abort '! Install from your root manager while Android is running.'
[ "$API" -ge 28 ] || abort '! Android 9 or newer is required.'

# Magisk owns extraction. Confine every permission change to this module's
# staging/active directory; refuse symlinks instead of changing their targets.
ui_print '- [2/6] Checking extracted module and paths'
ui_print "  Module directory=$MODPATH"
case "$MODPATH" in
    /data/adb/modules_update/zygisk_wearlspm|/data/adb/modules/zygisk_wearlspm) ;;
    *) abort '! Unexpected module installation path.' ;;
esac
[ "$(readlink -f "$MODPATH")" = "$MODPATH" ] || abort '! Redirected module installation path.'
[ -z "$(find "$MODPATH" -type l -print -quit)" ] || abort '! Module files must not be symlinks.'
ui_print '  Module path verified, no symbolic links found'
wearlspm_print_version WearLSPM "$MODPATH"

ui_print '- [3/6] Checking Zygisk LSPosed'
LSPOSED_DIR=/data/adb/modules/zygisk_lsposed
ui_print "  LSPosed directory=$LSPOSED_DIR"
[ "$(readlink -f "$LSPOSED_DIR")" = "$LSPOSED_DIR" ] || abort '! Redirected LSPosed module path.'
wearlspm_print_version LSPosed "$LSPOSED_DIR"
[ -f "$LSPOSED_DIR/lspd" ] && [ ! -L "$LSPOSED_DIR/lspd" ] \
    || abort '! LSPosed launcher is missing or redirected.'
wearlspm_print_size "$LSPOSED_DIR/lspd"
[ ! -L "$LSPOSED_DIR/daemon.apk" ] || abort '! Redirected LSPosed daemon path.'
[ -s "$LSPOSED_DIR/daemon.apk" ] || abort '! Install and enable Zygisk LSPosed first.'
wearlspm_print_size "$LSPOSED_DIR/daemon.apk"
[ ! -e "$LSPOSED_DIR/disable" ] || abort '! Enable LSPosed first.'
[ ! -e "$LSPOSED_DIR/remove" ] || abort '! LSPosed is pending removal.'
[ ! -e /data/adb/modules_update/zygisk_lsposed ] || abort '! Reboot to finish the pending LSPosed update first.'
ui_print '  LSPosed enabled, no pending update or removal'

ui_print '- [4/6] Checking bundled manager and engine files'
[ -s "$MODPATH/manager.apk" ] || abort '! Bundle your manager.apk in the module ZIP root.'
wearlspm_print_size "$MODPATH/manager.apk"
wearlspm_print_size "$MODPATH/patcher.jar"
wearlspm_print_size "$MODPATH/bootstrap.dex"
ui_print '  Verifying both engine files against engine.sha256'
# Use the same closed checksum manifest rules at installation and every boot.
. "$MODPATH/common.sh"
WEARLSPM_DIR=$MODPATH
wearlspm_engine_ready \
    || abort '! Patcher or bootstrap checksum mismatch. Rebuild the module.'
ui_print "  Verified patcher.jar SHA-256=$WEARLSPM_PATCHER_SHA"
ui_print "  Verified bootstrap.dex SHA-256=$WEARLSPM_BOOTSTRAP_SHA"

ui_print '- [5/6] Applying module permissions'
ui_print '  Owner=0:0, directories=0755, files=0644'
set_perm_recursive "$MODPATH" 0 0 0755 0644
for script in post-fs-data.sh app_process prepare.sh action.sh; do
    ui_print "  $script mode=0755"
    set_perm "$MODPATH/$script" 0 0 0755
done
ui_print '  patcher.jar and bootstrap.dex mode=0444'
chmod 0444 "$MODPATH/patcher.jar" "$MODPATH/bootstrap.dex"

ui_print '- [6/6] Installing or updating the bundled manager'
# -r also handles a fresh install and keeps app data on replacement.
ui_print "  pm install -r $MODPATH/manager.apk"
pm_status=0
pm_output=$(pm install -r "$MODPATH/manager.apk" 2>&1) || pm_status=$?
pm_result=
while IFS= read -r line; do
    [ -z "$line" ] || ui_print "  pm> $line"
    case "$line" in
        Success|Failure*|Error:*) pm_result=$line ;;
    esac
done <<EOF
$pm_output
EOF
ui_print "  PackageManager exit code=$pm_status"
if [ "$pm_status" -ne 0 ] || [ "$pm_result" != Success ]; then
    abort '! Failed to install or update manager.apk. Check the PackageManager output above.'
fi
ui_print '- Manager installed. Reboot to activate WearLSPM.'
ui_print '- First startup checks the cache and generates it if needed.'
ui_print '- After reboot use the module action to open the manager.'
ui_print '- Startup diagnostics: logcat -d -s WearLSPM'
