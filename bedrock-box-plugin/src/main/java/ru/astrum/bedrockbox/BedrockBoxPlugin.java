package ru.astrum.bedrockbox;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.bukkit.block.BlockFace;

public final class BedrockBoxPlugin extends org.bukkit.plugin.java.JavaPlugin implements Listener {
    private static final int REQUIRED_PLAYERS = 3;
    private static final List<Material> BED_COLORS = List.of(
            Material.RED_BED, Material.BLUE_BED, Material.GREEN_BED, Material.YELLOW_BED,
            Material.PURPLE_BED, Material.CYAN_BED, Material.ORANGE_BED, Material.PINK_BED,
            Material.LIME_BED, Material.MAGENTA_BED, Material.LIGHT_BLUE_BED,
            Material.LIGHT_GRAY_BED, Material.GRAY_BED, Material.BROWN_BED,
            Material.WHITE_BED, Material.BLACK_BED);

    private final LinkedHashSet<UUID> queue = new LinkedHashSet<>();
    private final Map<UUID, Participant> participants = new HashMap<>();
    private final Map<UUID, PlayerState> pendingRestore = new HashMap<>();
    private final Set<UUID> shopVillagers = new HashSet<>();
    private final Set<UUID> internalTeleports = new HashSet<>();
    private final Set<BlockKey> extraBreakGuard = new HashSet<>();
    private final List<Offer> offers = new ArrayList<>();
    private NamespacedKey npcKey;
    private NamespacedKey offerKey;
    private NamespacedKey threeByThreeKey;
    private NamespacedKey recipeKey;
    private GameArena arena;
    private boolean ending;
    private int previousBaseRotation = -1;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        npcKey = new NamespacedKey(this, "shop_villager");
        offerKey = new NamespacedKey(this, "shop_offer");
        threeByThreeKey = new NamespacedKey(this, "three_by_three_pickaxe");
        recipeKey = new NamespacedKey(this, "three_by_three_pickaxe_recipe");
        buildOffers();
        registerThreeByThreeRecipe();
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("bedrockor").setExecutor(this);
        Bukkit.getScheduler().runTaskTimer(this, this::checkWinner, 20L, 20L);
        getLogger().info("BedrockBox for Paper 1.21.11 enabled.");
    }

    @Override
    public void onDisable() {
        if (arena != null) endGame(null, false);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("stop")) {
            if (!sender.hasPermission("bedrockbox.admin")) {
                sender.sendMessage(ChatColor.RED + "Недостаточно прав.");
                return true;
            }
            if (arena == null) sender.sendMessage(ChatColor.YELLOW + "Матч сейчас не запущен.");
            else endGame(null, true);
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Команду /bedrockor нужно выполнять в игре.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("leave")) {
            if (queue.remove(player.getUniqueId())) {
                player.sendMessage(ChatColor.YELLOW + "Вы вышли из очереди Bedrock Box.");
                broadcastQueue();
            } else if (participants.containsKey(player.getUniqueId())) {
                player.sendMessage(ChatColor.RED + "Во время матча выйти можно только через смерть или выход с сервера.");
            } else {
                player.sendMessage(ChatColor.YELLOW + "Вы не состоите в очереди.");
            }
            return true;
        }
        joinQueue(player);
        return true;
    }

    private void joinQueue(Player player) {
        if (arena != null) {
            player.sendMessage(ChatColor.RED + "Матч уже идёт. Дождитесь его завершения.");
            return;
        }
        if (queue.contains(player.getUniqueId())) {
            player.sendMessage(ChatColor.YELLOW + "Вы уже в очереди Bedrock Box.");
            return;
        }
        if (queue.size() >= REQUIRED_PLAYERS) {
            player.sendMessage(ChatColor.RED + "Очередь уже заполнена.");
            return;
        }
        queue.add(player.getUniqueId());
        broadcastQueue();
        if (queue.size() == REQUIRED_PLAYERS) startGame();
    }

    private void broadcastQueue() {
        String message = ChatColor.GOLD + "Bedrock Box: " + ChatColor.YELLOW + queue.size()
                + "/" + REQUIRED_PLAYERS + ChatColor.GRAY + " игроков. Используйте /bedrockor, чтобы войти."
                + (queue.size() > 0 ? " /bedrockor leave — выйти из очереди." : "");
        for (UUID id : queue) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.sendMessage(message);
        }
    }

    private void startGame() {
        List<Player> players = new ArrayList<>();
        for (UUID id : queue) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && player.isOnline()) players.add(player);
        }
        queue.clear();
        if (players.size() != REQUIRED_PLAYERS) {
            for (Player player : players) player.sendMessage(ChatColor.RED + "Не удалось собрать ровно трёх игроков. Попробуйте /bedrockor ещё раз.");
            return;
        }

        Player centerPlayer = players.get(players.size() - 1);
        World world = centerPlayer.getWorld();
        int size = 24;
        int height = Math.max(12, getConfig().getInt("arena.height", 16));
        int layers = Math.max(4, Math.min(height - 5, getConfig().getInt("arena.mineable-layers", 8)));
        int centerX = centerPlayer.getLocation().getBlockX();
        int centerZ = centerPlayer.getLocation().getBlockZ();
        int baseY = Math.max(world.getMinHeight() + 2,
                Math.min(world.getMaxHeight() - height - 1, centerPlayer.getLocation().getBlockY()));
        int minX = centerX - size / 2;
        int minZ = centerZ - size / 2;
        arena = new GameArena(world, minX, minZ, baseY, size, height, layers,
                getConfig().getBoolean("arena.restore-area", true));

        try {
            arena.build();
            Collections.shuffle(players, new Random());
            List<Material> colors = new ArrayList<>(BED_COLORS);
            Collections.shuffle(colors, new Random());
            List<BaseSpot> spots = createSpots(centerX, centerZ, baseY);
            for (int i = 0; i < REQUIRED_PLAYERS; i++) {
                Player player = players.get(i);
                PlayerState original = PlayerState.capture(player);
                Participant participant = new Participant(player.getUniqueId(), original, i);
                participants.put(player.getUniqueId(), participant);
                BaseSpot spot = spots.get(i);
                participant.base = arena.placeBed(player.getUniqueId(), colors.get(i), spot);
                preparePlayer(player, participant);
                teleportInternally(player, participant.base.spawn);
                spawnShopVillager(participant.base.shop, i);
            }
            for (Player player : players) player.sendMessage(ChatColor.GREEN + "Матч начался! Ваша кровать отмечена цветом, защищайте её.");
            Bukkit.broadcastMessage(ChatColor.DARK_AQUA + "Bedrock Box начался: 3 игрока, три кровати разных цветов!");
        } catch (Exception exception) {
            getLogger().severe("Не удалось создать Bedrock Box: " + exception.getMessage());
            exception.printStackTrace();
            for (UUID id : shopVillagers) {
                Entity entity = Bukkit.getEntity(id);
                if (entity != null) entity.remove();
            }
            shopVillagers.clear();
            for (Participant participant : participants.values()) {
                Player player = Bukkit.getPlayer(participant.id);
                if (player != null) participant.original.restore(player, arena);
            }
            if (arena != null) arena.restore();
            arena = null;
            participants.clear();
            for (Player player : players) player.sendMessage(ChatColor.RED + "Не удалось построить арену. Область возвращена в исходное состояние.");
        }
    }

    private List<BaseSpot> createSpots(int centerX, int centerZ, int baseY) {
        double surfaceY = baseY + arena.mineableLayers + 1;
        List<BaseSpot> spots = List.of(
                new BaseSpot(centerX - 8, centerZ - 7, BlockFace.EAST,
                        new Location(arena.world, centerX - 8.5, surfaceY, centerZ - 3.5),
                        new Location(arena.world, centerX - 8.5, surfaceY, centerZ - 1.5), centerX - 8, centerZ - 6),
                new BaseSpot(centerX + 5, centerZ - 7, BlockFace.SOUTH,
                        new Location(arena.world, centerX + 2.5, surfaceY, centerZ - 7.5),
                        new Location(arena.world, centerX + 0.5, surfaceY, centerZ - 7.5), centerX + 6, centerZ - 7),
                new BaseSpot(centerX - 1, centerZ + 6, BlockFace.WEST,
                        new Location(arena.world, centerX - 0.5, surfaceY, centerZ + 3.5),
                        new Location(arena.world, centerX - 0.5, surfaceY, centerZ + 1.5), centerX - 1, centerZ + 7));
        int turns;
        do {
            turns = new Random().nextInt(4);
        } while (turns == previousBaseRotation);
        previousBaseRotation = turns;
        final int rotation = turns;
        return spots.stream().map(spot -> rotateSpot(spot, centerX, centerZ, rotation)).toList();
    }

    private BaseSpot rotateSpot(BaseSpot spot, int centerX, int centerZ, int turns) {
        int dx = spot.bedX - centerX;
        int dz = spot.bedZ - centerZ;
        int chestDx = spot.chestX - centerX;
        int chestDz = spot.chestZ - centerZ;
        BlockFace facing = spot.facing;
        for (int i = 0; i < turns; i++) {
            int nextDx = -dz;
            dz = dx;
            dx = nextDx;
            int nextChestDx = -chestDz;
            chestDz = chestDx;
            chestDx = nextChestDx;
            facing = switch (facing) {
                case NORTH -> BlockFace.EAST;
                case EAST -> BlockFace.SOUTH;
                case SOUTH -> BlockFace.WEST;
                case WEST -> BlockFace.NORTH;
                default -> facing;
            };
        }
        return new BaseSpot(centerX + dx, centerZ + dz, facing,
                rotateLocation(spot.spawn, centerX, centerZ, turns),
                rotateLocation(spot.shop, centerX, centerZ, turns),
                centerX + chestDx, centerZ + chestDz);
    }

    private Location rotateLocation(Location location, int centerX, int centerZ, int turns) {
        double dx = location.getX() - centerX;
        double dz = location.getZ() - centerZ;
        for (int i = 0; i < turns; i++) {
            double nextDx = -dz;
            dz = dx;
            dx = nextDx;
        }
        return new Location(arena.world, centerX + dx, location.getY(), centerZ + dz,
                location.getYaw() + turns * 90f, location.getPitch());
    }

    private void preparePlayer(Player player, Participant participant) {
        player.closeInventory();
        player.setGameMode(GameMode.SURVIVAL);
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.setFireTicks(0);
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        player.getInventory().setItemInOffHand(null);
        player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 20 * 60 * 60, 0, true, false, false));
        player.getInventory().addItem(new ItemStack(Material.WOODEN_PICKAXE), new ItemStack(Material.BREAD, 8), new ItemStack(Material.COBBLESTONE, 12));
        player.sendMessage(ChatColor.AQUA + "Ночное зрение включено вместо клиентской гаммы.");
    }

    private void spawnShopVillager(Location location, int playerNumber) {
        Villager villager = (Villager) location.getWorld().spawnEntity(location, org.bukkit.entity.EntityType.VILLAGER);
        villager.setAI(false);
        villager.setInvulnerable(true);
        villager.setCollidable(false);
        villager.setCanPickupItems(false);
        villager.setProfession(Villager.Profession.TOOLSMITH);
        villager.setCustomName(ChatColor.GOLD + "Торговец игрока " + (playerNumber + 1));
        villager.setCustomNameVisible(true);
        villager.getPersistentDataContainer().set(npcKey, PersistentDataType.BYTE, (byte) 1);
        shopVillagers.add(villager.getUniqueId());
    }

    private void registerThreeByThreeRecipe() {
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, makeThreeByThreePickaxe());
        recipe.shape("EEE", "EDE", "EEE");
        recipe.setIngredient('E', Material.EMERALD);
        recipe.setIngredient('D', Material.DIAMOND_PICKAXE);
        Bukkit.addRecipe(recipe);
    }

    private void buildOffers() {
        addOffer("Дубовые доски ×16", new ItemStack(Material.OAK_PLANKS, 16), cost(Material.COBBLESTONE, 8));
        addOffer("Палки ×16", new ItemStack(Material.STICK, 16), cost(Material.COBBLESTONE, 5));
        addOffer("Каменная кирка", new ItemStack(Material.STONE_PICKAXE), cost(Material.COBBLESTONE, 20));
        addOffer("Железная кирка", new ItemStack(Material.IRON_PICKAXE), cost(Material.STONE_PICKAXE, 1), cost(Material.RAW_IRON, 8));
        addOffer("Алмазная кирка", new ItemStack(Material.DIAMOND_PICKAXE), cost(Material.IRON_PICKAXE, 1), cost(Material.DIAMOND, 3));
        addOffer("Незеритовая кирка", new ItemStack(Material.NETHERITE_PICKAXE), cost(Material.DIAMOND_PICKAXE, 1), cost(Material.NETHERITE_INGOT, 1));
        addOffer("Кирка 3×3", makeThreeByThreePickaxe(), cost(Material.DIAMOND_PICKAXE, 1), cost(Material.EMERALD, 12));
        addOffer("Кирка: эффективность I", enchantedTool(Material.STONE_PICKAXE, Enchantment.EFFICIENCY, 1, "Каменная кирка: эффективность I"), cost(Material.COBBLESTONE, 28), cost(Material.COAL, 3));
        addOffer("Кирка: эффективность II", enchantedTool(Material.IRON_PICKAXE, Enchantment.EFFICIENCY, 2, "Железная кирка: эффективность II"), cost(Material.IRON_PICKAXE, 1), cost(Material.RAW_GOLD, 4), cost(Material.RAW_IRON, 4));
        addOffer("Кирка: эффективность III", enchantedTool(Material.DIAMOND_PICKAXE, Enchantment.EFFICIENCY, 3, "Алмазная кирка: эффективность III"), cost(Material.DIAMOND_PICKAXE, 1), cost(Material.EMERALD, 8));
        addOffer("Шаблон улучшения незерита", new ItemStack(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE), cost(Material.EMERALD, 4), cost(Material.DIAMOND, 2));

        addOffer("Деревянный меч", new ItemStack(Material.WOODEN_SWORD), cost(Material.COBBLESTONE, 8));
        addOffer("Каменный меч", new ItemStack(Material.STONE_SWORD), cost(Material.COBBLESTONE, 16));
        addOffer("Железный меч", new ItemStack(Material.IRON_SWORD), cost(Material.STONE_SWORD, 1), cost(Material.RAW_IRON, 5));
        addOffer("Алмазный меч", new ItemStack(Material.DIAMOND_SWORD), cost(Material.IRON_SWORD, 1), cost(Material.DIAMOND, 2));
        addOffer("Незеритовый меч", new ItemStack(Material.NETHERITE_SWORD), cost(Material.DIAMOND_SWORD, 1), cost(Material.NETHERITE_INGOT, 1));
        addOffer("Деревянный топор", new ItemStack(Material.WOODEN_AXE), cost(Material.COBBLESTONE, 8));
        addOffer("Каменный топор", new ItemStack(Material.STONE_AXE), cost(Material.COBBLESTONE, 18));
        addOffer("Железный топор", new ItemStack(Material.IRON_AXE), cost(Material.STONE_AXE, 1), cost(Material.RAW_IRON, 6));
        addOffer("Алмазный топор", new ItemStack(Material.DIAMOND_AXE), cost(Material.IRON_AXE, 1), cost(Material.DIAMOND, 3));
        addOffer("Незеритовый топор", new ItemStack(Material.NETHERITE_AXE), cost(Material.DIAMOND_AXE, 1), cost(Material.NETHERITE_INGOT, 1));

        addArmorOffers("Кожаный", Material.LEATHER_HELMET, Material.LEATHER_CHESTPLATE, Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS, Material.COBBLESTONE, 12);
        addArmorOffers("Железный", Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS, Material.RAW_IRON, 4);
        addArmorOffers("Алмазный", Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS, Material.DIAMOND, 2);
        addArmorOffers("Незеритовый", Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE, Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS, Material.NETHERITE_INGOT, 1);

        addOffer("Яблоки ×4", new ItemStack(Material.APPLE, 4), cost(Material.COBBLESTONE, 6));
        addOffer("Стейк ×8", new ItemStack(Material.COOKED_BEEF, 8), cost(Material.COBBLESTONE, 12));
        addOffer("Золотое яблоко", new ItemStack(Material.GOLDEN_APPLE), cost(Material.GOLD_INGOT, 8), cost(Material.DIAMOND, 1));
        addOffer("Зачарованное золотое яблоко", new ItemStack(Material.ENCHANTED_GOLDEN_APPLE), cost(Material.GOLD_INGOT, 24), cost(Material.EMERALD, 12));
    }

    private void addArmorOffers(String tier, Material helmet, Material chest, Material legs, Material boots, Material currency, int amount) {
        addOffer(tier + " шлем", new ItemStack(helmet), cost(currency, amount));
        addOffer(tier + " нагрудник", new ItemStack(chest), cost(currency, amount * 2));
        addOffer(tier + " поножи", new ItemStack(legs), cost(currency, amount * 2));
        addOffer(tier + " ботинки", new ItemStack(boots), cost(currency, amount));
    }

    private void addOffer(String title, ItemStack product, Cost... costs) {
        ItemStack offered = product.clone();
        ItemMeta meta = offered.getItemMeta();
        if (meta != null && !meta.hasDisplayName()) {
            meta.setDisplayName(ChatColor.YELLOW + title);
            offered.setItemMeta(meta);
        }
        offers.add(new Offer(title, offered, List.of(costs)));
    }

    private ItemStack enchantedTool(Material type, Enchantment enchantment, int level, String title) {
        ItemStack item = new ItemStack(type);
        item.addUnsafeEnchantment(enchantment, level);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + title);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack makeThreeByThreePickaxe() {
        ItemStack item = new ItemStack(Material.DIAMOND_PICKAXE);
        item.addUnsafeEnchantment(Enchantment.EFFICIENCY, 3);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.LIGHT_PURPLE + "Кирка шахтёра 3×3");
        meta.setLore(List.of(ChatColor.GRAY + "Копает область 3×3 перед игроком.",
                ChatColor.RED + "Не ломает бедрок и кровати."));
        meta.getPersistentDataContainer().set(threeByThreeKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private Cost cost(Material material, int amount) {
        return new Cost(material, amount);
    }

    private void openShop(Player player) {
        ShopHolder holder = new ShopHolder();
        Inventory inventory = Bukkit.createInventory(holder, 54, ChatColor.DARK_GREEN + "Bedrock Box — магазин");
        holder.inventory = inventory;
        for (int i = 0; i < offers.size() && i < inventory.getSize(); i++) {
            Offer offer = offers.get(i);
            ItemStack icon = offer.product.clone();
            ItemMeta meta = icon.getItemMeta();
            meta.setDisplayName(ChatColor.GOLD + offer.title);
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Цена:");
            for (Cost cost : offer.costs) lore.add(ChatColor.YELLOW + "• " + cost.amount + " × " + russianMaterial(cost.material));
            lore.add(ChatColor.GREEN + "Нажмите, чтобы купить.");
            meta.setLore(lore);
            meta.getPersistentDataContainer().set(offerKey, PersistentDataType.INTEGER, i);
            icon.setItemMeta(meta);
            inventory.setItem(i, icon);
        }
        player.openInventory(inventory);
    }

    private void purchase(Player player, int offerIndex) {
        if (offerIndex < 0 || offerIndex >= offers.size()) return;
        Participant participant = participants.get(player.getUniqueId());
        if (participant == null || participant.eliminated) {
            player.sendMessage(ChatColor.RED + "Покупать можно только во время матча.");
            return;
        }
        Offer offer = offers.get(offerIndex);
        if (!hasAllCosts(player.getInventory(), offer.costs)) {
            player.sendMessage(ChatColor.RED + "Не хватает ресурсов для покупки: " + offer.title + ".");
            return;
        }
        consumeCosts(player.getInventory(), offer.costs);
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(offer.product.clone());
        for (ItemStack leftover : leftovers.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
        player.sendMessage(ChatColor.GREEN + "Куплено: " + offer.title + ".");
    }

    private boolean hasAllCosts(PlayerInventory inventory, List<Cost> costs) {
        ItemStack[] contents = inventory.getStorageContents();
        for (Cost cost : costs) {
            int count = 0;
            for (ItemStack item : contents) if (item != null && item.getType() == cost.material) count += item.getAmount();
            if (count < cost.amount) return false;
        }
        return true;
    }

    private void consumeCosts(PlayerInventory inventory, List<Cost> costs) {
        ItemStack[] contents = inventory.getStorageContents();
        for (Cost cost : costs) {
            int remaining = cost.amount;
            for (int slot = 0; slot < contents.length && remaining > 0; slot++) {
                ItemStack item = contents[slot];
                if (item == null || item.getType() != cost.material) continue;
                int consumed = Math.min(remaining, item.getAmount());
                remaining -= consumed;
                int left = item.getAmount() - consumed;
                if (left == 0) contents[slot] = null;
                else item.setAmount(left);
            }
        }
        inventory.setStorageContents(contents);
    }

    private String russianMaterial(Material material) {
        return switch (material) {
            case COBBLESTONE -> "Булыжник";
            case COAL -> "Уголь";
            case RAW_IRON -> "Сырое железо";
            case RAW_GOLD -> "Самородное золото";
            case GOLD_INGOT -> "Золотой слиток";
            case RAW_COPPER -> "Сырая медь";
            case DIAMOND -> "Алмаз";
            case EMERALD -> "Изумруд";
            case LAPIS_LAZULI -> "Лазурит";
            case REDSTONE -> "Редстоун";
            case NETHERITE_INGOT -> "Незеритовый слиток";
            case STONE_PICKAXE -> "Каменная кирка";
            case IRON_PICKAXE -> "Железная кирка";
            case DIAMOND_PICKAXE -> "Алмазная кирка";
            case WOODEN_SWORD -> "Деревянный меч";
            case STONE_SWORD -> "Каменный меч";
            case IRON_SWORD -> "Железный меч";
            case DIAMOND_SWORD -> "Алмазный меч";
            case STONE_AXE -> "Каменный топор";
            case IRON_AXE -> "Железный топор";
            case DIAMOND_AXE -> "Алмазный топор";
            default -> material.name().toLowerCase().replace('_', ' ');
        };
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBedrockBoxBreak(BlockBreakEvent event) {
        if (arena == null || !isParticipant(event.getPlayer())) return;
        Block block = event.getBlock();
        if (!arena.contains(block.getLocation())) return;
        BlockKey key = BlockKey.of(block);
        if (extraBreakGuard.contains(key)) return;
        if (!arena.isInterior(block.getLocation()) || block.getType() == Material.BEDROCK) {
            event.setCancelled(true);
            return;
        }
        UUID chestOwner = arena.chestOwners.get(key);
        if (chestOwner != null) {
            event.setCancelled(true);
            if (!chestOwner.equals(event.getPlayer().getUniqueId())) {
                event.getPlayer().sendMessage(ChatColor.RED + "Этот сундук принадлежит другому игроку.");
            }
            return;
        }
        UUID owner = arena.bedOwners.get(key);
        if (owner != null) {
            event.setCancelled(true);
            Participant breaker = participants.get(event.getPlayer().getUniqueId());
            if (owner.equals(event.getPlayer().getUniqueId())) {
                event.getPlayer().sendMessage(ChatColor.RED + "Нельзя сломать собственную кровать.");
                return;
            }
            BedInfo bed = arena.beds.get(owner);
            if (bed == null || !bed.alive) return;
            bed.alive = false;
            arena.bedOwners.remove(BlockKey.of(bed.foot));
            arena.bedOwners.remove(BlockKey.of(bed.head));
            bed.foot.setType(Material.AIR, false);
            bed.head.setType(Material.AIR, false);
            String ownerName = Bukkit.getOfflinePlayer(owner).getName();
            String name = ownerName == null ? "игрока" : ownerName;
            Bukkit.broadcastMessage(ChatColor.RED + event.getPlayer().getName() + " сломал кровать " + name + "!");
            return;
        }
        ItemStack tool = event.getPlayer().getInventory().getItemInMainHand();
        if (isThreeByThree(tool)) breakAdjacentBlocks(event.getPlayer(), block, tool);
    }

    private void breakAdjacentBlocks(Player player, Block center, ItemStack tool) {
        float pitch = player.getLocation().getPitch();
        float yaw = player.getLocation().getYaw();
        List<Vector> offsets = new ArrayList<>();
        if (Math.abs(pitch) > 55f) {
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                if (dx != 0 || dz != 0) offsets.add(new Vector(dx, 0, dz));
        } else {
            float normalizedYaw = (yaw % 360 + 360) % 360;
            boolean lookingEastWest = (normalizedYaw >= 45 && normalizedYaw < 135)
                    || (normalizedYaw >= 225 && normalizedYaw < 315);
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                if (a == 0 && b == 0) continue;
                offsets.add(lookingEastWest ? new Vector(0, a, b) : new Vector(a, b, 0));
            }
        }
        for (Vector offset : offsets) {
            Block target = center.getRelative(offset.getBlockX(), offset.getBlockY(), offset.getBlockZ());
            if (!arena.isInterior(target.getLocation()) || target.getType().isAir() || target.getType() == Material.BEDROCK
                    || Tag.BEDS.isTagged(target.getType()) || arena.bedOwners.containsKey(BlockKey.of(target))
                    || arena.chestOwners.containsKey(BlockKey.of(target))) continue;
            BlockKey key = BlockKey.of(target);
            extraBreakGuard.add(key);
            BlockBreakEvent extraEvent = new BlockBreakEvent(target, player);
            Bukkit.getPluginManager().callEvent(extraEvent);
            extraBreakGuard.remove(key);
            if (extraEvent.isCancelled()) continue;
            Collection<ItemStack> drops = target.getDrops(tool, player);
            target.setType(Material.AIR, false);
            if (extraEvent.isDropItems()) {
                for (ItemStack drop : drops) target.getWorld().dropItemNaturally(target.getLocation(), drop);
            }
            if (extraEvent.getExpToDrop() > 0) player.giveExp(extraEvent.getExpToDrop());
        }
    }

    private boolean isThreeByThree(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(threeByThreeKey, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (arena == null || !isParticipant(event.getPlayer()) || !arena.contains(event.getBlock().getLocation())) return;
        if (!arena.isInterior(event.getBlock().getLocation()) || Tag.BEDS.isTagged(event.getBlockPlaced().getType())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (arena == null) return;
        if (arena.contains(event.getBlock().getLocation())
                || event.getBlocks().stream().anyMatch(block -> arena.contains(block.getLocation()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (arena == null) return;
        if (arena.contains(event.getBlock().getLocation())
                || event.getBlocks().stream().anyMatch(block -> arena.contains(block.getLocation()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (arena == null || !isParticipant(event.getPlayer()) || internalTeleports.contains(event.getPlayer().getUniqueId())) return;
        Location to = event.getTo();
        if (to == null || arena.contains(to)) return;
        event.setTo(arena.clamp(to));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (arena == null || !arena.contains(event.getLocation())) return;
        if (!(event.getEntity() instanceof Villager) || event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (shopVillagers.contains(event.getEntity().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (shopVillagers.contains(event.getRightClicked().getUniqueId())) {
            event.setCancelled(true);
            if (isParticipant(event.getPlayer())) openShop(event.getPlayer());
            else event.getPlayer().sendMessage(ChatColor.RED + "Магазин доступен только во время матча.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChestOpen(InventoryOpenEvent event) {
        if (arena == null) return;
        Location location = event.getInventory().getLocation();
        if (location == null || location.getWorld() == null || !location.getWorld().equals(arena.world)) return;
        UUID owner = arena.chestOwners.get(BlockKey.of(arena.world.getBlockAt(location)));
        if (owner == null) return;
        if (!(event.getPlayer() instanceof Player player) || !owner.equals(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        Participant participant = participants.get(owner);
        if (participant == null || participant.eliminated) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ShopHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        Integer index = clicked.getItemMeta().getPersistentDataContainer().get(offerKey, PersistentDataType.INTEGER);
        if (index != null) purchase(player, index);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ShopHolder) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Participant participant = participants.get(event.getEntity().getUniqueId());
        if (participant == null || arena == null) return;
        event.setKeepInventory(true);
        event.setKeepLevel(true);
        event.getDrops().clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (participant == null || arena == null || participant.base == null) return;
        if (participant.base.alive) {
            event.setRespawnLocation(participant.base.spawn);
            Bukkit.getScheduler().runTask(this, () -> {
                if (arena != null && participants.containsKey(event.getPlayer().getUniqueId())) {
                    event.getPlayer().setGameMode(GameMode.SURVIVAL);
                    event.getPlayer().sendMessage(ChatColor.GREEN + "Ваша кровать цела — вы возродились.");
                }
            });
        } else {
            event.setRespawnLocation(arena.spectatorSpawn());
            participant.eliminated = true;
            Bukkit.getScheduler().runTask(this, () -> {
                if (arena != null && participants.containsKey(event.getPlayer().getUniqueId())) {
                    event.getPlayer().setGameMode(GameMode.SPECTATOR);
                    event.getPlayer().sendMessage(ChatColor.RED + "Кровать уничтожена: вы выбыли и стали зрителем.");
                    checkWinner();
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplosion(EntityExplodeEvent event) {
        if (arena != null && arena.contains(event.getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) {
        if (arena != null && arena.contains(event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (queue.remove(id)) broadcastQueue();
        Participant participant = participants.get(id);
        if (participant != null) {
            participant.eliminated = true;
            checkWinner();
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        PlayerState restore = pendingRestore.remove(id);
        if (restore != null && arena == null) Bukkit.getScheduler().runTask(this, () -> restore.restore(event.getPlayer(), null));
    }

    private void checkWinner() {
        if (arena == null || ending) return;
        List<Participant> survivors = participants.values().stream().filter(p -> !p.eliminated && Bukkit.getPlayer(p.id) != null).toList();
        if (survivors.size() > 1) return;
        String winner = survivors.isEmpty() ? null : Bukkit.getOfflinePlayer(survivors.get(0).id).getName();
        endGame(winner, true);
    }

    private void endGame(String winner, boolean announce) {
        if (arena == null || ending) return;
        ending = true;
        GameArena finishedArena = arena;
        List<Player> finishedPlayers = new ArrayList<>();
        if (announce) {
            if (winner == null) Bukkit.broadcastMessage(ChatColor.YELLOW + "Матч Bedrock Box завершился без победителя.");
            else Bukkit.broadcastMessage(ChatColor.GOLD + "Победитель Bedrock Box: " + winner + "!");
        }
        for (UUID id : shopVillagers) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) entity.remove();
        }
        shopVillagers.clear();
        for (Participant participant : participants.values()) {
            Player player = Bukkit.getPlayer(participant.id);
            if (player == null) pendingRestore.put(participant.id, participant.original);
            else {
                if (announce) finishedPlayers.add(player);
                player.closeInventory();
                participant.original.restore(player, finishedArena);
            }
        }
        finishedArena.restore();
        participants.clear();
        arena = null;
        ending = false;
        if (announce) {
            Component result = winner == null
                    ? Component.text("Матч завершён без победителя. ", NamedTextColor.YELLOW)
                    : Component.text("Матч завершён. Победитель: " + winner + ". ", NamedTextColor.GOLD);
            Component replay = Component.text("[СЫГРАТЬ ЕЩЁ РАЗ]", NamedTextColor.GREEN)
                    .clickEvent(ClickEvent.runCommand("/bedrockor"));
            for (Player player : finishedPlayers) {
                player.sendMessage(result.append(Component.text("Нажмите или введите ", NamedTextColor.GRAY))
                        .append(replay));
            }
        }
    }

    private boolean isParticipant(Player player) {
        return participants.containsKey(player.getUniqueId());
    }

    private void teleportInternally(Player player, Location location) {
        internalTeleports.add(player.getUniqueId());
        player.teleport(location);
        internalTeleports.remove(player.getUniqueId());
    }

    private final class GameArena {
        private final World world;
        private final int minX;
        private final int minZ;
        private final int baseY;
        private final int size;
        private final int height;
        private final int mineableLayers;
        private final boolean restoreArea;
        private final List<BlockState> originalBlocks = new ArrayList<>();
        private final Map<UUID, BedInfo> beds = new HashMap<>();
        private final Map<BlockKey, UUID> bedOwners = new HashMap<>();
        private final Map<BlockKey, UUID> chestOwners = new HashMap<>();

        private GameArena(World world, int minX, int minZ, int baseY, int size, int height, int mineableLayers, boolean restoreArea) {
            this.world = world;
            this.minX = minX;
            this.minZ = minZ;
            this.baseY = baseY;
            this.size = size;
            this.height = height;
            this.mineableLayers = mineableLayers;
            this.restoreArea = restoreArea;
        }

        private void build() {
            int maxX = minX + size - 1;
            int maxZ = minZ + size - 1;
            int maxY = baseY + height - 1;
            int chunkMinX = minX >> 4;
            int chunkMaxX = maxX >> 4;
            int chunkMinZ = minZ >> 4;
            int chunkMaxZ = maxZ >> 4;
            for (int cx = chunkMinX; cx <= chunkMaxX; cx++) for (int cz = chunkMinZ; cz <= chunkMaxZ; cz++) world.getChunkAt(cx, cz).load();

            for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++)
                for (int y = baseY; y <= maxY; y++) originalBlocks.add(world.getBlockAt(x, y, z).getState());

            for (Entity entity : world.getNearbyEntities(new Location(world, minX, baseY, minZ), size, height, size)) {
                if (!(entity instanceof Player)) entity.remove();
            }

            Random random = new Random();
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    world.getBlockAt(x, baseY, z).setType(Material.BEDROCK, false);
                    world.getBlockAt(x, maxY, z).setType(Material.BEDROCK, false);
                    for (int y = baseY + 1; y < maxY; y++) {
                        boolean wall = x == minX || x == maxX || z == minZ || z == maxZ;
                        Block block = world.getBlockAt(x, y, z);
                        if (wall) block.setType(Material.BEDROCK, false);
                        else if (y <= baseY + mineableLayers) block.setType(randomOre(y, random), false);
                        else block.setType(Material.AIR, false);
                    }
                }
            }
            int interiorMinX = minX + 1;
            int interiorMaxX = maxX - 1;
            int interiorMinZ = minZ + 1;
            int interiorMaxZ = maxZ - 1;
            for (int x = interiorMinX + 1; x < interiorMaxX; x += 4) {
                for (int z = interiorMinZ + 1; z < interiorMaxZ; z += 4) {
                    world.getBlockAt(x, maxY - 1, z).setType(Material.GLOWSTONE, false);
                }
            }
            int workbenchY = baseY + mineableLayers;
            world.getBlockAt((minX + maxX) / 2, workbenchY, (minZ + maxZ) / 2).setType(Material.CRAFTING_TABLE, false);
            world.getBlockAt((minX + maxX) / 2 + 1, workbenchY, (minZ + maxZ) / 2).setType(Material.FURNACE, false);
            world.getBlockAt((minX + maxX) / 2 - 1, workbenchY, (minZ + maxZ) / 2).setType(Material.CRAFTING_TABLE, false);
            world.getBlockAt((minX + maxX) / 2, workbenchY, (minZ + maxZ) / 2 + 1).setType(Material.SMITHING_TABLE, false);
        }

        private Material randomOre(int y, Random random) {
            int depth = y - baseY;
            double roll = random.nextDouble();
            if (depth <= 2) {
                if (roll < 0.008) return Material.DEEPSLATE_DIAMOND_ORE;
                if (roll < 0.026) return Material.DEEPSLATE_REDSTONE_ORE;
                if (roll < 0.038) return Material.DEEPSLATE_LAPIS_ORE;
                if (roll < 0.040) return Material.ANCIENT_DEBRIS;
                if (roll < 0.065) return Material.DEEPSLATE_IRON_ORE;
            } else if (depth <= 5) {
                if (roll < 0.018) return Material.IRON_ORE;
                if (roll < 0.031) return Material.COPPER_ORE;
                if (roll < 0.038) return Material.GOLD_ORE;
                if (roll < 0.046) return Material.REDSTONE_ORE;
                if (roll < 0.052) return Material.LAPIS_ORE;
                if (roll < 0.054) return Material.EMERALD_ORE;
            } else {
                if (roll < 0.030) return Material.COAL_ORE;
                if (roll < 0.046) return Material.COPPER_ORE;
                if (roll < 0.060) return Material.IRON_ORE;
            }
            return Material.COBBLESTONE;
        }

        private BedInfo placeBed(UUID owner, Material color, BaseSpot spot) {
            Block foot = world.getBlockAt(spot.bedX, baseY + mineableLayers + 1, spot.bedZ);
            Block head = foot.getRelative(spot.facing);
            BlockData footData = color.createBlockData();
            Bed footBed = (Bed) footData;
            footBed.setFacing(spot.facing);
            footBed.setPart(Bed.Part.FOOT);
            Bed headBed = (Bed) footData.clone();
            headBed.setPart(Bed.Part.HEAD);
            foot.setBlockData(footBed, false);
            head.setBlockData(headBed, false);
            Block chest = world.getBlockAt(spot.chestX, baseY + mineableLayers, spot.chestZ);
            chest.setType(Material.CHEST, false);
            BedInfo info = new BedInfo(owner, color, foot, head, chest,
                    spot.spawn, spot.shop);
            beds.put(owner, info);
            bedOwners.put(BlockKey.of(foot), owner);
            bedOwners.put(BlockKey.of(head), owner);
            chestOwners.put(BlockKey.of(chest), owner);
            return info;
        }

        private boolean contains(Location location) {
            return location.getWorld() != null && location.getWorld().equals(world)
                    && location.getBlockX() >= minX && location.getBlockX() < minX + size
                    && location.getBlockZ() >= minZ && location.getBlockZ() < minZ + size
                    && location.getBlockY() >= baseY && location.getBlockY() < baseY + height;
        }

        private boolean isInterior(Location location) {
            return contains(location) && location.getBlockX() > minX && location.getBlockX() < minX + size - 1
                    && location.getBlockZ() > minZ && location.getBlockZ() < minZ + size - 1
                    && location.getBlockY() > baseY && location.getBlockY() < baseY + height - 1;
        }

        private Location clamp(Location location) {
            double x = Math.max(minX + 1.5, Math.min(minX + size - 1.5, location.getX()));
            double z = Math.max(minZ + 1.5, Math.min(minZ + size - 1.5, location.getZ()));
            double y = Math.max(baseY + 1.1, Math.min(baseY + height - 2.0, location.getY()));
            return new Location(world, x, y, z, location.getYaw(), location.getPitch());
        }

        private Location spectatorSpawn() {
            return new Location(world, minX + size / 2.0, baseY + mineableLayers + 2, minZ + size / 2.0);
        }

        private void restore() {
            if (!restoreArea) return;
            for (int i = originalBlocks.size() - 1; i >= 0; i--) originalBlocks.get(i).update(true, false);
            originalBlocks.clear();
        }
    }

    private record BaseSpot(int bedX, int bedZ, BlockFace facing, Location spawn, Location shop, int chestX, int chestZ) { }
    private record Cost(Material material, int amount) { }
    private record Offer(String title, ItemStack product, List<Cost> costs) { }
    private record BlockKey(int x, int y, int z) {
        private static BlockKey of(Block block) { return new BlockKey(block.getX(), block.getY(), block.getZ()); }
    }

    private static final class BedInfo {
        private final UUID owner;
        private final Material color;
        private final Block foot;
        private final Block head;
        private final Block chest;
        private final Location spawn;
        private final Location shop;
        private boolean alive = true;
        private BedInfo(UUID owner, Material color, Block foot, Block head, Block chest, Location spawn, Location shop) {
            this.owner = owner;
            this.color = color;
            this.foot = foot;
            this.head = head;
            this.chest = chest;
            this.spawn = spawn;
            this.shop = shop;
        }
    }

    private static final class Participant {
        private final UUID id;
        private final PlayerState original;
        private final int number;
        private BedInfo base;
        private boolean eliminated;
        private Participant(UUID id, PlayerState original, int number) {
            this.id = id;
            this.original = original;
            this.number = number;
        }
    }

    private static final class ShopHolder implements InventoryHolder {
        private Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    private static final class PlayerState {
        private final Location location;
        private final GameMode gameMode;
        private final ItemStack[] storage;
        private final ItemStack[] armor;
        private final ItemStack offhand;
        private final int food;
        private final float saturation;
        private final double health;
        private final int level;
        private final float experience;
        private final int totalExperience;
        private final boolean allowFlight;
        private final boolean flying;
        private final Collection<PotionEffect> effects;

        private PlayerState(Player player) {
            location = player.getLocation().clone();
            gameMode = player.getGameMode();
            storage = cloneItems(player.getInventory().getStorageContents());
            armor = cloneItems(player.getInventory().getArmorContents());
            offhand = player.getInventory().getItemInOffHand() == null ? null : player.getInventory().getItemInOffHand().clone();
            food = player.getFoodLevel();
            saturation = player.getSaturation();
            health = player.getHealth();
            level = player.getLevel();
            experience = player.getExp();
            totalExperience = player.getTotalExperience();
            allowFlight = player.getAllowFlight();
            flying = player.isFlying();
            effects = new ArrayList<>(player.getActivePotionEffects());
        }

        private static PlayerState capture(Player player) { return new PlayerState(player); }

        private void restore(Player player, GameArena oldArena) {
            player.setGameMode(gameMode);
            player.setFlying(false);
            player.setAllowFlight(allowFlight);
            player.getInventory().setStorageContents(cloneItems(storage));
            player.getInventory().setArmorContents(cloneItems(armor));
            player.getInventory().setItemInOffHand(offhand == null ? null : offhand.clone());
            player.setFoodLevel(food);
            player.setSaturation(saturation);
            player.setLevel(level);
            player.setExp(experience);
            player.setTotalExperience(totalExperience);
            for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
            for (PotionEffect effect : effects) player.addPotionEffect(effect);
            double maxHealth = player.getMaxHealth();
            player.setHealth(Math.max(1.0, Math.min(health, maxHealth)));
            if (allowFlight && flying) player.setFlying(true);
            Location returnTo = location;
            if (oldArena != null) {
                oldArenaPluginTeleport(player, returnTo);
            } else {
                player.teleport(returnTo);
            }
        }

        private static void oldArenaPluginTeleport(Player player, Location target) {
            org.bukkit.plugin.Plugin plugin = Bukkit.getPluginManager().getPlugin("BedrockBox");
            if (plugin instanceof BedrockBoxPlugin bedrockBox) bedrockBox.teleportInternally(player, target);
            else player.teleport(target);
        }

        private static ItemStack[] cloneItems(ItemStack[] items) {
            if (items == null) return new ItemStack[0];
            ItemStack[] copy = new ItemStack[items.length];
            for (int i = 0; i < items.length; i++) copy[i] = items[i] == null ? null : items[i].clone();
            return copy;
        }
    }
}
