import base64
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CONFIG = (ROOT / "src/main/resources/config.yml").read_text(encoding="utf-8")
SOURCE = (ROOT / "src/main/java/ru/astrum/mcpvpuhc/McpvpUhcPlugin.java").read_text(encoding="utf-8")
MATCH = (ROOT / "src/main/java/ru/astrum/mcpvpuhc/UhcMatchManager.java").read_text(encoding="utf-8")
KIT_EDITOR = (ROOT / "src/main/java/ru/astrum/mcpvpuhc/KitEditorManager.java").read_text(encoding="utf-8")


class UhcPluginContractTests(unittest.TestCase):
    def test_team_modes_match_bedrockbox_capacity_mapping(self):
        self.assertIn("targetCount == 2 ? 1 : targetCount == 3 ? 2 : 3", MATCH)
        self.assertIn("MAX_PLAYERS = 12", MATCH)
        self.assertIn("MAX_TEAMS = 4", MATCH)
        self.assertIn('List.of("2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12")', MATCH)

    def test_plugin_and_data_folder_use_mcpvp_with_legacy_data_migration(self):
        descriptor = (ROOT / "src/main/resources/plugin.yml").read_text(encoding="utf-8")
        self.assertRegex(descriptor, r"(?m)^name: mcpvp$")
        self.assertIn("migrateLegacyDataFolder();", SOURCE)
        self.assertIn('resolveSibling("McpvpUhc")', SOURCE)
        self.assertIn('current.resolve(legacy.relativize(source))', SOURCE)

    def test_primary_command_is_mcpvp_and_legacy_names_remain_aliases(self):
        self.assertIn('getCommand("mcpvp")', SOURCE)
        descriptor = (ROOT / "src/main/resources/plugin.yml").read_text(encoding="utf-8")
        self.assertIn("mcpvp:", descriptor)
        self.assertIn("aliases: [mcpvpuhc, muhc]", descriptor)
        self.assertIn("mcpvp.admin", descriptor)

    def test_admin_selects_match_kit_before_world_preparation_for_all_rounds(self):
        start_command = MATCH.split('case "start" -> {', 1)[1].split('case "test" -> {', 1)[0]
        self.assertIn("hasAdminPermission(sender)", start_command)
        self.assertIn("requestMatchStart(admin)", start_command)
        request = MATCH.split("private void requestMatchStart(Player admin)", 1)[1].split(
            "private void beginMatch", 1
        )[0]
        self.assertIn("openMatchKitSelection(admin", request)
        self.assertIn("if (selected == null)", request)
        self.assertIn("beginMatch(true)", request)
        self.assertLess(request.index("openMatchKitSelection"), request.index("beginMatch(true)"))
        self.assertIn("participant.kitType = matchKitType", MATCH)
        self.assertIn("giveKit(player, participant.kitType)", MATCH)
        self.assertNotIn("openBattleKitSelection", MATCH)
        self.assertNotIn("beginRoundKitSelection", MATCH)
        next_round = MATCH.split("private void startNextRound()", 1)[1].split(
            "private void prepareRoundPlayer", 1
        )[0]
        self.assertIn("prepareRoundPlayer(player, participant)", next_round)
        self.assertNotIn("KitSelection", next_round)

    def test_filling_queue_never_starts_game_without_admin_command(self):
        ready = MATCH.split("private void maybeStartMatch()", 1)[1].split(
            "private void requestMatchStart", 1
        )[0]
        self.assertIn("/mcpvp start", ready)
        self.assertNotIn("beginMatch(", ready)
        self.assertNotIn("runTaskLater", ready)
        self.assertIn("Запустите /mcpvp start из игры", MATCH)

    def test_only_admin_can_start_solo_test(self):
        test_command = MATCH.split('case "test" -> {', 1)[1].split('case "status" -> {', 1)[0]
        self.assertIn("hasAdminPermission(sender)", test_command)
        self.assertIn("requestMatchStart(player)", test_command)

    def test_stop_clears_queue_round_state_and_pending_start_without_resetting_saved_kits(self):
        stop = MATCH.split('case "stop" -> {', 1)[1].split('case "start" -> {', 1)[0]
        for reset in ("starting = false", "soloTestMode = false", "queue.clear()", "cancelPendingMatchSelections()",
                      "playerPlaced.clear()", "seriesScores.clear()", "currentRound = 1",
                      "roundsToPlay = configuredRounds", "seriesFinished = false", "restoreLobbyPlatform()"):
            self.assertIn(reset, stop)
        self.assertIn("if (matchWorld != null) endMatch(null, false)", stop)
        self.assertIn("queuedPlayer.sendMessage", stop)
        self.assertNotIn("resetKit(", stop)

    def test_round_count_defaults_to_one_and_can_be_set_with_p_command(self):
        self.assertIn("private int configuredRounds = 1", MATCH)
        self.assertIn("int rounds = 1;", MATCH)
        self.assertIn("if (args.length == 3) rounds = Integer.parseInt(args[2])", MATCH)
        self.assertIn("configuredRounds = rounds", MATCH)
        self.assertIn("seriesScores.merge(roundWinner, 1, Integer::sum)", MATCH)
        self.assertIn("if (currentRound < roundsToPlay)", MATCH)
        self.assertIn("/mcpvp p <2–12> [раунды]", MATCH)

    def test_scoreboard_shows_only_joined_teams_with_colors_and_scores(self):
        self.assertIn("rosters.keySet().forEach(team -> seriesScores.put(team, 0))", MATCH)
        self.assertIn("DisplaySlot.SIDEBAR", MATCH)
        self.assertIn("viewer.kitType.title + \" · раунд \"", MATCH)
        self.assertIn("for (UhcTeam team : UhcTeam.values())", MATCH)
        self.assertIn("Integer score = seriesScores.get(team)", MATCH)
        self.assertIn("if (score != null) sidebar.getScore(team.color + team.display).setScore(score)", MATCH)
        self.assertIn("if (score == null) continue", MATCH)
        self.assertIn("announceSeriesWinner()", MATCH)
        self.assertIn("teams.computeIfAbsent(participant.team", MATCH)

    def test_duel_deaths_drop_no_items_or_experience(self):
        death = MATCH.split("public void onDeath(PlayerDeathEvent event)", 1)[1].split(
            "public void onRespawn", 1
        )[0]
        self.assertIn("event.getDrops().clear()", death)
        self.assertIn("event.setDroppedExp(0)", death)
        self.assertIn("event.getEntity().getWorld().equals(matchWorld)", death)
        self.assertNotIn("event.getDrops().add", death)
        self.assertNotIn("PLAYER_HEAD", death)

    def test_mcpvp_head_effects_and_configurable_timing(self):
        self.assertRegex(CONFIG, r"regeneration:\s*\n\s+level: 2\s*\n\s+duration-seconds: 5")
        self.assertRegex(CONFIG, r"absorption:\s*\n\s+level: 1\s*\n\s+duration-seconds: 120")
        self.assertRegex(CONFIG, r"eat-seconds: 1\.0")
        self.assertRegex(CONFIG, r"cooldown-seconds: 10\.0")
        self.assertIn("not its default values", CONFIG)

    def test_head_is_native_edible_profile_item_without_resource_pack(self):
        self.assertIn("Material.GOLDEN_CARROT", SOURCE)
        self.assertIn("DataComponentTypes.ITEM_MODEL, Key.key(\"minecraft\", \"player_head\")", SOURCE)
        self.assertIn("DataComponentTypes.PROFILE", SOURCE)
        self.assertIn("DataComponentTypes.FOOD", SOURCE)
        self.assertIn("canAlwaysEat(true)", SOURCE)
        self.assertIn("DataComponentTypes.CONSUMABLE", SOURCE)
        self.assertIn("DataComponentTypes.USE_COOLDOWN", SOURCE)
        encoded = re.search(r'^  head-texture: "([^"]+)"$', CONFIG, re.MULTILINE).group(1)
        decoded = base64.b64decode(encoded, validate=True).decode("utf-8")
        self.assertIn("textures", decoded)
        self.assertIn("textures.minecraft.net/texture/", decoded)

    def test_queue_lobby_and_temp_map_are_configurable_and_restored(self):
        self.assertIn("createLobbyTeamSigns", MATCH)
        self.assertIn("restoreLobbyPlatform", MATCH)
        protected_lobby = MATCH.split("private boolean isLobbyPlatformBlock(Block block)", 1)[1].split("@EventHandler", 1)[0]
        self.assertIn("lobbyOriginals.containsKey(key)", protected_lobby)
        self.assertIn("lobbySigns.containsKey(key)", protected_lobby)
        self.assertIn("if (isLobbyPlatformBlock(block))", MATCH)
        self.assertIn("event.blockList().removeIf(this::isLobbyPlatformBlock)", MATCH)
        self.assertIn("if (isLobbyPlatformBlock(event.getBlock())", MATCH)
        self.assertIn("arena-template", CONFIG)
        self.assertIn("copyTemplate(template, target)", MATCH)
        self.assertIn("MATCH_WORLD_PREFIX", MATCH)
        self.assertIn("disposeWorld(finishedWorld)", MATCH)

    def test_default_match_world_is_void_and_spawn_uses_arena_floor_height(self):
        self.assertIn("generator(new EmptyArenaChunkGenerator())", MATCH)
        self.assertIn("class EmptyArenaChunkGenerator extends ChunkGenerator", MATCH)
        self.assertIn("getFixedSpawnLocation(World world, Random random)", MATCH)
        self.assertIn("return new Location(world, 0.5, 101.0, 0.5)", MATCH)
        self.assertIn("return createChunkData(world)", MATCH)
        self.assertIn('getInt("arena.spawn-y", 101)', MATCH)
        self.assertIn("findSafeColumnAtY(world, baseX, baseZ, configuredSpawnY)", MATCH)
        self.assertIn("spawn-y: 101", CONFIG)
        self.assertIn("spawn-y: -1", (ROOT / "README.md").read_text(encoding="utf-8"))

    def test_bucket_sources_and_flow_destinations_are_tracked_for_physics(self):
        self.assertIn("playerPlaced.add(BlockKey.of(event.getBlock()));", MATCH)
        self.assertNotIn("event.getBlock().getRelative(event.getBlockFace())", MATCH)
        self.assertIn("if (target.getType().isAir()) playerPlaced.add(BlockKey.of(target));", MATCH)
        self.assertIn("playerPlaced.contains(BlockKey.of(block))", MATCH)

    def test_match_world_is_permanent_day_clear_and_disables_mob_spawning(self):
        self.assertIn("DO_DAYLIGHT_CYCLE, false", MATCH)
        self.assertIn("DO_WEATHER_CYCLE, false", MATCH)
        self.assertIn("DO_MOB_SPAWNING, false", MATCH)
        self.assertIn("world.setTime(1000L)", MATCH)
        self.assertIn("world.setStorm(false)", MATCH)
        self.assertIn("world.setThundering(false)", MATCH)

    def test_players_spectators_pvp_and_reconnect_respect_match_boundaries(self):
        self.assertIn('getLong("game.reconnect-grace-seconds", 300L)', MATCH)
        self.assertRegex(CONFIG, r"(?m)^  reconnect-grace-seconds: 300$")
        self.assertIn("clampToBorder", MATCH)
        self.assertIn("isInsideBorder", MATCH)
        self.assertIn("GameMode.SPECTATOR", MATCH)
        self.assertIn("defending.team == attacking.team", MATCH)
        self.assertIn("playerPlaced.contains(key)", MATCH)
        self.assertIn("event.getBlockPlaced().getBlockData() instanceof Bed", MATCH)
        self.assertIn("NATURAL_REGENERATION, false", MATCH)

    def test_match_start_resets_full_vitals_after_teleport(self):
        self.assertIn("resetMatchVitals(player)", MATCH)
        self.assertIn("player.setFoodLevel(20)", MATCH)
        self.assertIn("player.setSaturation(20.0f)", MATCH)
        self.assertIn("player.setExhaustion(0.0f)", MATCH)
        self.assertIn("participants.get(participant.id) == participant", MATCH)

    def test_single_player_test_mode_starts_a_temporary_match_for_one_selected_team(self):
        self.assertIn('case "test" ->', MATCH)
        self.assertIn('McpvpUhcPlugin.hasAdminPermission(sender)', MATCH)
        self.assertIn('UhcTeam team = args.length == 2 ? UhcTeam.find(args[1]) : UhcTeam.RED', MATCH)
        self.assertIn('queue.put(player.getUniqueId(), team)', MATCH)
        self.assertIn('invalidTestRoster = soloTestMode && (playerCount != 1 || rosters.size() != 1)', MATCH)
        self.assertIn('if (alive.size() == 1) return', MATCH)
        self.assertIn('if (soloTestMode) {', MATCH)
        self.assertIn("Выберите набор для изолированного теста", MATCH)
        self.assertIn("requestMatchStart(player)", MATCH)
        self.assertIn('изолированный соло-тест', (ROOT / "README.md").read_text(encoding="utf-8"))

    def test_player_state_restoration_is_persisted_for_offline_joins(self):
        self.assertIn("pending-restores.yml", MATCH)
        self.assertIn("savePendingRestores()", MATCH)
        self.assertIn("restorePending(player)", MATCH)
        self.assertIn("setStorageContents", MATCH)
        self.assertIn("setRespawnLocation", MATCH)

    def test_admin_commands_and_license_notices_are_packaged(self):
        descriptor = (ROOT / "src/main/resources/plugin.yml").read_text(encoding="utf-8")
        self.assertIn("mcpvp:", descriptor)
        self.assertIn("mcpvp.admin", descriptor)
        self.assertIn("mcpvpuhc", descriptor)
        self.assertTrue((ROOT / "src/main/resources/THIRD-PARTY-NOTICES.md").is_file())
        notice = (ROOT / "THIRD-PARTY-NOTICES.md").read_text(encoding="utf-8")
        self.assertIn("rGoldenHeads", notice)
        self.assertIn("GPL-3.0-only", notice)
        self.assertTrue((ROOT / "LICENSE").is_file())


class KitEditorContractTests(unittest.TestCase):
    def setUp(self):
        self.editor = (ROOT / "src/main/java/ru/astrum/mcpvpuhc/KitEditorManager.java").read_text(encoding="utf-8")
        self.plugin = (ROOT / "src/main/java/ru/astrum/mcpvpuhc/McpvpUhcPlugin.java").read_text(encoding="utf-8")
        self.descriptor = (ROOT / "src/main/resources/plugin.yml").read_text(encoding="utf-8")

    def test_admin_stop_can_close_pending_match_kit_selection(self):
        self.assertIn("public void cancelPendingMatchSelections()", self.editor)
        self.assertIn("List.copyOf(openSelections.values())", self.editor)
        self.assertIn("!selection.matchSelection", self.editor)
        self.assertIn("openSelections.remove(selection.playerId, selection)", self.editor)
        self.assertIn("player.closeInventory()", self.editor)

    def test_editor_previews_and_buttons_are_tagged_and_cannot_escape_to_player(self):
        self.assertIn('new NamespacedKey(plugin, "kit_editor_preview_item")', self.editor)
        self.assertIn('new NamespacedKey(plugin, "kit_editor_control")', self.editor)
        self.assertIn('"kit-preview:" + type.name().toLowerCase', self.editor)
        self.assertIn('"select-kit:" + type.name().toLowerCase', self.editor)
        self.assertIn('editorPreviewItem(kit[slot], type, slot)', self.editor)
        self.assertIn('editorPreviewItem(defaults[slot], holder.type, slot)', self.editor)
        self.assertIn('meta.getPersistentDataContainer().remove(editorItemKey)', self.editor)
        self.assertIn('discardEditorPreviewItems(player)', self.editor)
        self.assertIn('if (isEditorPreviewItem(player.getItemOnCursor())) player.setItemOnCursor(null)', self.editor)
        for blocked_action in ('MOVE_TO_OTHER_INVENTORY', 'HOTBAR_SWAP', 'DROP_ALL_SLOT', 'DROP_ONE_SLOT'):
            self.assertIn(f'InventoryAction.{blocked_action}', self.editor)

    def test_player_facing_messages_use_mcpvp_brand_without_uhc_suffix(self):
        self.assertNotIn("MCPvP UHC", MATCH)
        self.assertNotIn("Конфигурация MCPvP UHC перезагружена.", self.plugin)

    def test_editor_command_is_public_and_registered_as_listener(self):
        self.assertIn('args[0].equalsIgnoreCase("kit")', self.plugin)
        self.assertIn("kitEditorManager.open(player)", self.plugin)
        self.assertIn("registerEvents(kitEditorManager, this)", self.plugin)
        self.assertIn("kit", self.descriptor)

    def test_editor_has_independent_storage_armor_and_offhand_slots(self):
        self.assertIn("KIT_SLOTS = 41", self.editor)
        self.assertIn("slot < 36", self.editor)
        self.assertIn("setHelmet(cloneOrNull(kit[36]))", self.editor)
        self.assertIn("setChestplate(cloneOrNull(kit[37]))", self.editor)
        self.assertIn("setLeggings(cloneOrNull(kit[38]))", self.editor)
        self.assertIn("setBoots(cloneOrNull(kit[39]))", self.editor)
        self.assertIn("setItemInOffHand(cloneOrNull(kit[40]))", self.editor)

    def test_editor_exposes_labeled_slots_and_save_cancel_controls(self):
        for label in ("Шлем", "Нагрудник", "Поножи", "Ботинки", "Вторая рука"):
            self.assertIn(label, self.editor)
        self.assertIn("SAVE_SLOT = 49", self.editor)
        self.assertIn("CANCEL_SLOT = 45", self.editor)
        self.assertIn("INFO_SLOT = 53", self.editor)
        self.assertIn("Сохранить изменения", self.editor)
        self.assertIn("Отменить изменения", self.editor)
        self.assertIn("Сбросить до стандартного набора", self.editor)
        self.assertIn("RESET_SLOT = 47", self.editor)
        self.assertIn("resetKit(player.getUniqueId(), holder.type)", self.editor)
        self.assertIn("Стандартная раскладка применится сразу.", self.editor)

    def test_personal_yaml_persistence_uses_uuid_files(self):
        self.assertIn('resolve("player-kits")', self.editor)
        self.assertIn('kitDirectory.resolve(type == KitType.UHC ? playerId + ".yml"', self.editor)
        self.assertIn('playerId + "-" + type.key + ".yml"', self.editor)
        self.assertIn('loadKit(player.getUniqueId(), type)', self.editor)
        self.assertIn('saveKit(player.getUniqueId(), holder.type, kit)', self.editor)
        self.assertIn('plugin.kitEditorManager().applyKit(player, type)', MATCH)
        self.assertIn('yaml.set("format-version", 1)', self.editor)
        self.assertIn('yaml.set("items." + slot', self.editor)

    def test_atomic_save_uses_temp_then_atomic_move_with_fallback(self):
        self.assertIn("Files.createTempFile(kitDirectory", self.editor)
        self.assertIn("StandardCopyOption.ATOMIC_MOVE", self.editor)
        self.assertIn("AtomicMoveNotSupportedException", self.editor)
        self.assertIn("Files.deleteIfExists(temporary)", self.editor)

    def test_loaded_inventory_is_cloned_and_editor_slots_map_to_player_rows(self):
        self.assertIn("public void applyKit(Player player, KitType type)", self.editor)
        self.assertIn("storage[editorSlot + 9] = cloneOrNull(kit[editorSlot])", self.editor)
        self.assertIn("storage[editorSlot - 27] = cloneOrNull(kit[editorSlot])", self.editor)
        self.assertIn("plugin.kitEditorManager().applyKit(player, type)", MATCH)

    def test_editor_validates_armor_types_and_amounts_before_persisting(self):
        self.assertIn("validateArmor(kit)", self.editor)
        self.assertIn("fitsArmorSlot(36 + i, item.getType())", self.editor)
        self.assertIn("item.getAmount() > item.getMaxStackSize()", self.editor)
        self.assertIn("item.getAmount() != 1", self.editor)

    def test_control_items_are_tagged_and_noneditable(self):
        self.assertIn('new NamespacedKey(plugin, "kit_editor_control")', self.editor)
        self.assertIn("PersistentDataType.STRING", self.editor)
        self.assertIn("isControl(event.getCurrentItem())", self.editor)
        self.assertIn("raw == INFO_SLOT", self.editor)

    def test_click_and_drag_cannot_route_items_through_control_slots(self):
        self.assertIn("event.getClick().isKeyboardClick()", self.editor)
        self.assertIn("for (int raw : event.getRawSlots())", self.editor)
        self.assertIn("!isEditable(raw)", self.editor)
        self.assertIn("if (raw >= GUI_SIZE) {", self.editor)
        self.assertIn("Only items already", self.editor)
        self.assertIn("event.setCancelled(true);", self.editor)

    def test_save_refuses_an_unplaced_cursor_item(self):
        self.assertIn("event.getCursor()", self.editor)
        self.assertIn("Сначала положите предмет с курсора", self.editor)

    def test_save_failure_keeps_previous_file_and_reports_error(self):
        self.assertIn("Старый сохранённый вариант не изменён", self.editor)
        self.assertIn("catch (IOException exception)", self.editor)
        self.assertIn("Files.move(temporary, destination", self.editor)

    def test_editor_changes_do_not_apply_to_active_participants(self):
        self.assertIn("kitEditingBlocked(player)", self.editor)
        self.assertIn("isMatchActive() && matchManager.isParticipant(player)", self.plugin)
        self.assertIn("Во время матча редактировать или сбрасывать набор нельзя", self.plugin)

    def test_editor_close_and_cancel_do_not_save_implicitly(self):
        self.assertIn("public void onClose(InventoryCloseEvent event)", self.editor)
        self.assertIn("openEditors.remove(holder.playerId, holder)", self.editor)
        self.assertIn("Изменения кита отменены", self.editor)

    def test_saved_kits_are_loaded_again_after_restart(self):
        self.assertIn("private ItemStack[] loadKit(UUID playerId, KitType type)", self.editor)
        self.assertIn("YamlConfiguration.loadConfiguration(file.toFile())", self.editor)
        self.assertIn("return defaultKit(type)", self.editor)

    def test_real_player_inventory_is_snapshotted_before_editor_open(self):
        self.assertIn("snapshotPlayerInventory(player)", self.editor)
        self.assertIn("player.closeInventory()", self.editor)
        self.assertIn("restorePlayerInventory(player, holder.originalInventory)", self.editor)

    def test_crash_recovery_snapshot_is_atomic_and_restored_on_next_join(self):
        self.assertIn('resolve("kit-editor-recovery")', self.editor)
        self.assertIn("persistRecoverySnapshot(holder.playerId", self.editor)
        self.assertIn("StandardCopyOption.ATOMIC_MOVE", self.editor)
        self.assertIn("public void onJoin(PlayerJoinEvent event)", self.editor)
        self.assertIn("kit-editor inventory for", self.editor)

    def test_editor_snapshots_are_removed_after_restore_and_on_shutdown(self):
        self.assertIn("deleteRecoverySnapshot(holder.playerId)", self.editor)
        self.assertIn("public void shutdown()", self.editor)
        self.assertIn("kitEditorManager.shutdown()", self.plugin)

    def test_match_closes_editor_before_capturing_match_snapshot(self):
        close_at_start = MATCH.index("rosters.values().stream().flatMap(List::stream).forEach(Player::closeInventory)")
        capture = MATCH.index("PlayerSnapshot snapshot = PlayerSnapshot.capture(player)")
        self.assertLess(close_at_start, capture)

    def test_corrupt_saved_kit_falls_back_without_breaking_match_start(self):
        self.assertIn("Could not load saved kit", self.editor)
        self.assertIn("using built-in defaults", self.editor)
        self.assertIn("plugin.kitEditorManager().applyKit(player, type)", MATCH)


if __name__ == "__main__":
    unittest.main()


if __name__ == "__main__":
    unittest.main()
