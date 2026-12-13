#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
# Prints which Bluetooth audio HAL path this phone uses: seh, aosp, both or unknown.
# The registered service names decide it. Library files on disk do not: Fold7 ships both sets.
# Read-only; it changes nothing.
# Exit status: 0 for seh or aosp (one clear answer), 3 for both or unknown. When the answer is
# not clear, callers must not patch the HAL: stop and tell the user instead of guessing.
services="$(service list 2>/dev/null)"
case "$services" in *vendor.samsung.hardware.bluetooth.audio.ISehBluetoothAudioProviderFactory*) seh=1;; *) seh=0;; esac
case "$services" in *android.hardware.bluetooth.audio.IBluetoothAudioProviderFactory*) aosp=1;; *) aosp=0;; esac
if [ "$seh" = 1 ] && [ "$aosp" = 1 ];then echo both;exit 3
elif [ "$seh" = 1 ];then echo seh
elif [ "$aosp" = 1 ];then echo aosp
else echo unknown;exit 3;fi
