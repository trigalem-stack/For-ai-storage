import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA_ROOT = ROOT / "mcpvp-uhc-plugin/src/main/java/ru/astrum/mcpvpuhc"
BUILDER = (JAVA_ROOT / "ArenaMapBuilder.java").read_text(encoding="utf-8")
MANAGER = (JAVA_ROOT / "UhcMatchManager.java").read_text(encoding="utf-8")
CONFIG = (ROOT / "mcpvp-uhc-plugin/src/main/resources/config.yml").read_text(encoding="utf-8")
NOTICES = (ROOT / "mcpvp-uhc-plugin/src/main/resources/THIRD-PARTY-NOTICES.md").read_text(encoding="utf-8")
MAP_DATA = (ROOT / "mcpvp-uhc-plugin/src/main/resources/arena-colosseum.mcfunction").read_text(encoding="utf-8")
README = (ROOT / "mcpvp-uhc-plugin/README.md").read_text(encoding="utf-8")


class ArenaContractTests(unittest.TestCase):
    def test_default_match_builds_colosseum_only_without_user_template(self):
        self.assertIn("if (!hasArenaTemplate())", MANAGER)
        self.assertIn("ArenaMapBuilder.preloadChunks(arenaWorld)", MANAGER)
        self.assertIn("ArenaMapBuilder.buildAsync(arenaWorld, plugin)", MANAGER)
        self.assertIn("Files.isRegularFile(template.resolve(\"level.dat\"))", MANAGER)
        self.assertIn("copyTemplate(template, target)", MANAGER)

    def test_imported_map_is_circular_cropped_and_has_java_block_states(self):
        for expected in ("MIN_X = -36", "MAX_X = 36", "MIN_Z = -36", "MAX_Z = 36", "FLOOR_Y = 100"):
            self.assertIn(expected, BUILDER)
        self.assertIn("blockData(token[4])", BUILDER)
        self.assertIn("blockData(token[7])", BUILDER)
        self.assertIn("Bukkit.createBlockData(value.indexOf(':') >= 0 ? value : \"minecraft:\" + value)", BUILDER)
        self.assertIn("preloadChunks(World world)", BUILDER)
        self.assertIn("buildAsync(World world, Plugin plugin)", BUILDER)
        self.assertIn("BLOCKS_PER_TICK = 1_500", BUILDER)
        self.assertNotIn("spawnPad(", BUILDER)
        self.assertNotIn("clearArenaVolume", BUILDER)
        self.assertIn("commands < 300", BUILDER)

        instructions = [line for line in MAP_DATA.splitlines() if line and not line.startswith("#")]
        self.assertGreater(len(instructions), 11_000)
        self.assertEqual({line.split()[0] for line in instructions}, {"setblock", "fill"})
        self.assertTrue(all(len(line.split()) == (5 if line.startswith("setblock ") else 8)
                            for line in instructions))
        self.assertIn("barrier", MAP_DATA)
        self.assertRegex(MAP_DATA, r"stone_brick_stairs\[facing=(north|south|east|west),")
        self.assertIn("fill -36 99 -36 36 99 36 barrier", MAP_DATA)
        block_cells = {}
        for line in instructions:
            token = line.split()
            if token[0] == "setblock":
                block_cells[tuple(map(int, token[1:4]))] = token[4]
        for z in (-30, 30):
            for x in range(-6, 3):
                for y in (100, 101, 102, 103):
                    self.assertIn((x, y, z), block_cells, f"open gate cell at {(x, y, z)}")
        outer_ring_radius = max(
            (x * x + z * z) ** 0.5 for x, y, z in block_cells if 106 <= y <= 114
        )
        self.assertGreaterEqual(outer_ring_radius, 32.4)
        self.assertNotIn("command_block", MAP_DATA)
        self.assertNotIn("coldecor:", MAP_DATA)

        for line in instructions:
            token = line.split()
            if token[0] == "fill":
                self.assertEqual(token, ["fill", "-36", "99", "-36", "36", "99", "36", "barrier"])
                continue
            _, x, y, z, _ = token
            x, y, z = int(x), int(y), int(z)
            self.assertLessEqual(x * x + z * z, 33 * 33)
            self.assertIn(y, range(100, 120))

    def test_default_spawns_fit_the_imported_circle(self):
        self.assertIn("border-size: 72.0", CONFIG)
        self.assertIn("red: {x: -20, z: 0}", CONFIG)
        self.assertIn("blue: {x: 20, z: 0}", CONFIG)
        self.assertIn("green: {x: 0, z: -20}", CONFIG)
        self.assertIn("yellow: {x: 0, z: 20}", CONFIG)
        self.assertIn("adjust for a custom template world", CONFIG)
        self.assertIn("Math.max(72.0", MANAGER)

    def test_conversion_provenance_and_template_documentation(self):
        self.assertIn("ColPvP-Christmas-Update-Bug-Fixes.mcworld", NOTICES)
        self.assertIn("radius-33", NOTICES)
        self.assertNotIn("aubergine-ux/Practice-Server-Template", NOTICES)
        self.assertIn("ColPvP Colosseum", README)
        self.assertIn("`±20`", README)
        self.assertIn("arena-colosseum.mcfunction", README)
        self.assertIn("пустой временный мир", README)
        self.assertIn("Y=101", README)
        self.assertIn("THIRD-PARTY-NOTICES.md", README)


if __name__ == "__main__":
    unittest.main()
