#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
# Copyright (C) EmilyTsum (original Shizuka)
# Copyright (C) 2026 EomukP (AHALLE modifications)
MODDIR=${0%/*}
BB=/data/adb/ksu/bin/busybox
mkdir -p "$MODDIR/state"
if [ -f "$MODDIR/ui-lifecycle.sh" ];then "$BB" sh "$MODDIR/ui-lifecycle.sh" start;fi
# cmd and settings hand their stderr descriptor to system_server. A log under /data/adb is
# labeled system_file, which system_server cannot use (binder FAILED_TRANSACTION), and that made
# every boot activation roll back. Label the log first; `>` keeps the label.
: > "$MODDIR/state/boot-activate.log"
chcon u:object_r:shell_data_file:s0 "$MODDIR/state/boot-activate.log" 2>/dev/null || true
"$BB" setsid "$BB" sh "$MODDIR/boot-activate.sh" > "$MODDIR/state/boot-activate.log" 2>&1 < /dev/null &
# Install the companion app and open its bridge once Package Manager is up, so the app works without
# the KernelSU app and without asking for root.
# Output goes to /dev/null so no log under /data/adb is handed to system_server.
(
 n=0
 while [ "$(getprop sys.boot_completed)" != 1 ] && [ "$n" -lt 150 ];do sleep 2;n=$((n+1));done
 "$BB" sh "$MODDIR/settings.sh" --prepare
) > /dev/null 2>&1 < /dev/null &
exit 0
