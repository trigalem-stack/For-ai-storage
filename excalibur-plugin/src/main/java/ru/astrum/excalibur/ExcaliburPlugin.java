/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.kyori.adventure.text.Component
 *  org.bukkit.Bukkit
 *  org.bukkit.Material
 *  org.bukkit.NamespacedKey
 *  org.bukkit.Particle
 *  org.bukkit.Sound
 *  org.bukkit.attribute.Attribute
 *  org.bukkit.attribute.AttributeModifier
 *  org.bukkit.attribute.AttributeModifier$Operation
 *  org.bukkit.command.Command
 *  org.bukkit.command.CommandExecutor
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.block.Action
 *  org.bukkit.event.entity.EntityDamageEvent
 *  org.bukkit.event.entity.EntityDamageEvent$DamageCause
 *  org.bukkit.event.inventory.PrepareSmithingEvent
 *  org.bukkit.event.player.PlayerInteractEvent
 *  org.bukkit.inventory.EquipmentSlotGroup
 *  org.bukkit.inventory.ItemFlag
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.plugin.java.JavaPlugin
 */
package ru.astrum.excalibur;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public class ExcaliburPlugin
extends JavaPlugin
implements Listener,
CommandExecutor {
    private final Map<UUID, ShieldInfo> activeShields = new ConcurrentHashMap<UUID, ShieldInfo>();

    public void onEnable() {
        this.saveDefaultConfig();
        this.getServer().getPluginManager().registerEvents((Listener)this, (Plugin)this);
        if (this.getCommand("excalibur") != null) {
            this.getCommand("excalibur").setExecutor((CommandExecutor)this);
        }
        refreshAllExcaliburLore();
        Bukkit.getScheduler().runTaskTimer((Plugin)this, () -> {
            long now = System.currentTimeMillis();
            for (Player p : Bukkit.getOnlinePlayers()) {
                boolean hasSword;
                UUID uuid = p.getUniqueId();
                ShieldInfo info = this.activeShields.get(uuid);
                if (info != null && now > info.endTime) {
                    this.activeShields.remove(uuid);
                    info = null;
                    p.sendTitle("", "\u00a7c\u00a7l\u0412\u0440\u0435\u043c\u044f \u0449\u0438\u0442\u0430 \u0438\u0441\u0442\u0435\u043a\u043b\u043e!", 10, 40, 10);
                    p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.5f, 1.5f);
                }
                ItemStack main = p.getInventory().getItemInMainHand();
                ItemStack off = p.getInventory().getItemInOffHand();
                boolean bl = hasSword = this.isExcalibur(main) || this.isExcalibur(off);
                if (hasSword) {
                    long cdLeft;
                    long cdEnd = Math.max(this.getCooldownEnd(main), this.getCooldownEnd(off));
                    long l = cdLeft = cdEnd > now ? (cdEnd - now) / 1000L : 0L;
                    if (info != null) {
                        p.sendActionBar((Component)Component.text((String)("\u00a7a\u0410\u041a\u0422\u0418\u0412\u0415\u041d \u00a78| \u00a7e\u0423\u0434\u0430\u0440\u044b: " + info.hitsLeft + " \u00a78| \u00a7c" + cdLeft + "\u0441")));
                        continue;
                    }
                    if (cdLeft > 0L) {
                        p.sendActionBar((Component)Component.text((String)("\u00a76\u042d\u043a\u0441\u043a\u0430\u043b\u0438\u0431\u0443\u0440 \u00a78| \u00a7c\u041f\u0435\u0440\u0435\u0437\u0430\u0440\u044f\u0434\u043a\u0430: " + cdLeft + "\u0441")));
                        continue;
                    }
                    p.sendActionBar((Component)Component.text((String)"\u00a76\u042d\u043a\u0441\u043a\u0430\u043b\u0438\u0431\u0443\u0440 \u00a78| \u00a7a\u0413\u043e\u0442\u043e\u0432 \u043a \u0438\u0441\u043f\u043e\u043b\u044c\u0437\u043e\u0432\u0430\u043d\u0438\u044e"));
                    continue;
                }
                if (info == null) continue;
                p.sendActionBar((Component)Component.text((String)("\u00a7a\u0429\u0418\u0422 \u0410\u041a\u0422\u0418\u0412\u0415\u041d \u00a78| \u00a7e\u0423\u0434\u0430\u0440\u044b: " + info.hitsLeft)));
            }
        }, 0L, 20L);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("excalibur.admin")) {
            sender.sendMessage("§cНедостаточно прав.");
            return true;
        }
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }
        if (args[0].equalsIgnoreCase("config")) {
            if (args.length == 2 && args[1].equalsIgnoreCase("reload")) {
                reloadCooldownConfig(sender);
                return true;
            }
            if (args.length >= 2 && args[1].equalsIgnoreCase("cooldown")) {
                if (args.length != 3) {
                    sender.sendMessage("§cИспользование: /excalibur config cooldown <секунды>");
                    return true;
                }
                final int seconds;
                try {
                    seconds = Integer.parseInt(args[2]);
                } catch (NumberFormatException exception) {
                    sender.sendMessage("§cУкажите целое число секунд.");
                    return true;
                }
                if (seconds < 0) {
                    sender.sendMessage("§cКулдаун не может быть отрицательным.");
                    return true;
                }
                getConfig().set("cooldown", seconds);
                saveConfig();
                refreshAllExcaliburLore();
                sender.sendMessage("§aКулдаун Экскалибура установлен: §e" + seconds + " сек.");
                return true;
            }
            sendHelp(sender);
            return true;
        }
        if (args[0].equalsIgnoreCase("reload")) {
            reloadCooldownConfig(sender);
            return true;
        }
        if (args[0].equalsIgnoreCase("give") && args.length >= 2) {
            Player target = Bukkit.getPlayer(args[1]);
            if (target != null) {
                target.getInventory().addItem(createExcalibur());
                sender.sendMessage("§aЭкскалибур выдан игроку " + target.getName());
            } else {
                sender.sendMessage("§cИгрок не найден.");
            }
            return true;
        }
        sendHelp(sender);
        return true;
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("§6Экскалибур: §e/excalibur give <игрок>");
        sender.sendMessage("§e/excalibur config cooldown <секунды>");
        sender.sendMessage("§e/excalibur reload §7— перечитать config.yml и обновить описание мечей");
    }

    private void reloadCooldownConfig(CommandSender sender) {
        reloadConfig();
        refreshAllExcaliburLore();
        sender.sendMessage("§aКонфиг перечитан. Кулдаун: §e" + getConfig().getInt("cooldown", 45) + " сек.");
    }

    private void refreshAllExcaliburLore() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            refreshInventory(player.getInventory());
            refreshInventory(player.getEnderChest());
        }
    }

    private void refreshInventory(Inventory inventory) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (isExcalibur(item)) {
                updateExcaliburMeta(item);
                inventory.setItem(slot, item);
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refreshInventory(event.getPlayer().getInventory());
        refreshInventory(event.getPlayer().getEnderChest());
    }

    private ItemStack createExcalibur() {
        ItemStack item = new ItemStack(Material.DIAMOND_SWORD);
        this.updateExcaliburMeta(item);
        return item;
    }

    private void updateExcaliburMeta(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        boolean isNetherite = item.getType() == Material.NETHERITE_SWORD;
        meta.setDisplayName("\u00a76\u00a7l\u042d\u043a\u0441\u043a\u0430\u043b\u0438\u0431\u0443\u0440");
        meta.setUnbreakable(true);
        meta.addItemFlags(new ItemFlag[]{ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE});
        meta.setItemModel(new NamespacedKey("astrum", "battle_royale/excalibur_sword"));
        int cd = this.getConfig().getInt("cooldown", 45);
        ArrayList<String> lore = new ArrayList<>();
        lore.add("");
        lore.add("\u00a77 \u0421\u043f\u043e\u0441\u043e\u0431\u043d\u043e\u0441\u0442\u044c \u00a76\u0441\u0432\u044f\u0449\u0435\u043d\u043d\u044b\u0439 \u0449\u0438\u0442");
        lore.add("\u00a77 \u041f\u043e\u0433\u043b\u043e\u0449\u0430\u0435\u0442 \u00a7e3 \u0443\u0434\u0430\u0440\u0430 \u00a77(\u0444\u0438\u0437. \u0443\u0440\u043e\u043d)");
        lore.add("\u00a77 \u0414\u043b\u0438\u0442\u0435\u043b\u044c\u043d\u043e\u0441\u0442\u044c \u00a7e30 \u0441\u0435\u043a");
        lore.add("\u00a77 \u041f\u0435\u0440\u0435\u0437\u0430\u0440\u044f\u0434\u043a\u0430 \u00a7e" + cd + " \u0441\u0435\u043a");
        lore.add("");
        int totalDamage = isNetherite ? 9 : 8;
        double attributeDamage = isNetherite ? 8.0 : 7.0;
        lore.add("\u00a77\u041a\u043e\u0433\u0434\u0430 \u0432 \u043e\u0441\u043d\u043e\u0432\u043d\u043e\u0439 \u0440\u0443\u043a\u0435:");
        lore.add(" \u00a72 " + totalDamage + " \u0423\u0440\u043e\u043d");
        lore.add(" \u00a72 1.6 \u0421\u043a\u043e\u0440\u043e\u0441\u0442\u044c \u0430\u0442\u0430\u043a\u0438");
        meta.setLore(lore);
        meta.removeAttributeModifier(Attribute.ATTACK_DAMAGE);
        meta.removeAttributeModifier(Attribute.ATTACK_SPEED);
        NamespacedKey dmgKey = new NamespacedKey((Plugin)this, "excalibur_damage");
        meta.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(dmgKey, attributeDamage, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        NamespacedKey spdKey = new NamespacedKey((Plugin)this, "excalibur_speed");
        meta.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(spdKey, -2.4, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        meta.getPersistentDataContainer().set(new NamespacedKey((Plugin)this, "is_excalibur"), PersistentDataType.BYTE, (Object)1);
        item.setItemMeta(meta);
    }

    private boolean isExcalibur(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(new NamespacedKey((Plugin)this, "is_excalibur"), PersistentDataType.BYTE);
    }

    private long getCooldownEnd(ItemStack item) {
        if (!this.isExcalibur(item)) {
            return 0L;
        }
        return (Long)item.getItemMeta().getPersistentDataContainer().getOrDefault(new NamespacedKey((Plugin)this, "cooldown_end"), PersistentDataType.LONG, (Object)0L);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        ItemStack item;
        if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) && this.isExcalibur(item = e.getItem())) {
            e.setCancelled(true);
            Player p = e.getPlayer();
            long now = System.currentTimeMillis();
            NamespacedKey cdKey = new NamespacedKey((Plugin)this, "cooldown_end");
            long cdEnd = (Long)item.getItemMeta().getPersistentDataContainer().getOrDefault(cdKey, PersistentDataType.LONG, (Object)0L);
            if (now < cdEnd) {
                return;
            }
            int maxCd = this.getConfig().getInt("cooldown", 45);
            ItemMeta meta = item.getItemMeta();
            meta.getPersistentDataContainer().set(cdKey, PersistentDataType.LONG, (Object)(now + (long)maxCd * 1000L));
            item.setItemMeta(meta);
            this.activeShields.put(p.getUniqueId(), new ShieldInfo(now + 30000L, 3));
            p.playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 0.8f, 1.2f);
            p.spawnParticle(Particle.TOTEM_OF_UNDYING, p.getLocation().add(0.0, 1.0, 0.0), 50, 0.3, 0.5, 0.3, 0.1);
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onDamage(EntityDamageEvent e) {
        boolean isPhysical;
        Entity entity = e.getEntity();
        if (!(entity instanceof Player)) {
            return;
        }
        Player p = (Player)entity;
        ShieldInfo info = this.activeShields.get(p.getUniqueId());
        if (info == null) {
            return;
        }
        if (System.currentTimeMillis() > info.endTime) {
            this.activeShields.remove(p.getUniqueId());
            return;
        }
        EntityDamageEvent.DamageCause cause = e.getCause();
        boolean bl = isPhysical = cause == EntityDamageEvent.DamageCause.ENTITY_ATTACK || cause == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK || cause == EntityDamageEvent.DamageCause.PROJECTILE || cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION || cause == EntityDamageEvent.DamageCause.LIGHTNING;
        if (!isPhysical || e.getDamage() <= 0.05) {
            return;
        }
        e.setCancelled(true);
        --info.hitsLeft;
        p.playSound(p.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 1.0f);
        p.spawnParticle(Particle.WITCH, p.getLocation().add(0.0, 1.0, 0.0), 20, 0.2, 0.2, 0.2, 0.05);
        if (info.hitsLeft <= 0) {
            this.activeShields.remove(p.getUniqueId());
            p.sendTitle("", "\u00a7c\u00a7l\u0412\u0410\u0428 \u0429\u0418\u0422 \u0420\u0410\u0417\u0420\u0423\u0428\u0415\u041d!", 5, 40, 10);
            p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.4f, 1.8f);
            p.playSound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 1.0f, 0.6f);
        }
    }

    @EventHandler
    public void onSmith(PrepareSmithingEvent e) {
        ItemStack base = e.getInventory().getInputEquipment();
        if (this.isExcalibur(base) && e.getResult() != null && e.getResult().getType() == Material.NETHERITE_SWORD) {
            ItemStack res = base.clone();
            res.setType(Material.NETHERITE_SWORD);
            this.updateExcaliburMeta(res);
            e.setResult(res);
        }
    }

    private static class ShieldInfo {
        long endTime;
        int hitsLeft;

        public ShieldInfo(long endTime, int hitsLeft) {
            this.endTime = endTime;
            this.hitsLeft = hitsLeft;
        }
    }
}

