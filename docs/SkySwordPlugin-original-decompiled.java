/*
 * Decompiled with CFR.
 */
package ru.astrum.skysword;

import io.papermc.paper.event.player.PlayerFailMoveEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;

public class SkySwordPlugin
extends JavaPlugin
implements Listener,
CommandExecutor {
    private static final long LIFETIME_TICKS = 100L;
    private static final double MIN_SPEED = 0.02;
    private static final int MAX_PLATFORMS = 1024;
    private NamespacedKey isSwordKey;
    private NamespacedKey usesKey;
    private NamespacedKey activeKey;
    private NamespacedKey cdEndKey;
    private final Map<Pos, Platform> owners = new HashMap();
    private final List<Platform> platforms = new ArrayList();
    private final Map<UUID, double[]> motion = new HashMap();

    public void onEnable() {
        this.saveDefaultConfig();
        this.isSwordKey = new NamespacedKey((Plugin)this, "is_sky_sword");
        this.usesKey = new NamespacedKey((Plugin)this, "sky_uses");
        this.activeKey = new NamespacedKey((Plugin)this, "sky_active");
        this.cdEndKey = new NamespacedKey((Plugin)this, "sky_cooldown_end");
        this.getServer().getPluginManager().registerEvents((Listener)this, (Plugin)this);
        this.getCommand("n_s").setExecutor((CommandExecutor)this);
        Bukkit.getScheduler().runTaskTimer((Plugin)this, () -> {
            long l = System.currentTimeMillis();
            for (Player player : Bukkit.getOnlinePlayers()) {
                this.handlePlayerTick(player, l);
            }
        }, 0L, 1L);
    }

    public void onDisable() {
        for (Platform platform : new ArrayList(this.platforms)) {
            this.removePlatform(platform);
        }
        this.platforms.clear();
        this.owners.clear();
        this.motion.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent playerQuitEvent) {
        this.motion.remove((Object)playerQuitEvent.getPlayer().getUniqueId());
    }

    public boolean onCommand(CommandSender commandSender, Command command, String string, String[] stringArray) {
        if (stringArray.length == 0) {
            return false;
        }
        if (stringArray[0].equalsIgnoreCase("give") && stringArray.length == 2) {
            Player player = Bukkit.getPlayer((String)stringArray[1]);
            if (player != null) {
                player.getInventory().addItem(new ItemStack[]{this.createSword(Material.DIAMOND_SWORD)});
                commandSender.sendMessage("\u00a7a\u041d\u0435\u0431\u0435\u0441\u043d\u044b\u0439 \u041c\u0435\u0447 \u0432\u044b\u0434\u0430\u043d \u0438\u0433\u0440\u043e\u043a\u0443 " + player.getName());
            } else {
                commandSender.sendMessage("\u00a7c\u0418\u0433\u0440\u043e\u043a \u043d\u0435 \u043d\u0430\u0439\u0434\u0435\u043d.");
            }
            return true;
        }
        if (stringArray[0].equalsIgnoreCase("config") && stringArray.length == 3 && stringArray[1].equalsIgnoreCase("cooldown")) {
            try {
                int n = Integer.parseInt((String)stringArray[2]);
                this.getConfig().set("cooldown", (Object)n);
                this.saveConfig();
                commandSender.sendMessage("\u00a7a\u041f\u0435\u0440\u0435\u0437\u0430\u0440\u044f\u0434\u043a\u0430 \u041d\u0435\u0431\u0435\u0441\u043d\u043e\u0433\u043e \u043c\u0435\u0447\u0430 \u0438\u0437\u043c\u0435\u043d\u0435\u043d\u0430 \u043d\u0430 " + n + " \u0441\u0435\u043a.");
            }
            catch (NumberFormatException numberFormatException) {
                commandSender.sendMessage("\u00a7c\u041e\u0448\u0438\u0431\u043a\u0430: \u0432\u0432\u0435\u0434\u0438\u0442\u0435 \u0447\u0438\u0441\u043b\u043e.");
            }
            return true;
        }
        return false;
    }

    private ItemStack createSword(Material material) {
        ItemStack itemStack = new ItemStack(material);
        this.updateSwordMeta(itemStack);
        ItemMeta itemMeta = itemStack.getItemMeta();
        itemMeta.getPersistentDataContainer().set(this.usesKey, PersistentDataType.INTEGER, (Object)20);
        itemMeta.getPersistentDataContainer().set(this.activeKey, PersistentDataType.BYTE, (Object)0);
        itemStack.setItemMeta(itemMeta);
        return itemStack;
    }

    private void updateSwordMeta(ItemStack itemStack) {
        ItemMeta itemMeta = itemStack.getItemMeta();
        if (itemMeta == null) {
            return;
        }
        itemMeta.setDisplayName("\u00a7b\u00a7l\u041d\u0435\u0431\u0435\u0441\u043d\u044b\u0439 \u041c\u0435\u0447");
        itemMeta.setUnbreakable(true);
        itemMeta.addItemFlags(new ItemFlag[]{ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE});
        int n = this.getConfig().getInt("cooldown", 50);
        ArrayList arrayList = new ArrayList();
        arrayList.add((Object)"");
        arrayList.add((Object)"\u00a77 \u0421\u043f\u043e\u0441\u043e\u0431\u043d\u043e\u0441\u0442\u044c \u00a7b\u043e\u0431\u043b\u0430\u0447\u043d\u0430\u044f \u043f\u043e\u0445\u043e\u0434\u043a\u0430");
        arrayList.add((Object)"\u00a77 \u0421\u043e\u0437\u0434\u0430\u0451\u0442 \u043f\u043e\u0434 \u043d\u043e\u0433\u0430\u043c\u0438 \u0440\u044b\u0445\u043b\u044b\u0439 \u0441\u043d\u0435\u0433 \u0434\u043b\u044f");
        arrayList.add((Object)"\u00a77 \u0445\u043e\u0434\u044c\u0431\u044b \u043f\u043e \u0432\u043e\u0437\u0434\u0443\u0445\u0443");
        arrayList.add((Object)"");
        arrayList.add((Object)"\u00a77 \u041b\u0438\u043c\u0438\u0442 \u043a\u0443\u0431\u0438\u043a\u043e\u0432 \u00a7e20 \u0448\u0442");
        arrayList.add((Object)("\u00a77 \u041f\u0435\u0440\u0435\u0437\u0430\u0440\u044f\u0434\u043a\u0430 \u00a7e" + n + " \u0441\u0435\u043a"));
        arrayList.add((Object)"");
        arrayList.add((Object)"\u00a77 \u041f\u0430\u0441\u0441\u0438\u0432\u043d\u0430\u044f \u0441\u043f\u043e\u0441\u043e\u0431\u043d\u043e\u0441\u0442\u044c \u00a7b\u043f\u043e\u043b\u043d\u043e\u0441\u0442\u044c\u044e");
        arrayList.add((Object)"\u00a77 \u0437\u0430\u0449\u0438\u0449\u0430\u0435\u0442 \u043e\u0442 \u0443\u0440\u043e\u043d\u0430 \u043f\u0440\u0438 \u043f\u0430\u0434\u0435\u043d\u0438\u0438,");
        arrayList.add((Object)"\u00a77 \u0435\u0441\u043b\u0438 \u043c\u0435\u0447 \u0432 \u043e\u0441\u043d\u043e\u0432\u043d\u043e\u0439 \u0438\u043b\u0438 \u0432\u0442\u043e\u0440\u043e\u0439 \u0440\u0443\u043a\u0435");
        arrayList.add((Object)"");
        arrayList.add((Object)"\u00a77\u041a\u043e\u0433\u0434\u0430 \u044d\u043a\u0438\u043f\u0438\u0440\u043e\u0432\u0430\u043d\u043e:");
        arrayList.add((Object)"\u00a79 \u0421\u043a\u043e\u0440\u043e\u0441\u0442\u044c: +15%");
        arrayList.add((Object)"");
        arrayList.add((Object)"\u00a77\u041a\u043e\u0433\u0434\u0430 \u0432 \u0432\u0435\u0434\u0443\u0449\u0435\u0439 \u0440\u0443\u043a\u0435:");
        arrayList.add((Object)"\u00a7a \u0421\u043a\u043e\u0440\u043e\u0441\u0442\u044c \u0430\u0442\u0430\u043a\u0438: 1.6");
        arrayList.add((Object)"\u00a7a \u0423\u0440\u043e\u043d \u043f\u0440\u0438 \u0430\u0442\u0430\u043a\u0435: 7.5");
        itemMeta.setLore((List)arrayList);
        try {
            itemMeta.setItemModel(NamespacedKey.fromString((String)"astrum:battle_royale/cloud_sword"));
        }
        catch (Exception exception) {}
        itemMeta.removeAttributeModifier(Attribute.MOVEMENT_SPEED);
        itemMeta.removeAttributeModifier(Attribute.ATTACK_DAMAGE);
        itemMeta.removeAttributeModifier(Attribute.ATTACK_SPEED);
        itemMeta.addAttributeModifier(Attribute.MOVEMENT_SPEED, new AttributeModifier(new NamespacedKey((Plugin)this, "ns_speed"), 0.15, AttributeModifier.Operation.ADD_SCALAR, EquipmentSlotGroup.HAND));
        itemMeta.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(new NamespacedKey((Plugin)this, "ns_damage"), 6.5, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        itemMeta.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(new NamespacedKey((Plugin)this, "ns_attack_speed"), -2.4, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        itemMeta.getPersistentDataContainer().set(this.isSwordKey, PersistentDataType.BYTE, (Object)1);
        itemStack.setItemMeta(itemMeta);
    }

    private boolean isSkySword(ItemStack itemStack) {
        if (itemStack == null || !itemStack.hasItemMeta()) {
            return false;
        }
        return itemStack.getItemMeta().getPersistentDataContainer().has(this.isSwordKey, PersistentDataType.BYTE);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent playerInteractEvent) {
        ItemStack itemStack = playerInteractEvent.getItem();
        if (playerInteractEvent.getAction() != Action.RIGHT_CLICK_AIR && playerInteractEvent.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (!this.isSkySword(itemStack)) {
            return;
        }
        if (playerInteractEvent.getHand() == EquipmentSlot.OFF_HAND && this.isSkySword(playerInteractEvent.getPlayer().getInventory().getItemInMainHand())) {
            return;
        }
        playerInteractEvent.setCancelled(true);
        ItemMeta itemMeta = itemStack.getItemMeta();
        long l = (Long)itemMeta.getPersistentDataContainer().getOrDefault(this.cdEndKey, PersistentDataType.LONG, (Object)0L);
        if (System.currentTimeMillis() < l) {
            playerInteractEvent.getPlayer().sendMessage("\u00a7c\u041c\u0435\u0447 \u043f\u0435\u0440\u0435\u0437\u0430\u0440\u044f\u0436\u0430\u0435\u0442\u0441\u044f!");
            return;
        }
        byte by = (Byte)itemMeta.getPersistentDataContainer().getOrDefault(this.activeKey, PersistentDataType.BYTE, (Object)0);
        int n = (Integer)itemMeta.getPersistentDataContainer().getOrDefault(this.usesKey, PersistentDataType.INTEGER, (Object)20);
        if (n <= 0) {
            return;
        }
        if (by == 0) {
            itemMeta.getPersistentDataContainer().set(this.activeKey, PersistentDataType.BYTE, (Object)1);
            playerInteractEvent.getPlayer().playSound(playerInteractEvent.getPlayer().getLocation(), Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, 1.0f, 1.5f);
            playerInteractEvent.getPlayer().sendActionBar((Component)Component.text((String)"\u00a7b\u041e\u0431\u043b\u0430\u0447\u043d\u0430\u044f \u043f\u043e\u0445\u043e\u0434\u043a\u0430 \u00a7a\u0432\u043a\u043b\u044e\u0447\u0435\u043d\u0430"));
        } else {
            itemMeta.getPersistentDataContainer().set(this.activeKey, PersistentDataType.BYTE, (Object)0);
            playerInteractEvent.getPlayer().playSound(playerInteractEvent.getPlayer().getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1.0f, 1.0f);
            playerInteractEvent.getPlayer().sendActionBar((Component)Component.text((String)"\u00a7b\u041e\u0431\u043b\u0430\u0447\u043d\u0430\u044f \u043f\u043e\u0445\u043e\u0434\u043a\u0430 \u00a7c\u0432\u044b\u043a\u043b\u044e\u0447\u0435\u043d\u0430"));
        }
        itemStack.setItemMeta(itemMeta);
    }

    @EventHandler
    public void onFallDamage(EntityDamageEvent entityDamageEvent) {
        if (entityDamageEvent.getCause() != EntityDamageEvent.DamageCause.FALL) {
            return;
        }
        if (!(entityDamageEvent.getEntity() instanceof Player)) {
            return;
        }
        Player player = (Player)entityDamageEvent.getEntity();
        if (this.isSkySword(player.getInventory().getItemInMainHand()) || this.isSkySword(player.getInventory().getItemInOffHand())) {
            entityDamageEvent.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.HIGH, ignoreCancelled=false)
    public void onFailMove(PlayerFailMoveEvent playerFailMoveEvent) {
        if (playerFailMoveEvent.isAllowed()) {
            return;
        }
        if (playerFailMoveEvent.getFailReason() != PlayerFailMoveEvent.FailReason.CLIPPED_INTO_BLOCK && playerFailMoveEvent.getFailReason() != PlayerFailMoveEvent.FailReason.MOVED_WRONGLY) {
            return;
        }
        Player player = playerFailMoveEvent.getPlayer();
        if (!this.holdsSkySword(player)) {
            return;
        }
        if (this.onlyPlatformSnow(player, playerFailMoveEvent.getTo())) {
            playerFailMoveEvent.setAllowed(true);
            playerFailMoveEvent.setLogWarning(false);
        }
    }

    private boolean holdsSkySword(Player player) {
        return this.isSkySword(player.getInventory().getItemInMainHand()) || this.isSkySword(player.getInventory().getItemInOffHand());
    }

    private boolean onlyPlatformSnow(Player player, Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        BoundingBox boundingBox = new BoundingBox(location.getX() - 0.3, location.getY() + 0.01, location.getZ() - 0.3, location.getX() + 0.3, location.getY() + 1.79, location.getZ() + 0.3);
        int n = (int)Math.floor((double)boundingBox.getMinX());
        int n2 = (int)Math.floor((double)boundingBox.getMaxX());
        int n3 = (int)Math.floor((double)boundingBox.getMinY());
        int n4 = (int)Math.floor((double)boundingBox.getMaxY());
        int n5 = (int)Math.floor((double)boundingBox.getMinZ());
        int n6 = (int)Math.floor((double)boundingBox.getMaxZ());
        int n7 = n;
        while (n7 <= n2) {
            int n8 = n3;
            while (n8 <= n4) {
                int n9 = n5;
                while (n9 <= n6) {
                    Block block = location.getWorld().getBlockAt(n7, n8, n9);
                    Material material = block.getType();
                    if (!(material.isAir() || material == Material.SNOW_BLOCK && this.owners.containsKey((Object)new Pos(n7, n8, n9)))) {
                        return false;
                    }
                    ++n9;
                }
                ++n8;
            }
            ++n7;
        }
        return true;
    }

    @EventHandler
    public void onSmithing(PrepareSmithingEvent prepareSmithingEvent) {
        ItemStack itemStack = prepareSmithingEvent.getInventory().getInputEquipment();
        if (this.isSkySword(itemStack) && prepareSmithingEvent.getResult() != null && prepareSmithingEvent.getResult().getType() == Material.NETHERITE_SWORD) {
            ItemStack itemStack2 = itemStack.clone();
            itemStack2.setType(Material.NETHERITE_SWORD);
            this.updateSwordMeta(itemStack2);
            prepareSmithingEvent.setResult(itemStack2);
        }
    }

    private void handlePlayerTick(Player player, long l) {
        int n;
        boolean bl;
        double d;
        double d2;
        int n2;
        ItemStack itemStack = player.getInventory().getItemInMainHand();
        ItemStack itemStack2 = player.getInventory().getItemInOffHand();
        boolean bl2 = this.isSkySword(itemStack);
        boolean bl3 = this.isSkySword(itemStack2);
        UUID uUID = player.getUniqueId();
        if (!bl2 && !bl3) {
            this.motion.remove((Object)uUID);
            return;
        }
        ItemStack itemStack3 = bl2 ? itemStack : itemStack2;
        ItemMeta itemMeta = itemStack3.getItemMeta();
        long l2 = (Long)itemMeta.getPersistentDataContainer().getOrDefault(this.cdEndKey, PersistentDataType.LONG, (Object)0L);
        byte by = (Byte)itemMeta.getPersistentDataContainer().getOrDefault(this.activeKey, PersistentDataType.BYTE, (Object)0);
        int n3 = (Integer)itemMeta.getPersistentDataContainer().getOrDefault(this.usesKey, PersistentDataType.INTEGER, (Object)20);
        if (l < l2) {
            long l3 = (l2 - l + 999L) / 1000L;
            player.sendActionBar((Component)Component.text((String)("\u00a7b\u041d\u0435\u0431\u0435\u0441\u043d\u044b\u0439 \u041c\u0435\u0447 \u00a78| \u00a7c\u041a\u0414: " + l3 + " \u0441\u0435\u043a")));
        } else {
            String string = by == 1 ? "\u00a7a\u0412\u041a\u041b" : "\u00a7c\u0412\u042b\u041a\u041b";
            n2 = 20;
            String string2 = "\u00a7b" + "\u25a0".repeat(Math.max((int)0, (int)n3)) + "\u00a77" + "\u25a0".repeat(Math.max((int)0, (int)(n2 - n3)));
            player.sendActionBar((Component)Component.text((String)("\u00a7b\u041d\u0435\u0431\u0435\u0441\u043d\u044b\u0439 \u041c\u0435\u0447 \u00a78| " + string + " \u00a78| " + string2)));
        }
        if (by != 1 || l < l2 || n3 <= 0) {
            return;
        }
        Location location = player.getLocation();
        n2 = (int)Math.floor((double)location.getX());
        int n4 = (int)Math.floor((double)location.getZ());
        int n5 = (int)Math.floor((double)location.getY());
        int n6 = n5 - 1;
        boolean bl4 = false;
        double[] dArray = (double[])this.motion.get((Object)uUID);
        double d3 = 0.0;
        double d4 = 0.0;
        if (dArray != null) {
            d2 = location.getX() - dArray[0];
            d = location.getZ() - dArray[1];
            d3 = dArray[2] * 0.6 + d2 * 0.4;
            d4 = dArray[3] * 0.6 + d * 0.4;
        }
        if ((d2 = Math.sqrt((double)(d3 * d3 + d4 * d4))) > 1.5) {
            d3 = 0.0;
            d4 = 0.0;
            d2 = 0.0;
        }
        if (d2 < 0.02) {
            d3 = 0.0;
            d4 = 0.0;
            d2 = 0.0;
        }
        this.motion.put((Object)uUID, (Object)new double[]{location.getX(), location.getZ(), d3, d4});
        d = player.getVelocity().getY();
        boolean bl5 = d2 > 0.0;
        double d5 = 1.5 + (double)this.leadTicks(player) * 0.5;
        int n7 = (int)Math.floor((double)(location.getX() + d3 * d5));
        int n8 = (int)Math.floor((double)(location.getZ() + d4 * d5));
        boolean bl6 = Math.abs((int)((int)Math.floor((double)(location.getY() + d * d5)) - n5)) <= 1;
        boolean bl7 = bl = bl5 && d <= 0.2 && bl6;
        if (!this.isColumnFilled(player, n2, n6, n4) && this.tryPlace(player, n2, n6, n4)) {
            bl4 = true;
        }
        if (bl && (n7 != n2 || n8 != n4) && !this.isColumnFilled(player, n7, n6, n8) && !this.hasSupportWithin(player, n7, n8, n6 + 1, 3) && this.tryPlace(player, n7, n6, n8)) {
            bl4 = true;
        }
        if (!player.isOnGround() && d < -0.15 && (n = (int)Math.floor((double)(location.getY() + d * 3.0 - 1.0E-4))) < n6 && !this.isColumnFilled(player, n2, n, n4) && !this.hasSupportWithin(player, n2, n4, n + 1, 2) && this.tryPlace(player, n2, n, n4)) {
            bl4 = true;
        }
        if (bl4) {
            this.spendUse(player, itemStack3, itemMeta, l);
        }
    }

    private int leadTicks(Player player) {
        int n = Math.max((int)0, (int)player.getPing());
        int n2 = (int)Math.round((double)((double)n / 100.0 * 2.0));
        if (n2 < 1) {
            n2 = 1;
        }
        if (n2 > 8) {
            n2 = 8;
        }
        return n2;
    }

    private boolean hasSupportWithin(Player player, int n, int n2, int n3, int n4) {
        World world = player.getWorld();
        int n5 = 0;
        while (n5 <= n4) {
            int n6 = n3 - 1 - n5;
            Block block = world.getBlockAt(n, n6, n2);
            if (!block.getType().isAir() || this.owners.containsKey((Object)new Pos(n, n6, n2))) {
                return true;
            }
            ++n5;
        }
        return false;
    }

    private boolean isColumnFilled(Player player, int n, int n2, int n3) {
        if (this.owners.containsKey((Object)new Pos(n, n2, n3))) {
            return true;
        }
        return !player.getWorld().getBlockAt(n, n2, n3).getType().isAir();
    }

    private boolean tryPlace(Player player, int n, int n2, int n3) {
        if (this.owners.containsKey((Object)new Pos(n, n2, n3))) {
            return false;
        }
        double d = player.getLocation().getY();
        if (n == player.getLocation().getBlockX() && n3 == player.getLocation().getBlockZ() && (double)n2 >= Math.floor((double)d) && (double)n2 <= Math.floor((double)(d + 1.7))) {
            return false;
        }
        if (!player.getWorld().getBlockAt(n, n2, n3).getType().isAir()) {
            return false;
        }
        Platform platform = this.placePlatform(player.getWorld(), n, n2, n3);
        return platform != null && !platform.blocks.isEmpty();
    }

    private boolean spendUse(Player player, ItemStack itemStack, ItemMeta itemMeta, long l) {
        int n = (Integer)itemMeta.getPersistentDataContainer().getOrDefault(this.usesKey, PersistentDataType.INTEGER, (Object)20);
        if (n <= 0) {
            return false;
        }
        itemMeta.getPersistentDataContainer().set(this.usesKey, PersistentDataType.INTEGER, (Object)(--n));
        player.playSound(player.getLocation(), Sound.BLOCK_SNOW_PLACE, 0.5f, 1.5f);
        if (n <= 0) {
            itemMeta.getPersistentDataContainer().set(this.activeKey, PersistentDataType.BYTE, (Object)0);
            int n2 = this.getConfig().getInt("cooldown", 50);
            itemMeta.getPersistentDataContainer().set(this.cdEndKey, PersistentDataType.LONG, (Object)(l + (long)n2 * 1000L));
            itemMeta.getPersistentDataContainer().set(this.usesKey, PersistentDataType.INTEGER, (Object)20);
            player.sendTitle("", "\u00a7c\u041e\u0431\u043b\u0430\u0447\u043d\u0430\u044f \u043f\u043e\u0445\u043e\u0434\u043a\u0430 \u0440\u0430\u0437\u0440\u044f\u0436\u0435\u043d\u0430!", 5, 30, 5);
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.0f, 1.5f);
        }
        itemStack.setItemMeta(itemMeta);
        return true;
    }

    private Platform placePlatform(World world, int n, int n2, int n3) {
        Platform platform = new Platform(world, n, n2, n3);
        int n4 = -1;
        while (n4 <= 1) {
            int n5 = -1;
            while (n5 <= 1) {
                Block block;
                int n6 = n + n4;
                int n7 = n3 + n5;
                Pos pos = new Pos(n6, n2, n7);
                Platform platform2 = (Platform)this.owners.get((Object)pos);
                if ((platform2 == null || platform2.removed) && (block = world.getBlockAt(n6, n2, n7)).getType().isAir()) {
                    BlockState blockState = block.getState();
                    platform.blocks.put((Object)pos, (Object)blockState);
                    this.owners.put((Object)pos, (Object)platform);
                    block.setType(Material.SNOW_BLOCK);
                }
                ++n5;
            }
            ++n4;
        }
        if (platform.blocks.isEmpty()) {
            return null;
        }
        this.platforms.add((Object)platform);
        if (this.platforms.size() > 1024) {
            this.removePlatform((Platform)this.platforms.get(0));
        }
        Bukkit.getScheduler().runTaskLater((Plugin)this, () -> this.removePlatform(platform), 100L);
        return platform;
    }

    private void removePlatform(Platform platform) {
        if (platform == null || platform.removed) {
            return;
        }
        platform.removed = true;
        for (Map.Entry entry : platform.blocks.entrySet()) {
            Pos pos = (Pos)entry.getKey();
            if (this.owners.get((Object)pos) != platform) continue;
            Block block = platform.world.getBlockAt(pos.x, pos.y, pos.z);
            if (block.getType() == Material.SNOW_BLOCK) {
                ((BlockState)entry.getValue()).update(true, false);
            }
            this.owners.remove((Object)pos);
            platform.world.spawnParticle(Particle.SNOWFLAKE, (double)pos.x + 0.5, (double)pos.y + 0.5, (double)pos.z + 0.5, 2, 0.2, 0.2, 0.2, 0.01);
        }
        this.platforms.remove((Object)platform);
    }

    private static final class Platform {
        final World world;
        final int cy;
        final Map<Pos, BlockState> blocks = new LinkedHashMap();
        boolean removed;

        Platform(World world, int n, int n2, int n3) {
            this.world = world;
            this.cy = n2;
        }
    }

    private static final class Pos {
        final int x;
        final int y;
        final int z;

        Pos(int n, int n2, int n3) {
            this.x = n;
            this.y = n2;
            this.z = n3;
        }

        public boolean equals(Object object) {
            if (!(object instanceof Pos)) {
                return false;
            }
            Pos pos = (Pos)object;
            return pos.x == this.x && pos.y == this.y && pos.z == this.z;
        }

        public int hashCode() {
            return (this.x * 31 + this.y) * 31 + this.z;
        }
    }
}
