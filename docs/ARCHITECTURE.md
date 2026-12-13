# Architecture

## Parts

| Part | Where | Role |
|---|---|---|
| Generator | `generate.sh`, `generic/` | Builds the patched files on the device (install, and again at boot after a firmware update) |
| Lifecycle scripts | `control.sh`, `apply.sh`, `boot-activate.sh`, `confirm.sh` | Mount, verify and roll back |
| Watchers | `watchdog.sh`, `health.sh` | Restore stock if Bluetooth exits |
| Policy and status tools | `policy.dex`, `status.dex` | Java helpers run with `app_process` |
| Bridge | `settings-bridge.sh`, `SettingsBridge` | Lets the app run a fixed set of module scripts as root |
| App | `settings.apk` (`io.github.eomukp.ahalle`) | Codec screen, settings, report |

## Install

`generate.sh` runs four steps: device check, locate (recipe of masked instruction windows),
audio files, Bluetooth app files. The result is under `payload/`. Nothing is mounted.

## Boot

1. `service.sh` starts `boot-activate.sh` in the background, and after `sys.boot_completed`
   runs `settings.sh --prepare`, which installs the app and opens the bridge.
2. `boot-activate.sh` only runs if the owner enabled the module in the app and no
   `disable`/`remove`/`.no-auto` marker exists. It waits (up to 180 s) for a stable
   Bluetooth host session (20 s unchanged), one attempt per session.
3. If the stock files changed, it runs `generate.sh` again. On failure it writes
   `state/regen-failed` and stays stock.
4. `control.sh preflight` checks all input and payload hashes, then `activate` mounts the
   patched files, restarts Bluetooth and the audio HAL, and checks in `/proc/<pid>/maps` and by
   hash that the new processes use the exact patched files. The temporary mounts are then
   removed from zygote, so later restarts see the stock parent view. Zygisk saved
   namespaces are handled too (`zygisk_namespaces`, `snapshot_mount`).
5. `keep-verified` keeps the generation. Until then a 180 s watchdog is armed.

## Recovery

`watchdog.sh` rolls back immediately if the watched Bluetooth process exits while a trial is
armed, and after the time limit otherwise. `health.sh` does the same for a kept generation
(it ends quietly when a shutdown is requested). `control.sh rollback` unmounts, restores
properties and checks the stock hashes.

## The bridge

The bridge is a root process started by the module at boot, by KernelSU Action or by the app's
own `su`. Its socket name is random (`ahalle-settings-<uuid>`) and is written into the app's
private folder. It accepts only the app's UID (checked with peer credentials), runs only
`status`, `config`, `playback`, `control`, `apply`, `confirm`, `compat` and `report`, passes
arguments literally, and limits request size, response size and timeouts.

## State

`state/` holds, among others: `active`, `armed`, `bt.pid` and `hal.pid`, `boot-attempt`,
`regen-failed`, `mounts.tsv`, `boot-activate.log` and `watchdog.log`.
Settings live in `/data/adb/ahalle/config.conf` (see `config/CONFIG-GUIDE.txt`).
