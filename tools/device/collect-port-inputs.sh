#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
# Collect what tools/port_firmware.py needs from a rooted Snapdragon Galaxy. Read-only:
# copies stock files to shared storage and records a few properties. Run as root with
# Bluetooth ON and the AHALLE patch inactive (control.sh rollback first).
#   su -c sh /sdcard/Download/collect-port-inputs.sh
set -eu
[ "$(id -u)" = 0 ] || { echo 'run as root (su)' >&2; exit 1; }
M=/data/adb/modules/ahalle
if [ -f "$M/state/active" ]; then
 echo 'AHALLE is active; run: sh '"$M"'/control.sh rollback' >&2; exit 1
fi
model=$(getprop ro.product.model)
incremental=$(getprop ro.build.version.incremental)
OUT=/sdcard/Download/ahalle-port-$model-$incremental
mkdir -p "$OUT"
apk=$(pm path com.android.bluetooth | sed -n 's/^package://p' | head -n 1)
case "$apk" in /apex/com.android.bt/*/Bluetooth.apk) ;; *) echo "unexpected Bluetooth APK path: $apk" >&2; exit 1;; esac
grab() { [ -f "$1" ] || { echo "missing $1" >&2; exit 1; }; cp "$1" "$OUT/${2:-${1##*/}}"; }
grab /apex/com.android.bt/lib64/libbluetooth_jni.so
grab /vendor/lib64/libsehbluetooth_audio_session_aidl.so
grab /vendor/lib64/btaudio_offload_if.so
grab /apex/com.android.bt/javalib/framework-bluetooth.jar
grab "$apk" Bluetooth.apk
nv=$(getprop vendor.bluetooth_nv_ver); fw=$(getprop vendor.bluetooth_fw_ver)
nv_file=${nv##*| }; fw_file=${fw##*| }
[ -f /vendor/firmware/bt_nvm_loading.xml ] && cp /vendor/firmware/bt_nvm_loading.xml "$OUT/"
[ -n "$nv_file" ] && [ -f "/vendor/firmware/$nv_file" ] && cp "/vendor/firmware/$nv_file" "$OUT/"
fw_sha=
if [ -n "$fw_file" ] && [ -f "/vendor/firmware/$fw_file" ]; then
 cp "/vendor/firmware/$fw_file" "$OUT/"
 fw_sha=$(sha256sum "/vendor/firmware/$fw_file"); fw_sha=${fw_sha%% *}
fi
features=
if [ -f "$M/policy.dex" ]; then
 features=$(CLASSPATH="$M/policy.dex" app_process /system/bin ControllerFeatures 2>/dev/null |
  sed -n 's/.*"features_hex":"\([0-9a-f]*\)".*/\1/p') || features=
fi
cat > "$OUT/device.txt" <<EOF
model=$model
incremental=$incremental
build_id=$(getprop ro.build.id)
marketname=$(getprop ro.product.marketname)
platform=$(getprop ro.board.platform)
apk_path=$apk
bt_nv_ver=$nv
bt_fw_ver=$fw
bt_fw_sha256=$fw_sha
bt_soc=$(getprop persist.vendor.qcom.bluetooth.soc)
controller_features=$features
EOF
chmod -R a+r "$OUT"
echo "collected into $OUT:"
ls -la "$OUT"
cat "$OUT/device.txt"
echo "PC: adb pull \"$OUT\" and run tools/port_firmware.py --inputs <that folder>"
