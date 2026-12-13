# SPDX-License-Identifier: GPL-2.0-only
# Profile variables form the interface consumed by control.sh and qhs-nvm.sh.
# shellcheck disable=SC2034
# Ported backend: SM-F966N / F966NKSUECZK5 (Galaxy Z Fold7, KR). Addresses derived from the reference firmware;
# not yet validated on device.
NATIVE=/apex/com.android.bt/lib64/libbluetooth_jni.so
HAL=/vendor/lib64/libsehbluetooth_audio_session_aidl.so
APK=/apex/com.android.bt/app/Bluetooth@CP2A.260605.016/Bluetooth.apk
OFFLOAD=/vendor/lib64/btaudio_offload_if.so
FRAMEWORK=/apex/com.android.bt/javalib/framework-bluetooth.jar
NATIVE_PAYLOAD=patched-libbluetooth_jni.so
HAL_PAYLOAD=patched-libsehbluetooth_audio_session_aidl.so
APK_PAYLOAD=patched-Bluetooth.apk
STOCK_TARGET_COUNT=5
# Bluetooth audio HAL path this profile patches; hal-kind.sh must report the same on the phone.
HAL_KIND=seh
AUDIO_HAL_SERVICE=vendor.audio-hal-aidl
AUDIO_HAL_FACTORY=vendor.samsung.hardware.bluetooth.audio.ISehBluetoothAudioProviderFactory/default
NATIVE_LABEL=u:object_r:system_lib_file:s0
HAL_LABEL=u:object_r:vendor_file:s0
APK_LABEL=u:object_r:system_file:s0
# aptX HD is registered by Android only with a positive priority; Samsung ships it disabled (-1).
# Activation enables it by default; extension aptx_hd_priority=<number> overrides this value.
APTX_HD_DEFAULT_PRIORITY=4001
# Fold7 Hamilton 2.0.1-00397 loads hmtnv20.b39, but bt_nvm_loading.xml (Samsung XML override,
# applied on top of the NVM at controller load) pins Tag161 "QLMP Control" to 0x02 (disable) and
# Tag162 "QLL Control" to 0x00 (disable). Patching the NVM alone was overridden on device, so the
# overlay targets the XML: the same two bits as the reference firmware (0x02->0x03, 0x00->0x01), one character each.
# The QHS_NVM_* names are the shared interface of qhs-nvm.sh; here they describe the XML file.
QHS_ENABLED_FEATURES=1c7d7ffc31
QHS_SUPPORTED=true
# Heard working on this device; boot activation enables QHS when no extension config exists.
QHS_DEFAULT_ENABLED=true
QHS_DISABLED_FEATURES=1c7d7fcc31
QHS_SOC=hamilton
QHS_NVM_PATH=/vendor/firmware/bt_nvm_loading.xml
QHS_FIRMWARE_PATH=/vendor/firmware/hmtbtfw20.tlv
QHS_NVM_ORIGINAL=a988663fc524eb23dd92a3744724666f3cb79c99e41bd433a03321c14a3e2792
QHS_NVM_PATCHED=fd792cf253c42d1404bd14cc2b0074e45406e863d17584dde20808417ac09950
QHS_FIRMWARE_SHA=49c9278aa1cc87cf9a28b680c943337db8af7323bbda6ade167e30f7fa26db08
QHS_HAL_PID_PROPERTY=init.svc_debug_pid.vendor.bluetooth-aidl-qti

profile_target_allowed() {
 case "$1" in "$NATIVE"|"$HAL"|"$APK"|"$OFFLOAD"|"$FRAMEWORK") return 0;;*) return 1;;esac
}
profile_payload_allowed() {
 case "$1" in "$NATIVE_PAYLOAD"|"$HAL_PAYLOAD"|"$APK_PAYLOAD"|runtime.prop) return 0;;*) return 1;;esac
}
profile_managed_properties() {
 cat <<'PROPERTIES'
r21 persist.vendor.qcom.bluetooth.aptxadaptiver2_1_support present
dual-mode persist.bluetooth.enable_dual_mode_audio tracked
samsung-cap persist.bluetooth.samsung.a2dp_offload.cap present
snoop persist.bluetooth.btsnooplogmode present
aptx-voice bluetooth.hfp.codec_aptx_voice.enabled tracked
ad-priority bluetooth.a2dp.source.aptx_adaptive_priority.config tracked
hd-priority bluetooth.a2dp.source.aptx_hd_priority.config tracked
a2dp-offload persist.bluetooth.a2dp_offload.disabled tracked
PROPERTIES
}
profile_apply_properties() {
 capability=$(cat "$STATE/samsung-cap") || return 1
 case "-$capability-" in *-aptx_hd-*) ;;*) capability="$capability-aptx_hd";;esac
 set_managed_property samsung-cap "$capability" || return 1
 # Adaptive and Lossless are encoded on the DSP: with hardware offload disabled (developer option or a
 # leftover setting) Bluetooth falls back to the software datapath and those codecs play silence.
 if [ "$(getprop persist.bluetooth.a2dp_offload.disabled)" = true ];then set_managed_property a2dp-offload false || return 1;fi
 # Android's codec properties win unless an extension override was explicitly selected.
 for setting in adaptive_priority aptx_hd_priority aptx_voice_enabled;do
  value=$(extension_value "$setting") || return 1
  if [ "$value" = system ] && [ "$setting" = aptx_hd_priority ] && [ -n "${APTX_HD_DEFAULT_PRIORITY:-}" ];then value=$APTX_HD_DEFAULT_PRIORITY;fi
  [ "$value" != system ] || continue
  case "$setting" in adaptive_priority) saved=ad-priority;;aptx_hd_priority) saved=hd-priority;;aptx_voice_enabled) saved=aptx-voice;;esac
  set_managed_property "$saved" "$value" || return 1
 done
 case "$(cat "$MODDIR/payload/runtime.prop")" in
  persist.vendor.qcom.bluetooth.aptxadaptiver2_1_support=true) r21_value=true;;
  persist.vendor.qcom.bluetooth.aptxadaptiver2_1_support=false) r21_value=false;;
  *) fail 'unexpected runtime property payload';;
 esac
 set_managed_property r21 "$r21_value" || return 1
 if [ -f "$MODDIR/.enable-dual-mode" ];then set_managed_property dual-mode true;fi
}
profile_prepare_qhs_candidate() {
 # Tag161 <Changes0 value="0x02"/> -> 0x03, Tag162 <Changes0 value="0x00"/> -> 0x01
 printf '3' | "$BB" dd of="$1" bs=1 seek=5049 conv=notrunc 2>/dev/null || return 1
 printf '1' | "$BB" dd of="$1" bs=1 seek=5387 conv=notrunc 2>/dev/null
}
profile_verify_controller_firmware() {
 [ "$(getprop persist.vendor.qcom.bluetooth.soc)" = "$QHS_SOC" ] || return 1
 actual=$("$BB" sha256sum "$QHS_FIRMWARE_PATH") || return 1
 [ "${actual%% *}" = "$QHS_FIRMWARE_SHA" ]
}
profile_hal_ready() {
 [ -n "$1" ] && [ "$1" != "$2" ] || return 1
 grep -Fq "${HAL##*/}" "/proc/$1/maps" 2>/dev/null || return 1
 "$BB" timeout 2 service call "$AUDIO_HAL_FACTORY" 1599098439 2>/dev/null | grep -q 'Result: Parcel'
}


