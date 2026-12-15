#!/system/bin/sh

MODDIR=${0%/*}
. "$MODDIR/common.sh"

if ! wearlspm_ready; then
    printf 'Inactive: %s\n' "$WEARLSPM_ERROR"
    exit 1
fi
if ! wearlspm_cache_path || ! wearlspm_cache_ready; then
    printf 'Cache unavailable. Reboot to generate it.\n'
    if [ -s "$MODDIR/cache/last-error.log" ]; then
        printf 'Last generation failure: %s/cache/last-error.log\n' "$MODDIR"
    fi
    exit 1
fi

# Use the framework's own parasitic launch trigger, also on watches without a dialer.
printf 'Cache ready. Opening the LSPosed manager...\n'
if [ "$(getprop ro.build.version.sdk)" -ge 29 ]; then
    action=android.telephony.action.SECRET_CODE
else
    action=android.provider.Telephony.SECRET_CODE
fi
am broadcast -a "$action" -d android_secret_code://5776733 android
