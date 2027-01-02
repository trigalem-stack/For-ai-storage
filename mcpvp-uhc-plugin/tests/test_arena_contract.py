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
        for expected in ("MIN_X = -30", "MAX_X = 30", "MIN_Z = -30", "MAX_Z = 30", "FLOOR_Y = 100"):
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
        self.assertGreater(len(instructions), 10_000)
        self.assertEqual({line.split()[0] for line in instructions}, {"setblock"})
        self.assertTrue(all(len(line.split()) == 5 for line in instructions))
        self.assertIn("barrier", MAP_DATA)
        self.assertRegex(MAP_DATA, r"stone_brick_stairs\[facing=(north|south|east|west),")
        self.assertNotIn("command_block", MAP_DATA)
        self.assertNotIn("coldecor:", MAP_DATA)

        for line in instructions:
            _, x, y, z, _ = line.split()
            x, y, z = int(x), int(y), int(z)
            self.assertLessEqual(x * x + z * z, 30 * 30)
            self.assertIn(y, range(100, 120))

    def test_default_spawns_fit_the_imported_circle(self):
        self.assertIn("border-size: 64.0", CONFIG)
        self.assertIn("red: {x: -20, z: 0}", CONFIG)
        self.assertIn("blue: {x: 20, z: 0}", CONFIG)
        self.assertIn("green: {x: 0, z: -20}", CONFIG)
        self.assertIn("yellow: {x: 0, z: 20}", CONFIG)
        self.assertIn("adjust for a custom template world", CONFIG)
        self.assertIn("Math.max(64.0", MANAGER)

    def test_conversion_provenance_and_template_documentation(self):
        self.assertIn("ColPvP-Christmas-Update-Bug-Fixes.mcworld", NOTICES)
        self.assertIn("radius-30", NOTICES)
        self.assertNotIn("aubergine-ux/Practice-Server-Template", NOTICES)
        self.assertIn("ColPvP Colosseum", README)
        self.assertIn("`±20`", README)
        self.assertIn("arena-colosseum.mcfunction", README)
        self.assertIn("пустой временный мир", README)
        self.assertIn("Y=101", README)
        self.assertIn("THIRD-PARTY-NOTICES.md", README)


if __name__ == "__main__":
    unittest.main()
