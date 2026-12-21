# Changelog

## 1.0.1

- Removed the in-app update check, its Settings section and the INTERNET permission. KernelSU's own
  update notice (module.prop updateJson) stays.
- Fix: after a module update installed over an active AHALLE, the old bind mounts of the deleted
  payload stayed until reboot and made the stock hash check fail ("input hash mismatch"). They are
  now removed before the check.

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
  sample rate and bit depth. Enable, Disable, Save report, Report a problem. It remembers
  the codec chosen for each headset.
- Update check in the app (off by default): reads the GitHub releases list at most once a
  day, with a Stable channel and a Beta channel, ordered by SemVer. It only notifies; Check
  now offers to open the release page. It never downloads or installs.
- module.prop updateJson points to update.json, so KernelSU can offer a newer release.
- The root bridge: a live bridge for the same app is reused instead of being restarted, and
  the app follows a newer bridge once if its session ended. After boot the app waits up to
  30 seconds for the bridge. The start is logged in state/settings-bridge-starts.log.
- App icon: adaptive icon with a monochrome layer for themed icons.
- Install screen and app in English, Korean, Japanese, Simplified Chinese, Spanish and
  French. Japanese, Chinese, Spanish and French are not reviewed by native speakers.
- Verified on a Galaxy Z Fold7 (SM-F966N), a Galaxy S25 (SM-S931N) and a Galaxy S25+
  (SM-S936N). Locator support for Galaxy S26 Ultra and S26 FE firmware, checked on a PC only.
- Bundles Apktool 3.0.3 (Apache-2.0); see NOTICE.
