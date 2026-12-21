#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
# One attempt per stable host framework session, only for a heard/verified payload.
set -eu
MODDIR=${0%/*}
BB=/data/adb/ksu/bin/busybox
STATE="$MODDIR/state"
. "$MODDIR/lib/runtime.sh"
mkdir -p "$STATE"
[ ! -f "$MODDIR/disable" ] && [ ! -f "$MODDIR/remove" ] && [ ! -f "$MODDIR/.no-auto" ] || exit 0
# Runs at boot only after the owner enabled it in the app (apply.sh writes this marker; disable removes it).
[ -f "$MODDIR/proofs/verified-payloads.sha256" ] || { echo "Not enabled by the user; skipped";exit 0; }
# The decision outlives module updates: bind the marker to the payloads that are installed now.
if ! "$BB" cmp -s "$MODDIR/payloads.sha256" "$MODDIR/proofs/verified-payloads.sha256";then
 cp "$MODDIR/payloads.sha256" "$MODDIR/proofs/verified-payloads.sha256.tmp" && mv -f "$MODDIR/proofs/verified-payloads.sha256.tmp" "$MODDIR/proofs/verified-payloads.sha256" || exit 1
fi
boot=$(cat /proc/sys/kernel/random/boot_id)
lock="$STATE/boot-worker.$boot"
if ! mkdir "$lock" 2>/dev/null;then
 if [ -s "$lock/pid" ] && ! kill -0 "$(cat "$lock/pid")" 2>/dev/null;then
  rm -f "$lock/pid";rmdir "$lock" || exit 0;mkdir "$lock" || exit 0
 else exit 0;fi
fi
echo $$ > "$lock/pid"
trap 'rm -f "$lock/pid";rmdir "$lock" 2>/dev/null || true' EXIT
# DFRoot can call late-load before its soft reboot. Wait for a stable framework.
last='';stable=0;elapsed=0;ready=0
while [ "$elapsed" -lt 180 ];do
 [ ! -f "$MODDIR/disable" ] && [ ! -f "$MODDIR/remove" ] && [ ! -f "$MODDIR/.no-auto" ] || exit 0
 z=$(host_zygote);bt=$(host_bt)
 if [ "$(getprop sys.boot_completed)" = 1 ] && [ -n "$z" ] && [ -n "$bt" ] && start=$(process_start "$z");then
  session="$boot:$z:$start"
  if [ "$session" = "$last" ];then stable=$((stable+5));else last=$session;stable=0;fi
  if [ "$stable" -ge 20 ];then ready=1;break;fi
 else stable=0;last='';fi
 sleep 5;elapsed=$((elapsed+5))
done
[ "$ready" = 1 ] || { echo 'No stable Bluetooth-enabled host session; skipped';exit 0; }
# KernelSU can start service scripts in init's bootstrap mount namespace, where non-bootstrap
# APEXes such as com.android.bt are absent. After boot, init (pid 1) holds the default namespace.
NS=
if [ ! -e /apex/com.android.bt ] && [ -e /proc/1/root/apex/com.android.bt ];then
 NS="$BB nsenter -t 1 -m --"
 echo 'Running lifecycle commands in the default mount namespace'
fi
if [ -f "$STATE/active" ] && [ -f "$STATE/bt.pid" ] && [ "$(cat "$STATE/bt.pid")" = "$bt" ];then
 if [ -e "$STATE/experiment-unverified" ];then
  echo 'Device experiment verification pending; automatic rollback remains armed.'
  exit 0
 fi
 if $NS "$BB" sh "$MODDIR/control.sh" keep-verified;then exit 0;fi
fi
if [ "${1:-}" != manual ] && [ -f "$STATE/boot-attempt" ] && [ "$(cat "$STATE/boot-attempt")" = "$session" ];then
 echo 'Already attempted this framework session; skipped';exit 0
fi
echo "$session" > "$STATE/boot-attempt"
# A module update installed over an active one leaves its old mounts until reboot; drop them first.
$NS "$BB" sh "$MODDIR/control.sh" drop-stale >/dev/null 2>&1 || true
# Generic package: a firmware update changes the stock files the patched ones were made from.
# Make them again from the new stock files (only while nothing is mounted in this boot; the active
# marker of an earlier boot is stale), or stay stock.
if [ -s "$MODDIR/generic/tools.jar" ] && ! { [ -f "$STATE/active" ] && [ -f "$STATE/bt.pid" ] && [ "$(cat "$STATE/bt.pid")" = "$bt" ]; } && ! $NS "$BB" sh "$MODDIR/control.sh" inputs-match >/dev/null 2>&1;then
 echo 'Stock files changed since the patched files were made; making them again'
 if $NS "$BB" sh "$MODDIR/generate.sh" "$MODDIR" "$MODDIR";then
  rm -f "$STATE/regen-failed"
  cp "$MODDIR/payloads.sha256" "$MODDIR/proofs/verified-payloads.sha256.tmp" && mv -f "$MODDIR/proofs/verified-payloads.sha256.tmp" "$MODDIR/proofs/verified-payloads.sha256" || exit 1
 else
  # The app and `control.sh status` read this marker to say the firmware is not supported yet.
  getprop ro.build.version.incremental > "$STATE/regen-failed" 2>/dev/null || : > "$STATE/regen-failed"
  echo 'Could not make the patched files for this firmware; Bluetooth stays stock';exit 0
 fi
fi
# Stock files match again (or never changed): drop an old failure marker.
if [ -f "$STATE/regen-failed" ] && $NS "$BB" sh "$MODDIR/control.sh" inputs-match >/dev/null 2>&1;then rm -f "$STATE/regen-failed";fi
# Never trace here: a stderr file under /data/adb makes cmd/settings calls fail with
# a binder FAILED_TRANSACTION because system_server cannot use that descriptor.
if recovery_pending;then
 $NS "$BB" sh "$MODDIR/control.sh" rollback
 sleep 8
fi
if [ ! -e /data/adb/ahalle/config.conf ] && [ ! -L /data/adb/ahalle/config.conf ] &&
 (fail() { exit 1; };. "$MODDIR/lib/device.sh";[ "${QHS_DEFAULT_ENABLED:-false}" = true ]) 2>/dev/null;then
 $NS "$BB" sh "$MODDIR/config.sh" set classic_qhs_host_aware true || true
fi
$NS "$BB" sh "$MODDIR/control.sh" preflight
$NS "$BB" sh "$MODDIR/control.sh" activate
if [ -e "$STATE/experiment-unverified" ];then
 echo 'Device experiment verification pending; automatic rollback remains armed.'
else
 $NS "$BB" sh "$MODDIR/control.sh" keep-verified
fi
