<div align="center">

<img src="docs/assets/icon.svg?v=2" width="128" alt="AHALLE icon">

# AHALLE

**aptX HD · Adaptive · LL · Lossless Enabler**<br>
for Samsung Galaxy devices, as a KernelSU module

![Version 1.0.0](https://img.shields.io/badge/version-1.0.0-5A3CC8)
![Device Galaxy (Snapdragon only)](https://img.shields.io/badge/device-Galaxy%20%28Snapdragon%20only%29-1E1B4B)
![Codec aptX HD, Adaptive, LL, Lossless](https://img.shields.io/badge/codec-aptX%20HD%20%7C%20Adaptive%20%7C%20LL%20%7C%20Lossless-0F766E)
![Root KernelSU](https://img.shields.io/badge/root-KernelSU-374151)
![License GPL-2.0-only](https://img.shields.io/badge/license-GPL--2.0--only-2563EB)

<img src="docs/assets/app-home.png?v=2" width="300" alt="AHALLE home screen with aptX Adaptive in use">
&nbsp;
<img src="docs/assets/app-settings.png?v=2" width="300" alt="AHALLE settings screen">

</div>

AHALLE is built on [Shizuka](https://github.com/EmilyTsum/Shizuka), a KernelSU
module that enables aptX Adaptive, LL and a separate Lossless option on the Galaxy S25.
Shizuka only works on the exact device and firmware it was built for, so every other model
needs a port of its own.

AHALLE is a single module for Galaxy devices, with no port per model. At install it reads the
Bluetooth files already on your device, finds where to patch, and makes the patched files
right there on the device. It enables aptX HD, Adaptive, LL and Lossless, which you pick in
an app.

> Made for Samsung Galaxy devices with a Snapdragon chip. Verified on a Galaxy Z Fold7
> (SM-F966N), a Galaxy S25 (SM-S931N) and a Galaxy S25+ (SM-S936N). Devices with other chips
> or from other brands will very likely not work.
> It is not guaranteed to work, and the author is not responsible for problems it may
> cause. Unofficial: not affiliated with Samsung or Qualcomm.

## What you get

- aptX HD, aptX Adaptive (HQ and LL) and aptX Lossless, selectable together with SBC, AAC,
  aptX and LDAC.
- An app that shows the headset, the codec in use, and every codec the device can send,
  with sample rate and bit depth.
- Patched files made again automatically after a firmware update.
- Install screen and app in English, Korean, Japanese, Chinese, Spanish and French.

## Requirements

- A Samsung Galaxy device with a Snapdragon chip and KernelSU. The module uses KernelSU's
  own busybox, so other root managers are not supported. Temporary root is fine; see
  Firmware updates.
- Earphones, headphones or a speaker with aptX HD, Adaptive, LL or Lossless support.

## Install

1. Download the zip from the Releases page.
2. In KernelSU, install the zip. The install screen shows four steps and how long each took.
   It only reads your stock files and makes patched copies. Nothing is applied yet and
   nothing in the system is changed.
3. Reboot and get root again.
4. Open the AHALLE app: tap AHALLE's Action in the KernelSU module list, or open the app
   from the app launcher after granting it su access in KernelSU.
5. In the app, tap Enable on the main screen ("Unavailable until enabled.") and confirm.

You only need to enable it once; after that it applies itself at every boot. Bluetooth
disconnects for a few seconds while it is enabled.

If a step fails, the screen says why and that your device is unchanged. See
[Troubleshooting](docs/TROUBLESHOOTING.md).

## Use

Connect your headset and open the app. It shows the codec in use and the others the headset
offers. Tap a codec to switch. aptX Adaptive lets you choose the mode (HQ or Low latency),
the sample rate and the bit depth. If there is no sound after changing the sample rate,
switch the headset off and on.

The app remembers your last choice for each headset and selects it again when the headset
connects. Once you have tapped Enable, AHALLE applies itself at every boot; you do not need
to enable it again.

## Permissions

The app asks for as little as it can.

| Permission | Why | If you refuse |
|---|---|---|
| Nearby devices | Android 12 and later. Lets the app notice when your headset connects, so it can set the codec you chose last time. Asked only while "Remember my codec" is on. | The app works, but it cannot restore your codec after a reconnect. |
| Internet | Only for "Check for updates", which is off by default. It reads the latest release number from GitHub. | Nothing else uses the network. |
| Root | Needed to read the module status and to change the codec. AHALLE uses the connection opened by KernelSU Action, or the su access you grant it. It can only call the module's own fixed scripts. | The app shows "AHALLE module unavailable". |

The app does not ask for location, storage, notifications or contacts.

## Update the module

Install the new zip over the old one in KernelSU and reboot. Your choice to keep it
enabled stays.

KernelSU checks GitHub for a newer AHALLE module on its own. It only tells you; you choose whether to install. The in-app update check is separate and is off by default.

## Disable

"Disable" in the app puts Bluetooth back to stock and stops it from coming back at boot. It
removes the mounts, restores the system settings AHALLE changed, restarts Bluetooth and
checks that the stock files are back. A reboot while it is disabled also returns to stock.
To enable it again, tap Enable.

Manual restore:

```sh
su -c 'sh /data/adb/modules/ahalle/control.sh rollback'
```

If Bluetooth stops running while AHALLE is applied, AHALLE restores stock by itself.

## Uninstall

Remove the module in KernelSU. This restores stock and removes the AHALLE app. Your
settings and logs stay in `/data/adb/ahalle`; delete that folder if you want them gone.

## Firmware updates

Here "firmware" means your Galaxy device's own software, the build shown in Settings > About phone >
Software information > Build number. It does not mean your headset's firmware; updating the
headset changes nothing for AHALLE.

Patched files only fit the device build they were made from. After a device software update,
once root is back, AHALLE notices that the stock files changed, makes new patched files and
applies them at that boot. If it cannot find the patch locations, it applies nothing,
Bluetooth stays stock, and the app shows "Firmware not supported". Install a newer AHALLE
then.

## Tested devices

| Device | Chip | Firmware | Build | Audio HAL | Status |
|---|---|---|---|---|---|
| Galaxy Z Fold7 (SM-F966N, KOO) | Snapdragon (SM8750) | F966NKSUECZK5 | CP2A.260605.016, Android 17, security patch 2026-11-05 | Samsung SEH | Verified on the device, with and without NyaZygisk and with Bluetooth "Umount modules" on and off; firmware-update regeneration verified |
| Galaxy S25 (SM-S931N) | Snapdragon (SM8750) | S931NKSSEDZK2 | CP2A.260605.016, Android 17, security patch 2026-11-05 | Samsung SEH | Verified on the device: install, activation at boot, aptX Adaptive at 96 kHz and aptX Lossless checked by ear |
| Galaxy S25+ (SM-S936N) | Snapdragon (SM8750) | S936NKSSEDZK1 | CP2A.260605.016, Android 17, security patch 2026-11-05 | Samsung SEH | Verified on the device: install, activation at boot, aptX Adaptive at 96 kHz checked by ear |
| Galaxy S26 Ultra (SM-S948U1) | Snapdragon | S948U1UEU5BZJA | CP2A.260605.016 | AOSP | Files analysed on a PC; not run |
| Galaxy S26 FE (SM-S741N) | Exynos | not recorded | not recorded | Samsung SEH | Files analysed on a PC; not run |

Tested with KernelSU (ksud samsung-v2.2).

Firmware and Build together make the build number shown in Settings, for example
`CP2A.260605.016.F966NKSUECZK5` on the Fold7.

## Reports

A report from any device helps, whether it worked or not. This project was verified on three
devices only, so results from other models and firmware builds are the most useful thing you
can send.

### How to send one

Either way, you end up with a saved report file and a GitHub issue.

**With the app (easiest)**

1. Open the app, go to Settings and tap Report a problem. If the module cannot be reached,
   the same button is on the error screen.
2. Choose where to save the file. The app then opens the empty
   [test report](https://github.com/EomukP/AHALLE/issues/new?template=test-report.md) form
   on GitHub.
3. Fill in the form and attach the saved file.

**By hand**

1. In the app, go to Settings and tap Save report. It writes a text file.
2. Open the [test report](https://github.com/EomukP/AHALLE/issues/new?template=test-report.md)
   form on GitHub in a browser and fill it in.
3. Attach the saved file.

If the install failed, also attach `/data/adb/ahalle/install.log`.

### What to include

- Device model and the build number from Settings > About phone > Software information.
- Your headset or speaker, the codec and sample rate you chose, and what you heard.
- What you did, and what happened instead of what you expected.

### What the saved report contains

- App and module version, device model, build number, Android version, security patch.
- Chip, audio HAL type, SELinux mode, and whether A2DP offload is disabled.
- Hashes of the stock files AHALLE patched, the compatibility check, the install log
  and the last lines of the boot and watchdog logs.
- The module status and the codecs the connected headset offers.

The Bluetooth address of your headset is cut to its first three bytes (`xx:xx:xx`). The
report is read-only and is written only on your device. AHALLE never uploads the report; you
decide whether to attach it. Look through the file before you post it.

## Documentation

- [How it works](docs/HOW-IT-WORKS.md)
- [Architecture](docs/ARCHITECTURE.md)
- [What AHALLE changes](docs/WHAT-IS-PATCHED.md)
- [What has been verified](docs/VERIFICATION.md)
- [QHS and Lossless](docs/QHS-AND-LOSSLESS.md)
- [LE/Classic handoff](docs/LE-CLASSIC-HANDOFF.md)
- [Troubleshooting](docs/TROUBLESHOOTING.md)
- [Adding a firmware](docs/ADDING-A-FIRMWARE.md)
- [Build](docs/BUILD.md)
- [Configuration](config/CONFIG-GUIDE.txt)

## Credits

- [EmilyTsum](https://github.com/EmilyTsum): author of [Shizuka](https://github.com/EmilyTsum/Shizuka), the project AHALLE is based on. AHALLE would not exist without it, and I am deeply grateful that it was published as open source.
- [lukemarshburn](https://github.com/lukemarshburn): author of a Shizuka fork. AHALLE uses the saved-mount-namespace activation code from that fork under the same license. I am grateful to them for publishing it as open source.
- [EomukP](https://github.com/EomukP): this project, with the help of Claude (see AI assistance).

Full copyright and license notices are in [NOTICE](NOTICE).

## Build and license

See [docs/BUILD.md](docs/BUILD.md). GPL-2.0-only. AHALLE is a modified version of
[Shizuka](https://github.com/EmilyTsum/Shizuka) by EmilyTsum; credits and third-party notices are in [NOTICE](NOTICE).

## AI assistance

This project was developed by EomukP using Claude (Anthropic's AI models) as coding assistants for writing and reviewing code, tests and documentation: mainly Claude Sonnet 5.5, with Claude Opus 5.5 as a secondary model. The patches were checked with the offline test suite and on real Galaxy Z Fold7, Galaxy S25 and Galaxy S25+ devices. Other devices have not been tested.
