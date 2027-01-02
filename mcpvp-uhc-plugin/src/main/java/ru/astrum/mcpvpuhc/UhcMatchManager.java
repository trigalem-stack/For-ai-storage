package ru.astrum.mcpvpuhc;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.WorldCreator;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.data.type.Bed;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.command.CommandExecutor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.NameTagVisibility;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Vector;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

/** Queue, match, temporary world and boundary protections for MCPvP UHC. */
final class UhcMatchManager implements Listener, CommandExecutor, TabCompleter {
    private static final int MAX_PLAYERS = 12;
    private static final int MAX_TEAMS = 4;
    private final McpvpUhcPlugin plugin;
    private final Map<UUID, UhcTeam> queue = new LinkedHashMap<>();
    private final Map<UUID, Participant> participants = new LinkedHashMap<>();
    private final Set<BlockKey> playerPlaced = new HashSet<>();
    private final Set<UUID> internalTeleports = new HashSet<>();
    private final Set<UUID> pendingKitSelections = new HashSet<>();
    private final Map<UUID, Scoreboard> originalScoreboards = new HashMap<>();
    private final Map<UUID, PlayerSnapshot> pendingRestore = new LinkedHashMap<>();
    private final Map<BlockKey, BlockState> lobbyOriginals = new LinkedHashMap<>();
    private final Map<BlockKey, UhcTeam> lobbySigns = new LinkedHashMap<>();
    private final NamespacedKey signTeamKey;
    private final NamespacedKey menuTeamKey;
    private final Path restoreFile;
    private World lobbyWorld;
    private World matchWorld;
    private BukkitTask startTask;
    private boolean starting;
    private boolean ending;
    private boolean selectingRoundKit;
    private boolean initialKitSelection;
    private int initialSelectionPlayerCount;
    private int initialSelectionTeamCount;
    private boolean seriesFinished;
    private boolean soloTestMode;
    private int targetCount = 4;
    private int configuredRounds = 1;
    private int roundsToPlay = 1;
    private int currentRound = 1;
    private final Map<UhcTeam, Integer> seriesScores = new EnumMap<>(UhcTeam.class);

    UhcMatchManager(McpvpUhcPlugin plugin) {
        this.plugin = plugin;
        signTeamKey = new NamespacedKey(plugin, "lobby_team");
        menuTeamKey = new NamespacedKey(plugin, "menu_team");
        restoreFile = plugin.getDataFolder().toPath().resolve("pending-restores.yml");
        targetCount = Math.max(2, Math.min(MAX_PLAYERS, plugin.getConfig().getInt("game.target-players", 4)));
        loadPendingRestores();
    }

    boolean isMatchActive() { return matchWorld != null || starting; }

    boolean isParticipant(Player player) { return participants.containsKey(player.getUniqueId()); }

    List<String> rootCommands() {
        return List.of("team", "p", "join", "leave", "stop", "start", "test", "status");
    }

    List<String> tabComplete(String[] args) {
        if (args.length == 2 && args[0].equalsIgnoreCase("team"))
            return UhcTeam.all().stream().map(team -> team.key).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("p"))
            return List.of("2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");
        if (args.length == 3 && args[0].equalsIgnoreCase("p"))
            return List.of("1", "2", "3", "5", "7", "9");
        if (args.length == 2 && args[0].equalsIgnoreCase("start")) return List.of("force");
        if (args.length == 2 && args[0].equalsIgnoreCase("test"))
            return UhcTeam.all().stream().map(team -> team.key).toList();
        return List.of();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return tabComplete(args);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) openTeamMenu(player);
            else sendHelp(sender);
            return true;
        }
        String root = args[0].toLowerCase();
        switch (root) {
            case "team" -> {
                if (!(sender instanceof Player player)) { sender.sendMessage("Эта команда доступна игроку."); return true; }
                if (args.length == 1) openTeamMenu(player);
                else {
                    UhcTeam team = UhcTeam.find(args[1]);
                    if (team == null) player.sendMessage(ChatColor.RED + "Команда не найдена. Выберите red, blue, green или yellow.");
                    else selectTeam(player, team);
                }
                return true;
            }
            case "p" -> {
                if (args.length < 2 || args.length > 3) {
                    sender.sendMessage(ChatColor.YELLOW + "Использование: /mcpvp p <2–12> [раунды; по умолчанию 1]");
                    return true;
                }
                int count;
                int rounds = 1;
                try {
                    count = Integer.parseInt(args[1]);
                    if (args.length == 3) rounds = Integer.parseInt(args[2]);
                } catch (NumberFormatException exception) {
                    sender.sendMessage(ChatColor.RED + "Размер матча и количество раундов должны быть числами.");
                    return true;
                }
                if (count < 2 || count > MAX_PLAYERS) {
                    sender.sendMessage(ChatColor.RED + "Допустимо от 2 до 12 игроков.");
                    return true;
                }
                if (rounds < 1 || rounds > 99) {
                    sender.sendMessage(ChatColor.RED + "Количество раундов должно быть от 1 до 99.");
                    return true;
                }
                if (isMatchActive() || !queue.isEmpty()) {
                    sender.sendMessage(ChatColor.RED + "Режим меняется только при пустой очереди и завершённом матче.");
                    return true;
                }
                targetCount = count;
                configuredRounds = rounds;
                if (sender instanceof Player player) createLobbyTeamSigns(player);
                Bukkit.broadcastMessage(ChatColor.AQUA + "MCPvP UHC: набор на " + count + " игроков, раундов: "
                        + rounds + "; максимум " + teamCapacity() + " игрок(а) в команде. Выбор команд: /mcpvp team.");
                return true;
            }
            case "join" -> {
                if (!(sender instanceof Player player)) { sender.sendMessage("Эта команда доступна игроку."); return true; }
                openTeamMenu(player);
                return true;
            }
            case "leave" -> {
                if (!(sender instanceof Player player)) { sender.sendMessage("Эта команда доступна игроку."); return true; }
                if (participants.containsKey(player.getUniqueId())) {
                    player.sendMessage(ChatColor.YELLOW + "Во время матча место сохраняется на " + reconnectGraceMinutes() + " мин. для возвращения.");
                } else if (queue.remove(player.getUniqueId()) != null) {
                    player.sendMessage(ChatColor.GREEN + "Вы вышли из очереди MCPvP UHC.");
                    broadcastQueue();
                } else player.sendMessage(ChatColor.GRAY + "Вы не состоите в очереди.");
                return true;
            }
            case "stop" -> {
                if (!McpvpUhcPlugin.hasAdminPermission(sender)) { sender.sendMessage(ChatColor.RED + "Недостаточно прав."); return true; }
                if (startTask != null) startTask.cancel();
                startTask = null;
                starting = false;
                soloTestMode = false;
                queue.clear();
                restoreLobbyPlatform();
                if (matchWorld != null) endMatch(null, false);
                sender.sendMessage(ChatColor.GREEN + "MCPvP UHC остановлен; временный мир очищен.");
                return true;
            }
            case "start" -> {
                if (!McpvpUhcPlugin.hasAdminPermission(sender)) { sender.sendMessage(ChatColor.RED + "Недостаточно прав."); return true; }
                if (queue.size() < 2 || queue.values().stream().distinct().count() < 2) {
                    sender.sendMessage(ChatColor.RED + "Для старта нужны хотя бы два игрока в разных командах.");
                    return true;
                }
                if (matchWorld != null || starting) { sender.sendMessage(ChatColor.RED + "Матч уже запущен или готовится."); return true; }
                beginMatch(true);
                return true;
            }
            case "test" -> {
                if (!McpvpUhcPlugin.hasAdminPermission(sender)) {
                    sender.sendMessage(ChatColor.RED + "Тестовый соло-матч доступен оператору.");
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Запустите тест из игры: /mcpvp test [red|blue|green|yellow].");
                    return true;
                }
                if (args.length > 2) {
                    player.sendMessage(ChatColor.YELLOW + "Использование: /mcpvp test [red|blue|green|yellow]");
                    return true;
                }
                UhcTeam team = args.length == 2 ? UhcTeam.find(args[1]) : UhcTeam.RED;
                if (team == null) {
                    player.sendMessage(ChatColor.RED + "Команда не найдена. Выберите red, blue, green или yellow.");
                    return true;
                }
                if (matchWorld != null || starting || !queue.isEmpty()) {
                    player.sendMessage(ChatColor.RED + "Соло-тест запускается только при пустой очереди и вне матча.");
                    return true;
                }
                soloTestMode = true;
                queue.put(player.getUniqueId(), team);
                player.sendMessage(ChatColor.YELLOW + "Запускаю изолированный тестовый матч за команду "
                        + team.display + ". Для досрочного выхода используйте /mcpvp stop.");
                beginMatch(true);
                return true;
            }
            case "status" -> {
                sender.sendMessage(ChatColor.AQUA + "MCPvP UHC · " + (matchWorld == null
                        ? (starting ? "подготовка" : "лобби") : soloTestMode ? "соло-тест" : "матч")
                        + " · очередь " + queue.size() + "/" + targetCount
                        + " · раундов " + configuredRounds + " · режим команды до " + teamCapacity()
                        + " · команд максимум " + MAX_TEAMS);
                return true;
            }
            default -> { sendHelp(sender); return true; }
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(ChatColor.GOLD + "MCPvP UHC: /mcpvp team [red|blue|green|yellow], "
                + "/mcpvp p <2–12> [раунды], /mcpvp join, /mcpvp leave, "
                + "/mcpvp test [team], /mcpvp status");
    }

    private int teamCapacity() {
        String path = targetCount == 2 ? "game.team-capacity.solo-mode"
                : targetCount == 3 ? "game.team-capacity.duo-mode" : "game.team-capacity.trio-mode";
        int maximum = targetCount == 2 ? 1 : targetCount == 3 ? 2 : 3;
        return Math.max(1, Math.min(maximum, plugin.getConfig().getInt(path, maximum)));
    }

    private int reconnectGraceMinutes() {
        long seconds = Math.max(1L, plugin.getConfig().getLong("game.reconnect-grace-seconds", 300L));
        return (int) Math.max(1L, (seconds + 59L) / 60L);
    }

    private void openTeamMenu(Player player) {
        if (isMatchActive()) { player.sendMessage(ChatColor.RED + "Матч уже идёт."); return; }
        TeamMenuHolder holder = new TeamMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, 9, ChatColor.DARK_AQUA + "MCPvP UHC · команда");
        holder.inventory = inventory;
        int[] slots = {1, 3, 5, 7};
        for (int i = 0; i < UhcTeam.values().length; i++) {
            UhcTeam team = UhcTeam.values()[i];
            long count = countTeam(queue, team);
            if (team.equals(queue.get(player.getUniqueId()))) count--;
            ItemStack icon = new ItemStack(team.icon);
            ItemMeta meta = icon.getItemMeta();
            meta.setDisplayName(team.color + team.display + ChatColor.GRAY + " · " + Math.max(0, count) + "/" + teamCapacity());
            meta.setLore(List.of(ChatColor.YELLOW + "Нажмите, чтобы вступить в команду.",
                    ChatColor.GRAY + "Набор: " + queue.size() + "/" + targetCount));
            meta.getPersistentDataContainer().set(menuTeamKey, PersistentDataType.STRING, team.key);
            icon.setItemMeta(meta);
            inventory.setItem(slots[i], icon);
        }
        player.openInventory(inventory);
    }

    private static long countTeam(Map<UUID, UhcTeam> teams, UhcTeam target) {
        return teams.values().stream().filter(target::equals).count();
    }

    private void selectTeam(Player player, UhcTeam team) {
        if (isMatchActive()) { player.sendMessage(ChatColor.RED + "Матч уже идёт."); return; }
        UUID id = player.getUniqueId();
        UhcTeam oldTeam = queue.get(id);
        if (oldTeam == null && queue.size() >= targetCount) {
            player.sendMessage(ChatColor.RED + "Набор заполнен. Сначала выйдите из очереди или дождитесь следующего матча.");
            return;
        }
        long count = countTeam(queue, team) - (team.equals(oldTeam) ? 1 : 0);
        if (count >= teamCapacity()) {
            player.sendMessage(team.color + team.display + ChatColor.RED + " команда заполнена (максимум " + teamCapacity() + ").");
            return;
        }
        queue.put(id, team);
        player.closeInventory();
        player.sendMessage(team.color + "Вы выбрали команду " + team.display + ".");
        broadcastQueue();
        maybeStartMatch();
    }

    private void maybeStartMatch() {
        if (queue.size() != targetCount || queue.values().stream().distinct().count() < 2 || starting || matchWorld != null) return;
        starting = true;
        Bukkit.broadcastMessage(ChatColor.GREEN + "Очередь заполнена. MCPvP UHC начнётся через 5 секунд.");
        long delay = Math.max(0, plugin.getConfig().getLong("game.start-countdown-seconds", 5)) * 20L;
        startTask = Bukkit.getScheduler().runTaskLater(plugin, () -> beginMatch(false), delay);
    }

    private void beginMatch(boolean force) {
        if (matchWorld != null) return;
        if (startTask != null) startTask.cancel();
        startTask = null;
        starting = true;
        Map<UhcTeam, List<Player>> rosters = new LinkedHashMap<>();
        List<UUID> notReady = new ArrayList<>();
        for (Map.Entry<UUID, UhcTeam> entry : queue.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) { notReady.add(entry.getKey()); continue; }
            rosters.computeIfAbsent(entry.getValue(), ignored -> new ArrayList<>()).add(player);
        }
        notReady.forEach(queue::remove);
        int playerCount = rosters.values().stream().mapToInt(List::size).sum();
        boolean invalidTestRoster = soloTestMode && (playerCount != 1 || rosters.size() != 1);
        boolean invalidNormalRoster = !soloTestMode
                && ((!force && playerCount != targetCount) || playerCount < 2 || rosters.size() < 2);
        if (invalidTestRoster || invalidNormalRoster || rosters.size() > MAX_TEAMS) {
            starting = false;
            soloTestMode = false;
            broadcastQueue();
            return;
        }
        rosters.values().stream().flatMap(List::stream).forEach(Player::closeInventory);
        currentRound = 1;
        roundsToPlay = soloTestMode ? 1 : configuredRounds;
        seriesScores.clear();
        rosters.keySet().forEach(team -> seriesScores.put(team, 0));

        World created = null;
        try {
            created = createTemporaryWorld();
            matchWorld = created;
            configureMatchWorld(created);
            if (!hasArenaTemplate()) {
                World arenaWorld = created;
                plugin.getLogger().info("Подготавливаю пустую арену: асинхронно загружаю чанки перед строительством Colosseum.");
                ArenaMapBuilder.preloadChunks(arenaWorld).whenComplete((ignored, failure) -> {
                    if (!plugin.isEnabled()) return;
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (matchWorld != arenaWorld || !starting) return;
                        if (failure != null) {
                            failMatchStart(arenaWorld, unwrapCompletionFailure(failure));
                            return;
                        }
                        try {
                            ArenaMapBuilder.buildAsync(arenaWorld, plugin).whenComplete((built, buildFailure) -> {
                                if (!plugin.isEnabled() || matchWorld != arenaWorld || !starting) return;
                                if (buildFailure != null) {
                                    failMatchStart(arenaWorld, unwrapCompletionFailure(buildFailure));
                                    return;
                                }
                                try {
                                    plugin.getLogger().info("Построена расширенная Colosseum UHC Arena по умолчанию.");
                                    completeMatchStart(arenaWorld, rosters, playerCount);
                                } catch (Exception exception) {
                                    failMatchStart(arenaWorld, exception);
                                }
                            });
                        } catch (Exception exception) {
                            failMatchStart(arenaWorld, exception);
                        }
                    });
                });
                return;
            }
            completeMatchStart(created, rosters, playerCount);
        } catch (Exception exception) {
            failMatchStart(created, exception);
        }
    }

    private Throwable unwrapCompletionFailure(Throwable failure) {
        Throwable result = failure;
        while (result instanceof java.util.concurrent.CompletionException && result.getCause() != null)
            result = result.getCause();
        return result;
    }

    private void completeMatchStart(World created, Map<UhcTeam, List<Player>> rosters, int playerCount) {
        try {
            playerPlacedClear();
            participants.clear();
            for (Map.Entry<UhcTeam, List<Player>> entry : rosters.entrySet()) {
                UhcTeam team = entry.getKey();
                List<Player> members = entry.getValue();
                for (int i = 0; i < members.size(); i++) {
                    Player player = members.get(i);
                    PlayerSnapshot snapshot = PlayerSnapshot.capture(player);
                    Participant participant = new Participant(player.getUniqueId(), player.getName(), team, snapshot);
                    Location spawn = findTeamSpawn(created, team, i, members.size());
                    participant.lastSafe = spawn.clone();
                    participants.put(player.getUniqueId(), participant);
                    pendingRestore.put(player.getUniqueId(), snapshot);
                    originalScoreboards.put(player.getUniqueId(), player.getScoreboard());
                }
            }
            savePendingRestores();
            for (Participant participant : participants.values()) participant.pendingRoundStart = true;
            queue.clear();
            restoreLobbyPlatform();
            beginRoundKitSelection(true, playerCount, rosters.size());
        } catch (Exception exception) {
            failMatchStart(created, exception);
        }
    }

    private void beginRoundKitSelection(boolean initial, int playerCount, int teamCount) {
        if (matchWorld == null || ending) return;
        starting = true;
        selectingRoundKit = true;
        initialKitSelection = initial;
        initialSelectionPlayerCount = playerCount;
        initialSelectionTeamCount = teamCount;
        pendingKitSelections.clear();
        for (Participant participant : participants.values()) {
            participant.pendingRoundStart = true;
            Player player = Bukkit.getPlayer(participant.id);
            if (player == null || !player.isOnline()) continue;
            pendingKitSelections.add(participant.id);
            if (!player.isDead()) {
                preparePlayerForKitSelection(player, participant);
                openKitSelectionFor(player, participant);
            }
        }
        if (initial) Bukkit.broadcastMessage(ChatColor.GOLD + "Арена готова: выберите набор "
                + ChatColor.GRAY + "(меню открыто каждому участнику).");
        if (pendingKitSelections.isEmpty()) finishRoundKitSelection();
    }

    private void preparePlayerForKitSelection(Player player, Participant participant) {
        player.closeInventory();
        player.setGameMode(GameMode.SPECTATOR);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setItemOnCursor(null);
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        player.getInventory().setItemInOffHand(null);
        internalTeleport(player, participant.lastSafe);
    }

    private void openKitSelectionFor(Player player, Participant participant) {
        plugin.kitEditorManager().openBattleKitSelection(player, selected -> {
            if (!selectingRoundKit || participants.get(participant.id) != participant
                    || !pendingKitSelections.remove(participant.id)) return;
            participant.kitType = selected;
            player.sendMessage(ChatColor.GREEN + "Выбран набор " + selected.title
                    + "; он будет использоваться во всех раундах.");
            if (pendingKitSelections.isEmpty()) finishRoundKitSelection();
        });
    }

    private void finishRoundKitSelection() {
        if (!selectingRoundKit || !pendingKitSelections.isEmpty() || matchWorld == null || ending) return;
        boolean initial = initialKitSelection;
        selectingRoundKit = false;
        pendingKitSelections.clear();
        try {
            for (Participant participant : participants.values()) {
                if (!participant.pendingRoundStart) continue;
                Player player = Bukkit.getPlayer(participant.id);
                if (player == null || !player.isOnline() || player.isDead()) continue;
                if (initial) prepareMatchPlayer(player, participant);
                else prepareRoundPlayer(player, participant);
                participant.pendingRoundStart = false;
            }
            setupTeamScoreboards();
            starting = false;
            if (initial) {
                Bukkit.broadcastMessage(soloTestMode
                        ? ChatColor.YELLOW + "MCPvP: соло-тест запущен для " + participants.values().iterator().next().name + "."
                        : ChatColor.GOLD + "MCPvP начался! " + initialSelectionPlayerCount + " игроков · "
                            + initialSelectionTeamCount + " команд · раундов: " + roundsToPlay + ".");
                for (Player player : Bukkit.getOnlinePlayers()) {
                    Participant participant = participants.get(player.getUniqueId());
                    if (participant != null) player.sendMessage(participant.team.color + "Ваша команда: "
                            + participant.team.display + ChatColor.GRAY + ". Натуральная регенерация отключена.");
                }
            } else {
                Bukkit.broadcastMessage(ChatColor.GOLD + "Раунд " + currentRound + "/" + roundsToPlay + " начался.");
            }
            initialKitSelection = false;
            checkWinner();
        } catch (Exception exception) {
            failMatchStart(matchWorld, exception);
        }
    }

    private void failMatchStart(World created, Throwable failure) {
        plugin.getLogger().severe("Не удалось запустить матч: " + failure.getMessage());
        failure.printStackTrace();
        for (Participant participant : new ArrayList<>(participants.values())) {
            Player player = Bukkit.getPlayer(participant.id);
            if (player != null) {
                restorePlayer(player, participant.snapshot, true);
                pendingRestore.remove(participant.id);
            } else {
                pendingRestore.put(participant.id, participant.snapshot);
            }
        }
        participants.clear();
        pendingKitSelections.clear();
        selectingRoundKit = false;
        queue.clear();
        seriesScores.clear();
        soloTestMode = false;
        restoreLobbyPlatform();
        if (created != null) disposeWorld(created);
        matchWorld = null;
        starting = false;
        savePendingRestores();
        Bukkit.broadcastMessage(ChatColor.RED + "Старт MCPvP UHC отменён: " + failure.getMessage());
    }

    private void configureMatchWorld(World world) {
        world.setDifficulty(Difficulty.HARD);
        world.setGameRule(GameRule.NATURAL_REGENERATION, false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.SHOW_DEATH_MESSAGES, true);
        world.setTime(1000L);
        world.setStorm(false);
        world.setThundering(false);
        double borderSize = Math.max(96.0, plugin.getConfig().getDouble("arena.border-size", 128.0));
        WorldBorder border = world.getWorldBorder();
        border.setCenter(0.0, 0.0);
        border.setSize(borderSize);
        border.setWarningDistance(5);
        border.setDamageBuffer(2.0);
        border.setDamageAmount(0.2);
        world.setSpawnLocation(new Location(world, 0.5, world.getHighestBlockYAt(0, 0) + 1.0, 0.5));
        world.setKeepSpawnInMemory(false);
        world.setAutoSave(false);
    }

    private boolean hasArenaTemplate() {
        Path template = plugin.getDataFolder().toPath().resolve(
                plugin.getConfig().getString("arena.template-directory", "arena-template"));
        return Files.isDirectory(template) && Files.isRegularFile(template.resolve("level.dat"));
    }

    private World createTemporaryWorld() throws IOException {
        String name = McpvpUhcPlugin.MATCH_WORLD_PREFIX + UUID.randomUUID().toString().replace("-", "");
        Path worldContainer = Bukkit.getWorldContainer().toPath();
        Path target = worldContainer.resolve(name);
        Path template = plugin.getDataFolder().toPath().resolve(plugin.getConfig().getString("arena.template-directory", "arena-template"));
        if (Files.isDirectory(template) && Files.isRegularFile(template.resolve("level.dat"))) {
            copyTemplate(template, target);
            plugin.getLogger().info("Создаю отдельную копию карты-шаблона " + template + " → " + name);
            World world = new WorldCreator(name).environment(World.Environment.NORMAL).generateStructures(false).createWorld();
            if (world == null) throw new IllegalStateException("Paper не загрузил временную копию карты");
            return world;
        }
        long configuredSeed = plugin.getConfig().getLong("arena.seed", 0L);
        long seed = configuredSeed == 0L ? ThreadLocalRandom.current().nextLong() : configuredSeed;
        World world = new WorldCreator(name).environment(World.Environment.NORMAL).seed(seed)
                .generator(new EmptyArenaChunkGenerator()).generateStructures(false).createWorld();
        if (world == null) throw new IllegalStateException("Paper не создал пустой временный мир арены");
        plugin.getLogger().info("Создан изолированный пустой временный мир; в нём будет построена только Colosseum UHC Arena.");
        return world;
    }

    private void copyTemplate(Path source, Path target) throws IOException {
        try (Stream<Path> paths = Files.walk(source)) {
            for (Path from : paths.toList()) {
                Path relative = source.relativize(from);
                if (relative.toString().isEmpty()) continue;
                String filename = from.getFileName().toString();
                if (filename.equals("session.lock") || filename.equals("uid.dat") || filename.equals("level.dat_old")) continue;
                Path to = target.resolve(relative.toString());
                if (Files.isDirectory(from)) Files.createDirectories(to);
                else {
                    Files.createDirectories(to.getParent());
                    Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
        }
    }

    private Location findTeamSpawn(World world, UhcTeam team, int memberIndex, int teamSize) {
        double borderLimit = world.getWorldBorder().getSize() / 2.0 - 8.0;
        double radius = Math.min(36.0, Math.max(10.0, borderLimit * 0.68));
        double angle = Math.PI * 2.0 * team.id / 4.0;
        double tangentX = -Math.sin(angle);
        double tangentZ = Math.cos(angle);
        double offset = (memberIndex - (teamSize - 1) / 2.0) * 2.5;
        int defaultX = (int) Math.round(Math.cos(angle) * radius);
        int defaultZ = (int) Math.round(Math.sin(angle) * radius);
        int baseX = plugin.getConfig().getInt("arena.spawns." + team.key + ".x", defaultX)
                + (int) Math.round(tangentX * offset);
        int baseZ = plugin.getConfig().getInt("arena.spawns." + team.key + ".z", defaultZ)
                + (int) Math.round(tangentZ * offset);
        int coordinateLimit = (int) Math.max(2, world.getWorldBorder().getSize() / 2.0 - 3.0);
        baseX = Math.max(-coordinateLimit, Math.min(coordinateLimit, baseX));
        baseZ = Math.max(-coordinateLimit, Math.min(coordinateLimit, baseZ));
        int configuredSpawnY = plugin.getConfig().getInt("arena.spawn-y", 101);
        Location safe = configuredSpawnY >= world.getMinHeight() + 2 && configuredSpawnY < world.getMaxHeight() - 2
                ? findSafeColumnAtY(world, baseX, baseZ, configuredSpawnY) : null;
        if (safe == null) safe = findSafeColumn(world, baseX, baseZ);
        if (safe == null) {
            int y = Math.max(world.getMinHeight() + 2, Math.min(world.getMaxHeight() - 3, 90));
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                world.getBlockAt(baseX + dx, y - 1, baseZ + dz).setType(Material.STONE, false);
            safe = new Location(world, baseX + 0.5, y, baseZ + 0.5);
        }
        Location center = new Location(world, 0.5, safe.getY(), 0.5);
        Vector direction = center.toVector().subtract(safe.toVector());
        safe.setDirection(direction);
        return safe;
    }

    private Location findSafeColumn(World world, int x, int z) {
        for (int radius = 0; radius <= 10; radius++) {
            for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                if (radius > 0 && Math.abs(dx) != radius && Math.abs(dz) != radius) continue;
                int bx = x + dx, bz = z + dz;
                int y = world.getHighestBlockYAt(bx, bz) + 1;
                Location safe = safeLocationAt(world, bx, bz, y);
                if (safe != null) return safe;
            }
        }
        return null;
    }

    private Location findSafeColumnAtY(World world, int x, int z, int y) {
        for (int radius = 0; radius <= 4; radius++) {
            for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                if (radius > 0 && Math.abs(dx) != radius && Math.abs(dz) != radius) continue;
                Location safe = safeLocationAt(world, x + dx, z + dz, y);
                if (safe != null) return safe;
            }
        }
        return null;
    }

    private Location safeLocationAt(World world, int x, int z, int y) {
        if (y <= world.getMinHeight() + 1 || y >= world.getMaxHeight() - 2) return null;
        Block ground = world.getBlockAt(x, y - 1, z);
        Block feet = world.getBlockAt(x, y, z);
        Block head = world.getBlockAt(x, y + 1, z);
        Material groundType = ground.getType();
        if (!groundType.isSolid() || groundType == Material.MAGMA_BLOCK || groundType == Material.CACTUS
                || groundType == Material.CAMPFIRE || feet.isLiquid() || head.isLiquid()
                || !feet.isPassable() || !head.isPassable()) return null;
        return new Location(world, x + 0.5, y, z + 0.5);
    }

    private void prepareMatchPlayer(Player player, Participant participant) {
        player.closeInventory();
        player.setGameMode(GameMode.SURVIVAL);
        player.setRespawnLocation(null, true);
        player.setAllowFlight(false);
        player.setFlying(false);
        for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
        resetMatchVitals(player);
        player.setLevel(0);
        player.setExp(0.0f);
        player.setTotalExperience(0);
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        player.getInventory().setItemInOffHand(null);
        giveKit(player, participant.kitType);
        internalTeleport(player, participant.lastSafe);
        // Teleports and other plugins can update player state during the same tick;
        // enforce full health/hunger after the teleport and once more on the next tick.
        resetMatchVitals(player);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && participants.get(participant.id) == participant && matchWorld != null)
                resetMatchVitals(player);
        });
    }

    private void resetMatchVitals(Player player) {
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(20.0);
        double max = maxHealth == null ? 20.0 : maxHealth.getValue();
        player.setHealth(max);
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.setExhaustion(0.0f);
    }

    private void giveKit(Player player, KitType type) {
        plugin.kitEditorManager().applyKit(player, type);
    }

    private void setupTeamScoreboards() {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) return;
        for (Participant viewer : participants.values()) {
            Player player = Bukkit.getPlayer(viewer.id);
            if (player == null) continue;
            Scoreboard board = manager.getNewScoreboard();
            for (UhcTeam team : UhcTeam.values()) {
                Team scoreTeam = board.registerNewTeam("uhc_" + team.key);
                scoreTeam.setColor(team.color);
                scoreTeam.setPrefix(team.color + "[" + team.tag + "] ");
                scoreTeam.setNameTagVisibility(NameTagVisibility.ALWAYS);
                scoreTeam.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
                for (Participant target : participants.values()) if (target.team == team) scoreTeam.addEntry(target.name);
            }
            Objective sidebar = board.registerNewObjective("uhc_round", "dummy",
                    ChatColor.GOLD + viewer.kitType.title + " · раунд " + currentRound + "/" + roundsToPlay);
            sidebar.setDisplaySlot(DisplaySlot.SIDEBAR);
            for (UhcTeam team : UhcTeam.values()) {
                Integer score = seriesScores.get(team);
                if (score != null) sidebar.getScore(team.color + team.display).setScore(score);
            }
            player.setScoreboard(board);
        }
    }

    private void refreshScoresFor(Player player) {
        if (player == null || matchWorld == null) return;
        setupTeamScoreboards();
    }

    private void broadcastQueue() {
        refreshLobbyTeamSigns();
        if (queue.isEmpty()) {
            restoreLobbyPlatform();
            return;
        }
        StringBuilder counts = new StringBuilder();
        for (UhcTeam team : UhcTeam.values()) {
            if (counts.length() > 0) counts.append(ChatColor.DARK_GRAY).append(" | ");
            counts.append(team.color).append(team.display).append(" ").append(countTeam(queue, team)).append("/").append(teamCapacity());
        }
        String message = ChatColor.GOLD + "MCPvP UHC: " + queue.size() + "/" + targetCount + ChatColor.GRAY + " игроков — " + counts
                + ChatColor.GRAY + ". /mcpvp team — команда; /mcpvp leave — выйти.";
        for (UUID id : queue.keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.sendMessage(message);
        }
    }

    private void createLobbyTeamSigns(Player player) {
        restoreLobbyPlatform();
        Location origin = player.getLocation();
        lobbyWorld = origin.getWorld();
        int cx = origin.getBlockX(), cz = origin.getBlockZ(), y = origin.getBlockY();
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            for (int dy = -1; dy <= 2; dy++) {
                Block block = lobbyWorld.getBlockAt(cx + dx, y + dy, cz + dz);
                BlockKey key = BlockKey.of(block);
                lobbyOriginals.putIfAbsent(key, block.getState());
                if (dy == -1) block.setType(Material.SMOOTH_STONE, false);
                else block.setType(Material.AIR, false);
            }
        }
        int[][] offsets = {{-2, -2}, {-2, 2}, {2, -2}, {2, 2}};
        for (int index = 0; index < UhcTeam.values().length; index++) {
            UhcTeam team = UhcTeam.values()[index];
            Block block = lobbyWorld.getBlockAt(cx + offsets[index][0], y, cz + offsets[index][1]);
            block.setType(Material.OAK_SIGN, false);
            if (block.getState() instanceof Sign sign) {
                sign.getPersistentDataContainer().set(signTeamKey, PersistentDataType.STRING, team.key);
                sign.update(true, false);
                lobbySigns.put(BlockKey.of(block), team);
            }
        }
        refreshLobbyTeamSigns();
        player.sendMessage(ChatColor.GREEN + "Установлены временные таблички выбора команд 5×5; перед матчем блоки восстановятся.");
    }

    private void refreshLobbyTeamSigns() {
        if (lobbyWorld == null) return;
        for (Map.Entry<BlockKey, UhcTeam> entry : lobbySigns.entrySet()) {
            Block block = lobbyWorld.getBlockAt(entry.getKey().x, entry.getKey().y, entry.getKey().z);
            if (!(block.getState() instanceof Sign sign)) continue;
            UhcTeam team = entry.getValue();
            sign.setLine(0, team.color + team.display);
            sign.setLine(1, "Игроки: " + countTeam(queue, team) + "/" + teamCapacity());
            sign.setLine(2, "ПКМ — выбрать");
            sign.setLine(3, "");
            sign.update(true, false);
        }
    }

    private void restoreLobbyPlatform() {
        for (BlockState state : lobbyOriginals.values()) state.update(true, false);
        lobbyOriginals.clear();
        lobbySigns.clear();
        lobbyWorld = null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof TeamMenuHolder)) {
            if (event.getWhoClicked() instanceof Player player && isEliminated(player.getUniqueId())) event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack item = event.getCurrentItem();
        if (item == null || !item.hasItemMeta()) return;
        String key = item.getItemMeta().getPersistentDataContainer().get(menuTeamKey, PersistentDataType.STRING);
        UhcTeam team = key == null ? null : UhcTeam.find(key);
        if (team != null) selectTeam(player, team);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof TeamMenuHolder
                || event.getWhoClicked() instanceof Player player && isEliminated(player.getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (isEliminated(player.getUniqueId())) { event.setCancelled(true); return; }
        if (event.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            Block block = event.getClickedBlock();
            if (block.getState() instanceof Sign sign) {
                String key = sign.getPersistentDataContainer().get(signTeamKey, PersistentDataType.STRING);
                UhcTeam team = key == null ? null : UhcTeam.find(key);
                if (team != null) { event.setCancelled(true); selectTeam(player, team); return; }
            }
            if (matchWorld != null && block.getWorld().equals(matchWorld)
                    && block.getBlockData() instanceof Bed) {
                event.setCancelled(true);
                player.sendMessage(ChatColor.RED + "В MCPvP UHC кровати отключены.");
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (isEliminated(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (matchWorld == null || !event.getBlock().getWorld().equals(matchWorld)) return;
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        BlockKey key = BlockKey.of(event.getBlock());
        if (participant == null || participant.eliminated || !playerPlaced.contains(key)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "Исходные блоки карты защищены; ломать можно только блоки, поставленные игроками.");
            return;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAcceptedBlockBreak(BlockBreakEvent event) {
        if (matchWorld != null && event.getBlock().getWorld().equals(matchWorld))
            playerPlaced.remove(BlockKey.of(event.getBlock()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (matchWorld == null || !event.getBlock().getWorld().equals(matchWorld)) return;
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (participant == null || participant.eliminated || event.getBlockPlaced().getBlockData() instanceof Bed) {
            event.setCancelled(true);
            if (event.getBlockPlaced().getBlockData() instanceof Bed)
                event.getPlayer().sendMessage(ChatColor.RED + "Кровати в MCPvP UHC ставить нельзя.");
            return;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAcceptedBlockPlace(BlockPlaceEvent event) {
        if (matchWorld == null || !event.getBlockPlaced().getWorld().equals(matchWorld)) return;
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (participant != null && !participant.eliminated) playerPlaced.add(BlockKey.of(event.getBlockPlaced()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (matchWorld == null || !event.getBlock().getWorld().equals(matchWorld)) return;
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (participant == null || participant.eliminated) { event.setCancelled(true); return; }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAcceptedBucketEmpty(PlayerBucketEmptyEvent event) {
        if (matchWorld == null || !event.getBlock().getWorld().equals(matchWorld)) return;
        // PlayerBucketEmptyEvent#getBlock is already the target block being filled;
        // offsetting it by the face marks a neighboring air block instead of the liquid source.
        playerPlaced.add(BlockKey.of(event.getBlock()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (matchWorld != null && event.getBlock().getWorld().equals(matchWorld)) {
            List<BlockKey> affected = event.blockList().stream().filter(block -> playerPlaced.contains(BlockKey.of(block)))
                    .map(BlockKey::of).toList();
            event.blockList().removeIf(block -> !playerPlaced.contains(BlockKey.of(block)));
            clearDestroyedPlacedBlocks(affected);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (matchWorld != null && event.getLocation().getWorld().equals(matchWorld)) {
            List<BlockKey> affected = event.blockList().stream().filter(block -> playerPlaced.contains(BlockKey.of(block)))
                    .map(BlockKey::of).toList();
            event.blockList().removeIf(block -> !playerPlaced.contains(BlockKey.of(block)));
            clearDestroyedPlacedBlocks(affected);
        }
    }

    private void clearDestroyedPlacedBlocks(List<BlockKey> candidates) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (matchWorld == null) return;
            for (BlockKey key : candidates)
                if (matchWorld.getBlockAt(key.x, key.y, key.z).getType().isAir()) playerPlaced.remove(key);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        if (matchWorld != null && event.getBlock().getWorld().equals(matchWorld)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPhysics(BlockPhysicsEvent event) {
        if (matchWorld == null || !event.getBlock().getWorld().equals(matchWorld)) return;
        Block block = event.getBlock();
        if (!block.getType().isAir() && !playerPlaced.contains(BlockKey.of(block))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockFlow(BlockFromToEvent event) {
        if (matchWorld == null || !event.getBlock().getWorld().equals(matchWorld)) return;
        if (!playerPlaced.contains(BlockKey.of(event.getBlock()))) {
            event.setCancelled(true);
            return;
        }
        Block target = event.getToBlock();
        // Mark the destination before the flow tick changes it to liquid. The physics
        // protection handler runs on that change and must recognize player-created flow.
        if (target.getType().isAir()) playerPlaced.add(BlockKey.of(target));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockFade(BlockFadeEvent event) {
        if (matchWorld != null && event.getBlock().getWorld().equals(matchWorld)
                && !playerPlaced.contains(BlockKey.of(event.getBlock()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockForm(BlockFormEvent event) {
        if (matchWorld != null && event.getBlock().getWorld().equals(matchWorld)
                && !playerPlaced.contains(BlockKey.of(event.getBlock()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLeavesDecay(LeavesDecayEvent event) {
        if (matchWorld != null && event.getBlock().getWorld().equals(matchWorld)
                && !playerPlaced.contains(BlockKey.of(event.getBlock()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockSpread(BlockSpreadEvent event) {
        if (matchWorld != null && event.getBlock().getWorld().equals(matchWorld)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockGrow(BlockGrowEvent event) {
        if (matchWorld != null && event.getBlock().getWorld().equals(matchWorld)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (matchWorld != null && event.getBlock().getWorld().equals(matchWorld)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (matchWorld != null && event.getBlock().getWorld().equals(matchWorld)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (matchWorld != null && event.getBlock().getWorld().equals(matchWorld)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFriendlyFire(EntityDamageByEntityEvent event) {
        Player victim = event.getEntity() instanceof Player p ? p : null;
        if (victim == null) return;
        Participant defending = participants.get(victim.getUniqueId());
        Player attacker = sourcePlayer(event.getDamager());
        Participant attacking = attacker == null ? null : participants.get(attacker.getUniqueId());
        if (defending == null && attacking == null) return;
        if (defending == null || attacking == null || defending.eliminated || attacking.eliminated
                || defending.team == attacking.team) event.setCancelled(true);
    }

    private Player sourcePlayer(Entity entity) {
        if (entity instanceof Player player) return player;
        if (entity instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (seriesFinished || (event.getEntity() instanceof Player player
                && (isEliminated(player.getUniqueId()) || starting && participants.containsKey(player.getUniqueId()))))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Participant participant = participants.get(event.getEntity().getUniqueId());
        if (participant == null || participant.eliminated || matchWorld == null || seriesFinished || starting) return;
        Player killer = event.getEntity().getKiller();
        Participant killerParticipant = killer == null ? null : participants.get(killer.getUniqueId());
        if (killerParticipant != null && !killerParticipant.eliminated && killerParticipant.team != participant.team) {
            ItemStack playerHead = new ItemStack(Material.PLAYER_HEAD);
            if (playerHead.getItemMeta() instanceof SkullMeta skullMeta) {
                skullMeta.setOwningPlayer(event.getEntity());
                skullMeta.setDisplayName(ChatColor.GOLD + event.getEntity().getName() + "'s head");
                playerHead.setItemMeta(skullMeta);
                event.getDrops().add(playerHead);
            }
        }
        participant.eliminated = true;
        participant.lastSafe = spectatorSpawn(matchWorld);
        event.getEntity().setRespawnLocation(spectatorSpawn(matchWorld), true);
        Bukkit.broadcastMessage(participant.team.color + participant.name + ChatColor.GRAY + " выбыл из MCPvP UHC.");
        Bukkit.getScheduler().runTask(plugin, this::checkWinner);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (participant == null || matchWorld == null) return;
        Location destination = participant.eliminated ? spectatorSpawn(matchWorld) : participant.lastSafe;
        if (destination == null) destination = spectatorSpawn(matchWorld);
        event.setRespawnLocation(destination);
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = event.getPlayer();
            if (!player.isOnline() || participants.get(participant.id) != participant || matchWorld == null) return;
            if (participant.eliminated) {
                player.getInventory().clear();
                player.getInventory().setArmorContents(new ItemStack[4]);
                player.getInventory().setItemInOffHand(null);
                player.setGameMode(GameMode.SPECTATOR);
                internalTeleport(player, spectatorSpawn(matchWorld));
            } else if (selectingRoundKit && pendingKitSelections.contains(participant.id)) {
                preparePlayerForKitSelection(player, participant);
                openKitSelectionFor(player, participant);
            } else if (participant.pendingRoundStart) {
                prepareRoundPlayer(player, participant);
                participant.pendingRoundStart = false;
                setupTeamScoreboards();
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        queue.remove(playerId);
        Participant participant = participants.get(playerId);
        if (participant != null && selectingRoundKit && pendingKitSelections.remove(playerId)
                && pendingKitSelections.isEmpty()) finishRoundKitSelection();
        if (participant == null || participant.eliminated || participant.reconnectTask != null) { broadcastQueue(); return; }
        participant.disconnected = true;
        participant.reconnectTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Participant current = participants.get(participant.id);
            if (current != participant || !participant.disconnected || matchWorld == null) return;
            participant.eliminated = true;
            participant.reconnectTask = null;
            Bukkit.broadcastMessage(participant.team.color + participant.name + ChatColor.GRAY + " не вернулся за "
                    + reconnectGraceMinutes() + " мин. и выбыл.");
            checkWinner();
        }, Math.max(1L, plugin.getConfig().getLong("game.reconnect-grace-seconds", 300L)) * 20L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Participant participant = participants.get(player.getUniqueId());
        if (participant != null && matchWorld != null) {
            participant.disconnected = false;
            if (participant.reconnectTask != null) participant.reconnectTask.cancel();
            participant.reconnectTask = null;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline() || participants.get(participant.id) != participant || matchWorld == null) return;
                if (participant.eliminated) {
                    player.setGameMode(GameMode.SPECTATOR);
                    internalTeleport(player, spectatorSpawn(matchWorld));
                    player.sendMessage(ChatColor.GRAY + "Вы вернулись зрителем: команда уже засчитала выбывание.");
                } else if (selectingRoundKit && participant.pendingRoundStart) {
                    pendingKitSelections.add(participant.id);
                    preparePlayerForKitSelection(player, participant);
                    openKitSelectionFor(player, participant);
                } else if (participant.pendingRoundStart) {
                    prepareRoundPlayer(player, participant);
                    participant.pendingRoundStart = false;
                    player.sendMessage(ChatColor.GREEN + "Вы вернулись к началу нового раунда.");
                } else {
                    player.setGameMode(GameMode.SURVIVAL);
                    Location target = isInsideBorder(participant.lastSafe) ? participant.lastSafe : findTeamSpawn(matchWorld, participant.team, 0, 1);
                    internalTeleport(player, target);
                    player.sendMessage(ChatColor.GREEN + "Вы вернулись в матч в пределах " + reconnectGraceMinutes() + " мин.");
                }
                refreshScoresFor(player);
                checkWinner();
            });
            return;
        }
        PlayerSnapshot snapshot = pendingRestore.get(player.getUniqueId());
        if (snapshot != null) Bukkit.getScheduler().runTask(plugin, () -> restorePending(player));
    }

    private void restorePending(Player player) {
        PlayerSnapshot snapshot = pendingRestore.remove(player.getUniqueId());
        if (snapshot == null) return;
        restorePlayer(player, snapshot, false);
        originalScoreboards.remove(player.getUniqueId());
        savePendingRestores();
        player.sendMessage(ChatColor.GREEN + "Ваше состояние до MCPvP UHC восстановлено.");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onMove(PlayerMoveEvent event) {
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (participant == null || matchWorld == null || !event.getPlayer().getWorld().equals(matchWorld) || ending || seriesFinished) return;
        if (selectingRoundKit) {
            event.setTo(event.getFrom());
            return;
        }
        Location to = event.getTo();
        if (to == null) return;
        if (!isInsideBorder(to)) {
            event.setTo(clampToBorder(to));
            return;
        }
        if (!participant.eliminated && event.getPlayer().getGameMode() != GameMode.SPECTATOR)
            participant.lastSafe = to.clone();
        else if (participant.eliminated) participant.lastSafe = to.clone();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Participant participant = participants.get(event.getPlayer().getUniqueId());
        if (participant == null || matchWorld == null || ending || seriesFinished
                || internalTeleports.contains(event.getPlayer().getUniqueId())) return;
        if (selectingRoundKit) {
            event.setCancelled(true);
            return;
        }
        Location destination = event.getTo();
        if (destination == null) return;
        if (destination.getWorld() == null || !destination.getWorld().equals(matchWorld)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "Нельзя покинуть временную арену до окончания матча.");
            return;
        }
        if (!isInsideBorder(destination)) event.setTo(clampToBorder(destination));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (isEliminated(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && isEliminated(player.getUniqueId())) event.setCancelled(true);
    }

    private boolean isEliminated(UUID id) {
        Participant participant = participants.get(id);
        return participant != null && participant.eliminated;
    }

    private Location spectatorSpawn(World world) {
        return new Location(world, 0.5, Math.max(world.getMinHeight() + 5, world.getHighestBlockYAt(0, 0) + 3), 0.5);
    }

    private boolean isInsideBorder(Location location) {
        if (location == null || matchWorld == null || location.getWorld() == null || !location.getWorld().equals(matchWorld)) return false;
        double half = matchWorld.getWorldBorder().getSize() / 2.0 - 1.5;
        return Math.abs(location.getX()) <= half && Math.abs(location.getZ()) <= half
                && location.getY() >= matchWorld.getMinHeight() + 1 && location.getY() <= matchWorld.getMaxHeight() - 2;
    }

    private Location clampToBorder(Location target) {
        double half = matchWorld.getWorldBorder().getSize() / 2.0 - 2.0;
        target.setX(Math.max(-half, Math.min(half, target.getX())));
        target.setZ(Math.max(-half, Math.min(half, target.getZ())));
        target.setY(Math.max(matchWorld.getMinHeight() + 2, Math.min(matchWorld.getMaxHeight() - 3, target.getY())));
        target.setWorld(matchWorld);
        return target;
    }

    private void internalTeleport(Player player, Location target) {
        if (player == null || target == null) return;
        internalTeleports.add(player.getUniqueId());
        player.teleport(target);
        internalTeleports.remove(player.getUniqueId());
    }

    private void checkWinner() {
        if (matchWorld == null || ending || starting || seriesFinished) return;
        Set<UhcTeam> alive = new HashSet<>();
        for (Participant participant : participants.values()) if (!participant.eliminated) alive.add(participant.team);
        // A one-player test stays open while its tester is alive (including reconnects),
        // but it is never scored as a competitive round series.
        if (soloTestMode) {
            if (alive.size() == 1) return;
            endMatch(null, true);
            return;
        }
        if (alive.size() > 1) return;

        UhcTeam roundWinner = alive.isEmpty() ? null : alive.iterator().next();
        if (roundWinner != null && seriesScores.containsKey(roundWinner))
            seriesScores.merge(roundWinner, 1, Integer::sum);

        if (currentRound < roundsToPlay) {
            String result = roundWinner == null
                    ? ChatColor.YELLOW + "Раунд " + currentRound + " завершился без очка. "
                    : roundWinner.color + "Раунд " + currentRound + ": " + roundWinner.display + " получает очко. ";
            currentRound++;
            Bukkit.broadcastMessage(result + ChatColor.GOLD + "Счёт: " + scoreSummary()
                    + ChatColor.GRAY + " · следующий раунд " + currentRound + "/" + roundsToPlay + ".");
            startNextRound();
            return;
        }

        announceSeriesWinner();
        seriesFinished = true;
        starting = true;
        setupTeamScoreboards();
        // Keep the final color-coded score visible briefly before restoring players.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (matchWorld == null || !seriesFinished) return;
            starting = false;
            endMatch(null, false);
        }, 60L);
    }

    private String scoreSummary() {
        StringBuilder summary = new StringBuilder();
        for (UhcTeam team : UhcTeam.values()) {
            Integer score = seriesScores.get(team);
            if (score == null) continue;
            if (summary.length() > 0) summary.append(ChatColor.DARK_GRAY).append(" | ");
            summary.append(team.color).append(team.display).append(ChatColor.WHITE).append(" ").append(score);
        }
        return summary.toString();
    }

    private void announceSeriesWinner() {
        int highest = seriesScores.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        List<UhcTeam> leaders = seriesScores.entrySet().stream()
                .filter(entry -> entry.getValue() == highest).map(Map.Entry::getKey).toList();
        if (leaders.size() == 1) {
            UhcTeam winner = leaders.get(0);
            Bukkit.broadcastMessage(ChatColor.GOLD + "Серия из " + roundsToPlay + " раунд(ов) окончена: "
                    + winner.color + winner.display + ChatColor.GOLD + " победила с " + highest + " очк. "
                    + ChatColor.GRAY + "(" + scoreSummary() + ChatColor.GRAY + ").");
        } else {
            Bukkit.broadcastMessage(ChatColor.YELLOW + "Серия окончена вничью по очкам: "
                    + scoreSummary() + ChatColor.YELLOW + ".");
        }
    }

    private void startNextRound() {
        if (matchWorld == null || ending) return;
        Map<UhcTeam, List<Participant>> teams = new EnumMap<>(UhcTeam.class);
        for (Participant participant : participants.values())
            teams.computeIfAbsent(participant.team, ignored -> new ArrayList<>()).add(participant);
        for (Map.Entry<UhcTeam, List<Participant>> entry : teams.entrySet()) {
            List<Participant> members = entry.getValue();
            for (int i = 0; i < members.size(); i++) {
                Participant participant = members.get(i);
                participant.eliminated = false;
                participant.lastSafe = findTeamSpawn(matchWorld, participant.team, i, members.size());
                participant.pendingRoundStart = true;
            }
        }
        starting = true;
        for (Participant participant : participants.values()) {
            if (!participant.pendingRoundStart) continue;
            Player player = Bukkit.getPlayer(participant.id);
            if (player == null || !player.isOnline() || player.isDead()) continue;
            prepareRoundPlayer(player, participant);
            participant.pendingRoundStart = false;
        }
        setupTeamScoreboards();
        starting = false;
        Bukkit.broadcastMessage(ChatColor.GOLD + "Раунд " + currentRound + "/" + roundsToPlay + " начался.");
    }

    private void prepareRoundPlayer(Player player, Participant participant) {
        player.closeInventory();
        player.setGameMode(GameMode.SURVIVAL);
        player.setRespawnLocation(null, true);
        player.setAllowFlight(false);
        player.setFlying(false);
        for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        player.getInventory().setItemInOffHand(null);
        giveKit(player, participant.kitType);
        internalTeleport(player, participant.lastSafe);
        resetMatchVitals(player);
    }

    private void endMatch(String winner, boolean announce) {
        if (matchWorld == null || ending) return;
        ending = true;
        World finishedWorld = matchWorld;
        if (announce) Bukkit.broadcastMessage(winner == null
                ? ChatColor.YELLOW + "MCPvP UHC завершился без победившей команды."
                : ChatColor.GOLD + "Победила команда " + winner + " в MCPvP UHC!");
        for (Participant participant : new ArrayList<>(participants.values())) {
            if (participant.reconnectTask != null) participant.reconnectTask.cancel();
            Player player = Bukkit.getPlayer(participant.id);
            if (player != null) {
                restorePlayer(player, participant.snapshot, false);
                pendingRestore.remove(participant.id);
            } else pendingRestore.put(participant.id, participant.snapshot);
        }
        participants.clear();
        pendingKitSelections.clear();
        selectingRoundKit = false;
        queue.clear();
        playerPlaced.clear();
        soloTestMode = false;
        seriesFinished = false;
        seriesScores.clear();
        currentRound = 1;
        roundsToPlay = configuredRounds;
        restoreLobbyPlatform();
        matchWorld = null;
        evacuateWorld(finishedWorld);
        savePendingRestores();
        disposeWorld(finishedWorld);
        ending = false;
    }

    private void restorePlayer(Player player, PlayerSnapshot snapshot, boolean abort) {
        snapshot.restore(player, this);
        Scoreboard previous = originalScoreboards.remove(player.getUniqueId());
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (previous != null) player.setScoreboard(previous);
        else if (manager != null) player.setScoreboard(manager.getMainScoreboard());
        if (abort) player.sendMessage(ChatColor.RED + "Подготовка матча отменена; состояние возвращено.");
        else player.sendMessage(ChatColor.GREEN + "Матч завершён; исходные вещи и позиция возвращены.");
    }

    private void playerPlacedClear() { playerPlaced.clear(); }

    void cleanupStaleWorlds() {
        Path root = Bukkit.getWorldContainer().toPath();
        if (!Files.isDirectory(root)) return;
        try (Stream<Path> paths = Files.list(root)) {
            for (Path path : paths.filter(Files::isDirectory)
                    .filter(p -> p.getFileName().toString().startsWith(McpvpUhcPlugin.MATCH_WORLD_PREFIX)).toList()) {
                World loaded = Bukkit.getWorld(path.getFileName().toString());
                if (loaded != null) evacuateWorld(loaded);
                if (loaded != null && !Bukkit.unloadWorld(loaded, false)) {
                    plugin.getLogger().warning("Не удалось выгрузить старый временный мир " + loaded.getName());
                    continue;
                }
                deleteWorldFolder(path);
            }
        } catch (IOException exception) {
            plugin.getLogger().warning("Не удалось очистить старые временные миры: " + exception.getMessage());
        }
    }

    private void evacuateWorld(World world) {
        if (world == null) return;
        World fallback = Bukkit.getWorlds().stream().filter(candidate -> !candidate.equals(world)).findFirst().orElse(null);
        if (fallback == null) return;
        Location exit = fallback.getSpawnLocation();
        for (Player visitor : new ArrayList<>(world.getPlayers())) visitor.teleport(exit);
    }

    private void disposeWorld(World world) {
        if (world == null) return;
        evacuateWorld(world);
        if (!Bukkit.unloadWorld(world, false)) {
            plugin.getLogger().warning("Мир " + world.getName() + " не выгружен; очистка повторится при следующем запуске.");
            return;
        }
        deleteWorldFolder(world.getWorldFolder().toPath());
    }

    private void deleteWorldFolder(Path folder) {
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        } catch (IOException exception) {
            plugin.getLogger().severe("Не удалось удалить временный мир " + folder.getFileName() + ": " + exception.getMessage());
        }
    }

    void shutdown() {
        if (startTask != null) startTask.cancel();
        starting = false;
        queue.clear();
        restoreLobbyPlatform();
        if (matchWorld != null) endMatch(null, false);
        savePendingRestores();
    }

    private void loadPendingRestores() {
        if (!Files.exists(restoreFile)) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(restoreFile.toFile());
        ConfigurationSection section = yaml.getConfigurationSection("players");
        if (section == null) return;
        for (String rawId : section.getKeys(false)) {
            try {
                UUID id = UUID.fromString(rawId);
                ConfigurationSection playerSection = section.getConfigurationSection(rawId);
                if (playerSection != null) pendingRestore.put(id, PlayerSnapshot.load(playerSection));
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Пропущена повреждённая запись восстановления игрока " + rawId);
            }
        }
    }

    private void savePendingRestores() {
        YamlConfiguration yaml = new YamlConfiguration();
        ConfigurationSection root = yaml.createSection("players");
        for (Map.Entry<UUID, PlayerSnapshot> entry : pendingRestore.entrySet())
            entry.getValue().save(root.createSection(entry.getKey().toString()));
        try {
            Files.createDirectories(restoreFile.getParent());
            yaml.save(restoreFile.toFile());
        } catch (IOException exception) {
            plugin.getLogger().severe("Не удалось сохранить состояния игроков для восстановления: " + exception.getMessage());
        }
    }

    private static Location readLocation(ConfigurationSection section, String path) {
        ConfigurationSection loc = section.getConfigurationSection(path);
        if (loc == null) return null;
        World world = Bukkit.getWorld(loc.getString("world", ""));
        if (world == null) return null;
        return new Location(world, loc.getDouble("x"), loc.getDouble("y"), loc.getDouble("z"),
                (float) loc.getDouble("yaw"), (float) loc.getDouble("pitch"));
    }

    private static void writeLocation(ConfigurationSection section, String path, Location location) {
        if (location == null || location.getWorld() == null) { section.set(path, null); return; }
        section.set(path + ".world", location.getWorld().getName());
        section.set(path + ".x", location.getX());
        section.set(path + ".y", location.getY());
        section.set(path + ".z", location.getZ());
        section.set(path + ".yaw", location.getYaw());
        section.set(path + ".pitch", location.getPitch());
    }

    private static BlockKey blockKey(Block block) { return BlockKey.of(block); }

    private record BlockKey(int x, int y, int z) {
        static BlockKey of(Block block) { return new BlockKey(block.getX(), block.getY(), block.getZ()); }
    }

    private static final class TeamMenuHolder implements InventoryHolder {
        private Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    /** Empty terrain generator used for fresh matches so only the packaged arena exists. */
    private static final class EmptyArenaChunkGenerator extends ChunkGenerator {
        @Override
        public Location getFixedSpawnLocation(World world, Random random) {
            // Avoid Paper's default spawn-finder scanning an endless void during createWorld().
            // ArenaMapBuilder installs the real arena floor at y=100 before players can join it.
            return new Location(world, 0.5, 101.0, 0.5);
        }

        @Override
        public ChunkData generateChunkData(World world, Random random, int chunkX, int chunkZ, BiomeGrid biome) {
            return createChunkData(world);
        }

        @Override public boolean shouldGenerateNoise() { return false; }
        @Override public boolean shouldGenerateSurface() { return false; }
        @Override public boolean shouldGenerateBedrock() { return false; }
        @Override public boolean shouldGenerateCaves() { return false; }
        @Override public boolean shouldGenerateDecorations() { return false; }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
    }

    private static final class Participant {
        private final UUID id;
        private final String name;
        private final UhcTeam team;
        private final PlayerSnapshot snapshot;
        private KitType kitType = KitType.UHC;
        private Location lastSafe;
        private boolean eliminated;
        private boolean disconnected;
        private boolean pendingRoundStart;
        private BukkitTask reconnectTask;
        private Participant(UUID id, String name, UhcTeam team, PlayerSnapshot snapshot) {
            this.id = id; this.name = name; this.team = team; this.snapshot = snapshot;
        }
    }

    private static final class PlayerSnapshot {
        private Location location;
        private Location respawn;
        private GameMode gameMode;
        private ItemStack[] storage;
        private ItemStack[] armor;
        private ItemStack offhand;
        private int food;
        private float saturation;
        private float exhaustion;
        private double health;
        private double maxHealth;
        private int level;
        private float exp;
        private int totalExp;
        private boolean allowFlight;
        private boolean flying;
        private final List<PotionEffect> effects = new ArrayList<>();

        static PlayerSnapshot capture(Player player) {
            PlayerSnapshot snapshot = new PlayerSnapshot();
            snapshot.location = player.getLocation().clone();
            Location bed = player.getRespawnLocation();
            snapshot.respawn = bed == null ? null : bed.clone();
            snapshot.gameMode = player.getGameMode();
            snapshot.storage = cloneItems(player.getInventory().getStorageContents());
            snapshot.armor = cloneItems(player.getInventory().getArmorContents());
            ItemStack off = player.getInventory().getItemInOffHand();
            snapshot.offhand = off == null ? null : off.clone();
            snapshot.food = player.getFoodLevel();
            snapshot.saturation = player.getSaturation();
            snapshot.exhaustion = player.getExhaustion();
            snapshot.health = player.getHealth();
            AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
            snapshot.maxHealth = attr == null ? 20.0 : attr.getBaseValue();
            snapshot.level = player.getLevel();
            snapshot.exp = player.getExp();
            snapshot.totalExp = player.getTotalExperience();
            snapshot.allowFlight = player.getAllowFlight();
            snapshot.flying = player.isFlying();
            snapshot.effects.addAll(player.getActivePotionEffects());
            return snapshot;
        }

        void save(ConfigurationSection section) {
            writeLocation(section, "location", location);
            writeLocation(section, "respawn", respawn);
            section.set("game-mode", gameMode.name());
            section.set("inventory", Arrays.asList(cloneItems(storage)));
            section.set("armor", Arrays.asList(cloneItems(armor)));
            section.set("offhand", offhand == null ? null : offhand.clone());
            section.set("food", food); section.set("saturation", saturation); section.set("exhaustion", exhaustion);
            section.set("health", health); section.set("max-health", maxHealth);
            section.set("level", level); section.set("exp", exp); section.set("total-exp", totalExp);
            section.set("allow-flight", allowFlight); section.set("flying", flying);
            List<Map<String, Object>> savedEffects = new ArrayList<>();
            for (PotionEffect effect : effects) {
                Map<String, Object> map = new LinkedHashMap<>();
                map.put("type", effect.getType().getKey().toString());
                map.put("duration", effect.getDuration()); map.put("amplifier", effect.getAmplifier());
                map.put("ambient", effect.isAmbient()); map.put("particles", effect.hasParticles()); map.put("icon", effect.hasIcon());
                savedEffects.add(map);
            }
            section.set("effects", savedEffects);
        }

        static PlayerSnapshot load(ConfigurationSection section) {
            PlayerSnapshot snapshot = new PlayerSnapshot();
            snapshot.location = readLocation(section, "location");
            snapshot.respawn = readLocation(section, "respawn");
            try { snapshot.gameMode = GameMode.valueOf(section.getString("game-mode", "SURVIVAL")); }
            catch (IllegalArgumentException exception) { snapshot.gameMode = GameMode.SURVIVAL; }
            snapshot.storage = readItems(section.getList("inventory"), 36);
            snapshot.armor = readItems(section.getList("armor"), 4);
            Object offhand = section.get("offhand");
            snapshot.offhand = offhand instanceof ItemStack item ? item.clone() : null;
            snapshot.food = section.getInt("food", 20); snapshot.saturation = (float) section.getDouble("saturation", 5.0);
            snapshot.exhaustion = (float) section.getDouble("exhaustion", 0.0);
            snapshot.health = section.getDouble("health", 20.0); snapshot.maxHealth = section.getDouble("max-health", 20.0);
            snapshot.level = section.getInt("level"); snapshot.exp = (float) section.getDouble("exp");
            snapshot.totalExp = section.getInt("total-exp"); snapshot.allowFlight = section.getBoolean("allow-flight");
            snapshot.flying = section.getBoolean("flying");
            for (Map<?, ?> raw : section.getMapList("effects")) {
                String name = String.valueOf(raw.get("type"));
                var key = org.bukkit.NamespacedKey.fromString(name);
                PotionEffectType type = key == null ? null : Registry.MOB_EFFECT.get(key);
                if (type == null) continue;
                int duration = number(raw.get("duration"), 0), amplifier = number(raw.get("amplifier"), 0);
                snapshot.effects.add(new PotionEffect(type, duration, amplifier,
                        Boolean.TRUE.equals(raw.get("ambient")), !Boolean.FALSE.equals(raw.get("particles")),
                        !Boolean.FALSE.equals(raw.get("icon"))));
            }
            return snapshot;
        }

        void restore(Player player, UhcMatchManager manager) {
            player.closeInventory();
            player.setGameMode(gameMode == null ? GameMode.SURVIVAL : gameMode);
            player.setFlying(false);
            player.setAllowFlight(allowFlight);
            player.getInventory().setStorageContents(cloneItems(storage));
            player.getInventory().setArmorContents(cloneItems(armor));
            player.getInventory().setItemInOffHand(offhand == null ? null : offhand.clone());
            player.setFoodLevel(Math.max(0, Math.min(20, food)));
            player.setSaturation(Math.max(0.0f, saturation));
            player.setExhaustion(Math.max(0.0f, exhaustion));
            player.setLevel(level); player.setExp(Math.max(0.0f, Math.min(1.0f, exp))); player.setTotalExperience(Math.max(0, totalExp));
            AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
            double max = Math.max(1.0, maxHealth);
            if (attr != null) attr.setBaseValue(max);
            player.setHealth(Math.max(1.0, Math.min(health, max)));
            for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
            for (PotionEffect effect : effects) player.addPotionEffect(effect);
            if (allowFlight && flying) player.setFlying(true);
            if (respawn != null) player.setRespawnLocation(respawn, true);
            else player.setRespawnLocation(null, true);
            Location target = location;
            if (target == null || target.getWorld() == null) target = player.getWorld().getSpawnLocation();
            manager.internalTeleport(player, target);
        }

        private static int number(Object value, int fallback) { return value instanceof Number n ? n.intValue() : fallback; }
        private static ItemStack[] readItems(List<?> raw, int size) {
            ItemStack[] result = new ItemStack[size];
            if (raw == null) return result;
            for (int i = 0; i < Math.min(size, raw.size()); i++)
                if (raw.get(i) instanceof ItemStack stack) result[i] = stack.clone();
            return result;
        }
        private static ItemStack[] cloneItems(ItemStack[] items) {
            if (items == null) return new ItemStack[0];
            ItemStack[] clone = new ItemStack[items.length];
            for (int i = 0; i < items.length; i++) clone[i] = items[i] == null ? null : items[i].clone();
            return clone;
        }
    }
}
