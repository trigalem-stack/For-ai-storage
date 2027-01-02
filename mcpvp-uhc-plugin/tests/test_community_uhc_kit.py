import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
CONFIG = (ROOT / "mcpvp-uhc-plugin/src/main/resources/config.yml").read_text(encoding="utf-8")
JAVA = (ROOT / "mcpvp-uhc-plugin/src/main/java/ru/astrum/mcpvpuhc/KitEditorManager.java").read_text(encoding="utf-8")
README = (ROOT / "mcpvp-uhc-plugin/README.md").read_text(encoding="utf-8")


class CommunityReportedKitTests(unittest.TestCase):
    def test_config_records_reported_enchantments_and_source_caveat(self):
        expected = {
            "helmet-protection": 3,
            "chestplate-protection": 3,
            "leggings-protection": 2,
            "boots-protection": 3,
            "sword-sharpness": 4,
            "axe-sharpness": 1,
            "bow-power": 4,
            "crossbow-quick-charge": 1,
            "pickaxe-efficiency": 4,
        }
        for key, value in expected.items():
            self.assertRegex(CONFIG, rf"(?m)^    {re.escape(key)}: {value}$")
        self.assertIn("not verified as MCPvP's official/default kit", CONFIG)
        self.assertIn("r/MinecraftPVP/comments/1w1lk43/mctiers_kits", CONFIG)

    def test_default_kit_applies_reported_levels_to_each_item(self):
        for key, value in {
            "helmet-protection": 3,
            "chestplate-protection": 3,
            "leggings-protection": 2,
            "boots-protection": 3,
            "sword-sharpness": 4,
            "axe-sharpness": 1,
            "bow-power": 4,
            "pickaxe-efficiency": 4,
            "crossbow-quick-charge": 1,
        }.items():
            self.assertIn(f'"game.kit.{key}", {value})', JAVA)
        self.assertIn('game.kit.crossbow", Material.CROSSBOW', JAVA)
        self.assertIn("Enchantment.QUICK_CHARGE", JAVA)
        self.assertIn("kit[12] = enchanted", JAVA)

    def test_readme_preserves_mctiers_vs_mcpvp_distinction(self):
        self.assertIn("а не подтверждение официального дефолтного MCPvP-кита", README)
        self.assertIn("MCTiers UHC tier-test", README)


if __name__ == "__main__":
    unittest.main()
