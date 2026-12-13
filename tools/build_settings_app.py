#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-only
"""Build the native AHALLE companion app and bind it to its sources."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess

import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from ahalle.project import tool  # noqa: E402

APP = ROOT / "tools/android-app"
BUILD = ROOT / "build"
VERSION_CODE = 24
VERSION_NAME = "1.0.0-beta.3"
PACKAGE = "io.github.eomukp.ahalle"


def settings_sources_fingerprint():
    """Stable fingerprint independent of machine-local Gradle state/signing keys."""
    files = [Path(__file__).resolve()]
    files.extend(path for path in APP.rglob("*") if path.is_file()
                 and not {".gradle", "build", ".idea"}.intersection(path.relative_to(APP).parts)
                 and path.name not in {"local.properties", ".DS_Store"}
                 and path.suffix not in {".jks", ".keystore"})
    result = hashlib.sha256()
    # Sort by POSIX string: WindowsPath ordering is case-insensitive and would change the digest.
    for path in sorted(files, key=lambda p: p.relative_to(ROOT).as_posix()):
        result.update(path.relative_to(ROOT).as_posix().encode() + b"\0")
        result.update(path.read_bytes() + b"\0")
    return result.hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", default=os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME"))
    parser.add_argument("--gradle-user-home", default=os.environ.get("GRADLE_USER_HOME"))
    args = parser.parse_args()
    if not args.sdk:
        raise SystemExit("Set ANDROID_SDK_ROOT or pass --sdk.")
    sdk = Path(args.sdk).expanduser().resolve()
    tools = sdk / "build-tools/35.0.0"
    for file in (tool(tools, "apksigner"), sdk / "platforms/android-35/android.jar"):
        if not file.is_file():
            raise SystemExit(f"Required Android SDK file is missing: {file}")
    BUILD.mkdir(exist_ok=True)
    env = dict(os.environ, ANDROID_HOME=str(sdk), ANDROID_SDK_ROOT=str(sdk))
    if args.gradle_user_home:
        env["GRADLE_USER_HOME"] = str(Path(args.gradle_user_home).expanduser().resolve())
    before = settings_sources_fingerprint()
    if os.name == "nt":
        # The project ships only the POSIX gradlew script; run the same wrapper jar directly.
        gradle = ["java", "-classpath", str(APP / "gradle/wrapper/gradle-wrapper.jar"), "org.gradle.wrapper.GradleWrapperMain"]
    else:
        gradle = [str(APP / "gradlew")]
    subprocess.run([*gradle, "--no-daemon", "--console=plain", "assembleRelease"], cwd=APP, env=env, check=True)
    unsigned = BUILD / "settings-app-gradle/outputs/apk/release/android-app-release-unsigned.apk"
    if not unsigned.is_file():
        candidates = list((BUILD / "settings-app-gradle/outputs/apk/release").glob("*-release-unsigned.apk"))
        if len(candidates) != 1:
            raise SystemExit("Expected one unsigned settings APK.")
        unsigned = candidates[0]
    key = Path(env.get("AHALLE_SETTINGS_KEYSTORE", str(BUILD / "settings-signing/ahalle-settings.jks"))).expanduser()
    key.parent.mkdir(parents=True, exist_ok=True)
    java_home = env.get("JAVA_HOME")
    keytool = str(Path(java_home) / "bin/keytool") if java_home else shutil.which("keytool")
    if not keytool:
        raise SystemExit("A JDK with keytool is required.")
    if not key.exists():
        subprocess.run([keytool, "-genkeypair", "-keystore", str(key), "-storepass", "ahalle-local-build", "-keypass", "ahalle-local-build", "-alias", "settings", "-keyalg", "RSA", "-keysize", "3072", "-validity", "10000", "-dname", "CN=AHALLE Settings Local Build"], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        key.chmod(0o600)
    output = BUILD / "AHALLE-settings.apk"
    subprocess.run([str(tool(tools, "apksigner")), "sign", "--ks", str(key), "--ks-key-alias", "settings", "--ks-pass", "pass:ahalle-local-build", "--key-pass", "pass:ahalle-local-build", "--out", str(output), str(unsigned)], check=True, env=env)
    subprocess.run([str(tool(tools, "apksigner")), "verify", "--verbose", str(output)], check=True, env=env)
    after = settings_sources_fingerprint()
    if before != after:
        raise SystemExit("Settings sources changed during the build. Rebuild the companion.")
    record = {"schema": 1, "package": PACKAGE, "activity": PACKAGE + ".MainActivity", "sources_sha256": after,
              "apk_sha256": hashlib.sha256(output.read_bytes()).hexdigest(), "version_code": VERSION_CODE, "version_name": VERSION_NAME}
    (BUILD / "settings-app-build.json").write_text(json.dumps(record, indent=2) + "\n", newline="\n")
    print(json.dumps({"apk": str(output), **record}, indent=2))


if __name__ == "__main__":
    main()
