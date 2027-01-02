import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
CONFIG = (ROOT / "mcpvp-uhc-plugin/src/main/resources/config.yml").read_text(encoding="utf-8")
JAVA = (ROOT / "mcpvp-uhc-plugin/src/main/java/ru/astrum/mcpvpuhc/KitEditorManager.java").read_text(encoding="utf-8")
README = (ROOT / "mcpvp-uhc-plugin/README.md").read_text(encoding="utf-8")


class ScreenshotDefaultKitTests(unittest.TestCase):
    def test_config_records_user_screenshot_enchantments_and_item_counts(self):
        expected = {
            "helmet-protection": 3,
            "chestplate-protection": 3,
            "leggings-protection": 2,
            "boots-protection": 3,
            "sword-sharpness": 4,
            "axe-sharpness": 1,
            "bow-power": 4,
            "crossbow-quick-charge": 1,
            "pickaxe-efficiency": 3,
        }
        for key, value in expected.items():
            self.assertRegex(CONFIG, rf"(?m)^    {re.escape(key)}: {value}$")
        for key, value in {"blocks": 64, "cobwebs": 8, "golden-apples": 8,
                           "golden-heads": 2, "arrows": 10, "food": 0}.items():
            self.assertRegex(CONFIG, rf"(?m)^    {re.escape(key)}: {value}$")
        self.assertIn("supplied by the server owner", CONFIG)

    def test_default_kit_applies_reported_levels_to_each_item(self):
        for key, value in {
            "helmet-protection": 3,
            "chestplate-protection": 3,
            "leggings-protection": 2,
            "boots-protection": 3,
            "sword-sharpness": 4,
            "axe-sharpness": 1,
            "bow-power": 4,
            "pickaxe-efficiency": 3,
            "crossbow-quick-charge": 1,
        }.items():
            self.assertIn(f'"game.kit.{key}", {value})', JAVA)
        self.assertIn('game.kit.crossbow", Material.CROSSBOW', JAVA)
        self.assertIn("Enchantment.QUICK_CHARGE", JAVA)
        self.assertIn("meta.setChargedProjectiles(java.util.List.of())", JAVA)
        self.assertIn("kit[27] = enchanted", JAVA)
        self.assertIn("kit[28] = enchanted", JAVA)
        self.assertIn("kit[29] = uhc.createGoldenHead()", JAVA)
        self.assertIn("kit[33] = unchargedCrossbow", JAVA)
        for slot in (3, 4, 5, 13, 17, 22, 26, 31, 32, 34, 35, 40):
            self.assertIn(f"kit[{slot}] =", JAVA)
        self.assertIn("putIfPositive(kit, 30, Material.GOLDEN_APPLE, amount(\"game.kit.golden-apples\", 8, 0, 64))", JAVA)
        self.assertIn('putIfPositive(kit, 8, Material.ARROW, amount("game.kit.arrows", 10, 1, 64))', JAVA)
        self.assertIn("Material.OAK_PLANKS", JAVA)

    def test_readme_documents_screenshot_defaults_and_personal_reset(self):
        self.assertIn("соответствует присланному скриншоту", README)
        self.assertIn("/mcpvpuhc kit reset", README)


if __name__ == "__main__":
    unittest.main()
