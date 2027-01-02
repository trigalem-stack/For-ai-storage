/*
 * McpvpUhc — MCPvP-inspired UHC minigame for Paper 1.21.11.
 * Copyright (C) 2026 For-ai-storage contributors.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3 only. See LICENSE.
 */
package ru.astrum.mcpvpuhc;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Per-player kit editor with isolated armor/offhand slots and atomic persistence. */
public final class KitEditorManager implements Listener {
    private static final int GUI_SIZE = 54;
    private static final int SAVE_SLOT = 49;
    private static final int CANCEL_SLOT = 45;
    private static final int RESET_SLOT = 47;
    private static final int INFO_SLOT = 53;
    private static final int CANCEL_SELECTION_SLOT = 22;
    private static final int KIT_SLOTS = 41; // 0..35 storage, 36..39 armor, 40 offhand
    private final JavaPlugin plugin;
    private final Path kitDirectory;
    private final Path recoveryDirectory;
    private final NamespacedKey controlKey;
    private final NamespacedKey editorItemKey;
    private final Map<UUID, EditorHolder> openEditors = new HashMap<>();
    private final Map<UUID, SelectionHolder> openSelections = new HashMap<>();

    public KitEditorManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.kitDirectory = plugin.getDataFolder().toPath().resolve("player-kits");
        this.recoveryDirectory = plugin.getDataFolder().toPath().resolve("kit-editor-recovery");
        this.controlKey = new NamespacedKey(plugin, "kit_editor_control");
        this.editorItemKey = new NamespacedKey(plugin, "kit_editor_preview_item");
    }

    public void open(Player player) {
        openKitSelection(player);
    }

    public void edit(Player player, KitType type) {
        if (type == null) {
            openKitSelection(player);
            return;
        }
        openEditor(player, type);
    }

    public void openMatchKitSelection(Player admin, Consumer<KitType> selected) {
        showKitSelection(admin, true, selected);
    }

    public void cancelPendingMatchSelections() {
        for (SelectionHolder selection : java.util.List.copyOf(openSelections.values())) {
            if (!selection.matchSelection || !openSelections.remove(selection.playerId, selection)) continue;
            Player player = Bukkit.getPlayer(selection.playerId);
            if (player != null && player.isOnline()
                    && player.getOpenInventory().getTopInventory().getHolder() == selection) {
                player.closeInventory();
            }
        }
    }

    private void openKitSelection(Player player) {
        if (hasCursorItem(player)) {
            player.sendMessage(Component.text("Сначала верните предмет с курсора в свой инвентарь, затем откройте редактор."));
            return;
        }
        showKitSelection(player, false, null);
    }

    private void showKitSelection(Player player, boolean matchSelection, Consumer<KitType> selected) {
        if (!player.isOnline()) return;
        SelectionHolder old = openSelections.remove(player.getUniqueId());
        if (old != null && player.getOpenInventory().getTopInventory().getHolder() == old)
            player.closeInventory();
        SelectionHolder holder = new SelectionHolder(player.getUniqueId(), matchSelection, selected);
        Inventory inventory = Bukkit.createInventory(holder, 27,
                Component.text(matchSelection ? "Набор матча — выбор администратора" : "Выбор набора для редактора"));
        holder.inventory = inventory;
        inventory.setItem(11, kitIcon(KitType.UHC));
        inventory.setItem(15, kitIcon(KitType.NETHERPOT));
        if (matchSelection) inventory.setItem(CANCEL_SELECTION_SLOT,
                control(Material.BARRIER, "Отменить запуск", "Арена не будет подготавливаться."));
        openSelections.put(player.getUniqueId(), holder);
        player.openInventory(inventory);
    }

    private ItemStack kitIcon(KitType type) {
        ItemStack item = new ItemStack(type.icon);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(type == KitType.UHC ? "Стандартный UHC" : "Netherpot"));
        meta.getPersistentDataContainer().set(controlKey, PersistentDataType.STRING, "select-kit:" + type.name().toLowerCase(java.util.Locale.ROOT));
        if (type == KitType.NETHERPOT) {
            meta.addEnchant(Enchantment.PROTECTION, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        meta.lore(java.util.List.of(Component.text(type == KitType.UHC
                ? "Снаряжение стандартного UHC" : "Зелья и незеритовая броня")));
        item.setItemMeta(meta);
        return item;
    }

    private void openEditor(Player player, KitType type) {
        if (!player.isOnline()) return;
        player.closeInventory(); // close any previous menu before taking a clean player-inventory snapshot
        if (hasCursorItem(player)) {
            player.sendMessage(Component.text("Сначала верните предмет с курсора в свой инвентарь; его нельзя добавлять в кит."));
            return;
        }
        ItemStack[] kit = loadKit(player.getUniqueId(), type);
        EditorHolder holder = new EditorHolder(player.getUniqueId(), snapshotPlayerInventory(player), type);
        try {
            persistRecoverySnapshot(holder.playerId, holder.originalInventory);
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not create kit-editor inventory recovery snapshot for " + holder.playerId + ": " + exception.getMessage());
            player.sendMessage(Component.text("Редактор не открыт: не удалось безопасно сохранить ваше текущее состояние инвентаря."));
            return;
        }
        Inventory inventory = Bukkit.createInventory(holder, GUI_SIZE, Component.text("Редактор набора: " + type.title));
        holder.inventory = inventory;
        for (int slot = 0; slot < KIT_SLOTS; slot++) inventory.setItem(slot, editorPreviewItem(kit[slot], type, slot));
        inventory.setItem(INFO_SLOT, control(Material.KNOWLEDGE_BOOK, "Набор: " + type.title,
                "Слоты брони и второй руки: 36–40", "Личная раскладка хранится отдельно для вас."));
        inventory.setItem(41, control(Material.GRAY_STAINED_GLASS_PANE, "Шлем", "Слот 36"));
        inventory.setItem(42, control(Material.GRAY_STAINED_GLASS_PANE, "Нагрудник", "Слот 37"));
        inventory.setItem(43, control(Material.GRAY_STAINED_GLASS_PANE, "Поножи", "Слот 38"));
        inventory.setItem(44, control(Material.GRAY_STAINED_GLASS_PANE, "Ботинки", "Слот 39"));
        inventory.setItem(CANCEL_SLOT, control(Material.BARRIER, "Отменить изменения", "Закрыть без сохранения"));
        inventory.setItem(46, control(Material.GRAY_STAINED_GLASS_PANE, "Вторая рука", "Слот 40"));
        inventory.setItem(RESET_SLOT, control(Material.CLOCK, "Сбросить до стандартного набора",
                "Удалить личное сохранение этого набора", "Стандартная раскладка применится сразу."));
        inventory.setItem(SAVE_SLOT, control(Material.LIME_CONCRETE, "Сохранить изменения",
                "Сохранится только ваш набор " + type.title + "."));
        openEditors.put(player.getUniqueId(), holder);
        player.openInventory(inventory);
    }

    public ItemStack[] getKit(UUID playerId) {
        return getKit(playerId, KitType.UHC);
    }

    public ItemStack[] getKit(UUID playerId, KitType type) {
        return loadKit(playerId, type);
    }

    public boolean resetKit(UUID playerId) throws IOException {
        return resetKit(playerId, KitType.UHC);
    }

    public boolean resetKit(UUID playerId, KitType type) throws IOException {
        return Files.deleteIfExists(kitFile(playerId, type));
    }

    public void applyKit(Player player) {
        applyKit(player, KitType.UHC);
    }

    public void applyKit(Player player, KitType type) {
        ItemStack[] kit = loadKit(player.getUniqueId(), type);
        ItemStack[] storage = new ItemStack[36];
        // Editor slots are laid out as three main rows (0..26) followed by the hotbar
        // (27..35). Bukkit's PlayerInventory storage order is the reverse: hotbar 0..8,
        // then main inventory 9..35. Translate the saved/editor layout before applying.
        for (int editorSlot = 0; editorSlot < 27; editorSlot++)
            storage[editorSlot + 9] = cloneOrNull(kit[editorSlot]);
        for (int editorSlot = 27; editorSlot < 36; editorSlot++)
            storage[editorSlot - 27] = cloneOrNull(kit[editorSlot]);
        player.getInventory().setStorageContents(storage);
        player.getInventory().setHelmet(cloneOrNull(kit[36]));
        player.getInventory().setChestplate(cloneOrNull(kit[37]));
        player.getInventory().setLeggings(cloneOrNull(kit[38]));
        player.getInventory().setBoots(cloneOrNull(kit[39]));
        player.getInventory().setItemInOffHand(cloneOrNull(kit[40]));
    }

    private ItemStack[] loadKit(UUID playerId, KitType type) {
        Path file = kitFile(playerId, type);
        if (!Files.isRegularFile(file)) return defaultKit(type);
        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file.toFile());
            ItemStack[] result = new ItemStack[KIT_SLOTS];
            for (int slot = 0; slot < KIT_SLOTS; slot++) {
                Object value = yaml.get("items." + slot);
                if (value == null) continue;
                if (!(value instanceof ItemStack item) || item.getType().isAir() || item.getAmount() < 1
                        || item.getAmount() > item.getMaxStackSize()) {
                    throw new IllegalArgumentException("Invalid item at slot " + slot);
                }
                result[slot] = item.clone();
            }
            validateArmor(result);
            return result;
        } catch (Exception exception) {
            plugin.getLogger().severe("Could not load saved kit for " + playerId + "; using built-in defaults: " + exception.getMessage());
            return defaultKit(type);
        }
    }

    private void saveKit(UUID playerId, KitType type, ItemStack[] contents) throws IOException {
        validateArmor(contents);
        Files.createDirectories(kitDirectory);
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("format-version", 1);
        for (int slot = 0; slot < KIT_SLOTS; slot++) {
            if (contents[slot] != null && !contents[slot].getType().isAir()) yaml.set("items." + slot, contents[slot].clone());
        }
        Path destination = kitFile(playerId, type);
        Path temporary = Files.createTempFile(kitDirectory, playerId + "-", ".tmp");
        boolean moved = false;
        try {
            yaml.save(temporary.toFile());
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) Files.deleteIfExists(temporary);
        }
    }

    private Path kitFile(UUID playerId, KitType type) {
        return kitDirectory.resolve(type == KitType.UHC ? playerId + ".yml"
                : playerId + "-" + type.key + ".yml");
    }

    private ItemStack[] defaultKit(KitType type) {
        if (type == KitType.NETHERPOT) return defaultNetherpotKit();
        ItemStack[] kit = new ItemStack[KIT_SLOTS];
        Material armor = material("game.kit.armor", Material.DIAMOND);
        kit[36] = enchanted(armorPiece(armor, "_HELMET", Material.DIAMOND_HELMET), Enchantment.PROTECTION,
                level("game.kit.helmet-protection", 3));
        kit[37] = enchanted(armorPiece(armor, "_CHESTPLATE", Material.DIAMOND_CHESTPLATE), Enchantment.PROTECTION,
                level("game.kit.chestplate-protection", 3));
        kit[38] = enchanted(armorPiece(armor, "_LEGGINGS", Material.DIAMOND_LEGGINGS), Enchantment.PROTECTION,
                level("game.kit.leggings-protection", 2));
        kit[39] = enchanted(armorPiece(armor, "_BOOTS", Material.DIAMOND_BOOTS), Enchantment.PROTECTION,
                level("game.kit.boots-protection", 3));

        // Editor slots 0..26 are the three main rows; 27..35 are the hotbar.
        // applyKit() converts this display order to Bukkit's player-storage order.
        kit[27] = enchanted(material("game.kit.sword", Material.DIAMOND_SWORD), Enchantment.SHARPNESS,
                level("game.kit.sword-sharpness", 4));
        kit[28] = enchanted(material("game.kit.axe", Material.DIAMOND_AXE), Enchantment.SHARPNESS,
                level("game.kit.axe-sharpness", 1));
        int heads = amount("game.kit.golden-heads", 2, 0, 64);
        if (heads > 0 && plugin instanceof McpvpUhcPlugin uhc && plugin.getConfig().getBoolean("golden-head.enabled", true)) {
            kit[29] = uhc.createGoldenHead();
            kit[29].setAmount(Math.min(heads, kit[29].getMaxStackSize()));
        }
        putIfPositive(kit, 30, Material.GOLDEN_APPLE, amount("game.kit.golden-apples", 8, 0, 64));
        kit[31] = new ItemStack(Material.WATER_BUCKET);
        kit[32] = new ItemStack(Material.LAVA_BUCKET);
        kit[33] = unchargedCrossbow(level("game.kit.crossbow-quick-charge", 1));
        kit[34] = new ItemStack(Material.OAK_PLANKS, amount("game.kit.blocks", 64, 1, 64));
        kit[35] = new ItemStack(Material.COBWEB, amount("game.kit.cobwebs", 8, 1, 64));

        kit[3] = new ItemStack(Material.WATER_BUCKET);
        kit[4] = new ItemStack(Material.WATER_BUCKET);
        kit[5] = new ItemStack(Material.WATER_BUCKET);
        putIfPositive(kit, 8, Material.ARROW, amount("game.kit.arrows", 10, 1, 64));
        kit[13] = new ItemStack(Material.LAVA_BUCKET);
        kit[17] = enchanted(material("game.kit.bow", Material.BOW), Enchantment.POWER,
                level("game.kit.bow-power", 4));
        kit[22] = enchanted(material("game.kit.pickaxe", Material.DIAMOND_PICKAXE), Enchantment.EFFICIENCY,
                level("game.kit.pickaxe-efficiency", 3));
        kit[26] = new ItemStack(Material.OAK_PLANKS, amount("game.kit.blocks", 64, 1, 64));
        kit[40] = new ItemStack(Material.SHIELD);
        putIfPositive(kit, 9, Material.COOKED_BEEF, amount("game.kit.food", 0, 0, 64));
        return kit;
    }

    private ItemStack[] defaultNetherpotKit() {
        ItemStack[] kit = new ItemStack[KIT_SLOTS];
        kit[36] = netherArmor(Material.NETHERITE_HELMET, Enchantment.PROTECTION, 4);
        kit[37] = netherArmor(Material.NETHERITE_CHESTPLATE, Enchantment.PROTECTION, 4);
        kit[38] = netherArmor(Material.NETHERITE_LEGGINGS, Enchantment.PROTECTION, 4);
        kit[39] = netherArmor(Material.NETHERITE_BOOTS, Enchantment.PROTECTION, 4);
        kit[39].addUnsafeEnchantment(Enchantment.FEATHER_FALLING, 4);

        ItemStack sword = new ItemStack(Material.NETHERITE_SWORD);
        sword.addUnsafeEnchantment(Enchantment.SHARPNESS, 5);
        sword.addUnsafeEnchantment(Enchantment.UNBREAKING, 3);
        sword.addUnsafeEnchantment(Enchantment.SWEEPING_EDGE, 3);
        kit[27] = sword;

        // Match the supplied inventory screenshot exactly. Editor slots 0..26 are
        // the three main rows; slots 27..35 are the hotbar.
        for (int slot : new int[]{0, 1, 2, 3, 4, 9, 10, 11, 12, 13,
                18, 19, 20, 21, 22, 23, 24, 28, 29, 30, 31, 32})
            kit[slot] = splashPotion(PotionType.STRONG_HEALING);
        for (int slot : new int[]{5, 6, 7, 8, 33})
            kit[slot] = splashPotion(PotionType.STRONG_STRENGTH);
        for (int slot : new int[]{14, 15, 16, 17, 34})
            kit[slot] = splashPotion(PotionType.STRONG_SWIFTNESS);
        kit[25] = new ItemStack(Material.EXPERIENCE_BOTTLE, 64);
        kit[26] = new ItemStack(Material.TOTEM_OF_UNDYING);
        kit[35] = new ItemStack(Material.TOTEM_OF_UNDYING);
        kit[40] = new ItemStack(Material.GOLDEN_APPLE, 64);
        return kit;
    }

    private ItemStack netherArmor(Material material, Enchantment protection, int protectionLevel) {
        ItemStack armor = new ItemStack(material);
        armor.addUnsafeEnchantment(protection, protectionLevel);
        armor.addUnsafeEnchantment(Enchantment.UNBREAKING, 3);
        armor.addUnsafeEnchantment(Enchantment.MENDING, 1);
        return armor;
    }

    private ItemStack splashPotion(PotionType type) {
        ItemStack potion = new ItemStack(Material.SPLASH_POTION);
        if (potion.getItemMeta() instanceof PotionMeta meta) {
            meta.setBasePotionType(type);
            potion.setItemMeta(meta);
        }
        return potion;
    }

    private ItemStack unchargedCrossbow(int quickChargeLevel) {
        ItemStack crossbow = new ItemStack(material("game.kit.crossbow", Material.CROSSBOW));
        if (crossbow.getItemMeta() instanceof CrossbowMeta meta) {
            meta.setChargedProjectiles(java.util.List.of());
            crossbow.setItemMeta(meta);
        }
        if (quickChargeLevel > 0) crossbow.addUnsafeEnchantment(Enchantment.QUICK_CHARGE, quickChargeLevel);
        return crossbow;
    }

    private void putIfPositive(ItemStack[] kit, int slot, Material material, int amount) {
        if (amount > 0) kit[slot] = new ItemStack(material, amount);
    }

    private int amount(String path, int fallback, int min, int max) {
        return Math.max(min, Math.min(max, plugin.getConfig().getInt(path, fallback)));
    }

    private int level(String path, int fallback) {
        return Math.max(0, Math.min(10, plugin.getConfig().getInt(path, fallback)));
    }

    private Material material(String path, Material fallback) {
        Material result = Material.matchMaterial(plugin.getConfig().getString(path, fallback.name()));
        return result == null || result.isAir() ? fallback : result;
    }

    private Material armorPiece(Material base, String suffix, Material fallback) {
        Material result = Material.matchMaterial(base.name() + suffix);
        return result == null ? fallback : result;
    }

    private ItemStack enchanted(Material material, Enchantment enchantment, int level) {
        ItemStack item = new ItemStack(material);
        if (level > 0) item.addUnsafeEnchantment(enchantment, level);
        return item;
    }

    private ItemStack editorPreviewItem(ItemStack source, KitType type, int slot) {
        if (source == null || source.getType().isAir()) return null;
        ItemStack item = source.clone();
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(editorItemKey, PersistentDataType.STRING,
                "kit-preview:" + type.name().toLowerCase(java.util.Locale.ROOT) + ":" + slot);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isEditorPreviewItem(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(editorItemKey, PersistentDataType.STRING);
    }

    private void discardEditorPreviewItems(Player player) {
        if (isEditorPreviewItem(player.getItemOnCursor())) player.setItemOnCursor(null);
        ItemStack[] storage = player.getInventory().getStorageContents();
        boolean changed = false;
        for (int slot = 0; slot < storage.length; slot++) {
            if (isEditorPreviewItem(storage[slot])) {
                storage[slot] = null;
                changed = true;
            }
        }
        if (changed) player.getInventory().setStorageContents(storage);
        if (isEditorPreviewItem(player.getInventory().getHelmet())) player.getInventory().setHelmet(null);
        if (isEditorPreviewItem(player.getInventory().getChestplate())) player.getInventory().setChestplate(null);
        if (isEditorPreviewItem(player.getInventory().getLeggings())) player.getInventory().setLeggings(null);
        if (isEditorPreviewItem(player.getInventory().getBoots())) player.getInventory().setBoots(null);
        if (isEditorPreviewItem(player.getInventory().getItemInOffHand())) player.getInventory().setItemInOffHand(null);
    }

    private ItemStack control(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name));
        meta.getPersistentDataContainer().set(controlKey, PersistentDataType.STRING, name);
        meta.lore(java.util.Arrays.stream(lore).map(Component::text).toList());
        item.setItemMeta(meta);
        return item;
    }

    private boolean hasCursorItem(Player player) {
        ItemStack cursor = player.getItemOnCursor();
        return cursor != null && !cursor.getType().isAir();
    }

    private boolean isControl(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(controlKey, PersistentDataType.STRING);
    }

    private boolean isEditable(int slot) { return slot >= 0 && slot <= 40; }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SelectionHolder selection) {
            handleKitSelectionClick(event, selection);
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof EditorHolder holder)) return;
        if (!(event.getWhoClicked() instanceof Player player) || !holder.playerId.equals(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        if (plugin instanceof McpvpUhcPlugin uhc && uhc.kitEditingBlocked(player)) {
            event.setCancelled(true);
            player.closeInventory();
            player.sendMessage(Component.text("Во время матча редактировать кит нельзя."));
            return;
        }
        int raw = event.getRawSlot();
        if (raw == RESET_SLOT) {
            event.setCancelled(true);
            try {
                resetKit(player.getUniqueId(), holder.type);
                ItemStack[] defaults = defaultKit(holder.type);
                Inventory editor = event.getView().getTopInventory();
                for (int slot = 0; slot < KIT_SLOTS; slot++) editor.setItem(slot, editorPreviewItem(defaults[slot], holder.type, slot));
                player.sendMessage(Component.text("Личный набор сброшен до стандартной раскладки "
                        + holder.type.title + "."));
            } catch (IOException exception) {
                plugin.getLogger().severe("Failed to reset kit for " + player.getUniqueId() + ": " + exception.getMessage());
                player.sendMessage(Component.text("Не удалось сбросить набор. Сохранённая раскладка не изменена."));
            }
            return;
        }
        if (raw == CANCEL_SLOT) {
            event.setCancelled(true);
            player.closeInventory();
            player.sendMessage(Component.text("Изменения кита отменены."));
            return;
        }
        if (raw == SAVE_SLOT) {
            event.setCancelled(true);
            if (event.getCursor() != null && !event.getCursor().getType().isAir()) {
                player.sendMessage(Component.text("Сначала положите предмет с курсора в слот или верните его в инвентарь."));
                return;
            }
            ItemStack[] kit = readEditorInventory(event.getView().getTopInventory());
            try {
                validateArmor(kit);
                saveKit(player.getUniqueId(), holder.type, kit);
                player.closeInventory();
                player.sendMessage(Component.text("Ваш личный набор " + holder.type.title
                        + " сохранён отдельно и будет применён в следующих раундах."));
            } catch (IllegalArgumentException exception) {
                player.sendMessage(Component.text("Нельзя сохранить: " + exception.getMessage()));
            } catch (IOException exception) {
                plugin.getLogger().severe("Failed to save kit for " + player.getUniqueId() + ": " + exception.getMessage());
                player.sendMessage(Component.text("Не удалось сохранить кит. Старый сохранённый вариант не изменён."));
            }
            return;
        }
        if (raw < 0) {
            event.setCancelled(true);
            return;
        }
        if (raw >= GUI_SIZE) {
            // The player inventory is never a source for kit contents. Only items already
            // present in this kit or created within the editor can be saved into its slots.
            event.setCancelled(true);
            return;
        }
        if (raw == INFO_SLOT || !isEditable(raw) || isControl(event.getCurrentItem())) {
            event.setCancelled(true);
            return;
        }
        if (event.getClick().isShiftClick() || event.getClick().isKeyboardClick() || event.getClick().isCreativeAction()
                || event.getClick() == ClickType.DROP || event.getClick() == ClickType.CONTROL_DROP
                || event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY
                || event.getAction() == InventoryAction.HOTBAR_SWAP
                || event.getAction() == InventoryAction.HOTBAR_MOVE_AND_READD
                || event.getAction() == InventoryAction.DROP_ALL_CURSOR
                || event.getAction() == InventoryAction.DROP_ONE_CURSOR
                || event.getAction() == InventoryAction.DROP_ALL_SLOT
                || event.getAction() == InventoryAction.DROP_ONE_SLOT
                || event.getAction() == InventoryAction.CLONE_STACK
                || event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }
        if (raw >= 36 && raw <= 39) {
            ItemStack cursor = event.getCursor();
            if (cursor != null && !cursor.getType().isAir() && !fitsArmorSlot(raw, cursor.getType())) {
                event.setCancelled(true);
                player.sendMessage(Component.text("В этот слот подходит только соответствующая часть брони."));
                return;
            }
        }
    }

    private void handleKitSelectionClick(InventoryClickEvent event, SelectionHolder holder) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !holder.playerId.equals(player.getUniqueId())) return;
        int raw = event.getRawSlot();
        if (holder.matchSelection && raw == CANCEL_SELECTION_SLOT) {
            openSelections.remove(holder.playerId, holder);
            player.closeInventory();
            player.sendMessage(Component.text("Запуск матча отменён. Арена не создавалась."));
            if (holder.selected != null) holder.selected.accept(null);
            return;
        }
        KitType type = raw == 11 ? KitType.UHC : raw == 15 ? KitType.NETHERPOT : null;
        if (type == null) return;
        openSelections.remove(holder.playerId, holder);
        player.closeInventory();
        if (holder.matchSelection) {
            if (holder.selected != null) holder.selected.accept(type);
        } else {
            openEditor(player, type);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SelectionHolder) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof EditorHolder holder)) return;
        if (!(event.getWhoClicked() instanceof Player player) || !holder.playerId.equals(player.getUniqueId())
                || (plugin instanceof McpvpUhcPlugin uhc && uhc.kitEditingBlocked(player))) {
            event.setCancelled(true);
            return;
        }
        for (int raw : event.getRawSlots()) {
            if (raw >= GUI_SIZE) {
                event.setCancelled(true);
                return;
            }
            if (raw < GUI_SIZE && (!isEditable(raw) || raw == INFO_SLOT)) {
                event.setCancelled(true);
                return;
            }
            if (raw >= 36 && raw <= 39 && event.getOldCursor() != null
                    && !event.getOldCursor().getType().isAir() && !fitsArmorSlot(raw, event.getOldCursor().getType())) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof SelectionHolder selection) {
            boolean wasOpen = openSelections.remove(selection.playerId, selection);
            if (wasOpen && selection.matchSelection && selection.selected != null)
                selection.selected.accept(null);
            return;
        }
        if (!(event.getInventory().getHolder() instanceof EditorHolder holder)) return;
        openEditors.remove(holder.playerId, holder);
        if (event.getPlayer() instanceof Player player && holder.playerId.equals(player.getUniqueId())) {
            restorePlayerInventory(player, holder.originalInventory);
            discardEditorPreviewItems(player);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) discardEditorPreviewItems(player);
            });
            deleteRecoverySnapshot(holder.playerId);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        SelectionHolder selection = openSelections.remove(event.getPlayer().getUniqueId());
        if (selection != null && selection.matchSelection && selection.selected != null)
            selection.selected.accept(null);
        EditorHolder holder = openEditors.remove(event.getPlayer().getUniqueId());
        if (holder != null) {
            restorePlayerInventory(event.getPlayer(), holder.originalInventory);
            discardEditorPreviewItems(event.getPlayer());
            deleteRecoverySnapshot(holder.playerId);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Path recoveryFile = recoveryFile(event.getPlayer().getUniqueId());
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = event.getPlayer();
            if (!player.isOnline()) return;
            discardEditorPreviewItems(player);
            if (!Files.isRegularFile(recoveryFile)) return;
            try {
                YamlConfiguration yaml = YamlConfiguration.loadConfiguration(recoveryFile.toFile());
                ItemStack[] snapshot = new ItemStack[KIT_SLOTS];
                for (int slot = 0; slot < KIT_SLOTS; slot++) {
                    Object value = yaml.get("items." + slot);
                    if (value == null) continue;
                    if (!(value instanceof ItemStack item) || item.getAmount() < 1 || item.getAmount() > item.getMaxStackSize()) {
                        throw new IllegalArgumentException("Invalid recovery item at slot " + slot);
                    }
                    snapshot[slot] = item.clone();
                }
                restorePlayerInventory(player, snapshot);
                discardEditorPreviewItems(player);
                deleteRecoverySnapshot(player.getUniqueId());
                player.sendMessage(Component.text("После аварийного закрытия редактора восстановлен ваш исходный инвентарь."));
            } catch (Exception exception) {
                plugin.getLogger().severe("Could not recover kit-editor inventory for " + player.getUniqueId() + ": " + exception.getMessage());
            }
        });
    }

    public void shutdown() {
        openSelections.clear();
        for (UUID playerId : java.util.List.copyOf(openEditors.keySet())) {
            Player player = Bukkit.getPlayer(playerId);
            EditorHolder holder = openEditors.get(playerId);
            if (player != null && holder != null) {
                if (player.getOpenInventory().getTopInventory().getHolder() == holder) player.closeInventory();
                else {
                    restorePlayerInventory(player, holder.originalInventory);
                    discardEditorPreviewItems(player);
                    openEditors.remove(playerId, holder);
                    deleteRecoverySnapshot(playerId);
                }
            }
        }
    }

    private void persistRecoverySnapshot(UUID playerId, ItemStack[] snapshot) throws IOException {
        Files.createDirectories(recoveryDirectory);
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("format-version", 1);
        for (int slot = 0; slot < KIT_SLOTS; slot++) {
            if (snapshot[slot] != null && !snapshot[slot].getType().isAir()) yaml.set("items." + slot, snapshot[slot].clone());
        }
        Path temporary = Files.createTempFile(recoveryDirectory, playerId + "-", ".tmp");
        boolean moved = false;
        try {
            yaml.save(temporary.toFile());
            try {
                Files.move(temporary, recoveryFile(playerId), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, recoveryFile(playerId), StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) Files.deleteIfExists(temporary);
        }
    }

    private Path recoveryFile(UUID playerId) {
        return recoveryDirectory.resolve(playerId + ".yml");
    }

    private void deleteRecoverySnapshot(UUID playerId) {
        try {
            Files.deleteIfExists(recoveryFile(playerId));
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not remove restored kit-editor recovery file for " + playerId + ": " + exception.getMessage());
        }
    }

    private ItemStack[] snapshotPlayerInventory(Player player) {
        ItemStack[] snapshot = new ItemStack[KIT_SLOTS];
        ItemStack[] storage = player.getInventory().getStorageContents();
        for (int slot = 0; slot < 36; slot++) snapshot[slot] = cloneOrNull(storage[slot]);
        snapshot[36] = cloneOrNull(player.getInventory().getHelmet());
        snapshot[37] = cloneOrNull(player.getInventory().getChestplate());
        snapshot[38] = cloneOrNull(player.getInventory().getLeggings());
        snapshot[39] = cloneOrNull(player.getInventory().getBoots());
        snapshot[40] = cloneOrNull(player.getInventory().getItemInOffHand());
        return snapshot;
    }

    private void restorePlayerInventory(Player player, ItemStack[] snapshot) {
        ItemStack[] storage = new ItemStack[36];
        for (int slot = 0; slot < 36; slot++) storage[slot] = cloneOrNull(snapshot[slot]);
        player.getInventory().setStorageContents(storage);
        player.getInventory().setHelmet(cloneOrNull(snapshot[36]));
        player.getInventory().setChestplate(cloneOrNull(snapshot[37]));
        player.getInventory().setLeggings(cloneOrNull(snapshot[38]));
        player.getInventory().setBoots(cloneOrNull(snapshot[39]));
        player.getInventory().setItemInOffHand(cloneOrNull(snapshot[40]));
    }

    private ItemStack[] readEditorInventory(Inventory inventory) {
        ItemStack[] kit = new ItemStack[KIT_SLOTS];
        for (int slot = 0; slot < 36; slot++) kit[slot] = cloneOrNull(inventory.getItem(slot));
        for (int slot = 36; slot < KIT_SLOTS; slot++) kit[slot] = cloneOrNull(inventory.getItem(slot));
        for (ItemStack item : kit) {
            if (item != null && item.hasItemMeta()) {
                ItemMeta meta = item.getItemMeta();
                meta.getPersistentDataContainer().remove(editorItemKey);
                item.setItemMeta(meta);
            }
        }
        return kit;
    }

    private void validateArmor(ItemStack[] kit) {
        String[] labels = {"шлем", "нагрудник", "поножи", "ботинки"};
        for (int slot = 0; slot < KIT_SLOTS; slot++) {
            ItemStack item = kit[slot];
            if (item == null || item.getType().isAir()) continue;
            if (item.getAmount() < 1 || item.getAmount() > item.getMaxStackSize()) {
                throw new IllegalArgumentException("неверное количество предметов в слоте " + slot);
            }
        }
        for (int i = 0; i < 4; i++) {
            ItemStack item = kit[36 + i];
            if (item != null && !item.getType().isAir()) {
                if (!fitsArmorSlot(36 + i, item.getType())) {
                    throw new IllegalArgumentException("слот «" + labels[i] + "» содержит неподходящий предмет");
                }
                if (item.getAmount() != 1) throw new IllegalArgumentException("в слоте брони должен быть один предмет");
            }
        }
    }

    private boolean fitsArmorSlot(int slot, Material type) {
        return switch (slot) {
            case 36 -> type.name().endsWith("_HELMET") || type == Material.CARVED_PUMPKIN || type == Material.TURTLE_HELMET;
            case 37 -> type.name().endsWith("_CHESTPLATE") || type == Material.ELYTRA;
            case 38 -> type.name().endsWith("_LEGGINGS");
            case 39 -> type.name().endsWith("_BOOTS");
            default -> true;
        };
    }

    private ItemStack cloneOrNull(ItemStack item) {
        return item == null || item.getType().isAir() ? null : item.clone();
    }

    private static final class EditorHolder implements InventoryHolder {
        private final UUID playerId;
        private final ItemStack[] originalInventory;
        private final KitType type;
        private Inventory inventory;
        private EditorHolder(UUID playerId, ItemStack[] originalInventory, KitType type) {
            this.playerId = playerId;
            this.originalInventory = originalInventory;
            this.type = type;
        }
        @Override public Inventory getInventory() { return inventory; }
    }

    private static final class SelectionHolder implements InventoryHolder {
        private final UUID playerId;
        private final boolean matchSelection;
        private final Consumer<KitType> selected;
        private Inventory inventory;
        private SelectionHolder(UUID playerId, boolean matchSelection, Consumer<KitType> selected) {
            this.playerId = playerId;
            this.matchSelection = matchSelection;
            this.selected = selected;
        }
        @Override public Inventory getInventory() { return inventory; }
    }
}
