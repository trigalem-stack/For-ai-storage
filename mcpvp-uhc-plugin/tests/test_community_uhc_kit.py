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

    def test_netherpot_kit_uses_the_screenshot_layout_and_requested_enchantments(self):
        netherpot = JAVA.split("private ItemStack[] defaultNetherpotKit()", 1)[1].split(
            "private ItemStack netherArmor", 1
        )[0]
        self.assertNotIn("FIRE_ASPECT", netherpot)
        self.assertNotIn("ENDER_PEARL", netherpot)
        self.assertIn("Material.EXPERIENCE_BOTTLE, 64", netherpot)
        potion_slots = {}
        for match in re.finditer(
            r"new int\[\]\{([^}]+)\}\)\s+kit\[slot\] = splashPotion\(PotionType\.(STRONG_[A-Z]+)\)",
            netherpot,
        ):
            potion_slots[match.group(2)] = [int(slot.strip()) for slot in match.group(1).split(",")]
        self.assertEqual(potion_slots["STRONG_HEALING"], [0, 1, 2, 3, 4, 9, 10, 11, 12, 13, 18, 19, 20, 21, 22, 23, 24, 28, 29, 30, 31, 32])
        self.assertEqual(potion_slots["STRONG_STRENGTH"], [5, 6, 7, 8, 33])
        self.assertEqual(potion_slots["STRONG_SWIFTNESS"], [14, 15, 16, 17, 34])
        for token in (
            "defaultNetherpotKit()", "Material.NETHERITE_HELMET", "Material.NETHERITE_CHESTPLATE",
            "Material.NETHERITE_LEGGINGS", "Material.NETHERITE_BOOTS", "Material.NETHERITE_SWORD",
            "Enchantment.PROTECTION, 4", "Enchantment.UNBREAKING, 3", "Enchantment.MENDING, 1",
            "Enchantment.FEATHER_FALLING, 4", "Enchantment.SHARPNESS, 5",
            "Enchantment.SWEEPING_EDGE, 3", "PotionType.STRONG_HEALING", "PotionType.STRONG_STRENGTH",
            "PotionType.STRONG_SWIFTNESS", "Material.TOTEM_OF_UNDYING", "Material.GOLDEN_APPLE, 64",
            "new int[]{0, 1, 2, 3, 4, 9, 10, 11, 12, 13,",
            "18, 19, 20, 21, 22, 23, 24, 28, 29, 30, 31, 32}",
            "new int[]{5, 6, 7, 8, 33}", "new int[]{14, 15, 16, 17, 34}",
        ):
            self.assertIn(token, JAVA)

    def test_editor_selects_two_independent_kits_and_uses_requested_icons(self):
        self.assertIn("openKitSelection(player)", JAVA)
        self.assertIn("openBattleKitSelection(Player player, Consumer<KitType> selected)", JAVA)
        self.assertIn("inventory.setItem(11, kitIcon(KitType.UHC))", JAVA)
        self.assertIn("inventory.setItem(15, kitIcon(KitType.NETHERPOT))", JAVA)
        self.assertIn('UHC("uhc", "UHC", Material.LAVA_BUCKET)',
                      (ROOT / "mcpvp-uhc-plugin/src/main/java/ru/astrum/mcpvpuhc/KitType.java").read_text(encoding="utf-8"))
        self.assertIn('NETHERPOT("netherpot", "Netherpot", Material.NETHERITE_HELMET)',
                      (ROOT / "mcpvp-uhc-plugin/src/main/java/ru/astrum/mcpvpuhc/KitType.java").read_text(encoding="utf-8"))
        self.assertIn("meta.addEnchant(Enchantment.PROTECTION, 1, true)", JAVA)

    def test_readme_documents_screenshot_defaults_and_personal_reset(self):
        self.assertIn("повторяет присланную раскладку", README)
        self.assertIn("/mcpvp kit reset", README)


if __name__ == "__main__":
    unittest.main()
