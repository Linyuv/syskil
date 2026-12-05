#!/system/bin/sh
# Syskil module hook. The per-app enforcement happens inside the target
# process through the Xposed framework; this script only leaves a breadcrumb
# so the module shows up in `logcat -s Syskil*` right after boot.
MODDIR=${0%/*}
( sleep 30; log -t Syskil "module loaded: ${MODDIR}" ) &
