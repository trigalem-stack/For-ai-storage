/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Chunk
 *  org.bukkit.Color
 *  org.bukkit.GameMode
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.NamespacedKey
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.command.Command
 *  org.bukkit.command.CommandSender
 *  org.bukkit.configuration.ConfigurationSection
 *  org.bukkit.configuration.file.YamlConfiguration
 *  org.bukkit.entity.Display$Billboard
 *  org.bukkit.entity.Display$Brightness
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Interaction
 *  org.bukkit.entity.Item
 *  org.bukkit.entity.ItemDisplay
 *  org.bukkit.entity.ItemDisplay$ItemDisplayTransform
 *  org.bukkit.entity.Player
 *  org.bukkit.entity.TextDisplay
 *  org.bukkit.entity.TextDisplay$TextAlignment
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.Listener
 *  org.bukkit.event.block.Action
 *  org.bukkit.event.block.BlockBreakEvent
 *  org.bukkit.event.block.BlockExplodeEvent
 *  org.bukkit.event.block.BlockPistonExtendEvent
 *  org.bukkit.event.block.BlockPistonRetractEvent
 *  org.bukkit.event.block.BlockPlaceEvent
 *  org.bukkit.event.entity.EntityExplodeEvent
 *  org.bukkit.event.inventory.InventoryClickEvent
 *  org.bukkit.event.inventory.InventoryCloseEvent
 *  org.bukkit.event.player.PlayerInteractEntityEvent
 *  org.bukkit.event.player.PlayerInteractEvent
 *  org.bukkit.event.player.PlayerQuitEvent
 *  org.bukkit.event.world.ChunkLoadEvent
 *  org.bukkit.event.world.ChunkUnloadEvent
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.plugin.java.JavaPlugin
 *  org.bukkit.scheduler.BukkitRunnable
 *  org.bukkit.util.Transformation
 *  org.bukkit.util.Vector
 *  org.bukkit.util.io.BukkitObjectInputStream
 *  org.bukkit.util.io.BukkitObjectOutputStream
 *  org.joml.AxisAngle4f
 *  org.joml.Quaternionf
 *  org.joml.Vector3f
 */
package com.example.crafter;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public class CustomCrafterPlugin
extends JavaPlugin
implements Listener {
    private static final String PEDESTAL_NAME = "\u00a76\u0410\u043b\u0442\u0430\u0440\u044c \u041a\u0440\u0430\u0444\u0442\u0430";
    private static final String TITLE_STEP1 = "\u00a7a\u041f\u043e\u043b\u043e\u0436\u0438\u0442\u0435 \u043f\u0440\u0435\u0434\u043c\u0435\u0442";
    private static final String TITLE_STEP2 = "\u00a7a\u041f\u043e\u043b\u043e\u0436\u0438\u0442\u0435 \u0438\u043d\u0433\u0440\u0435\u0434\u0438\u0435\u043d\u0442\u044b";
    private final Map<UUID, Location> pendingSetup = new HashMap<UUID, Location>();
    private final Map<UUID, ItemStack> pendingResult = new HashMap<UUID, ItemStack>();
    private final Map<Location, CrafterNode> nodes = new HashMap<Location, CrafterNode>();
    private final Map<Location, Float> rotationAngles = new HashMap<Location, Float>();
    private NamespacedKey tagKey;
    private NamespacedKey guiKey;
    private File dataFile;

    public void onEnable() {
        this.tagKey = new NamespacedKey((Plugin)this, "pedestal");
        this.guiKey = new NamespacedKey((Plugin)this, "gui_item");
        if (!this.getDataFolder().exists()) {
            this.getDataFolder().mkdirs();
        }
        this.dataFile = new File(this.getDataFolder(), "pedestals.yml");
        Bukkit.getPluginManager().registerEvents((Listener)this, (Plugin)this);
        new BukkitRunnable(){

            public void run() {
                for (CrafterNode crafterNode : new ArrayList<CrafterNode>(CustomCrafterPlugin.this.nodes.values())) {
                    float f;
                    if (crafterNode.itemDisplay == null || !crafterNode.itemDisplay.isValid()) continue;
                    Location location = crafterNode.loc;
                    float f2 = CustomCrafterPlugin.this.rotationAngles.getOrDefault(location, Float.valueOf(0.0f)).floatValue();
                    f2 += (float)Math.toRadians(3.0);
                    if ((double)f > Math.PI * 2) {
                        f2 -= (float)Math.PI * 2;
                    }
                    CustomCrafterPlugin.this.rotationAngles.put(location, Float.valueOf(f2));
                    float f3 = 0.6f;
                    AxisAngle4f axisAngle4f = new AxisAngle4f(f2, 0.0f, 1.0f, 0.0f);
                    Quaternionf quaternionf = new Quaternionf(axisAngle4f);
                    Transformation transformation = crafterNode.itemDisplay.getTransformation();
                    crafterNode.itemDisplay.setTransformation(new Transformation(transformation.getTranslation(), quaternionf, new Vector3f(f3, f3, f3), transformation.getRightRotation()));
                    crafterNode.itemDisplay.setInterpolationDuration(1);
                    crafterNode.itemDisplay.setInterpolationDelay(0);
                }
            }
        }.runTaskTimer((Plugin)this, 0L, 1L);
        this.loadPedestals();
        this.getLogger().info("CustomCrafter enabled!");
    }

    public void onDisable() {
        this.savePedestals();
        for (CrafterNode crafterNode : this.nodes.values()) {
            this.despawnNode(crafterNode);
        }
        this.nodes.clear();
        this.rotationAngles.clear();
        this.pendingSetup.clear();
        this.pendingResult.clear();
    }

    public boolean onCommand(CommandSender commandSender, Command command, String string, String[] stringArray) {
        if (command.getName().equalsIgnoreCase("pedestal")) {
            if (stringArray.length == 2 && stringArray[0].equalsIgnoreCase("give")) {
                Player player = Bukkit.getPlayer((String)stringArray[1]);
                if (player != null) {
                    player.getInventory().addItem(new ItemStack[]{this.makePedestalItem()});
                    commandSender.sendMessage("\u00a7a\u0412\u044b\u0434\u0430\u043d \u0430\u043b\u0442\u0430\u0440\u044c \u043a\u0440\u0430\u0444\u0442\u0430 \u0438\u0433\u0440\u043e\u043a\u0443 " + player.getName());
                } else {
                    commandSender.sendMessage("\u00a7c\u0418\u0433\u0440\u043e\u043a \u043d\u0435 \u043d\u0430\u0439\u0434\u0435\u043d.");
                }
            } else {
                commandSender.sendMessage("\u00a7c\u0418\u0441\u043f\u043e\u043b\u044c\u0437\u043e\u0432\u0430\u043d\u0438\u0435: /pedestal give <\u043d\u0438\u043a>");
            }
            return true;
        }
        return false;
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent blockPlaceEvent) {
        if (blockPlaceEvent.getBlock().getType() != Material.REINFORCED_DEEPSLATE) {
            return;
        }
        ItemStack itemStack = blockPlaceEvent.getItemInHand();
        if (!itemStack.hasItemMeta()) {
            return;
        }
        ItemMeta itemMeta = itemStack.getItemMeta();
        if (!itemMeta.hasDisplayName()) {
            return;
        }
        if (!itemMeta.getDisplayName().equals(PEDESTAL_NAME)) {
            return;
        }
        Player player = blockPlaceEvent.getPlayer();
        Inventory inventory = Bukkit.createInventory(null, (int)9, (String)TITLE_STEP1);
        ItemStack itemStack2 = this.makePane();
        int n = 0;
        while (n < 9) {
            if (n != 4 && n != 8) {
                inventory.setItem(n, itemStack2);
            }
            ++n;
        }
        player.openInventory(inventory);
        this.pendingSetup.put(player.getUniqueId(), blockPlaceEvent.getBlock().getLocation());
    }

    @EventHandler
    public void onClick(InventoryClickEvent inventoryClickEvent) {
        Player player = (Player)inventoryClickEvent.getWhoClicked();
        String string = inventoryClickEvent.getView().getTitle();
        if (string.equals(TITLE_STEP1)) {
            this.handleStep1Click(inventoryClickEvent, player);
        } else if (string.equals(TITLE_STEP2)) {
            this.handleStep2Click(inventoryClickEvent, player);
        }
    }

    private void handleStep1Click(InventoryClickEvent inventoryClickEvent, Player player) {
        if (inventoryClickEvent.getClickedInventory() == inventoryClickEvent.getView().getTopInventory() && inventoryClickEvent.getSlot() != 4 && inventoryClickEvent.getSlot() != 8) {
            inventoryClickEvent.setCancelled(true);
        }
        Bukkit.getScheduler().runTask((Plugin)this, () -> {
            ItemStack itemStack = inventoryClickEvent.getView().getTopInventory().getItem(4);
            if (itemStack != null && itemStack.getType() != Material.AIR) {
                inventoryClickEvent.getView().getTopInventory().setItem(8, this.makeButton(Material.LIME_CONCRETE, "\u00a7a\u0414\u0430\u043b\u0435\u0435"));
            } else {
                inventoryClickEvent.getView().getTopInventory().setItem(8, null);
            }
        });
        if (inventoryClickEvent.getClickedInventory() == inventoryClickEvent.getView().getTopInventory() && inventoryClickEvent.getSlot() == 8 && inventoryClickEvent.getCurrentItem() != null && inventoryClickEvent.getCurrentItem().getType() == Material.LIME_CONCRETE) {
            inventoryClickEvent.setCancelled(true);
            ItemStack itemStack = inventoryClickEvent.getView().getTopInventory().getItem(4);
            if (itemStack == null || itemStack.getType() == Material.AIR) {
                return;
            }
            this.pendingResult.put(player.getUniqueId(), itemStack.clone());
            Inventory inventory = Bukkit.createInventory(null, (int)54, (String)TITLE_STEP2);
            ItemStack itemStack2 = this.makePane();
            int n = 45;
            while (n < 53) {
                inventory.setItem(n, itemStack2);
                ++n;
            }
            inventory.setItem(53, this.makeButton(Material.LIME_CONCRETE, "\u00a7a\u0421\u043e\u0437\u0434\u0430\u0442\u044c"));
            player.openInventory(inventory);
        }
    }

    private void handleStep2Click(InventoryClickEvent inventoryClickEvent, Player player) {
        if (inventoryClickEvent.getClickedInventory() == inventoryClickEvent.getView().getTopInventory() && inventoryClickEvent.getSlot() >= 45) {
            inventoryClickEvent.setCancelled(true);
            if (inventoryClickEvent.getSlot() == 53) {
                ItemStack itemStack;
                ArrayList<ItemStack> arrayList = new ArrayList<ItemStack>();
                int n = 0;
                while (n < 45) {
                    itemStack = inventoryClickEvent.getView().getTopInventory().getItem(n);
                    if (itemStack != null && itemStack.getType() != Material.AIR) {
                        arrayList.add(itemStack.clone());
                    }
                    ++n;
                }
                Location location = this.pendingSetup.remove(player.getUniqueId());
                itemStack = this.pendingResult.remove(player.getUniqueId());
                if (location == null || itemStack == null) {
                    if (itemStack != null) {
                        this.giveItem(player, itemStack);
                    }
                    if (location != null) {
                        this.removeIncompletePedestal(player, location);
                    }
                    player.closeInventory();
                    return;
                }
                if (arrayList.isEmpty()) {
                    player.sendMessage("\u00a7c\u0418\u043d\u0433\u0440\u0435\u0434\u0438\u0435\u043d\u0442\u044b \u043d\u0435 \u0437\u0430\u0434\u0430\u043d\u044b, \u043f\u0440\u0435\u0434\u043c\u0435\u0442 \u0432\u043e\u0437\u0432\u0440\u0430\u0449\u0451\u043d.");
                    this.giveItem(player, itemStack);
                    this.removeIncompletePedestal(player, location);
                    player.closeInventory();
                    return;
                }
                this.createPedestal(location, itemStack, arrayList);
                player.sendMessage("\u00a7a\u0421\u0431\u043e\u0440\u0449\u0438\u043a \u0443\u0441\u043f\u0435\u0448\u043d\u043e \u0441\u043e\u0437\u0434\u0430\u043d!");
                player.closeInventory();
            }
        } else {
            Bukkit.getScheduler().runTask((Plugin)this, () -> {
                inventoryClickEvent.getView().getTopInventory().setItem(53, this.makeButton(Material.LIME_CONCRETE, "\u00a7a\u0421\u043e\u0437\u0434\u0430\u0442\u044c"));
                ItemStack itemStack = this.makePane();
                int n = 45;
                while (n < 53) {
                    ItemStack itemStack2 = inventoryClickEvent.getView().getTopInventory().getItem(n);
                    if (itemStack2 == null || itemStack2.getType() != Material.GRAY_STAINED_GLASS_PANE) {
                        inventoryClickEvent.getView().getTopInventory().setItem(n, itemStack);
                    }
                    ++n;
                }
            });
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent inventoryCloseEvent) {
        if (!(inventoryCloseEvent.getPlayer() instanceof Player)) {
            return;
        }
        Player player = (Player)inventoryCloseEvent.getPlayer();
        String string = inventoryCloseEvent.getView().getTitle();
        if (!string.equals(TITLE_STEP1) && !string.equals(TITLE_STEP2)) {
            return;
        }
        Inventory inventory = inventoryCloseEvent.getView().getTopInventory();
        Bukkit.getScheduler().runTaskLater((Plugin)this, () -> {
            if (this.pendingSetup.containsKey(player.getUniqueId()) && !player.getOpenInventory().getTitle().contains("\u041f\u043e\u043b\u043e\u0436\u0438\u0442\u0435")) {
                Location location = this.pendingSetup.remove(player.getUniqueId());
                ItemStack itemStack = this.pendingResult.remove(player.getUniqueId());
                if (location != null && !this.nodes.containsKey(location)) {
                    this.returnItems(player, inventory);
                    if (itemStack != null) {
                        this.giveItem(player, itemStack);
                    }
                    this.removeIncompletePedestal(player, location);
                    player.sendMessage("\u00a7c\u0421\u043e\u0437\u0434\u0430\u043d\u0438\u0435 \u0430\u043b\u0442\u0430\u0440\u044f \u043e\u0442\u043c\u0435\u043d\u0435\u043d\u043e.");
                }
            }
        }, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent playerQuitEvent) {
        Player player = playerQuitEvent.getPlayer();
        Location location = this.pendingSetup.remove(player.getUniqueId());
        ItemStack itemStack = this.pendingResult.remove(player.getUniqueId());
        if (location == null) {
            return;
        }
        if (this.nodes.containsKey(location)) {
            if (itemStack != null) {
                this.giveItem(player, itemStack);
            }
            return;
        }
        Inventory inventory = player.getOpenInventory().getTopInventory();
        String string = player.getOpenInventory().getTitle();
        if (inventory != null && (string.equals(TITLE_STEP1) || string.equals(TITLE_STEP2))) {
            this.returnItems(player, inventory);
        }
        if (itemStack != null) {
            this.giveItem(player, itemStack);
        }
        this.removeIncompletePedestal(player, location);
    }

    private void createPedestal(Location location, ItemStack itemStack, List<ItemStack> list) {
        CrafterNode crafterNode = this.nodes.get(location);
        if (crafterNode != null) {
            this.despawnNode(crafterNode);
        }
        CrafterNode crafterNode2 = new CrafterNode(location, itemStack.clone(), list, itemStack.getType().isBlock());
        this.nodes.put(location, crafterNode2);
        this.rotationAngles.put(location, Float.valueOf(0.0f));
        this.spawnNodeEntities(crafterNode2);
        this.savePedestals();
    }

    private void spawnNodeEntities(CrafterNode crafterNode) {
        Location location = crafterNode.loc;
        World world = location.getWorld();
        if (world == null) {
            return;
        }
        ItemStack itemStack = crafterNode.result;
        Location location2 = location.clone().add(0.5, 0.0, 0.5);
        double d = 2.2;
        float f = 1.2f;
        Location location3 = location2.clone().add(0.0, d, 0.0);
        ItemDisplay itemDisplay = (ItemDisplay)world.spawn(location3, ItemDisplay.class);
        itemDisplay.setItemStack(itemStack.clone());
        itemDisplay.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
        Quaternionf quaternionf = new Quaternionf();
        itemDisplay.setTransformation(new Transformation(new Vector3f(0.0f, 0.0f, 0.0f), quaternionf, new Vector3f(f, f, f), quaternionf));
        itemDisplay.setBrightness(new Display.Brightness(15, 15));
        double d2 = d + 0.5 + (double)f / 2.0;
        TextDisplay textDisplay = (TextDisplay)world.spawn(location2.clone().add(0.0, d2, 0.0), TextDisplay.class);
        textDisplay.setBillboard(Display.Billboard.CENTER);
        textDisplay.setAlignment(TextDisplay.TextAlignment.CENTER);
        textDisplay.setBackgroundColor(Color.fromARGB((int)160, (int)0, (int)0, (int)0));
        textDisplay.setShadowed(true);
        textDisplay.setText(this.buildNodeText(crafterNode));
        Interaction interaction = (Interaction)world.spawn(location2.clone().add(0.0, 1.0, 0.0), Interaction.class);
        interaction.setInteractionWidth(3.0f);
        interaction.setInteractionHeight(3.0f);
        interaction.setResponsive(true);
        this.tag((Entity)itemDisplay);
        this.tag((Entity)textDisplay);
        this.tag((Entity)interaction);
        crafterNode.itemDisplay = itemDisplay;
        crafterNode.textDisplay = textDisplay;
        crafterNode.interaction = interaction;
    }

    private void tag(Entity entity) {
        entity.getPersistentDataContainer().set(this.tagKey, PersistentDataType.BYTE, (Object)1);
        entity.setPersistent(true);
    }

    private boolean isTagged(Entity entity) {
        return entity.getPersistentDataContainer().has(this.tagKey, PersistentDataType.BYTE);
    }

    private String buildNodeText(CrafterNode crafterNode) {
        Object object2;
        StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append("\u00a76\u25b6 \u0418\u043d\u0433\u0440\u0435\u0434\u0438\u0435\u043d\u0442\u044b:\n");
        for (Object object2 : crafterNode.ingredients) {
            stringBuilder.append("\u00a7f\u2022 ").append(object2.getAmount()).append("x ").append(this.getRussianName((ItemStack)object2)).append("\n");
        }
        object2 = crafterNode.result.hasItemMeta() && crafterNode.result.getItemMeta().hasDisplayName() ? crafterNode.result.getItemMeta().getDisplayName() : this.getRussianName(crafterNode.result);
        stringBuilder.append("\u00a7e\u26a1 ").append((String)object2);
        return stringBuilder.toString();
    }

    private void despawnNode(CrafterNode crafterNode) {
        if (crafterNode.itemDisplay != null) {
            crafterNode.itemDisplay.remove();
        }
        if (crafterNode.textDisplay != null) {
            crafterNode.textDisplay.remove();
        }
        if (crafterNode.interaction != null) {
            crafterNode.interaction.remove();
        }
        crafterNode.itemDisplay = null;
        crafterNode.textDisplay = null;
        crafterNode.interaction = null;
    }

    @EventHandler
    public void onBreak(BlockBreakEvent blockBreakEvent) {
        if (blockBreakEvent.getBlock().getType() != Material.REINFORCED_DEEPSLATE) {
            return;
        }
        Location location = blockBreakEvent.getBlock().getLocation();
        if (!this.nodes.containsKey(location)) {
            return;
        }
        if (blockBreakEvent.getPlayer().getGameMode() == GameMode.CREATIVE) {
            blockBreakEvent.getBlock().setType(Material.AIR);
            this.cleanupNode(location);
        } else {
            blockBreakEvent.setCancelled(true);
        }
    }

    @EventHandler
    public void onExplode(EntityExplodeEvent entityExplodeEvent) {
        entityExplodeEvent.blockList().removeIf(block -> this.nodes.containsKey(block.getLocation()));
    }

    @EventHandler
    public void onBlockExplode(BlockExplodeEvent blockExplodeEvent) {
        blockExplodeEvent.blockList().removeIf(block -> this.nodes.containsKey(block.getLocation()));
    }

    @EventHandler
    public void onPistonExtend(BlockPistonExtendEvent blockPistonExtendEvent) {
        for (Block block : blockPistonExtendEvent.getBlocks()) {
            if (!this.nodes.containsKey(block.getLocation())) continue;
            blockPistonExtendEvent.setCancelled(true);
            return;
        }
    }

    @EventHandler
    public void onPistonRetract(BlockPistonRetractEvent blockPistonRetractEvent) {
        for (Block block : blockPistonRetractEvent.getBlocks()) {
            if (!this.nodes.containsKey(block.getLocation())) continue;
            blockPistonRetractEvent.setCancelled(true);
            return;
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent playerInteractEvent) {
        if (playerInteractEvent.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (playerInteractEvent.getClickedBlock() == null) {
            return;
        }
        if (playerInteractEvent.getClickedBlock().getType() != Material.REINFORCED_DEEPSLATE) {
            return;
        }
        this.tryCraft(playerInteractEvent.getPlayer(), playerInteractEvent.getClickedBlock().getLocation());
    }

    @EventHandler
    public void onEntityInteract(PlayerInteractEntityEvent playerInteractEntityEvent) {
        if (!(playerInteractEntityEvent.getRightClicked() instanceof Interaction)) {
            return;
        }
        Interaction interaction = (Interaction)playerInteractEntityEvent.getRightClicked();
        for (Map.Entry<Location, CrafterNode> entry : this.nodes.entrySet()) {
            if (entry.getValue().interaction == null || !entry.getValue().interaction.equals(interaction)) continue;
            this.tryCraft(playerInteractEntityEvent.getPlayer(), entry.getKey());
            return;
        }
    }

    private void tryCraft(final Player player, final Location location) {
        final CrafterNode crafterNode = this.nodes.get(location);
        if (crafterNode == null) {
            return;
        }
        Inventory inventory = Bukkit.createInventory(null, (int)36);
        inventory.setContents(player.getInventory().getStorageContents());
        LinkedHashMap<ItemStack, Integer> linkedHashMap = new LinkedHashMap<ItemStack, Integer>();
        for (ItemStack object2 : crafterNode.ingredients) {
            int n = object2.getAmount();
            int n2 = 0;
            while (n2 < inventory.getSize()) {
                ItemStack itemStack = inventory.getItem(n2);
                if (itemStack != null && itemStack.isSimilar(object2)) {
                    if (itemStack.getAmount() >= n) {
                        itemStack.setAmount(itemStack.getAmount() - n);
                        n = 0;
                        break;
                    }
                    n -= itemStack.getAmount();
                    inventory.setItem(n2, null);
                }
                ++n2;
            }
            if (n <= 0) continue;
            ItemStack itemStack = object2.clone();
            itemStack.setAmount(n);
            linkedHashMap.put(itemStack, n);
        }
        if (!linkedHashMap.isEmpty()) {
            player.sendMessage("\u00a7c\u0412\u0430\u043c \u043d\u0435 \u0445\u0432\u0430\u0442\u0430\u0435\u0442:");
            for (Map.Entry entry : linkedHashMap.entrySet()) {
                player.sendMessage("\u00a7c- " + this.getRussianName((ItemStack)entry.getKey()) + " x" + String.valueOf(entry.getValue()));
            }
            return;
        }
        player.getInventory().setStorageContents(inventory.getContents());
        final World world = location.getWorld();
        world.strikeLightningEffect(location);
        location.getBlock().setType(Material.AIR);
        this.cleanupNode(location);
        new BukkitRunnable(){

            public void run() {
                Location location2 = location.clone().add(0.5, 1.2, 0.5);
                Item item = (Item)world.spawn(location2, Item.class);
                item.setItemStack(crafterNode.result);
                item.setVelocity(new Vector(0, 0, 0));
                item.setGravity(false);
                String string = crafterNode.result.hasItemMeta() && crafterNode.result.getItemMeta().hasDisplayName() ? crafterNode.result.getItemMeta().getDisplayName() : CustomCrafterPlugin.this.getRussianName(crafterNode.result);
                Bukkit.broadcastMessage((String)("\u00a7e\u0418\u0433\u0440\u043e\u043a " + player.getName() + " \u0441\u043a\u0440\u0430\u0444\u0442\u0438\u043b " + string + "!"));
            }
        }.runTaskLater((Plugin)this, 10L);
    }

    private void cleanupNode(Location location) {
        CrafterNode crafterNode = this.nodes.remove(location);
        this.rotationAngles.remove(location);
        if (crafterNode != null) {
            this.despawnNode(crafterNode);
        }
        this.savePedestals();
    }

    private ItemStack makePane() {
        ItemStack itemStack = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta itemMeta = itemStack.getItemMeta();
        itemMeta.setDisplayName(" ");
        itemStack.setItemMeta(itemMeta);
        return this.markGuiItem(itemStack);
    }

    private ItemStack makeButton(Material material, String string) {
        ItemStack itemStack = new ItemStack(material);
        ItemMeta itemMeta = itemStack.getItemMeta();
        itemMeta.setDisplayName(string);
        itemStack.setItemMeta(itemMeta);
        return this.markGuiItem(itemStack);
    }

    private ItemStack markGuiItem(ItemStack itemStack) {
        ItemMeta itemMeta = itemStack.getItemMeta();
        itemMeta.getPersistentDataContainer().set(this.guiKey, PersistentDataType.BYTE, (Object)1);
        itemStack.setItemMeta(itemMeta);
        return itemStack;
    }

    private boolean isGuiItem(ItemStack itemStack) {
        return itemStack.hasItemMeta() && itemStack.getItemMeta().getPersistentDataContainer().has(this.guiKey, PersistentDataType.BYTE);
    }

    private ItemStack makePedestalItem() {
        ItemStack itemStack = new ItemStack(Material.REINFORCED_DEEPSLATE);
        ItemMeta itemMeta = itemStack.getItemMeta();
        itemMeta.setDisplayName(PEDESTAL_NAME);
        itemMeta.setLore(Arrays.asList("\u00a77\u041f\u043e\u0441\u0442\u0430\u0432\u044c\u0442\u0435 \u044d\u0442\u043e\u0442 \u0431\u043b\u043e\u043a, \u0447\u0442\u043e\u0431\u044b", "\u00a77\u0441\u043e\u0437\u0434\u0430\u0442\u044c \u0441\u0431\u043e\u0440\u0449\u0438\u043a \u0432\u0435\u0449\u0435\u0439."));
        itemStack.setItemMeta(itemMeta);
        return itemStack;
    }

    private void returnItems(Player player, Inventory inventory) {
        if (inventory == null) {
            return;
        }
        int n = 0;
        while (n < inventory.getSize()) {
            ItemStack itemStack = inventory.getItem(n);
            if (itemStack != null && itemStack.getType() != Material.AIR && !this.isGuiItem(itemStack)) {
                inventory.setItem(n, null);
                this.giveItem(player, itemStack);
            }
            ++n;
        }
    }

    private void giveItem(Player player, ItemStack itemStack) {
        if (itemStack == null || itemStack.getType() == Material.AIR) {
            return;
        }
        if (player != null && player.isOnline()) {
            HashMap hashMap = player.getInventory().addItem(new ItemStack[]{itemStack.clone()});
            for (ItemStack itemStack2 : hashMap.values()) {
                player.getWorld().dropItemNaturally(player.getLocation().add(0.0, 1.0, 0.0), itemStack2);
            }
        } else if (player != null) {
            player.getWorld().dropItemNaturally(player.getLocation().add(0.0, 1.0, 0.0), itemStack);
        }
    }

    private void removeIncompletePedestal(Player player, Location location) {
        Block block = location.getBlock();
        if (block.getType() != Material.REINFORCED_DEEPSLATE) {
            return;
        }
        block.setType(Material.AIR);
        this.giveItem(player, this.makePedestalItem());
    }

    private boolean isChunkLoaded(Location location) {
        World world = location.getWorld();
        if (world == null) {
            return false;
        }
        return world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    private boolean isInChunk(Location location, Chunk chunk) {
        if (location == null || location.getWorld() == null || location.getWorld() != chunk.getWorld()) {
            return false;
        }
        return location.getBlockX() >> 4 == chunk.getX() && location.getBlockZ() >> 4 == chunk.getZ();
    }

    private void purgeTaggedEntities(Chunk chunk) {
        for (Entity entity : new ArrayList<Entity>(Arrays.asList(chunk.getEntities()))) {
            if (!this.isTagged(entity)) continue;
            entity.remove();
        }
    }

    private void forgetChunkEntities(Chunk chunk) {
        for (CrafterNode crafterNode : this.nodes.values()) {
            if (!this.isInChunk(crafterNode.loc, chunk)) continue;
            crafterNode.itemDisplay = null;
            crafterNode.textDisplay = null;
            crafterNode.interaction = null;
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent chunkLoadEvent) {
        Chunk chunk = chunkLoadEvent.getChunk();
        this.forgetChunkEntities(chunk);
        this.purgeTaggedEntities(chunk);
        boolean bl = false;
        for (CrafterNode crafterNode : new ArrayList<CrafterNode>(this.nodes.values())) {
            if (!this.isInChunk(crafterNode.loc, chunk)) continue;
            if (crafterNode.loc.getBlock().getType() != Material.REINFORCED_DEEPSLATE) {
                this.nodes.remove(crafterNode.loc);
                this.rotationAngles.remove(crafterNode.loc);
                bl = true;
                continue;
            }
            this.spawnNodeEntities(crafterNode);
        }
        if (bl) {
            this.savePedestals();
        }
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent chunkUnloadEvent) {
        this.forgetChunkEntities(chunkUnloadEvent.getChunk());
    }

    private static final Properties RUSSIAN_MATERIAL_NAMES = loadRussianMaterialNames();

    private static Properties loadRussianMaterialNames() {
        Properties names = new Properties();
        try (InputStream stream = CustomCrafterPlugin.class.getResourceAsStream("/minecraft-items-ru.properties")) {
            if (stream == null) {
                throw new IOException("Missing /minecraft-items-ru.properties");
            }
            names.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
        return names;
    }

    private String getRussianName(ItemStack itemStack) {
        if (itemStack.hasItemMeta() && itemStack.getItemMeta().hasDisplayName()) {
            return itemStack.getItemMeta().getDisplayName();
        }

        String material = itemStack.getType().name().toLowerCase(java.util.Locale.ROOT);
        ItemMeta meta = itemStack.getItemMeta();
        if (meta instanceof PotionMeta potionMeta) {
            PotionType potionType = potionMeta.getBasePotionType();
            if (potionType != null) {
                String effect = potionType.getKey().getKey();
                if (effect.startsWith("long_")) effect = effect.substring(5);
                if (effect.startsWith("strong_")) effect = effect.substring(7);
                String itemPrefix = switch (material) {
                    case "splash_potion" -> "splash_potion";
                    case "lingering_potion" -> "lingering_potion";
                    case "tipped_arrow" -> "tipped_arrow";
                    default -> "potion";
                };
                String potionName = RUSSIAN_MATERIAL_NAMES.getProperty(
                        "item.minecraft." + itemPrefix + ".effect." + effect);
                if (potionName != null) return potionName;
            }
        }

        String name = RUSSIAN_MATERIAL_NAMES.getProperty("item.minecraft." + material);
        if (name == null) {
            name = RUSSIAN_MATERIAL_NAMES.getProperty("block.minecraft." + material);
        }
        if (name != null) {
            return name;
        }

        // Keep a readable fallback for non-vanilla materials supplied by other plugins.
        StringBuilder fallback = new StringBuilder();
        for (String part : material.split("_")) {
            if (!part.isEmpty()) {
                if (fallback.length() > 0) fallback.append(' ');
                fallback.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        return fallback.toString();
    }

    private void savePedestals() {
        YamlConfiguration yamlConfiguration = new YamlConfiguration();
        int n = 0;
        for (Map.Entry<Location, CrafterNode> entry : this.nodes.entrySet()) {
            Location location = entry.getKey();
            CrafterNode crafterNode = entry.getValue();
            String string = "pedestals.p" + n++;
            yamlConfiguration.set(string + ".world", (Object)(location.getWorld() == null ? "" : location.getWorld().getName()));
            yamlConfiguration.set(string + ".x", (Object)location.getBlockX());
            yamlConfiguration.set(string + ".y", (Object)location.getBlockY());
            yamlConfiguration.set(string + ".z", (Object)location.getBlockZ());
            yamlConfiguration.set(string + ".result", (Object)this.itemToBase64(crafterNode.result));
            ArrayList<String> arrayList = new ArrayList<String>();
            for (ItemStack itemStack : crafterNode.ingredients) {
                String string2 = this.itemToBase64(itemStack);
                if (string2 == null) continue;
                arrayList.add(string2);
            }
            yamlConfiguration.set(string + ".ingredients", arrayList);
        }
        try {
            yamlConfiguration.save(this.dataFile);
        }
        catch (IOException iOException) {
            this.getLogger().severe("Could not save pedestals.yml: " + iOException.getMessage());
        }
    }

    private void loadPedestals() {
        World world;
        YamlConfiguration yamlConfiguration22;
        ConfigurationSection configurationSection;
        this.nodes.clear();
        this.rotationAngles.clear();
        if (this.dataFile.exists() && (configurationSection = (yamlConfiguration22 = YamlConfiguration.loadConfiguration((File)this.dataFile)).getConfigurationSection("pedestals")) != null) {
            for (String object : configurationSection.getKeys(false)) {
                ConfigurationSection configurationSection2 = configurationSection.getConfigurationSection(object);
                if (configurationSection2 == null) continue;
                world = Bukkit.getWorld((String)configurationSection2.getString("world", ""));
                if (world == null) {
                    this.getLogger().warning("Pedestal skipped: unknown world '" + configurationSection2.getString("world", "") + "'");
                    continue;
                }
                Location location = new Location(world, (double)configurationSection2.getInt("x"), (double)configurationSection2.getInt("y"), (double)configurationSection2.getInt("z"));
                ItemStack itemStack = this.itemFromBase64(configurationSection2.getString("result"));
                ArrayList<ItemStack> arrayList = new ArrayList<ItemStack>();
                for (String string : configurationSection2.getStringList("ingredients")) {
                    ItemStack itemStack2 = this.itemFromBase64(string);
                    if (itemStack2 == null) continue;
                    arrayList.add(itemStack2);
                }
                if (itemStack == null || itemStack.getType() == Material.AIR || arrayList.isEmpty()) {
                    this.getLogger().warning("Pedestal skipped: broken recipe at " + location.getBlockX() + "," + location.getBlockY() + "," + location.getBlockZ());
                    continue;
                }
                this.nodes.put(location, new CrafterNode(location, itemStack, arrayList, itemStack.getType().isBlock()));
                this.rotationAngles.put(location, Float.valueOf(0.0f));
            }
        }
        for (YamlConfiguration yamlConfiguration22 : Bukkit.getWorlds()) {
            world = yamlConfiguration22.getLoadedChunks();
            int n = ((Chunk[])world).length;
            int n2 = 0;
            while (n2 < n) {
                Chunk chunk = world[n2];
                this.forgetChunkEntities(chunk);
                this.purgeTaggedEntities(chunk);
                ++n2;
            }
        }
        int n = 0;
        int n3 = 0;
        for (CrafterNode crafterNode : new ArrayList<CrafterNode>(this.nodes.values())) {
            if (!this.isChunkLoaded(crafterNode.loc)) continue;
            if (crafterNode.loc.getBlock().getType() != Material.REINFORCED_DEEPSLATE) {
                this.nodes.remove(crafterNode.loc);
                this.rotationAngles.remove(crafterNode.loc);
                ++n3;
                continue;
            }
            this.spawnNodeEntities(crafterNode);
            ++n;
        }
        this.getLogger().info("Pedestals: " + this.nodes.size() + " known, " + n + " restored, " + n3 + " removed");
        this.savePedestals();
    }

    private String itemToBase64(ItemStack itemStack) {
        if (itemStack == null || itemStack.getType() == Material.AIR) {
            return null;
        }
        try {
            ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
            BukkitObjectOutputStream bukkitObjectOutputStream = new BukkitObjectOutputStream((OutputStream)byteArrayOutputStream);
            bukkitObjectOutputStream.writeObject((Object)itemStack);
            bukkitObjectOutputStream.flush();
            bukkitObjectOutputStream.close();
            return Base64.getEncoder().encodeToString(byteArrayOutputStream.toByteArray());
        }
        catch (IOException iOException) {
            this.getLogger().warning("Could not serialize item: " + iOException.getMessage());
            return null;
        }
    }

    private ItemStack itemFromBase64(String string) {
        if (string == null || string.isEmpty()) {
            return null;
        }
        try {
            ByteArrayInputStream byteArrayInputStream = new ByteArrayInputStream(Base64.getDecoder().decode(string));
            BukkitObjectInputStream bukkitObjectInputStream = new BukkitObjectInputStream((InputStream)byteArrayInputStream);
            Object object = bukkitObjectInputStream.readObject();
            bukkitObjectInputStream.close();
            if (object instanceof ItemStack) {
                return (ItemStack)object;
            }
            return null;
        }
        catch (Exception exception) {
            this.getLogger().warning("Could not deserialize item: " + exception.getMessage());
            return null;
        }
    }

    static class CrafterNode {
        Location loc;
        ItemStack result;
        List<ItemStack> ingredients;
        ItemDisplay itemDisplay;
        TextDisplay textDisplay;
        Interaction interaction;
        boolean isBlock;

        public CrafterNode(Location location, ItemStack itemStack, List<ItemStack> list, boolean bl) {
            this.loc = location;
            this.result = itemStack;
            this.ingredients = list;
            this.isBlock = bl;
        }
    }
}

