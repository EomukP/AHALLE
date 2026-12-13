# SPDX-License-Identifier: GPL-2.0-only
"""Package only locally built payloads; never copy another device's audio proofs."""

import hashlib
import json
import shutil
import sys
import zipfile
from pathlib import Path

from ahalle.artifacts import read_manifest, verify_native_validation
from ahalle.profiles import load_profile
from ahalle.validation import validate_evidence
from build_settings_app import PACKAGE, VERSION_CODE, VERSION_NAME, settings_sources_fingerprint

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / "build"
DIST = ROOT / "dist"


def sha(data):
    return hashlib.sha256(data).hexdigest()


def check_versions(settings_apk):
    """The module, the app sources and the built APK must all carry the same version."""
    prop = dict(line.split("=", 1) for line in (ROOT / "module/module.prop").read_text().splitlines() if "=" in line)
    gradle = (ROOT / "tools/android-app/build.gradle").read_text()
    manifest = (ROOT / "tools/android-app/AndroidManifest.xml").read_text()
    problems = []
    if prop.get("version") != VERSION_NAME or prop.get("versionCode") != str(VERSION_CODE):
        problems.append(f"module.prop says {prop.get('version')} ({prop.get('versionCode')}), the app build says {VERSION_NAME} ({VERSION_CODE})")
    if f"versionCode {VERSION_CODE}\n" not in gradle.replace("\r\n", "\n") or f"versionName '{VERSION_NAME}'" not in gradle:
        problems.append("tools/android-app/build.gradle does not set the same versionCode and versionName")
    if f'android:versionCode="{VERSION_CODE}"' not in manifest or f'android:versionName="{VERSION_NAME}"' not in manifest:
        problems.append("tools/android-app/AndroidManifest.xml does not set the same versionCode and versionName")
    with zipfile.ZipFile(settings_apk) as apk:
        if VERSION_NAME.encode("utf-16-le") not in apk.read("AndroidManifest.xml"):
            problems.append(f"the built settings APK does not carry versionName {VERSION_NAME}; rebuild it")
    if problems:
        raise ValueError("Version mismatch: " + "; ".join(problems))


def main(generic=False):
    profile = load_profile()
    tests = json.loads((ROOT / "evidence/ll-offline-tests.json").read_text())
    validate_evidence(tests, profile)
    manifest = read_manifest(profile, BUILD)
    verify_native_validation(profile, BUILD)
    settings = json.loads((BUILD / "settings-app-build.json").read_text())
    settings_apk = BUILD / "AHALLE-settings.apk"
    if (
        settings.get("schema") != 1
        or settings.get("package") != PACKAGE
        or settings.get("version_code") != VERSION_CODE
        or settings.get("sources_sha256") != settings_sources_fingerprint()
        or settings.get("apk_sha256") != sha(settings_apk.read_bytes())
    ):
        raise ValueError("Settings APK is stale or changed; run tools/build_settings_app.py")
    stage = BUILD / "package"
    shutil.rmtree(stage, ignore_errors=True)
    shutil.copytree(
        ROOT / "module",
        stage,
        ignore=shutil.ignore_patterns(
            "proofs",
            "state",
            "payload",
            "*.dex",
            "payloads.sha256",
            "policy.sha256",
            ".no-auto",
            "disable",
            "remove",
            ".enable-*",
            "telemetry.json",
            "*.jsonl",
        ),
    )
    (stage / "device-profile").write_text(profile.runtime_id + "\n", newline="\n")
    # The module names the phone it was built for and refuses every other model/firmware.
    device = profile.device
    guard = f"model={device['model']}\nincremental={device['incremental']}\nname={device['name']}\n"
    if device.get("build_id"):
        guard += f"build_id={device['build_id']}\n"
    (stage / "device-guard").write_text(guard, newline="\n")
    label = f"{device['name']} ({device['model']})"
    prop_lines = []
    for line in (stage / "module.prop").read_text().splitlines():
        if line.startswith("name="):
            line = f"name=AHALLE - {label}"
        elif line.startswith("author="):
            line = "author=EomukP, based on Shizuka by EmilyTsum"
        elif line.startswith("description="):
            line = (
                f"description=Enables aptX HD, Adaptive, LL and Lossless on {label}, firmware "
                f"{device['incremental']} only. Exact stock hashes required; other phones and firmware are refused. Unofficial."
            )
        prop_lines.append(line)
    (stage / "module.prop").write_text("\n".join(prop_lines) + "\n", newline="\n")
    (stage / "inputs.sha256").write_text(profile.input_manifest(), newline="\n")
    shutil.copy2(ROOT / "LICENSE", stage / "LICENSE")
    (stage / "payload").mkdir()
    (stage / "proofs").mkdir()
    entries = []
    for entry in manifest:
        path = BUILD / entry["output"]
        if sha(path.read_bytes()) != entry["output_sha256"]:
            raise SystemExit(f"Build output changed after verification: {path.name}")
        shutil.copy2(path, stage / "payload" / path.name)
        entries.append(f"{entry['output_sha256']} {path.name}\n")
    hashes = "".join(entries)
    (stage / "payloads.sha256").write_text(hashes, newline="\n")
    (stage / "proofs/offline-ready").write_text(sha(hashes.encode()) + "\n", newline="\n")
    # A profile may pin the exact payload set that was heard on its own device. Only a
    # byte-identical build inherits it; any other build still needs a bounded trial.
    pinned = profile.path.with_name("verified-payloads.sha256")
    pinned_proof = pinned.is_file() and pinned.read_text() == hashes
    if pinned_proof:
        (stage / "proofs/verified-payloads.sha256").write_text(hashes, newline="\n")
    shutil.copy2(BUILD / "status-dex/classes.dex", stage / "status.dex")
    shutil.copy2(BUILD / "policy-dex/classes.dex", stage / "policy.dex")
    (stage / "policy.sha256").write_text(sha((stage / "policy.dex").read_bytes()) + "\n", newline="\n")
    shutil.copy2(settings_apk, stage / "settings.apk")
    (stage / "settings.sha256").write_text(settings["apk_sha256"] + "\n", newline="\n")
    for src, name in [
        (ROOT / "config/config.example.conf", "config.example.conf"),
        (ROOT / "config/CONFIG-GUIDE.txt", "CONFIG-GUIDE.txt"),
    ]:
        shutil.copy2(src, stage / name)
    if generic:
        make_generic(stage)
    DIST.mkdir(exist_ok=True)
    properties = dict(
        line.split("=", 1)
        for line in (stage / "module.prop").read_text().splitlines()
        if "=" in line
    )
    output = DIST / (f"AHALLE-{properties['version']}.zip" if generic else f"AHALLE-{profile.runtime_id}-{properties['version']}.zip")
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED) as archive:
        for path in sorted(stage.rglob("*")):
            if path.is_file():
                archive.write(path, path.relative_to(stage))
    with zipfile.ZipFile(output) as archive:
        if archive.testzip() is not None:
            raise SystemExit("Archive verification failed.")
        if "proofs/verified-payloads.sha256" in archive.namelist() and not pinned_proof and not generic:
            raise SystemExit("A new build must not inherit an audio verification proof.")
        if sha(archive.read("settings.apk")) != settings["apk_sha256"]:
            raise SystemExit("Packaged settings APK hash mismatch.")
        for entry in [] if generic else manifest:
            if sha(archive.read("payload/" + entry["output"])) != entry["output_sha256"]:
                raise SystemExit("Packaged payload hash mismatch.")
    print(output)


def make_generic(stage):
    """One package for any supported phone: no patched files, the phone makes its own at install."""
    ondevice = BUILD / "ondevice"
    raw = {"native.raw": BUILD / "native-payload.raw.elf", "hal.raw": BUILD / "hal-payload.raw.elf"}
    for path in [ondevice / "ahalle-tools.jar", ondevice / "apktool.jar", *raw.values()]:
        if not path.is_file():
            raise SystemExit(f"Generic package needs {path} (tools/build_ondevice_tools.py, then the payload build)")
    for name in ["device-guard", "inputs.sha256", "payloads.sha256", "proofs/offline-ready", "proofs/verified-payloads.sha256"]:
        (stage / name).unlink(missing_ok=True)
    shutil.rmtree(stage / "payload", ignore_errors=True)
    (stage / "device-profile").write_text("generated\n", newline="\n")
    generic = stage / "generic"
    (generic / "recipes").mkdir(parents=True)
    shutil.copy2(ondevice / "ahalle-tools.jar", generic / "tools.jar")
    # Apktool is redistributed in the zip: ship its license texts and the project notice with it.
    shutil.copy2(ROOT / "NOTICE", stage / "NOTICE")
    shutil.copy2(ROOT / "third-party" / "APKTOOL-LICENSES.txt", generic / "APKTOOL-LICENSES.txt")
    shutil.copy2(ondevice / "apktool.jar", generic / "apktool.jar")
    for name, path in raw.items():
        shutil.copy2(path, generic / name)
    for recipe in sorted((ROOT / "profiles/recipes").glob("*.json")):
        shutil.copy2(recipe, generic / "recipes" / recipe.name)
    lines = []
    for line in (stage / "module.prop").read_text().splitlines():
        if line.startswith("name="):
            line = "name=AHALLE"
        elif line.startswith("description="):
            line = (
                "description=aptX HD Adaptive LL Lossless Enabler - enables them on supported Samsung phones. "
                "Makes its own patched Bluetooth files from the phone's stock files at install. "
                "Verified only on Snapdragon (Qualcomm) Galaxy phones; Exynos is not verified. Unofficial."
            )
        lines.append(line)
    (stage / "module.prop").write_text("\n".join(lines) + "\n", newline="\n")


if __name__ == "__main__":
    try:
        # Checked here, not in main(): tests call main() with a throwaway repository.
        check_versions(BUILD / "AHALLE-settings.apk")
        main("--generic" in sys.argv)
    except (ValueError, OSError) as error:
        raise SystemExit(str(error)) from error
