#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
# Read-only check: a Zygisk implementation that owns mount cleanup removes module mounts from
# apps with KernelSU "Umount modules" enabled. The Bluetooth process (UID 1002) must be exempt.
# Prints one JSON line last: {"ok":bool,"zygisk":bool,"bluetooth_umount":"off|on|unknown","hint":"..."}
set -eu
BB=/data/adb/ksu/bin/busybox
ALLOWLIST=/data/adb/ksu/.allowlist
BT_UID=1002
ENTRY=784 HEADER=8 UID_OFF=260 UMOUNT_OFF=273
[ "$(id -u)" = 0 ] || { echo 'root is required' >&2; exit 1; }

zygisk=false
if /system/bin/ps -A -o ARGS | "$BB" grep -E 'zygiskd|zygisk-ptrace' | "$BB" grep -v grep >/dev/null 2>&1;then zygisk=true;fi

umount=unknown
if [ -f "$ALLOWLIST" ] && [ ! -L "$ALLOWLIST" ];then
 size=$("$BB" stat -c '%s' "$ALLOWLIST")
 magic=$("$BB" od -A n -t x1 -N 4 "$ALLOWLIST" | "$BB" tr -d ' ')
 if [ "$magic" = 55534b7f ] && [ "$size" -ge "$HEADER" ];then
  count=$(( (size - HEADER) / ENTRY ))
  index=0;umount=on
  while [ "$index" -lt "$count" ];do
   base=$((HEADER + index * ENTRY))
   uid=$("$BB" od -A n -t d4 -j $((base + UID_OFF)) -N 4 "$ALLOWLIST" | "$BB" tr -d ' ')
   if [ "$uid" = "$BT_UID" ];then
    flag=$("$BB" od -A n -t u1 -j $((base + UMOUNT_OFF)) -N 1 "$ALLOWLIST" | "$BB" tr -d ' ')
    if [ "$flag" = 0 ];then umount=off;else umount=on;fi
    break
   fi
   index=$((index + 1))
  done
 fi
fi

ok=true;hint='ok'
if [ "$zygisk" = true ] && [ "$umount" != off ];then
 ok=false
 hint='Zygisk is running and Bluetooth still has module unmounting enabled. In the KernelSU app open Superuser, show system apps, choose Bluetooth (UID 1002) and turn off the default module unmount option. Then reboot and apply again.'
fi
echo "zygisk=$zygisk bluetooth_umount=$umount"
printf '{"ok":%s,"zygisk":%s,"bluetooth_umount":"%s","hint":"%s"}\n' "$ok" "$zygisk" "$umount" "$hint"
