import importlib.util
import math
import struct
import unittest
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("patch_skysword", ROOT / "tools" / "patch_skysword.py")
patcher = importlib.util.module_from_spec(spec)
spec.loader.exec_module(patcher)

SOURCE = ROOT / "SkySwordPlugin-1.0-1.21.11.jar"
OUTPUT = ROOT / "SkySwordPlugin-1.1.0-1.21.11.jar"


class SkySwordPatchTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with zipfile.ZipFile(SOURCE) as jar:
            cls.original = jar.read(patcher.MAIN_CLASS)
        with zipfile.ZipFile(OUTPUT) as jar:
            cls.updated = jar.read(patcher.MAIN_CLASS)
            cls.plugin_yml = jar.read("plugin.yml").decode()
            cls.patch_notes = jar.read("META-INF/SkySwordPlugin-patch.txt").decode()

    def test_java_21_classfile_preserved(self):
        self.assertEqual(self.updated[:4], b"\xca\xfe\xba\xbe")
        self.assertEqual(patcher.u2(self.updated, 6), 65)
        self.assertEqual(patcher.u2(self.updated, 6), patcher.u2(self.original, 6))

    def test_class_patch_is_length_preserving(self):
        self.assertEqual(len(self.updated), len(self.original))

    def test_horizontal_prediction_is_not_disabled_by_vertical_jump(self):
        data = bytearray(self.updated)
        entries, cp_end = patcher.parse_constant_pool(data)
        methods = {(n, d): (s, length) for n, d, s, length in patcher.class_members(data, entries, cp_end)}
        start, _ = methods[("handlePlayerTick", "(Lorg/bukkit/entity/Player;J)V")]
        # Candidate Y is the current floor level; therefore jumping upwards no
        # longer moves the route candidate several blocks above the support plane.
        self.assertEqual(data[start + 623 : start + 638], b"\x15\x12" + b"\x00" * 13)
        # IFGT (skip projected placement while rising) is replaced by POP/NOPs.
        self.assertEqual(data[start + 666 : start + 669], b"\x57\x00\x00")

    def test_latency_horizon_and_fall_lead_constants(self):
        data = bytearray(self.updated)
        entries, _ = patcher.parse_constant_pool(data)
        self.assertAlmostEqual(struct.unpack_from(">d", data, entries[805][2])[0], 3.0)
        self.assertAlmostEqual(struct.unpack_from(">d", data, entries[790][2])[0], 4.5)
        # Java Math.round(x) is floor(x + 0.5) for non-negative ping values.
        def lead_ticks(ping):
            return min(8, max(2, math.floor((ping / 100.0) * 3.0 + 0.5)))
        horizon = lambda ping: 1.5 + 0.5 * lead_ticks(ping)
        self.assertEqual(lead_ticks(0), 2)
        self.assertEqual(lead_ticks(200), 6)
        self.assertEqual(horizon(200), 4.5)
        self.assertEqual(lead_ticks(1000), 8)
        self.assertEqual(horizon(1000), 5.5)

    def test_plugin_metadata_and_recovery_notes(self):
        self.assertIn("version: 1.1.0", self.plugin_yml)
        self.assertIn("api-version: '1.21'", self.plugin_yml)
        self.assertIn("Paper 1.21.11 / Java 21", self.patch_notes)


if __name__ == "__main__":
    unittest.main()
