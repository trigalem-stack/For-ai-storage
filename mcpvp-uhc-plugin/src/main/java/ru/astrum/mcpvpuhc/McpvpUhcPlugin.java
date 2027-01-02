/*
 * McpvpUhc — MCPvP-inspired UHC minigame for Paper 1.21.11.
 * Copyright (C) 2026 For-ai-storage contributors.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3 only. See LICENSE.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 */
package ru.astrum.mcpvpuhc;

import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.FoodProperties;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.datacomponent.item.UseCooldown;
import io.papermc.paper.datacomponent.item.consumable.ConsumeEffect;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/** Main plugin bootstrap and the native edible Golden Head item factory. */
public final class McpvpUhcPlugin extends JavaPlugin implements CommandExecutor, TabCompleter {
    static final String ADMIN_PERMISSION = "mcpvp.admin";
    static final String LEGACY_ADMIN_PERMISSION = "mcpvpuhc.admin";
    static boolean hasAdminPermission(CommandSender sender) {
        return sender.hasPermission(ADMIN_PERMISSION) || sender.hasPermission(LEGACY_ADMIN_PERMISSION);
    }
    static final String MATCH_WORLD_PREFIX = "mcpvp_uhc_match_";
    private static final String HEAD_PDC = "golden_head";
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private NamespacedKey headKey;
    private UhcMatchManager matchManager;
    private KitEditorManager kitEditorManager;

    @Override
    public void onEnable() {
        migrateLegacyDataFolder();
        saveDefaultConfig();
        headKey = new NamespacedKey(this, HEAD_PDC);
        matchManager = new UhcMatchManager(this);
        kitEditorManager = new KitEditorManager(this);
        Bukkit.getPluginManager().registerEvents(matchManager, this);
        Bukkit.getPluginManager().registerEvents(kitEditorManager, this);
        var command = getCommand("mcpvp");
        if (command == null) {
            getLogger().severe("plugin.yml is missing the mcpvp command; disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        command.setExecutor(this);
        command.setTabCompleter(this);
        registerGoldenHeadRecipe();
        matchManager.cleanupStaleWorlds();
        getLogger().info("mcpvp for Paper 1.21.11 enabled.");
    }

    private void migrateLegacyDataFolder() {
        Path current = getDataFolder().toPath();
        Path legacy = current.resolveSibling("McpvpUhc");
        if (!Files.exists(legacy) || legacy.equals(current)) return;
        try {
            if (!Files.exists(current)) {
                try {
                    Files.move(legacy, current);
                    getLogger().info("Перенесена папка данных McpvpUhc в mcpvp.");
                    return;
                } catch (IOException ignored) {
                    // Fall through and copy missing files if a filesystem rename is unavailable.
                }
            }
            Files.createDirectories(current);
            try (Stream<Path> files = Files.walk(legacy)) {
                for (Path source : files.sorted().toList()) {
                    Path destination = current.resolve(legacy.relativize(source));
                    if (Files.isDirectory(source)) Files.createDirectories(destination);
                    else if (!Files.exists(destination)) {
                        Files.createDirectories(destination.getParent());
                        Files.copy(source, destination);
                    }
                }
            }
            getLogger().info("Сохранённые данные скопированы из McpvpUhc в mcpvp; исходная папка оставлена как резервная.");
        } catch (IOException exception) {
            getLogger().warning("Не удалось полностью перенести plugins/McpvpUhc в plugins/mcpvp: " + exception.getMessage());
        }
    }

    KitEditorManager kitEditorManager() { return kitEditorManager; }

    boolean kitEditingBlocked(Player player) {
        return matchManager != null && matchManager.isMatchActive() && matchManager.isParticipant(player);
    }

    @Override
    public void onDisable() {
        if (kitEditorManager != null) kitEditorManager.shutdown();
        if (matchManager != null) matchManager.shutdown();
    }

    /** Creates an edible player-head-model item with its own skin/effects/cooldown data. */
    public ItemStack createGoldenHead() {
        if (!getConfig().getBoolean("golden-head.enabled", true)) {
            throw new IllegalStateException("Golden Heads are disabled in config.yml");
        }
        ItemStack item = ItemStack.of(Material.GOLDEN_CARROT);
        item.editPersistentDataContainer(pdc -> pdc.set(headKey, PersistentDataType.BYTE, (byte) 1));
        item.setData(DataComponentTypes.ITEM_NAME,
                miniMessage.deserialize(getConfig().getString("golden-head.item-name", "<gold>Golden Head")));
        item.setData(DataComponentTypes.ITEM_MODEL, Key.key("minecraft", "player_head"));

        String texture = getConfig().getString("golden-head.head-texture", "").trim();
        if (!texture.isEmpty()) {
            UUID profileId = UUID.nameUUIDFromBytes(texture.getBytes(StandardCharsets.UTF_8));
            item.setData(DataComponentTypes.PROFILE, ResolvableProfile.resolvableProfile()
                    .uuid(profileId)
                    .addProperty(new ProfileProperty("textures", texture))
                    .build());
        }

        item.setData(DataComponentTypes.FOOD, FoodProperties.food()
                .nutrition(0)
                .saturation(0.0f)
                .canAlwaysEat(true)
                .build());
        List<PotionEffect> effects = configuredEffects();
        Consumable consumable = Consumable.consumable()
                .consumeSeconds((float) Math.max(0.05, getConfig().getDouble("golden-head.eat-seconds", 1.0)))
                .animation(ItemUseAnimation.EAT)
                .addEffect(ConsumeEffect.applyStatusEffects(effects, 1.0f))
                .build();
        item.setData(DataComponentTypes.CONSUMABLE, consumable);

        double cooldown = getConfig().getDouble("golden-head.cooldown-seconds", 10.0);
        if (Double.isFinite(cooldown) && cooldown > 0.0) {
            item.setData(DataComponentTypes.USE_COOLDOWN, UseCooldown.useCooldown((float) cooldown)
                    .cooldownGroup(Key.key("mcpvpuhc", "golden_head"))
                    .build());
        }
        return item;
    }

    public void giveGoldenHeads(Player player, int amount) {
        if (amount < 1 || amount > 64) throw new IllegalArgumentException("amount must be 1..64");
        ItemStack stack = createGoldenHead();
        stack.setAmount(amount);
        player.getInventory().addItem(stack).values()
                .forEach(leftover -> player.getWorld().dropItemNaturally(player.getLocation(), leftover));
    }

    private List<PotionEffect> configuredEffects() {
        List<PotionEffect> effects = new ArrayList<>();
        addConfiguredEffect(effects, "golden-head.effects.regeneration", PotionEffectType.REGENERATION, 2, 5);
        addConfiguredEffect(effects, "golden-head.effects.absorption", PotionEffectType.ABSORPTION, 1, 120);
        if (getConfig().getBoolean("golden-head.speed.enabled", false)) {
            addConfiguredEffect(effects, "golden-head.speed", PotionEffectType.SPEED, 1, 5);
        }
        return effects;
    }

    private void addConfiguredEffect(List<PotionEffect> target, String path, PotionEffectType type,
                                     int defaultLevel, int defaultDurationSeconds) {
        int level = getConfig().getInt(path + ".level", defaultLevel);
        int seconds = getConfig().getInt(path + ".duration-seconds", defaultDurationSeconds);
        if (level < 1 || level > 256 || seconds < 1 || seconds > 86_400) {
            getLogger().warning("Invalid Golden Head effect settings at " + path + "; using safe defaults.");
            level = defaultLevel;
            seconds = defaultDurationSeconds;
        }
        target.add(new PotionEffect(type, seconds * 20, level - 1, false, true, true));
    }

    private void registerGoldenHeadRecipe() {
        NamespacedKey recipeKey = new NamespacedKey(this, "golden_head_recipe");
        Bukkit.removeRecipe(recipeKey);
        if (!getConfig().getBoolean("golden-head.recipe.enabled", true)
                || !getConfig().getBoolean("golden-head.enabled", true)) return;
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, createGoldenHead());
        recipe.shape("GGG", "GHG", "GGG");
        recipe.setIngredient('G', Material.GOLD_INGOT);
        recipe.setIngredient('H', Material.PLAYER_HEAD);
        Bukkit.addRecipe(recipe);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("kit")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Редактор набора доступен только игрокам."));
                return true;
            }
            if (matchManager.isMatchActive() && matchManager.isParticipant(player)) {
                player.sendMessage(Component.text("Во время матча редактировать или сбрасывать набор нельзя."));
                return true;
            }
            if (args.length == 1) {
                kitEditorManager.open(player);
                return true;
            }
            KitType type = args.length == 2 ? KitType.find(args[1])
                    : args.length == 3 && args[1].equalsIgnoreCase("reset") ? KitType.find(args[2]) : null;
            if (type != null && args.length == 2) {
                kitEditorManager.edit(player, type);
                return true;
            }
            if ((args.length == 2 && args[1].equalsIgnoreCase("reset"))
                    || (args.length == 3 && args[1].equalsIgnoreCase("reset") && type != null)) {
                KitType resetType = args.length == 3 ? type : KitType.UHC;
                try {
                    boolean hadPersonalKit = kitEditorManager.resetKit(player.getUniqueId(), resetType);
                    player.sendMessage(Component.text(hadPersonalKit
                            ? "Ваш личный набор " + resetType.title + " сброшен к стандартной раскладке. Другие игроки не изменены."
                            : "Для набора " + resetType.title + " уже используется стандартная раскладка."));
                } catch (IOException exception) {
                    getLogger().severe("Could not reset personal kit for " + player.getUniqueId() + ": " + exception.getMessage());
                    player.sendMessage(Component.text("Не удалось сбросить набор; сохранённый вариант не изменён."));
                }
                return true;
            }
            player.sendMessage(Component.text("Использование: /mcpvp kit [uhc|netherpot|reset [uhc|netherpot]]"));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!hasAdminPermission(sender)) {
                sender.sendMessage(Component.text("Недостаточно прав."));
                return true;
            }
            if (matchManager.isMatchActive()) {
                sender.sendMessage(Component.text("Нельзя перезагрузить настройки во время матча."));
                return true;
            }
            reloadConfig();
            registerGoldenHeadRecipe();
            sender.sendMessage(Component.text("Конфигурация MCPvP UHC перезагружена."));
            return true;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("head") && args[1].equalsIgnoreCase("give")) {
            if (!hasAdminPermission(sender)) {
                sender.sendMessage(Component.text("Недостаточно прав."));
                return true;
            }
            Player target;
            int amount = 1;
            if (args.length >= 3) {
                target = Bukkit.getPlayerExact(args[2]);
                if (target == null) {
                    sender.sendMessage(Component.text("Игрок должен быть в сети."));
                    return true;
                }
            } else if (sender instanceof Player player) target = player;
            else {
                sender.sendMessage(Component.text("Использование: /mcpvp head give <игрок> [количество]"));
                return true;
            }
            if (args.length >= 4) {
                try {
                    amount = Integer.parseInt(args[3]);
                } catch (NumberFormatException exception) {
                    sender.sendMessage(Component.text("Количество должно быть числом от 1 до 64."));
                    return true;
                }
            }
            if (amount < 1 || amount > 64) {
                sender.sendMessage(Component.text("Количество должно быть от 1 до 64."));
                return true;
            }
            giveGoldenHeads(target, amount);
            sender.sendMessage(Component.text("Выдано Golden Head: " + target.getName() + " ×" + amount + "."));
            return true;
        }
        return matchManager.onCommand(sender, command, label, args);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> root = new ArrayList<>(matchManager.rootCommands());
            root.add("head");
            root.add("kit");
            root.add("reload");
            return root.stream().filter(value -> value.startsWith(args[0].toLowerCase())).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("head")) return List.of("give");
        if (args.length == 2 && args[0].equalsIgnoreCase("kit")) return List.of("uhc", "netherpot", "reset");
        if (args.length == 3 && args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("reset"))
            return List.of("uhc", "netherpot");
        if (args.length == 3 && args[0].equalsIgnoreCase("head") && args[1].equalsIgnoreCase("give")) {
            String prefix = args[2].toLowerCase();
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(name -> name.toLowerCase().startsWith(prefix)).toList();
        }
        if (args.length == 2 || args.length == 3) return matchManager.tabComplete(args);
        return List.of();
    }
}
