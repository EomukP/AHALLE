#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
# Copyright (C) EmilyTsum (original Shizuka)
# Copyright (C) 2026 EomukP (AHALLE modifications)
# Started by root: the module at boot, KernelSU Action, or the app's own su request. The socket name is
# also written into the app's private folder so the app can connect without asking for root.
set -eu
BB=/data/adb/ksu/bin/busybox
MODDIR=$("$BB" readlink -f "${0%/*}")
STATE="$MODDIR/state"
fail() { echo "ahalle: $*" >&2; exit 1; }
. "$MODDIR/lib/runtime.sh"
[ "$(id -u)" = 0 ] || fail 'root is required to start the settings bridge'
ensure_busybox_shell "$@"
prepare_state
[ ! -L "$STATE/settings-bridge.lock" ] || fail 'unsafe settings bridge lock'
exec 8> "$STATE/settings-bridge.lock"
"$BB" flock 8
record="$STATE/settings-bridge.json"

stop_bridge() {
 [ -e "$record" ] || return 0
 [ -f "$record" ] && [ ! -L "$record" ] && [ "$("$BB" stat -c '%u' "$record")" = 0 ] || fail 'unsafe settings bridge record'
 [ "$("$BB" stat -c '%s' "$record")" -le 4096 ] || fail 'oversized settings bridge record'
 previous_pid=$("$BB" sed -n 's/.*"pid":\([0-9][0-9]*\).*/\1/p' "$record")
 previous_start=$("$BB" sed -n 's/.*"start":"\([0-9][0-9]*\)".*/\1/p' "$record")
 previous_socket=$("$BB" sed -n 's/.*"socket":"\(ahalle-settings-[a-f0-9-]*\)".*/\1/p' "$record")
 if process_matches "$previous_pid" "$previous_start";then
  commandline=$("$BB" tr '\000' '\n' < "/proc/$previous_pid/cmdline") || fail 'cannot inspect previous bridge'
  printf '%s\n' "$commandline" | "$BB" grep -Fx SettingsBridge >/dev/null || fail 'previous PID is not a settings bridge'
  printf '%s\n' "$commandline" | "$BB" grep -Fx "$MODDIR" >/dev/null || fail 'previous bridge belongs to another module'
  printf '%s\n' "$commandline" | "$BB" grep -Fx "$previous_socket" >/dev/null || fail 'previous bridge socket does not match'
  kill -TERM "$previous_pid" || true
  count=0
  while process_matches "$previous_pid" "$previous_start" && [ "$count" -lt 20 ];do
   sleep 0.1;count=$((count+1))
  done
  if process_matches "$previous_pid" "$previous_start";then kill -KILL "$previous_pid" || true;fi
 fi
 rm -f "$record"
}

# Best effort: without an installed app there is nothing to publish to.
publish_socket() {
 app=/data/user/0/io.github.eomukp.ahalle
 [ -d "$app" ] || return 0
 "$BB" mkdir -p "$app/files" || return 0
 "$BB" chown "$2:$2" "$app/files" || return 0
 "$BB" chmod 771 "$app/files" || return 0
 printf '%s\n' "$1" > "$app/files/.bridge-socket.tmp" || return 0
 "$BB" chown "$2:$2" "$app/files/.bridge-socket.tmp" || return 0
 "$BB" chmod 600 "$app/files/.bridge-socket.tmp" || return 0
 "$BB" mv -f "$app/files/.bridge-socket.tmp" "$app/files/bridge-socket" || return 0
 /system/bin/restorecon -R "$app/files" >/dev/null 2>&1 || true
}

case "${1:-}" in
 stop) [ "$#" = 1 ] || fail 'stop takes no arguments';stop_bridge;exit 0;;
 start) [ "$#" = 2 ] || [ "$#" = 3 ] || fail 'start requires the companion UID';companion_uid=$2;persistent=${3:-}
  [ -z "$persistent" ] || [ "$persistent" = persistent ] || fail 'unknown start option';;
 *) fail 'usage: settings-bridge.sh start UID|stop';;
esac
case "$companion_uid" in ''|*[!0-9]*) fail 'invalid companion UID';;esac
[ "$companion_uid" -ge 10000 ] && [ "$companion_uid" -le 2147483647 ] || fail 'invalid companion UID'
[ ! -e "$MODDIR/disable" ] && [ ! -e "$MODDIR/remove" ] || fail 'module is disabled or removed'
[ -f "$MODDIR/module.prop" ] || fail 'module is unavailable'
expected=$(cat "$MODDIR/policy.sha256")
actual=$(sha "$MODDIR/policy.dex")
[ "$actual" = "$expected" ] || fail 'policy.dex hash mismatch'
# One line per start, so a replaced session can be explained later (the file stays short).
start_log() {
 line="$("$BB" date +%H:%M:%S) $1 uid=$companion_uid by=$("$BB" tr '\000' ' ' < "/proc/$PPID/cmdline" 2>/dev/null | "$BB" cut -c1-90)"
 log="$STATE/settings-bridge-starts.log"
 [ ! -L "$log" ] || return 0
 { [ -f "$log" ] && "$BB" tail -n 19 "$log"; printf '%s\n' "$line"; } > "$log.tmp" 2>/dev/null && "$BB" mv -f "$log.tmp" "$log" 2>/dev/null || true
}
# A bridge that still runs for the same app is reused: replacing it would cut the session the app is on.
if [ -f "$record" ] && [ ! -L "$record" ] && [ "$("$BB" stat -c '%u' "$record")" = 0 ] && [ "$("$BB" stat -c '%s' "$record")" -le 4096 ] && [ -z "${AHALLE_BRIDGE_RESTART:-}" ];then
 live_pid=$("$BB" sed -n 's/.*"pid":\([0-9][0-9]*\).*/\1/p' "$record")
 live_start=$("$BB" sed -n 's/.*"start":"\([0-9][0-9]*\)".*/\1/p' "$record")
 live_socket=$("$BB" sed -n 's/.*"socket":"\(ahalle-settings-[a-f0-9-]*\)".*/\1/p' "$record")
 live_uid=$("$BB" sed -n 's/.*"companion_uid":\([0-9][0-9]*\).*/\1/p' "$record")
 if [ "$live_uid" = "$companion_uid" ] && [ -n "$live_socket" ] && process_matches "$live_pid" "$live_start";then
  live_cmd=$("$BB" tr '\000' '\n' < "/proc/$live_pid/cmdline" 2>/dev/null || true)
  if printf '%s\n' "$live_cmd" | "$BB" grep -Fx SettingsBridge >/dev/null && printf '%s\n' "$live_cmd" | "$BB" grep -Fx "$MODDIR" >/dev/null && printf '%s\n' "$live_cmd" | "$BB" grep -Fx "$live_socket" >/dev/null;then
   publish_socket "$live_socket" "$companion_uid"
   start_log reused
   printf '%s\n' "$live_socket"
   exit 0
  fi
 fi
fi
stop_bridge
start_log started
socket="ahalle-settings-$(cat /proc/sys/kernel/random/uuid)"
export CLASSPATH="$MODDIR/policy.dex"
"$BB" setsid app_process /system/bin SettingsBridge "$MODDIR" "$socket" "$companion_uid" $persistent 8>&- > "$STATE/settings-bridge.log" 2>&1 < /dev/null &
attempt=0
while [ "$attempt" -lt 50 ];do
 if [ -f "$record" ] && "$BB" grep -Fq "\"socket\":\"$socket\"" "$record";then
  publish_socket "$socket" "$companion_uid"
  printf '%s\n' "$socket"
  exit 0
 fi
 sleep 0.1;attempt=$((attempt+1))
done
fail 'settings bridge did not become ready; inspect state/settings-bridge.log'
