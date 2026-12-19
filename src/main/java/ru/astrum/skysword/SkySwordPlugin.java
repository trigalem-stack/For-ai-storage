/*
 * Decompiled with CFR.
 */
package ru.astrum.skysword;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import io.papermc.paper.event.player.PlayerFailMoveEvent;
import org.bukkit.Bukkit;
import org.bukkit.Input;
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
    private static final int MAX_PLATFORMS = 1024;
    private NamespacedKey isSwordKey;
    private NamespacedKey usesKey;
    private NamespacedKey activeKey;
    private NamespacedKey cdEndKey;
    private final Map<Pos, Platform> owners = new HashMap();
    private final List<Platform> platforms = new ArrayList();
    private final Map<UUID, MotionState> motion = new HashMap<>();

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
        for (Platform platform : new ArrayList<>(this.platforms)) {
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
        itemMeta.getPersistentDataContainer().set(this.usesKey, PersistentDataType.INTEGER, 20);
        itemMeta.getPersistentDataContainer().set(this.activeKey, PersistentDataType.BYTE, (byte) 0);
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
        itemMeta.getPersistentDataContainer().set(this.isSwordKey, PersistentDataType.BYTE, (byte) 1);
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
        long l = (Long)itemMeta.getPersistentDataContainer().getOrDefault(this.cdEndKey, PersistentDataType.LONG, 0L);
        if (System.currentTimeMillis() < l) {
            playerInteractEvent.getPlayer().sendMessage("\u00a7c\u041c\u0435\u0447 \u043f\u0435\u0440\u0435\u0437\u0430\u0440\u044f\u0436\u0430\u0435\u0442\u0441\u044f!");
            return;
        }
        byte by = (Byte)itemMeta.getPersistentDataContainer().getOrDefault(this.activeKey, PersistentDataType.BYTE, (byte) 0);
        int n = (Integer)itemMeta.getPersistentDataContainer().getOrDefault(this.usesKey, PersistentDataType.INTEGER, 20);
        if (n <= 0) {
            return;
        }
        if (by == 0) {
            itemMeta.getPersistentDataContainer().set(this.activeKey, PersistentDataType.BYTE, (byte) 1);
            playerInteractEvent.getPlayer().playSound(playerInteractEvent.getPlayer().getLocation(), Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, 1.0f, 1.5f);
            playerInteractEvent.getPlayer().sendActionBar((Component)Component.text((String)"\u00a7b\u041e\u0431\u043b\u0430\u0447\u043d\u0430\u044f \u043f\u043e\u0445\u043e\u0434\u043a\u0430 \u00a7a\u0432\u043a\u043b\u044e\u0447\u0435\u043d\u0430"));
        } else {
            itemMeta.getPersistentDataContainer().set(this.activeKey, PersistentDataType.BYTE, (byte) 0);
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

    @EventHandler
    public void onFailMove(PlayerFailMoveEvent event) {
        if (event.isAllowed() || event.getFailReason() != PlayerFailMoveEvent.FailReason.MOVED_WRONGLY) {
            return;
        }
        Player player = event.getPlayer();
        if (!this.holdsSkySword(player)) {
            return;
        }

        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getWorld() == null || from.getWorld() != player.getWorld() || to.getWorld() != player.getWorld()) {
            return;
        }
        double horizontalDistance = Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ());
        double verticalDistance = to.getY() - from.getY();
        BoundingBox destinationBox = this.playerBoxAt(player, to);
        boolean destinationIsClear = this.isPlayerVolumeClear(player.getWorld(), destinationBox);
        boolean supportedByPlatform = this.hasOwnedPlatformUnder(player.getWorld(), destinationBox, to.getY());

        if (MovementPrediction.canAcceptMoveCorrection(
            true, destinationIsClear, supportedByPlatform, horizontalDistance, verticalDistance, player.getPing()
        )) {
            // Prevent a safe landing on our platform from being rubber-banded,
            // but never allow clipping through a snow block or unsupported space.
            event.setAllowed(true);
            event.setLogWarning(false);
        }
    }

    private boolean holdsSkySword(Player player) {
        return this.isSkySword(player.getInventory().getItemInMainHand())
            || this.isSkySword(player.getInventory().getItemInOffHand());
    }

    private BoundingBox playerBoxAt(Player player, Location destination) {
        Location current = player.getLocation();
        BoundingBox currentBox = player.getBoundingBox();
        double dx = destination.getX() - current.getX();
        double dy = destination.getY() - current.getY();
        double dz = destination.getZ() - current.getZ();
        return new BoundingBox(
            currentBox.getMinX() + dx, currentBox.getMinY() + dy, currentBox.getMinZ() + dz,
            currentBox.getMaxX() + dx, currentBox.getMaxY() + dy, currentBox.getMaxZ() + dz
        );
    }

    private boolean isPlayerVolumeClear(World world, BoundingBox box) {
        int minX = (int) Math.floor(box.getMinX());
        int maxX = (int) Math.floor(box.getMaxX() - 1.0E-7);
        int minY = (int) Math.floor(box.getMinY());
        int maxY = (int) Math.floor(box.getMaxY() - 1.0E-7);
        int minZ = (int) Math.floor(box.getMinZ());
        int maxZ = (int) Math.floor(box.getMaxZ() - 1.0E-7);
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                        return false;
                    }
                    BoundingBox collision = world.getBlockAt(x, y, z).getBoundingBox();
                    if (collision.overlaps(box)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private boolean hasOwnedPlatformUnder(World world, BoundingBox playerBox, double feetY) {
        int supportY = (int) Math.floor(feetY - 1.0E-4);
        int minX = (int) Math.floor(playerBox.getMinX());
        int maxX = (int) Math.floor(playerBox.getMaxX() - 1.0E-7);
        int minZ = (int) Math.floor(playerBox.getMinZ());
        int maxZ = (int) Math.floor(playerBox.getMaxZ() - 1.0E-7);
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                Pos pos = new Pos(x, supportY, z);
                if (this.owners.containsKey(pos)
                    && world.getBlockAt(x, supportY, z).getType() == Material.SNOW_BLOCK) {
                    return true;
                }
            }
        }
        return false;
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

    private void handlePlayerTick(Player player, long now) {
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        ItemStack offHand = player.getInventory().getItemInOffHand();
        boolean mainIsSword = this.isSkySword(mainHand);
        boolean offIsSword = this.isSkySword(offHand);
        UUID playerId = player.getUniqueId();
        if (!mainIsSword && !offIsSword) {
            this.motion.remove(playerId);
            return;
        }

        ItemStack sword = mainIsSword ? mainHand : offHand;
        ItemMeta meta = sword.getItemMeta();
        long cooldownEnd = meta.getPersistentDataContainer().getOrDefault(this.cdEndKey, PersistentDataType.LONG, 0L);
        byte active = meta.getPersistentDataContainer().getOrDefault(this.activeKey, PersistentDataType.BYTE, (byte) 0);
        int uses = meta.getPersistentDataContainer().getOrDefault(this.usesKey, PersistentDataType.INTEGER, 20);
        if (now < cooldownEnd) {
            long seconds = (cooldownEnd - now + 999L) / 1000L;
            player.sendActionBar(Component.text("§bНебесный Меч §8| §cКД: " + seconds + " сек"));
        } else {
            String activeText = active == 1 ? "§aВКЛ" : "§cВЫКЛ";
            String bar = "§b" + "■".repeat(Math.max(0, uses)) + "§7" + "■".repeat(Math.max(0, 20 - uses));
            player.sendActionBar(Component.text("§bНебесный Меч §8| " + activeText + " §8| " + bar));
        }
        if (active != 1 || now < cooldownEnd || uses <= 0) {
            return;
        }

        Location location = player.getLocation();
        double x = location.getX();
        double y = location.getY();
        double z = location.getZ();
        double velocityY = player.getVelocity().getY();
        boolean onGround = player.isOnGround();
        Input input = player.getCurrentInput();
        MotionState state = this.motion.computeIfAbsent(playerId, ignored -> new MotionState());

        if (onGround || !state.hasSupport) {
            state.supportY = location.getBlockY() - 1;
            state.hasSupport = true;
        }

        double observedX = state.initialized ? x - state.lastX : player.getVelocity().getX();
        double observedZ = state.initialized ? z - state.lastZ : player.getVelocity().getZ();
        int ping = Math.max(0, player.getPing());
        MovementPrediction.Forecast forecast = MovementPrediction.predict(
            location.getYaw(), observedX, observedZ,
            player.getVelocity().getX(), player.getVelocity().getZ(),
            input != null && input.isForward(),
            input != null && input.isBackward(),
            input != null && input.isLeft(),
            input != null && input.isRight(),
            (input != null && input.isSprint()) || player.isSprinting(),
            input != null && input.isSneak(),
            ping
        );
        if (forecast.hasDirectionalInput()) {
            // Latest client input and yaw should take effect promptly after a turn.
            state.velocityX = forecast.velocityX();
            state.velocityZ = forecast.velocityZ();
        } else {
            // Preserve momentum/knockback when no directional key is held.
            state.velocityX = state.velocityX * 0.55 + forecast.velocityX() * 0.45;
            state.velocityZ = state.velocityZ * 0.55 + forecast.velocityZ() * 0.45;
        }
        state.lastX = x;
        state.lastZ = z;
        state.initialized = true;

        int predictionTicks = forecast.leadTicks();
        if (input != null && input.isJump() && onGround) {
            // Predict the landing point of a fresh jump rather than its take-off block.
            predictionTicks = Math.max(predictionTicks, 12);
        } else if (!onGround && state.hasSupport) {
            int ticksToLanding = this.ticksToSupport(y, velocityY, state.supportY);
            if (ticksToLanding > 0) {
                predictionTicks = Math.max(predictionTicks, Math.min(ticksToLanding, 12));
            }
        }

        double predictedX = x + state.velocityX * predictionTicks;
        double predictedZ = z + state.velocityZ * predictionTicks;
        double predictedFeetY = y + velocityY * predictionTicks
            - 0.04 * predictionTicks * (predictionTicks - 1);

        // While still above the last safe support plane, predict the landing on
        // that plane. After crossing it, predict a lower landing block instead.
        int predictedBlockY = state.hasSupport && y >= state.supportY + 1.0
            ? state.supportY
            : (int) Math.floor(predictedFeetY - 1.0E-4) - 1;
        World world = player.getWorld();
        predictedBlockY = Math.max(world.getMinHeight(), Math.min(world.getMaxHeight() - 2, predictedBlockY));
        int targetX = (int) Math.floor(predictedX);
        int targetZ = (int) Math.floor(predictedZ);
        int currentX = location.getBlockX();
        int currentZ = location.getBlockZ();
        int currentSupportY = location.getBlockY() - 1;

        boolean placed = false;
        if (!this.isColumnFilled(player, currentX, currentSupportY, currentZ)) {
            placed |= this.tryPlace(player, currentX, currentSupportY, currentZ);
        }
        if ((targetX != currentX || targetZ != currentZ || predictedBlockY != currentSupportY)
            && !this.isColumnFilled(player, targetX, predictedBlockY, targetZ)
            && !this.hasSupportWithin(player, targetX, targetZ, predictedBlockY + 1, 3)) {
            placed |= this.tryPlace(player, targetX, predictedBlockY, targetZ);
        }

        if (placed) {
            this.spendUse(player, sword, meta, now);
        }
    }

    private int ticksToSupport(double feetY, double velocityY, int supportY) {
        double supportTop = supportY + 1.0;
        for (int tick = 1; tick <= 20; tick++) {
            double futureY = feetY + velocityY * tick - 0.04 * tick * (tick - 1);
            double futureVelocityY = velocityY - 0.08 * tick;
            if (futureY <= supportTop && futureVelocityY < 0.0) {
                return tick;
            }
        }
        return 0;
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
        if (this.intersectsPlayer(player, n, n2, n3)) {
            return false;
        }
        if (!player.getWorld().getBlockAt(n, n2, n3).getType().isAir()) {
            return false;
        }
        Platform platform = this.placePlatform(player, n, n2, n3);
        return platform != null && !platform.blocks.isEmpty();
    }

    private boolean spendUse(Player player, ItemStack itemStack, ItemMeta itemMeta, long l) {
        int n = (Integer)itemMeta.getPersistentDataContainer().getOrDefault(this.usesKey, PersistentDataType.INTEGER, 20);
        if (n <= 0) {
            return false;
        }
        itemMeta.getPersistentDataContainer().set(this.usesKey, PersistentDataType.INTEGER, --n);
        player.playSound(player.getLocation(), Sound.BLOCK_SNOW_PLACE, 0.5f, 1.5f);
        if (n <= 0) {
            itemMeta.getPersistentDataContainer().set(this.activeKey, PersistentDataType.BYTE, (byte) 0);
            int n2 = this.getConfig().getInt("cooldown", 50);
            itemMeta.getPersistentDataContainer().set(this.cdEndKey, PersistentDataType.LONG, l + (long) n2 * 1000L);
            itemMeta.getPersistentDataContainer().set(this.usesKey, PersistentDataType.INTEGER, 20);
            player.sendTitle("", "\u00a7c\u041e\u0431\u043b\u0430\u0447\u043d\u0430\u044f \u043f\u043e\u0445\u043e\u0434\u043a\u0430 \u0440\u0430\u0437\u0440\u044f\u0436\u0435\u043d\u0430!", 5, 30, 5);
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.0f, 1.5f);
        }
        itemStack.setItemMeta(itemMeta);
        return true;
    }

    private Platform placePlatform(Player player, int n, int n2, int n3) {
        World world = player.getWorld();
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
                if ((platform2 == null || platform2.removed)
                    && (block = world.getBlockAt(n6, n2, n7)).getType().isAir()
                    && !this.intersectsPlayer(player, n6, n2, n7)) {
                    BlockState blockState = block.getState();
                    platform.blocks.put(pos, blockState);
                    this.owners.put(pos, platform);
                    block.setType(Material.SNOW_BLOCK);
                }
                ++n5;
            }
            ++n4;
        }
        if (platform.blocks.isEmpty()) {
            return null;
        }
        this.platforms.add(platform);
        if (this.platforms.size() > 1024) {
            this.removePlatform((Platform)this.platforms.get(0));
        }
        Bukkit.getScheduler().runTaskLater((Plugin)this, () -> this.removePlatform(platform), 100L);
        return platform;
    }

    private boolean intersectsPlayer(Player player, int x, int y, int z) {
        BoundingBox blockBox = new BoundingBox(x, y, z, x + 1.0, y + 1.0, z + 1.0);
        return blockBox.overlaps(player.getBoundingBox());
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

    private static final class MotionState {
        private double lastX;
        private double lastZ;
        private double velocityX;
        private double velocityZ;
        private int supportY;
        private boolean initialized;
        private boolean hasSupport;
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
