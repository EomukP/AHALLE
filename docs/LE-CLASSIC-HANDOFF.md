# LE/Classic handoff

Two APK patches handle the LE Audio and Classic handoff.

- `LeAudioService`: before the stock LE-disable sequence, an already connected A2DP output is
  made the active device. It needs normal media mode, the device in the active LE output group,
  the A2DP policy ALLOWED and A2DP CONNECTED. It changes no connection permissions or
  preferred-profile settings and sends no play command.
- `AdapterService`: a Classic audio profile that is forbidden no longer blocks LE; allowed or
  unknown profiles keep the stock active-device checks.

Tests: 20736 cases for the handoff helper and 2592 for the patched APK logic. The effect on a
device with LE Audio earbuds was not measured here.
