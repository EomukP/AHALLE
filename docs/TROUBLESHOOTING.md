# Troubleshooting

## Where to look first

- The install log: `/data/adb/ahalle/install.log`
- The module status: `su -c 'sh /data/adb/modules/ahalle/control.sh status'`
- In the app, Settings > Save report writes a text file with the device facts, the stock
  file hashes, the end of the install log and the current codec state. Bluetooth addresses
  are masked. Attach it, and `install.log`, to a bug report.

## Install messages

If an install step fails, the device is unchanged ("Your device is unchanged").

| Message | Meaning and what to do |
|---|---|
| Root access is required / KernelSU was not found | Install the zip from the KernelSU app |
| The module files are damaged | Download the zip again |
| The Bluetooth audio method of this device could not be determined | Neither the Samsung nor the AOSP audio HAL could be identified, or both are present. Nothing is patched |
| This device's firmware is not supported yet | The locator could not find every patch location in your stock files. Send `install.log` |
| This device's Bluetooth app is not supported yet | Same, for `Bluetooth.apk` |
| The previous version is enabled, so the original files cannot be read | Tap Disable in the app, reboot, then install again |
| A required system file could not be read | The stock file is missing or unreadable. Send the report |

## Status line

`control.sh status` prints one of these:

| Status | Meaning |
|---|---|
| `active; exact APK/native/HAL hashes verified` | The patched files are mounted and match the trusted hashes |
| `activating` | A boot or in-app activation is running. Wait for it (about 4 minutes after boot) |
| `trial: watchdog armed` | Activation is waiting to be kept. If Bluetooth exits, stock is restored |
| `stock hashes match; inactive` | Nothing is applied |
| `unsupported firmware; ...` | The stock files changed after an update and the new patched files could not be made. Bluetooth stays stock |
| `recovery pending; use Action or rollback` | A rollback did not finish. Run `control.sh rollback` or Action |

## Common problems

- **No sound after changing the sample rate.** Switch the headset off and on.
- **The codec went back to 44.1 kHz after a reboot.** The app selects your last choice
  again when the headset connects. It waits up to 30 seconds for the module; if the log
  `files/restore.log` of the app says `bridge not reachable`, reconnect the headset.
- **Firmware update.** At boot AHALLE makes its files again if the stock files changed. If it
  cannot, it applies nothing and the app shows "Firmware not supported".

## Undoing everything

Tap Disable in the app, or run `su -c 'sh /data/adb/modules/ahalle/control.sh rollback'`.
Both remove the mounts, restore the changed properties and check that the stock hashes are
back. Because nothing is written to the system partitions, a reboot while the module is
disabled also returns to stock. Uninstalling the module does the same and removes the app.
