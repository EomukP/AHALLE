# SPDX-License-Identifier: GPL-2.0-only
"""Bounded LL private9 veneers and original Adaptive private5 dispatch."""

import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from elf_query import Binary
from ahalle.backends.samsung_core import F966N_PROFILE, layout
from ahalle.project import inputs_dir

root = Path(__file__).resolve().parents[1]
old = Binary(inputs_dir() / "libbluetooth_jni.so")
new = Binary(root / "build/patched-libbluetooth_jni.so")


def mapped_read(address, size):
    for segment in new.elf.iter_segments():
        if (
            segment["p_type"] == "PT_LOAD"
            and segment["p_vaddr"] <= address
            and address + size <= segment["p_vaddr"] + segment["p_filesz"]
        ):
            return segment.data()[
                address - segment["p_vaddr"] : address - segment["p_vaddr"] + size
            ]
    raise AssertionError(hex(address))


table = layout(os.environ.get("AHALLE_PROFILE_ID", F966N_PROFILE))
for gate, match, resume, size, adaptive, target in table["dispatch"].values():
    start = gate
    a = old.read(start, size)
    b = new.read(start, size)
    for offset in range(0, size, 4):
        if start + offset not in (gate, adaptive):
            assert a[offset : offset + 4] == b[offset : offset + 4], hex(start + offset)
    branch = list(new.md.disasm(new.read(adaptive, 4), adaptive))[0]
    assert branch.mnemonic == "b.ne" and branch.operands[0].imm == target
    jump = list(new.md.disasm(new.read(gate, 4), gate))[0]
    assert jump.mnemonic == "b"
    address = jump.operands[0].imm
    ins = list(new.md.disasm(mapped_read(address, 20), address))
    assert ins[0].mnemonic == "cmp" and ins[0].op_str == "w8, #9"
    assert ins[1].mnemonic == "b.ne" and ins[1].operands[0].imm == address + 12
    assert ins[2].mnemonic == "b" and ins[2].operands[0].imm == match
    # Replaying the pristine comparison preserves the remaining stock branches.
    # Raising the offload bound from 2 to 3 sends aptX HD into the low-codec arm.
    original_cmp = list(old.md.disasm(old.read(gate, 4), gate))[0]
    assert original_cmp.mnemonic == "cmp"
    assert bytes(ins[3].bytes) == old.read(gate, 4), (hex(gate), ins[3].op_str, original_cmp.op_str)
    assert ins[4].mnemonic == "b" and ins[4].operands[0].imm == resume
    print(
        hex(gate),
        "private9 only ->",
        hex(match),
        "; other indices resume original dispatch; private5 branch preserved",
    )
slot9 = table["slot9_cmp"]
old_cmp = list(old.md.disasm(old.read(slot9, 4), slot9))[0]
new_cmp = list(new.md.disasm(new.read(slot9, 4), slot9))[0]
assert old_cmp.op_str == "w23, #9" and new_cmp.op_str == "w23, #0xa"
print(
    "Source initialization extends exclusive bound9 ->10; original0..8 retained, sink indices13+ unchanged"
)
