# Building

Requirements: Python 3.10+ with pyelftools, capstone and unicorn (`requirements.txt`); a C++17
compiler; JDK 17+; Android SDK platform 35 and build-tools 35; NDK r26b; Apktool 3.0.3
(`APKTOOL_JAR`). Stock Samsung files are not in this repository; put them in the folder named
by `AHALLE_INPUTS`. Developed and verified in WSL (Ubuntu) with a Windows host for the app.

```sh
python tools/build_ondevice_tools.py   # tools.jar and the dex-converted Apktool
python tools/build_settings_app.py     # the AHALLE app
python tools/verify_offline.py         # full offline verification
python tools/package.py --generic      # dist/AHALLE-<version>.zip
```

Environment: `AHALLE_PROFILE`, `AHALLE_INPUTS`, `AHALLE_NDK_BIN`, `JAVA_HOME`,
`ANDROID_SDK_ROOT`.

`tests/policy_lifecycle_test.py` is timing-sensitive and can fail once; run it again.
