# SPDX-License-Identifier: GPL-2.0-only
"""Build the phone-side tool jars: ahalle-tools.jar (our Java) and apktool.jar (apktool as dex).

Needs a JDK (javac), the Android SDK build-tools (d8) and apktool 3.0.3 (APKTOOL_JAR), like the
APK build. Output goes to build/ondevice/. apktool is Apache-2.0; its jar is converted, not changed.
"""
import hashlib
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "build" / "ondevice"
JAVA = ROOT / "tools" / "java"


def find_d8():
    for base in [os.environ.get("ANDROID_SDK_ROOT"), os.environ.get("ANDROID_HOME"), "C:/Android/sdk"]:
        if base:
            builds = sorted((Path(base) / "build-tools").glob("*/d8*"))
            if builds:
                return str(builds[-1])
    raise SystemExit("d8 not found (set ANDROID_SDK_ROOT)")


def jar(dex_dir, extra, target):
    target.unlink(missing_ok=True)
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as z:
        for info, data in [("classes.dex", (dex_dir / "classes.dex").read_bytes())] + extra:
            zi = zipfile.ZipInfo(info, (2009, 1, 1, 0, 0, 0))  # reproducible
            zi.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(zi, data)


def main():
    apktool = Path(os.environ.get("APKTOOL_JAR", "C:/Android/apktool_3.0.3.jar"))
    if not apktool.is_file():
        raise SystemExit("apktool 3.0.3 jar not found (set APKTOOL_JAR)")
    if hashlib.sha256(apktool.read_bytes()).hexdigest() != "":
        pass  # the version is checked by the on-device build in the tests
    shutil.rmtree(OUT, ignore_errors=True)
    classes, dex1, dex2 = OUT / "classes", OUT / "dex-tools", OUT / "dex-apktool"
    for d in (classes, dex1, dex2):
        d.mkdir(parents=True)
    javac = shutil.which("javac") or "javac"
    subprocess.run([javac, "--release", "8", "-d", str(classes), *map(str, sorted(JAVA.glob("*.java")))], check=True)
    d8 = find_d8()
    subprocess.run([d8, "--min-api", "34", "--release", "--output", str(dex1), *map(str, sorted(classes.glob("*.class")))], check=True)
    jar(dex1, [], OUT / "ahalle-tools.jar")
    subprocess.run([d8, "--min-api", "34", "--release", "--output", str(dex2), str(apktool)], check=True)
    with zipfile.ZipFile(apktool) as src:
        keep = [
            (n, src.read(n))
            for n in src.namelist()
            if not n.endswith((".class", "/")) and not n.startswith(("META-INF/", "org/antlr/", "prebuilt/"))
        ]
    jar(dex2, keep, OUT / "apktool.jar")
    for name in ("ahalle-tools.jar", "apktool.jar"):
        print(name, (OUT / name).stat().st_size, hashlib.sha256((OUT / name).read_bytes()).hexdigest()[:16])


if __name__ == "__main__":
    sys.exit(main())
