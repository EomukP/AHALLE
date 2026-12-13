<div align="center">

<img src="docs/assets/icon.svg" width="128" alt="AHALLE icon">

# AHALLE

**aptX HD · Adaptive · LL · Lossless Enabler**<br>
for Samsung Galaxy phones, as a KernelSU module

![Version 1.0.0](https://img.shields.io/badge/version-1.0.0-5A3CC8)
![Device Galaxy (Snapdragon only)](https://img.shields.io/badge/device-Galaxy%20%28Snapdragon%20only%29-1E1B4B)
![Codec aptX HD, Adaptive, LL, Lossless](https://img.shields.io/badge/codec-aptX%20HD%20%7C%20Adaptive%20%7C%20LL%20%7C%20Lossless-0F766E)
![Root KernelSU](https://img.shields.io/badge/root-KernelSU-374151)
![License GPL-2.0-only](https://img.shields.io/badge/license-GPL--2.0--only-2563EB)

<img src="docs/assets/app-home.png" width="300" alt="AHALLE home screen with aptX Adaptive in use">
&nbsp;
<img src="docs/assets/app-settings.png" width="300" alt="AHALLE settings screen">

</div>

AHALLE turns on the Bluetooth codecs that Samsung hides on some phones, and lets you pick
them in an app. It does not ship any Samsung file. At install it reads the Bluetooth files
of your own phone, finds where to patch, and makes the patched files on the phone.

> Made for Samsung Galaxy phones with a Snapdragon chip. Verified only on a Galaxy Z Fold7
> (SM-F966N). Phones with other chips or from other brands will very likely not work.
> It is not guaranteed to work, and the author is not responsible for problems it may
> cause. Unofficial: not affiliated with Samsung or Qualcomm.

## What you get

- aptX HD, aptX Adaptive (HQ and LL) and aptX Lossless, selectable together with SBC, AAC,
  aptX and LDAC.
- An app that shows the headset, the codec in use, and every codec the phone can send,
  with sample rate and bit depth.
- Patched files made again automatically after a firmware update.
- Install screen and app in English, Korean, Japanese, Chinese, Spanish and French.

## Requirements

- A rooted Samsung Galaxy with KernelSU. Temporary root is fine; see Firmware updates.

## Install

1. Download the zip from the Releases page.
2. In KernelSU, install the zip. The install screen shows four steps and how long each took.
3. Reboot and get root again.
4. In the KernelSU module list, open AHALLE's Action and tap Enable. The AHALLE app on the
   home screen works too.

If a step fails, the screen says why and that your phone is unchanged.

## Disable

"Disable" in the app puts Bluetooth back to stock and stops it from coming back at boot.
Manual restore:

```sh
su -c 'sh /data/adb/modules/ahalle/control.sh rollback'
```

## Firmware updates

Patched files only fit the firmware they were made from. After an update, once root is back,
AHALLE notices that the stock files changed, makes new patched files and applies them at that
boot. If it cannot find the patch locations, it applies nothing, Bluetooth stays stock, and
the app shows "Firmware not supported". Install a newer AHALLE then.

## Tested devices

| Device | Chip | Status |
|---|---|---|
| Galaxy Z Fold7 (SM-F966N) | Snapdragon | Verified on the device, with and without NyaZygisk and with Bluetooth "Umount modules" on and off; firmware-update regeneration verified |
| Galaxy S26 Ultra (SM-S948U1) | Snapdragon | Files analysed on a PC; not run |
| Galaxy S26 FE (SM-S741N) | Exynos | Files analysed on a PC; not run |

## Reports

Please report your result on any phone you try, working or not: model, firmware, which
codecs showed up and which really played. In the app use Save report. The install log is
`/data/adb/ahalle/install.log`.

## Documentation

- [How it works](docs/HOW-IT-WORKS.md)
- [Architecture](docs/ARCHITECTURE.md)
- [What AHALLE changes](docs/WHAT-IS-PATCHED.md)
- [What has been verified](docs/VERIFICATION.md)
- [Troubleshooting](docs/TROUBLESHOOTING.md)
- [Adding a firmware](docs/ADDING-A-FIRMWARE.md)
- [Build](docs/BUILD.md)
- [Configuration](config/CONFIG-GUIDE.txt)

## Build and license

See [docs/BUILD.md](docs/BUILD.md). GPL-2.0-only. AHALLE is a modified version of Shizuka by
EmilyTsum; credits and third-party notices are in [NOTICE](NOTICE).

## AI assistance

This project was developed by EomukP using Claude (Anthropic's AI models) as coding assistants for writing and reviewing code, tests and documentation: mainly Claude Sonnet 5.5, with Claude Opus 5.5 as a secondary model. The patches were checked with the offline test suite and on a real Galaxy Z Fold7 only. Other phones have not been tested.
