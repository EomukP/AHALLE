# SPDX-License-Identifier: GPL-2.0-only
"""tools/port_firmware.py building blocks on synthetic inputs (no device files needed)."""

import hashlib
import struct
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))

from ahalle import porting  # noqa: E402
from ahalle.porting import PortError  # noqa: E402


def lines(text):
    return text.splitlines(keepends=True)


SMALI = lines(
    ".method private a()V\n"
    "    .locals 1\n"
    "    .line 10\n"
    "    const/4 v0, 0x0\n"
    "    invoke-static {v0}, Lx;->y(I)V\n"
    "    return-void\n"
    ".end method\n"
    ".method private b()V\n"
    "    .locals 2\n"
    "    .line 20\n"
    "    const/4 v1, 0x0\n"
    "    return-void\n"
    ".end method\n"
)
EDIT = {"line": 3, "delete": 1, "insert": "    const/4 v0, 0x1\n"}


class Apk(unittest.TestCase):
    def test_shifted_and_renumbered_file_relocates(self):
        shifted = lines(".field private z:I\n\n") + [x.replace(".line 10", ".line 77") for x in SMALI]
        moved = porting.relocate_edits(SMALI, shifted, [EDIT], "t")
        self.assertEqual(moved, [dict(EDIT, line=5)])
        out = "".join(porting.apply_edits(shifted, moved))
        self.assertIn("    .line 77\n    const/4 v0, 0x1\n    invoke-static", out)

    def test_changed_context_stops(self):
        changed = [x.replace("Lx;->y(I)V", "Lx;->z(I)V") for x in SMALI]
        with self.assertRaises(PortError):
            porting.relocate_edits(SMALI, changed, [EDIT], "t")

    def test_ambiguous_context_stops(self):
        block = SMALI[:7]
        with self.assertRaises(PortError):
            porting.relocate_edits(block, block + lines("\n") + block, [EDIT], "t")

    def test_port_spec_hashes_follow_new_file(self, tmp=None):
        import tempfile

        with tempfile.TemporaryDirectory() as d:
            ref, new = Path(d, "ref"), Path(d, "new")
            for root, data in ((ref, "".join(SMALI)), (new, "# x\n" + "".join(SMALI))):
                (root / "smali").mkdir(parents=True)
                (root / "smali/A.smali").write_bytes(data.replace("\n", "\r\n").encode())
            spec = {
                "files": [
                    {
                        "path": "smali/A.smali",
                        "before_sha256": hashlib.sha256("".join(SMALI).encode()).hexdigest(),
                        "edits": [EDIT],
                    }
                ]
            }
            out = porting.port_apk_patches(spec, ref, new)["files"][0]
            new_text = ("# x\n" + "".join(SMALI)).encode()
            self.assertEqual(out["before_sha256"], hashlib.sha256(new_text).hexdigest())
            self.assertEqual(out["edits"][0]["line"], 4)
            after = "".join(porting.apply_edits(lines(new_text.decode()), out["edits"])).encode()
            self.assertEqual(out["after_sha256"], hashlib.sha256(after).hexdigest())


XML = (
    b"<Tag95><Changes0 value=\"0x00\"/></Tag95>\n"
    b"<Tag161>\n<Changes>\n<Changes0 value=\"0x02\"/>\n</Changes>\n</Tag161>\n"
    b"<Tag162>\n<Changes>\n<Changes0 value=\"0x00\"/>\n</Changes>\n</Tag162>\n"
)


def tlv(*tags):
    out = bytearray(4)
    for tag, first in tags:
        out += struct.pack("<HH", tag, 4) + bytes(8) + bytes([first, 9, 9, 9])
    return bytes(out)


class Qhs(unittest.TestCase):
    def test_xml_digits_flip(self):
        offsets = porting.xml_qhs_offsets(XML)
        out = porting.patched(XML, offsets)
        self.assertIn(b'<Tag161>\n<Changes>\n<Changes0 value="0x03"/>', out)
        self.assertIn(b'<Tag162>\n<Changes>\n<Changes0 value="0x01"/>', out)
        self.assertIn(b'<Tag95><Changes0 value="0x00"/>', out)
        self.assertEqual(sum(a != b for a, b in zip(XML, out)), 2)

    def test_xml_already_enabled_is_refused(self):
        self.assertIsNone(porting.xml_qhs_offsets(XML.replace(b'"0x02"', b'"0x03"')))
        self.assertIsNone(porting.xml_qhs_offsets(b"<Tag95/>"))

    def test_nvm_first_bytes_flip(self):
        data = tlv((36, 7), (161, 0x02), (162, 0x00))
        out = porting.patched(data, porting.nvm_qhs_offsets(data))
        self.assertEqual([a ^ b for a, b in zip(data, out) if a != b], [1, 1])
        self.assertIsNone(porting.nvm_qhs_offsets(tlv((161, 0x03), (162, 0x00))))


class Code(unittest.TestCase):
    def test_adrp_and_low12(self):
        adrp = 0x90000000 | (1 << 5) | 3  # adrp x3, +0x4000 (immhi=1)
        self.assertEqual(porting.adrp_target(adrp, 0x1234), 0x1000 + 0x4000)
        add = 0x91000000 | (0x18 << 10) | (3 << 5) | 3  # add x3, x3, #0x18
        self.assertEqual(porting.low12_use(add), (3, 0x18))
        ldr = 0xF9400000 | (2 << 10) | (3 << 5) | 1  # ldr x1, [x3, #16]
        self.assertEqual(porting.low12_use(ldr), (3, 16))

    def test_normalize_masks_only_relocatable_fields(self):
        a = [0x90000003, 0x91006063, 0x94000010, 0xD503201F]
        b = [0x90200003, 0x91008063, 0x94000500, 0xD503201F]
        self.assertEqual(porting.normalize(a, 0), porting.normalize(b, 0x1000))
        c = [0x90000003, 0x91006063, 0x94000010, 0xD503203F]
        self.assertNotEqual(porting.normalize(a, 0), porting.normalize(c, 0))

    def test_profile_names(self):
        names = porting.profile_names({"model": "SM-F966N", "incremental": "F966NKSUECZK5"})
        self.assertEqual(names, ("samsung-sm-f966n-czk5", "sm-f966n-czk5"))
        with self.assertRaises(PortError):
            porting.profile_names({"model": "SM F966N", "incremental": "X"})

    def test_device_block_names_the_real_phone(self):
        block = porting.device_block(
            {"model": "SM-F966N", "incremental": "F966NKSUECZK5", "build_id": "CP2A.260605.016", "marketname": ""}
        )
        self.assertEqual(
            block,
            {
                "vendor": "Samsung",
                "name": "SM-F966N",
                "model": "SM-F966N",
                "incremental": "F966NKSUECZK5",
                "build_id": "CP2A.260605.016",
            },
        )
        named = porting.device_block({"model": "SM-F966N", "incremental": "X1", "marketname": "Galaxy Z Fold7"})
        self.assertEqual(named["name"], "Galaxy Z Fold7")
        with self.assertRaises(PortError):
            porting.device_block({"model": "SM F966N;rm", "incremental": "X1"})


if __name__ == "__main__":
    unittest.main()
