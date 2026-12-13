# SPDX-License-Identifier: GPL-2.0-only
"""Map a verified reference profile onto another Samsung-family firmware.

Nothing here guesses. Every address is carried over by symbol name (MiniDebugInfo /
dynamic symbols) plus an offset, and then accepted only if the instructions at the new
location match the reference after masking PC-relative immediates. Data addresses are
carried over through the code that references them; GOT slots through their relocation
symbol. Any mismatch raises PortError naming the item, so a firmware whose Bluetooth
code really changed stops here instead of producing a wrong patch.
"""

import bisect
import hashlib
import io
import json
import lzma
import re
import struct
from pathlib import Path

from elftools.elf.elffile import ELFFile
from elftools.elf.relocation import RelocationSection


class PortError(Exception):
    pass


def sha256(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def _sext(value, bits):
    return value - (1 << bits) if value & (1 << (bits - 1)) else value


class Image:
    """An AArch64 shared object with function symbols, GOT relocations and raw reads."""

    def __init__(self, path):
        self.path = Path(path)
        self.raw = self.path.read_bytes()
        elf = ELFFile(io.BytesIO(self.raw))
        self.segments = [s for s in elf.iter_segments() if s["p_type"] == "PT_LOAD"]
        self.exec_segments = [s for s in self.segments if s["p_flags"] & 1]
        self.max_vaddr = max(s["p_vaddr"] + s["p_memsz"] for s in self.segments)
        plt = elf.get_section_by_name(".plt")
        self.plt_range = (plt["sh_addr"], plt["sh_size"]) if plt is not None else (0, 0)
        rows = set()
        tables = [elf]
        debug = elf.get_section_by_name(".gnu_debugdata")
        if debug is not None:
            tables.append(ELFFile(io.BytesIO(lzma.decompress(debug.data()))))
        for table in tables:
            for name in (".symtab", ".dynsym"):
                section = table.get_section_by_name(name)
                if section is None:
                    continue
                for sym in section.iter_symbols():
                    if sym["st_info"]["type"] == "STT_FUNC" and sym["st_value"] and sym.name:
                        rows.add((sym["st_value"] & ~1, sym["st_size"], sym.name))
        self.functions = sorted(rows)
        self.starts = [r[0] for r in self.functions]
        self.by_name = {}
        for start, size, name in self.functions:
            self.by_name.setdefault(name, set()).add((start, size))
        self.got = {}
        for section in elf.iter_sections():
            if not isinstance(section, RelocationSection):
                continue
            symbols = elf.get_section(section["sh_link"])
            for rel in section.iter_relocations():
                if rel["r_info_sym"]:
                    name = symbols.get_symbol(rel["r_info_sym"]).name
                    if name:
                        self.got.setdefault(name, set()).add(rel["r_offset"])

    def read(self, addr, size):
        for s in self.segments:
            if s["p_vaddr"] <= addr and addr + size <= s["p_vaddr"] + s["p_filesz"]:
                off = s["p_offset"] + addr - s["p_vaddr"]
                return self.raw[off : off + size]
        raise PortError(f"{self.path.name}: 0x{addr:x} is not file-backed")

    def word(self, addr):
        return struct.unpack("<I", self.read(addr, 4))[0]

    def containing(self, addr):
        i = bisect.bisect_right(self.starts, addr) - 1
        while i >= 0:
            start, size, name = self.functions[i]
            if start <= addr < start + max(size, 4):
                return start, size, name
            if start + size < addr - 0x100000:
                break
            i -= 1
        return None

    def unique(self, name):
        found = self.by_name.get(name, set())
        return next(iter(found)) if len(found) == 1 else None

    def got_name(self, addr):
        names = [n for n, offsets in self.got.items() if addr in offsets]
        return names[0] if len(names) == 1 else None


# --- instruction normalization -------------------------------------------------------

def is_adrp(w):
    return w & 0x9F000000 == 0x90000000


def adrp_target(w, pc):
    imm = ((w >> 5) & 0x7FFFF) << 2 | (w >> 29) & 3
    return (pc & ~0xFFF) + (_sext(imm, 21) << 12)


def low12_use(w):
    """(base register, byte offset) of ADD-immediate or LDR/STR unsigned-offset, else None."""
    if w & 0xFF800000 == 0x91000000:  # ADD Xd, Xn, #imm{, lsl 12}
        imm = (w >> 10) & 0xFFF
        return (w >> 5) & 31, imm << 12 if (w >> 22) & 1 else imm
    if w & 0x3B000000 == 0x39000000 and not (w >> 26) & 1:  # LDR/STR (unsigned offset, GPR)
        return (w >> 5) & 31, ((w >> 10) & 0xFFF) << (w >> 30)
    return None


def branch_target(w, pc):
    if w & 0x7C000000 == 0x14000000:  # B / BL
        return pc + (_sext(w & 0x3FFFFFF, 26) << 2)
    return None


def normalize(words, base):
    """Mask immediates that legitimately move between builds; keep everything else exact."""
    out, adrp_regs = [], set()
    for i, w in enumerate(words):
        if is_adrp(w):
            adrp_regs.add(w & 31)
            out.append(w & 0x9F00001F)
        elif w & 0x9F000000 == 0x10000000:  # ADR
            out.append(w & 0x9F00001F)
        elif w & 0x7C000000 == 0x14000000:  # B / BL
            out.append(w & 0xFC000000)
        elif w & 0xFF000010 == 0x54000000:  # B.cond
            out.append(w & 0xFF00001F)
        elif w & 0x7E000000 in (0x34000000,):  # CBZ / CBNZ
            out.append(w & 0xFF00001F)
        elif w & 0x7E000000 == 0x36000000:  # TBZ / TBNZ
            out.append(w & 0xFFF8001F)
        elif w & 0x3B000000 == 0x18000000:  # LDR (literal)
            out.append(w & 0xFF00001F)
        elif w & 0xFF8003FF == 0xD10003FF:  # SUB sp, sp, #imm (frame size)
            out.append(w & ~(0xFFF << 10) & 0xFFFFFFFF)
        elif w & 0xFF8003E0 == 0x910003E0:  # ADD Xd, sp, #imm (frame pointer setup)
            out.append(w & ~(0xFFF << 10) & 0xFFFFFFFF)
        elif w & 0x3E000000 == 0x28000000 and (w >> 5) & 31 == 31:  # STP / LDP with sp base
            out.append(w & ~(0x7F << 15) & 0xFFFFFFFF)
        else:
            use = low12_use(w)
            if use is not None and use[0] in adrp_regs:
                out.append(w & ~(0xFFF << 10) & 0xFFFFFFFF)
            else:
                out.append(w)
    return out


class Mapper:
    def __init__(self, ref, new, label):
        self.ref, self.new, self.label = ref, new, label
        self.notes = []

    def _words(self, image, addr, count):
        return list(struct.unpack(f"<{count}I", image.read(addr, 4 * count)))

    def _bl_names(self, image, addr, words):
        names = []
        for i, w in enumerate(words):
            if w & 0xFC000000 == 0x94000000:
                hit = image.containing(branch_target(w, addr + 4 * i))
                names.append(hit[2] if hit else None)
        return names

    def window_matches(self, raddr, naddr, count):
        try:
            a = self._words(self.ref, raddr, count)
            b = self._words(self.new, naddr, count)
        except PortError:
            return False
        if normalize(a, raddr) != normalize(b, naddr):
            return False
        # Calls must still reach the same named functions.
        return self._bl_names(self.ref, raddr, a) == self._bl_names(self.new, naddr, b)

    def plt_slot(self, image, addr):
        """GOT slot loaded by a PLT stub (adrp x16; ldr x17, [x16, #off]; ...), else None."""
        try:
            w1, w2 = image.word(addr), image.word(addr + 4)
        except PortError:
            return None
        use = low12_use(w2)
        if not is_adrp(w1) or (w1 & 31) != 16 or use is None or use[0] != 16:
            return None
        return adrp_target(w1, addr) + use[1]

    def plt(self, addr, what):
        slot = self.plt_slot(self.ref, addr)
        name = self.ref.got_name(slot) if slot is not None else None
        if name is None:
            return None
        slots = self.new.got.get(name, set())
        if len(slots) != 1:
            raise PortError(f"{self.label}/{what}: import {name!r} missing or ambiguous")
        wanted = next(iter(slots))
        found = []
        base, size = self.new.plt_range
        for at in range(base, base + size - 4, 4):
            if self.plt_slot(self.new, at) == wanted:
                found.append(at)
        if len(found) != 1:
            raise PortError(f"{self.label}/{what}: PLT stub for {name!r} not unique")
        self.notes.append(f"{what}: PLT stub of {name}")
        return found[0]

    def callee(self, addr, what, count, wanted=3):
        """A function without a symbol, found through the BL call sites that reach it."""
        sites = []
        for seg in self.ref.exec_segments:
            base, off, size = seg["p_vaddr"], seg["p_offset"], seg["p_filesz"]
            words = struct.unpack_from(f"<{size // 4}I", self.ref.raw, off)
            for i, w in enumerate(words):
                if w & 0xFC000000 == 0x94000000 and branch_target(w, base + 4 * i) == addr:
                    sites.append(base + 4 * i)
                    if len(sites) >= 40:
                        break
        results = {}
        for site in sites:
            if self.ref.containing(site) is None:
                continue
            try:
                mapped = self.code(site, what + " call site", 6)
            except PortError:
                continue
            target = branch_target(self.new.word(mapped), mapped)
            if target is not None:
                results[target] = results.get(target, 0) + 1
                if sum(results.values()) >= wanted:
                    break
        if not results:
            return None
        if len(results) != 1:
            raise PortError(f"{self.label}/{what}: call sites disagree {sorted(hex(v) for v in results)}")
        target = next(iter(results))
        if not self.window_matches(addr, target, count):
            raise PortError(f"{self.label}/{what}: callee body at 0x{target:x} differs")
        self.notes.append(f"{what}: unnamed function found through {sum(results.values())} call sites")
        return target

    def code(self, addr, what, count=8):
        hit = self.ref.containing(addr)
        if hit is None:
            stub = self.plt(addr, what)
            if stub is not None:
                return stub
            callee = self.callee(addr, what, count)
            if callee is not None:
                return callee
            raise PortError(f"{self.label}/{what}: reference 0x{addr:x} has no function symbol")
        rstart, rsize, name = hit
        target = self.new.unique(name)
        if target is None:
            raise PortError(f"{self.label}/{what}: function {name!r} is missing or ambiguous")
        nstart, nsize = target
        offset = addr - rstart
        n = max(2, min(count, (rstart + max(rsize, 8) - addr) // 4))
        candidate = nstart + offset
        if offset < max(nsize, 4) and self.window_matches(addr, candidate, n):
            return candidate
        # Same function, code moved inside it: accept only a unique masked match.
        found = [
            nstart + o
            for o in range(0, max(nsize - 4 * n + 4, 4), 4)
            if self.window_matches(addr, nstart + o, n)
        ]
        if len(found) == 1:
            self.notes.append(f"{what}: {name}+0x{offset:x} moved to +0x{found[0] - nstart:x}")
            return found[0]
        raise PortError(
            f"{self.label}/{what}: {name}+0x{offset:x} changed ({len(found)} matches); manual analysis needed"
        )

    def region(self, start, size, what):
        """A whole region (dispatch prefix) must move as one block."""
        mapped = self.code(start, what, 8)
        if not self.window_matches(start, mapped, size // 4):
            raise PortError(f"{self.label}/{what}: region of 0x{size:x} bytes no longer matches")
        return mapped

    def got(self, addr, what):
        name = self.ref.got_name(addr)
        if name is None:
            raise PortError(f"{self.label}/{what}: 0x{addr:x} is not a unique relocation slot")
        slots = self.new.got.get(name, set())
        if len(slots) != 1:
            raise PortError(f"{self.label}/{what}: relocation for {name!r} missing or ambiguous")
        return next(iter(slots))

    def data(self, addr, what, wanted=3):
        """Carry a data address over through the ADRP/low12 pairs that compute it."""
        refs = []
        page = addr & ~0xFFF
        for seg in self.ref.exec_segments:
            base, off, size = seg["p_vaddr"], seg["p_offset"], seg["p_filesz"]
            words = struct.unpack_from(f"<{size // 4}I", self.ref.raw, off)
            for i, w in enumerate(words):
                if not is_adrp(w) or adrp_target(w, base + 4 * i) != page:
                    continue
                for j in range(i + 1, min(i + 8, len(words))):
                    use = low12_use(words[j])
                    if use and use[0] == (w & 31) and page + use[1] == addr:
                        refs.append((base + 4 * i, base + 4 * j))
                        break
                if len(refs) >= 40:
                    break
        results = {}
        for adrp_at, use_at in refs:
            try:
                n_adrp = self.code(adrp_at, what + " reference", 6)
            except PortError:
                continue
            n_use = n_adrp + (use_at - adrp_at)
            w1, w2 = self.new.word(n_adrp), self.new.word(n_use)
            use = low12_use(w2)
            if not is_adrp(w1) or use is None:
                continue
            value = adrp_target(w1, n_adrp) + use[1]
            results[value] = results.get(value, 0) + 1
            if sum(results.values()) >= wanted:
                break
        if len(results) != 1:
            raise PortError(
                f"{self.label}/{what}: data 0x{addr:x} could not be carried over "
                f"({len(refs)} references, candidates {sorted(hex(v) for v in results)})"
            )
        return next(iter(results))


# --- layout ---------------------------------------------------------------------------

DATA_DEFINES = {"AHALLE_ADDR_PEER_CACHE", "AHALLE_ADDR_UI_META", "AHALLE_ADDR_UI_VECTOR", "AHALLE_ADDR_BTA_AV_CO"}
GOT_DEFINES = {"AHALLE_ADDR_FREE_GOT"}
PAYLOAD_LIMIT = 0x1FF0000  # build() maps its metadata and payload segments above this


def port_layout(ref_table, ref_jni, new_jni, ref_hal, new_hal):
    m = Mapper(Image(ref_jni), Image(new_jni), "libbluetooth_jni")
    if m.new.max_vaddr >= PAYLOAD_LIMIT:
        raise PortError("libbluetooth_jni grew into the payload mapping range")
    out = {"native": {}, "dispatch": {}, "defines": {}, "routes": {}}
    for name, addr in ref_table["native"].items():
        out["native"][name] = m.code(addr, name)
    for kind, (gate, match, resume, size, bne, target) in ref_table["dispatch"].items():
        g = m.region(gate, size, f"dispatch-{kind}")
        delta = g - gate
        same = all(m.window_matches(a, a + delta, 2) for a in (match, resume, bne, target))
        if not same:
            raise PortError(f"libbluetooth_jni/dispatch-{kind}: branch targets moved apart")
        out["dispatch"][kind] = [a + delta for a in (gate, match, resume)] + [size] + [a + delta for a in (bne, target)]
    out["slot9_cmp"] = m.code(ref_table["slot9_cmp"], "slot9_cmp", 4)
    out["hd_slot"] = m.code(ref_table["hd_slot"], "hd_slot", 4)
    out["malloc_got"] = m.got(ref_table["malloc_got"], "malloc_got")
    for name, addr in ref_table["defines"].items():
        if name in GOT_DEFINES:
            out["defines"][name] = m.got(addr, name)
        elif name in DATA_DEFINES:
            out["defines"][name] = m.data(addr, name)
        else:
            out["defines"][name] = m.code(addr, name)
    for kind, (start, leaves) in ref_table["routes"].items():
        out["routes"][kind] = (m.code(start, f"route-{kind}"), {m.code(a, f"route-{kind}-{n}", 2): n for a, n in leaves.items()})
    if sha256(ref_hal) == sha256(new_hal):
        out["hal"] = dict(ref_table["hal"])
        hal_notes = ["vendor HAL is byte-identical to the reference"]
    else:
        h = Mapper(Image(ref_hal), Image(new_hal), "vendor HAL")
        out["hal"] = {name: h.code(addr, name) for name, addr in ref_table["hal"].items()}
        hal_notes = h.notes
    return out, m.notes + hal_notes


def layout_json(profile_id, table, reference):
    hx = lambda v: f"0x{v:X}"
    return {
        "schema": 1,
        "driver": "samsung-core",
        "profile_id": profile_id,
        "reference": reference,
        "native": {k: hx(v) for k, v in table["native"].items()},
        "hal": {k: hx(v) for k, v in table["hal"].items()},
        "dispatch": {k: [hx(x) for x in v] for k, v in table["dispatch"].items()},
        "slot9_cmp": hx(table["slot9_cmp"]),
        "hd_slot": hx(table["hd_slot"]),
        "malloc_got": hx(table["malloc_got"]),
        "defines": {k: hx(v) for k, v in sorted(table["defines"].items())},
        "routes": {
            k: {"start": hx(s), "leaves": {hx(a): n for a, n in sorted(leaves.items())}}
            for k, (s, leaves) in table["routes"].items()
        },
    }


# --- APK smali edits ------------------------------------------------------------------

_LINE_DIRECTIVE = re.compile(r"^(\s*\.line )\d+")


def _norm(line):
    return _LINE_DIRECTIVE.sub(r"\1#", line.rstrip("\r\n"))


def relocate_edits(ref_lines, new_lines, edits, what):
    """Find each edit's surrounding reference code in the new file; context must be unique."""
    ref_n = [_norm(x) for x in ref_lines]
    new_n = [_norm(x) for x in new_lines]
    index = {}
    for i, x in enumerate(new_n):
        index.setdefault(x, []).append(i)
    moved = []
    for edit in edits:
        start, delete = edit["line"], edit["delete"]
        for k in (4, 8, 16, 32, 64):
            lo, hi = max(0, start - k), min(len(ref_n), start + delete + k)
            block = ref_n[lo:hi]
            if not block:
                continue
            hits = [
                i - 0
                for i in index.get(block[0], [])
                if new_n[i : i + len(block)] == block
            ]
            if len(hits) == 1:
                moved.append(dict(edit, line=hits[0] + (start - lo)))
                break
            if not hits:
                raise PortError(f"{what}: code around line {start} changed; manual analysis needed")
        else:
            raise PortError(f"{what}: code around line {start} is not unique")
    return moved


def apply_edits(lines, edits):
    lines = list(lines)
    for edit in reversed(edits):
        start = edit["line"]
        lines[start : start + edit["delete"]] = edit["insert"].splitlines(keepends=True)
    return lines


def port_apk_patches(ref_spec, ref_root, new_root):
    files = []
    for patch in ref_spec["files"]:
        ref_path, new_path = Path(ref_root) / patch["path"], Path(new_root) / patch["path"]
        if not new_path.is_file():
            raise PortError(f"APK: {patch['path']} no longer exists")
        ref_text = ref_path.read_bytes().replace(b"\r\n", b"\n")
        if hashlib.sha256(ref_text).hexdigest() != patch["before_sha256"]:
            raise PortError(f"APK: reference decode of {patch['path']} does not match its profile")
        new_text = new_path.read_bytes().replace(b"\r\n", b"\n")
        new_lines = new_text.decode("utf-8").splitlines(keepends=True)
        if new_text == ref_text:
            edits = patch["edits"]
        else:
            ref_lines = ref_text.decode("utf-8").splitlines(keepends=True)
            edits = relocate_edits(ref_lines, new_lines, patch["edits"], "APK " + patch["path"])
        after = "".join(apply_edits(new_lines, edits)).encode("utf-8")
        files.append(
            {
                "path": patch["path"],
                "before_sha256": hashlib.sha256(new_text).hexdigest(),
                "after_sha256": hashlib.sha256(after).hexdigest(),
                "edits": edits,
            }
        )
    return {"schema": 1, "files": files}


# --- QHS --------------------------------------------------------------------------------

QHS_TAGS = ((161, 0x02, 0x03), (162, 0x00, 0x01))  # (tag, stock disabled, enabled)


def xml_qhs_offsets(xml):
    """Offsets of the value digit in Tag161/Tag162 <Changes0 value="0x0N"/>, if pinned off."""
    text = xml.decode("latin-1")
    offsets = []
    for tag, off_value, on_value in QHS_TAGS:
        m = re.search(rf"<Tag{tag}>(.*?)</Tag{tag}>", text, re.S)
        if m is None:
            return None
        body = m.group(1)
        hits = [x for x in re.finditer(r'<Changes0 value="0x0([0-9])"/>', body)]
        if len(hits) != 1 or int(hits[0].group(1)) != off_value:
            return None
        offsets.append((m.start(1) + hits[0].start(1), str(on_value)))
    return offsets


def nvm_qhs_offsets(nvm):
    """Byte 0 of TLV tags 161/162 in a Qualcomm NVM (.bNN) file, if both are disabled."""
    found = {}
    p = 4
    while p + 12 <= len(nvm):
        tag, length = struct.unpack_from("<HH", nvm, p)
        if tag in (161, 162):
            found[tag] = p + 12
        p += 12 + length
    offsets = []
    for tag, off_value, on_value in QHS_TAGS:
        if tag not in found or nvm[found[tag]] != off_value:
            return None
        offsets.append((found[tag], on_value))
    return offsets


def patched(data, offsets):
    out = bytearray(data)
    for offset, value in offsets:
        out[offset] = ord(value) if isinstance(value, str) else value
    return bytes(out)


# --- device facts -------------------------------------------------------------------------

def read_device(path):
    facts = {}
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if "=" in line and not line.startswith("#"):
            key, value = line.split("=", 1)
            facts[key.strip()] = value.strip()
    for key in ("model", "incremental", "apk_path"):
        if not facts.get(key):
            raise PortError(f"device.txt lacks {key}")
    return facts


def device_block(facts):
    """Identity written into a generated profile; the package enforces it on the phone."""
    model = facts["model"].strip()
    incremental = facts["incremental"].strip()
    pattern = r"[A-Za-z0-9][A-Za-z0-9._-]*"
    if not re.fullmatch(pattern, model) or not re.fullmatch(pattern, incremental):
        raise PortError(f"unusable device identity {model!r} / {incremental!r}")
    block = {
        "vendor": "Samsung",
        "name": (facts.get("marketname") or "").strip() or model,
        "model": model,
        "incremental": incremental,
    }
    build_id = (facts.get("build_id") or "").strip()
    if re.fullmatch(r"[A-Za-z0-9._-]+", build_id):
        block["build_id"] = build_id
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9 ._-]*", block["name"]):
        block["name"] = model
    return block


def profile_names(facts):
    model = facts["model"].lower()
    if not re.fullmatch(r"sm-[a-z0-9]+", model):
        raise PortError(f"unexpected model {facts['model']!r}")
    build = facts["incremental"].lower()[-4:]
    if not re.fullmatch(r"[a-z0-9]{4}", build):
        raise PortError(f"unexpected incremental {facts['incremental']!r}")
    return f"samsung-{model}-{build}", f"{model}-{build}"
