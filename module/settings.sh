#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
# Copyright (C) EmilyTsum (original Shizuka)
# Copyright (C) 2026 EomukP (AHALLE modifications)
# The companion uses the same root CLI as external tools; launching never applies patches.
set -eu
MODDIR=${0%/*}
BB=/data/adb/ksu/bin/busybox
PACKAGE=io.github.eomukp.ahalle
ACTIVITY=io.github.eomukp.ahalle.MainActivity
[ "$(id -u)" = 0 ] || { echo 'Root is required to open AHALLE from KernelSU.' >&2;exit 1; }
[ -f "$MODDIR/settings.apk" ] && [ -f "$MODDIR/settings.sha256" ] || {
 echo 'AHALLE settings APK is missing. Reinstall the complete module.' >&2;exit 1;
}
[ ! -e "$MODDIR/disable" ] && [ ! -e "$MODDIR/remove" ] || { echo 'AHALLE module is disabled or pending removal.' >&2;exit 1; }
expected=$(cat "$MODDIR/settings.sha256")
actual=$("$BB" sha256sum "$MODDIR/settings.apk");actual=${actual%% *}
[ "$actual" = "$expected" ] || { echo 'AHALLE settings APK hash mismatch.' >&2;exit 1; }
installed=$(pm path "$PACKAGE" 2>/dev/null | "$BB" sed -n 's/^package://p' | "$BB" head -n 1)
installed_hash=''
if [ -n "$installed" ] && [ -f "$installed" ];then
 installed_hash=$("$BB" sha256sum "$installed");installed_hash=${installed_hash%% *}
fi
"$BB" sh "$MODDIR/ui-lifecycle.sh" start
if [ "$installed_hash" != "$expected" ];then
 # Package Manager consumes stdin so it need not traverse private /data/adb directories.
 size=$("$BB" stat -c '%s' "$MODDIR/settings.apk")
 # Some root shells cannot hand stdin to Package Manager; fall back to a plain file path.
 if ! pm install -r -S "$size" < "$MODDIR/settings.apk";then
  staged=/data/local/tmp/ahalle-install.apk
  "$BB" cp "$MODDIR/settings.apk" "$staged" && "$BB" chmod 644 "$staged"
  pm install -r "$staged" || { "$BB" rm -f "$staged";exit 1; }
  "$BB" rm -f "$staged"
 fi
 installed=$(pm path "$PACKAGE" | "$BB" sed -n 's/^package://p' | "$BB" head -n 1)
 [ -n "$installed" ] && [ -f "$installed" ] || exit 1
 installed_hash=$("$BB" sha256sum "$installed");installed_hash=${installed_hash%% *}
 [ "$installed_hash" = "$expected" ] || { echo 'Installed AHALLE APK differs from the module.' >&2;exit 1; }
fi
if [ "${1:-}" = --install-only ];then exit 0;fi
current_user=$(am get-current-user)
companion_uid=$(cmd package list packages -U --user "$current_user" "$PACKAGE" | "$BB" awk -v package="package:$PACKAGE" '$1==package && $2 ~ /^uid:/ {sub(/^uid:/,"",$2);print $2}')
case "$companion_uid" in ''|*[!0-9]*) echo 'Internal UI UID is unavailable.' >&2;exit 1;;esac
socket=$("$BB" sh "$MODDIR/settings-bridge.sh" start "$companion_uid" persistent)
case "$socket" in ahalle-settings-*) ;;*) echo 'AHALLE root session could not start.' >&2;exit 1;;esac
# Boot preparation opens the bridge for the app without launching it.
if [ "${1:-}" = --prepare ];then exit 0;fi
exec am start --user current -n "$PACKAGE/$ACTIVITY" --es ahalle_socket "$socket"
