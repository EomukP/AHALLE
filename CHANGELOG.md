# Changelog

## 1.0.0

First release of AHALLE.

- One generic module. At install it reads the phone's own Bluetooth files, finds the patch
  locations, makes the patched files on the phone and applies them. No Samsung file is in
  the zip.
- aptX HD, Adaptive (HQ and LL) and Lossless can be selected together with SBC, AAC, aptX
  and LDAC.
- After a firmware update the patched files are made again at the next boot. If that fails,
  nothing is applied and Bluetooth stays stock; the app shows "Firmware not supported".
- App with a codec screen: connected headset, codec in use, every codec the phone can send,
  sample rate and bit depth. Enable, Disable, Save report. It remembers the codec chosen for
  each headset.
- Install screen and app in English, Korean, Japanese, Simplified Chinese, Spanish and
  French. Japanese, Chinese, Spanish and French are not reviewed by native speakers.
- Verified on a Galaxy Z Fold7 (SM-F966N, F966NKSUECZK5). Locator support for Galaxy S26
  Ultra and S26 FE firmware, checked on a PC only.
- Bundles Apktool 3.0.3 (Apache-2.0); see NOTICE.
