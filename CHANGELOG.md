# Changelog

## 1.0.0-beta.3

- The "About this" section moved from Settings to the About tab.
- The update channel dialog lists each channel on its own line.
- The credits text is English in every language.
- Check now offers to open the release page when a newer version is found.

## 1.0.0-beta.2

- module.prop: updateJson points to update.json, so KernelSU can offer a newer release.
- Fix: build.gradle set versionCode and versionName, which overrode the manifest, so the
  beta.1 app reported 1.0.0. The build now keeps them in step, and packaging checks that
  the app version equals the module version.
- Fix: the home title wraps to two lines instead of being cut off on narrow screens.

## 1.0.0-beta.1

First public test build. Added to what the 1.0.0 notes below list:

- Update check (off by default): reads the GitHub releases list at most once a day, with a
  Stable channel (releases only) and a Beta channel (pre-releases too), ordered by SemVer.
  It only notifies; it never downloads or installs.
- The root bridge: a live bridge for the same app is reused instead of being restarted,
  and the app follows a newer bridge once if its session ended. The start is logged in
  state/settings-bridge-starts.log.
- After boot the app waits up to 30 seconds for the bridge before asking for root, and
  the codec restore waits for the bridge as well.
- Settings: Report a problem (saves the report and opens the issue form).
- App icon: adaptive icon with a monochrome layer for themed icons.

## 1.0.0

First release of AHALLE.

- One generic module. At install it reads the device's own Bluetooth files, finds the patch
  locations, makes the patched files on the device and applies them. No Samsung file is in
  the zip.
- aptX HD, Adaptive (HQ and LL) and Lossless can be selected together with SBC, AAC, aptX
  and LDAC.
- After a firmware update the patched files are made again at the next boot. If that fails,
  nothing is applied and Bluetooth stays stock; the app shows "Firmware not supported".
- App with a codec screen: connected headset, codec in use, every codec the device can send,
  sample rate and bit depth. Enable, Disable, Save report. It remembers the codec chosen for
  each headset.
- Install screen and app in English, Korean, Japanese, Simplified Chinese, Spanish and
  French. Japanese, Chinese, Spanish and French are not reviewed by native speakers.
- Verified on a Galaxy Z Fold7 (SM-F966N, F966NKSUECZK5). Locator support for Galaxy S26
  Ultra and S26 FE firmware, checked on a PC only.
- Bundles Apktool 3.0.3 (Apache-2.0); see NOTICE.
