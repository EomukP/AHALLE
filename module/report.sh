#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
# Read-only facts for the app's "Save report". It prints text sections and changes nothing.
BB=/data/adb/ksu/bin/busybox
MODDIR=${0%/*}
LOG=/data/adb/ahalle/install.log
[ "$(id -u)" = 0 ] || { echo 'root is required' >&2; exit 1; }
prop() { v=$(getprop "$1" 2>/dev/null); echo "${v:-unknown}"; }
tail_of() { [ -f "$1" ] && [ ! -L "$1" ] && "$BB" tail -n "$2" "$1" || echo '(not available)'; }

echo "security patch: $(prop ro.build.version.security_patch)"
echo "chipset: $(prop ro.soc.model) ($(prop ro.board.platform))"
echo "audio HAL: $("$BB" sh "$MODDIR/hal-kind.sh" 2>/dev/null || true)"
echo "SELinux: $(getenforce 2>/dev/null || echo unknown)"
echo "A2DP offload disabled: $(prop persist.bluetooth.a2dp_offload.disabled)"
echo "root: $(/data/adb/ksud --version 2>/dev/null || echo unknown)"
echo
echo '== stock files =='
tail_of "$MODDIR/inputs.sha256" 20
echo
echo '== compat =='
"$BB" sh "$MODDIR/compat.sh" 2>/dev/null | "$BB" tail -n 1
echo
echo '== install log =='
tail_of "$LOG" 60
echo
echo '== recent logs =='
echo '-- boot-activate'
tail_of "$MODDIR/state/boot-activate.log" 15
echo '-- watchdog'
tail_of "$MODDIR/state/watchdog.log" 15
