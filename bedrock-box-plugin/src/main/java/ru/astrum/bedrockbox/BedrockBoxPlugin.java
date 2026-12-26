package ru.astrum.bedrockbox;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Objects;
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
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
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
import org.bukkit.event.entity.EntityDamageByEntityEvent;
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
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.bukkit.scoreboard.NameTagVisibility;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import org.bukkit.block.BlockFace;

public final class BedrockBoxPlugin extends org.bukkit.plugin.java.JavaPlugin implements Listener, TabCompleter {
    private static final int MAX_TEAMS = 3;
    private static final int TEAM_CAPACITY = 2;
    private static final List<TeamInfo> GAME_TEAMS = List.of(
            new TeamInfo(0, "red", "Красная", ChatColor.RED, Material.RED_BED, Material.RED_WOOL),
            new TeamInfo(1, "blue", "Синяя", ChatColor.BLUE, Material.BLUE_BED, Material.BLUE_WOOL),
            new TeamInfo(2, "green", "Зелёная", ChatColor.GREEN, Material.GREEN_BED, Material.LIME_WOOL));

    private final LinkedHashMap<UUID, Integer> queue = new LinkedHashMap<>();
    private final Map<UUID, Participant> participants = new HashMap<>();
    private final Map<UUID, PlayerState> pendingRestore = new HashMap<>();
    private final Set<UUID> shopVillagers = new HashSet<>();
    private final Set<UUID> internalTeleports = new HashSet<>();
    private final Set<BlockKey> extraBreakGuard = new HashSet<>();
    private final List<Offer> offers = new ArrayList<>();
    private NamespacedKey npcKey;
    private NamespacedKey offerKey;
    private NamespacedKey threeByThreeKey;
    private NamespacedKey teamKey;
    private final Map<UUID, Scoreboard> teamScoreboards = new HashMap<>();
    private int targetPlayerCount = 3;
    private GameArena arena;
    private boolean ending;
    private int previousBaseRotation = -1;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        npcKey = new NamespacedKey(this, "shop_villager");
        offerKey = new NamespacedKey(this, "shop_offer");
        threeByThreeKey = new NamespacedKey(this, "three_by_three_pickaxe");
        teamKey = new NamespacedKey(this, "team_choice");
        buildOffers();
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("bedrockor").setExecutor(this);
        getCommand("bedrockor").setTabCompleter(this);
        Bukkit.getScheduler().runTaskTimer(this, this::checkWinner, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, this::updateTeamVisibility, 10L, 10L);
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
        if (args.length > 0 && args[0].equalsIgnoreCase("p")) {
            if (args.length != 2 || (!args[1].equals("2") && !args[1].equals("3"))) {
                sender.sendMessage(ChatColor.YELLOW + "Использование: /bedrockor p <2|3>");
                return true;
            }
            if (arena != null || !queue.isEmpty()) {
                sender.sendMessage(ChatColor.RED + "Режим игроков можно менять только при пустой очереди.");
                return true;
            }
            targetPlayerCount = Integer.parseInt(args[1]);
            Bukkit.broadcastMessage(ChatColor.AQUA + "Bedrock Box: выбран режим на " + targetPlayerCount + " игроков. Команды: /bedrockor");
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Команды выбора команды нужно выполнять в игре; режим можно задать /bedrockor p 2 или /bedrockor p 3.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("leave")) {
            if (queue.remove(player.getUniqueId()) != null) {
                player.sendMessage(ChatColor.YELLOW + "Вы вышли из очереди Bedrock Box.");
                broadcastQueue();
            } else if (participants.containsKey(player.getUniqueId())) {
                player.sendMessage(ChatColor.RED + "Во время матча выйти можно только через смерть или выход с сервера.");
            } else {
                player.sendMessage(ChatColor.YELLOW + "Вы не состоите в очереди.");
            }
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("team")) {
            if (args.length == 1) openTeamMenu(player);
            else {
                TeamInfo team = TeamInfo.fromName(args[1]);
                if (team == null) player.sendMessage(ChatColor.RED + "Команда не найдена. Выберите red, blue или green.");
                else selectTeam(player, team);
            }
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("join")) {
            openTeamMenu(player);
            return true;
        }
        player.sendMessage(ChatColor.YELLOW + "Подсказка: /bedrockor — выбор команды; /bedrockor p 2|3 — режим; /bedrockor leave — выйти.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("team", "p", "leave", "stop", "join").stream()
                .filter(value -> value.startsWith(args[0].toLowerCase())).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("p")) return List.of("2", "3");
        if (args.length == 2 && args[0].equalsIgnoreCase("team")) return GAME_TEAMS.stream().map(team -> team.key).toList();
        return List.of();
    }

    private void openTeamMenu(Player player) {
        if (arena != null) {
            player.sendMessage(ChatColor.RED + "Матч уже идёт. Дождитесь следующего раунда.");
            return;
        }
        TeamMenuHolder holder = new TeamMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, 9, ChatColor.DARK_AQUA + "Выберите команду");
        holder.inventory = inventory;
        int[] slots = {2, 4, 6};
        for (int i = 0; i < GAME_TEAMS.size(); i++) {
            TeamInfo team = GAME_TEAMS.get(i);
            long count = queue.values().stream().filter(value -> value == team.id).count();
            if (Objects.equals(queue.get(player.getUniqueId()), team.id)) count--;
            ItemStack icon = new ItemStack(team.wool);
            ItemMeta meta = icon.getItemMeta();
            meta.setDisplayName(team.color + team.displayName + ChatColor.GRAY + " (" + count + "/" + TEAM_CAPACITY + ")");
            meta.setLore(List.of(ChatColor.YELLOW + "Нажмите, чтобы войти или сменить команду.",
                    ChatColor.GRAY + "Игроков в матче: " + queue.size() + "/" + targetPlayerCount));
            meta.getPersistentDataContainer().set(teamKey, PersistentDataType.INTEGER, team.id);
            icon.setItemMeta(meta);
            inventory.setItem(slots[i], icon);
        }
        player.openInventory(inventory);
        player.sendMessage(ChatColor.GRAY + "Команда вмещает до 2 игроков; матч начнётся, когда наберётся выбранное число игроков и будут заняты хотя бы две команды.");
    }

    private void selectTeam(Player player, TeamInfo team) {
        if (arena != null) {
            player.sendMessage(ChatColor.RED + "Матч уже идёт.");
            return;
        }
        UUID id = player.getUniqueId();
        Integer oldTeam = queue.get(id);
        if (oldTeam == null && queue.size() >= targetPlayerCount) {
            player.sendMessage(ChatColor.RED + "Набор уже заполнен. Изменить команду может игрок, уже стоящий в очереди.");
            return;
        }
        long teamCount = queue.values().stream().filter(value -> value == team.id).count();
        if (Objects.equals(oldTeam, team.id)) teamCount--;
        if (teamCount >= TEAM_CAPACITY) {
            player.sendMessage(ChatColor.RED + team.displayName + " команда уже заполнена (2/2).");
            return;
        }
        queue.put(id, team.id);
        player.closeInventory();
        player.sendMessage(team.color + "Вы выбрали команду " + team.displayName + ".");
        broadcastQueue();
        tryStartQueuedMatch();
    }

    private void tryStartQueuedMatch() {
        if (queue.size() != targetPlayerCount) return;
        long occupiedTeams = queue.values().stream().distinct().count();
        if (occupiedTeams < 2) {
            for (UUID id : queue.keySet()) {
                Player player = Bukkit.getPlayer(id);
                if (player != null) player.sendMessage(ChatColor.RED + "Для старта нужен соперник в другой команде. Откройте /bedrockor и смените команду.");
            }
            return;
        }
        startGame();
    }

    private void broadcastQueue() {
        StringBuilder counts = new StringBuilder();
        for (TeamInfo team : GAME_TEAMS) {
            long count = queue.values().stream().filter(value -> value == team.id).count();
            if (counts.length() > 0) counts.append(ChatColor.DARK_GRAY).append(" | ");
            counts.append(team.color).append(team.displayName).append(" ").append(count).append("/").append(TEAM_CAPACITY);
        }
        String message = ChatColor.GOLD + "Bedrock Box: " + ChatColor.YELLOW + queue.size() + "/" + targetPlayerCount
                + ChatColor.GRAY + " игроков — " + counts + ChatColor.GRAY + ". /bedrockor team — сменить команду; /bedrockor leave — выйти.";
        for (UUID id : queue.keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.sendMessage(message);
        }
    }

    private void startGame() {
        queue.entrySet().removeIf(entry -> Bukkit.getPlayer(entry.getKey()) == null);
        if (queue.size() != targetPlayerCount || queue.values().stream().distinct().count() < 2) return;

        Map<Integer, List<Player>> rosters = new LinkedHashMap<>();
        List<Player> players = new ArrayList<>();
        for (Map.Entry<UUID, Integer> entry : queue.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) continue;
            players.add(player);
            rosters.computeIfAbsent(entry.getValue(), ignored -> new ArrayList<>()).add(player);
        }
        if (players.size() != targetPlayerCount) {
            broadcastQueue();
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
            List<BaseSpot> spots = createSpots(centerX, centerZ, baseY);
            for (TeamInfo team : GAME_TEAMS) {
                List<Player> teammates = rosters.get(team.id);
                if (teammates == null || teammates.isEmpty()) continue;
                BaseSpot baseSpot = spots.get(team.id);
                BedInfo bed = arena.placeBed(team.id, team.bed, baseSpot.first);
                spawnShopVillager(baseSpot.shop, team.id);
                for (int memberIndex = 0; memberIndex < teammates.size(); memberIndex++) {
                    Player player = teammates.get(memberIndex);
                    PlayerSpot playerSpot = memberIndex == 0 ? baseSpot.first : baseSpot.second;
                    PlayerState original = PlayerState.capture(player);
                    Participant participant = new Participant(player.getUniqueId(), original, team.id);
                    participant.base = bed;
                    participant.spawn = playerSpot.spawn;
                    participants.put(player.getUniqueId(), participant);
                    preparePlayer(player, participant);
                    teleportInternally(player, participant.spawn);
                    player.sendMessage(team.color + "Вы в команде " + team.displayName + ". Кровать и сундук общие для команды.");
                }
            }
            queue.clear();
            setupTeamScoreboards();
            for (Player player : players) player.sendMessage(ChatColor.GREEN + "Матч начался! Защищайте общую цветную кровать команды.");
            Bukkit.broadcastMessage(ChatColor.DARK_AQUA + "Bedrock Box начался: " + targetPlayerCount + " игроков, " + rosters.size() + " команд.");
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
            teamScoreboards.clear();
            if (arena != null) arena.restore();
            arena = null;
            participants.clear();
            Bukkit.broadcastMessage(ChatColor.RED + "Bedrock Box не смог запуститься; игроки возвращены. Проверьте логи сервера.");
        }
    }

    private List<BaseSpot> createSpots(int centerX, int centerZ, int baseY) {
        double surfaceY = baseY + arena.mineableLayers + 1;
        List<BaseSpot> bases = List.of(
                new BaseSpot(
                        new PlayerSpot(centerX - 8, centerZ - 7, BlockFace.EAST,
                                new Location(arena.world, centerX - 8.5, surfaceY, centerZ - 3.5), centerX - 8, centerZ - 6),
                        new PlayerSpot(centerX - 5, centerZ - 7, BlockFace.EAST,
                                new Location(arena.world, centerX - 5.5, surfaceY, centerZ - 3.5), centerX - 5, centerZ - 6),
                        new Location(arena.world, centerX - 8.5, surfaceY, centerZ - 1.5)),
                new BaseSpot(
                        new PlayerSpot(centerX + 5, centerZ - 7, BlockFace.SOUTH,
                                new Location(arena.world, centerX + 2.5, surfaceY, centerZ - 7.5), centerX + 6, centerZ - 7),
                        new PlayerSpot(centerX + 5, centerZ - 4, BlockFace.SOUTH,
                                new Location(arena.world, centerX + 2.5, surfaceY, centerZ - 4.5), centerX + 6, centerZ - 4),
                        new Location(arena.world, centerX + 0.5, surfaceY, centerZ - 7.5)),
                new BaseSpot(
                        new PlayerSpot(centerX - 1, centerZ + 6, BlockFace.WEST,
                                new Location(arena.world, centerX - 0.5, surfaceY, centerZ + 3.5), centerX - 1, centerZ + 7),
                        new PlayerSpot(centerX + 2, centerZ + 6, BlockFace.WEST,
                                new Location(arena.world, centerX + 2.5, surfaceY, centerZ + 3.5), centerX + 2, centerZ + 7),
                        new Location(arena.world, centerX - 0.5, surfaceY, centerZ + 1.5)));
        int turns;
        do {
            turns = new Random().nextInt(4);
        } while (turns == previousBaseRotation);
        previousBaseRotation = turns;
        final int rotation = turns;
        return bases.stream().map(base -> rotateSpot(base, centerX, centerZ, rotation)).toList();
    }

    private BaseSpot rotateSpot(BaseSpot base, int centerX, int centerZ, int turns) {
        return new BaseSpot(rotatePlayerSpot(base.first, centerX, centerZ, turns),
                rotatePlayerSpot(base.second, centerX, centerZ, turns),
                rotateLocation(base.shop, centerX, centerZ, turns));
    }

    private PlayerSpot rotatePlayerSpot(PlayerSpot spot, int centerX, int centerZ, int turns) {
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
        return new PlayerSpot(centerX + dx, centerZ + dz, facing,
                rotateLocation(spot.spawn, centerX, centerZ, turns),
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

    private void spawnShopVillager(Location location, int teamId) {
        Villager villager = (Villager) location.getWorld().spawnEntity(location, org.bukkit.entity.EntityType.VILLAGER);
        villager.setAI(false);
        villager.setInvulnerable(true);
        villager.setCollidable(false);
        villager.setCanPickupItems(false);
        villager.setProfession(Villager.Profession.TOOLSMITH);
        TeamInfo team = TeamInfo.byId(teamId);
        villager.setCustomName(ChatColor.GOLD + "Торговец команды " + (team == null ? "" : team.displayName));
        villager.setCustomNameVisible(true);
        villager.getPersistentDataContainer().set(npcKey, PersistentDataType.BYTE, (byte) 1);
        shopVillagers.add(villager.getUniqueId());
    }

    private void buildOffers() {
        addOffer("Каменная кирка", new ItemStack(Material.STONE_PICKAXE), cost(Material.COBBLESTONE, 20));
        addOffer("Железная кирка", new ItemStack(Material.IRON_PICKAXE), cost(Material.STONE_PICKAXE, 1), cost(Material.RAW_IRON, 8));
        addOffer("Алмазная кирка", new ItemStack(Material.DIAMOND_PICKAXE), cost(Material.IRON_PICKAXE, 1), cost(Material.DIAMOND, 3));
        addOffer("Незеритовая кирка", new ItemStack(Material.NETHERITE_PICKAXE), cost(Material.DIAMOND_PICKAXE, 1), cost(Material.NETHERITE_INGOT, 1));
        addOffer("Кирка 3×3", makeThreeByThreePickaxe(), cost(Material.DIAMOND_PICKAXE, 1), cost(Material.EMERALD, 12));
        addOffer("Кирка: эффективность I", enchantedTool(Material.STONE_PICKAXE, Enchantment.EFFICIENCY, 1, "Каменная кирка: эффективность I"), cost(Material.COBBLESTONE, 28), cost(Material.COAL, 3));
        addOffer("Кирка: эффективность II", enchantedTool(Material.IRON_PICKAXE, Enchantment.EFFICIENCY, 2, "Железная кирка: эффективность II"), cost(Material.IRON_PICKAXE, 1), cost(Material.RAW_GOLD, 4), cost(Material.RAW_IRON, 4));
        addOffer("Кирка: эффективность III", enchantedTool(Material.DIAMOND_PICKAXE, Enchantment.EFFICIENCY, 3, "Алмазная кирка: эффективность III"), cost(Material.DIAMOND_PICKAXE, 1), cost(Material.EMERALD, 8));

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
        if (arena == null) return;
        Participant actor = participants.get(event.getPlayer().getUniqueId());
        if (actor == null) return;
        if (actor.eliminated || event.getPlayer().getGameMode() == GameMode.SPECTATOR) {
            event.setCancelled(true);
            return;
        }
        Block block = event.getBlock();
        if (!arena.contains(block.getLocation())) return;
        BlockKey key = BlockKey.of(block);
        if (extraBreakGuard.contains(key)) return;
        if (!arena.isInterior(block.getLocation()) || block.getType() == Material.BEDROCK) {
            event.setCancelled(true);
            return;
        }
        Integer chestOwner = arena.chestOwners.get(key);
        Participant breaker = participants.get(event.getPlayer().getUniqueId());
        if (chestOwner != null) {
            event.setCancelled(true);
            if (breaker == null || breaker.teamId != chestOwner) {
                event.getPlayer().sendMessage(ChatColor.RED + "Этот сундук защищён и доступен только команде.");
            }
            return;
        }
        Integer bedOwner = arena.bedOwners.get(key);
        if (bedOwner != null) {
            event.setCancelled(true);
            BedInfo bed = arena.beds.get(bedOwner);
            if (breaker == null || bed == null || breaker.teamId == bed.teamId) {
                event.getPlayer().sendMessage(ChatColor.RED + "Нельзя ломать кровать своей команды.");
                return;
            }
            if (!bed.alive) return;
            bed.alive = false;
            arena.bedOwners.remove(BlockKey.of(bed.foot));
            arena.bedOwners.remove(BlockKey.of(bed.head));
            bed.foot.setType(Material.AIR, false);
            bed.head.setType(Material.AIR, false);
            TeamInfo team = TeamInfo.byId(bedOwner);
            Bukkit.broadcastMessage(ChatColor.RED + event.getPlayer().getName() + " сломал кровать команды "
                    + (team == null ? "соперника" : team.displayName) + "!");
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
        if (arena == null) return;
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (participant == null) return;
        if (participant.eliminated || event.getPlayer().getGameMode() == GameMode.SPECTATOR) {
            event.setCancelled(true);
            return;
        }
        if (!arena.contains(event.getBlock().getLocation())) return;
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
    public void onFriendlyFire(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (event.getDamager() instanceof Player directPlayer) attacker = directPlayer;
        else if (event.getDamager() instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) attacker = shooter;
        if (attacker == null) return;
        Participant attacking = participants.get(attacker.getUniqueId());
        Participant defending = participants.get(victim.getUniqueId());
        if (attacking != null && defending != null && attacking.teamId == defending.teamId) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (shopVillagers.contains(event.getRightClicked().getUniqueId())) {
            event.setCancelled(true);
            Participant participant = participants.get(event.getPlayer().getUniqueId());
            if (participant != null && !participant.eliminated) openShop(event.getPlayer());
            else event.getPlayer().sendMessage(ChatColor.RED + "Магазин доступен только живым игрокам матча.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChestOpen(InventoryOpenEvent event) {
        if (arena == null) return;
        Location location = event.getInventory().getLocation();
        if (location == null || location.getWorld() == null || !location.getWorld().equals(arena.world)) return;
        Integer chestOwner = arena.chestOwners.get(BlockKey.of(arena.world.getBlockAt(location)));
        if (chestOwner == null) return;
        if (!(event.getPlayer() instanceof Player player)) {
            event.setCancelled(true);
            return;
        }
        Participant participant = participants.get(player.getUniqueId());
        if (participant == null || participant.teamId != chestOwner || participant.eliminated) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        Object holder = event.getView().getTopInventory().getHolder();
        if (holder instanceof TeamMenuHolder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)) return;
            ItemStack selected = event.getCurrentItem();
            if (selected == null || !selected.hasItemMeta()) return;
            Integer teamId = selected.getItemMeta().getPersistentDataContainer().get(teamKey, PersistentDataType.INTEGER);
            TeamInfo team = teamId == null ? null : TeamInfo.byId(teamId);
            if (team != null) selectTeam(player, team);
            return;
        }
        if (!(holder instanceof ShopHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        Integer index = clicked.getItemMeta().getPersistentDataContainer().get(offerKey, PersistentDataType.INTEGER);
        if (index != null) purchase(player, index);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        Object holder = event.getView().getTopInventory().getHolder();
        if (holder instanceof ShopHolder || holder instanceof TeamMenuHolder) event.setCancelled(true);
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
        if (participant.base.alive && !participant.eliminated) {
            event.setRespawnLocation(participant.spawn);
            Bukkit.getScheduler().runTask(this, () -> {
                if (arena != null && participants.containsKey(event.getPlayer().getUniqueId())) {
                    event.getPlayer().setGameMode(GameMode.SURVIVAL);
                    event.getPlayer().sendMessage(ChatColor.GREEN + "Кровать команды цела — вы возродились рядом с союзником.");
                }
            });
        } else {
            event.setRespawnLocation(arena.spectatorSpawn());
            participant.eliminated = true;
            Bukkit.getScheduler().runTask(this, () -> {
                if (arena != null && participants.containsKey(event.getPlayer().getUniqueId())) {
                    event.getPlayer().setGameMode(GameMode.SPECTATOR);
                    event.getPlayer().sendMessage(ChatColor.RED + "Вы выбыли или кровать команды уничтожена — вы стали зрителем.");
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
        if (queue.remove(id) != null) broadcastQueue();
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
        if (restore != null && arena == null) {
            Bukkit.getScheduler().runTask(this, () -> restore.restore(event.getPlayer(), null));
            return;
        }
        Participant participant = participants.get(id);
        if (participant != null && arena != null) {
            Bukkit.getScheduler().runTask(this, () -> {
                if (arena == null || !participants.containsKey(id)) return;
                participant.eliminated = true;
                event.getPlayer().closeInventory();
                event.getPlayer().setGameMode(GameMode.SPECTATOR);
                Scoreboard scoreboard = teamScoreboards.get(id);
                if (scoreboard != null) event.getPlayer().setScoreboard(scoreboard);
                teleportInternally(event.getPlayer(), arena.spectatorSpawn());
                event.getPlayer().sendMessage(ChatColor.RED + "Вы вышли во время матча и вернулись зрителем.");
                checkWinner();
            });
        }
    }

    private void setupTeamScoreboards() {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) return;
        teamScoreboards.clear();
        for (Participant viewer : participants.values()) {
            Player viewerPlayer = Bukkit.getPlayer(viewer.id);
            if (viewerPlayer == null) continue;
            Scoreboard scoreboard = manager.getNewScoreboard();
            for (Participant target : participants.values()) {
                Player targetPlayer = Bukkit.getPlayer(target.id);
                if (targetPlayer == null) continue;
                TeamInfo team = TeamInfo.byId(target.teamId);
                Team tagTeam = scoreboard.registerNewTeam(scoreboardTeamName(target.id));
                tagTeam.addEntry(targetPlayer.getName());
                tagTeam.setColor(team == null ? ChatColor.WHITE : team.color);
                tagTeam.setPrefix(team == null ? "" : team.color + "[" + team.tag + "] ");
                tagTeam.setNameTagVisibility(NameTagVisibility.NEVER);
                tagTeam.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
            }
            teamScoreboards.put(viewer.id, scoreboard);
            viewerPlayer.setScoreboard(scoreboard);
        }
        updateTeamVisibility();
    }

    private String scoreboardTeamName(UUID playerId) {
        return "bb" + playerId.toString().replace("-", "").substring(0, 10);
    }

    private void updateTeamVisibility() {
        if (arena == null || participants.isEmpty()) return;
        for (Participant viewer : participants.values()) {
            Player viewerPlayer = Bukkit.getPlayer(viewer.id);
            Scoreboard scoreboard = teamScoreboards.get(viewer.id);
            if (viewerPlayer == null || scoreboard == null) continue;
            List<String> teammateNames = new ArrayList<>();
            for (Participant target : participants.values()) {
                Player targetPlayer = Bukkit.getPlayer(target.id);
                if (targetPlayer == null) continue;
                Team tagTeam = scoreboard.getTeam(scoreboardTeamName(target.id));
                if (tagTeam == null) continue;
                boolean teammate = viewer.teamId == target.teamId;
                boolean withinTwentyBlocks = viewerPlayer.getWorld().equals(targetPlayer.getWorld())
                        && viewerPlayer.getLocation().distanceSquared(targetPlayer.getLocation()) <= 400.0;
                tagTeam.setNameTagVisibility(teammate || withinTwentyBlocks
                        ? NameTagVisibility.ALWAYS : NameTagVisibility.NEVER);
                if (teammate && !viewer.id.equals(target.id)) teammateNames.add(targetPlayer.getName());
            }
            TeamInfo ownTeam = TeamInfo.byId(viewer.teamId);
            if (teammateNames.isEmpty()) {
                viewerPlayer.sendActionBar(Component.text("Команда " + (ownTeam == null ? "" : ownTeam.displayName)
                        + " · союзников рядом нет", NamedTextColor.GRAY));
            } else {
                viewerPlayer.sendActionBar(Component.text("СОЮЗНИКИ: " + String.join(", ", teammateNames),
                        ownTeam == null ? NamedTextColor.GREEN : toNamedColor(ownTeam.color)));
            }
        }
    }

    private NamedTextColor toNamedColor(ChatColor color) {
        if (color == ChatColor.RED) return NamedTextColor.RED;
        if (color == ChatColor.BLUE) return NamedTextColor.BLUE;
        if (color == ChatColor.GREEN) return NamedTextColor.GREEN;
        return NamedTextColor.WHITE;
    }

    private void checkWinner() {
        if (arena == null || ending) return;
        List<Participant> survivors = participants.values().stream().filter(p -> !p.eliminated && Bukkit.getPlayer(p.id) != null).toList();
        Set<Integer> survivingTeams = new HashSet<>();
        for (Participant participant : survivors) survivingTeams.add(participant.teamId);
        if (survivingTeams.size() > 1) return;
        String winner = null;
        if (!survivingTeams.isEmpty()) {
            int winnerTeam = survivingTeams.iterator().next();
            TeamInfo team = TeamInfo.byId(winnerTeam);
            winner = (team == null ? "Команда" : team.displayName) + " ("
                    + survivors.stream().map(p -> {
                        Player player = Bukkit.getPlayer(p.id);
                        return player == null ? "" : player.getName();
                    }).filter(name -> !name.isBlank()).collect(java.util.stream.Collectors.joining(", ")) + ")";
        }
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
        teamScoreboards.clear();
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
        private final Map<Integer, BedInfo> beds = new HashMap<>();
        private final Map<BlockKey, Integer> bedOwners = new HashMap<>();
        private final Map<BlockKey, Integer> chestOwners = new HashMap<>();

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
            int furnaceY = baseY + mineableLayers;
            world.getBlockAt((minX + maxX) / 2, furnaceY, (minZ + maxZ) / 2).setType(Material.FURNACE, false);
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

        private BedInfo placeBed(int teamId, Material color, PlayerSpot spot) {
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
            BedInfo info = new BedInfo(teamId, color, foot, head, chest, spot.spawn);
            beds.put(teamId, info);
            bedOwners.put(BlockKey.of(foot), teamId);
            bedOwners.put(BlockKey.of(head), teamId);
            chestOwners.put(BlockKey.of(chest), teamId);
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

    private record BaseSpot(PlayerSpot first, PlayerSpot second, Location shop) { }
    private record PlayerSpot(int bedX, int bedZ, BlockFace facing, Location spawn, int chestX, int chestZ) { }
    private record Cost(Material material, int amount) { }
    private record Offer(String title, ItemStack product, List<Cost> costs) { }
    private record BlockKey(int x, int y, int z) {
        private static BlockKey of(Block block) { return new BlockKey(block.getX(), block.getY(), block.getZ()); }
    }

    private static final class BedInfo {
        private final int teamId;
        private final Material color;
        private final Block foot;
        private final Block head;
        private final Block chest;
        private final Location spawn;
        private boolean alive = true;
        private BedInfo(int teamId, Material color, Block foot, Block head, Block chest, Location spawn) {
            this.teamId = teamId;
            this.color = color;
            this.foot = foot;
            this.head = head;
            this.chest = chest;
            this.spawn = spawn;
        }
    }

    private static final class Participant {
        private final UUID id;
        private final PlayerState original;
        private final int teamId;
        private BedInfo base;
        private Location spawn;
        private boolean eliminated;
        private Participant(UUID id, PlayerState original, int teamId) {
            this.id = id;
            this.original = original;
            this.teamId = teamId;
        }
    }

    private static final class TeamInfo {
        private final int id;
        private final String key;
        private final String displayName;
        private final String tag;
        private final ChatColor color;
        private final Material bed;
        private final Material wool;

        private TeamInfo(int id, String key, String displayName, ChatColor color, Material bed, Material wool) {
            this.id = id;
            this.key = key;
            this.displayName = displayName;
            this.tag = key.substring(0, 1).toUpperCase();
            this.color = color;
            this.bed = bed;
            this.wool = wool;
        }

        private static TeamInfo byId(int id) {
            return GAME_TEAMS.stream().filter(team -> team.id == id).findFirst().orElse(null);
        }

        private static TeamInfo fromName(String name) {
            return GAME_TEAMS.stream().filter(team -> team.key.equalsIgnoreCase(name)
                    || team.displayName.equalsIgnoreCase(name)).findFirst().orElse(null);
        }
    }

    private static final class TeamMenuHolder implements InventoryHolder {
        private Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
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
        private final Scoreboard scoreboard;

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
            scoreboard = player.getScoreboard();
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
            player.setScoreboard(scoreboard);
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
