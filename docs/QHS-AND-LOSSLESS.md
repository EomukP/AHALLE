# QHS and Lossless

QHS is an optional Qualcomm high-speed Bluetooth link feature. Setting
`classic_qhs_host_aware=true` turns on two bits of the local controller features
(`1c7d7fcc31` to `1c7d7ffc31`) through a temporary overlay of the device's own
`/vendor/firmware/bt_nvm_loading.xml` (chip family Hamilton). Vendor storage is never changed.

- It is on by default for the Samsung template; the AOSP template does not support it. At boot
  AHALLE sets it if there is no config file yet.
- Activation checks the changed controller features after the reset. Rollback removes only the
  overlay and checks the original controller response.
- `config.sh controller-features` is a read-only query. `local_enabled` does not mean QHS was
  negotiated; the headset and the radio conditions decide.
- Selecting aptX Lossless and playing it was checked by ear on the Fold7. Whether the link is
  really negotiated as lossless is **not verified** (the status shows "Unverified"). The original
  Shizuka project measured Lossless with this option on a Galaxy S25; those measurements have
  not been repeated here.
