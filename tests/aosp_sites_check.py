# SPDX-License-Identifier: GPL-2.0-only
"""Static checks of the AOSP-HAL layout against the stock inputs (no emulation, no device).

Confirms that every patched address holds the instruction the layout assumes. A pass means the
addresses match the stock image; it says nothing about runtime behavior.
"""
import os
import struct
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from elftools.elf.elffile import ELFFile

from ahalle.backends.samsung_core import layout, read_vaddr
from ahalle.profiles import load_profile
from ahalle.project import inputs_dir

PROLOGUE_OK = (0xD503233F, 0xD503245F)  # paciasp / bti c


def word(elf, addr):
    return struct.unpack("<I", read_vaddr(elf, addr, 4))[0]


def main():
    profile = load_profile(os.environ.get("AHALLE_PROFILE"))
    table = layout(profile.id)
    assert table.get("aosp"), "not an AOSP-HAL layout"
    targets = {t["local_file"]: t for t in profile.targets}
    jni = inputs_dir() / "libbluetooth_jni.so"
    hal = inputs_dir() / table["hal_file"]
    problems = []
    with jni.open("rb") as f:
        e = ELFFile(f)
        for name, addr in table["native"].items():
            first = word(e, addr)
            if first not in PROLOGUE_OK:
                problems.append(f"hook {name} @ {addr:#x}: first word {first:#010x} is not paciasp/bti c")
        gate, match, resume, _, bne, target = table["dispatch"]["offload"]
        if word(e, gate) != 0x7100091F:
            problems.append(f"offload gate @ {gate:#x}: {word(e, gate):#010x} is not cmp w8,#2")
        if word(e, gate + 4) & 0xFF00001F != 0x5400000D:
            problems.append(f"offload gate+4 @ {gate + 4:#x}: {word(e, gate + 4):#010x} is not b.le")
        if word(e, bne) & 0xFF00001F != 0x54000001:
            problems.append(f"offload b.ne @ {bne:#x}: {word(e, bne):#010x} is not b.ne")
        if word(e, table["hd_slot"]) & 0xFF00001F != 0x54000000:
            problems.append(f"HD slot @ {table['hd_slot']:#x}: {word(e, table['hd_slot']):#010x} is not b.eq")
    with hal.open("rb") as f:
        e = ELFFile(f)
        addr = table["hal"]["validate"]
        if word(e, addr) != 0xD503233F:
            problems.append(f"HAL validate @ {addr:#x}: {word(e, addr):#010x} is not paciasp")
        if word(e, addr + 4) & 0xFFC003FF != 0xD10003FF:
            problems.append(f"HAL validate+4: {word(e, addr + 4):#010x} is not sub sp,sp,#imm")
    if problems:
        print("\n".join(problems))
        sys.exit(1)
    print(f"{profile.id}: {len(table['native'])} hooks, offload gate, HD slot, HAL validate match the stock inputs")


if __name__ == "__main__":
    main()
