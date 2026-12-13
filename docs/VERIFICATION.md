# What has been verified

## On a real phone

Galaxy Z Fold7 (SM-F966N, firmware F966NKSUECZK5, build CP2A.260605.016, Android 17, KernelSU
ksud samsung-v2.2): install, activation at boot, and aptX Adaptive at
44.1 and 96 kHz by ear, with and without Zygisk and with "Umount modules" on and off.
No other phone has been run.

## Offline tests (`tools/verify_offline.py`)

The suite runs without a phone. It includes:

| Area | Checks |
|---|---|
| Protocol parsing | 40000 malformed-input cases |
| LE/Classic handoff | 20736 cases |
| LE route policy | 2592 cases against the patched APK logic |
| Controller features | 3589 checks |
| Playback selection | 50 checks |
| System preferences | 51 assertions |

## Not verified

- Lossless transmission (the status says "Unverified").
- The headset's buffering and the audio quality, which are not measured.
- Exynos phones and other firmware: analysis only.

## Known behaviours

- After you change the sample rate while connected, the headset may stay silent until it is
  switched off and on.
- Android starts each connection with its own codec; the app selects your last choice again
  once the connection settles.
