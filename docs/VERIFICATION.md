# What has been verified

## On a real device

Galaxy Z Fold7 (SM-F966N, firmware F966NKSUECZK5, build CP2A.260605.016, Android 17, KernelSU
ksud samsung-v2.2): install, activation at boot, and by ear: aptX Adaptive at 44.1 and 96 kHz
and aptX Lossless with one headset, aptX HD and aptX LL with a second Bluetooth receiver, with
and without Zygisk and with "Umount modules" on and off.

Galaxy S25 (SM-S931N, firmware S931NKSSEDZK2, build CP2A.260605.016, Android 17, KernelSU
ksud samsung-v2.2): install, activation at boot, and by ear: aptX Adaptive at 96 kHz and
aptX Lossless.

Galaxy S25+ (SM-S936N, firmware S936NKSSEDZK1, build CP2A.260605.016, Android 17, KernelSU
ksud samsung-v2.2): install, activation at boot, and by ear: aptX Adaptive at 96 kHz.

On the S25 and the S25+, Zygisk was not installed and the Bluetooth "Umount modules" setting was not recorded.
No other device has been run.

## Offline tests (`tools/verify_offline.py`)

The suite runs without a device. It includes:

| Area | Checks |
|---|---|
| Protocol parsing | 40000 malformed-input cases |
| LE/Classic handoff | 20736 cases |
| LE route policy | 2592 cases against the patched APK logic |
| Controller features | 3589 checks |
| Playback selection | 50 checks |
| System preferences | 51 assertions |

## Not verified

- That the Lossless link really runs lossless (the status says "Unverified"). Selecting
  aptX Lossless and playing it was checked by ear.
- The headset's buffering and the audio quality, which are not measured.
- Exynos devices and other firmware: analysis only.

## Known behaviours

- After you change the sample rate while connected, the headset may stay silent until it is
  switched off and on.
- Android starts each connection with its own codec; the app selects your last choice again
  once the connection settles.
