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

    def test_builtin_arena_has_team_pads_and_cover(self):
        for material in ("CHISELED_SANDSTONE", "CUT_SANDSTONE"):
            self.assertIn(f"Material.{material}", BUILDER)
        self.assertIn("spawnPad(changes, 0, -14)", BUILDER)
        self.assertIn("spawnPad(changes, 0, 14)", BUILDER)
        self.assertIn("arena-colosseum.mcfunction", BUILDER)
        self.assertIn("preloadChunks(World world)", BUILDER)
        self.assertIn("buildAsync(World world, Plugin plugin)", BUILDER)
        self.assertIn("BLOCKS_PER_TICK = 1_500", BUILDER)
        self.assertIn("MIN_X = -35", BUILDER)
        self.assertIn("MAX_X = 35", BUILDER)
        self.assertIn("MIN_Z = -25", BUILDER)
        self.assertIn("MAX_Z = 25", BUILDER)
        self.assertNotIn("expandAndDecorate", BUILDER)
        self.assertNotIn("EXPANDED_", BUILDER)
        self.assertNotIn("clearArenaVolume", BUILDER)
        self.assertIn("commands < 300", BUILDER)
        instructions = [line for line in MAP_DATA.splitlines() if line and not line.startswith("#")]
        self.assertGreaterEqual(len(instructions), 300)
        self.assertEqual({line.split()[0] for line in instructions}, {"fill", "setblock"})
        self.assertTrue(all(len(line.split()) == (8 if line.startswith("fill ") else 5)
                            for line in instructions))

    def test_default_spawns_align_with_builtin_arena_and_can_be_changed(self):
        self.assertIn("border-size: 96.0", CONFIG)
        self.assertIn("red: {x: -28, z: 0}", CONFIG)
        self.assertIn("blue: {x: 28, z: 0}", CONFIG)
        self.assertIn("green: {x: 0, z: -14}", CONFIG)
        self.assertIn("yellow: {x: 0, z: 14}", CONFIG)
        self.assertIn("adjust for a custom template world", CONFIG)

    def test_mit_source_attribution_and_license_are_included(self):
        self.assertIn("aubergine-ux/Practice-Server-Template", NOTICES)
        self.assertIn("Copyright (c) 2026 Aubergine-UX", NOTICES)
        self.assertIn("MIT License", NOTICES)
        self.assertIn("Colosseum UHC Arena", README)
        self.assertIn("arena-colosseum.mcfunction", README)
        self.assertIn("пустой временный мир", README)
        self.assertIn("Y=101", README)
        self.assertIn("Practice-Server-Template", README)


if __name__ == "__main__":
    unittest.main()
