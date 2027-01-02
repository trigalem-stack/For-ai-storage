package ru.astrum.mcpvpuhc;

import org.bukkit.Material;

/** Supported match loadouts and their selection-menu icons. */
enum KitType {
    UHC("uhc", "UHC", Material.LAVA_BUCKET),
    NETHERPOT("netherpot", "Netherpot", Material.NETHERITE_HELMET);

    final String key;
    final String title;
    final Material icon;

    KitType(String key, String title, Material icon) {
        this.key = key;
        this.title = title;
        this.icon = icon;
    }

    static KitType find(String value) {
        if (value == null) return null;
        for (KitType type : values()) if (type.key.equalsIgnoreCase(value)) return type;
        return null;
    }
}
