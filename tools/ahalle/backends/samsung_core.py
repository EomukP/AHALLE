# SPDX-License-Identifier: GPL-2.0-only
"""Samsung native ABI, hook offsets and patch construction. Not a generic device driver."""

import hashlib
import io
import json
import os
import struct
import subprocess

from elftools.elf.elffile import ELFFile

from ..project import BUILD, ROOT, inputs_dir, native_options, ndk_bin, tool

SRC = ROOT / "src"
DRIVER_SRC = SRC / "backends/samsung_core"

F966N_PROFILE = "seh"
S26U_PROFILE = "aosp"

# Every hook name any layout can use; the payload source references all of them.
ALL_HOOKS = {
    "native": (
        "prs_cfg bld_cfg to_hal enabled specific vendor new_type supported prepare callback user "
        "factory supported_ss source_index init_codec vendor_source_index provider_index type_eq "
        "equal vendor_type_eq hd_type_eq hd_equal ll_selectable ll_sep_index ll_msg_send hal_codec"
    ).split(),
    "hal": ["validate"],
}

# Emulated dispatch prefixes and their stock leaves (tests/dispatch_emulation_check.py).
BASE_ROUTES = {
    "hal": (
        0x8561C4,
        {
            0x856430: "sbc",
            0x85641C: "aac",
            0x8561E0: "aptx-converter",
            0x85645C: "ldac",
            0x856470: "adaptive",
            0x856344: "ssc",
            0x856648: "unknown",
        },
    ),
    "offload": (
        0x64961C,
        {
            0x649678: "sbc",
            0x649734: "aac",
            0x649658: "aptx-frame4",
            0x649724: "hd-frame8",
            0x64963C: "ldac-frame16",
            0x64972C: "adaptive-frame64",
            0x649670: "ssc-frame32",
            0x6496F0: "unknown",
        },
    ),
}

OFFLOAD_ROUTE = BASE_ROUTES["offload"]
ROUTES_BY_PROFILE = {
    # F966NKSUECZK5: setup_codec is shifted by +0x250, bta_av_offload_req is unchanged.
    F966N_PROFILE: {
        "hal": (
            0x856414,
            {
                0x856680: "sbc",
                0x85666C: "aac",
                0x856430: "aptx-converter",
                0x8566AC: "ldac",
                0x8566C0: "adaptive",
                0x856594: "ssc",
                0x856898: "unknown",
            },
        ),
        "offload": OFFLOAD_ROUTE,
    },
}

# Per-firmware address tables. Each table is pinned to the exact stock input hashes of its
# profile; the Fold7 table was derived from the F966NKSUECZK5 MiniDebugInfo symbols and every
# entry lands on the same function (or the same instruction) as its reference counterpart.
LAYOUTS = {
    F966N_PROFILE: {
        "native": {
            "prs_cfg": 0x9BACA0,
            "bld_cfg": 0x9BA4A8,
            "to_hal": 0x8739A8,
            "enabled": 0x8750A0,
            "specific": 0x95A604,
            "vendor": 0x9EA488,
            "new_type": 0x3FB8E4,
            "supported": 0x3F5DE4,
            "prepare": 0x3F78C4,
            "callback": 0x3F8228,
            "user": 0x95A9EC,
            "factory": 0x95A32C,
            "supported_ss": 0x95C8B8,
            "source_index": 0x95D088,
            "init_codec": 0x9608D0,
            "vendor_source_index": 0x9715F8,
            # bluetooth::audio::a2dp::provider::source_codec_index, the callee of
            # A2DP_SourceCodecIndex (bti c; adrp prologue like the reference 0x8000BC).
            "provider_index": 0x7FFF9C,
            "type_eq": 0x95B384,
            "equal": 0x95ABDC,
            "vendor_type_eq": 0x970FA0,
            "hd_type_eq": 0x976B18,
            "hd_equal": 0x976C28,
            "ll_selectable": 0x64AF14,
            "ll_sep_index": 0x653778,
            "ll_msg_send": 0x9B8CB8,
        },
        # Vendor HAL input hash is identical to the reference.
        "hal": {"validate": 0xE988},
        "dispatch": {
            "hal": (0x856414, 0x856430, 0x856418, 0x298, 0x8566A8, 0x856430),
            "offload": (0x64961C, 0x649658, 0x649620, 0x120, 0x649638, 0x649724),
        },
        "slot9_cmp": 0x95ED90,
        "hd_slot": 0x95C8F4,
        "malloc_got": 0xEA65E0,
        "defines": {
            "AHALLE_ADDR_OPERATOR_NEW": 0xE62B38,
            "AHALLE_ADDR_APTX_CTOR": 0x973614,
            "AHALLE_ADDR_APTX_HD_CTOR": 0x97787C,
            "AHALLE_ADDR_APTX_HD_SET_CONFIG": 0x97794C,
            "AHALLE_ADDR_APTX_HD_SET_PEER_CAPS": 0x977E70,
            "AHALLE_ADDR_PROPERTY_GET": 0xDF5474,
            "AHALLE_ADDR_PEER_FIND": 0x654D68,
            "AHALLE_ADDR_PEER_CACHE": 0xF14368,
            "AHALLE_ADDR_ALARM_NEW": 0xDEEE4C,
            "AHALLE_ADDR_ALARM_SET": 0xDEFA1C,
            "AHALLE_ADDR_FREE_GOT": 0xEA6568,
            "AHALLE_ADDR_UI_META": 0xEAE890,
            "AHALLE_ADDR_UI_VECTOR": 0xEAE6C0,
        },
        "routes": ROUTES_BY_PROFILE[F966N_PROFILE],
    },
}


# SM-S948U1 / S948U1UEU5BZJA (Galaxy S26 Ultra). The audio HAL is AOSP only, so the two Samsung
# converter hooks (to_hal, enabled) are replaced by one getHalCodecConfiguration hook, the HAL
# validator lives in libbluetooth_audio_session_aidl.so and takes AOSP codecType 8, and private
# aptX LL is not enabled (no slot-9 init, no dispatch veneers). Addresses come from the stock
# image's MiniDebugInfo symbols; nothing here has run on a device.
_S26_NATIVE = dict(LAYOUTS[F966N_PROFILE]["native"])
del _S26_NATIVE["to_hal"], _S26_NATIVE["enabled"]
_S26_NATIVE["hal_codec"] = 0x8499C4
LAYOUTS[S26U_PROFILE] = {
    "native": _S26_NATIVE,
    "hal": {"validate": 0x2FF60},
    "hal_file": "libbluetooth_audio_session_aidl.so",
    "aosp": True,
    "hal_type": 8,
    "ll": False,
    "dispatch": {"offload": (0x64961C, 0x649658, 0x649620, 0x120, 0x649638, 0x649724)},
    "slot9_cmp": None,
    "hd_slot": 0x95C8F4,
    "malloc_got": 0xEA65E0,
    "defines": {
        "AHALLE_ADDR_OPERATOR_NEW": 0xE62C00,
        "AHALLE_ADDR_APTX_CTOR": 0x973614,
        "AHALLE_ADDR_APTX_HD_CTOR": 0x97787C,
        "AHALLE_ADDR_APTX_HD_SET_CONFIG": 0x97794C,
        "AHALLE_ADDR_APTX_HD_SET_PEER_CAPS": 0x977E70,
        "AHALLE_ADDR_PROPERTY_GET": 0xDF5544,
        "AHALLE_ADDR_PEER_FIND": 0x654D68,
        "AHALLE_ADDR_PEER_CACHE": 0xF14368,
        "AHALLE_ADDR_ALARM_NEW": 0xDEEF1C,
        "AHALLE_ADDR_ALARM_SET": 0xDEFAEC,
        "AHALLE_ADDR_FREE_GOT": 0xEA6568,
        "AHALLE_ADDR_UI_META": 0xEAE890,
        "AHALLE_ADDR_UI_VECTOR": 0xEAE6C0,
        "AHALLE_ADDR_BTA_AV_CO": 0xF14360,
        "AHALLE_ADDR_ACTIVE_PEER_CODEC": 0x64AC98,
    },
    "routes": {},
}


def _hex(value):
    if isinstance(value, str):
        return int(value, 16)
    if isinstance(value, list):
        return tuple(_hex(v) for v in value)
    if isinstance(value, dict):
        return {k: _hex(v) for k, v in value.items()}
    return value


def load_ported_layout(path):
    """A layout.json written by tools/port_firmware.py (addresses as hex strings)."""
    data = json.loads(path.read_text())
    if data.get("schema") != 1 or data.get("driver") != "samsung-core":
        raise ValueError(f"Unsupported ported layout: {path}")
    table = {key: _hex(data[key]) for key in ("native", "hal", "dispatch", "slot9_cmp", "hd_slot", "malloc_got", "defines")}
    table["routes"] = {k: (_hex(v["start"]), {_hex(a): n for a, n in v["leaves"].items()}) for k, v in data["routes"].items()}
    return table


def layout(profile_id):
    if profile_id in LAYOUTS:
        return LAYOUTS[profile_id]
    from . import ported_layouts

    path = ported_layouts("samsung-core").get(profile_id)
    if path is None:
        raise ValueError("Samsung-family offsets cannot be used with another profile")
    return load_ported_layout(path)


def spec(profile_id):
    table = layout(profile_id)
    return {
        "native": ("libbluetooth_jni.so", table["native"]),
        "hal": (table.get("hal_file", "libsehbluetooth_audio_session_aidl.so"), table["hal"]),
    }


def address_flags(profile_id):
    table = layout(profile_id)
    flags = [f"-DAHALLE_MALLOC_GOT=0x{table['malloc_got']:x}"]
    flags += [f"-D{name}=0x{value:x}" for name, value in sorted(table["defines"].items())]
    return flags


def branch(src, dst):
    delta = dst - src
    assert delta % 4 == 0 and -(1 << 27) <= delta < (1 << 27)
    return struct.pack("<I", 0x14000000 | ((delta >> 2) & 0x3FFFFFF))


def read_vaddr(elf, addr, size):
    for s in elf.iter_sections():
        if (
            s["sh_type"] != "SHT_NOBITS"
            and s["sh_addr"] <= addr
            and addr + size <= s["sh_addr"] + s["sh_size"]
        ):
            return s.data()[addr - s["sh_addr"] : addr - s["sh_addr"] + size]
    raise RuntimeError("address not in file")


TABLE_ADDRESSES = (
    ("operator_new", "AHALLE_ADDR_OPERATOR_NEW"),
    ("aptx_ctor", "AHALLE_ADDR_APTX_CTOR"),
    ("aptx_hd_ctor", "AHALLE_ADDR_APTX_HD_CTOR"),
    ("aptx_hd_set_config", "AHALLE_ADDR_APTX_HD_SET_CONFIG"),
    ("aptx_hd_set_peer_caps", "AHALLE_ADDR_APTX_HD_SET_PEER_CAPS"),
    ("property_get", "AHALLE_ADDR_PROPERTY_GET"),
    ("peer_find", "AHALLE_ADDR_PEER_FIND"),
    ("peer_cache", "AHALLE_ADDR_PEER_CACHE"),
    ("alarm_new", "AHALLE_ADDR_ALARM_NEW"),
    ("alarm_set", "AHALLE_ADDR_ALARM_SET"),
    ("free_got", "AHALLE_ADDR_FREE_GOT"),
    ("ui_meta", "AHALLE_ADDR_UI_META"),
    ("ui_vector", "AHALLE_ADDR_UI_VECTOR"),
    ("bta_av_co", "AHALLE_ADDR_BTA_AV_CO"),
    ("active_peer_codec", "AHALLE_ADDR_ACTIVE_PEER_CODEC"),
)


def default_addresses():
    """The reference values in src/backends/samsung_core/addresses.h, read from the header itself."""
    import re

    text = (DRIVER_SRC / "addresses.h").read_text(encoding="utf-8")
    return {m[0]: int(m[1], 16) for m in re.findall(r"#define (AHALLE_ADDR_\w+) (0x[0-9a-fA-F]+)", text)}


def table_values(layout_table):
    """Contents of ahalle_table (src/backends/samsung_core/table.h) for one firmware layout."""
    defaults = default_addresses()
    defines = layout_table["defines"]
    values = [defines.get(name, defaults.get(name, 0)) for _, name in TABLE_ADDRESSES]
    values.append(layout_table["malloc_got"])
    return values, layout_table.get("hal_type", 9), 1 if layout_table.get("aosp") else 0


def recipe_meta(layout_table):
    """Per-reference facts the on-device finalizer needs besides the located addresses."""
    defaults = default_addresses()
    return {
        "aosp": bool(layout_table.get("aosp")),
        "ll": bool(layout_table.get("ll", True)),
        "hal_type": layout_table.get("hal_type", 9),
        "table": [{"name": name, "default": defaults.get(name, 0)} for _, name in TABLE_ADDRESSES],
    }


def write_table(raw, elf, symbols, values):
    """Write the address table into the payload bytes at the ahalle_table symbol."""
    addresses, hal_type, aosp = values
    va = symbols["ahalle_table"]
    for sg in elf.iter_segments():
        if sg["p_type"] == "PT_LOAD" and sg["p_vaddr"] <= va < sg["p_vaddr"] + sg["p_filesz"]:
            off = sg["p_offset"] + va - sg["p_vaddr"]
            break
    else:
        raise RuntimeError("ahalle_table is not in a file-backed segment")
    assert bytes(raw[off : off + 8]) == b"AHALLETB", "payload table magic mismatch"
    raw[off + 8 : off + 8 + 8 * len(addresses)] = struct.pack("<" + "Q" * len(addresses), *addresses)
    tail = off + 8 + 8 * len(addresses)
    raw[tail : tail + 8] = struct.pack("<II", hal_type, aosp)


def build(profile):
    table = layout(profile.id)
    layout_values = table_values(table)  # `table` is reused for ELF program headers below
    use_ll = table.get("ll", True)
    BASE = inputs_dir()
    NDK = ndk_bin()
    options = native_options()
    BUILD.mkdir(parents=True, exist_ok=True)
    targets = {target["local_file"]: target for target in profile.targets}
    results = []
    for flavor, (name, functions) in spec(profile.id).items():
        reloc_adrps = {}
        stolen_words = {}
        original = BASE / name
        if hashlib.sha256(original.read_bytes()).hexdigest() != targets[name]["sha256"]:
            raise ValueError("immutable input mismatch")
        with original.open("rb") as f:
            old = ELFFile(f)
            assembly = [
                '.section .text.anchor,"ax",@progbits',
                ".global ahalle_anchor",
                ".hidden ahalle_anchor",
                "ahalle_anchor:",
                " bti c",
                " ret",
                ".text",
            ]
            for suffix, addr in functions.items():
                stolen = read_vaddr(old, addr, 8)
                first, second = struct.unpack("<II", stolen)
                if first == 0xD503245F and second & 0x9F000000 == 0x90000000:
                    imm = ((second >> 29) & 3) | (((second >> 5) & 0x7FFFF) << 2)
                    if imm & (1 << 20):
                        imm -= 1 << 21
                    reloc_adrps[suffix] = (((addr + 4) & ~0xFFF) + (imm << 12), second)
                else:
                    assert first == 0xD503233F, (suffix, hex(first))
                    assert second == 0xF800865E or second & 0xFFC003FF == 0xD10003FF, (
                        suffix,
                        hex(second),
                    )
                stolen_words[suffix] = (first, second)
            # Every known hook gets the same empty trampoline slot (bti c + three traps), whatever
            # the firmware: the payload is firmware-independent. The finalizer below fills the
            # slots of the hooks a layout uses (the two stolen instructions and the branch back);
            # an unused hook keeps its traps instead of running stock code.
            for suffix in ALL_HOOKS[flavor]:
                assembly += [
                    f".global tramp_{suffix}",
                    f".hidden tramp_{suffix}",
                    f"tramp_{suffix}:",
                    " bti c",
                    " brk #0",
                    " brk #0",
                    " brk #0",
                ]
            if flavor == "native":
                assembly += [
                    ".global ahalle_ll_dispatch_hal",
                    "ahalle_ll_dispatch_hal:",
                    " cmp w8, #9",
                    " .inst 0x54000041",
                    " .inst 0x14000000",
                    " cmp w8, #5",
                    " .inst 0x14000000",
                    ".global ahalle_ll_dispatch_offload",
                    "ahalle_ll_dispatch_offload:",
                    " cmp w8, #9",
                    " .inst 0x54000041",
                    " .inst 0x14000000",
                    " cmp w8, #2",
                    " .inst 0x14000000",
                ]
            (BUILD / (flavor + "-tramp.S")).write_text("\n".join(assembly) + "\n", newline="\n")
        exe = BUILD / (flavor + "-payload.elf")
        cmd = [
            str(tool(NDK, "clang++")),
            "--target=aarch64-linux-android34",
            "-std=c++17",
            "-I" + str(SRC),
            "-O2",
            "-ffreestanding",
            "-fno-builtin",
            "-fno-exceptions",
            "-fno-rtti",
            "-fno-stack-protector",
            "-fno-unwind-tables",
            "-fno-asynchronous-unwind-tables",
            "-fvisibility=hidden",
            "-fPIC",
            "-mbranch-protection=standard",
            "-mno-outline-atomics",
            "-nostdlib",
        ]
        cmd += [
            "-DAHALLE_RATE=" + str(options["RATE"]),
            "-DAHALLE_MODE=" + str(options["MODE"]),
            "-DAHALLE_R2=" + str(options["R2"]),
        ]
        if flavor == "hal":
            cmd += ["-DAHALLE_HAL_ONLY"]
        cmd += [
            str(DRIVER_SRC / "payload.cpp"),
            str(DRIVER_SRC / "ui.cpp"),
            str(DRIVER_SRC / "coexist.cpp"),
            str(SRC / "protocol.cpp"),
            str(SRC / "aptx_ll.cpp"),
            str(SRC / "aptx_ll_backend.cpp"),
            str(DRIVER_SRC / "aptx_ll_native.cpp"),
            str(DRIVER_SRC / "aptx_ll_switch.cpp"),
            str(DRIVER_SRC / "layout.cpp"),
            str(DRIVER_SRC / "table.cpp"),
            str(BUILD / (flavor + "-tramp.S")),
            "-Wl,-T," + str(DRIVER_SRC / "payload.ld"),
            "-Wl,-e,ahalle_anchor",
            "-Wl,--no-undefined",
            "-Wl,-Bsymbolic",
            "-Wl,--build-id=none",
            "-Wl,-z,max-page-size=16384",
            "-o",
            str(exe),
        ]
        subprocess.run(cmd, check=True)
        # Firmware-independent link output; identical for every profile (checked by the tests).
        (BUILD / (flavor + "-payload.raw.elf")).write_bytes(exe.read_bytes())
        # AArch64 assembler numeric B operands are offsets; bind trampoline targets explicitly.
        eraw = bytearray(exe.read_bytes())
        with exe.open("rb") as ef:
            ee = ELFFile(io.BytesIO(ef.read()))
            ss = {s.name: s["st_value"] for s in ee.get_section_by_name(".symtab").iter_symbols()}
            for suffix, addr in functions.items():
                branch_va = ss["tramp_" + suffix] + 12
                for sg in ee.iter_segments():
                    if (
                        sg["p_type"] == "PT_LOAD"
                        and sg["p_vaddr"] <= branch_va < sg["p_vaddr"] + sg["p_filesz"]
                    ):
                        off = sg["p_offset"] + branch_va - sg["p_vaddr"]
                        eraw[off - 8 : off] = struct.pack("<II", *stolen_words[suffix])
                        eraw[off : off + 4] = branch(branch_va, addr + 8)
                        if suffix in reloc_adrps:
                            target, word = reloc_adrps[suffix]
                            delta = (target - ((branch_va - 4) & ~0xFFF)) >> 12
                            assert -(1 << 20) <= delta < (1 << 20)
                            imm = delta & 0x1FFFFF
                            word = (
                                (word & 0x9F00001F)
                                | ((imm & 3) << 29)
                                | (((imm >> 2) & 0x7FFFF) << 5)
                            )
                            eraw[off - 4 : off] = struct.pack("<I", word)
                        break
        write_table(eraw, ee, ss, layout_values)
        if flavor == "native" and use_ll:
            for suffix, (_, match, resume, _, _, _) in table["dispatch"].items():
                addr = ss["ahalle_ll_dispatch_" + suffix]
                for sg in ee.iter_segments():
                    if (
                        sg["p_type"] == "PT_LOAD"
                        and sg["p_vaddr"] <= addr < sg["p_vaddr"] + sg["p_filesz"]
                    ):
                        offset = sg["p_offset"] + addr - sg["p_vaddr"]
                        eraw[offset + 8 : offset + 12] = branch(addr + 8, match)
                        eraw[offset + 16 : offset + 20] = branch(addr + 16, resume)
                        break
        exe.write_bytes(eraw)
        patches = []
        raw = bytearray(original.read_bytes())
        payload_segments = []
        with exe.open("rb") as f:
            e = ELFFile(f)
            syms = {s.name: s["st_value"] for s in e.get_section_by_name(".symtab").iter_symbols()}
            assert syms["ahalle_anchor"] == 0x2000000
            rels = [s for s in e.iter_sections() if s["sh_type"] in ["SHT_RELA", "SHT_REL"]]
            assert all(s.num_relocations() == 0 for s in rels), "payload has runtime relocations"
            payload_segments = [
                (dict(x.header), x.data())
                for x in e.iter_segments()
                if x["p_type"] == "PT_LOAD" and x["p_memsz"]
            ]
        with original.open("rb") as f:
            old = ELFFile(f)
            old_segments = [dict(x.header) for x in old.iter_segments()]

            def patch(addr, data):
                for x in old_segments:
                    if (
                        x["p_type"] == "PT_LOAD"
                        and x["p_vaddr"] <= addr
                        and addr + len(data) <= x["p_vaddr"] + x["p_filesz"]
                    ):
                        off = x["p_offset"] + addr - x["p_vaddr"]
                        raw[off : off + len(data)] = data
                        return
                raise RuntimeError("patch outside file-backed LOAD")

            for suffix, addr in functions.items():
                dest = syms["ahalle_" + suffix]
                data = struct.pack("<I", 0xD503245F) + branch(addr + 4, dest)
                patch(addr, data)
                patches.append(
                    {
                        "vaddr": hex(addr),
                        "replacement": data.hex(),
                        "hook": "ahalle_" + suffix,
                        "target": hex(dest),
                    }
                )
            if flavor == "native":
                for suffix, (addr, *_) in table["dispatch"].items() if use_ll else ():
                    data = branch(addr, syms["ahalle_ll_dispatch_" + suffix])
                    patch(addr, data)
                    patches.append(
                        {
                            "vaddr": hex(addr),
                            "replacement": data.hex(),
                            "hook": "dispatch-private-ll-" + suffix,
                        }
                    )
                if use_ll:
                    addr = table["slot9_cmp"]
                    data = struct.pack("<I", 0x71002AFF)
                    patch(addr, data)
                    patches.append(
                        {
                            "vaddr": hex(addr),
                            "replacement": data.hex(),
                            "hook": "initialize-ll-source-slot9",
                        }
                    )
                addr = table["hd_slot"]
                data = struct.pack("<I", 0xD503201F)
                patch(addr, data)
                patches.append(
                    {
                        "vaddr": hex(addr),
                        "replacement": data.hex(),
                        "hook": "enable-hd-slot",
                    }
                )
                # The stock Samsung dispatcher only routes indices 2/3 to the aptX converter.
                # Here w8 is bounded to 4 or 5; preserve LDAC 4, route private Adaptive 5.
                if use_ll:
                    _, _, _, _, addr, target = table["dispatch"]["hal"]
                    data = struct.pack("<I", 0x54000001 | ((((target - addr) // 4) & 0x7FFFF) << 5))
                    patch(addr, data)
                    patches.append(
                        {
                            "vaddr": hex(addr),
                            "replacement": data.hex(),
                            "hook": "dispatch-private-adaptive-to-converter",
                        }
                    )
                # The offload builder has the same bounded 4/5 branch; 5 needs HD framing
                # before ahalle_specific supplies Adaptive's real controller configuration.
                _, _, _, _, addr, target = table["dispatch"]["offload"]
                data = struct.pack("<I", 0x54000001 | ((((target - addr) // 4) & 0x7FFFF) << 5))
                patch(addr, data)
                patches.append(
                    {
                        "vaddr": hex(addr),
                        "replacement": data.hex(),
                        "hook": "dispatch-private-adaptive-offload-builder",
                    }
                )

            # Append a readable program-header mapping; preserve all original virtual addresses.
            def align(n):
                return (n + 0x3FFF) & ~0x3FFF

            metadata_va = 0x1FF0000
            metadata_off = align(len(raw))
            raw.extend(bytes(metadata_off - len(raw)))
            count = len(old_segments) + 1 + len(payload_segments)
            table_size = count * 56
            metadata = {
                "p_type": 1,
                "p_flags": 4,
                "p_offset": metadata_off,
                "p_vaddr": metadata_va,
                "p_paddr": metadata_va,
                "p_filesz": table_size,
                "p_memsz": table_size,
                "p_align": 0x4000,
            }
            raw.extend(bytes(0x4000))
            extra = []
            for h, data in payload_segments:
                assert h["p_vaddr"] >= 0x2000000 and h["p_flags"] & 3 != 3
                off = align(len(raw))
                raw.extend(bytes(off - len(raw)))
                raw.extend(data)
                extra.append(
                    {
                        "p_type": 1,
                        "p_flags": h["p_flags"],
                        "p_offset": off,
                        "p_vaddr": h["p_vaddr"],
                        "p_paddr": h["p_vaddr"],
                        "p_filesz": len(data),
                        "p_memsz": h["p_memsz"],
                        "p_align": 0x4000,
                    }
                )
            ph_types = {
                "PT_NULL": 0,
                "PT_LOAD": 1,
                "PT_DYNAMIC": 2,
                "PT_INTERP": 3,
                "PT_NOTE": 4,
                "PT_SHLIB": 5,
                "PT_PHDR": 6,
                "PT_TLS": 7,
                "PT_GNU_EH_FRAME": 0x6474E550,
                "PT_GNU_STACK": 0x6474E551,
                "PT_GNU_RELRO": 0x6474E552,
                "PT_GNU_PROPERTY": 0x6474E553,
                "PT_AARCH64_MEMTAG_MTE": 0x70000002,
            }
            headers = []
            for h in old_segments:
                h["p_type"] = ph_types.get(h["p_type"], h["p_type"])
                if h["p_type"] == 6:
                    h.update(
                        p_offset=metadata_off,
                        p_vaddr=metadata_va,
                        p_paddr=metadata_va,
                        p_filesz=table_size,
                        p_memsz=table_size,
                    )
                headers.append(h)
            headers += [metadata] + extra
            table = b"".join(
                struct.pack(
                    "<IIQQQQQQ",
                    *[
                        h[k]
                        for k in [
                            "p_type",
                            "p_flags",
                            "p_offset",
                            "p_vaddr",
                            "p_paddr",
                            "p_filesz",
                            "p_memsz",
                            "p_align",
                        ]
                    ],
                )
                for h in headers
            )
            raw[metadata_off : metadata_off + len(table)] = table
            struct.pack_into("<Q", raw, 0x20, metadata_off)
            struct.pack_into("<H", raw, 0x38, count)
        out = BUILD / ("patched-" + name)
        out.write_bytes(raw)
        with out.open("rb") as f:
            check = ELFFile(f)
            for p in patches:
                assert read_vaddr(
                    check, int(p["vaddr"], 16), len(bytes.fromhex(p["replacement"]))
                ) == bytes.fromhex(p["replacement"])
            assert not any(
                x["p_flags"] & 3 == 3 for x in check.iter_segments() if x["p_type"] == "PT_LOAD"
            ), "W+X segment"
        results.append(
            {
                "flavor": flavor,
                "input": name,
                "input_sha256": targets[name]["sha256"],
                "output": out.name,
                "output_sha256": hashlib.sha256(out.read_bytes()).hexdigest(),
                "patches": patches,
                "symbols": {
                    k: hex(v)
                    for k, v in syms.items()
                    if k.startswith("ahalle_") or k.startswith("tramp_")
                },
            }
        )
        print(flavor, "built and verified", out.name)
    apk = BUILD / "patched-Bluetooth.apk"
    if apk.exists():
        results.append(
            {
                "flavor": "apk",
                "input": "Bluetooth.apk",
                "input_sha256": targets["Bluetooth.apk"]["sha256"],
                "output": apk.name,
                "output_sha256": hashlib.sha256(apk.read_bytes()).hexdigest(),
                "patches": [
                    "Bluetooth codec aliases, preferred-profile completion and null active-device guards"
                ],
            }
        )
    runtime = BUILD / "runtime.prop"
    runtime.write_text(
        "persist.vendor.qcom.bluetooth.aptxadaptiver2_1_support="
        + ("true" if int(str(options["R2"])) >= 2 else "false")
        + "\n"
    ,
        newline="\n",
    )
    results.append(
        {
            "flavor": "properties",
            "output": runtime.name,
            "output_sha256": hashlib.sha256(runtime.read_bytes()).hexdigest(),
            "r2": int(str(options["R2"])),
        }
    )
    for entry in results:
        entry["profile_id"] = profile.id
        entry["profile_fingerprint"] = profile.fingerprint
    (BUILD / "patch-manifest.json").write_text(json.dumps(results, indent=2) + "\n", newline="\n")
    return options


HOST_REQUIRES_JNI = True


def host_flags():
    return ["-DAHALLE_R2=3", "-DAHALLE_RATE=96000", "-DAHALLE_MODE=4096"]


def host_cases(jni):
    return [
        ("ll_switch", ["table.cpp"], []),
        ("aptx_ll", ["aptx_ll.cpp", "aptx_ll_backend.cpp"], []),
        ("ll_native_protocol", ["aptx_ll.cpp", "aptx_ll_native.cpp", "table.cpp"], []),
        (
            "ll_ui_registration",
            ["ui.cpp", "protocol.cpp", "aptx_ll.cpp", "aptx_ll_native.cpp", "table.cpp"],
            ["-DAHALLE_UI_TEST_BASE", *jni],
        ),
        ("protocol", ["protocol.cpp"], []),
        ("peer_negotiation", ["protocol.cpp"], []),
        (
            "vendor",
            [
                "protocol.cpp",
                "payload.cpp",
                "layout.cpp",
                "aptx_ll.cpp",
                "aptx_ll_native.cpp",
                "table.cpp",
            ],
            address_flags(F966N_PROFILE),
        ),
        (
            "ui_callback",
            ["ui.cpp", "protocol.cpp", "aptx_ll.cpp", "aptx_ll_native.cpp", "table.cpp"],
            jni,
        ),
        ("layout_stability", ["layout.cpp", "protocol.cpp", "table.cpp"], []),
    ]


def verify_dispatch(profile):
    import sys

    table = layout(profile.id)
    env = dict(os.environ, AHALLE_PROFILE_ID=profile.id)
    if table.get("aosp"):
        # No dispatch emulation exists for the AOSP HAL path yet; check the stock sites only.
        subprocess.run([sys.executable, str(ROOT / "tests/aosp_sites_check.py")], check=True, env=env)
        return
    subprocess.run(
        [sys.executable, str(ROOT / "tests/dispatch_emulation_check.py")], check=True, env=env
    )
    subprocess.run([sys.executable, str(ROOT / "tests/dispatch_check.py")], check=True, env=env)
