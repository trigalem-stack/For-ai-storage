package ru.astrum.bedrockbox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Difficulty;
import org.bukkit.FluidCollisionMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Chest;
import org.bukkit.command.Command;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Villager;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.FurnaceSmeltEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.NameTagVisibility;
import org.bukkit.entity.Display;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import org.bukkit.block.BlockFace;

public final class BedrockBoxPlugin extends org.bukkit.plugin.java.JavaPlugin implements Listener, TabCompleter {
    private static final int MAX_TEAMS = 4;
    private static final int TEAM_CAPACITY = 3;
    private static final List<String> PLAYER_COUNT_MODE_ARGS = List.of("2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");
    private static final int ARENA_SIZE = 100;
    private static final int ARENA_HEIGHT = 100;
    private static final int EXTERNAL_BEDROCK_LAYERS = 2;
    private static final int BASE_EXTERNAL_BEDROCK_LAYERS = 2;
    private static final double MIN_TEAM_SPAWN_DISTANCE_SQUARED = 2500.0;
    private static final long MATCH_PREPARATION_TIMEOUT_TICKS = 20L * 120L;
    private static final int SHOP_PAGE_SIZE = 45;
    private static final long SHOP_DUPLICATE_EVENT_WINDOW_NANOS = 60_000_000L;
    private static final List<HeightVariant> BASE_HEIGHT_VARIANTS = List.of(
            HeightVariant.LOWEST, HeightVariant.LOW, HeightVariant.MIDDLE, HeightVariant.HIGH, HeightVariant.HIGHEST);
    private static final int BASE_EXIT_TUNNEL_LENGTH = 9;
    private static final long BEDROCK_RETURN_DELAY_TICKS = 14L;
    private static final long MATCH_GLOW_INTERVAL_TICKS = (2L * 60L + 10L) * 20L;
    private static final int MATCH_GLOW_WARNING_SECONDS = 10;
    private static final int MATCH_GLOW_DURATION_TICKS = 12 * 20;
    private static final int BASE_RADIAL_WIDTH = 13;
    private static final int BASE_TANGENT_LENGTH = 15;
    private static final int SOLO_BASE_TANGENT_LENGTH = 7;
    private static final int TRIO_SIDE_EXTENSION_TANGENT_LENGTH = 7;
    private static final int TRIO_EXIT_GAP_RADIAL = 0;
    private static final int TRIO_EXIT_GAP_START_TANGENT = BASE_TANGENT_LENGTH;
    private static final int TRIO_EXIT_GAP_WIDTH = 6;
    private static final int TRIO_FIRST_BERTH_TANGENT = 5;
    private static final int TRIO_SECOND_BERTH_TANGENT = 13;
    private static final int TRIO_THIRD_BERTH_TANGENT = 20;
    private static final double MAX_TRIO_TEAM_SPAWN_DISTANCE_SQUARED = 900.0;
    private static final int LOBBY_HEALTH = 20;
    private static final String MATCH_WORLD_PREFIX = "bedrockbox_match_";
    private static final List<TeamInfo> GAME_TEAMS = List.of(
            new TeamInfo(0, "red", "Красная", ChatColor.RED, Material.RED_BED, Material.RED_WOOL),
            new TeamInfo(1, "blue", "Синяя", ChatColor.BLUE, Material.BLUE_BED, Material.BLUE_WOOL),
            new TeamInfo(2, "green", "Зелёная", ChatColor.GREEN, Material.GREEN_BED, Material.GREEN_WOOL),
            new TeamInfo(3, "yellow", "Жёлтая", ChatColor.YELLOW, Material.YELLOW_BED, Material.YELLOW_WOOL));

    // Exact 13×15×5 duo-base palette copied from the original base fixture.
    // # bedrock, s stone, _ bottom slab, T top slab, b/h bed, C chest, S sign, . air.
    private static final String[][] BASE_BLUEPRINT = {
            {
                    "########.....",
                    "############.",
                    "############.",
                    "##sssss#####.",
                    "##sssss#####.",
                    "##sssss#####.",
                    "##sss###.....",
                    "##sss###.....",
                    "##sss###.....",
                    "##sssss#####.",
                    "##sssss#####.",
                    "##sssss#####.",
                    "##sssss#####.",
                    "############.",
                    "########....."
            },
            {
                    "############.",
                    "########..T.#",
                    "##sssss....T#",
                    "#s..........#",
                    "#s.........C#",
                    "#s........bh#",
                    "#s...ss#####.",
                    "#s...ss#.....",
                    "#s...ss#####.",
                    "#s........T.#",
                    "#s.........T#",
                    "#s..........#",
                    "#s.........C#",
                    "##sssss...bh#",
                    "############."
            },
            {
                    "############.",
                    "########....#",
                    "##sssss.....#",
                    "#s..........#",
                    "#s..........#",
                    "#s..........#",
                    "#s...ss#####.",
                    "#s...ss#.....",
                    "#s...ss#####.",
                    "#s..........#",
                    "#s..........#",
                    "#s..........#",
                    "#s..........#",
                    "##sssss.....#",
                    "############."
            },
            {
                    "############.",
                    "########..._#",
                    "##sssss.....#",
                    "#s..........#",
                    "#s..........#",
                    "#s.........S#",
                    "#s...ss#####.",
                    "#s...ss#.....",
                    "#s...ss#####.",
                    "#s........._#",
                    "#s..........#",
                    "#s..........#",
                    "#s..........#",
                    "##sssss....S#",
                    "############."
            },
            {
                    "########.....",
                    "############.",
                    "############.",
                    "##sssss#####.",
                    "##sssss#####.",
                    "##sssss#####.",
                    "##sss###.....",
                    "##sss###.....",
                    "##sss###.....",
                    "##sssss#####.",
                    "##sssss#####.",
                    "##sssss#####.",
                    "##sssss#####.",
                    "####s#######.",
                    "########....."
            }
    };

    // Seven tangent rows based on the user's saved 26.3 world: the third berth is a side wing.
    // The overhanging floor/roof edges and terminal cap are bedrock-sealed against the void.
    private static final String[][] TRIO_EXTENSION_BLUEPRINT = {
            {
                    "sssssss######", "sssssss######", "sssssss######", "sssssss######",
                    "sssssss######", "sssssss######", "sssssss######"
            },
            {
                    "ss...ss#####.", "ss......CC..#", "ss.........T#", "ss..........#",
                    "ss..........#", "sssssss...bh#", "sssssss######"
            },
            {
                    "ss...ss#####.", "ss..........#", "ss..........#", "ss..........#",
                    "ss..........#", "sssssss.....#", "sssssss######"
            },
            {
                    "ss...ss#####.", "ss........._#", "ss..........#", "ss..........#",
                    "ss..........#", "sssssss....S#", "sssssss######"
            },
            {
                    "sssssss######", "sssssss######", "sssssss######", "sssssss######",
                    "sssssss######", "sssssss######", "sssssss######"
            }
    };

    private final LinkedHashMap<UUID, Integer> queue = new LinkedHashMap<>();
    private final Map<UUID, Participant> participants = new HashMap<>();
    private final Map<UUID, BlockKey> pendingMarkerNames = new ConcurrentHashMap<>();
    private final Map<BlockKey, MarkerInfo> markerDisplays = new HashMap<>();
    private final Map<BlockKey, Set<UUID>> shownMarkerTextViewers = new HashMap<>();
    private final Map<BlockKey, Set<UUID>> shownMarkerOutlineViewers = new HashMap<>();
    private final Map<UUID, PlayerState> pendingRestore = new HashMap<>();
    private final Set<UUID> shopVillagers = new HashSet<>();
    private final Set<UUID> internalTeleports = new HashSet<>();
    private final Set<UUID> respawnCountdown = new HashSet<>();
    private final Map<UUID, RespawnCountdownState> respawnCountdownStates = new HashMap<>();
    private final Map<UUID, Object> bedrockReturnChecks = new HashMap<>();
    private final Map<UUID, Integer> bedlessGlowCountdowns = new HashMap<>();
    private final Map<UUID, ShopClickStamp> lastShopPurchaseClicks = new HashMap<>();
    private BukkitTask bedlessGlowTask;
    private int bedlessGlowSecondsUntilActivation;
    private int bedlessGlowActiveSecondsRemaining;
    private final Map<UUID, Boolean> deathBedSnapshot = new HashMap<>();
    private final Set<BlockKey> extraBreakGuard = new HashSet<>();
    private final List<Offer> offers = new ArrayList<>();
    private NamespacedKey npcKey;
    private NamespacedKey offerKey;
    private NamespacedKey shopPageKey;
    private NamespacedKey threeByThreeKey;
    private NamespacedKey teamKey;
    private NamespacedKey shopCategoryKey;
    private NamespacedKey markerBlockKey;
    private NamespacedKey markerShareKey;
    private NamespacedKey markerGlowKey;
    private NamespacedKey markerSettingsOpenKey;
    private NamespacedKey markerSettingsExitKey;
    private final Map<UUID, Scoreboard> teamScoreboards = new HashMap<>();
    private final Map<BlockKey, BlockState> lobbyOriginalBlocks = new LinkedHashMap<>();
    private final Map<BlockKey, Integer> lobbyTeamSigns = new LinkedHashMap<>();
    private final Set<BlockKey> lobbyProtectedBlocks = new HashSet<>();
    private World lobbyPlatformWorld;
    private int targetPlayerCount = 4;
    private boolean testMatch;
    private boolean testSolo;
    private boolean testTrio;
    private boolean matchStarting;
    private GameArena arena;
    private boolean ending;
    private final Map<Integer, BasePlacement> previousBasePlacements = new HashMap<>();
    private final List<HeightVariant> remainingHeightVariants = new ArrayList<>();
    private HeightVariant previousBaseHeightVariant;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        enforceArenaDimensions();
        cleanupStaleMatchWorlds();
        npcKey = new NamespacedKey(this, "shop_villager");
        offerKey = new NamespacedKey(this, "shop_offer");
        shopPageKey = new NamespacedKey(this, "shop_page");
        threeByThreeKey = new NamespacedKey(this, "three_by_three_pickaxe");
        teamKey = new NamespacedKey(this, "team_choice");
        shopCategoryKey = new NamespacedKey(this, "shop_category");
        markerBlockKey = new NamespacedKey(this, "marker_block");
        markerShareKey = new NamespacedKey(this, "marker_share_toggle");
        markerGlowKey = new NamespacedKey(this, "marker_glow_toggle");
        markerSettingsOpenKey = new NamespacedKey(this, "marker_settings_open");
        markerSettingsExitKey = new NamespacedKey(this, "marker_settings_exit");
        buildOffers();
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("bedrockor").setExecutor(this);
        getCommand("bedrockor").setTabCompleter(this);
        Bukkit.getScheduler().runTaskTimer(this, this::checkWinner, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, this::updateTeamVisibility, 10L, 10L);
        Bukkit.getScheduler().runTaskTimer(this, this::refreshMarkerVisibility, 4L, 4L);
        Bukkit.getScheduler().runTaskTimer(this, this::refreshNightVision, 20L, 20L * 30);
        getLogger().info("BedrockBox for Paper 1.21.11 enabled.");
    }

    private void enforceArenaDimensions() {
        if (getConfig().getInt("arena.size", ARENA_SIZE) == ARENA_SIZE
                && getConfig().getInt("arena.height", ARENA_HEIGHT) == ARENA_HEIGHT) return;
        getConfig().set("arena.size", ARENA_SIZE);
        getConfig().set("arena.height", ARENA_HEIGHT);
        saveConfig();
    }

    @Override
    public void onDisable() {
        if (arena != null) endGame(null, false);
        restoreLobbyPlatform();
    }

    private void configurePermanentDayAndSun(World world) {
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setTime(1000L);
        world.setStorm(false);
        world.setThundering(false);
    }

    private World createMatchWorld(int size, int height, int requestedBaseY) {
        String worldName = MATCH_WORLD_PREFIX + UUID.randomUUID().toString().replace("-", "");
        World world = new WorldCreator(worldName)
                .environment(World.Environment.NORMAL)
                .generateStructures(false)
                .generator(new EmptyWorldGenerator(size, height, requestedBaseY))
                .createWorld();
        if (world == null) throw new IllegalStateException("Paper не создал временный мир матча");
        int baseY = Math.max(world.getMinHeight() + 1,
                Math.min(world.getMaxHeight() - height - 1, requestedBaseY));
        world.setSpawnLocation(new Location(world, 0.5, baseY + 1, 0.5));
        configurePermanentDayAndSun(world);
        world.setKeepSpawnInMemory(false);
        world.setAutoSave(false);
        world.setDifficulty(Difficulty.NORMAL);
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.SHOW_DEATH_MESSAGES, true);
        return world;
    }

    private void cleanupStaleMatchWorlds() {
        Path container = Bukkit.getWorldContainer().toPath();
        if (!Files.isDirectory(container)) return;
        try (Stream<Path> paths = Files.list(container)) {
            paths.filter(Files::isDirectory)
                    .filter(path -> path.getFileName().toString().startsWith(MATCH_WORLD_PREFIX))
                    .forEach(path -> {
                        World loaded = Bukkit.getWorld(path.getFileName().toString());
                        if (loaded != null && !Bukkit.unloadWorld(loaded, false)) {
                            getLogger().warning("Не удалось выгрузить старый временный мир " + loaded.getName());
                            return;
                        }
                        deleteWorldFolder(path);
                    });
        } catch (IOException exception) {
            getLogger().warning("Не удалось проверить временные миры матчей: " + exception.getMessage());
        }
    }

    private void disposeMatchWorld(World world) {
        World loaded = Bukkit.getWorld(world.getName());
        if (loaded != null && !Bukkit.unloadWorld(loaded, false)) {
            getLogger().warning("Временный мир " + world.getName()
                    + " пока не выгружен; он будет удалён при следующем запуске плагина.");
            return;
        }
        deleteWorldFolder(world.getWorldFolder().toPath());
    }

    private void deleteWorldFolder(Path folder) {
        if (!Files.exists(folder)) return;
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        } catch (IOException exception) {
            getLogger().severe("Не удалось удалить временный мир " + folder.getFileName() + ": " + exception.getMessage());
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("stop")) {
            if (!sender.hasPermission("bedrockbox.admin")) {
                sender.sendMessage(ChatColor.RED + "Недостаточно прав.");
                return true;
            }
            List<UUID> queuedPlayers = new ArrayList<>(queue.keySet());
            boolean hadMatch = arena != null;
            if (hadMatch) {
                endGame(null, false);
            } else {
                queue.clear();
                matchStarting = false;
                restoreLobbyPlatform();
                if (testMatch) targetPlayerCount = 4;
                testMatch = false;
                testSolo = false;
                testTrio = false;
            }
            for (UUID id : queuedPlayers) {
                Player queuedPlayer = Bukkit.getPlayer(id);
                if (queuedPlayer != null) queuedPlayer.sendMessage(ChatColor.YELLOW + "Очередь Bedrock Box остановлена администратором.");
            }
            if (!queuedPlayers.isEmpty()) sender.sendMessage(ChatColor.GREEN + "Очередь остановлена и очищена.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("p")) {
            if (args.length != 2 || !PLAYER_COUNT_MODE_ARGS.contains(args[1])) {
                sender.sendMessage(ChatColor.YELLOW + "Использование: /bedrockor p <2|3|4|5|6|7|8|9|10|11|12>");
                return true;
            }
            if (arena != null || !queue.isEmpty()) {
                sender.sendMessage(ChatColor.RED + "Режим можно менять только при пустой очереди и завершённом матче.");
                return true;
            }
            testMatch = false;
            testSolo = false;
            testTrio = false;
            targetPlayerCount = Integer.parseInt(args[1]);
            String modeDescription = targetPlayerCount == 2
                    ? "режим на 2 игроков: по одному игроку в каждой из двух команд"
                    : "режим на " + targetPlayerCount + " игроков; в команде до " + teamCapacityForMode() + " участников";
            Bukkit.broadcastMessage(ChatColor.AQUA + "Bedrock Box: выбран " + modeDescription + ". Команды: /bedrockor");
            if (sender instanceof Player player) createLobbyTeamSigns(player);
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("test")) {
            if (args.length > 3 || (args.length >= 2
                    && !args[1].equalsIgnoreCase("solo") && !args[1].equalsIgnoreCase("duo")
                    && !args[1].equalsIgnoreCase("trio"))) {
                sender.sendMessage(ChatColor.YELLOW + "Использование: /bedrockor test [solo|duo|trio] [red|blue|green|yellow]");
                return true;
            }
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "Тестовый матч нужно запускать игроком: /bedrockor test [solo|duo|trio] [team]");
                return true;
            }
            if (arena != null || !queue.isEmpty() || matchStarting) {
                player.sendMessage(ChatColor.RED + "Тест доступен только при пустой очереди и без активного матча.");
                return true;
            }
            TeamInfo testTeam = args.length == 3 ? TeamInfo.fromName(args[2]) : GAME_TEAMS.get(0);
            if (testTeam == null) {
                player.sendMessage(ChatColor.RED + "Команда для теста не найдена. Используйте red, blue, green или yellow.");
                return true;
            }
            testMatch = true;
            testSolo = args.length >= 2 && args[1].equalsIgnoreCase("solo");
            testTrio = args.length >= 2 && args[1].equalsIgnoreCase("trio");
            targetPlayerCount = testLayoutPlayerCount();
            queue.put(player.getUniqueId(), testTeam.id);
            String layoutName = testSolo ? "соло" : testTrio ? "трио" : "дуо";
            player.sendMessage(ChatColor.GOLD + "Запускаю тест " + layoutName
                    + ". Подготовка арены началась; остановка — /bedrockor stop.");
            tryStartQueuedMatch();
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("В игре: /bedrockor, /bedrockor team, /bedrockor test solo|duo|trio; режимы /bedrockor p 2|3|4|5|6|7|8|9|10|11|12.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("leave")) {
            if (matchStarting) {
                player.sendMessage(ChatColor.YELLOW + "Арена уже готовится; дождитесь результата.");
                return true;
            }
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
                if (team == null) player.sendMessage(ChatColor.RED + "Команда не найдена. Выберите red, blue, green или yellow.");
                else selectTeam(player, team);
            }
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("join")) {
            openTeamMenu(player);
            return true;
        }
        player.sendMessage(ChatColor.YELLOW + "Подсказка: /bedrockor — выбор команды; /bedrockor p 2|3|4|5|6|7|8|9|10|11|12 — режим; /bedrockor test solo|duo|trio — проверки баз; /bedrockor leave — выйти.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("team", "p", "leave", "stop", "join", "test").stream()
                .filter(value -> value.startsWith(args[0].toLowerCase())).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("test")) return List.of("solo", "duo", "trio");
        if (args.length == 2 && args[0].equalsIgnoreCase("p")) return PLAYER_COUNT_MODE_ARGS;
        if (args.length == 2 && args[0].equalsIgnoreCase("team")) return GAME_TEAMS.stream().map(team -> team.key).toList();
        if (args.length == 3 && args[0].equalsIgnoreCase("test")) return GAME_TEAMS.stream().map(team -> team.key).toList();
        return List.of();
    }

    private void createLobbyTeamSigns(Player player) {
        restoreLobbyPlatform();
        Location origin = player.getLocation();
        World world = origin.getWorld();
        if (world == null) return;
        lobbyPlatformWorld = world;
        int centerX = origin.getBlockX();
        int centerZ = origin.getBlockZ();
        int floorY = origin.getBlockY() - 1;
        int signY = origin.getBlockY();

        // Save a 5×5 floor and four blocks of headroom so the temporary kiosk can be fully undone.
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            for (int dy = 0; dy <= 4; dy++) {
                Block block = world.getBlockAt(centerX + dx, floorY + dy, centerZ + dz);
                BlockKey lobbyKey = BlockKey.of(block);
                lobbyOriginalBlocks.putIfAbsent(lobbyKey, block.getState());
                lobbyProtectedBlocks.add(lobbyKey);
                if (dy == 0) block.setType(Material.SMOOTH_STONE, false);
                else block.setType(Material.AIR, false);
            }
        }

        int[][] offsets = {{-2, -2}, {-2, 2}, {2, -2}, {2, 2}};
        for (int i = 0; i < GAME_TEAMS.size(); i++) {
            TeamInfo team = GAME_TEAMS.get(i);
            int x = centerX + offsets[i][0];
            int z = centerZ + offsets[i][1];
            Block signBlock = world.getBlockAt(x, signY, z);
            signBlock.setType(Material.OAK_SIGN, false);
            if (!(signBlock.getState() instanceof Sign sign)) continue;
            sign.getPersistentDataContainer().set(teamKey, PersistentDataType.INTEGER, team.id);
            sign.update(true, false);
            lobbyTeamSigns.put(BlockKey.of(signBlock), team.id);
        }
        refreshLobbyTeamSigns();
        player.sendMessage(ChatColor.GREEN + "Создана временная площадка 5×5 с выбором команд; после старта исходные блоки восстановятся.");
    }

    private void refreshLobbyTeamSigns() {
        if (lobbyPlatformWorld == null) return;
        for (Map.Entry<BlockKey, Integer> entry : lobbyTeamSigns.entrySet()) {
            BlockKey key = entry.getKey();
            Block block = lobbyPlatformWorld.getBlockAt(key.x, key.y, key.z);
            if (!(block.getState() instanceof Sign sign)) continue;
            TeamInfo team = TeamInfo.byId(entry.getValue());
            if (team == null) continue;
            long count = queue.values().stream().filter(value -> value == team.id).count();
            sign.setLine(0, team.color + team.displayName);
            sign.setLine(1, "Команда: " + count + "/" + teamCapacityForMode());
            sign.setLine(2, "ПКМ — выбрать");
            sign.setLine(3, "");
            sign.update(true, false);
        }
    }

    private void restoreLobbyPlatform() {
        if (lobbyPlatformWorld != null) {
            for (BlockState original : lobbyOriginalBlocks.values()) original.update(true, false);
        }
        lobbyOriginalBlocks.clear();
        lobbyTeamSigns.clear();
        lobbyProtectedBlocks.clear();
        lobbyPlatformWorld = null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMatchBedInteract(PlayerInteractEvent event) {
        if (respawnCountdown.contains(event.getPlayer().getUniqueId())) { event.setCancelled(true); return; }
        if (arena == null || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null
                || !Tag.BEDS.isTagged(event.getClickedBlock().getType())
                || !event.getPlayer().getWorld().equals(arena.world)) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        Participant participant = participants.get(player.getUniqueId());
        UUID owner = arena.bedOwners.get(BlockKey.of(event.getClickedBlock()));
        if (participant != null && !participant.eliminated && participant.base != null
                && participant.base.alive && player.getUniqueId().equals(owner)) {
            player.setRespawnLocation(participant.spawn, true);
            player.sendMessage(ChatColor.GREEN + "Точка возрождения установлена только на вашей кровати.");
        } else {
            player.sendMessage(ChatColor.RED + "Чужая кровать и кровать тиммейта не меняют вашу точку возрождения.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProtectedSignInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null
                || !(event.getClickedBlock().getState() instanceof Sign)) return;
        if (arena != null && arena.protectedBlocks.contains(BlockKey.of(event.getClickedBlock()))) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "Текст таблички базы нельзя менять.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProtectedSignChange(SignChangeEvent event) {
        BlockKey key = BlockKey.of(event.getBlock());
        boolean protectedArenaSign = arena != null && arena.protectedBlocks.contains(key);
        if (protectedArenaSign || lobbyTeamSigns.containsKey(key)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "Текст этой таблички нельзя менять.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeamSignClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        if (!(event.getClickedBlock().getState() instanceof Sign sign)) return;
        Integer teamId = sign.getPersistentDataContainer().get(teamKey, PersistentDataType.INTEGER);
        TeamInfo team = teamId == null ? null : TeamInfo.byId(teamId);
        if (team == null) return;
        event.setCancelled(true);
        selectTeam(event.getPlayer(), team);
    }

    private void openTeamMenu(Player player) {
        if (arena != null) {
            player.sendMessage(ChatColor.RED + "Матч уже идёт. Дождитесь следующего раунда.");
            return;
        }
        TeamMenuHolder holder = new TeamMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, 9, ChatColor.DARK_AQUA + "Выберите команду");
        holder.inventory = inventory;
        int[] slots = {1, 3, 5, 7};
        for (int i = 0; i < GAME_TEAMS.size(); i++) {
            TeamInfo team = GAME_TEAMS.get(i);
            long count = queue.values().stream().filter(value -> value == team.id).count();
            if (Objects.equals(queue.get(player.getUniqueId()), team.id)) count--;
            ItemStack icon = new ItemStack(team.wool);
            ItemMeta meta = icon.getItemMeta();
            meta.setDisplayName(team.color + team.displayName + ChatColor.GRAY + " (" + count + "/" + teamCapacityForMode() + ")");
            meta.setLore(List.of(ChatColor.YELLOW + "Нажмите, чтобы выбрать эту команду.",
                    ChatColor.GRAY + "Игроков в матче: " + queue.size() + "/" + targetPlayerCount));
            meta.getPersistentDataContainer().set(teamKey, PersistentDataType.INTEGER, team.id);
            icon.setItemMeta(meta);
            inventory.setItem(slots[i], icon);
        }
        player.openInventory(inventory);
        player.sendMessage(ChatColor.GRAY + (testMatch
                ? "Выберите цвет базы для отдельного теста " + (testSolo ? "соло" : testTrio ? "трио" : "дуо") + "."
                : targetPlayerCount == 2
                        ? "Режим на 2 игроков: выберите разные команды, по одному игроку в каждой."
                        : "В команде до " + teamCapacityForMode() + " игроков; матч начнётся при наборе выбранного режима (3–12 игроков)."));
    }

    private void selectTeam(Player player, TeamInfo team) {
        if (matchStarting) {
            player.sendMessage(ChatColor.YELLOW + "Арена уже готовится; смена команды временно недоступна.");
            return;
        }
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
        int teamCapacity = teamCapacityForMode();
        if (teamCount >= teamCapacity) {
            player.sendMessage(ChatColor.RED + team.displayName + " команда уже заполнена (" + teamCapacity + "/" + teamCapacity + ").");
            return;
        }
        queue.put(id, team.id);
        player.closeInventory();
        player.sendMessage(team.color + "Вы выбрали команду " + team.displayName + ".");
        broadcastQueue();
        tryStartQueuedMatch();
    }

    private int testLayoutPlayerCount() {
        return testSolo ? 1 : testTrio ? 3 : 2;
    }

    private int teamCapacityForMode() {
        if (testMatch) return testLayoutPlayerCount();
        if (targetPlayerCount == 2) return 1;
        return targetPlayerCount >= 4 ? TEAM_CAPACITY : 2;
    }

    private int basePlayerSlots(List<Player> teammates) {
        if (testMatch) return testLayoutPlayerCount();
        return Math.max(1, teammates.size());
    }

    private int baseBlueprintTangentLength(int playerSlots) {
        return playerSlots == 1 ? SOLO_BASE_TANGENT_LENGTH : BASE_TANGENT_LENGTH;
    }

    private int baseFootprintTangentLength(int playerSlots) {
        return baseBlueprintTangentLength(playerSlots)
                + (playerSlots >= 3 ? TRIO_SIDE_EXTENSION_TANGENT_LENGTH : 0);
    }

    private static int baseSpawnXForSlot(int memberIndex) {
        if (memberIndex < 0 || memberIndex > 2)
            throw new IllegalArgumentException("Для базы доступно три места спавна: " + memberIndex);
        return 7;
    }

    private static int baseSpawnZForSlot(int memberIndex) {
        return switch (memberIndex) {
            case 0 -> TRIO_FIRST_BERTH_TANGENT;
            case 1 -> TRIO_SECOND_BERTH_TANGENT;
            case 2 -> TRIO_THIRD_BERTH_TANGENT;
            default -> throw new IllegalArgumentException("Для базы доступно три места спавна: " + memberIndex);
        };
    }

    private static boolean isTrioSideConnectorCell(int layer, int radial, int tangent) {
        return layer >= 1 && layer <= 3 && radial >= 2 && radial <= 4
                && tangent >= 13 && tangent <= 14;
    }

    private void tryStartQueuedMatch() {
        int requiredPlayers = testMatch ? 1 : targetPlayerCount;
        if (queue.size() != requiredPlayers) return;
        long occupiedTeams = queue.values().stream().distinct().count();
        if (!testMatch && occupiedTeams < 2) {
            for (UUID id : queue.keySet()) {
                Player player = Bukkit.getPlayer(id);
                if (player != null) player.sendMessage(ChatColor.RED + "Для старта нужен соперник в другой команде. Откройте /bedrockor и смените команду.");
            }
            return;
        }
        startGame();
    }

    private void broadcastQueue() {
        if (queue.isEmpty()) {
            restoreLobbyPlatform();
            return;
        }
        refreshLobbyTeamSigns();
        StringBuilder counts = new StringBuilder();
        for (TeamInfo team : GAME_TEAMS) {
            long count = queue.values().stream().filter(value -> value == team.id).count();
            if (counts.length() > 0) counts.append(ChatColor.DARK_GRAY).append(" | ");
            counts.append(team.color).append(team.displayName).append(" ").append(count).append("/").append(teamCapacityForMode());
        }
        String message = ChatColor.GOLD + "Bedrock Box: " + ChatColor.YELLOW + queue.size() + "/" + targetPlayerCount
                + ChatColor.GRAY + " игроков — " + counts + ChatColor.GRAY + ". /bedrockor team — сменить команду; /bedrockor leave — выйти.";
        for (UUID id : queue.keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.sendMessage(message);
        }
    }

    private void startGame() {
        if (matchStarting) return;
        queue.entrySet().removeIf(entry -> Bukkit.getPlayer(entry.getKey()) == null);
        int requiredPlayers = testMatch ? 1 : targetPlayerCount;
        if (queue.size() != requiredPlayers || (!testMatch && queue.values().stream().distinct().count() < 2)) return;

        Map<Integer, List<Player>> rosters = new LinkedHashMap<>();
        List<Player> players = new ArrayList<>();
        for (Map.Entry<UUID, Integer> entry : queue.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) continue;
            players.add(player);
            rosters.computeIfAbsent(entry.getValue(), ignored -> new ArrayList<>()).add(player);
        }
        if (players.size() != requiredPlayers) {
            broadcastQueue();
            return;
        }

        int size = ARENA_SIZE;
        int height = ARENA_HEIGHT;
        matchStarting = true;
        World matchWorld = null;
        try {
            getLogger().info("Подготовка матча: " + players.size() + " игрок(ов), " + rosters.size()
                    + " команд, коробка " + size + "×" + size + "×" + height + ".");
            matchWorld = createMatchWorld(size, height, getConfig().getInt("arena.base-y", 64));
            int minBaseY = matchWorld.getMinHeight() + 1;
            int maxBaseY = matchWorld.getMaxHeight() - height - 1;
            int baseY = Math.max(minBaseY, Math.min(maxBaseY, getConfig().getInt("arena.base-y", 64)));
            int minX = -(size / 2);
            int minZ = -(size / 2);
            GameArena matchArena = new GameArena(matchWorld, minX, minZ, baseY, size, height);
            arena = matchArena;
            matchArena.build();
            getLogger().info("Мир арены " + matchWorld.getName() + " создан; загружаю чанки перед размещением баз.");
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (arena == matchArena && matchStarting)
                    abortMatchStart(new IllegalStateException("Подготовка арены не завершилась за 120 секунд"));
            }, MATCH_PREPARATION_TIMEOUT_TICKS);
            preloadArenaChunks(matchArena, rosters, players);
        } catch (Exception exception) {
            abortMatchStart(exception, matchWorld);
        }
    }

    private void preloadArenaChunks(GameArena matchArena, Map<Integer, List<Player>> rosters, List<Player> players) {
        List<CompletableFuture<?>> chunkLoads = new ArrayList<>();
        int maxX = matchArena.minX + matchArena.size - 1;
        int maxZ = matchArena.minZ + matchArena.size - 1;
        for (int chunkX = matchArena.minX >> 4; chunkX <= maxX >> 4; chunkX++) {
            for (int chunkZ = matchArena.minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
                chunkLoads.add(matchArena.world.getChunkAtAsync(chunkX, chunkZ, true));
            }
        }
        CompletableFuture.allOf(chunkLoads.toArray(new CompletableFuture<?>[0])).whenComplete((ignored, failure) -> {
            if (!isEnabled()) return;
            Bukkit.getScheduler().runTask(this, () -> {
                if (arena != matchArena) return;
                if (failure != null) {
                    Throwable cause = failure instanceof CompletionException && failure.getCause() != null
                            ? failure.getCause() : failure;
                    abortMatchStart(cause instanceof Exception exception ? exception : new RuntimeException(cause));
                    return;
                }
                try {
                    if (players.stream().anyMatch(player -> !player.isOnline()))
                        throw new IllegalStateException("Игрок отключился во время подготовки арены");
                    matchArena.retainLoadedBoxChunks();
                    finishMatchStart(rosters, players);
                } catch (Exception exception) {
                    abortMatchStart(exception);
                }
            });
        });
    }

    private void finishMatchStart(Map<Integer, List<Player>> rosters, List<Player> players) {
        try {
            Map<Integer, BasePlacement> basePlacements = planTeamBasePlacements(arena, rosters);
            for (Map.Entry<Integer, BasePlacement> placement : basePlacements.entrySet())
                arena.registerBasePlacement(placement.getKey(), placement.getValue());
            for (TeamInfo team : GAME_TEAMS) {
                List<Player> teammates = rosters.get(team.id);
                if (teammates == null || teammates.isEmpty()) continue;
                BasePlacement placement = basePlacements.get(team.id);
                int side = placement.side();
                int baseSlots = basePlayerSlots(teammates);
                boolean duoLayout = baseSlots >= 2;
                arena.buildTeamBase(team, teammates, side, baseSlots);
                arena.retainBaseFootprintChunks();
                int shopCount = baseSlots;
                for (int memberIndex = 0; memberIndex < shopCount; memberIndex++) {
                    // One NPC per player/bed slot; every NPC exposes the complete catalog.
                    spawnShopVillager(arena.traderLocation(side, memberIndex), team.id);
                }
                for (Player player : teammates) {
                    PlayerState original = PlayerState.capture(player);
                    Participant participant = new Participant(player.getUniqueId(), original, team.id);
                    participant.base = arena.beds.get(player.getUniqueId());
                    participant.spawn = participant.base.spawn;
                    participant.lastSafeLocation = participant.spawn.clone();
                    participants.put(player.getUniqueId(), participant);
                    player.setRespawnLocation(participant.spawn, true);
                    preparePlayer(player, participant);
                    teleportInternally(player, participant.spawn);
                    String baseMessage = duoLayout
                            ? "Ваша точка спавна соединена туннелем с местом тиммейта."
                            : "Соло-база готова; туннель тиммейтов закрыт.";
                    player.sendMessage(team.color + "База " + team.displayName + ": " + baseMessage);
                }
            }
            // Players are now safely inside the match world; restore the lobby area and remove its signs.
            restoreLobbyPlatform();
            validateBuiltMatch(rosters, players);
            queue.clear();
            setupTeamScoreboards();
            String testLayoutName = testSolo ? "соло" : testTrio ? "трио" : "дуо";
            String startNotice = testMatch
                    ? "Тест " + testLayoutName + " запущен: геометрия базы, безопасный спавн и торговцы проверены."
                    : "Матч начался! Бедроковая коробка 100×100×100: каменный интерьер, базы по исходной схеме.";
            for (Player player : players) player.sendMessage(ChatColor.GREEN + startNotice);
            String matchLabel = testMatch ? "тест " + testLayoutName + " (1 игрок)"
                    : targetPlayerCount + " игроков";
            matchStarting = false;
            Bukkit.broadcastMessage(ChatColor.DARK_AQUA + "Bedrock Box начался: " + matchLabel
                    + ", " + rosters.size() + " команд.");
        } catch (Exception exception) {
            abortMatchStart(exception);
        }
    }

    private void abortMatchStart(Exception exception) {
        abortMatchStart(exception, null);
    }

    private void abortMatchStart(Exception exception, World fallbackWorld) {
        clearAllBedrockReturnChecks();
        clearAllBedlessGlowTasks();
        lastShopPurchaseClicks.clear();
        String reason = exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
        getLogger().severe("Не удалось создать Bedrock Box: " + reason);
        exception.printStackTrace();
        for (UUID id : queue.keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.sendMessage(ChatColor.RED + "Старт арены отменён: " + reason);
        }
        for (UUID id : shopVillagers) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) entity.remove();
        }
        shopVillagers.clear();
        clearAllRespawnCountdowns();
        for (MarkerInfo marker : markerDisplays.values()) {
            Entity entity = Bukkit.getEntity(marker.displayId());
            if (entity != null) entity.remove();
            Entity outline = Bukkit.getEntity(marker.outlineId());
            if (outline != null) outline.remove();
        }
        markerDisplays.clear();
        shownMarkerTextViewers.clear();
        shownMarkerOutlineViewers.clear();
        pendingMarkerNames.clear();
        for (Participant participant : participants.values()) {
            Player player = Bukkit.getPlayer(participant.id);
            if (player != null) participant.original.restore(player, arena, false);
        }
        clearTeamScoreboards();
        if (arena != null) arena.dispose();
        else if (fallbackWorld != null) disposeMatchWorld(fallbackWorld);
        arena = null;
        participants.clear();
        queue.clear();
        restoreLobbyPlatform();
        if (testMatch) targetPlayerCount = 4;
        testMatch = false;
        testSolo = false;
        testTrio = false;
        matchStarting = false;
        Bukkit.broadcastMessage(ChatColor.RED + "Bedrock Box не смог запуститься; игроки возвращены. Проверьте логи сервера.");
    }

    private void validateBuiltMatch(Map<Integer, List<Player>> rosters, List<Player> players) {
        if (arena == null) throw new IllegalStateException("Арена отсутствует при проверке матча");
        if (!testMatch && targetPlayerCount == 2
                && (rosters.size() != 2 || rosters.values().stream().anyMatch(members -> members == null || members.size() != 1))) {
            throw new IllegalStateException("Режим на 2 игроков требует две команды по одному игроку");
        }
        Set<Integer> activeTeams = new HashSet<>();
        for (Map.Entry<Integer, List<Player>> entry : rosters.entrySet())
            if (entry.getValue() != null && !entry.getValue().isEmpty()) activeTeams.add(entry.getKey());
        if (!arena.baseLayouts.keySet().equals(activeTeams))
            throw new IllegalStateException("Базы построены не для тех команд, что участвуют в матче");
        if (testMatch && (arena.baseLayouts.size() != 1
                || arena.baseLayouts.values().stream()
                        .anyMatch(layout -> layout.playerCount() != testLayoutPlayerCount())))
            throw new IllegalStateException("Фактическая планировка теста не совпала с выбранной: ожидалось мест "
                    + testLayoutPlayerCount());
        if (!testMatch && targetPlayerCount == 2 && arena.baseLayouts.values().stream().anyMatch(BaseLayout::duo))
            throw new IllegalStateException("В режиме на 2 игроков обе базы должны быть соло");
        long expectedFootprint = 0;
        long expectedBaseOverhang = 0;
        for (BaseLayout layout : arena.baseLayouts.values()) {
            int tangentLength = baseFootprintTangentLength(layout.playerCount());
            long blueprintVolume = (long) BASE_RADIAL_WIDTH * tangentLength * BASE_BLUEPRINT.length;
            long externalBedrockVolume = (long) BASE_EXTERNAL_BEDROCK_LAYERS
                    * tangentLength * BASE_BLUEPRINT.length;
            expectedFootprint += blueprintVolume + BASE_EXIT_TUNNEL_LENGTH * 3L * 2L
                    + externalBedrockVolume
                    + (layout.playerCount() >= 3 ? TRIO_EXIT_GAP_WIDTH : 0);
            expectedBaseOverhang += (BASE_RADIAL_WIDTH - 8L) * tangentLength * BASE_BLUEPRINT.length
                    + externalBedrockVolume;
        }
        if (arena.baseFootprint.size() != expectedFootprint)
            throw new IllegalStateException("Размер отпечатка баз/выходного туннеля не совпадает со схемой");
        if (arena.beds.size() != players.size() || arena.bedOwners.size() != players.size() * 2
                || arena.chestOwners.size() != players.size() * 2)
            throw new IllegalStateException("Кровати и двойные сундуки игроков не связаны один-к-одному с участниками матча");

        long outsideFootprint = arena.baseFootprint.stream().filter(key -> !arena.isInsideBox(key.x, key.y, key.z)).count();
        if (outsideFootprint != expectedBaseOverhang)
            throw new IllegalStateException("Выступ/усиление базы за внешнюю грань не совпадает с расчётом: " + outsideFootprint);
        for (BaseLayout layout : arena.baseLayouts.values()) {
            int floorY = arena.baseFloorY(layout.side());
            int tangentLength = baseFootprintTangentLength(layout.playerCount());
            if (layout.playerCount() >= 3) {
                int capY = floorY + TRIO_EXTENSION_BLUEPRINT.length;
                for (int tangent = TRIO_EXIT_GAP_START_TANGENT;
                        tangent < TRIO_EXIT_GAP_START_TANGENT + TRIO_EXIT_GAP_WIDTH; tangent++) {
                    int[] offset = transformBaseCell(TRIO_EXIT_GAP_RADIAL, tangent, layout.side(), arena);
                    BlockKey key = new BlockKey(arena.minX + arena.size / 2 + offset[0], capY,
                            arena.minZ + arena.size / 2 + offset[1]);
                    if (!arena.baseFootprint.contains(key)
                            || arena.world.getBlockAt(key.x, key.y, key.z).getType() != Material.STONE)
                        throw new IllegalStateException("Каменное заполнение выхода третьего места повреждено: " + key);
                }
            }
            for (int extraLayer = 0; extraLayer < BASE_EXTERNAL_BEDROCK_LAYERS; extraLayer++) {
                for (int yLayer = 0; yLayer < BASE_BLUEPRINT.length; yLayer++) {
                    for (int tangent = 0; tangent < tangentLength; tangent++) {
                        int[] offset = transformBaseCell(BASE_RADIAL_WIDTH + extraLayer, tangent, layout.side(), arena);
                        Block block = arena.world.getBlockAt(arena.minX + arena.size / 2 + offset[0],
                                floorY + yLayer, arena.minZ + arena.size / 2 + offset[1]);
                        BlockKey key = BlockKey.of(block);
                        if (block.getType() != Material.BEDROCK || !arena.baseFootprint.contains(key))
                            throw new IllegalStateException("Наружные слои бедрока базы повреждены у стороны "
                                    + layout.side() + ": " + key);
                    }
                }
            }
        }

        // The immutable chunk generator defines the box and its bedrock shell. Full-volume
        // verification here used to inspect 296,352 blocks on the main thread and stall the server.
        // Validate only the actual edited geometry below (bases, beds, shops and tunnels).

        for (BlockKey key : arena.exitTunnelBlocks) {
            Material material = arena.world.getBlockAt(key.x, key.y, key.z).getType();
            if (material == Material.BEDROCK || (material != Material.STONE && material != Material.AIR))
                throw new IllegalStateException("Внутренний выходной туннель должен остаться каменным и без бедрока: " + key);
            if (material.isAir() != arena.exitTunnelAir.contains(key))
                throw new IllegalStateException("Проход внутреннего выходного туннеля перекрыт: " + key);
        }
        Map<Integer, List<ShopPlacement>> shopsByTeam = new HashMap<>();
        for (ShopPlacement shop : arena.shopPlacements)
            shopsByTeam.computeIfAbsent(shop.teamId(), ignored -> new ArrayList<>()).add(shop);
        if (arena.shopPlacements.size() != shopVillagers.size())
            throw new IllegalStateException("Не все созданные жители зарегистрированы для проверки");

        Map<Integer, List<Location>> teamSpawns = new HashMap<>();
        for (int teamId : activeTeams) {
            BaseLayout layout = arena.baseLayouts.get(teamId);
            List<Player> members = rosters.get(teamId);
            int slots = layout.playerCount();
            TeamInfo team = TeamInfo.byId(teamId);
            if (team == null) throw new IllegalStateException("Неизвестная команда базы: " + teamId);
            int expectedChestCount = layout.playerCount();
            for (int chestSlot = 0; chestSlot < expectedChestCount; chestSlot++) {
                int chestZ = switch (chestSlot) {
                    case 0 -> 1;
                    case 1 -> 9;
                    case 2 -> BASE_TANGENT_LENGTH + 1;
                    default -> throw new IllegalStateException("Неизвестное место двойного сундука: " + chestSlot);
                };
                for (int half = 0; half < 2; half++) {
                    int[] chestOffset = transformBaseCell(8 + half, chestZ, layout.side(), arena);
                    Block chest = arena.world.getBlockAt(arena.minX + arena.size / 2 + chestOffset[0],
                            arena.baseFloorY(layout.side()) + 1, arena.minZ + arena.size / 2 + chestOffset[1]);
                    if (!arena.baseChests.contains(BlockKey.of(chest)) || chest.getType() != Material.CHEST
                            || !(chest.getBlockData() instanceof Chest chestData)
                            || chestData.getType() != (half == 0 ? Chest.Type.RIGHT : Chest.Type.LEFT)
                            || chestData.getFacing() != rotateFace(BlockFace.SOUTH, layout.side()))
                        throw new IllegalStateException("Сундук команды " + team.displayName
                                + " должен быть корректно объединённым двойным сундуком в нише у магазина");
                }
            }

            int blueprintTangentLength = baseBlueprintTangentLength(layout.playerCount());
            for (int layer = 0; layer < BASE_BLUEPRINT.length; layer++) {
                for (int z = 0; z < blueprintTangentLength; z++) {
                    for (int x = 0; x < BASE_RADIAL_WIDTH; x++) {
                        char mark = BASE_BLUEPRINT[layer][z].charAt(x);
                        int[] offset = transformBaseCell(x, z, layout.side(), arena);
                        Block block = arena.world.getBlockAt(arena.minX + arena.size / 2 + offset[0],
                                arena.baseFloorY(layout.side()) + layer,
                                arena.minZ + arena.size / 2 + offset[1]);
                        BlockKey blockKey = BlockKey.of(block);
                        Material expected;
                        if (arena.baseChests.contains(blockKey)) expected = Material.CHEST;
                        else if (layout.playerCount() >= 3 && isTrioSideConnectorCell(layer, x, z))
                            expected = Material.AIR;
                        else if (arena.exitTunnelAir.contains(blockKey) || arena.shopAccessAir.contains(blockKey)) expected = Material.AIR;
                        else if (arena.exitTunnelStone.contains(blockKey)) expected = Material.STONE;
                        else expected = switch (mark) {
                            case '.' -> Material.AIR;
                            case '#' -> !arena.isInsideBox(block.getX(), block.getY(), block.getZ())
                                    || arena.isArenaShellBlock(block.getX(), block.getY(), block.getZ())
                                    ? Material.BEDROCK : Material.STONE;
                            case 's' -> Material.STONE;
                            case 'b', 'h' -> team.bed;
                            case 'C' -> Material.AIR;
                            case 'S' -> Material.BIRCH_WALL_SIGN;
                            case '_', 'T' -> Material.STONE_BRICK_SLAB;
                            default -> throw new IllegalStateException("Неизвестный символ схемы базы: " + mark);
                        };
                        if (block.getType() != expected)
                            throw new IllegalStateException("Схема базы " + team.displayName + " не совпала в "
                                    + block.getX() + "," + block.getY() + "," + block.getZ() + ": ожидалось "
                                    + expected + ", найдено " + block.getType());
                        if ((mark == 'b' || mark == 'h') && (layout.duo() || z < 7)) {
                            Bed bed = (Bed) block.getBlockData();
                            Bed.Part expectedPart = mark == 'b' ? Bed.Part.FOOT : Bed.Part.HEAD;
                            if (bed.getPart() != expectedPart || bed.getFacing() != rotateFace(BlockFace.EAST, layout.side()))
                                throw new IllegalStateException("Неверно развернута кровать базы " + team.displayName);
                        }
                        boolean slabOverriddenByPassage = arena.exitTunnelAir.contains(blockKey)
                                || arena.exitTunnelStone.contains(blockKey) || arena.shopAccessAir.contains(blockKey);
                        if ((mark == '_' || mark == 'T') && !slabOverriddenByPassage
                                && (layout.duo() || z < 7)) {
                            String expectedType = mark == 'T' ? "type=top" : "type=bottom";
                            if (!block.getBlockData().getAsString().contains(expectedType))
                                throw new IllegalStateException("Неверная высота плиты в базе " + team.displayName
                                        + " в " + blockKey + ": ожидалось " + expectedType + ", найдено "
                                        + block.getBlockData().getAsString());
                        }
                    }
                }
            }

            if (layout.playerCount() >= 3) {
                for (int layer = 0; layer < TRIO_EXTENSION_BLUEPRINT.length; layer++) {
                    for (int extensionZ = 0; extensionZ < TRIO_SIDE_EXTENSION_TANGENT_LENGTH; extensionZ++) {
                        int tangent = BASE_TANGENT_LENGTH + extensionZ;
                        for (int x = 0; x < BASE_RADIAL_WIDTH; x++) {
                            char mark = TRIO_EXTENSION_BLUEPRINT[layer][extensionZ].charAt(x);
                            int[] offset = transformBaseCell(x, tangent, layout.side(), arena);
                            Block block = arena.world.getBlockAt(arena.minX + arena.size / 2 + offset[0],
                                    arena.baseFloorY(layout.side()) + layer,
                                    arena.minZ + arena.size / 2 + offset[1]);
                            BlockKey key = BlockKey.of(block);
                            if (!arena.baseFootprint.contains(key))
                                throw new IllegalStateException("Боковое крыло третьего места отсутствует в отпечатке: " + key);
                            Material expected = arena.baseChests.contains(key) ? Material.CHEST
                                    : arena.shopAccessAir.contains(key) ? Material.AIR
                                    : switch (mark) {
                                        case '.' -> Material.AIR;
                                        case '#' -> !arena.isInsideBox(block.getX(), block.getY(), block.getZ())
                                                || arena.isArenaShellBlock(block.getX(), block.getY(), block.getZ())
                                                ? Material.BEDROCK : Material.STONE;
                                        case 's' -> Material.STONE;
                                        case 'b', 'h' -> team.bed;
                                        case 'C' -> Material.AIR;
                                        case 'S' -> Material.BIRCH_WALL_SIGN;
                                        case '_', 'T' -> Material.STONE_BRICK_SLAB;
                                        default -> throw new IllegalStateException("Неизвестная ячейка бокового крыла: " + mark);
                                    };
                            if (block.getType() != expected)
                                throw new IllegalStateException("Боковое крыло базы " + team.displayName + " не совпало в "
                                        + key + ": ожидалось " + expected + ", найдено " + block.getType());
                            if (mark == 'b' || mark == 'h') {
                                Bed bed = (Bed) block.getBlockData();
                                Bed.Part expectedPart = mark == 'b' ? Bed.Part.FOOT : Bed.Part.HEAD;
                                if (bed.getPart() != expectedPart
                                        || bed.getFacing() != rotateFace(BlockFace.EAST, layout.side()))
                                    throw new IllegalStateException("Неверно ориентирована кровать бокового крыла: " + key);
                            }
                            if (mark == '_' || mark == 'T') {
                                String expectedType = mark == 'T' ? "type=top" : "type=bottom";
                                if (!block.getBlockData().getAsString().contains(expectedType))
                                    throw new IllegalStateException("Неверная высота плиты бокового крыла: " + key);
                            }
                        }
                    }
                }
                for (int layer = 1; layer <= 3; layer++) {
                    for (int radial = 2; radial <= 4; radial++) {
                        for (int tangent = 13; tangent <= 14; tangent++) {
                            int[] offset = transformBaseCell(radial, tangent, layout.side(), arena);
                            Block block = arena.world.getBlockAt(arena.minX + arena.size / 2 + offset[0],
                                    arena.baseFloorY(layout.side()) + layer,
                                    arena.minZ + arena.size / 2 + offset[1]);
                            if (!arena.trioSideConnectorAir.contains(BlockKey.of(block)) || !block.getType().isAir())
                                throw new IllegalStateException("Проход в боковое крыло третьего игрока закрыт: "
                                        + BlockKey.of(block));
                        }
                    }
                }
            }

            List<Location> spawns = new ArrayList<>();
            for (int slot = 0; slot < slots; slot++) {
                Location spawn = arena.playerSpawn(layout.side(), slot);
                if (!arena.contains(spawn) || !arena.isSafeStanding(spawn))
                    throw new IllegalStateException("Небезопасный спавн " + (layout.duo() ? "дуо" : "соло")
                            + " базы команды " + team.displayName + " (место " + (slot + 1) + ")");
                spawns.add(spawn);
            }
            Location exit = arena.baseExits.get(teamId);
            if (exit == null || !arena.isInsideBox(exit.getBlockX(), exit.getBlockY(), exit.getBlockZ())
                    || !arena.isSafeStanding(exit)
                    || spawns.stream().anyMatch(spawn -> !arena.isConnectedStanding(spawn, exit)))
                throw new IllegalStateException("Из " + team.displayName + " базы нет безопасного прохода для каждого тиммейта");
            if (layout.playerCount() >= 2) {
                for (int first = 0; first < spawns.size(); first++) {
                    for (int second = first + 1; second < spawns.size(); second++) {
                        double maxTeamSpawnDistanceSquared = layout.playerCount() >= 3
                                ? MAX_TRIO_TEAM_SPAWN_DISTANCE_SQUARED : 225.0;
                        if (spawns.get(first).distanceSquared(spawns.get(second)) > maxTeamSpawnDistanceSquared)
                            throw new IllegalStateException("Спавны тиммейтов далеко друг от друга: " + team.displayName);
                    }
                }
                if (!arena.areTeamSpawnsConnected(layout.side(), layout.playerCount()))
                    throw new IllegalStateException("Проход между спавнами тиммейтов закрыт: " + team.displayName);
            }
            for (int member = 0; member < members.size(); member++) {
                Participant participant = participants.get(members.get(member).getUniqueId());
                if (participant == null || participant.spawn.distanceSquared(spawns.get(member)) > 0.01
                        || participant.base == null || !participant.base.alive
                        || !participant.id.equals(participant.base.ownerId) || participant.base.teamId != teamId)
                    throw new IllegalStateException("Игрок не привязан к своей кровати/спавну: " + members.get(member).getName());
                int chestZ = switch (member) {
                    case 0 -> 1;
                    case 1 -> 9;
                    case 2 -> BASE_TANGENT_LENGTH + 1;
                    default -> throw new IllegalStateException("Неизвестное место двойного сундука: " + member);
                };
                int[] chestOffset = transformBaseCell(8, chestZ, layout.side(), arena);
                int[] pairedChestOffset = transformBaseCell(9, chestZ, layout.side(), arena);
                Block expectedChest = arena.world.getBlockAt(arena.minX + arena.size / 2 + chestOffset[0],
                        arena.baseFloorY(layout.side()) + 1, arena.minZ + arena.size / 2 + chestOffset[1]);
                Block pairedChest = arena.world.getBlockAt(arena.minX + arena.size / 2 + pairedChestOffset[0],
                        arena.baseFloorY(layout.side()) + 1, arena.minZ + arena.size / 2 + pairedChestOffset[1]);
                if (participant.base.chest.getType() != Material.CHEST
                        || !BlockKey.of(participant.base.chest).equals(BlockKey.of(expectedChest))
                        || !Objects.equals(arena.chestOwners.get(BlockKey.of(expectedChest)), participant.id)
                        || !Objects.equals(arena.chestOwners.get(BlockKey.of(pairedChest)), participant.id)
                        || !(expectedChest.getBlockData() instanceof Chest chestData)
                        || chestData.getType() != Chest.Type.RIGHT || chestData.getFacing() != rotateFace(BlockFace.SOUTH, layout.side())
                        || !(pairedChest.getBlockData() instanceof Chest pairedChestData)
                        || pairedChestData.getType() != Chest.Type.LEFT
                        || pairedChestData.getFacing() != rotateFace(BlockFace.SOUTH, layout.side()))
                    throw new IllegalStateException("Двойной сундук игрока должен быть правильно объединён и принадлежать ему: "
                            + members.get(member).getName());
                if (participant.id.equals(members.get(member).getUniqueId())
                        && participant.original == null)
                    throw new IllegalStateException("Не сохранено состояние игрока перед матчем");
            }
            teamSpawns.put(teamId, spawns);

            List<ShopPlacement> teamShops = shopsByTeam.getOrDefault(teamId, List.of());
            int expectedShops = layout.playerCount();
            if (teamShops.size() != expectedShops)
                throw new IllegalStateException("Неверное число торговцев у " + team.displayName + ": " + teamShops.size());
            long fullCatalogSize = offers.size();
            if (fullCatalogSize == 0)
                throw new IllegalStateException("Полный каталог магазина пустой");
            for (int index = 0; index < expectedShops; index++) {
                final int shopIndex = index;
                Location expectedLocation = arena.traderLocation(layout.side(), index);
                ShopPlacement placement = teamShops.stream()
                        .filter(shop -> shop.category() == -1
                                && shop.location().distanceSquared(expectedLocation) < 0.01)
                        .findFirst().orElseThrow(() -> new IllegalStateException("Не найден житель-магазин "
                                + (shopIndex + 1) + " команды " + team.displayName));
                Entity entity = Bukkit.getEntity(placement.villagerId());
                if (!(entity instanceof Villager villager) || !villager.isValid()
                        || !villager.getWorld().equals(arena.world)
                        || villager.getLocation().distanceSquared(expectedLocation) > 0.01
                        || Math.abs((expectedLocation.getX() - Math.floor(expectedLocation.getX())) - 0.5) > 0.001
                        || Math.abs((expectedLocation.getZ() - Math.floor(expectedLocation.getZ())) - 0.5) > 0.001
                        || !villager.getPersistentDataContainer().has(npcKey, PersistentDataType.BYTE)
                        || villager.getProfession() != Villager.Profession.NONE
                        || !villager.isInvulnerable()
                        || !Objects.equals(villager.getPersistentDataContainer().get(shopCategoryKey, PersistentDataType.BYTE), (byte) -1)
                        || !arena.isSafeStanding(expectedLocation)
                        || !arena.isConnectedStanding(spawns.get(Math.min(index, spawns.size() - 1)), expectedLocation))
                    throw new IllegalStateException("Житель-магазин не появился на своей площадке команды " + team.displayName);
            }
        }
        List<List<Location>> teamSpawnGroups = new ArrayList<>(teamSpawns.values());
        Set<Integer> assignedSides = new HashSet<>();
        Set<Integer> assignedLanes = new HashSet<>();
        Set<BlockKey> uniqueSpawnBlocks = new HashSet<>();
        if (previousBaseHeightVariant == null)
            throw new IllegalStateException("Для матча не выбран вариант высоты баз");
        Set<Integer> assignedFloors = new HashSet<>();
        for (int teamId : activeTeams) {
            BasePlacement placement = arena.basePlacementsByTeam.get(teamId);
            if (placement == null || !assignedFloors.add(placement.floorY())
                    || !assignedSides.add(placement.side()) || !assignedLanes.add(placement.lateralOffset()))
                throw new IllegalStateException("Команды должны иметь разные стороны, места и высоты баз");
            for (Location spawn : teamSpawns.getOrDefault(teamId, List.of())) {
                if (!uniqueSpawnBlocks.add(new BlockKey(spawn.getBlockX(), spawn.getBlockY(), spawn.getBlockZ())))
                    throw new IllegalStateException("Два игрока получили одинаковую точку спавна");
            }
        }
        for (int i = 0; i < teamSpawnGroups.size(); i++) {
            for (int j = i + 1; j < teamSpawnGroups.size(); j++) {
                for (Location firstSpawn : teamSpawnGroups.get(i)) {
                    for (Location secondSpawn : teamSpawnGroups.get(j)) {
                        if (firstSpawn.distanceSquared(secondSpawn) <= MIN_TEAM_SPAWN_DISTANCE_SQUARED)
                            throw new IllegalStateException("Спавны разных команд должны быть не ближе 50 блоков друг к другу");
                    }
                }
            }
        }
        for (Player player : players) {
            Participant participant = participants.get(player.getUniqueId());
            if (participant == null || !player.getWorld().equals(arena.world)
                    || player.getLocation().distanceSquared(participant.spawn) > 0.01)
                throw new IllegalStateException("Игрок не перенесён на проверенный спавн базы: " + player.getName());
        }
        getLogger().info("Проверка матча пройдена: " + activeTeams.size() + " базы, " + shopVillagers.size()
                + " торговцев, спавны/кровати/проходы проверены; коробка заполнена камнем, кроме схем баз.");
    }

    private HeightVariant drawHeightVariant(Random random) {
        if (remainingHeightVariants.isEmpty()) {
            remainingHeightVariants.addAll(BASE_HEIGHT_VARIANTS);
            Collections.shuffle(remainingHeightVariants, random);
            if (previousBaseHeightVariant != null && remainingHeightVariants.size() > 1
                    && remainingHeightVariants.get(0) == previousBaseHeightVariant)
                Collections.swap(remainingHeightVariants, 0, 1);
        }
        return remainingHeightVariants.remove(0);
    }

    private Map<Integer, BasePlacement> planTeamBasePlacements(GameArena arena, Map<Integer, List<Player>> rosters) {
        List<Integer> teamIds = new ArrayList<>(rosters.keySet());
        Collections.sort(teamIds);
        if (teamIds.isEmpty()) return Map.of();

        List<List<Integer>> sideAssignments = new ArrayList<>(permutations(List.of(0, 1, 2, 3), teamIds.size()));
        if (teamIds.size() == 2)
            sideAssignments.removeIf(sides -> Math.abs(sides.get(0) - sides.get(1)) != 2);
        List<List<Integer>> laneAssignments = new ArrayList<>(permutations(List.of(-20, -7, 7, 20), teamIds.size()));

        Random random = new Random();
        // Keep the shuffled five-match height cycle, then assign a different level to every team.
        HeightVariant selectedHeightVariant = drawHeightVariant(random);
        int cycleHeightIndex = BASE_HEIGHT_VARIANTS.indexOf(selectedHeightVariant);
        List<List<Integer>> heightAssignments = new ArrayList<>(permutations(List.of(0, 1, 2, 3, 4), teamIds.size()));
        heightAssignments.removeIf(heights -> !heights.contains(cycleHeightIndex));
        // With two teams, use adjacent levels from the five-height cycle instead of
        // repeatedly maximizing vertical distance by putting one base at each extreme.
        if (teamIds.size() == 2)
            heightAssignments.removeIf(heights -> Math.abs(heights.get(0) - heights.get(1)) > 1);

        List<PlacementCandidate> candidates = collectFarPlacementCandidates(
                arena, rosters, teamIds, sideAssignments, laneAssignments, heightAssignments);
        if (candidates.isEmpty())
            throw new IllegalStateException("Не найдено размещение баз дальше 50 блоков друг от друга; близкие варианты исключены (0%)");

        PlacementCandidate selected = candidates.get(random.nextInt(candidates.size()));
        Map<Integer, BasePlacement> placements = selected.placements();
        getLogger().info("Расстановка баз для матча рассчитана.");

        Set<Integer> uniqueSides = new HashSet<>();
        Set<Integer> uniqueFloors = new HashSet<>();
        for (BasePlacement placement : placements.values()) {
            if (!uniqueSides.add(placement.side()) || !uniqueFloors.add(placement.floorY()))
                throw new IllegalStateException("Две команды получили одну сторону или высоту арены");
        }
        if (placements.size() != teamIds.size() || uniqueSides.size() != teamIds.size()
                || uniqueFloors.size() != teamIds.size())
            throw new IllegalStateException("Не удалось назначить каждой команде отдельную сторону, место и высоту базы");
        previousBasePlacements.putAll(placements);
        previousBaseHeightVariant = selectedHeightVariant;
        return placements;
    }

    private List<PlacementCandidate> collectFarPlacementCandidates(GameArena arena,
            Map<Integer, List<Player>> rosters, List<Integer> teamIds,
            List<List<Integer>> sideAssignments, List<List<Integer>> laneAssignments,
            List<List<Integer>> heightAssignments) {
        List<PlacementCandidate> candidates = new ArrayList<>();
        double bestMinimumDistanceSquared = -1.0;
        for (List<Integer> sides : sideAssignments) {
            for (List<Integer> lanes : laneAssignments) {
                for (List<Integer> heights : heightAssignments) {
                    Map<Integer, BasePlacement> placements = new LinkedHashMap<>();
                    for (int index = 0; index < teamIds.size(); index++) {
                        int floorY = baseFloorYForVariant(arena, BASE_HEIGHT_VARIANTS.get(heights.get(index)));
                        placements.put(teamIds.get(index), new BasePlacement(sides.get(index), lanes.get(index), floorY));
                    }
                    double minimumDistanceSquared = minimumTeamSpawnDistanceSquared(arena, placements, rosters);
                    if (minimumDistanceSquared <= MIN_TEAM_SPAWN_DISTANCE_SQUARED) continue;
                    if (minimumDistanceSquared > bestMinimumDistanceSquared + 0.0001) {
                        candidates.clear();
                        bestMinimumDistanceSquared = minimumDistanceSquared;
                    }
                    if (Math.abs(minimumDistanceSquared - bestMinimumDistanceSquared) < 0.0001)
                        candidates.add(new PlacementCandidate(Map.copyOf(placements), minimumDistanceSquared));
                }
            }
        }
        return candidates;
    }

    private int baseFloorYForVariant(GameArena arena, HeightVariant variant) {
        int minFloorY = arena.baseY + 1;
        int maxFloorY = arena.baseY + arena.height - 6;
        int span = maxFloorY - minFloorY;
        return switch (variant) {
            case LOWEST -> minFloorY;
            case LOW -> minFloorY + span / 4;
            case MIDDLE -> minFloorY + span / 2;
            case HIGH -> minFloorY + (span * 3) / 4;
            case HIGHEST -> maxFloorY;
        };
    }

    private double minimumTeamSpawnDistanceSquared(GameArena arena, Map<Integer, BasePlacement> placements,
                                                     Map<Integer, List<Player>> rosters) {
        List<Integer> teamIds = new ArrayList<>(placements.keySet());
        Collections.sort(teamIds);
        if (teamIds.size() == 1) {
            int teamId = teamIds.get(0);
            BasePlacement placement = placements.get(teamId);
            int slots = basePlayerSlots(rosters.get(teamId));
            double centerX = arena.minX + arena.size / 2.0;
            double centerY = arena.baseY + arena.height / 2.0;
            double centerZ = arena.minZ + arena.size / 2.0;
            double minimumFromCenter = Double.MAX_VALUE;
            for (int slot = 0; slot < slots; slot++) {
                int[] offset = transformBaseCell(baseSpawnXForSlot(slot), baseSpawnZForSlot(slot),
                        placement.side(), arena, placement.lateralOffset());
                double dx = arena.minX + arena.size / 2.0 + offset[0] + 0.5 - centerX;
                double dy = placement.floorY() + 1.0 - centerY;
                double dz = arena.minZ + arena.size / 2.0 + offset[1] + 0.5 - centerZ;
                minimumFromCenter = Math.min(minimumFromCenter, dx * dx + dy * dy + dz * dz);
            }
            return minimumFromCenter;
        }
        double minimum = Double.MAX_VALUE;
        for (int firstIndex = 0; firstIndex < teamIds.size(); firstIndex++) {
            int firstTeam = teamIds.get(firstIndex);
            BasePlacement firstPlacement = placements.get(firstTeam);
            int firstSlots = basePlayerSlots(rosters.get(firstTeam));
            for (int secondIndex = firstIndex + 1; secondIndex < teamIds.size(); secondIndex++) {
                int secondTeam = teamIds.get(secondIndex);
                BasePlacement secondPlacement = placements.get(secondTeam);
                int secondSlots = basePlayerSlots(rosters.get(secondTeam));
                for (int firstSlot = 0; firstSlot < firstSlots; firstSlot++) {
                    int[] firstOffset = transformBaseCell(baseSpawnXForSlot(firstSlot), baseSpawnZForSlot(firstSlot),
                            firstPlacement.side(), arena, firstPlacement.lateralOffset());
                    for (int secondSlot = 0; secondSlot < secondSlots; secondSlot++) {
                        int[] secondOffset = transformBaseCell(baseSpawnXForSlot(secondSlot), baseSpawnZForSlot(secondSlot),
                                secondPlacement.side(), arena, secondPlacement.lateralOffset());
                        double dx = firstOffset[0] - secondOffset[0];
                        double dy = firstPlacement.floorY() - secondPlacement.floorY();
                        double dz = firstOffset[1] - secondOffset[1];
                        minimum = Math.min(minimum, dx * dx + dy * dy + dz * dz);
                    }
                }
            }
        }
        return minimum;
    }

    private List<List<Integer>> permutations(List<Integer> values, int length) {
        List<List<Integer>> result = new ArrayList<>();
        collectPermutations(values, length, new ArrayList<>(), new HashSet<>(), result);
        return result;
    }

    private void collectPermutations(List<Integer> values, int length, List<Integer> current,
                                     Set<Integer> used, List<List<Integer>> result) {
        if (current.size() == length) {
            result.add(new ArrayList<>(current));
            return;
        }
        for (int value : values) {
            if (!used.add(value)) continue;
            current.add(value);
            collectPermutations(values, length, current, used, result);
            current.remove(current.size() - 1);
            used.remove(value);
        }
    }

    private int[] transformBaseCell(int x, int z, int turns, GameArena arena) {
        return transformBaseCell(x, z, turns, arena, arena.lateralOffset(turns));
    }

    private int[] transformBaseCell(int x, int z, int turns, GameArena arena, int lateralOffset) {
        // Put bases on different faces and spread them along each face; lateralOffset shifts along the wall.
        int centerX = arena.minX + arena.size / 2;
        int centerZ = arena.minZ + arena.size / 2;
        int maxX = arena.minX + arena.size - 1;
        int maxZ = arena.minZ + arena.size - 1;
        return switch (Math.floorMod(turns, 4)) {
            case 0 -> new int[] { maxX - 7 + x, centerZ - 19 + z + lateralOffset };
            case 1 -> new int[] { centerX + 18 - z + lateralOffset, maxZ - 7 + x };
            case 2 -> new int[] { arena.minX + 7 - x, centerZ + 18 - z + lateralOffset };
            default -> new int[] { centerX - 19 + z + lateralOffset, arena.minZ + 7 - x };
        };
    }

    private float yawForFacing(BlockFace face) {
        return switch (face) {
            case SOUTH -> 0f;
            case WEST -> 90f;
            case NORTH -> 180f;
            case EAST -> 270f;
            default -> 0f;
        };
    }

    private BlockFace rotateFace(BlockFace face, int turns) {
        for (int i = 0; i < turns; i++) {
            face = switch (face) {
                case NORTH -> BlockFace.EAST;
                case EAST -> BlockFace.SOUTH;
                case SOUTH -> BlockFace.WEST;
                case WEST -> BlockFace.NORTH;
                default -> face;
            };
        }
        return face;
    }

    private void preparePlayer(Player player, Participant participant) {
        player.closeInventory();
        player.setGameMode(GameMode.SURVIVAL);
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(LOBBY_HEALTH);
        player.setHealth(LOBBY_HEALTH);
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.setFireTicks(0);
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        player.getInventory().setItemInOffHand(null);
        for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
        applyNightVision(player);
        player.getInventory().setItem(0, new ItemStack(Material.WOODEN_PICKAXE));
        player.sendMessage(ChatColor.AQUA + "Инвентарь очищен; выдана деревянная кирка. Ночное зрение постоянно.");
    }

    private void applyNightVision(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, Integer.MAX_VALUE, 0, true, false, false));
    }

    private void refreshNightVision() {
        if (arena == null) return;
        for (Participant participant : participants.values()) {
            Player player = Bukkit.getPlayer(participant.id);
            if (player != null && player.getGameMode() != GameMode.SPECTATOR) applyNightVision(player);
        }
    }

    private void scheduleBedlessGlow(UUID ownerId) {
        Participant participant = participants.get(ownerId);
        if (arena == null || participant == null || participant.base == null || participant.base.alive
                || participant.eliminated) return;
        if (bedlessGlowTask == null) {
            bedlessGlowSecondsUntilActivation = (int) (MATCH_GLOW_INTERVAL_TICKS / 20L);
            bedlessGlowActiveSecondsRemaining = 0;
            BukkitRunnable cycle = new BukkitRunnable() {
                @Override
                public void run() {
                    tickBedlessGlowCycle();
                }
            };
            bedlessGlowTask = cycle.runTaskTimer(this, 20L, 20L);
        }
        if (bedlessGlowActiveSecondsRemaining > 0) {
            grantBedlessGlow(participant, bedlessGlowActiveSecondsRemaining);
        }
    }

    private void tickBedlessGlowCycle() {
        if (arena == null || ending) {
            clearAllBedlessGlowTasks();
            return;
        }
        if (bedlessGlowActiveSecondsRemaining > 0) {
            for (Map.Entry<UUID, Integer> entry : new ArrayList<>(bedlessGlowCountdowns.entrySet())) {
                UUID id = entry.getKey();
                Participant participant = participants.get(id);
                Player player = Bukkit.getPlayer(id);
                int secondsLeft = entry.getValue() - 1;
                if (participant == null || participant.eliminated || participant.base == null || participant.base.alive) {
                    bedlessGlowCountdowns.remove(id);
                    continue;
                }
                if (secondsLeft <= 0) {
                    bedlessGlowCountdowns.remove(id);
                    if (player != null && player.isOnline())
                        player.sendMessage(ChatColor.GRAY + "Подсветка закончилась.");
                } else {
                    bedlessGlowCountdowns.put(id, secondsLeft);
                    if (player != null && player.isOnline())
                        player.sendMessage(ChatColor.GRAY + "Подсветка: " + secondsLeft + " сек.");
                }
            }
            bedlessGlowActiveSecondsRemaining--;
        }
        bedlessGlowSecondsUntilActivation--;
        if (bedlessGlowSecondsUntilActivation == MATCH_GLOW_WARNING_SECONDS
                && hasNonEliminatedBedlessPlayer()) {
            Bukkit.broadcastMessage(ChatColor.GOLD + "Внимание! Через 10 секунд игроки с разрушенной кроватью получат подсветку.");
        }
        if (bedlessGlowSecondsUntilActivation <= 0) {
            bedlessGlowActiveSecondsRemaining = MATCH_GLOW_DURATION_TICKS / 20;
            for (Participant participant : participants.values()) {
                if (participant.base != null && !participant.base.alive && !participant.eliminated)
                    grantBedlessGlow(participant, bedlessGlowActiveSecondsRemaining);
            }
            bedlessGlowSecondsUntilActivation = (int) (MATCH_GLOW_INTERVAL_TICKS / 20L);
        }
    }

    private boolean hasNonEliminatedBedlessPlayer() {
        for (Participant participant : participants.values()) {
            if (!participant.eliminated && participant.base != null && !participant.base.alive) return true;
        }
        return false;
    }

    private void grantBedlessGlow(Participant participant, int durationSeconds) {
        if (durationSeconds <= 0 || arena == null || participant.eliminated
                || participant.base == null || participant.base.alive) return;
        Player player = Bukkit.getPlayer(participant.id);
        if (player == null || !player.isOnline() || !player.getWorld().equals(arena.world)) return;
        int durationTicks = Math.min(MATCH_GLOW_DURATION_TICKS, durationSeconds * 20);
        player.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING,
                durationTicks, 0, true, false, false), true);
        player.sendMessage(ChatColor.GOLD + "Подсветка активирована: " + durationSeconds + " сек.");
        bedlessGlowCountdowns.put(participant.id, durationSeconds);
    }

    private void applyCurrentBedlessGlow(Participant participant, Player player) {
        if (bedlessGlowActiveSecondsRemaining <= 0 || participant.eliminated
                || participant.base == null || participant.base.alive
                || arena == null || !player.getWorld().equals(arena.world)) return;
        Integer secondsRemaining = bedlessGlowCountdowns.get(participant.id);
        if (secondsRemaining == null) {
            grantBedlessGlow(participant, bedlessGlowActiveSecondsRemaining);
            return;
        }
        if (secondsRemaining > 0) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING,
                    Math.min(MATCH_GLOW_DURATION_TICKS, secondsRemaining * 20), 0, true, false, false), true);
        }
    }

    private void clearAllBedlessGlowTasks() {
        if (bedlessGlowTask != null) {
            bedlessGlowTask.cancel();
            bedlessGlowTask = null;
        }
        bedlessGlowCountdowns.clear();
        bedlessGlowSecondsUntilActivation = 0;
        bedlessGlowActiveSecondsRemaining = 0;
    }

    private void spawnShopVillager(Location location, int teamId) {
        if (!arena.isSafeStanding(location))
            throw new IllegalStateException("Место жителя не является свободным блоком со сплошной опорой");
        Villager villager = (Villager) location.getWorld().spawnEntity(location, org.bukkit.entity.EntityType.VILLAGER);
        villager.setAdult();
        villager.setAgeLock(true);
        villager.setAI(false);
        villager.setInvulnerable(true);
        villager.setCollidable(false);
        villager.setCanPickupItems(false);
        villager.setProfession(Villager.Profession.NONE);
        villager.setPersistent(true);
        TeamInfo team = TeamInfo.byId(teamId);
        villager.setCustomName(ChatColor.GOLD + "Торговец — полный магазин · "
                + (team == null ? "База" : team.displayName + " команда"));
        villager.setCustomNameVisible(false);
        villager.getPersistentDataContainer().set(npcKey, PersistentDataType.BYTE, (byte) 1);
        villager.getPersistentDataContainer().set(shopCategoryKey, PersistentDataType.BYTE, (byte) -1);
        shopVillagers.add(villager.getUniqueId());
        arena.registerShop(villager, teamId, -1, location);
    }

    private void buildOffers() {
        offers.clear();
        ItemStack ironPick = enchantedTool(Material.IRON_PICKAXE, "Железная кирка · Эффективность II · Прочность I",
                Enchantment.EFFICIENCY, 2, Enchantment.UNBREAKING, 1);
        ItemStack diamondPick = enchantedTool(Material.DIAMOND_PICKAXE, "Алмазная кирка · Эффективность III · Прочность I",
                Enchantment.EFFICIENCY, 3, Enchantment.UNBREAKING, 1);
        ItemStack netheritePick = enchantedTool(Material.NETHERITE_PICKAXE, "Незеритовая кирка · Эффективность V · Прочность II",
                Enchantment.EFFICIENCY, 5, Enchantment.UNBREAKING, 2);
        ItemStack specialPick = makeThreeByThreePickaxe();
        ItemStack ironAxe = enchantedTool(Material.IRON_AXE, "Железный топор · Прочность II",
                Enchantment.UNBREAKING, 2);
        ItemStack diamondAxe = enchantedTool(Material.DIAMOND_AXE, "Алмазный топор · Острота I · Прочность II",
                Enchantment.SHARPNESS, 1, Enchantment.UNBREAKING, 2);
        ItemStack diamondShovel = enchantedTool(Material.DIAMOND_SHOVEL,
                "Алмазная лопата · Эффективность III · Прочность II",
                Enchantment.EFFICIENCY, 3, Enchantment.UNBREAKING, 2);
        ItemStack stoneSpear = enchantedTool(Material.STONE_SPEAR, "Каменное копьё");
        ItemStack ironSpear = enchantedTool(Material.IRON_SPEAR, "Железное копьё · Острота I · Прочность II",
                Enchantment.SHARPNESS, 1, Enchantment.UNBREAKING, 2);
        ItemStack diamondSpear = enchantedTool(Material.DIAMOND_SPEAR, "Алмазное копьё · Острота II · Прочность II",
                Enchantment.SHARPNESS, 2, Enchantment.UNBREAKING, 2);
        ItemStack netheriteSpear = enchantedTool(Material.NETHERITE_SPEAR, "Незеритовое копьё · Острота II · Прочность II",
                Enchantment.SHARPNESS, 2, Enchantment.UNBREAKING, 2);

        addOffer(0, "Каменная кирка", new ItemStack(Material.STONE_PICKAXE), cost(Material.COBBLESTONE, 32));
        addOffer(0, "Эндерняк ×12", new ItemStack(Material.END_STONE, 12), cost(Material.COBBLESTONE, 64));
        addOffer(0, "Обсидиан ×10", new ItemStack(Material.OBSIDIAN, 10),
                cost(Material.GOLD_INGOT, 2), cost(Material.COBBLESTONE, 32));
        addOffer(0, "Дубовые ступени ×8", new ItemStack(Material.OAK_STAIRS, 8), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Дубовые люки ×16", new ItemStack(Material.OAK_TRAPDOOR, 16), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Дубовые двери ×4", new ItemStack(Material.OAK_DOOR, 4), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Железные люки ×6", new ItemStack(Material.IRON_TRAPDOOR, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Дубовые кнопки ×4", new ItemStack(Material.OAK_BUTTON, 4), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Каменные кнопки ×4", new ItemStack(Material.STONE_BUTTON, 4), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Железные двери ×4", new ItemStack(Material.IRON_DOOR, 4), cost(Material.COBBLESTONE, 32));
        addOffer(0, "Дубовые нажимные плиты ×6", new ItemStack(Material.OAK_PRESSURE_PLATE, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Каменные полублоки ×16", new ItemStack(Material.STONE_SLAB, 16), cost(Material.COBBLESTONE, 8));
        addOffer(0, "Деревянные полублоки ×12", new ItemStack(Material.OAK_SLAB, 12), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Каменные ступени ×8", new ItemStack(Material.STONE_STAIRS, 8), cost(Material.COBBLESTONE, 8));
        addOffer(0, "Лестницы ×16", new ItemStack(Material.LADDER, 16), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Каменные нажимные плиты ×6", new ItemStack(Material.STONE_PRESSURE_PLATE, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Березовые таблички ×8", new ItemStack(Material.BIRCH_SIGN, 8), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Булыжниковая стена ×10", new ItemStack(Material.COBBLESTONE_WALL, 10), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Дубовый забор ×12", new ItemStack(Material.OAK_FENCE, 12), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Дубовая калитка ×6", new ItemStack(Material.OAK_FENCE_GATE, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Белый баннер ×6", new ItemStack(Material.WHITE_BANNER, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Белая шерсть ×8", new ItemStack(Material.WHITE_WOOL, 8), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Белые ковры ×12", new ItemStack(Material.WHITE_CARPET, 12), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Рамки ×6", new ItemStack(Material.ITEM_FRAME, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Эндер-жемчуг", new ItemStack(Material.ENDER_PEARL), cost(Material.IRON_INGOT, 2));
        addOffer(0, "Паутина ×4", new ItemStack(Material.COBWEB, 4), cost(Material.IRON_INGOT, 3));
        addOffer(0, "Печи ×4", new ItemStack(Material.FURNACE, 4), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Камень ×12", new ItemStack(Material.STONE, 12), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Магмовые блоки ×2", new ItemStack(Material.MAGMA_BLOCK, 2), cost(Material.COBBLESTONE, 32));
        addOffer(0, "Песок душ ×2", new ItemStack(Material.SOUL_SAND, 2), cost(Material.COBBLESTONE, 16));
        ItemStack markerBlock = new ItemStack(Material.STONE);
        ItemMeta markerMeta = markerBlock.getItemMeta();
        markerMeta.setDisplayName(ChatColor.YELLOW + "Обозначающий блок");
        markerMeta.getPersistentDataContainer().set(markerBlockKey, PersistentDataType.BYTE, (byte) 1);
        markerBlock.setItemMeta(markerMeta);
        addOffer(0, "Обозначающий блок", markerBlock, cost(Material.COBBLESTONE, 32));
        addOffer(0, "Березовая лодка ×4", new ItemStack(Material.BIRCH_BOAT, 4), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Нити ×16", new ItemStack(Material.STRING, 16), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Песок ×16", new ItemStack(Material.SAND, 16), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Слизневые блоки ×8", new ItemStack(Material.SLIME_BLOCK, 8), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Медовые блоки ×8", new ItemStack(Material.HONEY_BLOCK, 8), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Стойки для брони ×4", new ItemStack(Material.ARMOR_STAND, 4), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Вагонетки с воронкой ×4", new ItemStack(Material.HOPPER_MINECART, 4), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Рельсы ×12", new ItemStack(Material.RAIL, 12), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Компостер", new ItemStack(Material.COMPOSTER), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Заострённые капельники ×3", new ItemStack(Material.POINTED_DRIPSTONE, 3), cost(Material.IRON_INGOT, 3));
        addOffer(0, "Крюки для растяжки ×6", new ItemStack(Material.TRIPWIRE_HOOK, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Рычаги ×4", new ItemStack(Material.LEVER, 4), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Редстоуновая пыль ×32", new ItemStack(Material.REDSTONE, 32), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Поршни ×6", new ItemStack(Material.PISTON, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Липкие поршни ×6", new ItemStack(Material.STICKY_PISTON, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Редстоуновые факелы ×6", new ItemStack(Material.REDSTONE_TORCH, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Редстоуновые блоки ×2", new ItemStack(Material.REDSTONE_BLOCK, 2), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Редстоуновые повторители ×5", new ItemStack(Material.REPEATER, 5), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Редстоуновые компараторы ×5", new ItemStack(Material.COMPARATOR, 5), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Воронки ×4", new ItemStack(Material.HOPPER, 4), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Выбрасыватели ×4", new ItemStack(Material.DROPPER, 4), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Наблюдатели ×6", new ItemStack(Material.OBSERVER, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Раздатчики ×6", new ItemStack(Material.DISPENSER, 6), cost(Material.COBBLESTONE, 16));
        addOffer(0, "Ведро воды", new ItemStack(Material.WATER_BUCKET), cost(Material.IRON_INGOT, 2));
        addOffer(0, "Ведро лавы", new ItemStack(Material.LAVA_BUCKET), cost(Material.IRON_INGOT, 3));
        addOffer(0, "Железный слиток", new ItemStack(Material.IRON_INGOT), cost(Material.COBBLESTONE, 32));
        addOffer(0, "Железная кирка · Эффективность II · Прочность I", ironPick,
                cost(Material.COBBLESTONE, 64), cost(Material.IRON_INGOT, 2));
        addOffer(0, "Железный топор · Прочность II", ironAxe,
                cost(Material.IRON_INGOT, 1), cost(Material.COBBLESTONE, 32));
        addOffer(0, "Алмазный топор · Острота I · Прочность II", diamondAxe,
                cost(Material.GOLD_INGOT, 2), cost(Material.COBBLESTONE, 32));
        addOffer(0, "Алмазная лопата · Эффективность III · Прочность II", diamondShovel,
                cost(Material.IRON_INGOT, 1), cost(Material.COBBLESTONE, 32));
        addOffer(0, "Золотой слиток", new ItemStack(Material.GOLD_INGOT),
                cost(Material.COBBLESTONE, 64), cost(Material.IRON_INGOT, 2));
        addOffer(0, "Алмазная кирка · Эффективность III · Прочность I", diamondPick,
                cost(Material.COBBLESTONE, 64), cost(Material.GOLD_INGOT, 3));
        addOffer(0, "Незеритовая кирка · Эффективность V · Прочность II", netheritePick,
                cost(diamondPick, 1), cost(Material.GOLD_INGOT, 5));
        addOffer(0, "Несокрушимая 3×3×3 · Эффективность IV", specialPick,
                cost(netheritePick, 1), cost(Material.GOLD_INGOT, 6));

        ItemStack ironChest = enchantedArmor(Material.IRON_CHESTPLATE, "Железный нагрудник · Защита I · Прочность I",
                Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, 1);
        ItemStack diamondLegs = enchantedArmor(Material.DIAMOND_LEGGINGS, "Алмазные поножи · Защита I · Прочность I",
                Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, 1);
        ItemStack ironHelmet = enchantedArmor(Material.IRON_HELMET, "Железный шлем · Прочность I", Enchantment.UNBREAKING, 1);
        ItemStack ironBoots = enchantedArmor(Material.IRON_BOOTS, "Железные ботинки · Прочность I", Enchantment.UNBREAKING, 1);
        ItemStack diamondHelmet = enchantedArmor(Material.DIAMOND_HELMET, "Алмазный шлем · Прочность II", Enchantment.UNBREAKING, 2);
        ItemStack diamondBoots = enchantedArmor(Material.DIAMOND_BOOTS, "Алмазные ботинки · Прочность II", Enchantment.UNBREAKING, 2);
        ItemStack ironLegs = enchantedArmor(Material.IRON_LEGGINGS, "Железные поножи · Защита I · Прочность I",
                Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, 1);
        ItemStack diamondChest = enchantedArmor(Material.DIAMOND_CHESTPLATE, "Алмазный нагрудник · Защита I · Прочность I",
                Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, 1);
        ItemStack netheriteHelmet = enchantedArmor(Material.NETHERITE_HELMET, "Незеритовый шлем · Защита I · Прочность II",
                Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, 2);
        ItemStack netheriteChest = enchantedArmor(Material.NETHERITE_CHESTPLATE, "Незеритовый нагрудник · Защита I · Прочность II",
                Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, 2);
        ItemStack netheriteLegs = enchantedArmor(Material.NETHERITE_LEGGINGS, "Незеритовые поножи · Защита I · Прочность II",
                Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, 2);
        ItemStack netheriteBoots = enchantedArmor(Material.NETHERITE_BOOTS, "Незеритовые ботинки · Защита I · Прочность II",
                Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, 2);

        addOffer(1, "Медные поножи", new ItemStack(Material.COPPER_LEGGINGS), cost(Material.COBBLESTONE, 32));
        addOffer(1, "Медный нагрудник", new ItemStack(Material.COPPER_CHESTPLATE), cost(Material.COBBLESTONE, 64));
        addOffer(1, "Медный шлем", new ItemStack(Material.COPPER_HELMET), cost(Material.COBBLESTONE, 32));
        addOffer(1, "Медные ботинки", new ItemStack(Material.COPPER_BOOTS), cost(Material.COBBLESTONE, 32));
        addOffer(1, "Железный нагрудник · Защита I · Прочность I", ironChest, cost(Material.COBBLESTONE, 128));
        addOffer(1, "Железные поножи · Защита I · Прочность I", ironLegs,
                cost(Material.COBBLESTONE, 64), cost(Material.IRON_INGOT, 2));
        addOffer(1, "Железный шлем · Прочность I", ironHelmet,
                cost(Material.COBBLESTONE, 32), cost(Material.IRON_INGOT, 2));
        addOffer(1, "Железные ботинки · Прочность I", ironBoots,
                cost(Material.COBBLESTONE, 32), cost(Material.IRON_INGOT, 2));
        addOffer(1, "Алмазные поножи · Защита I · Прочность I", diamondLegs,
                cost(Material.COBBLESTONE, 64), cost(Material.GOLD_INGOT, 2));
        addOffer(1, "Алмазный нагрудник · Защита I · Прочность I", diamondChest,
                cost(Material.COBBLESTONE, 128), cost(Material.GOLD_INGOT, 2));
        addOffer(1, "Алмазный шлем · Прочность II", diamondHelmet,
                cost(Material.COBBLESTONE, 64), cost(Material.GOLD_INGOT, 2));
        addOffer(1, "Алмазные ботинки · Прочность II", diamondBoots,
                cost(Material.COBBLESTONE, 64), cost(Material.GOLD_INGOT, 2));
        addOffer(1, "Незеритовый шлем · Защита I · Прочность II", netheriteHelmet,
                cost(diamondHelmet, 1), cost(Material.GOLD_INGOT, 2));
        addOffer(1, "Незеритовый нагрудник · Защита I · Прочность II", netheriteChest,
                cost(diamondChest, 1), cost(Material.GOLD_INGOT, 3));
        addOffer(1, "Незеритовые поножи · Защита I · Прочность II", netheriteLegs,
                cost(diamondLegs, 1), cost(Material.GOLD_INGOT, 3));
        addOffer(1, "Незеритовые ботинки · Защита I · Прочность II", netheriteBoots,
                cost(diamondBoots, 1), cost(Material.GOLD_INGOT, 3));

        ItemStack knockbackStick = enchantedTool(Material.STICK, "Палка · Отдача II", Enchantment.KNOCKBACK, 2);
        ItemStack fishingRod = enchantedTool(Material.FISHING_ROD, "Удочка · Прочность II", Enchantment.UNBREAKING, 2);
        ItemStack ironSword = enchantedTool(Material.IRON_SWORD, "Железный меч · Прочность I", Enchantment.UNBREAKING, 1);
        ItemStack diamondSword = enchantedTool(Material.DIAMOND_SWORD, "Алмазный меч · Острота I · Прочность I",
                Enchantment.SHARPNESS, 1, Enchantment.UNBREAKING, 1);
        ItemStack netheriteSword = enchantedTool(Material.NETHERITE_SWORD, "Незеритовый меч · Острота I · Прочность II",
                Enchantment.SHARPNESS, 1, Enchantment.UNBREAKING, 2);
        addOffer(1, "Каменный меч", new ItemStack(Material.STONE_SWORD), cost(Material.COBBLESTONE, 32));
        addOffer(1, "Железный меч · Прочность I", ironSword, cost(Material.COBBLESTONE, 64), cost(Material.IRON_INGOT, 1));
        addOffer(1, "Алмазный меч · Острота I · Прочность I", diamondSword,
                cost(Material.COBBLESTONE, 64), cost(Material.GOLD_INGOT, 2));
        addOffer(1, "Незеритовый меч · Острота I · Прочность II", netheriteSword,
                cost(diamondSword, 1), cost(Material.GOLD_INGOT, 3));
        addOffer(1, "Палка · Отдача II", knockbackStick,
                cost(Material.IRON_INGOT, 3), cost(Material.COBBLESTONE, 32));
        addOffer(0, "Удочка · Прочность II", fishingRod, cost(Material.IRON_INGOT, 1));
        addOffer(1, "Каменное копьё", stoneSpear, cost(Material.COBBLESTONE, 32));
        addOffer(1, "Железное копьё · Острота I · Прочность II", ironSpear,
                cost(Material.IRON_INGOT, 1), cost(Material.COBBLESTONE, 64));
        addOffer(1, "Алмазное копьё · Острота II · Прочность II", diamondSpear,
                cost(Material.GOLD_INGOT, 2), cost(Material.COBBLESTONE, 64));
        addOffer(1, "Незеритовое копьё · Острота II · Прочность II", netheriteSpear,
                cost(diamondSpear, 1), cost(Material.GOLD_INGOT, 3));
        addOffer(1, "Золотые яблоки ×3", new ItemStack(Material.GOLDEN_APPLE, 3), cost(Material.IRON_INGOT, 3));
        addOffer(1, "Стейки ×8", new ItemStack(Material.COOKED_BEEF, 8), cost(Material.COBBLESTONE, 48));
        addOffer(1, "Щит", new ItemStack(Material.SHIELD), cost(Material.COBBLESTONE, 32), cost(Material.IRON_INGOT, 1));
        ItemStack unbreakingBow = enchantedTool(Material.BOW, "Лук · Прочность I", Enchantment.UNBREAKING, 1);
        ItemStack flameBow = enchantedTool(Material.BOW, "Лук · Прочность II · Воспламенение I",
                Enchantment.UNBREAKING, 2, Enchantment.FLAME, 1);
        addOffer(1, "Лук · Прочность I", unbreakingBow,
                cost(Material.COBBLESTONE, 64), cost(Material.IRON_INGOT, 1));
        addOffer(1, "Лук · Прочность II · Воспламенение I", flameBow,
                cost(Material.IRON_INGOT, 3), cost(Material.COBBLESTONE, 64));
        addOffer(1, "Стрелы ×16", new ItemStack(Material.ARROW, 16), cost(Material.COBBLESTONE, 32));
    }

    private void addOffer(int category, String title, ItemStack product, Cost... costs) {
        ItemStack offered = product.clone();
        ItemMeta meta = offered.getItemMeta();
        if (meta != null && !meta.hasDisplayName()) {
            meta.setDisplayName(ChatColor.YELLOW + title);
            offered.setItemMeta(meta);
        }
        offers.add(new Offer(category, title, offered, List.of(costs)));
    }

    private ItemStack enchantedTool(Material type, String title, Object... enchantments) {
        ItemStack item = new ItemStack(type);
        for (int i = 0; i < enchantments.length; i += 2) {
            item.addUnsafeEnchantment((Enchantment) enchantments[i], (Integer) enchantments[i + 1]);
        }
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + title);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack enchantedArmor(Material type, String title, Object... enchantments) {
        ItemStack item = new ItemStack(type);
        for (int i = 0; i < enchantments.length; i += 2) {
            item.addUnsafeEnchantment((Enchantment) enchantments[i], (Integer) enchantments[i + 1]);
        }
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + title);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack makeThreeByThreePickaxe() {
        ItemStack item = enchantedTool(Material.IRON_PICKAXE, "Несокрушимая кирка 3×3×3 · Эффективность IV",
                Enchantment.EFFICIENCY, 4);
        ItemMeta meta = item.getItemMeta();
        meta.setLore(List.of(ChatColor.GRAY + "Копает куб 3×3×3; камень выпадает булыжником.",
                ChatColor.RED + "Не ломает бедрок, кровати, сундуки, таблички и стойку торговца."));
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(threeByThreeKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private Cost cost(Material material, int amount) {
        return new Cost(material, amount, Map.of());
    }

    private Cost cost(ItemStack item, int amount) {
        return new Cost(item.getType(), amount, Map.copyOf(item.getEnchantments()));
    }

    private int shopOfferPriority(Offer offer) {
        if (offer.category == 1) return 0; // Броня, оружие, еда и боевые принадлежности.
        return switch (offer.product.getType()) {
            case STONE_PICKAXE, IRON_PICKAXE, DIAMOND_PICKAXE, NETHERITE_PICKAXE,
                    IRON_AXE, DIAMOND_AXE, DIAMOND_SHOVEL, END_STONE, OBSIDIAN,
                    WATER_BUCKET, LAVA_BUCKET, IRON_INGOT, GOLD_INGOT -> 1;
            case STRING, POINTED_DRIPSTONE, IRON_TRAPDOOR, OAK_PRESSURE_PLATE, TRIPWIRE_HOOK, SLIME_BLOCK, HONEY_BLOCK, ARMOR_STAND,
                    HOPPER_MINECART, RAIL, COMPOSTER, LEVER, REDSTONE, PISTON, STICKY_PISTON,
                    REDSTONE_TORCH, REDSTONE_BLOCK, REPEATER, COMPARATOR, HOPPER, DROPPER,
                    OBSERVER, DISPENSER -> 3;
            default -> 2; // Строительные блоки перед механизмами.
        };
    }

    private void openShop(Player player, int category) {
        openShop(player, category, 0);
    }

    private void openShop(Player player, int category, int requestedPage) {
        List<Integer> visibleOffers = new ArrayList<>();
        for (int index = 0; index < offers.size(); index++) {
            if (category < 0 || offers.get(index).category == category) visibleOffers.add(index);
        }
        visibleOffers.sort(Comparator.comparingInt((Integer index) -> shopOfferPriority(offers.get(index)))
                .thenComparingInt(Integer::intValue));
        int pageCount = Math.max(1, (visibleOffers.size() + SHOP_PAGE_SIZE - 1) / SHOP_PAGE_SIZE);
        int page = Math.max(0, Math.min(requestedPage, pageCount - 1));
        ShopHolder holder = new ShopHolder();
        holder.page = page;
        holder.category = category;
        Inventory inventory = Bukkit.createInventory(holder, 54,
                ChatColor.DARK_GREEN + "Магазин · страница " + (page + 1) + "/" + pageCount);
        holder.inventory = inventory;

        int start = page * SHOP_PAGE_SIZE;
        int end = Math.min(start + SHOP_PAGE_SIZE, visibleOffers.size());
        int slot = 0;
        for (int visibleIndex = start; visibleIndex < end; visibleIndex++) {
            int offerIndex = visibleOffers.get(visibleIndex);
            Offer offer = offers.get(offerIndex);
            ItemStack icon = offer.product.clone();
            ItemMeta meta = icon.getItemMeta();
            meta.setDisplayName(ChatColor.GOLD + offer.title);
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Цена:");
            for (Cost cost : offer.costs) lore.add(ChatColor.YELLOW + "• " + cost.amount + " × " + russianMaterial(cost.material));
            lore.add(ChatColor.GREEN + "Нажмите, чтобы купить.");
            meta.setLore(lore);
            meta.getPersistentDataContainer().set(offerKey, PersistentDataType.INTEGER, offerIndex);
            icon.setItemMeta(meta);
            inventory.setItem(slot++, icon);
        }

        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        fillerMeta.setDisplayName(ChatColor.DARK_GRAY + " ");
        filler.setItemMeta(fillerMeta);
        for (int controlSlot = SHOP_PAGE_SIZE; controlSlot < inventory.getSize(); controlSlot++)
            inventory.setItem(controlSlot, filler);
        inventory.setItem(47, markerSettingsOpenButton());
        if (page > 0) inventory.setItem(48, shopPageButton(Material.ARROW, "Предыдущая страница", -1));
        ItemStack pageIndicator = new ItemStack(Material.PAPER);
        ItemMeta pageMeta = pageIndicator.getItemMeta();
        pageMeta.setDisplayName(ChatColor.YELLOW + "Страница " + (page + 1) + " из " + pageCount);
        pageIndicator.setItemMeta(pageMeta);
        inventory.setItem(49, pageIndicator);
        if (page + 1 < pageCount) inventory.setItem(50, shopPageButton(Material.ARROW, "Следующая страница", 1));
        player.openInventory(inventory);
    }

    private ItemStack markerSettingsOpenButton() {
        ItemStack button = new ItemStack(Material.COMPARATOR);
        ItemMeta meta = button.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "Настройки обозначающих блоков");
        meta.setLore(List.of(ChatColor.GRAY + "Настроить видимость своих меток для команды."));
        meta.getPersistentDataContainer().set(markerSettingsOpenKey, PersistentDataType.BYTE, (byte) 1);
        button.setItemMeta(meta);
        return button;
    }

    private void openMarkerSettings(Player player, int category, int page) {
        MarkerSettingsHolder holder = new MarkerSettingsHolder();
        holder.category = category;
        holder.page = page;
        Inventory inventory = Bukkit.createInventory(holder, 27, ChatColor.DARK_AQUA + "Настройки меток");
        holder.inventory = inventory;
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        fillerMeta.setDisplayName(ChatColor.DARK_GRAY + " ");
        filler.setItemMeta(fillerMeta);
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, filler);
        inventory.setItem(11, markerSharingButton(player));
        inventory.setItem(15, markerGlowButton(player));
        ItemStack exit = new ItemStack(Material.ARROW);
        ItemMeta exitMeta = exit.getItemMeta();
        exitMeta.setDisplayName(ChatColor.YELLOW + "Выйти из настроек");
        exitMeta.getPersistentDataContainer().set(markerSettingsExitKey, PersistentDataType.BYTE, (byte) 1);
        exit.setItemMeta(exitMeta);
        inventory.setItem(22, exit);
        player.openInventory(inventory);
    }

    private ItemStack markerSharingButton(Player player) {
        boolean enabled = isMarkerSharingEnabled(player.getUniqueId());
        ItemStack button = new ItemStack(enabled ? Material.LIME_DYE : Material.GRAY_DYE);
        ItemMeta meta = button.getItemMeta();
        meta.setDisplayName(ChatColor.YELLOW + "Показывать своей команде обозначающий блок? "
                + (enabled ? ChatColor.GREEN + "ВКЛ" : ChatColor.RED + "ВЫКЛ"));
        meta.setLore(List.of(ChatColor.GRAY + "Подписи и подсветка ваших обозначающих блоков",
                ChatColor.GRAY + "будут видны тиммейтам.", ChatColor.YELLOW + "Нажмите, чтобы переключить."));
        meta.getPersistentDataContainer().set(markerShareKey, PersistentDataType.BYTE, (byte) 1);
        button.setItemMeta(meta);
        return button;
    }

    private ItemStack markerGlowButton(Player player) {
        boolean enabled = isMarkerGlowEnabled(player.getUniqueId());
        ItemStack button = new ItemStack(enabled ? Material.GLOWSTONE_DUST : Material.GUNPOWDER);
        ItemMeta meta = button.getItemMeta();
        meta.setDisplayName(ChatColor.YELLOW + "Подсветка блока "
                + (enabled ? ChatColor.GREEN + "ВКЛ" : ChatColor.RED + "ВЫКЛ"));
        meta.setLore(List.of(ChatColor.GRAY + "Локально включает или выключает glow-контур",
                ChatColor.GRAY + "только для вас. Настройка не меняет подсветку команды.",
                ChatColor.YELLOW + "Нажмите, чтобы переключить."));
        meta.getPersistentDataContainer().set(markerGlowKey, PersistentDataType.BYTE, (byte) 1);
        button.setItemMeta(meta);
        return button;
    }

    private String markerGlowConfigPath(UUID playerId) {
        return "marker-glow." + playerId;
    }

    private boolean isMarkerGlowEnabled(UUID playerId) {
        return getConfig().getBoolean(markerGlowConfigPath(playerId), true);
    }

    private String markerSharingConfigPath(UUID playerId) {
        return "marker-sharing." + playerId;
    }

    private boolean isMarkerSharingEnabled(UUID playerId) {
        return getConfig().getBoolean(markerSharingConfigPath(playerId), false);
    }

    private ItemStack shopPageButton(Material material, String title, int pageDelta) {
        ItemStack button = new ItemStack(material);
        ItemMeta meta = button.getItemMeta();
        meta.setDisplayName(ChatColor.GREEN + title);
        meta.getPersistentDataContainer().set(shopPageKey, PersistentDataType.INTEGER, pageDelta);
        button.setItemMeta(meta);
        return button;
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
        if (!canFitProduct(player.getInventory(), offer.product, offer.costs)) {
            player.sendMessage(ChatColor.RED + "Недостаточно места в инвентаре для покупки: " + offer.title + ".");
            return;
        }
        consumeCosts(player.getInventory(), offer.costs);
        ItemStack purchased = offer.product.clone();
        ItemMeta purchasedMeta = purchased.getItemMeta();
        if (purchasedMeta != null && purchasedMeta.hasDisplayName() && !isMarkerBlock(purchased)) {
            purchasedMeta.setDisplayName(null);
            purchased.setItemMeta(purchasedMeta);
        }
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(purchased);
        for (ItemStack leftover : leftovers.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
        player.sendMessage(ChatColor.GREEN + "Куплено: " + offer.title + ".");
    }

    private boolean canFitProduct(PlayerInventory inventory, ItemStack product, List<Cost> costs) {
        ItemStack[] simulated = inventory.getStorageContents();
        for (int slot = 0; slot < simulated.length; slot++)
            if (simulated[slot] != null) simulated[slot] = simulated[slot].clone();
        for (Cost cost : costs) {
            int remaining = cost.amount;
            for (int slot = 0; slot < simulated.length && remaining > 0; slot++) {
                ItemStack item = simulated[slot];
                if (!matchesCost(item, cost)) continue;
                int consumed = Math.min(remaining, item.getAmount());
                remaining -= consumed;
                int left = item.getAmount() - consumed;
                if (left == 0) simulated[slot] = null;
                else item.setAmount(left);
            }
        }
        ItemStack normalizedProduct = product.clone();
        ItemMeta normalizedMeta = normalizedProduct.getItemMeta();
        if (normalizedMeta != null && normalizedMeta.hasDisplayName() && !isMarkerBlock(normalizedProduct)) {
            normalizedMeta.setDisplayName(null);
            normalizedProduct.setItemMeta(normalizedMeta);
        }
        int remaining = normalizedProduct.getAmount();
        for (ItemStack item : simulated) {
            if (item == null || item.getType().isAir()) {
                remaining -= normalizedProduct.getMaxStackSize();
            } else if (item.isSimilar(normalizedProduct)) {
                remaining -= Math.max(0, item.getMaxStackSize() - item.getAmount());
            }
            if (remaining <= 0) return true;
        }
        return false;
    }

    private boolean hasAllCosts(PlayerInventory inventory, List<Cost> costs) {
        ItemStack[] contents = inventory.getStorageContents();
        for (Cost cost : costs) {
            int count = 0;
            for (ItemStack item : contents) if (matchesCost(item, cost)) count += item.getAmount();
            if (count < cost.amount) return false;
        }
        return true;
    }

    private boolean matchesCost(ItemStack item, Cost cost) {
        // Damage and custom display names are intentionally ignored: worn equipment is valid currency.
        if (item == null || item.getType() != cost.material) return false;
        for (Map.Entry<Enchantment, Integer> required : cost.enchantments.entrySet()) {
            if (item.getEnchantmentLevel(required.getKey()) < required.getValue()) return false;
        }
        return true;
    }

    private void consumeCosts(PlayerInventory inventory, List<Cost> costs) {
        ItemStack[] contents = inventory.getStorageContents();
        for (Cost cost : costs) {
            int remaining = cost.amount;
            for (int slot = 0; slot < contents.length && remaining > 0; slot++) {
                ItemStack item = contents[slot];
                if (!matchesCost(item, cost)) continue;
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
            case IRON_INGOT -> "Железный слиток";
            case COPPER_INGOT -> "Медный слиток";
            case BOW -> "Лук";
            case SHIELD -> "Щит";
            case ARROW -> "Стрела";
            case GOLDEN_APPLE -> "Золотое яблоко";
            case COOKED_BEEF -> "Стейк";
            case COAL -> "Уголь";
            case RAW_IRON -> "Сырое железо";
            case RAW_GOLD -> "Самородное золото";
            case GOLD_INGOT -> "Золотой слиток";
            case RAW_COPPER -> "Сырая медь";
            case COPPER_HELMET -> "Медный шлем";
            case COPPER_CHESTPLATE -> "Медный нагрудник";
            case COPPER_LEGGINGS -> "Медные поножи";
            case COPPER_BOOTS -> "Медные ботинки";
            case IRON_HELMET -> "Железный шлем";
            case IRON_CHESTPLATE -> "Железный нагрудник";
            case IRON_LEGGINGS -> "Железные поножи";
            case IRON_BOOTS -> "Железные ботинки";
            case DIAMOND_HELMET -> "Алмазный шлем";
            case DIAMOND_CHESTPLATE -> "Алмазный нагрудник";
            case DIAMOND_LEGGINGS -> "Алмазные поножи";
            case DIAMOND_BOOTS -> "Алмазные ботинки";
            case NETHERITE_HELMET -> "Незеритовый шлем";
            case NETHERITE_CHESTPLATE -> "Незеритовый нагрудник";
            case NETHERITE_LEGGINGS -> "Незеритовые поножи";
            case NETHERITE_BOOTS -> "Незеритовые ботинки";
            case DIAMOND -> "Алмаз";
            case EMERALD -> "Изумруд";
            case LAPIS_LAZULI -> "Лазурит";
            case REDSTONE -> "Редстоун";
            case END_STONE -> "Эндерняк";
            case OBSIDIAN -> "Обсидиан";
            case STRING -> "Нить";
            case TRIPWIRE_HOOK -> "Крюк для растяжки";
            case SAND -> "Песок";
            case SLIME_BLOCK -> "Слизневый блок";
            case HONEY_BLOCK -> "Медовый блок";
            case ARMOR_STAND -> "Стойка для брони";
            case HOPPER_MINECART -> "Вагонетка с воронкой";
            case RAIL -> "Рельсы";
            case COMPOSTER -> "Компостер";
            case POINTED_DRIPSTONE -> "Заострённый капельник";
            case DIAMOND_SHOVEL -> "Алмазная лопата";
            case STONE_BUTTON -> "Каменная кнопка";
            case IRON_DOOR -> "Железная дверь";
            case IRON_TRAPDOOR -> "Железный люк";
            case OAK_SLAB -> "Дубовая плита";
            case OAK_PRESSURE_PLATE -> "Дубовая нажимная плита";
            case STONE_SLAB -> "Каменная плита";
            case STONE_STAIRS -> "Каменные ступени";
            case COBBLESTONE_WALL -> "Булыжниковая стена";
            case OAK_FENCE -> "Дубовый забор";
            case OAK_FENCE_GATE -> "Дубовая калитка";
            case BIRCH_BOAT -> "Березовая лодка";
            case LEVER -> "Рычаг";
            case PISTON -> "Поршень";
            case STICKY_PISTON -> "Липкий поршень";
            case REDSTONE_TORCH -> "Редстоуновый факел";
            case REDSTONE_BLOCK -> "Редстоуновый блок";
            case REPEATER -> "Редстоуновый повторитель";
            case COMPARATOR -> "Редстоуновый компаратор";
            case HOPPER -> "Воронка";
            case DROPPER -> "Выбрасыватель";
            case OBSERVER -> "Наблюдатель";
            case DISPENSER -> "Раздатчик";
            case STONE_SPEAR -> "Каменное копьё";
            case IRON_SPEAR -> "Железное копьё";
            case DIAMOND_SPEAR -> "Алмазное копьё";
            case NETHERITE_SPEAR -> "Незеритовое копьё";
            case LADDER -> "Лестница";
            case STONE_PRESSURE_PLATE -> "Каменная нажимная плита";
            case BIRCH_SIGN -> "Березовая табличка";
            case WATER_BUCKET -> "Ведро воды";
            case LAVA_BUCKET -> "Ведро лавы";
            case NETHERITE_INGOT -> "Незеритовый слиток";
            case STONE_PICKAXE -> "Каменная кирка";
            case IRON_PICKAXE -> "Железная кирка";
            case DIAMOND_PICKAXE -> "Алмазная кирка";
            case NETHERITE_PICKAXE -> "Незеритовая кирка";
            case WOODEN_SWORD -> "Деревянный меч";
            case STONE_SWORD -> "Каменный меч";
            case IRON_SWORD -> "Железный меч";
            case DIAMOND_SWORD -> "Алмазный меч";
            case NETHERITE_SWORD -> "Незеритовый меч";
            case STONE_AXE -> "Каменный топор";
            case IRON_AXE -> "Железный топор";
            case DIAMOND_AXE -> "Алмазный топор";
            default -> material.name().toLowerCase().replace('_', ' ');
        };
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBedrockBoxBreak(BlockBreakEvent event) {
        if (respawnCountdown.contains(event.getPlayer().getUniqueId())) { event.setCancelled(true); return; }
        if (lobbyPlatformWorld != null && event.getBlock().getWorld().equals(lobbyPlatformWorld)
                && lobbyProtectedBlocks.contains(BlockKey.of(event.getBlock()))) {
            event.setCancelled(true);
            return;
        }
        if (event.getBlock().getState() instanceof Sign sign
                && sign.getPersistentDataContainer().has(teamKey, PersistentDataType.INTEGER)) {
            event.setCancelled(true);
            return;
        }
        if (arena == null) return;
        Block block = event.getBlock();
        if (!arena.contains(block.getLocation())) return;
        Participant actor = participants.get(event.getPlayer().getUniqueId());
        if (actor == null || actor.eliminated || event.getPlayer().getGameMode() == GameMode.SPECTATOR) {
            event.setCancelled(true);
            return;
        }
        BlockKey key = BlockKey.of(block);
        if (isExposedBaseOverhang(block) && isRedstoneComponent(block.getType())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "Редстоун нельзя ломать в выступающей части базы.");
            return;
        }
        if (extraBreakGuard.contains(key)) return;
        Bukkit.getScheduler().runTaskLater(this, this::refreshMarkerVisibility, 1L);
        if (!arena.isInterior(block.getLocation()) || block.getType() == Material.BEDROCK) {
            event.setCancelled(true);
            return;
        }
        MarkerInfo marker = markerDisplays.remove(key);
        if (marker != null) {
            shownMarkerTextViewers.remove(key);
            shownMarkerOutlineViewers.remove(key);
            Entity display = Bukkit.getEntity(marker.displayId());
            if (display != null) display.remove();
            Entity outline = Bukkit.getEntity(marker.outlineId());
            if (outline != null) outline.remove();
        }
        if (pendingMarkerNames.containsValue(key)) {
            pendingMarkerNames.entrySet().removeIf(entry -> entry.getValue().equals(key));
        }
        UUID bedOwner = arena.bedOwners.get(key);
        if (bedOwner != null) {
            event.setCancelled(true);
            BedInfo bed = arena.beds.get(bedOwner);
            if (bed == null || actor.teamId == bed.teamId) {
                event.getPlayer().sendMessage(ChatColor.RED + "Нельзя ломать кровать своей команды.");
                return;
            }
            if (!bed.alive) return;
            bed.alive = false;
            scheduleBedlessGlow(bed.ownerId);
            arena.bedOwners.remove(BlockKey.of(bed.foot));
            arena.bedOwners.remove(BlockKey.of(bed.head));
            bed.foot.setType(Material.AIR, false);
            bed.head.setType(Material.AIR, false);
            Player bedOwnerPlayer = Bukkit.getPlayer(bed.ownerId);
            if (bedOwnerPlayer != null) bedOwnerPlayer.setRespawnLocation(null, true);
            String ownerName = bedOwnerPlayer == null ? "игрока" : bedOwnerPlayer.getName();
            Bukkit.broadcastMessage(ChatColor.RED + event.getPlayer().getName() + " сломал личную кровать " + ownerName + "!");
            if (bedOwnerPlayer != null) bedOwnerPlayer.sendMessage(ChatColor.RED + "Ваша кровать уничтожена — следующая смерть выбьет вас из матча.");
            return;
        }
        if (arena.protectedBlocks.contains(key) && !arena.baseSignUnderBlocks.contains(key)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "Кровать, сундук, табличка и стойка торговца защищены.");
            return;
        }
        if (isThreeByThree(event.getPlayer().getInventory().getItemInMainHand()))
            breakCube(event.getPlayer(), block, event.getPlayer().getInventory().getItemInMainHand());
    }

    private void breakCube(Player player, Block center, ItemStack tool) {
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dy == 0 && dz == 0) continue;
            Block target = center.getRelative(dx, dy, dz);
            BlockKey key = BlockKey.of(target);
            if (!arena.isInterior(target.getLocation()) || target.getType().isAir()
                    || target.getType() == Material.BEDROCK || Tag.BEDS.isTagged(target.getType())
                    || (arena.protectedBlocks.contains(key) && !arena.baseSignUnderBlocks.contains(key))
                    || arena.bedOwners.containsKey(key) || arena.chestOwners.containsKey(key)) continue;
            extraBreakGuard.add(key);
            BlockBreakEvent extraEvent = new BlockBreakEvent(target, player);
            try {
                Bukkit.getPluginManager().callEvent(extraEvent);
            } finally {
                extraBreakGuard.remove(key);
            }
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

    private boolean isMarkerBlock(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(markerBlockKey, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (respawnCountdown.contains(event.getPlayer().getUniqueId())) { event.setCancelled(true); return; }
        if (arena == null || !arena.contains(event.getBlock().getLocation())) return;
        Bukkit.getScheduler().runTaskLater(this, this::refreshMarkerVisibility, 1L);
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (participant == null || participant.eliminated || event.getPlayer().getGameMode() == GameMode.SPECTATOR) {
            event.setCancelled(true);
            return;
        }
        Block placedBlock = event.getBlockPlaced();
        if (!arena.isInterior(event.getBlock().getLocation()) || Tag.BEDS.isTagged(placedBlock.getType())) {
            event.setCancelled(true);
            return;
        }
        if (isExposedBaseOverhang(event.getBlock()) && isRedstoneComponent(placedBlock.getType())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "Редстоун нельзя размещать в выступающей части базы.");
            return;
        }
        if (isMarkerBlock(event.getItemInHand())) {
            UUID playerId = event.getPlayer().getUniqueId();
            if (pendingMarkerNames.containsKey(playerId)) {
                event.setCancelled(true);
                event.getPlayer().sendMessage(ChatColor.RED + "Сначала напишите обозначение для предыдущего блока.");
                return;
            }
            BlockKey markerKey = BlockKey.of(placedBlock);
            pendingMarkerNames.put(playerId, markerKey);
            event.getPlayer().sendMessage(ChatColor.YELLOW + "Обозначающий блок поставлен: напишите в чат, что он обозначает (до 5 символов). По умолчанию метку видите только вы; показ команде включается в магазине.");
        }
    }

    private boolean isExposedBaseOverhang(Block block) {
        if (arena == null || !arena.world.equals(block.getWorld())) return false;
        return arena.baseFootprint.contains(BlockKey.of(block))
                && !arena.isInsideBox(block.getX(), block.getY(), block.getZ());
    }

    private boolean isRedstoneComponent(Material material) {
        return switch (material.name()) {
            case "REDSTONE", "REDSTONE_WIRE", "REDSTONE_BLOCK", "REDSTONE_TORCH", "REDSTONE_WALL_TORCH",
                    "PISTON", "STICKY_PISTON", "PISTON_HEAD", "MOVING_PISTON", "LEVER", "REPEATER",
                    "COMPARATOR", "OBSERVER", "DISPENSER", "DROPPER", "HOPPER", "TRIPWIRE",
                    "TRIPWIRE_HOOK", "REDSTONE_LAMP", "DAYLIGHT_DETECTOR", "TARGET", "TRAPPED_CHEST",
                    "LIGHTNING_ROD", "TNT", "NOTE_BLOCK", "SCULK_SENSOR", "CALIBRATED_SCULK_SENSOR",
                    "SCULK_SHRIEKER", "CRAFTER", "COPPER_BULB", "EXPOSED_COPPER_BULB",
                    "WEATHERED_COPPER_BULB", "OXIDIZED_COPPER_BULB", "WAXED_COPPER_BULB",
                    "WAXED_EXPOSED_COPPER_BULB", "WAXED_WEATHERED_COPPER_BULB", "WAXED_OXIDIZED_COPPER_BULB" -> true;
            default -> false;
        };
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (arena == null) return;
        if (pistonOperationTouchesProtectedArena(event.getBlock(), event.getBlocks(),
                event.getDirection(), event.getDirection())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (arena == null) return;
        if (pistonOperationTouchesProtectedArena(event.getBlock(), event.getBlocks(),
                event.getDirection(), event.getDirection().getOppositeFace())) event.setCancelled(true);
    }

    private boolean pistonOperationTouchesProtectedArena(Block piston, List<Block> movedBlocks,
            BlockFace pistonFacing, BlockFace movementDirection) {
        Block pistonHead = piston.getRelative(pistonFacing);
        if (isProtectedBaseOrArenaBoundary(piston) || isProtectedBaseOrArenaBoundary(pistonHead)) return true;
        if ((arena.isInterior(piston.getLocation()) != arena.isInterior(pistonHead.getLocation()))
                && (arena.contains(piston.getLocation()) || arena.contains(pistonHead.getLocation()))) return true;
        for (Block moved : movedBlocks) {
            Block destination = moved.getRelative(movementDirection);
            if (moved.getType() == Material.BEDROCK || destination.getType() == Material.BEDROCK
                    || isProtectedBaseOrArenaBoundary(moved) || isProtectedBaseOrArenaBoundary(destination)) return true;
            boolean sourceInside = arena.isInterior(moved.getLocation());
            boolean destinationInside = arena.isInterior(destination.getLocation());
            if (sourceInside != destinationInside) return true;
        }
        return false;
    }

    private boolean isProtectedBaseOrArenaBoundary(Block block) {
        if (isExposedBaseOverhang(block)) return true;
        BlockKey key = BlockKey.of(block);
        if (arena.protectedBlocks.contains(key) || arena.baseSignUnderBlocks.contains(key)
                || arena.bedOwners.containsKey(key) || arena.chestOwners.containsKey(key)) return true;
        return arena.contains(block.getLocation()) && !arena.isInterior(block.getLocation());
    }

    private boolean isWithinParticipantArea(Location location, Participant participant) {
        return arena != null && participant != null && location != null && arena.isPlayableLocation(location)
                && (arena.isInsideBoxBoundary(location) || arena.isWithinAnyTeamBaseBoundary(location));
    }

    private boolean isSafeParticipantLocation(Location location, Participant participant) {
        return isWithinParticipantArea(location, participant) && arena.isSafeStanding(location);
    }

    private Location lastSafeLocation(Participant participant) {
        if (participant.lastSafeLocation != null
                && isSafeParticipantLocation(participant.lastSafeLocation, participant))
            return participant.lastSafeLocation.clone();
        if (participant.spawn != null && isSafeParticipantLocation(participant.spawn, participant))
            return participant.spawn.clone();
        return participant.spawn == null ? null : participant.spawn.clone();
    }

    private boolean isInsideBedrock(Location location) {
        if (arena == null || location == null || location.getWorld() == null
                || !location.getWorld().equals(arena.world)) return false;
        World world = location.getWorld();
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        return world.getBlockAt(x, y, z).getType() == Material.BEDROCK
                || world.getBlockAt(x, y + 1, z).getType() == Material.BEDROCK;
    }

    private Location spectatorLastSafeLocation(Participant participant) {
        if (arena == null || participant == null) return null;
        Location lastSafe = participant.lastSafeLocation;
        if (lastSafe != null && arena.isSpectatorWithinBoundary(lastSafe)
                && !isInsideBedrock(lastSafe)) return lastSafe.clone();
        return arena.spectatorSpawn();
    }

    private void clearBedrockReturnCheck(UUID playerId) {
        bedrockReturnChecks.remove(playerId);
    }

    private void clearAllBedrockReturnChecks() {
        bedrockReturnChecks.clear();
    }

    private void beginBedrockReturnCheck(Player player, Participant participant) {
        UUID id = player.getUniqueId();
        if (bedrockReturnChecks.containsKey(id) || arena == null) return;
        Object token = new Object();
        GameArena checkedArena = arena;
        bedrockReturnChecks.put(id, token);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (bedrockReturnChecks.get(id) != token) return;
            bedrockReturnChecks.remove(id);
            if (arena != checkedArena || participants.get(id) != participant || !player.isOnline()
                    || !isInsideBedrock(player.getLocation())) return;
            Location lastSafe = participant.eliminated || player.getGameMode() == GameMode.SPECTATOR
                    ? spectatorLastSafeLocation(participant) : lastSafeLocation(participant);
            if (lastSafe != null) teleportInternally(player, lastSafe);
        }, BEDROCK_RETURN_DELAY_TICKS);
    }

    private void handleSpectatorTeleportBoundary(PlayerTeleportEvent event, Participant participant) {
        Location target = event.getTo();
        if (target == null || arena == null) return;
        if (isInsideBedrock(target)) {
            beginBedrockReturnCheck(event.getPlayer(), participant);
            return;
        }
        clearBedrockReturnCheck(event.getPlayer().getUniqueId());
        if (!arena.isSpectatorWithinBoundary(target)) {
            Location lastSafe = spectatorLastSafeLocation(participant);
            if (lastSafe != null) event.setTo(lastSafe);
            event.getPlayer().sendMessage(ChatColor.RED
                    + "За пределы арены нельзя телепортироваться — возвращаем на последнее безопасное место.");
            return;
        }
        // Stone does not start the delayed return: spectators retain normal noclip behavior.
        participant.lastSafeLocation = target.clone();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEnderPearlBoundaryTeleport(PlayerTeleportEvent event) {
        if (arena == null || event.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (participant == null) return;
        if (participant.eliminated || event.getPlayer().getGameMode() == GameMode.SPECTATOR) {
            handleSpectatorTeleportBoundary(event, participant);
            return;
        }
        Location target = event.getTo();
        if (isInsideBedrock(target)) {
            beginBedrockReturnCheck(event.getPlayer(), participant);
            return;
        }
        clearBedrockReturnCheck(event.getPlayer().getUniqueId());
        if (!isWithinParticipantArea(target, participant)) {
            Location lastSafe = lastSafeLocation(participant);
            if (lastSafe != null) event.setTo(lastSafe);
            event.getPlayer().sendMessage(ChatColor.RED + "Нельзя выйти за границы своей базы или коробки — возвращаем на последнее безопасное место.");
        } else if (arena.isSafeStanding(target)) {
            participant.lastSafeLocation = target.clone();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMatchTeleportBoundary(PlayerTeleportEvent event) {
        if (arena == null || event.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                || internalTeleports.contains(event.getPlayer().getUniqueId())) return;
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (respawnCountdown.contains(event.getPlayer().getUniqueId())) { event.setCancelled(true); return; }
        if (participant == null) return;
        if (participant.eliminated || event.getPlayer().getGameMode() == GameMode.SPECTATOR) {
            handleSpectatorTeleportBoundary(event, participant);
            return;
        }
        Location target = event.getTo();
        boolean safeTarget = target != null && isSafeParticipantLocation(target, participant);
        if (safeTarget) {
            if (!participant.eliminated) participant.lastSafeLocation = target.clone();
            return;
        }
        Location safeLocation = participant.eliminated ? arena.spectatorSpawn() : lastSafeLocation(participant);
        if (safeLocation != null) event.setTo(safeLocation);
        event.getPlayer().sendMessage(ChatColor.RED + "За пределы коробки нельзя телепортироваться — возвращаем на последнее безопасное место.");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerMove(PlayerMoveEvent event) {
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (respawnCountdown.contains(event.getPlayer().getUniqueId())) { event.setCancelled(true); return; }
        if (arena == null || participant == null || internalTeleports.contains(event.getPlayer().getUniqueId())) return;
        Location to = event.getTo();
        if (to == null) return;
        if (participant.eliminated || event.getPlayer().getGameMode() == GameMode.SPECTATOR) {
            Player player = event.getPlayer();
            if (participant.eliminated && player.getGameMode() != GameMode.SPECTATOR)
                player.setGameMode(GameMode.SPECTATOR);
            if (isInsideBedrock(to)) {
                beginBedrockReturnCheck(player, participant);
                return;
            }
            clearBedrockReturnCheck(player.getUniqueId());
            if (!arena.isSpectatorWithinBoundary(to)) {
                Location lastSafe = spectatorLastSafeLocation(participant);
                if (lastSafe != null) event.setTo(lastSafe);
                return;
            }
            // Spectators noclip through stone; only bedrock starts the delayed boundary return.
            participant.lastSafeLocation = to.clone();
            return;
        }
        if (isInsideBedrock(to) && bedrockReturnChecks.containsKey(event.getPlayer().getUniqueId())) return;
        clearBedrockReturnCheck(event.getPlayer().getUniqueId());
        if (!isWithinParticipantArea(to, participant)) {
            Location lastSafe = lastSafeLocation(participant);
            event.setTo(lastSafe == null ? arena.clamp(to) : lastSafe);
            return;
        }
        if (arena.isSafeStanding(to)) participant.lastSafeLocation = to.clone();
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
        if (event.getEntity() instanceof Player player && respawnCountdown.contains(player.getUniqueId())) event.setCancelled(true);
        if (shopVillagers.contains(event.getEntity().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFriendlyFire(EntityDamageByEntityEvent event) {
        Player attacker = damageSourcePlayer(event.getDamager());
        if (attacker != null && respawnCountdown.contains(attacker.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getEntity() instanceof Player victim) || attacker == null) return;
        Participant attacking = participants.get(attacker.getUniqueId());
        Participant defending = participants.get(victim.getUniqueId());
        if (attacking != null && defending != null && attacking.teamId == defending.teamId) event.setCancelled(true);
    }

    private Player damageSourcePlayer(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) return shooter;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (respawnCountdown.contains(event.getPlayer().getUniqueId())) { event.setCancelled(true); return; }
        if (shopVillagers.contains(event.getRightClicked().getUniqueId())) {
            event.setCancelled(true);
            Participant participant = participants.get(event.getPlayer().getUniqueId());
            if (participant == null || participant.eliminated) {
                event.getPlayer().sendMessage(ChatColor.RED + "Магазин доступен только живым игрокам матча.");
                return;
            }
            Villager villager = (Villager) event.getRightClicked();
            Byte category = villager.getPersistentDataContainer().get(shopCategoryKey, PersistentDataType.BYTE);
            openShop(event.getPlayer(), category == null ? 0 : category);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCountdownInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && respawnCountdown.contains(player.getUniqueId()))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCountdownInteract(PlayerInteractEvent event) {
        if (respawnCountdown.contains(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCountdownProjectileLaunch(ProjectileLaunchEvent event) {
        if (event.getEntity().getShooter() instanceof Player player
                && respawnCountdown.contains(player.getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCountdownConsume(PlayerItemConsumeEvent event) {
        if (respawnCountdown.contains(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCountdownFoodChange(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && respawnCountdown.contains(player.getUniqueId()))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCountdownDrop(PlayerDropItemEvent event) {
        if (respawnCountdown.contains(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCountdownSwap(PlayerSwapHandItemsEvent event) {
        if (respawnCountdown.contains(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCountdownPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && respawnCountdown.contains(player.getUniqueId()))
            event.setCancelled(true);
    }

    private boolean isArenaFurnaceInventory(Inventory inventory) {
        if (arena == null || inventory == null || inventory.getType() != InventoryType.FURNACE) return false;
        Location location = inventory.getLocation();
        if (location == null || location.getWorld() == null || !arena.contains(location)) return false;
        Material type = location.getBlock().getType();
        return type == Material.FURNACE;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFurnaceBurn(FurnaceBurnEvent event) {
        if (arena != null && arena.contains(event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFurnaceSmelt(FurnaceSmeltEvent event) {
        if (arena != null && arena.contains(event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryMoveItem(InventoryMoveItemEvent event) {
        if (isArenaFurnaceInventory(event.getSource()) || isArenaFurnaceInventory(event.getDestination()))
            event.setCancelled(true);
    }

    private boolean isArenaFurnaceView(Inventory inventory) {
        return isArenaFurnaceInventory(inventory);
    }

    private boolean collectWouldTouchFurnace(InventoryClickEvent event, int furnaceSlots) {
        ItemStack cursor = event.getCursor();
        if (cursor == null || cursor.getType().isAir() || cursor.getAmount() >= cursor.getMaxStackSize()) return false;
        Inventory top = event.getView().getTopInventory();
        for (int slot = 0; slot < furnaceSlots; slot++) {
            ItemStack item = top.getItem(slot);
            if (item != null && item.isSimilar(cursor)) return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && respawnCountdown.contains(player.getUniqueId())) {
            event.setCancelled(true); return;
        }
        if (isArenaFurnaceView(event.getView().getTopInventory())) {
            int furnaceSlots = event.getView().getTopInventory().getSize();
            boolean furnaceSlot = event.getRawSlot() >= 0 && event.getRawSlot() < furnaceSlots;
            boolean shiftClickIntoFurnace = event.getRawSlot() >= furnaceSlots
                    && event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY;
            boolean collectFurnaceItems = event.getAction() == InventoryAction.COLLECT_TO_CURSOR
                    && collectWouldTouchFurnace(event, furnaceSlots);
            if (furnaceSlot || shiftClickIntoFurnace || collectFurnaceItems) event.setCancelled(true);
            return;
        }
        Object holder = event.getView().getTopInventory().getHolder();
        if (holder instanceof MarkerSettingsHolder settingsHolder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)) return;
            ItemStack selected = event.getCurrentItem();
            if (selected == null || !selected.hasItemMeta()) return;
            if (selected.getItemMeta().getPersistentDataContainer().has(markerSettingsExitKey, PersistentDataType.BYTE)) {
                openShop(player, settingsHolder.category, settingsHolder.page);
                return;
            }
            UUID playerId = player.getUniqueId();
            if (selected.getItemMeta().getPersistentDataContainer().has(markerShareKey, PersistentDataType.BYTE)) {
                boolean enabled = !isMarkerSharingEnabled(playerId);
                getConfig().set(markerSharingConfigPath(playerId), enabled);
                saveConfig();
                refreshMarkerVisibility();
                player.sendMessage(ChatColor.YELLOW + "Показ обозначающих блоков команде: "
                        + (enabled ? ChatColor.GREEN + "включён" : ChatColor.RED + "выключен") + ChatColor.YELLOW + ".");
                openMarkerSettings(player, settingsHolder.category, settingsHolder.page);
            } else if (selected.getItemMeta().getPersistentDataContainer().has(markerGlowKey, PersistentDataType.BYTE)) {
                boolean enabled = !isMarkerGlowEnabled(playerId);
                getConfig().set(markerGlowConfigPath(playerId), enabled);
                saveConfig();
                refreshMarkerVisibility();
                player.sendMessage(ChatColor.YELLOW + "Локальная подсветка блоков: "
                        + (enabled ? ChatColor.GREEN + "включена" : ChatColor.RED + "выключена") + ChatColor.YELLOW + ".");
                openMarkerSettings(player, settingsHolder.category, settingsHolder.page);
            }
            return;
        }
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
        if (!(holder instanceof ShopHolder shopHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        // Keep DOUBLE_CLICK as one real input (it is the second physical press on some
        // clients). Collapse only duplicate callbacks for the same player/offer that arrive
        // within a few milliseconds; normal quick clicks remain separate purchases.
        if (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT
                && event.getClick() != ClickType.DOUBLE_CLICK) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        if (clicked.getItemMeta().getPersistentDataContainer().has(markerSettingsOpenKey, PersistentDataType.BYTE)) {
            openMarkerSettings(player, shopHolder.category, shopHolder.page);
            return;
        }
        if (clicked.getItemMeta().getPersistentDataContainer().has(markerShareKey, PersistentDataType.BYTE)) {
            UUID playerId = player.getUniqueId();
            boolean enabled = !isMarkerSharingEnabled(playerId);
            getConfig().set(markerSharingConfigPath(playerId), enabled);
            saveConfig();
            refreshMarkerVisibility();
            player.sendMessage(ChatColor.YELLOW + "Показ обозначающих блоков команде: "
                    + (enabled ? ChatColor.GREEN + "включён" : ChatColor.RED + "выключен") + ChatColor.YELLOW + ".");
            openShop(player, shopHolder.category, shopHolder.page);
            return;
        }
        Integer pageDelta = clicked.getItemMeta().getPersistentDataContainer().get(shopPageKey, PersistentDataType.INTEGER);
        if (pageDelta != null) {
            openShop(player, shopHolder.category, shopHolder.page + pageDelta);
            return;
        }
        Integer index = clicked.getItemMeta().getPersistentDataContainer().get(offerKey, PersistentDataType.INTEGER);
        if (index != null && !isDuplicateShopPurchaseClick(player, index)) purchase(player, index);
    }

    private boolean isDuplicateShopPurchaseClick(Player player, int offerIndex) {
        long now = System.nanoTime();
        UUID playerId = player.getUniqueId();
        ShopClickStamp previous = lastShopPurchaseClicks.get(playerId);
        if (previous != null && previous.offerIndex() == offerIndex
                && now - previous.nanoTime() < SHOP_DUPLICATE_EVENT_WINDOW_NANOS) return true;
        lastShopPurchaseClicks.put(playerId, new ShopClickStamp(offerIndex, now));
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && respawnCountdown.contains(player.getUniqueId())) {
            event.setCancelled(true); return;
        }
        if (isArenaFurnaceView(event.getView().getTopInventory())) {
            int furnaceSlots = event.getView().getTopInventory().getSize();
            if (event.getRawSlots().stream().anyMatch(slot -> slot < furnaceSlots)) event.setCancelled(true);
            return;
        }
        Object holder = event.getView().getTopInventory().getHolder();
        if (holder instanceof ShopHolder || holder instanceof TeamMenuHolder || holder instanceof MarkerSettingsHolder) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onMarkerNameChat(AsyncPlayerChatEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        if (!pendingMarkerNames.containsKey(playerId)) return;
        event.setCancelled(true);
        String name = event.getMessage().trim();
        Bukkit.getScheduler().runTask(this, () -> finishMarkerName(playerId, name));
    }

    private void finishMarkerName(UUID playerId, String name) {
        BlockKey key = pendingMarkerNames.get(playerId);
        Player owner = Bukkit.getPlayer(playerId);
        if (key == null || owner == null) return;
        int codePoints = name.codePointCount(0, name.length());
        if (name.isBlank() || codePoints > 5) {
            owner.sendMessage(ChatColor.RED + "Нужно написать от 1 до 5 символов. Попробуйте ещё раз.");
            return;
        }
        if (arena == null || !arena.world.equals(owner.getWorld())) {
            pendingMarkerNames.remove(playerId);
            return;
        }
        Block block = arena.world.getBlockAt(key.x(), key.y(), key.z());
        if (block.getType() != Material.STONE) {
            pendingMarkerNames.remove(playerId);
            owner.sendMessage(ChatColor.RED + "Обозначающий блок уже убран — метка не создана.");
            return;
        }
        Location labelLocation = block.getLocation().add(0.5, 1.25, 0.5);
        TextDisplay display = arena.world.spawn(labelLocation, TextDisplay.class, text -> {
            text.setText(ChatColor.YELLOW + name);
            text.setBillboard(Display.Billboard.CENTER);
            text.setAlignment(TextDisplay.TextAlignment.CENTER);
            text.setSeeThrough(false);
            text.setShadowed(true);
            text.setVisibleByDefault(false);
            text.setPersistent(false);
        });
        owner.showEntity(this, display);
        BlockDisplay outline = arena.world.spawn(block.getLocation(), BlockDisplay.class, marker -> {
            marker.setBlock(Material.STONE.createBlockData());
            marker.setTransformation(new Transformation(new Vector3f(-0.01f, -0.01f, -0.01f),
                    new Quaternionf(), new Vector3f(1.02f, 1.02f, 1.02f), new Quaternionf()));
            marker.setGlowing(true);
            marker.setGlowColorOverride(Color.fromRGB(255, 255, 255));
            marker.setVisibleByDefault(false);
            marker.setPersistent(false);
        });
        MarkerInfo old = markerDisplays.put(key,
                new MarkerInfo(playerId, display.getUniqueId(), outline.getUniqueId()));
        shownMarkerTextViewers.put(key, new HashSet<>());
        shownMarkerOutlineViewers.put(key, new HashSet<>());
        if (old != null) {
            Entity previousText = Bukkit.getEntity(old.displayId());
            if (previousText != null) previousText.remove();
            Entity previousOutline = Bukkit.getEntity(old.outlineId());
            if (previousOutline != null) previousOutline.remove();
        }
        pendingMarkerNames.remove(playerId);
        refreshMarkerVisibility();
        owner.sendMessage(ChatColor.GREEN + "Метка создана: " + name + ". Подсветка и текст видны согласно настройке команды.");
    }

    private boolean isMarkerBlockVisible(Player viewer, BlockKey key) {
        if (arena == null || !viewer.getWorld().equals(arena.world)) return false;
        Location eye = viewer.getEyeLocation();
        double centerX = key.x() + 0.5;
        double centerY = key.y() + 0.5;
        double centerZ = key.z() + 0.5;
        if (eye.distanceSquared(new Location(arena.world, centerX, centerY, centerZ)) > 24.0 * 24.0)
            return false;
        double[][] targets = {
                {centerX, centerY, centerZ},
                {key.x() + 0.5, key.y() + 0.01, key.z() + 0.5},
                {key.x() + 0.5, key.y() + 0.99, key.z() + 0.5},
                {key.x() + 0.01, key.y() + 0.5, key.z() + 0.5},
                {key.x() + 0.99, key.y() + 0.5, key.z() + 0.5},
                {key.x() + 0.5, key.y() + 0.5, key.z() + 0.01},
                {key.x() + 0.5, key.y() + 0.5, key.z() + 0.99}
        };
        for (double[] target : targets) {
            Vector ray = new Vector(target[0] - eye.getX(), target[1] - eye.getY(), target[2] - eye.getZ());
            double distance = ray.length();
            if (distance < 0.01) return true;
            RayTraceResult hit = arena.world.rayTraceBlocks(eye, ray.normalize(), distance,
                    FluidCollisionMode.NEVER, true);
            if (hit != null && hit.getHitBlock() != null && BlockKey.of(hit.getHitBlock()).equals(key))
                return true;
        }
        return false;
    }

    private void refreshMarkerVisibility() {
        if (arena == null) return;
        for (Map.Entry<BlockKey, MarkerInfo> entry : markerDisplays.entrySet()) {
            BlockKey key = entry.getKey();
            MarkerInfo marker = entry.getValue();
            Participant markerOwner = participants.get(marker.ownerId());
            boolean shareWithTeam = markerOwner != null && isMarkerSharingEnabled(marker.ownerId());
            Entity text = Bukkit.getEntity(marker.displayId());
            Entity outline = Bukkit.getEntity(marker.outlineId());
            Set<UUID> textViewers = shownMarkerTextViewers.computeIfAbsent(key, ignored -> new HashSet<>());
            Set<UUID> outlineViewers = shownMarkerOutlineViewers.computeIfAbsent(key, ignored -> new HashSet<>());
            for (Participant viewer : participants.values()) {
                Player player = Bukkit.getPlayer(viewer.id);
                if (player == null) continue;
                boolean maySee = viewer.id.equals(marker.ownerId())
                        || (shareWithTeam && markerOwner != null && viewer.teamId == markerOwner.teamId);
                if (text != null) {
                    if (maySee && textViewers.add(viewer.id)) player.showEntity(this, text);
                    else if (!maySee && textViewers.remove(viewer.id)) player.hideEntity(this, text);
                }
                boolean maySeeOutline = maySee && isMarkerGlowEnabled(viewer.id)
                        && outline != null && isMarkerBlockVisible(player, key);
                if (outline != null) {
                    if (maySeeOutline && outlineViewers.add(viewer.id)) player.showEntity(this, outline);
                    else if (!maySeeOutline && outlineViewers.remove(viewer.id)) player.hideEntity(this, outline);
                }
            }
        }
    }

    private void beginRespawnCountdown(Player player, Participant participant, boolean bedAliveAtDeath) {
        UUID id = player.getUniqueId();
        if (arena == null || !respawnCountdown.add(id)) return;
        RespawnCountdownState state = new RespawnCountdownState(bedAliveAtDeath, 5);
        respawnCountdownStates.put(id, state);
        prepareCountdownPlayer(player, participant, state, false);
        runRespawnCountdown(id, participant, state);
    }

    private void prepareCountdownPlayer(Player player, Participant participant,
            RespawnCountdownState state, boolean reconnect) {
        player.setGameMode(GameMode.SURVIVAL);
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (!reconnect || player.getHealth() <= 0.0)
            player.setHealth(maxHealth == null ? 20.0 : maxHealth.getValue());
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.setInvulnerable(true);
        player.setCollidable(false);
        player.setCanPickupItems(false);
        player.closeInventory();
        applyNightVision(player);
        if (reconnect) teleportInternally(player, participant.spawn);
        for (Player viewer : Bukkit.getOnlinePlayers())
            if (!viewer.equals(player)) viewer.hidePlayer(this, player);
        player.sendTitle(ChatColor.YELLOW + "Возрождение",
                ChatColor.WHITE + "Через " + Math.max(1, state.secondsRemaining) + " сек.", 0, 20, 0);
    }

    private void runRespawnCountdown(UUID id, Participant participant, RespawnCountdownState state) {
        Bukkit.getScheduler().runTaskTimer(this, task -> {
            if (respawnCountdownStates.get(id) != state || !respawnCountdown.contains(id)) {
                task.cancel();
                return;
            }
            if (arena == null || participants.get(id) != participant) {
                task.cancel();
                clearRespawnCountdown(id);
                Player online = Bukkit.getPlayer(id);
                if (online != null) revealAndUnlock(online);
                return;
            }
            state.secondsRemaining = Math.max(0, state.secondsRemaining - 1);
            Player online = Bukkit.getPlayer(id);
            if (state.secondsRemaining <= 0) {
                task.cancel();
                if (online == null || !online.isOnline()) {
                    state.finished = true;
                    return;
                }
                finishRespawnCountdown(online, participant, state);
                return;
            }
            if (online != null && online.isOnline()) {
                online.setFoodLevel(20);
                online.setSaturation(20f);
                online.sendTitle(ChatColor.YELLOW + "Возрождение",
                        ChatColor.WHITE + "Через " + state.secondsRemaining + " сек.", 0, 20, 0);
            }
        }, 20L, 20L);
    }

    private void finishRespawnCountdown(Player player, Participant participant, RespawnCountdownState state) {
        UUID id = player.getUniqueId();
        if (respawnCountdownStates.get(id) != state) return;
        clearRespawnCountdown(id);
        Location respawnLocation = state.bedAliveAtDeath ? participant.spawn : arena.spectatorSpawn();
        if (!state.bedAliveAtDeath) participant.eliminated = true;
        teleportInternally(player, respawnLocation);
        if (state.bedAliveAtDeath) {
            player.setGameMode(GameMode.SURVIVAL);
            participant.lastSafeLocation = participant.spawn.clone();
            player.getInventory().clear();
            player.getInventory().setArmorContents(new ItemStack[4]);
            player.getInventory().setItemInOffHand(null);
            player.getInventory().setItem(0, new ItemStack(Material.WOODEN_PICKAXE));
            AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
            player.setHealth(maxHealth == null ? 20.0 : maxHealth.getValue());
            player.setFoodLevel(20);
            player.setSaturation(20f);
            applyNightVision(player);
        } else {
            player.setGameMode(GameMode.SPECTATOR);
            participant.lastSafeLocation = respawnLocation.clone();
            clearBedrockReturnCheck(id);
            checkWinner();
        }
        revealAndUnlock(player);
        player.sendTitle("", "", 0, 1, 0);
    }

    private void clearRespawnCountdown(UUID id) {
        respawnCountdown.remove(id);
        respawnCountdownStates.remove(id);
    }

    private void clearAllRespawnCountdowns() {
        for (UUID id : new HashSet<>(respawnCountdown)) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) revealAndUnlock(player);
        }
        respawnCountdown.clear();
        respawnCountdownStates.clear();
    }

    private void revealAndUnlock(Player player) {
        player.setInvulnerable(false);
        player.setCollidable(true);
        player.setCanPickupItems(true);
        for (Player viewer : Bukkit.getOnlinePlayers()) viewer.showPlayer(this, player);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Participant participant = participants.get(event.getEntity().getUniqueId());
        if (participant == null || arena == null) return;
        participant.diedWithBedAvailable = participant.base != null && participant.base.alive && !participant.eliminated;
        deathBedSnapshot.put(event.getEntity().getUniqueId(), participant.diedWithBedAvailable);
        for (Player viewer : Bukkit.getOnlinePlayers())
            if (!viewer.equals(event.getEntity())) viewer.hidePlayer(this, event.getEntity());
        // Keep Paper's exact death message (killer, damage type, fall, void, etc.) in chat.
        event.setKeepInventory(false);
        event.setKeepLevel(false);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Participant participant = participants.get(id);
        if (participant == null || arena == null || participant.base == null) return;
        Boolean bedAliveAtDeath = deathBedSnapshot.remove(id);
        if (bedAliveAtDeath != null) {
            // DO_IMMEDIATE_RESPAWN bypasses the vanilla death screen; keep the newly respawned
            // player hidden until the five-second Survival countdown has completed.
            event.setRespawnLocation(participant.spawn);
            Player player = event.getPlayer();
            for (Player viewer : Bukkit.getOnlinePlayers())
                if (!viewer.equals(player)) viewer.hidePlayer(this, player);
            Bukkit.getScheduler().runTask(this, () -> {
                if (arena != null && participants.get(id) == participant)
                    beginRespawnCountdown(player, participant, bedAliveAtDeath);
            });
            return;
        }
        event.setRespawnLocation(arena.spectatorSpawn());
        participant.eliminated = true;
        participant.lastSafeLocation = arena.spectatorSpawn();
        clearBedrockReturnCheck(id);
        Bukkit.getScheduler().runTask(this, () -> {
            if (arena != null && participants.get(id) == participant) {
                event.getPlayer().setGameMode(GameMode.SPECTATOR);
                event.getPlayer().sendMessage(ChatColor.RED + "Вы выбыли или кровать команды уничтожена — вы стали зрителем.");
                checkWinner();
            }
        });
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
        clearBedrockReturnCheck(id);
        for (Set<UUID> viewers : shownMarkerTextViewers.values()) viewers.remove(id);
        for (Set<UUID> viewers : shownMarkerOutlineViewers.values()) viewers.remove(id);
        Participant participant = participants.get(id);
        boolean countdownActive = respawnCountdown.contains(id);
        if (!countdownActive) {
            event.getPlayer().setInvulnerable(false);
            event.getPlayer().setCollidable(true);
            event.getPlayer().setCanPickupItems(true);
        }
        if (participant != null && arena != null) {
            Location lastLocation = event.getPlayer().getLocation();
            if (isSafeParticipantLocation(lastLocation, participant))
                participant.lastSafeLocation = lastLocation.clone();
            if (isWithinParticipantArea(lastLocation, participant))
                participant.reconnectLocation = lastLocation.clone();
            else participant.reconnectLocation = lastSafeLocation(participant);
        }
        if (queue.remove(id) != null) broadcastQueue();
        // Keep a disconnected participant and their last safe arena position while the match continues.
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        clearBedrockReturnCheck(id);
        PlayerState restore = pendingRestore.remove(id);
        if (restore != null && arena == null) {
            clearRespawnCountdown(id);
            event.getPlayer().setInvulnerable(false);
            event.getPlayer().setCollidable(true);
            event.getPlayer().setCanPickupItems(true);
            Bukkit.getScheduler().runTask(this, () -> restore.restore(event.getPlayer(), null, true));
            return;
        }
        Participant participant = participants.get(id);
        if (participant != null && arena != null) {
            Bukkit.getScheduler().runTask(this, () -> {
                if (arena == null || participants.get(id) != participant) return;
                Player player = event.getPlayer();
                Scoreboard scoreboard = teamScoreboards.get(id);
                if (scoreboard != null) player.setScoreboard(scoreboard);
                RespawnCountdownState countdown = respawnCountdownStates.get(id);
                if (countdown != null && respawnCountdown.contains(id)) {
                    if (countdown.finished) finishRespawnCountdown(player, participant, countdown);
                    else prepareCountdownPlayer(player, participant, countdown, true);
                    return;
                }
                deathBedSnapshot.remove(id);
                respawnCountdown.remove(id);
                player.setInvulnerable(false);
                player.setCollidable(true);
                player.setCanPickupItems(true);
                player.closeInventory();
                if (participant.eliminated) {
                    participant.reconnectLocation = null;
                    participant.lastSafeLocation = arena.spectatorSpawn();
                    player.setGameMode(GameMode.SPECTATOR);
                    teleportInternally(player, arena.spectatorSpawn());
                    player.sendMessage(ChatColor.RED + "Вы уже выбыли из матча и вернулись зрителем.");
                } else {
                    player.setGameMode(GameMode.SURVIVAL);
                    applyNightVision(player);
                    if (participant.base != null && participant.base.alive) {
                        player.setRespawnLocation(participant.spawn, true);
                    } else {
                        player.setRespawnLocation(null, true);
                    }
                    Location reconnectLocation = participant.reconnectLocation;
                    if (reconnectLocation == null || !isSafeParticipantLocation(reconnectLocation, participant))
                        reconnectLocation = lastSafeLocation(participant);
                    participant.reconnectLocation = null;
                    teleportInternally(player, reconnectLocation == null ? participant.spawn : reconnectLocation);
                    player.sendMessage(ChatColor.GREEN + "Вы вернулись в матч на последнее безопасное место.");
                }
                applyCurrentBedlessGlow(participant, player);
                BlockKey pendingMarker = pendingMarkerNames.get(id);
                if (pendingMarker != null) {
                    Block pendingBlock = arena.world.getBlockAt(pendingMarker.x(), pendingMarker.y(), pendingMarker.z());
                    if (pendingBlock.getType() == Material.STONE)
                        player.sendMessage(ChatColor.YELLOW + "Обозначающий блок ждёт подпись: напишите в чат до 5 символов — что он обозначает.");
                    else pendingMarkerNames.remove(id);
                }
                refreshMarkerVisibility();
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

    private void clearTeamScoreboards() {
        for (Scoreboard scoreboard : teamScoreboards.values()) {
            for (Team team : new ArrayList<>(scoreboard.getTeams())) team.unregister();
        }
        teamScoreboards.clear();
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
                boolean withinFifteenBlocks = viewerPlayer.getWorld().equals(targetPlayer.getWorld())
                        && viewerPlayer.getLocation().distanceSquared(targetPlayer.getLocation()) <= 225.0;
                tagTeam.setNameTagVisibility(teammate || withinFifteenBlocks
                        ? NameTagVisibility.ALWAYS : NameTagVisibility.NEVER);
                TeamInfo targetTeam = TeamInfo.byId(target.teamId);
                // Scoreboard team prefixes appear in the player list as well as above-head names.
                // Keep the team tag for every viewer; visibility rules still only affect overhead names.
                tagTeam.setPrefix(targetTeam == null ? "" : targetTeam.color + "[" + targetTeam.tag + "] ");
                tagTeam.setColor(targetTeam == null ? ChatColor.WHITE : targetTeam.color);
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
        if (color == ChatColor.YELLOW) return NamedTextColor.YELLOW;
        return NamedTextColor.WHITE;
    }

    private void checkWinner() {
        // World/chunk preparation is asynchronous; do not interpret the empty participant map as a loss.
        if (arena == null || ending || matchStarting) return;
        List<Participant> survivors = participants.values().stream().filter(p -> !p.eliminated).toList();
        if (testMatch && !survivors.isEmpty()) return;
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
                        return player == null ? "отключившийся игрок" : player.getName();
                    }).filter(name -> !name.isBlank()).collect(java.util.stream.Collectors.joining(", ")) + ")";
        }
        endGame(winner, true);
    }

    private void endGame(String winner, boolean announce) {
        clearAllBedrockReturnChecks();
        clearAllBedlessGlowTasks();
        lastShopPurchaseClicks.clear();
        if (arena == null || ending) return;
        matchStarting = false;
        ending = true;
        queue.clear();
        restoreLobbyPlatform();
        boolean wasTestMatch = testMatch;
        GameArena finishedArena = arena;
        if (announce) {
            if (winner == null) Bukkit.broadcastMessage(ChatColor.YELLOW + "Матч Bedrock Box завершился без победителя.");
            else Bukkit.broadcastMessage(ChatColor.GOLD + "Победитель Bedrock Box: " + winner + "!");
        }
        for (UUID id : shopVillagers) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) entity.remove();
        }
        shopVillagers.clear();
        clearAllRespawnCountdowns();
        for (MarkerInfo marker : markerDisplays.values()) {
            Entity entity = Bukkit.getEntity(marker.displayId());
            if (entity != null) entity.remove();
            Entity outline = Bukkit.getEntity(marker.outlineId());
            if (outline != null) outline.remove();
        }
        markerDisplays.clear();
        shownMarkerTextViewers.clear();
        shownMarkerOutlineViewers.clear();
        pendingMarkerNames.clear();
        for (Participant participant : participants.values()) {
            Player player = Bukkit.getPlayer(participant.id);
            if (player == null) pendingRestore.put(participant.id, participant.original);
            else {
                player.closeInventory();
                participant.original.restore(player, finishedArena, true);
            }
        }
        finishedArena.dispose();
        participants.clear();
        clearTeamScoreboards();
        arena = null;
        testMatch = false;
        testSolo = false;
        testTrio = false;
        if (wasTestMatch) targetPlayerCount = 4;
        ending = false;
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
        private final Map<UUID, BedInfo> beds = new HashMap<>();
        private final Map<BlockKey, UUID> bedOwners = new HashMap<>();
        private final Map<BlockKey, UUID> chestOwners = new HashMap<>();
        private final Set<BlockKey> baseChests = new HashSet<>();
        private final Set<BlockKey> protectedBlocks = new HashSet<>();
        private final Set<BlockKey> baseSignUnderBlocks = new HashSet<>();
        private final Set<BlockKey> baseFootprint = new HashSet<>();
        private final Set<BlockKey> trioSideConnectorAir = new HashSet<>();
        private final Set<BlockKey> intentionalAir = new HashSet<>();
        private final Set<BlockKey> exitTunnelAir = new HashSet<>();
        private final Set<BlockKey> shopAccessAir = new HashSet<>();
        private final Set<BlockKey> exitTunnelStone = new HashSet<>();
        private final Set<BlockKey> exitTunnelBlocks = new HashSet<>();
        private final Map<Integer, Location> baseExits = new HashMap<>();
        private final Map<Integer, BaseLayout> baseLayouts = new HashMap<>();
        private final Map<Integer, BasePlacement> basePlacementsByTeam = new HashMap<>();
        private final Map<Integer, BasePlacement> basePlacementsBySide = new HashMap<>();
        private final List<ShopPlacement> shopPlacements = new ArrayList<>();
        private final Set<Long> pluginChunkTickets = new HashSet<>();

        private GameArena(World world, int minX, int minZ, int baseY, int size, int height) {
            this.world = world;
            this.minX = minX;
            this.minZ = minZ;
            this.baseY = baseY;
            this.size = size;
            this.height = height;
        }

        private void registerBasePlacement(int teamId, BasePlacement placement) {
            if (baseLayouts.containsKey(teamId) || basePlacementsByTeam.containsKey(teamId)
                    || basePlacementsBySide.containsKey(placement.side()))
                throw new IllegalStateException("Повторное назначение стороны базы " + placement.side());
            basePlacementsByTeam.put(teamId, placement);
            basePlacementsBySide.put(placement.side(), placement);
        }

        private int lateralOffset(int side) {
            BasePlacement placement = basePlacementsBySide.get(side);
            if (placement == null) throw new IllegalStateException("Не задано место базы для стороны " + side);
            return placement.lateralOffset();
        }

        private int baseFloorY(int side) {
            BasePlacement placement = basePlacementsBySide.get(side);
            if (placement == null) throw new IllegalStateException("Не задана высота базы для стороны " + side);
            return placement.floorY();
        }

        private void build() {
            // Chunks are asynchronously prepared before any block access in the arena.
            configurePermanentDayAndSun(world);
            world.setDifficulty(Difficulty.NORMAL);
            world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
            world.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        }

        private void retainLoadedBoxChunks() {
            int maxX = minX + size - 1;
            int maxZ = minZ + size - 1;
            for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
                for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
                    world.addPluginChunkTicket(chunkX, chunkZ, BedrockBoxPlugin.this);
                    pluginChunkTickets.add((((long) chunkX) << 32) | (chunkZ & 0xffffffffL));
                }
            }
        }

        private void retainBaseFootprintChunks() {
            for (BlockKey key : baseFootprint) {
                int chunkX = key.x >> 4;
                int chunkZ = key.z >> 4;
                long ticket = (((long) chunkX) << 32) | (chunkZ & 0xffffffffL);
                if (pluginChunkTickets.add(ticket))
                    world.addPluginChunkTicket(chunkX, chunkZ, BedrockBoxPlugin.this);
            }
        }

        private void buildBaseExitTunnel(int teamId, int side) {
            int floorY = baseFloorY(side);
            int tunnelLength = BASE_EXIT_TUNNEL_LENGTH;
            // Keep the original inward duo tunnel unchanged; the third berth uses a separate
            // outward bedrock-lined tunnel through the protruding bedrock extension.
            for (int radial = -tunnelLength; radial <= 1; radial++) {
                for (int tangent = 4; tangent <= 6; tangent++) {
                    setExitTunnelStone(radial, floorY, tangent, side);
                    setExitTunnelStone(radial, floorY + 3, tangent, side);
                    for (int level = 1; level <= 2; level++) {
                        BlockKey air = setExitTunnelAir(radial, floorY + level, tangent, side);
                        if (radial < 0 && !baseFootprint.add(air))
                            throw new IllegalStateException("Туннель выхода пересёкся с другой базой: " + air);
                    }
                }
                // Close the full 4-block-high tunnel frame at both side corners. The corridor
                // itself is only tangent 4..6 and levels 1..2; leaving the corner cells to the
                // surrounding base blueprint can expose air where the tunnel meets the box fill.
                for (int level = 0; level <= 3; level++) {
                    setExitTunnelStone(radial, floorY + level, 3, side);
                    setExitTunnelStone(radial, floorY + level, 7, side);
                }
            }
            int[] exit = transformBaseCell(-tunnelLength, 5, side, this);
            baseExits.put(teamId, new Location(world, minX + size / 2.0 + exit[0] + 0.5,
                    floorY + 1, minZ + size / 2.0 + exit[1] + 0.5));
        }

        private BlockKey setExitTunnelAir(int radial, int y, int tangent, int side) {
            int[] offset = transformBaseCell(radial, tangent, side, this);
            Block block = world.getBlockAt(minX + size / 2 + offset[0], y,
                    minZ + size / 2 + offset[1]);
            block.setType(Material.AIR, false);
            BlockKey key = BlockKey.of(block);
            intentionalAir.add(key);
            exitTunnelAir.add(key);
            exitTunnelBlocks.add(key);
            return key;
        }

        private void setExitTunnelStone(int radial, int y, int tangent, int side) {
            int[] offset = transformBaseCell(radial, tangent, side, this);
            Block block = world.getBlockAt(minX + size / 2 + offset[0], y,
                    minZ + size / 2 + offset[1]);
            block.setType(Material.STONE, false);
            BlockKey key = BlockKey.of(block);
            intentionalAir.remove(key);
            exitTunnelStone.add(key);
            exitTunnelBlocks.add(key);
        }

        private void registerShop(Villager villager, int teamId, int category, Location location) {
            shopPlacements.add(new ShopPlacement(villager.getUniqueId(), teamId, category, location.clone()));
        }

        private void buildTeamBase(TeamInfo team, List<Player> teammates, int side, int playerSlots) {
            int floorY = baseFloorY(side);
            int centerX = minX + size / 2;
            int centerZ = minZ + size / 2;
            boolean duoLayout = playerSlots >= 2;
            int bedSlotCount = playerSlots;
            int shopSlotCount = playerSlots;
            if (playerSlots < 1 || playerSlots > 3)
                throw new IllegalStateException("Поддерживается от одной до трёх базовых позиций на команду");
            if (baseLayouts.put(team.id, new BaseLayout(side, duoLayout, playerSlots)) != null) {
                throw new IllegalStateException("Повторно строится база команды " + team.displayName);
            }

            int blueprintTangentLength = baseBlueprintTangentLength(playerSlots);
            for (int layer = 0; layer < BASE_BLUEPRINT.length; layer++) {
                String[] rows = BASE_BLUEPRINT[layer];
                for (int z = 0; z < blueprintTangentLength; z++) {
                    for (int x = 0; x < rows[z].length(); x++) {
                        char mark = rows[z].charAt(x);
                        int[] offset = transformBaseCell(x, z, side, this);
                        Block block = world.getBlockAt(centerX + offset[0], floorY + layer, centerZ + offset[1]);
                        BlockKey blockKey = BlockKey.of(block);
                        if (!baseFootprint.add(blockKey)) {
                            throw new IllegalStateException("Базы пересекаются в координатах "
                                    + block.getX() + "," + block.getY() + "," + block.getZ());
                        }
                        boolean shopAccessCell = layer == 1 && x == 10
                                && ((z == 1 && shopSlotCount >= 1) || (z == 9 && shopSlotCount >= 2));
                        if (shopAccessCell) {
                            block.setType(Material.AIR, false);
                            intentionalAir.add(blockKey);
                            shopAccessAir.add(blockKey);
                            continue;
                        }
                        if (playerSlots >= 3 && isTrioSideConnectorCell(layer, x, z)) {
                            block.setType(Material.AIR, false);
                            intentionalAir.add(blockKey);
                            trioSideConnectorAir.add(blockKey);
                            continue;
                        }
                        if (mark == '.') {
                            block.setType(Material.AIR, false);
                            intentionalAir.add(blockKey);
                            continue;
                        }
                        if (mark == 'C') {
                            block.setType(Material.AIR, false);
                            intentionalAir.add(blockKey);
                            continue;
                        }
                        if (mark == 'b' || mark == 'h' || mark == 'S') continue;

                        if (mark == '_' || mark == 'T') {
                            String slabType = mark == 'T' ? "top" : "bottom";
                            block.setBlockData(Bukkit.createBlockData(
                                    "minecraft:stone_brick_slab[type=" + slabType + "]"), false);
                        } else {
                            boolean keepBoundaryOrOverhangBedrock = mark == '#'
                                    && (!isInsideBox(block.getX(), block.getY(), block.getZ())
                                    || isArenaShellBlock(block.getX(), block.getY(), block.getZ()));
                            block.setType(keepBoundaryOrOverhangBedrock ? Material.BEDROCK : Material.STONE, false);
                        }
                        if (mark == '_' || mark == 'T') {
                            protectedBlocks.add(BlockKey.of(block));
                        }
                    }
                }
            }
            if (playerSlots >= 3) {
                buildTrioSideExtension(side, floorY);
                buildTrioExitGapCap(side, floorY);
            }
            buildBaseOuterBedrock(side, floorY, playerSlots);
            buildBaseExitTunnel(team.id, side);

            List<int[]> bedCells = new ArrayList<>();
            for (int z = 0; z < BASE_TANGENT_LENGTH; z++) for (int x = 0; x < BASE_RADIAL_WIDTH; x++)
                if (BASE_BLUEPRINT[1][z].charAt(x) == 'b') bedCells.add(new int[] {x, z});
            if (bedSlotCount >= 3) {
                for (int extensionZ = 0; extensionZ < TRIO_SIDE_EXTENSION_TANGENT_LENGTH; extensionZ++)
                    for (int x = 0; x < BASE_RADIAL_WIDTH; x++)
                        if (TRIO_EXTENSION_BLUEPRINT[1][extensionZ].charAt(x) == 'b')
                            bedCells.add(new int[] {x, BASE_TANGENT_LENGTH + extensionZ});
            }
            bedCells.sort((a, b) -> Integer.compare(a[1], b[1]));
            for (int slot = 0; slot < bedCells.size() && slot < bedSlotCount; slot++) {
                int x = bedCells.get(slot)[0];
                int z = bedCells.get(slot)[1];
                int[] footOffset = transformBaseCell(x, z, side, this);
                int[] headOffset = transformBaseCell(x + 1, z, side, this);
                BlockFace facing = rotateFace(BlockFace.EAST, side);
                Block foot = world.getBlockAt(centerX + footOffset[0], floorY + 1, centerZ + footOffset[1]);
                Block head = world.getBlockAt(centerX + headOffset[0], floorY + 1, centerZ + headOffset[1]);
                Material bedMaterial = team.bed;
                Bed footData = (Bed) bedMaterial.createBlockData();
                footData.setFacing(facing);
                footData.setPart(Bed.Part.FOOT);
                Bed headData = (Bed) bedMaterial.createBlockData();
                headData.setFacing(facing);
                headData.setPart(Bed.Part.HEAD);
                foot.setBlockData(footData, false);
                head.setBlockData(headData, false);

                int chestZ = switch (slot) {
                    case 0 -> 1;
                    case 1 -> 9;
                    case 2 -> BASE_TANGENT_LENGTH + 1;
                    default -> throw new IllegalStateException("Неизвестное место игрока: " + slot);
                };
                int[] chestOffset = transformBaseCell(8, chestZ, side, this);
                int[] pairedChestOffset = transformBaseCell(9, chestZ, side, this);
                int[] signOffset = transformBaseCell(11, z, side, this);
                Block chest = world.getBlockAt(centerX + chestOffset[0], floorY + 1, centerZ + chestOffset[1]);
                Block pairedChest = world.getBlockAt(centerX + pairedChestOffset[0], floorY + 1,
                        centerZ + pairedChestOffset[1]);
                BlockFace chestFacing = rotateFace(BlockFace.SOUTH, side);
                chest.setType(Material.CHEST, false);
                pairedChest.setType(Material.CHEST, false);
                Chest chestData = (Chest) chest.getBlockData();
                chestData.setFacing(chestFacing);
                chestData.setType(Chest.Type.RIGHT);
                chest.setBlockData(chestData, false);
                Chest pairedChestData = (Chest) pairedChest.getBlockData();
                pairedChestData.setFacing(chestFacing);
                pairedChestData.setType(Chest.Type.LEFT);
                pairedChest.setBlockData(pairedChestData, false);
                baseChests.add(BlockKey.of(chest));
                baseChests.add(BlockKey.of(pairedChest));
                Block signBlock = world.getBlockAt(centerX + signOffset[0], floorY + 3, centerZ + signOffset[1]);
                signBlock.setType(Material.BIRCH_WALL_SIGN, false);
                BlockData signData = signBlock.getBlockData();
                if (signData instanceof Directional directional) {
                    directional.setFacing(rotateFace(BlockFace.WEST, side));
                    signBlock.setBlockData(signData, false);
                }
                if (signBlock.getState() instanceof Sign sign) {
                    sign.setLine(0, "База игрока");
                    sign.setLine(1, slot < teammates.size()
                            ? "(" + teammates.get(slot).getName() + ")" : "(тиммейт)");
                    sign.setLine(2, "");
                    sign.setLine(3, "");
                    sign.update(true, false);
                }

                protectedBlocks.add(BlockKey.of(foot));
                protectedBlocks.add(BlockKey.of(head));
                protectedBlocks.add(BlockKey.of(chest));
                protectedBlocks.add(BlockKey.of(pairedChest));
                protectedBlocks.add(BlockKey.of(signBlock));
                BlockKey signUnderKey = BlockKey.of(signBlock.getRelative(BlockFace.DOWN));
                baseSignUnderBlocks.add(signUnderKey);
                protectedBlocks.remove(signUnderKey);
                protectedBlocks.add(BlockKey.of(foot.getRelative(BlockFace.DOWN)));
                protectedBlocks.add(BlockKey.of(head.getRelative(BlockFace.DOWN)));
                protectedBlocks.add(BlockKey.of(chest.getRelative(BlockFace.DOWN)));
                protectedBlocks.add(BlockKey.of(pairedChest.getRelative(BlockFace.DOWN)));
                if (slot < teammates.size()) {
                    UUID ownerId = teammates.get(slot).getUniqueId();
                    chestOwners.put(BlockKey.of(chest), ownerId);
                    chestOwners.put(BlockKey.of(pairedChest), ownerId);
                    BedInfo info = new BedInfo(ownerId, team.id, bedMaterial, foot, head, chest, signBlock,
                            playerSpawn(side, slot));
                    beds.put(ownerId, info);
                    bedOwners.put(BlockKey.of(foot), ownerId);
                    bedOwners.put(BlockKey.of(head), ownerId);
                }
            }
        }

        private void buildTrioSideExtension(int side, int floorY) {
            int centerX = minX + size / 2;
            int centerZ = minZ + size / 2;
            for (int layer = 0; layer < TRIO_EXTENSION_BLUEPRINT.length; layer++) {
                for (int extensionZ = 0; extensionZ < TRIO_SIDE_EXTENSION_TANGENT_LENGTH; extensionZ++) {
                    int tangent = BASE_TANGENT_LENGTH + extensionZ;
                    for (int x = 0; x < BASE_RADIAL_WIDTH; x++) {
                        char mark = TRIO_EXTENSION_BLUEPRINT[layer][extensionZ].charAt(x);
                        int[] offset = transformBaseCell(x, tangent, side, this);
                        Block block = world.getBlockAt(centerX + offset[0], floorY + layer, centerZ + offset[1]);
                        BlockKey key = BlockKey.of(block);
                        if (!baseFootprint.add(key))
                            throw new IllegalStateException("Боковое крыло трио пересеклось с базой или туннелем: " + key);

                        boolean thirdShopAccess = layer == 1 && x == 10 && tangent == BASE_TANGENT_LENGTH + 1;
                        if (thirdShopAccess) {
                            block.setType(Material.AIR, false);
                            intentionalAir.add(key);
                            shopAccessAir.add(key);
                            continue;
                        }
                        if (mark == '.') {
                            block.setType(Material.AIR, false);
                            intentionalAir.add(key);
                            continue;
                        }
                        if (mark == 'C') {
                            block.setType(Material.AIR, false);
                            intentionalAir.add(key);
                            continue;
                        }
                        if (mark == 'b' || mark == 'h' || mark == 'S') continue;
                        if (mark == '_' || mark == 'T') {
                            String slabType = mark == 'T' ? "top" : "bottom";
                            block.setBlockData(Bukkit.createBlockData(
                                    "minecraft:stone_brick_slab[type=" + slabType + "]"), false);
                            protectedBlocks.add(key);
                        } else {
                            boolean keepBoundaryOrOverhangBedrock = mark == '#'
                                    && (!isInsideBox(block.getX(), block.getY(), block.getZ())
                                    || isArenaShellBlock(block.getX(), block.getY(), block.getZ()));
                            block.setType(keepBoundaryOrOverhangBedrock ? Material.BEDROCK : Material.STONE, false);
                        }
                    }
                }
            }
        }

        private void buildTrioExitGapCap(int side, int floorY) {
            int centerX = minX + size / 2;
            int centerZ = minZ + size / 2;
            int capY = floorY + TRIO_EXTENSION_BLUEPRINT.length;
            for (int tangent = TRIO_EXIT_GAP_START_TANGENT;
                    tangent < TRIO_EXIT_GAP_START_TANGENT + TRIO_EXIT_GAP_WIDTH; tangent++) {
                int[] offset = transformBaseCell(TRIO_EXIT_GAP_RADIAL, tangent, side, this);
                Block block = world.getBlockAt(centerX + offset[0], capY, centerZ + offset[1]);
                BlockKey key = BlockKey.of(block);
                if (!baseFootprint.add(key))
                    throw new IllegalStateException("Каменная надстройка выхода трио пересеклась с другой геометрией: " + key);
                block.setType(Material.STONE, false);
                intentionalAir.remove(key);
            }
        }

        private void buildBaseOuterBedrock(int side, int floorY, int playerSlots) {
            int centerX = minX + size / 2;
            int centerZ = minZ + size / 2;
            int tangentLength = baseFootprintTangentLength(playerSlots);
            for (int layer = 0; layer < BASE_EXTERNAL_BEDROCK_LAYERS; layer++) {
                for (int y = 0; y < BASE_BLUEPRINT.length; y++) {
                    for (int tangent = 0; tangent < tangentLength; tangent++) {
                        int[] offset = transformBaseCell(BASE_RADIAL_WIDTH + layer, tangent, side, this);
                        Block block = world.getBlockAt(centerX + offset[0], floorY + y, centerZ + offset[1]);
                        BlockKey key = BlockKey.of(block);
                        if (!baseFootprint.add(key))
                            throw new IllegalStateException("Наружные слои бедрока пересеклись с базой или туннелем: " + key);
                        block.setType(Material.BEDROCK, false);
                    }
                }
            }
        }

        private Location playerSpawn(int side, int memberIndex) {
            int centerX = minX + size / 2;
            int centerZ = minZ + size / 2;
            if (memberIndex < 0 || memberIndex > 2)
                throw new IllegalArgumentException("Для базы доступно три места спавна: " + memberIndex);
            int x = baseSpawnXForSlot(memberIndex);
            int z = baseSpawnZForSlot(memberIndex);
            int[] offset = transformBaseCell(x, z, side, this);
            int floorY = baseFloorY(side);
            BlockFace facing = rotateFace(BlockFace.WEST, side);
            return new Location(world, centerX + offset[0] + 0.5, floorY + 1,
                    centerZ + offset[1] + 0.5, yawForFacing(facing), 0);
        }

        private Location traderLocation(int side, int memberIndex) {
            int centerX = minX + size / 2;
            int centerZ = minZ + size / 2;
            if (memberIndex < 0 || memberIndex > 2)
                throw new IllegalArgumentException("Для базы доступно три места магазина: " + memberIndex);
            int boothX = 11;
            int boothZ = switch (memberIndex) {
                case 0 -> 1;
                case 1 -> 9;
                case 2 -> BASE_TANGENT_LENGTH + 1;
                default -> throw new IllegalArgumentException("Для базы доступно три места магазина: " + memberIndex);
            };
            int[] offset = transformBaseCell(boothX, boothZ, side, this);
            int floorY = baseFloorY(side);
            BlockFace facing = rotateFace(BlockFace.WEST, side);
            return new Location(world, centerX + offset[0] + 0.5, floorY + 1,
                    centerZ + offset[1] + 0.5, yawForFacing(facing), 0);
        }

        private boolean isInsideBox(int x, int y, int z) {
            return x >= minX && x < minX + size && z >= minZ && z < minZ + size
                    && y >= baseY && y < baseY + height;
        }

        private boolean isInsideBoxBoundary(Location location) {
            return location != null && location.getWorld() != null && location.getWorld().equals(world)
                    && isInsideBox(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }

        private boolean isWithinTeamBaseBoundary(Location location, int teamId) {
            if (location.getWorld() == null || !location.getWorld().equals(world)) return false;
            BasePlacement placement = basePlacementsByTeam.get(teamId);
            BaseLayout layout = baseLayouts.get(teamId);
            if (placement == null || layout == null) return false;
            int x = location.getBlockX();
            int z = location.getBlockZ();
            int centerX = minX + size / 2;
            int centerZ = minZ + size / 2;
            int maxX = minX + size - 1;
            int maxZ = minZ + size - 1;
            int localRadial;
            int localTangent;
            switch (Math.floorMod(placement.side(), 4)) {
                case 0 -> {
                    localRadial = x - (maxX - 7);
                    localTangent = z - (centerZ - 19 + placement.lateralOffset());
                }
                case 1 -> {
                    localRadial = z - (maxZ - 7);
                    localTangent = centerX + 18 + placement.lateralOffset() - x;
                }
                case 2 -> {
                    localRadial = minX + 7 - x;
                    localTangent = centerZ + 18 + placement.lateralOffset() - z;
                }
                default -> {
                    localRadial = minZ + 7 - z;
                    localTangent = x - (centerX - 19 + placement.lateralOffset());
                }
            }
            int tangentLength = baseFootprintTangentLength(layout.playerCount());
            int y = location.getBlockY();
            return localRadial >= -BASE_EXIT_TUNNEL_LENGTH && localRadial < BASE_RADIAL_WIDTH
                    && localTangent >= 0 && localTangent < tangentLength
                    && y >= placement.floorY() + 1 && y < placement.floorY() + 4;
        }

        private boolean isWithinAnyTeamBaseBoundary(Location location) {
            if (location == null || location.getWorld() == null || !location.getWorld().equals(world)) return false;
            for (int teamId : basePlacementsByTeam.keySet())
                if (isWithinTeamBaseBoundary(location, teamId)) return true;
            return false;
        }

        private boolean isArenaShellBlock(int x, int y, int z) {
            return isInsideBox(x, y, z) && (x == minX || x == minX + size - 1
                    || z == minZ || z == minZ + size - 1 || y == baseY || y == baseY + height - 1);
        }

        private boolean isSafeStanding(Location location) {
            int x = location.getBlockX();
            int y = location.getBlockY();
            int z = location.getBlockZ();
            return world.getBlockAt(x, y, z).getType().isAir()
                    && world.getBlockAt(x, y + 1, z).getType().isAir()
                    && world.getBlockAt(x, y - 1, z).getType().isSolid();
        }

        private boolean isConnectedDuoSpawn(int side) {
            return isConnectedStanding(playerSpawn(side, 0), playerSpawn(side, 1));
        }

        private boolean areTeamSpawnsConnected(int side, int playerSlots) {
            for (int slot = 0; slot < playerSlots; slot++)
                if (!isConnectedStanding(playerSpawn(side, slot), playerSpawn(side, 0))) return false;
            return true;
        }

        private boolean isConnectedStanding(Location start, Location target) {
            BlockKey goal = new BlockKey(target.getBlockX(), target.getBlockY(), target.getBlockZ());
            BlockKey first = new BlockKey(start.getBlockX(), start.getBlockY(), start.getBlockZ());
            List<BlockKey> queue = new ArrayList<>();
            Set<BlockKey> visited = new HashSet<>();
            queue.add(first);
            visited.add(first);
            int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int at = 0; at < queue.size(); at++) {
                BlockKey current = queue.get(at);
                if (current.equals(goal)) return true;
                for (int[] direction : directions) {
                    BlockKey next = new BlockKey(current.x + direction[0], current.y, current.z + direction[1]);
                    if (!visited.add(next) || !baseFootprint.contains(next)) continue;
                    Location candidate = new Location(world, next.x + 0.5, next.y, next.z + 0.5);
                    if (isSafeStanding(candidate)) queue.add(next);
                }
            }
            return false;
        }

        private boolean contains(Location location) {
            if (location.getWorld() == null || !location.getWorld().equals(world)) return false;
            BlockKey key = new BlockKey(location.getBlockX(), location.getBlockY(), location.getBlockZ());
            boolean inBox = location.getBlockX() >= minX && location.getBlockX() < minX + size
                    && location.getBlockZ() >= minZ && location.getBlockZ() < minZ + size
                    && location.getBlockY() >= baseY && location.getBlockY() < baseY + height;
            return inBox || baseFootprint.contains(key);
        }

        private boolean isInterior(Location location) {
            if (location.getWorld() == null || !location.getWorld().equals(world)) return false;
            BlockKey key = new BlockKey(location.getBlockX(), location.getBlockY(), location.getBlockZ());
            if (baseFootprint.contains(key)) return true;
            return location.getBlockX() > minX && location.getBlockX() < minX + size - 1
                    && location.getBlockZ() > minZ && location.getBlockZ() < minZ + size - 1
                    && location.getBlockY() > baseY && location.getBlockY() < baseY + height - 1;
        }

        private boolean isSpectatorWithinBoundary(Location location) {
            if (location.getWorld() == null || !location.getWorld().equals(world)) return false;
            int x = location.getBlockX();
            int y = location.getBlockY();
            int z = location.getBlockZ();
            // The built base footprint, including its overhang and exits, is valid spectator space too.
            if (baseFootprint.contains(new BlockKey(x, y, z))) return true;
            // Spectators may fly through the arena, but must remain on the inside of the bedrock boundary.
            return x > minX && x < minX + size - 1
                    && z > minZ && z < minZ + size - 1
                    && y > baseY && y < baseY + height - 1;
        }

        private boolean isPlayableLocation(Location location) {
            if (location.getWorld() == null || !location.getWorld().equals(world)) return false;
            int x = location.getBlockX();
            int y = location.getBlockY();
            int z = location.getBlockZ();
            if (baseFootprint.contains(new BlockKey(x, y, z))) return true;
            int baseOverhang = 6;
            return x >= minX - baseOverhang && x < minX + size + baseOverhang
                    && z >= minZ - baseOverhang && z < minZ + size + baseOverhang
                    && y >= baseY + 1 && y < baseY + height - 1;
        }

        private Location clamp(Location location) {
            double x = Math.max(minX + 1.5, Math.min(minX + size - 1.5, location.getX()));
            double z = Math.max(minZ + 1.5, Math.min(minZ + size - 1.5, location.getZ()));
            double y = Math.max(baseY + 1.1, Math.min(baseY + height - 2.0, location.getY()));
            return new Location(world, x, y, z, location.getYaw(), location.getPitch());
        }

        private Location spectatorSpawn() {
            for (BedInfo bed : beds.values()) {
                if (bed.alive) return bed.spawn.clone().add(0, 1, 0);
            }
            return new Location(world, minX + size / 2.0, baseY + height / 2.0, minZ + size / 2.0);
        }

        private void dispose() {
            for (long chunkKey : pluginChunkTickets) {
                int chunkX = (int) (chunkKey >> 32);
                int chunkZ = (int) chunkKey;
                world.removePluginChunkTicket(chunkX, chunkZ, BedrockBoxPlugin.this);
            }
            pluginChunkTickets.clear();
            disposeMatchWorld(world);
        }
    }

    private static final class EmptyWorldGenerator extends ChunkGenerator {
        private final int size;
        private final int height;
        private final int requestedBaseY;

        private EmptyWorldGenerator(int size, int height, int requestedBaseY) {
            this.size = size;
            this.height = height;
            this.requestedBaseY = requestedBaseY;
        }

        private int floorY(World world) {
            return Math.max(world.getMinHeight() + 1,
                    Math.min(world.getMaxHeight() - height - 1, requestedBaseY));
        }

        @Override
        public Location getFixedSpawnLocation(World world, Random random) {
            // Keep Paper's mandatory initial spawn-area preparation away from the playable box.
            // The actual match spawn is set to the arena center after createWorld() returns.
            double safeOutside = size + 128.5;
            return new Location(world, safeOutside, floorY(world) + 1, safeOutside);
        }

        @Override
        public ChunkData generateChunkData(World world, Random random, int chunkX, int chunkZ, BiomeGrid biome) {
            ChunkData data = createChunkData(world);
            int minX = -(size / 2);
            int minZ = -(size / 2);
            int maxX = minX + size - 1;
            int maxZ = minZ + size - 1;
            int minY = floorY(world);
            int maxY = minY + height - 1;
            int outerMinX = minX - EXTERNAL_BEDROCK_LAYERS;
            int outerMaxX = maxX + EXTERNAL_BEDROCK_LAYERS;
            int outerMinZ = minZ - EXTERNAL_BEDROCK_LAYERS;
            int outerMaxZ = maxZ + EXTERNAL_BEDROCK_LAYERS;
            int outerMinY = minY - EXTERNAL_BEDROCK_LAYERS;
            int outerMaxY = maxY + EXTERNAL_BEDROCK_LAYERS;
            int worldChunkX = chunkX << 4;
            int worldChunkZ = chunkZ << 4;

            for (int localX = 0; localX < 16; localX++) {
                int x = worldChunkX + localX;
                if (x < outerMinX || x > outerMaxX) continue;
                for (int localZ = 0; localZ < 16; localZ++) {
                    int z = worldChunkZ + localZ;
                    if (z < outerMinZ || z > outerMaxZ) continue;
                    boolean outsideCore = x < minX || x > maxX || z < minZ || z > maxZ;
                    boolean wall = x == minX || x == maxX || z == minZ || z == maxZ;
                    for (int y = outerMinY; y <= outerMaxY; y++) {
                        boolean outsideCoreLayer = y < minY || y > maxY;
                        Material material = outsideCore || outsideCoreLayer || wall || y == minY || y == maxY
                                ? Material.BEDROCK : Material.STONE;
                        data.setBlock(localX, y, localZ, material);
                    }
                }
            }
            return data;
        }
    }

    private enum HeightVariant { LOWEST, LOW, MIDDLE, HIGH, HIGHEST }
    private record Cost(Material material, int amount, Map<Enchantment, Integer> enchantments) { }
    private record Offer(int category, String title, ItemStack product, List<Cost> costs) { }
    private record ShopClickStamp(int offerIndex, long nanoTime) { }
    private record BasePlacement(int side, int lateralOffset, int floorY) { }
    private record MarkerInfo(UUID ownerId, UUID displayId, UUID outlineId) { }
    private record PlacementCandidate(Map<Integer, BasePlacement> placements, double minimumDistanceSquared) { }
    private record BaseLayout(int side, boolean duo, int playerCount) { }
    private record ShopPlacement(UUID villagerId, int teamId, int category, Location location) { }
    private record BlockKey(int x, int y, int z) {
        private static BlockKey of(Block block) { return new BlockKey(block.getX(), block.getY(), block.getZ()); }
    }

    private static final class BedInfo {
        private final UUID ownerId;
        private final int teamId;
        private final Material color;
        private final Block foot;
        private final Block head;
        private final Block chest;
        private final Block sign;
        private final Location spawn;
        private boolean alive = true;
        private BedInfo(UUID ownerId, int teamId, Material color, Block foot, Block head, Block chest, Block sign, Location spawn) {
            this.ownerId = ownerId;
            this.teamId = teamId;
            this.color = color;
            this.foot = foot;
            this.head = head;
            this.chest = chest;
            this.sign = sign;
            this.spawn = spawn;
        }
    }

    private static final class RespawnCountdownState {
        private final boolean bedAliveAtDeath;
        private int secondsRemaining;
        private boolean finished;
        private RespawnCountdownState(boolean bedAliveAtDeath, int secondsRemaining) {
            this.bedAliveAtDeath = bedAliveAtDeath;
            this.secondsRemaining = secondsRemaining;
        }
    }

    private static final class Participant {
        private final UUID id;
        private final PlayerState original;
        private final int teamId;
        private BedInfo base;
        private Location spawn;
        private Location lastSafeLocation;
        private Location reconnectLocation;
        private boolean diedWithBedAvailable;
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
        private int page;
        private int category;
        @Override public Inventory getInventory() { return inventory; }
    }

    private static final class MarkerSettingsHolder implements InventoryHolder {
        private Inventory inventory;
        private int page;
        private int category;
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
        private final double maxHealth;
        private final int level;
        private final float experience;
        private final int totalExperience;
        private final boolean allowFlight;
        private final boolean flying;
        private final Collection<PotionEffect> effects;
        private final Scoreboard scoreboard;
        private final Location respawnLocation;

        private PlayerState(Player player) {
            location = player.getLocation().clone();
            gameMode = player.getGameMode();
            storage = cloneItems(player.getInventory().getStorageContents());
            armor = cloneItems(player.getInventory().getArmorContents());
            offhand = player.getInventory().getItemInOffHand() == null ? null : player.getInventory().getItemInOffHand().clone();
            food = player.getFoodLevel();
            saturation = player.getSaturation();
            health = player.getHealth();
            maxHealth = player.getMaxHealth();
            level = player.getLevel();
            experience = player.getExp();
            totalExperience = player.getTotalExperience();
            allowFlight = player.getAllowFlight();
            flying = player.isFlying();
            effects = new ArrayList<>(player.getActivePotionEffects());
            scoreboard = player.getScoreboard();
            Location currentRespawn = player.getRespawnLocation();
            respawnLocation = currentRespawn == null ? null : currentRespawn.clone();
        }

        private static PlayerState capture(Player player) { return new PlayerState(player); }

        private void restore(Player player, GameArena oldArena, boolean lobbyKit) {
            player.setGameMode(gameMode);
            player.setFlying(false);
            player.setAllowFlight(allowFlight);
            if (lobbyKit) {
                player.getInventory().clear();
                player.getInventory().setArmorContents(new ItemStack[4]);
                player.getInventory().setItemInOffHand(null);
                player.getInventory().setItem(0, new ItemStack(Material.WOODEN_PICKAXE));
                player.setFoodLevel(20);
                player.setSaturation(20f);
            } else {
                player.getInventory().setStorageContents(cloneItems(storage));
                player.getInventory().setArmorContents(cloneItems(armor));
                player.getInventory().setItemInOffHand(offhand == null ? null : offhand.clone());
                player.setFoodLevel(food);
                player.setSaturation(saturation);
            }
            player.setLevel(level);
            player.setExp(experience);
            player.setTotalExperience(totalExperience);
            for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
            for (PotionEffect effect : effects) player.addPotionEffect(effect);
            AttributeInstance maxHealthAttribute = player.getAttribute(Attribute.MAX_HEALTH);
            double restoredMaxHealth = lobbyKit ? LOBBY_HEALTH : maxHealth;
            if (maxHealthAttribute != null) maxHealthAttribute.setBaseValue(restoredMaxHealth);
            player.setHealth(lobbyKit ? LOBBY_HEALTH : Math.max(1.0, Math.min(health, restoredMaxHealth)));
            if (allowFlight && flying) player.setFlying(true);
            player.setScoreboard(scoreboard);
            player.setRespawnLocation(respawnLocation, true);
            Location returnTo = location;
            if (oldArena != null) oldArenaPluginTeleport(player, returnTo);
            else player.teleport(returnTo);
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
