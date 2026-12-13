# How AHALLE works

## What is patched

Three files of the device's Bluetooth stack: the native library (`libbluetooth_jni.so`), the
audio HAL library (`libsehbluetooth_audio_session_aidl.so` on Samsung firmware,
`libbluetooth_audio_session_aidl.so` on AOSP-style firmware) and `Bluetooth.apk`. AHALLE does
not write to the system partitions. It makes patched copies and bind-mounts them over the
originals for the Bluetooth processes, so removing the mounts restores stock.

## Install

The installer runs four steps and prints how long each took:

1. Device check: model, firmware, and which audio HAL kind the device has.
2. Locate: find the patch addresses in your stock files from a recipe of masked
   instruction-window hashes (see [ADDING-A-FIRMWARE.md](ADDING-A-FIRMWARE.md)).
3. Audio files: build the patched native and HAL libraries.
4. App files: patch the Bluetooth APK with Apktool.

Nothing is mounted at install. If a step fails, the device is unchanged.

## Enable

"Enable" records the exact hashes of the patched files as the trusted set, then applies the
mounts and restarts Bluetooth. At every boot the module applies them again only if the
current stock files and the trusted hashes still match.

## Firmware updates

At boot, if the stock files differ from the ones the patched files were made from, AHALLE
makes the patched files again (the same steps as the installer) and trusts the new hashes.
If it cannot, it applies nothing and leaves a marker that the app shows as "Firmware not
supported".

## Safety

- The exact hashes of the stock and patched files are checked before applying and every time
  the status is read. A mismatch is reported (`NOT APPLIED`, `STALE`), not ignored.
- Disable, or `control.sh rollback`, removes the mounts, restores the changed properties and
  checks that the stock hashes are back.
- Files live in `/data/adb/modules/ahalle` and `/data/adb/ahalle` (install log, reports).
