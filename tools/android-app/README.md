# AHALLE app

The companion app of the AHALLE module. It is plain Android (`android.app.Activity`, no AndroidX, no
third-party UI library) and talks only to the module's fixed root bridge.

All user-facing text is English. The home screen shows the connected headset and the codec in use,
one card per codec the device can send (selectable ones open a rate and bit-depth choice), and the
module state. Module, Advanced (additional delay) and About are reached from the home screen. The
app supports system dark mode and window insets.

## How it reaches the module

1. The module installs the app and opens a bridge at boot, then writes the bridge's socket name to
   `files/bridge-socket` in the app's private folder.
2. The app connects to that socket and checks that the other end is UID 0.
3. If there is no bridge, the app runs `su` once to start one. The bridge only answers this app's UID.

## Build

Use JDK 17 and an Android SDK containing platform 35 and build-tools 35.0.0:

```sh
JAVA_HOME=/path/to/jdk17 ANDROID_SDK_ROOT=/path/to/sdk python3 tools/build_settings_app.py
```

`build/AHALLE-settings.apk` is signed with a persistent local key at
`build/settings-signing/ahalle-settings.jks`. Keep that key to install future versions over an
existing local build. Set `AHALLE_SETTINGS_KEYSTORE` to choose a persistent key location. This is a
local-build identity, not a release authority.
