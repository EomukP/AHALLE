#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
if [ -f "$MODPATH/device-guard" ];then
 guard_model=;guard_build=;guard_name=
 while IFS='=' read -r guard_key guard_value;do
  case "$guard_key" in model) guard_model=$guard_value;; incremental) guard_build=$guard_value;; name) guard_name=$guard_value;;esac
 done < "$MODPATH/device-guard"
 now_model=$(getprop ro.product.model);now_build=$(getprop ro.build.version.incremental)
 ui_print "Built for: $guard_name ($guard_model), firmware $guard_build"
 ui_print "This device: $now_model, firmware $now_build"
 if [ "$now_model" != "$guard_model" ] || [ "$now_build" != "$guard_build" ];then
  abort 'Wrong device or firmware: this module only installs on the device it was built for.'
 fi
fi
# The generic package carries no patched files: this phone's own stock files are patched here.
# generate.sh prints the screen text as "@@" lines; every other line is developer log text, kept in
# /data/adb/ahalle/install.log.
GENERIC=0
if [ -s "$MODPATH/generic/tools.jar" ];then
 GENERIC=1
 gen_log="$MODPATH/generate.log"
 if AHALLE_UI=1 /data/adb/ksu/bin/busybox sh "$MODPATH/generate.sh" "$MODPATH" "/data/adb/modules/$MODID" > "$gen_log" 2>&1;then gen_ok=1;else gen_ok=0;fi
 while IFS= read -r gen_line;do
  case "$gen_line" in @@*) ui_print "${gen_line#@@}";; esac
 done < "$gen_log"
 mkdir -p /data/adb/ahalle 2>/dev/null && cp "$gen_log" /data/adb/ahalle/install.log 2>/dev/null || true
 rm -f "$gen_log"
 [ "$gen_ok" = 1 ] || abort 'AHALLE: installation stopped / 설치를 중단했습니다'
fi
if [ "$GENERIC" = 0 ];then
ui_print 'AHALLE / aptX HD, Adaptive, LL and Lossless for verified devices'
ui_print 'Exact stock and payload hashes required; late runtime mounts only.'
ui_print 'Codec and device preferences are managed by Android Bluetooth Settings.'
ui_print 'Optional extension settings: /data/adb/ahalle/config.conf'
ui_print 'Legacy extension settings remain readable; device-setting replay is disabled.'
ui_print 'Open the AHALLE app from the launcher (or the module Action).'
ui_print "Explicit activation: sh /data/adb/modules/$MODID/apply.sh"
ui_print "Rollback: sh /data/adb/modules/$MODID/control.sh rollback"
fi
# Updating keeps the owner's "enabled in the app" decision.
if [ -f "/data/adb/modules/$MODID/proofs/verified-payloads.sha256" ];then
 mkdir -p "$MODPATH/proofs"
 cp "/data/adb/modules/$MODID/proofs/verified-payloads.sha256" "$MODPATH/proofs/verified-payloads.sha256"
 [ ! -f "/data/adb/modules/$MODID/proofs/audio-verification.json" ] || cp "/data/adb/modules/$MODID/proofs/audio-verification.json" "$MODPATH/proofs/audio-verification.json"
fi
# KernelSU manages WebUI ownership and SELinux labels itself.
for item in "$MODPATH"/*; do
 [ "${item##*/}" = webroot ] && continue
 if [ -d "$item" ]; then
  set_perm_recursive "$item" 0 0 0755 0644
 else
  set_perm "$item" 0 0 0644
 fi
done

# The internal UI is registered by Action from the final module directory.
# Do not install an orphan APK from an installer staging directory.
[ "$GENERIC" = 1 ] || ui_print 'The Action-only internal UI is included; Action registers it for this Root session.'
