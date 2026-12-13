#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-only
"""Regenerates profiles/recipes/{seh,aosp}.json from the reference firmware files.

usage: make_recipes.py INPUTS_FOLD7 INPUTS_S26U [INPUTS_S26FE]

The reference files are the stock files of the reference phones (never shipped). The optional
S26 FE folder adds reviewed alternates for functions the compiler laid out differently there.
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from ahalle import recipe  # noqa: E402
from ahalle.backends import samsung_core as sd  # noqa: E402


def main(argv):
    fold7, s26u = Path(argv[1]), Path(argv[2])
    fe = Path(argv[3]) if len(argv) > 3 else None
    out = ROOT / "profiles/recipes"
    seh = recipe.build(sd.layout(sd.F966N_PROFILE), fold7 / "libbluetooth_jni.so",
                       fold7 / "libsehbluetooth_audio_session_aidl.so", "seh",
                       sd.recipe_meta(sd.layout(sd.F966N_PROFILE)))
    if fe is not None:
        # IsOffloadCodecConfigurationValid has the same body and signature in the S26 FE HAL
        # (session type 2/11 test, then the codec tag switch); only its prologue differs.
        recipe.add_variant(seh, "hal.validate", fe / "libsehbluetooth_audio_session_aidl.so", "S26 FE HAL", 8)
    aosp = recipe.build(sd.layout(sd.S26U_PROFILE), s26u / "libbluetooth_jni.so",
                        s26u / "libbluetooth_audio_session_aidl.so", "aosp",
                        sd.recipe_meta(sd.layout(sd.S26U_PROFILE)))
    for name, rec in (("seh", seh), ("aosp", aosp)):
        recipe.dump(rec, out / f"{name}.json")
        print(name, len(rec["items"]), "items,", len(rec["failed"]), "failed", sorted(rec["failed"]))


main(sys.argv)
