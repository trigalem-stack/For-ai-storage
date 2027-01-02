package ru.astrum.mcpvpuhc;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import java.util.List;

/** Four lobby teams in the same order and colors used by BedrockBox. */
enum UhcTeam {
    RED(0, "red", "Красная", "R", ChatColor.RED, Material.RED_WOOL),
    BLUE(1, "blue", "Синяя", "B", ChatColor.BLUE, Material.BLUE_WOOL),
    GREEN(2, "green", "Зелёная", "G", ChatColor.GREEN, Material.GREEN_WOOL),
    YELLOW(3, "yellow", "Жёлтая", "Y", ChatColor.YELLOW, Material.YELLOW_WOOL);

    final int id;
    final String key;
    final String display;
    final String tag;
    final ChatColor color;
    final Material icon;

    UhcTeam(int id, String key, String display, String tag, ChatColor color, Material icon) {
        this.id = id;
        this.key = key;
        this.display = display;
        this.tag = tag;
        this.color = color;
        this.icon = icon;
    }

    static UhcTeam byId(int id) {
        for (UhcTeam team : values()) if (team.id == id) return team;
        return null;
    }

    static UhcTeam find(String value) {
        for (UhcTeam team : values()) {
            if (team.key.equalsIgnoreCase(value) || team.display.equalsIgnoreCase(value)) return team;
        }
        return null;
    }

    static List<UhcTeam> all() { return List.of(values()); }
}
