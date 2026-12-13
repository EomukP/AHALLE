# SPDX-License-Identifier: GPL-2.0-only
"""Compare the Java locator (tools/java/AhalleLocate.java) with porting.Mapper, item by item.

usage: locate_golden.py LOCATE.json REF_JNI REF_HAL NEW_JNI NEW_HAL PROFILE_ID
Exit 0 only if every item has the same address or the same failure in both implementations.
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from ahalle.backends import samsung_core as d  # noqa: E402
from ahalle.porting import DATA_DEFINES, GOT_DEFINES, Image, Mapper, PortError  # noqa: E402


def expected(table, ref_jni, ref_hal, new_jni, new_hal):
    m = Mapper(Image(ref_jni), Image(new_jni), "libbluetooth_jni")
    h = Mapper(Image(ref_hal), Image(new_hal), "vendor HAL")
    out = {}

    def run(key, fn):
        try:
            out[key] = hex(fn())
        except PortError:
            out[key] = "ERROR"

    for name, addr in table["native"].items():
        run("native." + name, lambda a=addr, n=name: m.code(a, n))
    for kind, (gate, match, resume, size, bne, target) in table["dispatch"].items():
        def region(g=gate, s=size, k=kind):
            return m.region(g, s, "r")
        run(f"dispatch.{kind}.region", region)
        for part, a in (("match", match), ("resume", resume), ("bne", bne), ("target", target)):
            def partial(a=a, g=gate, s=size, k=kind):
                mapped = m.region(g, s, "r")
                at = mapped + (a - g)
                if not m.window_matches(a, at, 2):
                    raise PortError("moved")
                return at
            run(f"dispatch.{kind}.{part}", partial)
    if table.get("slot9_cmp") is not None:
        run("slot9_cmp", lambda: m.code(table["slot9_cmp"], "slot9_cmp", 4))
    run("hd_slot", lambda: m.code(table["hd_slot"], "hd_slot", 4))
    run("malloc_got", lambda: m.got(table["malloc_got"], "malloc_got"))
    for name, addr in table["defines"].items():
        if name in GOT_DEFINES:
            run("define." + name, lambda a=addr, n=name: m.got(a, n))
        elif name in DATA_DEFINES:
            run("define." + name, lambda a=addr, n=name: m.data(a, n))
        else:
            run("define." + name, lambda a=addr, n=name: m.code(a, n))
    for name, addr in table["hal"].items():
        run("hal." + name, lambda a=addr, n=name: h.code(a, n))
    return out


def main(argv):
    located = json.loads(Path(argv[1]).read_text())
    table = d.LAYOUTS[argv[6]]
    want = expected(table, *argv[2:6])
    bad = 0
    for key in sorted(set(want) | set(located)):
        got = located.get(key, "MISSING")
        exp = want.get(key, "MISSING")
        got_cmp = "ERROR" if got.startswith("ERROR") else got
        if got_cmp != exp:
            bad += 1
            print(f"DIFF {key}: java={got} python={exp}")
    errors = sum(1 for v in located.values() if v.startswith("ERROR"))
    print(f"{len(located)} items, {errors} failed in both, {bad} differences")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
