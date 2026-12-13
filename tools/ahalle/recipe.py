# SPDX-License-Identifier: GPL-2.0-only
"""Turn a verified reference layout into a recipe the phone can follow without the reference file.

The recipe holds no Samsung code, only what `porting.Mapper` reads from the reference image:
symbol names, offsets, masked instruction windows (immediates that move between builds are
zeroed, the rest is kept as a SHA-256 digest) and the names of the functions the windows call.
tools/java/AhalleLocate.java walks the same steps against the phone's own firmware.
"""

import hashlib
import json
import struct

from .porting import (
    DATA_DEFINES,
    GOT_DEFINES,
    Image,
    Mapper,
    PortError,
    adrp_target,
    branch_target,
    is_adrp,
    low12_use,
    normalize,
)

SCHEMA = 1


def _digest(words):
    return hashlib.sha256(struct.pack(f"<{len(words)}I", *words)).hexdigest()


class Recipe:
    def __init__(self, ref_path, label):
        self.ref = Image(ref_path)
        # Mapper's reference-side helpers need no second image.
        self.m = Mapper(self.ref, self.ref, label)

    def window(self, addr, count):
        words = self.m._words(self.ref, addr, count)
        return {"n": count, "mask": _digest(normalize(words, addr)), "bl": self.m._bl_names(self.ref, addr, words)}

    def code(self, addr, count=8, wanted_sites=3):
        hit = self.ref.containing(addr)
        if hit is None:
            stub = self._plt(addr)
            if stub is not None:
                return stub
            return self._callee(addr, count)
        start, size, name = hit
        n = max(2, min(count, (start + max(size, 8) - addr) // 4))
        return {"k": "sym", "name": name, "off": addr - start, "win": self.window(addr, n)}

    def _plt(self, addr):
        slot = self.m.plt_slot(self.ref, addr)
        name = self.ref.got_name(slot) if slot is not None else None
        return None if name is None else {"k": "plt", "got": name}

    def _callee(self, addr, count):
        sites = []
        for seg in self.ref.exec_segments:
            base, off, size = seg["p_vaddr"], seg["p_offset"], seg["p_filesz"]
            words = struct.unpack_from(f"<{size // 4}I", self.ref.raw, off)
            for i, w in enumerate(words):
                if w & 0xFC000000 == 0x94000000 and branch_target(w, base + 4 * i) == addr:
                    sites.append(base + 4 * i)
                    if len(sites) >= 40:
                        break
        out = []
        for site in sites:
            if self.ref.containing(site) is None:
                continue
            try:
                out.append(self.code(site, 6))
            except PortError:
                continue
        if not out:
            raise PortError(f"reference 0x{addr:x} has neither a symbol, a PLT stub nor call sites")
        return {"k": "callee", "sites": out, "body": self.window(addr, count)}

    def got(self, addr):
        name = self.ref.got_name(addr)
        if name is None:
            raise PortError(f"0x{addr:x} is not a unique relocation slot")
        return {"k": "got", "name": name}

    def data(self, addr):
        refs, page = [], addr & ~0xFFF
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
        out = []
        for adrp_at, use_at in refs:
            try:
                out.append({"at": self.code(adrp_at, 6), "delta": use_at - adrp_at})
            except PortError:
                continue
        if not out:
            raise PortError(f"data 0x{addr:x} has no usable references")
        return {"k": "data", "refs": out}

    def region(self, start, size):
        return {"k": "region", "at": self.code(start, 8), "win": self.window(start, size // 4)}


def build(ref_table, ref_jni, ref_hal, reference, meta=None):
    """Recipe for one reference layout; items that cannot be described are listed as failed."""
    jni = Recipe(ref_jni, "libbluetooth_jni")
    items, failed = {}, {}

    def add(key, fn, *args):
        try:
            items[key] = fn(*args)
        except PortError as error:
            failed[key] = str(error)

    for name, addr in ref_table["native"].items():
        add("native." + name, jni.code, addr)
    for kind, (gate, match, resume, size, bne, target) in ref_table["dispatch"].items():
        add(f"dispatch.{kind}.region", jni.region, gate, size)
        for part, addr in (("match", match), ("resume", resume), ("bne", bne), ("target", target)):
            add(f"dispatch.{kind}.{part}", lambda a, k=kind: {"off": a - gate, "win": jni.window(a, 2)}, addr)
    if ref_table.get("slot9_cmp") is not None:
        add("slot9_cmp", jni.code, ref_table["slot9_cmp"], 4)
    add("hd_slot", jni.code, ref_table["hd_slot"], 4)
    add("malloc_got", jni.got, ref_table["malloc_got"])
    for name, addr in ref_table["defines"].items():
        if name in GOT_DEFINES:
            add("define." + name, jni.got, addr)
        elif name in DATA_DEFINES:
            add("define." + name, jni.data, addr)
        else:
            add("define." + name, jni.code, addr)
    hal = Recipe(ref_hal, "vendor HAL")
    for name, addr in ref_table["hal"].items():
        add("hal." + name, hal.code, addr)
    return {
        "schema": SCHEMA,
        "reference": reference,
        "ref_sha256": {
            "jni": hashlib.sha256(open(ref_jni, "rb").read()).hexdigest(),
            "hal": hashlib.sha256(open(ref_hal, "rb").read()).hexdigest(),
        },
        "meta": meta or {},
        "items": items,
        "failed": failed,
    }


def add_variant(recipe, key, image_path, label, count):
    """Accept a second, reviewed build of one function: its masked window becomes an alternate.

    The compiler laid this function out differently in another firmware family (different
    prologue), but the symbol, the arguments and the logic are the same. The alternate only
    widens the check for this one item to a build that was read by hand."""
    item = recipe["items"][key]
    if item["k"] != "sym":
        raise PortError(f"{key}: only symbol items take a variant")
    other = Recipe(image_path, label)
    found = other.ref.by_name.get(item["name"], set())
    if len(found) != 1:
        raise PortError(f"{key}: {label} has no unique {item['name']}")
    addr = next(iter(found))[0] + item["off"]
    alt = other.window(addr, count)
    win = item["win"]
    if alt == {k: v for k, v in win.items() if k != "alt"}:
        return
    win.setdefault("alt", []).append(alt)


def dump(recipe, path):
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(recipe, f, indent=1, sort_keys=True)
        f.write("\n")


# --- APK smali edits ---------------------------------------------------------------------------

def _line_key(line):
    """Normalized smali line (the .line directive number moves between builds), hashed."""
    from .porting import _norm

    return hashlib.sha256(_norm(line).encode("utf-8")).hexdigest()


def window_digest(line_keys):
    return hashlib.sha256("".join(line_keys).encode("ascii")).hexdigest()


def apk_recipe(ref_spec, ref_root):
    """Reviewed edits plus hashed context blocks, so another build's edit lines can be found
    without the reference smali (porting.relocate_edits does the same with the text)."""
    from pathlib import Path

    files = []
    for patch in ref_spec["files"]:
        text = (Path(ref_root) / patch["path"]).read_bytes().replace(b"\r\n", b"\n")
        if hashlib.sha256(text).hexdigest() != patch["before_sha256"]:
            raise PortError(f"APK: reference decode of {patch['path']} does not match its profile")
        lines = text.decode("utf-8").splitlines(keepends=True)
        keys = [_line_key(x) for x in lines]
        edits = []
        for edit in patch["edits"]:
            start, delete = edit["line"], edit["delete"]
            ctx = []
            for k in (4, 8, 16, 32, 64):
                lo, hi = max(0, start - k), min(len(lines), start + delete + k)
                if hi > lo:
                    ctx.append({"back": start - lo, "n": hi - lo, "sha": window_digest(keys[lo:hi])})
            edits.append(dict(edit, ctx=ctx))
        files.append(
            {
                "path": patch["path"],
                "before_sha256": patch["before_sha256"],
                "after_sha256": patch["after_sha256"],
                "edits": edits,
            }
        )
    return {"schema": 1, "files": files}
