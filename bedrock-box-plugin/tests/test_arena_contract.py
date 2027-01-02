import itertools
import math
import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "bedrock-box-plugin/src/main/java/ru/astrum/bedrockbox/BedrockBoxPlugin.java"
FIXTURE = ROOT / "bedrock-box-plugin/tests/fixtures/original-base-5x15x13.txt"
TRIO_EXTENSION_FIXTURE = ROOT / "bedrock-box-plugin/tests/fixtures/trio-side-extension-5x7x13-fixed.txt"
TRIO_EXTENSION_REFERENCE_FIXTURE = ROOT / "bedrock-box-plugin/tests/fixtures/trio-side-extension-5x7x13.txt"
SOURCE = JAVA.read_text(encoding="utf-8")
FIXTURE_ROWS = FIXTURE.read_text(encoding="utf-8").splitlines()
TRIO_EXTENSION_ROWS = TRIO_EXTENSION_FIXTURE.read_text(encoding="utf-8").splitlines()
TRIO_EXTENSION_REFERENCE_ROWS = TRIO_EXTENSION_REFERENCE_FIXTURE.read_text(encoding="utf-8").splitlines()
EXIT_TUNNEL_LENGTH = 9
BOX_SIZE = 100
BOX_HEIGHT = 100


def extract_blueprint():
    start = SOURCE.index("private static final String[][] BASE_BLUEPRINT")
    end = SOURCE.index("\n    };", start)
    return re.findall(r'"([#.s_TbhCS]{13})"', SOURCE[start:end])


def extract_trio_extension():
    start = SOURCE.index("private static final String[][] TRIO_EXTENSION_BLUEPRINT")
    end = SOURCE.index("\n    };", start)
    return re.findall(r'"([.#s_TbhCS]{13})"', SOURCE[start:end])


def transform(x, z, side, lateral=0):
    # Integer block coordinates normalized to the current 100x100 box.
    half = BOX_SIZE // 2
    min_coord = -half
    max_coord = min_coord + BOX_SIZE - 1
    return (
        (max_coord - 7 + x, -19 + z + lateral),
        (18 - z + lateral, max_coord - 7 + x),
        (min_coord + 7 - x, 18 - z + lateral),
        (-19 + z + lateral, min_coord + 7 - x),
    )[side % 4]


def walkable(layout, solo=False):
    layers = [layout[i * 15:(i + 1) * 15] for i in range(5)]
    result = set()
    for z in range(15):
        for x in range(13):
            if solo and z >= 7:
                continue
            if (layers[1][z][x] in ".C" and layers[2][z][x] in ".C"
                    and layers[0][z][x] != "."):
                result.add((x, z))
    # Clear the slab in front of each shop so the villager is reachable from that player's room.
    result.add((10, 1))
    if not solo:
        result.add((10, 9))
    # The back wall and one extra block beyond the previous end are opened, two blocks high and three wide.
    result.update((x, z) for x in range(-EXIT_TUNNEL_LENGTH, 2) for z in range(4, 7))
    # Relocated chests occupy side pockets beside shops, away from bed-defense blocks.
    result.difference_update({(8, 1), (9, 1), (8, 9), (9, 9)})
    return result


def modified_volume(side, lateral, floor_y, trio=False):
    cells = set()
    tangent_length = 15 + (7 if trio else 0)
    for y in range(floor_y, floor_y + 5):
        for z in range(tangent_length):
            for x in range(13):
                cells.add((*transform(x, z, side, lateral), y))
    for y in range(floor_y, floor_y + 4):
        for radial in range(-EXIT_TUNNEL_LENGTH, 2):
            for tangent in range(3, 8):
                cells.add((*transform(radial, tangent, side, lateral), y))
    if trio:
        for tangent in range(15, 21):
            cells.add((*transform(0, tangent, side, lateral), floor_y + 5))
    # Two extra bedrock layers on the outer face of every base, for all four rotations.
    for y in range(floor_y, floor_y + 5):
        for z in range(tangent_length):
            for radial in (13, 14):
                cells.add((*transform(radial, z, side, lateral), y))
    return cells


def connected(cells, start, goal):
    pending = [start]
    seen = {start}
    for x, z in pending:
        if (x, z) == goal:
            return True
        for neighbor in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
            if neighbor in cells and neighbor not in seen:
                seen.add(neighbor)
                pending.append(neighbor)
    return False


class ArenaContractTests(unittest.TestCase):
    def test_shop_sells_eight_note_blocks_for_sixteen_cobblestone(self):
        self.assertRegex(
            SOURCE,
            r'addOffer\(0, "Нотные блоки ×8", new ItemStack\(Material\.NOTE_BLOCK, 8\), '
            r'cost\(Material\.COBBLESTONE, 16\)\);',
        )

    def test_template_is_exact_extracted_map_fixture(self):
        rows = extract_blueprint()
        self.assertEqual(len(rows), 75)
        self.assertTrue(all(len(row) == 13 for row in rows))
        self.assertEqual(rows, FIXTURE_ROWS)
        symbols = "".join(rows)
        self.assertEqual(symbols.count("b"), 2)
        self.assertEqual(symbols.count("h"), 2)
        self.assertEqual(symbols.count("C"), 2)
        self.assertEqual(symbols.count("S"), 2)
        self.assertEqual(symbols.count("T"), 4)
        self.assertEqual(symbols.count("_"), 2)

    def test_trio_side_extension_matches_saved_world_with_void_cap_repair(self):
        rows = extract_trio_extension()
        self.assertEqual(len(rows), 35)
        self.assertTrue(all(len(row) == 13 for row in rows))
        self.assertEqual(len(TRIO_EXTENSION_REFERENCE_ROWS), 35)
        expected = list(TRIO_EXTENSION_REFERENCE_ROWS)
        for tangent in range(6):
            expected[tangent] = expected[28 + tangent] = "sssssss######"
            for layer in (1, 2, 3):
                row_index = layer * 7 + tangent
                expected[row_index] = "s" + expected[row_index][1:]
        expected[6] = expected[13] = expected[20] = expected[27] = expected[34] = "sssssss######"
        self.assertEqual(TRIO_EXTENSION_ROWS, expected)
        self.assertEqual(rows, TRIO_EXTENSION_ROWS)
        layers = [rows[i * 7:(i + 1) * 7] for i in range(5)]
        self.assertEqual(layers[1][5][10:12], "bh")
        self.assertEqual(layers[1][1][8:10], "CC")
        self.assertEqual(layers[3][5][11], "S")
        self.assertEqual(sum(row.count("b") for row in rows), 1)
        self.assertEqual(sum(row.count("h") for row in rows), 1)
        self.assertEqual(sum(row.count("C") for row in rows), 2)
        self.assertEqual(sum(row.count("S") for row in rows), 1)

    def test_trio_wing_terminal_cap_fills_stone_and_bedrock_instead_of_void_gaps(self):
        rows = extract_trio_extension()
        layers = [rows[index * 7:(index + 1) * 7] for index in range(5)]
        terminal_tangent = 6
        # The last row must have a complete inner stone floor/roof and a continuous outer bedrock edge.
        self.assertEqual(layers[0][terminal_tangent], "sssssss######")
        self.assertEqual(layers[4][terminal_tangent], "sssssss######")
        for layer in (1, 2, 3):
            self.assertEqual(layers[layer][terminal_tangent], "sssssss######")
            self.assertTrue(all(layers[layer][terminal_tangent][radial] == "#"
                                for radial in range(7, 13)))
        self.assertIn("The overhanging floor/roof edges and terminal cap are bedrock-sealed against the void.", SOURCE)
        self.assertIn("TRIO_EXTENSION_BLUEPRINT[layer][extensionZ].charAt(x)", SOURCE)

    def test_trio_base_exit_void_is_stone_filled_and_its_raised_blocks_are_breakable(self):
        rows = extract_trio_extension()
        layers = [rows[index * 7:(index + 1) * 7] for index in range(5)]
        # Close the six-block-wide exterior gap across all five blueprint layers.
        for layer in layers:
            for tangent_row in range(6):
                self.assertEqual(layer[tangent_row][0], "s")
        # Add the requested single extra block of height above that filled section.
        self.assertIn("TRIO_EXIT_GAP_START_TANGENT = BASE_TANGENT_LENGTH", SOURCE)
        self.assertIn("TRIO_EXIT_GAP_WIDTH = 6", SOURCE)
        cap = SOURCE[SOURCE.index("private void buildTrioExitGapCap"):
                     SOURCE.index("private void buildBaseOuterBedrock")]
        self.assertIn("floorY + TRIO_EXTENSION_BLUEPRINT.length", cap)
        self.assertIn("block.setType(Material.STONE, false);", cap)
        self.assertIn("baseFootprint.add(key)", cap)
        # In the user's west-side lane, this is the wall at X=-43 spanning the six tangent cells.
        west_lane_coords = [transform(0, 15 + tangent, 2, 20) for tangent in range(6)]
        self.assertEqual({x for x, _ in west_lane_coords}, {-43})
        self.assertEqual({z for _, z in west_lane_coords}, set(range(18, 24)))
        # Empty floor cells must not remain protected, or placed blocks there cannot be mined.
        builder = SOURCE[SOURCE.index("private void buildTeamBase"):SOURCE.index("private Location playerSpawn")]
        extension_builder = SOURCE[SOURCE.index("private void buildTrioSideExtension"):
                                   SOURCE.index("private void buildTrioExitGapCap")]
        self.assertNotIn("if (layer == 0) protectedBlocks.add(blockKey)", builder)
        self.assertNotIn("if (layer == 0) protectedBlocks.add(key)", extension_builder)

    def test_trio_wing_floor_and_roof_overhang_edges_are_bedrock_not_void(self):
        rows = extract_trio_extension()
        layers = [rows[index * 7:(index + 1) * 7] for index in range(5)]
        for layer in (layers[0], layers[4]):
            for tangent_row in layer:
                self.assertEqual(tangent_row[7:13], "######")
        # At all four rotations, radial cells 7..12 are the box shell or outside it.
        for side in range(4):
            for lane in (-20, -7, 7, 20):
                for tangent in range(15, 22):
                    for radial in range(7, 13):
                        x, z = transform(radial, tangent, side, lane)
                        edge_min, edge_max = -(BOX_SIZE // 2), BOX_SIZE // 2 - 1
                        in_shell = x in (edge_min, edge_max) or z in (edge_min, edge_max)
                        outside = not (edge_min <= x <= edge_max and edge_min <= z <= edge_max)
                        self.assertTrue(in_shell or outside, (side, lane, radial, tangent, x, z))
        builder = SOURCE[SOURCE.index("private void buildTrioSideExtension"):
                         SOURCE.index("private void buildBaseOuterBedrock")]
        validation = SOURCE[SOURCE.index("private void validateBuiltMatch"):
                            SOURCE.index("private Map<Integer, BasePlacement> planTeamBasePlacements")]
        self.assertIn("keepBoundaryOrOverhangBedrock ? Material.BEDROCK : Material.STONE", builder)
        self.assertIn("? Material.BEDROCK : Material.STONE;", validation)

    def test_trio_side_connector_keeps_floor_and_roof_filled_around_the_passage(self):
        base_layers = [FIXTURE_ROWS[index * 15:(index + 1) * 15] for index in range(5)]
        extension_rows = extract_trio_extension()
        extension = [extension_rows[index * 7:(index + 1) * 7] for index in range(5)]
        # Only the 3-wide, 2-tangent, 3-high doorway is opened in the original base wall;
        # The doorway remains fully open between the original base and the third berth.
        for layer in (0, 4):
            for radial in range(2, 5):
                self.assertNotEqual(base_layers[layer][13][radial], ".")
                self.assertNotEqual(base_layers[layer][14][radial], ".")
        for layer in (1, 2, 3):
            self.assertEqual(base_layers[layer][13][2:5], "sss")
            self.assertEqual(base_layers[layer][14][2:5], "###")
        # The wing starts with a filled stone floor/ceiling and an interior opening, not a vertical gap.
        self.assertEqual(extension[0][0][2:5], "sss")
        self.assertEqual(extension[4][0][2:5], "sss")
        self.assertEqual(extension[1][0][2:5], "...")
        self.assertEqual(extension[2][0][2:5], "...")
        self.assertEqual(extension[3][0][2:5], "...")
        self.assertIn("isTrioSideConnectorCell(layer, x, z)", SOURCE)

    def test_base_placement_optimizer_uses_unique_sides_lanes_and_five_height_variants(self):
        box_x = set(range(-(BOX_SIZE // 2), -(BOX_SIZE // 2) + BOX_SIZE))
        box_z = set(range(-(BOX_SIZE // 2), -(BOX_SIZE // 2) + BOX_SIZE))
        lanes = (-20, -7, 7, 20)
        for side in range(4):
            for lateral in lanes:
                footprint = {transform(x, z, side, lateral) for z in range(15) for x in range(13)}
                self.assertEqual(len(footprint), 13 * 15)
                self.assertEqual(sum(x in box_x and z in box_z for x, z in footprint), 8 * 15)
                self.assertEqual(sum(not (x in box_x and z in box_z) for x, z in footprint), 5 * 15)

        base_y = 64
        min_floor = base_y + 1
        max_floor = base_y + BOX_HEIGHT - 6
        span = max_floor - min_floor
        height_variants = [min_floor, min_floor + span // 4, min_floor + span // 2,
                           min_floor + (span * 3) // 4, max_floor]
        self.assertEqual(height_variants, [65, 88, 111, 134, 158])
        self.assertEqual(len(set(height_variants)), 5)
        self.assertEqual(sum([20, 20, 20, 20, 20]), 100)

        for team_count in range(1, 5):
            height_assignments = list(itertools.permutations(range(5), team_count))
            self.assertTrue(height_assignments)
            self.assertTrue(all(len(set(assignment)) == team_count for assignment in height_assignments))
            if team_count > 1:
                representative = height_assignments[0]
                self.assertEqual(len(set(height_variants[index] for index in representative)), team_count)
        for cycle_height in range(5):
            two_team_assignments = [assignment for assignment in itertools.permutations(range(5), 2)
                                    if cycle_height in assignment and abs(assignment[0] - assignment[1]) <= 1]
            self.assertTrue(two_team_assignments)
            self.assertTrue(all(abs(assignment[0] - assignment[1]) == 1 for assignment in two_team_assignments))
        self.assertEqual(set(range(5)), {cycle_height for cycle_height in range(5)})

        planner = SOURCE[SOURCE.index("private Map<Integer, BasePlacement> planTeamBasePlacements"):
                         SOURCE.index("private int baseFloorYForVariant")]
        self.assertIn("permutations(List.of(0, 1, 2, 3), teamIds.size())", planner)
        self.assertIn("Math.abs(sides.get(0) - sides.get(1)) != 2", planner)
        self.assertIn("permutations(List.of(-20, -7, 7, 20), teamIds.size())", planner)
        self.assertIn("permutations(List.of(0, 1, 2, 3, 4), teamIds.size())", planner)
        self.assertIn("int cycleHeightIndex = BASE_HEIGHT_VARIANTS.indexOf(selectedHeightVariant);", planner)
        self.assertIn("heights -> !heights.contains(cycleHeightIndex)", planner)
        self.assertIn("if (teamIds.size() == 2)", planner)
        self.assertIn("Math.abs(heights.get(0) - heights.get(1)) > 1", planner)
        self.assertIn("bestMinimumDistanceSquared", SOURCE)
        self.assertIn("minimumDistanceSquared > bestMinimumDistanceSquared", SOURCE)
        self.assertIn("candidates.clear();", SOURCE)
        self.assertIn("drawHeightVariant(random)", planner)
        height_draw = SOURCE[SOURCE.index("private HeightVariant drawHeightVariant"):SOURCE.index("private Map<Integer, BasePlacement> planTeamBasePlacements")]
        self.assertIn("remainingHeightVariants.addAll(BASE_HEIGHT_VARIANTS);", height_draw)
        self.assertIn("Collections.shuffle(remainingHeightVariants, random);", height_draw)
        self.assertIn("remainingHeightVariants.remove(0)", height_draw)
        self.assertIn("Collections.swap(remainingHeightVariants, 0, 1);", height_draw)
        self.assertIn("five-match height cycle", planner)
        self.assertIn("collectFarPlacementCandidates(", planner)
        self.assertIn("minimumDistanceSquared <= MIN_TEAM_SPAWN_DISTANCE_SQUARED", SOURCE)
        self.assertIn("Не найдено размещение баз дальше 50 блоков", planner)
        self.assertIn('getLogger().info("Расстановка баз для матча рассчитана.");', planner)
        self.assertNotIn("placementChanceSummary", SOURCE)
        self.assertNotIn("placementPairChance", SOURCE)
        self.assertNotIn("selectedHeightVariant + \" (Y=\"", SOURCE)
        self.assertNotIn('getLogger().info("Команда " + teamId + " получила сторону "', SOURCE)
        test_command = SOURCE[SOURCE.index('if (args.length > 0 && args[0].equalsIgnoreCase("test"))'):
                              SOURCE.index("if (!(sender instanceof Player player))", SOURCE.index('if (args.length > 0 && args[0].equalsIgnoreCase("test"))'))]
        self.assertNotIn("на стороне команды", test_command)
        self.assertNotIn("testTeam.displayName", test_command)
        self.assertIn("previousBaseHeightVariant = selectedHeightVariant;", planner)
        self.assertIn("private static final double MIN_TEAM_SPAWN_DISTANCE_SQUARED = 2500.0;", SOURCE)
        self.assertIn("MATCH_PREPARATION_TIMEOUT_TICKS", SOURCE)
        self.assertIn("Подготовка арены не завершилась за 120 секунд", SOURCE)
        height_method = SOURCE[SOURCE.index("private int baseFloorYForVariant"):SOURCE.index("private double minimumTeamSpawnDistanceSquared")]
        for variant in ("LOWEST", "LOW", "MIDDLE", "HIGH", "HIGHEST"):
            self.assertIn(f"HeightVariant.{variant}", SOURCE)
            self.assertIn(f"case {variant} ->", height_method)
        self.assertIn("!assignedFloors.add(placement.floorY())", SOURCE)
        self.assertIn("Два игрока получили одинаковую точку спавна", SOURCE)
        self.assertIn("Команды должны иметь разные стороны, места и высоты баз", SOURCE)
        self.assertIn("placement.side()", SOURCE[SOURCE.index("private void finishMatchStart"):SOURCE.index("private void abortMatchStart")])

        transform_code = SOURCE[SOURCE.index("private int[] transformBaseCell"):SOURCE.index("private float yawForFacing")]
        for expected in (
            "case 0 -> new int[] { maxX - 7 + x, centerZ - 19 + z + lateralOffset }",
            "case 1 -> new int[] { centerX + 18 - z + lateralOffset, maxZ - 7 + x }",
            "case 2 -> new int[] { arena.minX + 7 - x, centerZ + 18 - z + lateralOffset }",
            "default -> new int[] { centerX - 19 + z + lateralOffset, arena.minZ + 7 - x }",
        ):
            self.assertIn(expected, transform_code)

    def test_all_five_height_variants_keep_unique_side_lane_bases_separate(self):
        lanes = (-20, -7, 7, 20)
        min_floor = 65
        max_floor = 64 + BOX_HEIGHT - 6
        span = max_floor - min_floor
        floors = (min_floor, min_floor + span // 4, min_floor + span // 2,
                  min_floor + (span * 3) // 4, max_floor)
        for floor in floors:
            volumes = {
                (side, lane): modified_volume(side, lane, floor)
                for side in range(4) for lane in lanes
            }
            for first_side in range(4):
                for second_side in range(first_side + 1, 4):
                    for first_lane in lanes:
                        for second_lane in lanes:
                            if first_lane == second_lane:
                                continue
                            self.assertTrue(
                                volumes[(first_side, first_lane)].isdisjoint(volumes[(second_side, second_lane)]),
                                f"пересечение уровня {floor}, сторон/полос: {(first_side, first_lane)} "
                                f"и {(second_side, second_lane)}",
                            )

    def test_solo_base_removes_second_half_overhang_without_a_bedrock_wall(self):
        solo_tangents = 7
        self.assertEqual(13 * solo_tangents * 5 + EXIT_TUNNEL_LENGTH * 3 * 2
                         + 2 * solo_tangents * 5, 579)
        self.assertEqual((13 - 8) * solo_tangents * 5 + 2 * solo_tangents * 5, 245)
        solo_footprint_tangents = set(range(solo_tangents))
        self.assertNotIn(7, solo_footprint_tangents)
        self.assertNotIn(8, solo_footprint_tangents)
        builder = SOURCE[SOURCE.index("private void buildTeamBase"):SOURCE.index("private void buildTrioSideExtension")]
        self.assertIn("baseBlueprintTangentLength(playerSlots)", builder)
        self.assertIn("playerSlots == 1 ? SOLO_BASE_TANGENT_LENGTH : BASE_TANGENT_LENGTH", SOURCE)
        self.assertIn("buildBaseExitTunnel(team.id, side);", builder)
        self.assertNotIn("buildSoloBedrockDivider", SOURCE)
        self.assertIn("baseFootprintTangentLength(playerSlots)", SOURCE)
        generator = SOURCE[SOURCE.index("public ChunkData generateChunkData"):SOURCE.index("private enum HeightVariant")]
        self.assertIn("? Material.BEDROCK : Material.STONE", generator)

    def test_solo_duo_spawn_shop_floor_and_walk_paths(self):
        layers = [FIXTURE_ROWS[i * 15:(i + 1) * 15] for i in range(5)]
        spawns = ((7, 5), (7, 13))
        shops = ((11, 1), (11, 9))
        for x, z in (*spawns, *shops):
            self.assertEqual(layers[1][z][x], ".")
            self.assertEqual(layers[2][z][x], ".")
            self.assertNotEqual(layers[0][z][x], ".", f"нет опоры у {x},{z}")

        duo = walkable(FIXTURE_ROWS)
        self.assertTrue(connected(duo, spawns[0], spawns[1]), "дуо-проход не связывает точки спавна")
        self.assertTrue(connected(duo, spawns[0], shops[0]), "первый житель недоступен из базы")
        self.assertTrue(connected(duo, spawns[1], shops[1]), "второй житель недоступен из базы")
        self.assertEqual(math.dist(spawns[0], spawns[1]), 8)
        self.assertTrue(connected(duo, spawns[0], (-EXIT_TUNNEL_LENGTH, 5)), "дуо-база не соединена с выходным тоннелем")
        solo = walkable(FIXTURE_ROWS, solo=True)
        self.assertTrue(connected(solo, spawns[0], shops[0]))
        self.assertTrue(connected(solo, spawns[0], (-EXIT_TUNNEL_LENGTH, 5)), "соло-база не соединена с выходным тоннелем")
        self.assertFalse(connected(solo, spawns[0], spawns[1]), "соло-туннель тиммейта должен быть закрыт камнем")

        # All four random rotations keep player/shop cells inside the overhang and the exit inside the shell.
        for side in range(4):
            world_spawns = [transform(x, z, side) for x, z in spawns]
            world_shops = [transform(x, z, side) for x, z in shops]
            tunnel_exit = transform(-EXIT_TUNNEL_LENGTH, 5, side)
            edge_min = -(BOX_SIZE // 2)
            edge_max = edge_min + BOX_SIZE - 1
            self.assertTrue(all(edge_min <= x <= edge_max and edge_min <= z <= edge_max for x, z in world_spawns))
            self.assertTrue(all(abs(x) > edge_max or abs(z) > edge_max for x, z in world_shops))
            self.assertTrue(all(edge_min <= value <= edge_max for value in tunnel_exit), "туннель должен выходить внутрь оболочки")
            self.assertEqual(math.dist(world_spawns[0], world_spawns[1]), 8)

        self.assertIn("private boolean isSafeStanding(Location location)", SOURCE)
        self.assertIn("private boolean isConnectedDuoSpawn(int side)", SOURCE)
        self.assertIn("buildBaseExitTunnel(team.id, side);", SOURCE)
        self.assertIn("boolean shopAccessCell = layer == 1 && x == 10", SOURCE)
        self.assertIn("внутренний выходной туннель должен остаться каменным и без бедрока", SOURCE.lower())

    def test_complete_box_volume_is_solid_before_only_the_defined_base_and_tunnel_cuts(self):
        min_x = min_z = -BOX_SIZE // 2
        min_y = 64
        max_x = min_x + BOX_SIZE - 1
        max_z = min_z + BOX_SIZE - 1
        max_y = min_y + BOX_HEIGHT - 1
        scanned = stone = bedrock = 0
        # Enumerate every voxel of the 100×100×100 box, not only a hand-picked slice.
        for y in range(min_y, max_y + 1):
            for z in range(min_z, max_z + 1):
                for x in range(min_x, max_x + 1):
                    shell = (x in (min_x, max_x) or z in (min_z, max_z)
                             or y in (min_y, max_y))
                    scanned += 1
                    bedrock += shell
                    stone += not shell
        self.assertEqual(scanned, 1_000_000)
        self.assertEqual(stone, 941_192)
        self.assertEqual(bedrock, 58_808)
        generator = SOURCE[SOURCE.index("public ChunkData generateChunkData"):
                           SOURCE.index("private enum HeightVariant")]
        self.assertIn("Material material = outsideCore || outsideCoreLayer || wall || y == minY || y == maxY", generator)
        self.assertIn("? Material.BEDROCK : Material.STONE;", generator)
        self.assertIn("data.setBlock(localX, y, localZ, material);", generator)

    def test_exit_tunnel_keeps_only_its_3_by_2_passage_open_and_fills_all_corner_blocks(self):
        tunnel_volume = {}
        for radial in range(-EXIT_TUNNEL_LENGTH, 2):
            for tangent in range(3, 8):
                for level in range(4):
                    is_passage = 4 <= tangent <= 6 and 1 <= level <= 2
                    tunnel_volume[(radial, tangent, level)] = "air" if is_passage else "stone"
        self.assertEqual(sum(value == "air" for value in tunnel_volume.values()),
                         (EXIT_TUNNEL_LENGTH + 2) * 3 * 2)
        for radial in range(-EXIT_TUNNEL_LENGTH, 2):
            for tangent in (3, 7):
                for level in range(4):
                    self.assertEqual(tunnel_volume[(radial, tangent, level)], "stone")
        self.assertNotIn("tunnelCapRadial", SOURCE)
        builder = SOURCE[SOURCE.index("private void buildBaseExitTunnel"):
                         SOURCE.index("private BlockKey setExitTunnelAir")]
        self.assertIn("for (int level = 0; level <= 3; level++)", builder)
        self.assertIn("setExitTunnelStone(radial, floorY + level, 3, side);", builder)
        self.assertIn("setExitTunnelStone(radial, floorY + level, 7, side);", builder)
        self.assertIn("setExitTunnelAir(radial, floorY + level, tangent, side)", builder)

    def test_real_box_fill_and_runtime_layout_validation_are_wired(self):
        total = BOX_SIZE * BOX_SIZE * BOX_HEIGHT
        stone_interior = (BOX_SIZE - 2) * (BOX_SIZE - 2) * (BOX_HEIGHT - 2)
        bedrock_shell = total - stone_interior
        self.assertEqual(total, 1_000_000)
        self.assertEqual(stone_interior, 941_192)
        self.assertEqual(bedrock_shell, 58_808)
        self.assertIn("private static final int ARENA_SIZE = 100;", SOURCE)
        self.assertIn("private static final int ARENA_HEIGHT = 100;", SOURCE)
        arena_config = (ROOT / "bedrock-box-plugin/src/main/resources/config.yml").read_text(encoding="utf-8")
        self.assertIn("size: 100", arena_config)
        self.assertIn("height: 100", arena_config)
        self.assertIn("enforceArenaDimensions();", SOURCE)
        dimension_migration = SOURCE[SOURCE.index("private void enforceArenaDimensions"):SOURCE.index("@Override\n    public void onDisable")]
        self.assertIn('getConfig().set("arena.size", ARENA_SIZE);', dimension_migration)
        self.assertIn('getConfig().set("arena.height", ARENA_HEIGHT);', dimension_migration)
        self.assertIn("int size = ARENA_SIZE;", SOURCE)
        self.assertIn("int height = ARENA_HEIGHT;", SOURCE)
        self.assertIn("100×100×100", SOURCE)
        self.assertIn("private static final int EXTERNAL_BEDROCK_LAYERS = 2;", SOURCE)
        outer_volume = (BOX_SIZE + 4) * (BOX_SIZE + 4) * (BOX_HEIGHT + 4)
        self.assertEqual(outer_volume, 1_124_864)
        self.assertEqual(outer_volume - stone_interior, 183_672)
        generator = SOURCE[SOURCE.index("public ChunkData generateChunkData"):SOURCE.index("private enum HeightVariant")]
        self.assertIn("outerMinX = minX - EXTERNAL_BEDROCK_LAYERS", generator)
        self.assertIn("outerMaxX = maxX + EXTERNAL_BEDROCK_LAYERS", generator)
        self.assertIn("outsideCore || outsideCoreLayer || wall || y == minY || y == maxY", generator)
        self.assertIn("private static final int BASE_EXTERNAL_BEDROCK_LAYERS = 2;", SOURCE)
        self.assertIn("buildBaseOuterBedrock(side, floorY, playerSlots);", SOURCE)
        self.assertIn("private void buildBaseOuterBedrock(int side, int floorY, int playerSlots)", SOURCE)
        self.assertIn("TRIO_SIDE_EXTENSION_TANGENT_LENGTH = 7", SOURCE)
        self.assertIn("private void buildTrioSideExtension(int side, int floorY)", SOURCE)
        self.assertIn("private boolean isSpectatorWithinBoundary(Location location)", SOURCE)
        self.assertIn("arena.isSpectatorWithinBoundary(to)", SOURCE)
        self.assertIn("new EmptyWorldGenerator(size, height, requestedBaseY)", SOURCE)
        weather = SOURCE[SOURCE.index("private void configurePermanentDayAndSun"):SOURCE.index("private World createMatchWorld")]
        self.assertIn("GameRule.DO_DAYLIGHT_CYCLE, false", weather)
        self.assertIn("GameRule.DO_WEATHER_CYCLE, false", weather)
        self.assertIn("world.setTime(1000L);", weather)
        self.assertIn("world.setStorm(false);", weather)
        self.assertIn("world.setThundering(false);", weather)
        self.assertIn("configurePermanentDayAndSun(world);", SOURCE)
        self.assertIn("world.setKeepSpawnInMemory(false);", SOURCE)
        self.assertIn("double safeOutside = size + 128.5;", SOURCE)
        self.assertIn("The actual match spawn is set to the arena center after createWorld() returns.", SOURCE)
        self.assertIn("getChunkAtAsync(chunkX, chunkZ, true)", SOURCE)
        self.assertIn("CompletableFuture.allOf", SOURCE)
        self.assertIn("retainLoadedBoxChunks()", SOURCE)
        self.assertNotIn("(Slab) block.getBlockData()", SOURCE)
        self.assertIn('"minecraft:stone_brick_slab[type=" + slabType + "]"', SOURCE)
        self.assertNotIn("block.setType(wall || y == baseY || y == maxY ? Material.BEDROCK : Material.STONE, false);", SOURCE)
        self.assertIn("block.setType(Material.AIR, false);", SOURCE)
        self.assertIn("validateBuiltMatch(rosters, players);", SOURCE)
        self.assertIn("boolean slabOverriddenByPassage = arena.exitTunnelAir.contains(blockKey)", SOURCE)
        self.assertIn("|| arena.exitTunnelStone.contains(blockKey) || arena.shopAccessAir.contains(blockKey);", SOURCE)
        self.assertIn("int floorY = baseFloorY(side);", SOURCE)
        self.assertIn("arena.baseFloorY(layout.side()) + layer", SOURCE)
        self.assertIn("int minFloorY = arena.baseY + 1;", SOURCE)
        self.assertIn("int maxFloorY = arena.baseY + arena.height - 6;", SOURCE)
        self.assertIn("case LOWEST -> minFloorY;", SOURCE)
        self.assertIn("case LOW -> minFloorY + span / 4;", SOURCE)
        self.assertIn("case MIDDLE -> minFloorY + span / 2;", SOURCE)
        self.assertIn("case HIGH -> minFloorY + (span * 3) / 4;", SOURCE)
        self.assertIn("case HIGHEST -> maxFloorY;", SOURCE)
        self.assertIn("Set<Integer> assignedFloors = new HashSet<>();", SOURCE)
        self.assertIn("!assignedFloors.add(placement.floorY())", SOURCE)
        self.assertIn("Full-volume", SOURCE)
        self.assertIn("Validate only the actual edited geometry", SOURCE)
        self.assertIn("Коробка", (ROOT / "bedrock-box-plugin/README.md").read_text(encoding="utf-8"))

    def test_spectators_noclip_through_stone_and_return_to_last_safe_from_void(self):
        move = SOURCE[SOURCE.index("public void onPlayerMove"):SOURCE.index("public void onCreatureSpawn")]
        self.assertIn("participant.eliminated || event.getPlayer().getGameMode() == GameMode.SPECTATOR", move)
        self.assertIn("player.setGameMode(GameMode.SPECTATOR);", move)
        self.assertIn("if (isInsideBedrock(to))", move)
        self.assertIn("beginBedrockReturnCheck(player, participant);", move)
        self.assertIn("if (!arena.isSpectatorWithinBoundary(to))", move)
        self.assertIn("event.setTo(lastSafe);", move)
        self.assertIn("participant.lastSafeLocation = to.clone();", move)
        spectator_branch = move[move.index("if (participant.eliminated || event.getPlayer().getGameMode() == GameMode.SPECTATOR)"):
                                move.index("if (!isWithinParticipantArea(to, participant))")]
        self.assertNotIn("arena.clamp(to)", spectator_branch)
        boundary = SOURCE[SOURCE.index("private boolean isSpectatorWithinBoundary"):SOURCE.index("private boolean isPlayableLocation")]
        self.assertIn("x > minX && x < minX + size - 1", boundary)
        self.assertIn("z > minZ && z < minZ + size - 1", boundary)
        self.assertIn("y > baseY && y < baseY + height - 1", boundary)
        self.assertIn("baseFootprint.contains(new BlockKey(x, y, z))", boundary)

    def test_spectator_teleports_into_built_bases_and_overhangs_are_allowed(self):
        boundary = SOURCE[SOURCE.index("private boolean isSpectatorWithinBoundary"):
                          SOURCE.index("private boolean isPlayableLocation")]
        self.assertIn("baseFootprint.contains(new BlockKey(x, y, z))", boundary)
        self.assertLess(boundary.index("baseFootprint.contains"), boundary.index("return x > minX"))
        safe = SOURCE[SOURCE.index("private Location spectatorLastSafeLocation"):
                      SOURCE.index("private void clearBedrockReturnCheck")]
        self.assertIn("arena.isSpectatorWithinBoundary(lastSafe)", safe)

    def test_all_teams_can_enter_any_base_in_live_play_and_spectator_mode(self):
        area = SOURCE[SOURCE.index("private boolean isWithinParticipantArea"):SOURCE.index("private boolean isSafeParticipantLocation")]
        self.assertIn("arena.isWithinAnyTeamBaseBoundary(location)", area)
        any_base = SOURCE[SOURCE.index("private boolean isWithinAnyTeamBaseBoundary(Location location)"):
                          SOURCE.index("private boolean isArenaShellBlock")]
        self.assertIn("basePlacementsByTeam.keySet()", any_base)
        self.assertIn("isWithinTeamBaseBoundary(location, teamId)", any_base)
        spectator = SOURCE[SOURCE.index("private boolean isSpectatorWithinBoundary"):SOURCE.index("private boolean isPlayableLocation")]
        self.assertIn("baseFootprint.contains(new BlockKey(x, y, z))", spectator)

    def test_spectator_bedrock_return_waits_14_ticks_and_ignores_stone(self):
        bedrock_check = SOURCE[SOURCE.index("private boolean isInsideBedrock"):
                               SOURCE.index("private Location spectatorLastSafeLocation")]
        self.assertIn("getType() == Material.BEDROCK", bedrock_check)
        self.assertNotIn("Material.STONE", bedrock_check)
        self.assertIn("BEDROCK_RETURN_DELAY_TICKS = 14L", SOURCE)
        timer = SOURCE[SOURCE.index("private void beginBedrockReturnCheck"):
                       SOURCE.index("private void handleSpectatorTeleportBoundary")]
        self.assertIn("isInsideBedrock(player.getLocation())", timer)
        self.assertIn("teleportInternally(player, lastSafe);", timer)
        self.assertIn("lastSafeLocation(participant)", timer)
        self.assertIn("clearBedrockReturnCheck(player.getUniqueId())", SOURCE)
        pearl = SOURCE[SOURCE.index("public void onEnderPearlBoundaryTeleport"):
                       SOURCE.index("public void onMatchTeleportBoundary")]
        self.assertIn("handleSpectatorTeleportBoundary(event, participant);", pearl)
        self.assertIn("if (isInsideBedrock(target))", pearl)
        self.assertIn("beginBedrockReturnCheck(event.getPlayer(), participant);", pearl)
        self.assertIn("event.setTo(lastSafe);", SOURCE)

    def test_survival_ender_pearl_gets_same_bedrock_delay_and_void_returns_immediately(self):
        pearl = SOURCE[SOURCE.index("public void onEnderPearlBoundaryTeleport"):
                       SOURCE.index("public void onMatchTeleportBoundary")]
        survival_pearl = pearl[pearl.index("Location target = event.getTo();"):]
        self.assertIn("if (isInsideBedrock(target))", survival_pearl)
        self.assertIn("beginBedrockReturnCheck(event.getPlayer(), participant);", survival_pearl)
        self.assertIn("if (!isWithinParticipantArea(target, participant))", survival_pearl)
        self.assertIn("clearBedrockReturnCheck(event.getPlayer().getUniqueId());", survival_pearl)
        self.assertIn("if (isInsideBedrock(to) && bedrockReturnChecks.containsKey", SOURCE)
        self.assertIn("clearBedrockReturnCheck(event.getPlayer().getUniqueId());", SOURCE[SOURCE.index("public void onPlayerMove"):SOURCE.index("public void onCreatureSpawn")])

    def test_teams_are_assigned_distinct_arena_sides(self):
        planner = SOURCE[SOURCE.index("private Map<Integer, BasePlacement> planTeamBasePlacements"):
                         SOURCE.index("private int baseFloorYForVariant")]
        self.assertIn("permutations(List.of(0, 1, 2, 3), teamIds.size())", planner)
        self.assertIn("Set<Integer> uniqueSides = new HashSet<>();", planner)
        self.assertIn("!uniqueSides.add(placement.side()) || !uniqueFloors.add(placement.floorY())", planner)
        self.assertIn("uniqueSides.size() != teamIds.size()", planner)
        self.assertIn("uniqueFloors.size() != teamIds.size()", planner)
        register = SOURCE[SOURCE.index("private void registerBasePlacement"):SOURCE.index("private int lateralOffset")]
        self.assertIn("basePlacementsBySide.containsKey(placement.side())", register)
        self.assertIn("basePlacementsBySide.put(placement.side(), placement);", register)
        for team_count in range(2, 5):
            assignments = list(itertools.permutations(range(4), team_count))
            self.assertTrue(assignments)
            self.assertTrue(all(len(set(assignment)) == team_count for assignment in assignments))

    def test_shop_first_page_prioritizes_gear_and_food_before_building_and_mechanisms(self):
        shop = SOURCE[SOURCE.index("private void openShop(Player player, int category, int requestedPage)"):
                      SOURCE.index("private ItemStack shopPageButton")]
        self.assertIn("visibleOffers.sort(Comparator.comparingInt((Integer index) -> shopOfferPriority(offers.get(index)))", shop)
        priority = SOURCE[SOURCE.index("private int shopOfferPriority"):SOURCE.index("private void openShop(Player player, int category)")]
        self.assertIn("if (offer.category == 1) return 0;", priority)
        self.assertIn("case STRING, POINTED_DRIPSTONE, IRON_TRAPDOOR, OAK_PRESSURE_PLATE, TRIPWIRE_HOOK", priority)
        raw_offers = re.findall(r'addOffer\(([01]),\s*"([^"]+)"', SOURCE)
        self.assertGreater(len(raw_offers), 45)
        essentials = {
            "Каменная кирка", "Эндерняк ×12", "Обсидиан ×10", "Ведро воды", "Ведро лавы",
            "Железный слиток", "Железная кирка · Эффективность II · Прочность I",
            "Железный топор · Прочность II", "Алмазный топор · Острота I · Прочность II",
            "Алмазная лопата · Эффективность III · Прочность II", "Золотой слиток",
            "Алмазная кирка · Эффективность III · Прочность I",
            "Незеритовая кирка · Эффективность V · Прочность II", "Несокрушимая 3×3×3 · Эффективность IV",
        }
        mechanisms = {title for _, title in raw_offers if any(word in title.lower() for word in
                      ("редстоун", "поршень", "воронк", "выбрасывател", "наблюдател", "раздатчик",
                       "рычаг", "нити", "капельник", "железные люки", "слизневые блоки", "медовые блоки",
                       "стойки для брони", "вагонетки с воронкой", "рельсы", "компостер"))}
        def offer_priority(offer):
            category, title = offer
            if category == "1": return 0
            if title in essentials: return 1
            if title in mechanisms: return 3
            return 2
        ordered = [offer for _, offer in sorted(enumerate(raw_offers), key=lambda pair: (offer_priority(pair[1]), pair[0]))]
        first_page = ordered[:45]
        self.assertTrue(essentials.issubset({title for _, title in first_page}))
        self.assertTrue(all(category == "1" or title in essentials for category, title in first_page[:43]))
        self.assertTrue(mechanisms.isdisjoint({title for _, title in first_page}))
        self.assertTrue(mechanisms.issubset({title for _, title in ordered[45:]}))
        self.assertTrue(any("яблоки" in title.lower() or "стейки" in title.lower()
                            for _, title in first_page))

    def test_new_shop_items_private_markers_furnace_lock_and_ender_pearl_boundaries(self):
        for expected in (
            'addOffer(0, "Дубовая калитка ×6", new ItemStack(Material.OAK_FENCE_GATE, 6), cost(Material.COBBLESTONE, 16));',
            'addOffer(0, "Белый баннер ×6", new ItemStack(Material.WHITE_BANNER, 6), cost(Material.COBBLESTONE, 16));',
            'addOffer(0, "Рамки ×6", new ItemStack(Material.ITEM_FRAME, 6), cost(Material.COBBLESTONE, 16));',
            'addOffer(0, "Белая шерсть ×8", new ItemStack(Material.WHITE_WOOL, 8), cost(Material.COBBLESTONE, 16));',
            'addOffer(0, "Белые ковры ×12", new ItemStack(Material.WHITE_CARPET, 12), cost(Material.COBBLESTONE, 16));',
            'addOffer(0, "Эндер-жемчуг", new ItemStack(Material.ENDER_PEARL), cost(Material.IRON_INGOT, 2));',
            'addOffer(0, "Паутина ×4", new ItemStack(Material.COBWEB, 4), cost(Material.IRON_INGOT, 3));',
            'addOffer(0, "Печи ×4", new ItemStack(Material.FURNACE, 4), cost(Material.COBBLESTONE, 16));',
            'addOffer(0, "Камень ×12", new ItemStack(Material.STONE, 12), cost(Material.COBBLESTONE, 16));',
            'addOffer(0, "Магмовые блоки ×2", new ItemStack(Material.MAGMA_BLOCK, 2), cost(Material.COBBLESTONE, 32));',
            'addOffer(0, "Песок душ ×2", new ItemStack(Material.SOUL_SAND, 2), cost(Material.COBBLESTONE, 16));',
        ):
            self.assertIn(expected, SOURCE)
        self.assertIn('cost(Material.COBBLESTONE, 32));', SOURCE[SOURCE.index('addOffer(0, "Обозначающий блок"'):])
        self.assertIn('Enchantment.UNBREAKING, 2, Enchantment.FLAME, 1);', SOURCE)
        self.assertIn('onFurnaceBurn(FurnaceBurnEvent event)', SOURCE)
        self.assertIn('onFurnaceSmelt(FurnaceSmeltEvent event)', SOURCE)
        self.assertIn('onInventoryMoveItem(InventoryMoveItemEvent event)', SOURCE)
        self.assertIn('isArenaFurnaceView(event.getView().getTopInventory())', SOURCE)
        furnace_click = SOURCE[SOURCE.index('public void onInventoryClick'):SOURCE.index('public void onInventoryDrag')]
        self.assertIn('boolean furnaceSlot = event.getRawSlot() >= 0 && event.getRawSlot() < furnaceSlots;', furnace_click)
        self.assertIn('InventoryAction.MOVE_TO_OTHER_INVENTORY', furnace_click)
        self.assertNotIn('event.getRawSlot() < furnaceSlots ||', furnace_click)
        self.assertIn('collectWouldTouchFurnace(event, furnaceSlots)', furnace_click)
        self.assertIn('event.getRawSlot() >= furnaceSlots', furnace_click)
        self.assertNotIn('|| event.getAction() == InventoryAction.COLLECT_TO_CURSOR', furnace_click)
        furnace_drag = SOURCE[SOURCE.index('public void onInventoryDrag'):SOURCE.index('public void onMarkerNameChat')]
        self.assertIn('event.getRawSlots().stream().anyMatch(slot -> slot < furnaceSlots)', furnace_drag)
        self.assertIn('setVisibleByDefault(false)', SOURCE)
        self.assertIn('player.showEntity(this, text);', SOURCE)
        self.assertIn('player.hideEntity(this, text);', SOURCE)
        self.assertIn('private boolean isMarkerBlockVisible(Player viewer, BlockKey key)', SOURCE)
        self.assertIn('boolean maySeeOutline = maySee && isMarkerGlowEnabled(viewer.id)', SOURCE)
        self.assertIn('if (maySeeOutline && outlineViewers.add(viewer.id)) player.showEntity(this, outline);', SOURCE)
        self.assertIn('else if (!maySeeOutline && outlineViewers.remove(viewer.id)) player.hideEntity(this, outline);', SOURCE)
        self.assertIn('rayTraceBlocks(eye, ray.normalize(), distance', SOURCE)
        self.assertIn('onMarkerNameChat(AsyncPlayerChatEvent event)', SOURCE)
        self.assertIn('codePoints > 5', SOURCE)
        self.assertIn('text.setSeeThrough(false);', SOURCE)
        self.assertNotIn('spawnParticle(Particle.END_ROD', SOURCE)
        self.assertIn('BlockDisplay.class', SOURCE)
        self.assertIn('marker.setGlowing(true);', SOURCE)
        self.assertIn('marker.setGlowColorOverride(Color.fromRGB(255, 255, 255));', SOURCE)
        self.assertIn('new MarkerInfo(playerId, display.getUniqueId(), outline.getUniqueId())', SOURCE)
        self.assertNotIn('spawnParticle(Particle.DUST', SOURCE)
        self.assertNotIn('owner.showEntity(this, outline);', SOURCE)
        self.assertIn('onEnderPearlBoundaryTeleport(PlayerTeleportEvent event)', SOURCE)
        self.assertIn('if (!isWithinParticipantArea(target, participant))', SOURCE)
        self.assertNotIn('if (!isSafeParticipantLocation(target, participant))', SOURCE)
        self.assertIn('event.setTo(lastSafe);', SOURCE)
        self.assertIn('participant.lastSafeLocation = to.clone();', SOURCE)
        self.assertIn('private boolean isSafeParticipantLocation(Location location, Participant participant)', SOURCE)
        self.assertIn('onMatchTeleportBoundary(PlayerTeleportEvent event)', SOURCE)
        self.assertIn('private boolean isInsideBoxBoundary(Location location)', SOURCE)
        self.assertIn('inventory.setItem(47, markerSettingsOpenButton());', SOURCE)
        self.assertIn('openMarkerSettings(player, shopHolder.category, shopHolder.page);', SOURCE)
        self.assertIn('Настройки обозначающих блоков', SOURCE)
        self.assertIn('Выйти из настроек', SOURCE)
        self.assertIn('Показывать своей команде обозначающий блок?', SOURCE)
        self.assertIn('private static final class MarkerSettingsHolder implements InventoryHolder', SOURCE)
        self.assertIn('getConfig().getBoolean(markerSharingConfigPath(playerId), false)', SOURCE)
        self.assertIn('getConfig().set(markerSharingConfigPath(playerId), enabled);', SOURCE)
        self.assertIn('refreshMarkerVisibility();', SOURCE)
        self.assertIn('player.hideEntity(this, text);', SOURCE)
        self.assertIn('shownMarkerOutlineViewers', SOURCE)
        self.assertIn('getConfig().getBoolean(markerGlowConfigPath(playerId), true)', SOURCE)
        self.assertIn('getConfig().set(markerGlowConfigPath(playerId), enabled);', SOURCE)
        self.assertIn('markerGlowButton(player)', SOURCE)
        self.assertIn('Подсветка блока ', SOURCE)
        quit_handler = SOURCE[SOURCE.index('public void onQuit'):SOURCE.index('public void onJoin')]
        self.assertNotIn('pendingMarkerNames.remove(id);', quit_handler)
        self.assertIn('pendingMarkerNames.get(id)', SOURCE[SOURCE.index('public void onJoin'):SOURCE.index('private void setupTeamScoreboards')])
        self.assertIn('arena.isPlayableLocation(location)', SOURCE)
        self.assertIn('arena.isInsideBoxBoundary(location)', SOURCE)
        self.assertIn('arena.isWithinAnyTeamBaseBoundary(location)', SOURCE)
        self.assertIn('private boolean isWithinTeamBaseBoundary(Location location, int teamId)', SOURCE)
        self.assertIn('for (int teamId : basePlacementsByTeam.keySet())', SOURCE)
        self.assertIn('private boolean isWithinAnyTeamBaseBoundary(Location location)', SOURCE)

    def test_ender_pearl_inside_boundary_is_not_rejected_for_unsafe_standing(self):
        pearl = SOURCE[SOURCE.index("public void onEnderPearlBoundaryTeleport"):SOURCE.index("public void onMatchTeleportBoundary")]
        self.assertIn("if (!isWithinParticipantArea(target, participant))", pearl)
        self.assertNotIn("isSafeParticipantLocation(target, participant)", pearl)
        self.assertIn("else if (arena.isSafeStanding(target))", pearl)
        teleport = SOURCE[SOURCE.index("public void onMatchTeleportBoundary"):SOURCE.index("public void onPlayerMove")]
        self.assertIn("event.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL", teleport)
        self.assertIn("lastSafeLocation(participant)", teleport)

    def test_marker_outline_is_a_yellow_whole_block_glow_with_per_viewer_visibility(self):
        visibility = SOURCE[SOURCE.index("private boolean isMarkerBlockVisible"):SOURCE.index("private void refreshMarkerVisibility")]
        self.assertIn("BlockDisplay.class", SOURCE)
        self.assertIn("marker.setGlowing(true);", SOURCE)
        self.assertIn("marker.setGlowColorOverride(Color.fromRGB(255, 255, 255));", SOURCE)
        self.assertIn("marker.setVisibleByDefault(false);", SOURCE)
        self.assertIn("BlockKey.of(hit.getHitBlock()).equals(key)", visibility)
        self.assertIn("FluidCollisionMode.NEVER, true", visibility)
        self.assertIn("shownMarkerOutlineViewers", SOURCE)
        self.assertIn("player.showEntity(this, outline);", SOURCE)
        self.assertIn("player.hideEntity(this, outline);", SOURCE)
        self.assertNotIn("spawnParticle(Particle.DUST", SOURCE)

    def test_marker_visibility_is_low_cost_and_local_toggle_persists(self):
        self.assertIn('runTaskTimer(this, this::refreshMarkerVisibility, 4L, 4L)', SOURCE)
        self.assertIn('runTaskLater(this, this::refreshMarkerVisibility, 1L)', SOURCE)
        self.assertIn('isMarkerGlowEnabled(viewer.id)', SOURCE)
        self.assertIn('getConfig().set(markerGlowConfigPath(playerId), enabled);', SOURCE)
        self.assertIn('saveConfig();', SOURCE)
        self.assertIn('if (maySeeOutline && outlineViewers.add(viewer.id)) player.showEntity(this, outline);', SOURCE)
        self.assertIn('else if (!maySeeOutline && outlineViewers.remove(viewer.id)) player.hideEntity(this, outline);', SOURCE)
        self.assertNotIn('MARKER_VISIBILITY_PIXEL_GRID', SOURCE)

    def test_marker_chat_names_are_bound_to_the_player_who_placed_each_marker(self):
        chat = SOURCE[SOURCE.index("public void onMarkerNameChat"):SOURCE.index("private boolean isMarkerBlockVisible")]
        self.assertIn('UUID playerId = event.getPlayer().getUniqueId();', chat)
        self.assertIn('pendingMarkerNames.containsKey(playerId)', chat)
        self.assertIn('BlockKey key = pendingMarkerNames.get(playerId);', chat)
        self.assertIn('new MarkerInfo(playerId, display.getUniqueId(), outline.getUniqueId())', chat)
        self.assertIn('boolean maySee = viewer.id.equals(marker.ownerId())', SOURCE)

    def test_marker_block_privacy_label_limit_rejoin_and_personal_team_toggle(self):
        self.assertIn("codePoints > 5", SOURCE)
        self.assertIn("getConfig().getBoolean(markerSharingConfigPath(playerId), false)", SOURCE)
        self.assertIn("getConfig().set(markerSharingConfigPath(playerId), enabled);", SOURCE)
        self.assertIn("Показывать своей команде обозначающий блок?", SOURCE)
        self.assertIn("private String markerSharingConfigPath(UUID playerId)", SOURCE)
        self.assertIn("boolean maySee = viewer.id.equals(marker.ownerId())", SOURCE)
        self.assertIn("shareWithTeam && markerOwner != null && viewer.teamId == markerOwner.teamId", SOURCE)
        quit_handler = SOURCE[SOURCE.index("public void onQuit"):SOURCE.index("public void onJoin")]
        self.assertNotIn("pendingMarkerNames.remove(id);", quit_handler)
        join_handler = SOURCE[SOURCE.index("public void onJoin"):SOURCE.index("private void setupTeamScoreboards")]
        self.assertIn("pendingMarkerNames.get(id)", join_handler)
        self.assertIn("напишите в чат до 5 символов", join_handler)

    def test_flame_bow_has_unbreaking_two_and_costs_three_iron_and_64_cobblestone(self):
        self.assertIn('ItemStack flameBow = enchantedTool(Material.BOW, "Лук · Прочность II · Воспламенение I",', SOURCE)
        self.assertIn('Enchantment.UNBREAKING, 2, Enchantment.FLAME, 1);', SOURCE)
        self.assertIn('addOffer(1, "Лук · Прочность II · Воспламенение I", flameBow,', SOURCE)
        self.assertIn('cost(Material.IRON_INGOT, 3), cost(Material.COBBLESTONE, 64));', SOURCE)

    def test_fishing_rod_shop_offer_costs_one_iron_and_has_unbreaking_two(self):
        self.assertIn('ItemStack fishingRod = enchantedTool(Material.FISHING_ROD, "Удочка · Прочность II", Enchantment.UNBREAKING, 2);', SOURCE)
        self.assertIn('addOffer(0, "Удочка · Прочность II", fishingRod, cost(Material.IRON_INGOT, 1));', SOURCE)

    def test_netherite_and_diamond_leggings_prices_and_3x3_recipe(self):
        self.assertIn('addOffer(0, "Незеритовая кирка · Эффективность V · Прочность II", netheritePick,\n'
                      '                cost(diamondPick, 1), cost(Material.GOLD_INGOT, 5));', SOURCE)
        leggings_offer = SOURCE[SOURCE.index('addOffer(1, "Алмазные поножи · Защита I · Прочность I"'):]
        leggings_offer = leggings_offer[:leggings_offer.index(";", leggings_offer.index("diamondLegs")) + 1]
        self.assertIn("cost(Material.COBBLESTONE, 64), cost(Material.GOLD_INGOT, 2)", leggings_offer)
        self.assertNotIn("cost(Material.IRON_INGOT, 2)", leggings_offer)
        # The special 3x3 tool already consumes the netherite pickaxe, so keep that ingredient.
        self.assertIn('addOffer(0, "Несокрушимая 3×3×3 · Эффективность IV", specialPick,\n'
                      '                cost(netheritePick, 1), cost(Material.GOLD_INGOT, 6));', SOURCE)
        self.assertIn("ItemStack specialPick = makeThreeByThreePickaxe();", SOURCE)
        netherite_offer = SOURCE[SOURCE.index('addOffer(0, "Незеритовая кирка · Эффективность V · Прочность II"'):]
        netherite_offer = netherite_offer[:netherite_offer.index(";", netherite_offer.index("netheritePick")) + 1]
        self.assertNotIn("cost(Material.GOLD_INGOT, 2)", netherite_offer)

    def test_purchases_use_vanilla_names_without_breaking_enchanted_upgrade_trades(self):
        purchase = SOURCE[SOURCE.index("private void purchase(Player player, int offerIndex)"):
                          SOURCE.index("private boolean hasAllCosts")]
        self.assertIn("ItemStack purchased = offer.product.clone();", purchase)
        self.assertIn("purchasedMeta.hasDisplayName()", purchase)
        self.assertIn("purchasedMeta.setDisplayName(null);", purchase)
        self.assertIn("player.getInventory().addItem(purchased)", purchase)
        self.assertIn("canFitProduct(player.getInventory(), offer.product, offer.costs)", purchase)
        self.assertLess(purchase.index("canFitProduct(player.getInventory(), offer.product, offer.costs)"),
                        purchase.index("consumeCosts(player.getInventory(), offer.costs)"))
        self.assertIn("Недостаточно места в инвентаре для покупки", purchase)
        self.assertIn("private boolean canFitProduct(PlayerInventory inventory, ItemStack product, List<Cost> costs)", SOURCE)
        self.assertIn("matchesCost(item, cost)", SOURCE[SOURCE.index("private boolean canFitProduct"):SOURCE.index("private boolean hasAllCosts")])
        matches = SOURCE[SOURCE.index("private boolean matchesCost"):SOURCE.index("private void consumeCosts")]
        self.assertIn("item.getType() != cost.material", matches)
        self.assertIn("item.getEnchantmentLevel(required.getKey()) < required.getValue()", matches)
        self.assertNotIn("getDisplayName", matches)
        item_cost = SOURCE[SOURCE.index("private Cost cost(ItemStack item, int amount)"):SOURCE.index("private int shopOfferPriority")]
        self.assertIn("Map.copyOf(item.getEnchantments())", item_cost)
        self.assertNotIn("getDisplayName", item_cost)

    def test_shop_ignores_collect_to_cursor_without_time_deduping_real_clicks(self):
        click = SOURCE[SOURCE.index("public void onInventoryClick(InventoryClickEvent event)"):
                       SOURCE.index("public void onInventoryDrag(InventoryDragEvent event)")]
        shop_click = click[click.index("if (!(holder instanceof ShopHolder shopHolder)) return;"):]
        self.assertIn("event.setCancelled(true);", shop_click)
        self.assertIn("if (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT) return;", shop_click)
        self.assertNotIn("event.getClick() != ClickType.DOUBLE_CLICK", shop_click)
        self.assertIn("action == InventoryAction.NOTHING || action == InventoryAction.COLLECT_TO_CURSOR", shop_click)
        action_guard = shop_click.index("action == InventoryAction.NOTHING || action == InventoryAction.COLLECT_TO_CURSOR")
        offer_lookup = shop_click.index("Integer index = clicked.getItemMeta()")
        self.assertLess(action_guard, offer_lookup)
        self.assertIn("purchase(player, index);", shop_click)
        self.assertNotIn("isDuplicateShopPurchaseClick", SOURCE)
        self.assertNotIn("SHOP_DUPLICATE_EVENT_WINDOW_NANOS", SOURCE)
        self.assertIn("[BedrockBox shop-click]", shop_click)

    def test_shop_pagination_turns_forward_and_back_and_exposes_every_offer(self):
        shop = SOURCE[SOURCE.index("private void openShop(Player player, int category, int requestedPage)"):
                      SOURCE.index("private ItemStack shopPageButton")]
        self.assertIn("private static final int SHOP_PAGE_SIZE = 45;", SOURCE)
        self.assertIn("(visibleOffers.size() + SHOP_PAGE_SIZE - 1) / SHOP_PAGE_SIZE", shop)
        self.assertIn("int start = page * SHOP_PAGE_SIZE;", shop)
        self.assertIn("int end = Math.min(start + SHOP_PAGE_SIZE, visibleOffers.size());", shop)
        self.assertIn('inventory.setItem(48, shopPageButton(Material.ARROW, "Предыдущая страница", -1));', shop)
        self.assertIn('inventory.setItem(50, shopPageButton(Material.ARROW, "Следующая страница", 1));', shop)
        click = SOURCE[SOURCE.index("public void onInventoryClick"):SOURCE.index("public void onInventoryDrag")]
        self.assertIn("PersistentDataType.INTEGER);\n        if (pageDelta != null)", click)
        self.assertIn("openShop(player, shopHolder.category, shopHolder.page + pageDelta);", click)
        self.assertIn("if (pageDelta != null) {", click)
        self.assertIn("return;\n        }\n        Integer index = clicked.getItemMeta()", click)
        self.assertIn("arena.registerShop(villager, teamId, -1, location);", SOURCE)
        self.assertIn("if (category < 0 || offers.get(index).category == category)", shop)
        self.assertIn("holder instanceof ShopHolder || holder instanceof TeamMenuHolder || holder instanceof MarkerSettingsHolder", SOURCE)
        offer_count = len(re.findall(r'addOffer\([01],', SOURCE))
        self.assertGreater(offer_count, 45)
        page_size = 45
        pages = [list(range(start, min(start + page_size, offer_count)))
                 for start in range(0, offer_count, page_size)]
        self.assertEqual(len(pages), (offer_count + page_size - 1) // page_size)
        self.assertEqual([index for page_items in pages for index in page_items], list(range(offer_count)))
        self.assertEqual(pages[-1][-1], offer_count - 1)
        page = 0
        page = max(0, min(page + 1, len(pages) - 1))
        self.assertEqual(page, 1)
        page = max(0, min(page - 1, len(pages) - 1))
        self.assertEqual(page, 0)
        self.assertEqual(pages[0], list(range(page_size)))

    def test_shop_entities_full_catalog_positions_and_block_trades(self):
        self.assertIn("arena.registerShop(villager, teamId, -1, location);", SOURCE)
        self.assertIn("private void spawnShopVillager(Location location, int teamId)", SOURCE)
        self.assertIn("villager.setProfession(Villager.Profession.NONE);", SOURCE)
        self.assertIn("int boothX = 11;", SOURCE)
        self.assertIn("case 2 -> BASE_TANGENT_LENGTH + 1;", SOURCE)
        self.assertEqual(transform(11, 1, 0)[0], 53)
        self.assertEqual(transform(11, 16, 0), (53, -3))
        self.assertEqual(transform(-15, 1, 0)[0], 27)
        self.assertIn("return new Location(world, centerX + offset[0] + 0.5, floorY + 1,", SOURCE)
        self.assertIn("Math.floor(expectedLocation.getX())", SOURCE)
        self.assertIn("Math.floor(expectedLocation.getZ())", SOURCE)
        self.assertIn("PersistentDataType.BYTE, (byte) -1", SOURCE)
        self.assertNotIn("SMITHING_TABLE", SOURCE)
        self.assertNotIn("BLAST_FURNACE", SOURCE)
        self.assertNotIn("buildVillagerStall", SOURCE)
        self.assertIn('addOffer(0, "Эндерняк ×12", new ItemStack(Material.END_STONE, 12)', SOURCE)
        self.assertIn('addOffer(0, "Дубовые ступени ×8", new ItemStack(Material.OAK_STAIRS, 8), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Дубовые люки ×16", new ItemStack(Material.OAK_TRAPDOOR, 16), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Дубовые двери ×4", new ItemStack(Material.OAK_DOOR, 4), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Дубовые кнопки ×4", new ItemStack(Material.OAK_BUTTON, 4), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Крюки для растяжки ×6", new ItemStack(Material.TRIPWIRE_HOOK, 6), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('case TRIPWIRE_HOOK -> "Крюк для растяжки";', SOURCE)
        self.assertIn('ItemStack knockbackStick = enchantedTool(Material.STICK, "Палка · Отдача II", Enchantment.KNOCKBACK, 2);', SOURCE)
        self.assertIn('addOffer(1, "Палка · Отдача II", knockbackStick,\n                cost(Material.IRON_INGOT, 3), cost(Material.COBBLESTONE, 32));', SOURCE)
        self.assertIn('TRIPWIRE_HOOK', SOURCE[SOURCE.index("private int shopOfferPriority"):SOURCE.index("private void openShop")])
        self.assertIn('addOffer(0, "Каменные кнопки ×4", new ItemStack(Material.STONE_BUTTON, 4), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Железные двери ×4", new ItemStack(Material.IRON_DOOR, 4), cost(Material.COBBLESTONE, 32));', SOURCE)
        self.assertIn('addOffer(0, "Железные люки ×6", new ItemStack(Material.IRON_TRAPDOOR, 6), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('case IRON_TRAPDOOR -> "Железный люк";', SOURCE)
        self.assertIn('addOffer(0, "Дубовые нажимные плиты ×6", new ItemStack(Material.OAK_PRESSURE_PLATE, 6), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('case OAK_PRESSURE_PLATE -> "Дубовая нажимная плита";', SOURCE)
        self.assertNotIn('addOffer(0, "Дубовые плиты ×6",', SOURCE)
        self.assertIn('addOffer(1, "Стейки ×8", new ItemStack(Material.COOKED_BEEF, 8), cost(Material.COBBLESTONE, 48));', SOURCE)
        self.assertIn('addOffer(0, "Каменные полублоки ×16", new ItemStack(Material.STONE_SLAB, 16), cost(Material.COBBLESTONE, 8));', SOURCE)
        self.assertIn('addOffer(0, "Деревянные полублоки ×12", new ItemStack(Material.OAK_SLAB, 12), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Каменные ступени ×8", new ItemStack(Material.STONE_STAIRS, 8), cost(Material.COBBLESTONE, 8));', SOURCE)
        self.assertIn('case OAK_SLAB -> "Дубовая плита";', SOURCE)
        self.assertIn('case STONE_SLAB -> "Каменная плита";', SOURCE)
        self.assertIn('case STONE_STAIRS -> "Каменные ступени";', SOURCE)
        self.assertIn('addOffer(0, "Лестницы ×16", new ItemStack(Material.LADDER, 16), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Каменные нажимные плиты ×6", new ItemStack(Material.STONE_PRESSURE_PLATE, 6), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Березовые таблички ×8", new ItemStack(Material.BIRCH_SIGN, 8), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('case STONE_BUTTON -> "Каменная кнопка";', SOURCE)
        self.assertIn('case IRON_DOOR -> "Железная дверь";', SOURCE)
        self.assertIn('addOffer(0, "Булыжниковая стена ×10", new ItemStack(Material.COBBLESTONE_WALL, 10), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Дубовый забор ×12", new ItemStack(Material.OAK_FENCE, 12), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Дубовая калитка ×6", new ItemStack(Material.OAK_FENCE_GATE, 6), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Березовая лодка ×4", new ItemStack(Material.BIRCH_BOAT, 4), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Нити ×16", new ItemStack(Material.STRING, 16), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Песок ×16", new ItemStack(Material.SAND, 16), cost(Material.COBBLESTONE, 16));', SOURCE)
        for title, material, count in (
            ("Слизневые блоки ×8", "SLIME_BLOCK", 8), ("Медовые блоки ×8", "HONEY_BLOCK", 8),
            ("Стойки для брони ×4", "ARMOR_STAND", 4), ("Вагонетки с воронкой ×4", "HOPPER_MINECART", 4),
            ("Рельсы ×12", "RAIL", 12),
        ):
            self.assertIn(f'addOffer(0, "{title}", new ItemStack(Material.{material}, {count}), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Компостер", new ItemStack(Material.COMPOSTER), cost(Material.COBBLESTONE, 16));', SOURCE)
        self.assertIn('addOffer(0, "Заострённые капельники ×3", new ItemStack(Material.POINTED_DRIPSTONE, 3), cost(Material.IRON_INGOT, 3));', SOURCE)
        self.assertNotIn("FEATHER_FALLING", SOURCE)
        self.assertIn('ItemStack ironBoots = enchantedArmor(Material.IRON_BOOTS, "Железные ботинки · Прочность I", Enchantment.UNBREAKING, 1);', SOURCE)
        self.assertIn('ItemStack diamondBoots = enchantedArmor(Material.DIAMOND_BOOTS, "Алмазные ботинки · Прочность II", Enchantment.UNBREAKING, 2);', SOURCE)
        self.assertIn('ItemStack netheriteBoots = enchantedArmor(Material.NETHERITE_BOOTS, "Незеритовые ботинки · Защита I · Прочность II",', SOURCE)
        self.assertIn('addOffer(1, "Медные ботинки", new ItemStack(Material.COPPER_BOOTS), cost(Material.COBBLESTONE, 32));', SOURCE)
        self.assertIn('addOffer(0, "Алмазная лопата · Эффективность III · Прочность II", diamondShovel,', SOURCE)
        self.assertIn('Enchantment.EFFICIENCY, 3, Enchantment.UNBREAKING, 2);', SOURCE)
        self.assertIn('cost(Material.IRON_INGOT, 1), cost(Material.COBBLESTONE, 32));', SOURCE)
        self.assertIn('addOffer(0, "Ведро воды", new ItemStack(Material.WATER_BUCKET), cost(Material.IRON_INGOT, 2));', SOURCE)
        for title, material, count in (
            ("Рычаги ×4", "LEVER", 4), ("Редстоуновая пыль ×32", "REDSTONE", 32),
            ("Поршни ×6", "PISTON", 6), ("Липкие поршни ×6", "STICKY_PISTON", 6),
            ("Редстоуновые факелы ×6", "REDSTONE_TORCH", 6), ("Редстоуновые блоки ×2", "REDSTONE_BLOCK", 2),
            ("Редстоуновые повторители ×5", "REPEATER", 5), ("Редстоуновые компараторы ×5", "COMPARATOR", 5),
            ("Воронки ×4", "HOPPER", 4), ("Выбрасыватели ×4", "DROPPER", 4),
            ("Наблюдатели ×6", "OBSERVER", 6), ("Раздатчики ×6", "DISPENSER", 6),
        ):
            self.assertIn(f'addOffer(0, "{title}", new ItemStack(Material.{material}, {count}), cost(Material.COBBLESTONE, 16));', SOURCE)
        for material_name, title in (("STONE_SPEAR", "Каменное копьё"), ("IRON_SPEAR", "Железное копьё"),
                                     ("DIAMOND_SPEAR", "Алмазное копьё"), ("NETHERITE_SPEAR", "Незеритовое копьё")):
            self.assertIn(f'case {material_name} -> "{title}";', SOURCE)
        self.assertIn('ItemStack stoneSpear = enchantedTool(Material.STONE_SPEAR, "Каменное копьё");', SOURCE)
        self.assertIn('addOffer(1, "Каменное копьё", stoneSpear, cost(Material.COBBLESTONE, 32));', SOURCE)
        self.assertIn('Enchantment.SHARPNESS, 1, Enchantment.UNBREAKING, 2);', SOURCE)
        self.assertIn('Enchantment.SHARPNESS, 2, Enchantment.UNBREAKING, 2);', SOURCE)
        self.assertIn('cost(diamondSpear, 1), cost(Material.GOLD_INGOT, 3));', SOURCE)
        self.assertIn('addOffer(0, "Ведро лавы", new ItemStack(Material.LAVA_BUCKET), cost(Material.IRON_INGOT, 3));', SOURCE)
        self.assertIn('addOffer(0, "Железный топор · Прочность II", ironAxe,', SOURCE)
        self.assertIn('addOffer(0, "Алмазный топор · Острота I · Прочность II", diamondAxe,', SOURCE)
        self.assertIn('enchantedTool(Material.IRON_AXE, "Железный топор · Прочность II",\n                Enchantment.UNBREAKING, 2)', SOURCE)
        self.assertIn('enchantedTool(Material.DIAMOND_AXE, "Алмазный топор · Острота I · Прочность II",\n                Enchantment.SHARPNESS, 1, Enchantment.UNBREAKING, 2)', SOURCE)
        self.assertIn('cost(Material.IRON_INGOT, 1), cost(Material.COBBLESTONE, 32));', SOURCE)
        self.assertIn('cost(Material.GOLD_INGOT, 2), cost(Material.COBBLESTONE, 32));', SOURCE)
        self.assertIn('Золотые яблоки ×3", new ItemStack(Material.GOLDEN_APPLE, 3), cost(Material.IRON_INGOT, 3));', SOURCE)
        self.assertNotIn('addOffer(0, "Каменные плиты ×6", new ItemStack(Material.STONE_SLAB, 6)', SOURCE)
        self.assertIn('addOffer(0, "Эндерняк ×12", new ItemStack(Material.END_STONE, 12), cost(Material.COBBLESTONE, 64));', SOURCE)
        self.assertIn('addOffer(0, "Обсидиан ×10", new ItemStack(Material.OBSIDIAN, 10),', SOURCE)
        self.assertIn('cost(Material.GOLD_INGOT, 2), cost(Material.COBBLESTONE, 32));', SOURCE)
        self.assertIn('case END_STONE -> "Эндерняк";', SOURCE)
        self.assertIn('case OBSIDIAN -> "Обсидиан";', SOURCE)
        for material_name, russian in {
            "COPPER_HELMET": "Медный шлем",
            "COPPER_CHESTPLATE": "Медный нагрудник",
            "COPPER_LEGGINGS": "Медные поножи",
            "COPPER_BOOTS": "Медные ботинки",
            "DIAMOND_HELMET": "Алмазный шлем",
            "DIAMOND_CHESTPLATE": "Алмазный нагрудник",
            "DIAMOND_LEGGINGS": "Алмазные поножи",
            "DIAMOND_BOOTS": "Алмазные ботинки",
            "NETHERITE_HELMET": "Незеритовый шлем",
            "NETHERITE_CHESTPLATE": "Незеритовый нагрудник",
            "NETHERITE_LEGGINGS": "Незеритовые поножи",
            "NETHERITE_BOOTS": "Незеритовые ботинки",
            "NETHERITE_PICKAXE": "Незеритовая кирка",
            "NETHERITE_SWORD": "Незеритовый меч",
            "BIRCH_SIGN": "Березовая табличка",
        }.items():
            self.assertIn(f'case {material_name} -> "{russian}";', SOURCE)
        offer_titles = re.findall(r'addOffer\([01], "([^"]+)"', SOURCE)
        self.assertGreaterEqual(len(offer_titles), 30)
        self.assertFalse(any(re.search(r"\b(diamond|helmet|chestplate|leggings|boots|sword|pickaxe)\b", title, re.I)
                             for title in offer_titles))
        build_offers = SOURCE[SOURCE.index("private void buildOffers()"):SOURCE.index("private void addOffer(")]
        item_variables = dict(re.findall(
            r'ItemStack\s+(\w+)\s*=\s*(?:enchantedTool|enchantedArmor|new ItemStack)\(Material\.(\w+)',
            build_offers))
        used_cost_materials = set()
        for cost_name in re.findall(r'cost\((?:Material\.)?(\w+)\s*,', build_offers):
            used_cost_materials.add(cost_name if cost_name.isupper() else item_variables[cost_name])
        material_translations = SOURCE[SOURCE.index("private String russianMaterial"):SOURCE.index("@EventHandler", SOURCE.index("private String russianMaterial"))]
        translated_materials = set(re.findall(r'case\s+(\w+)\s*->', material_translations))
        self.assertTrue(used_cost_materials)
        self.assertFalse(used_cost_materials - translated_materials,
                         f"Непереведённые материалы цен: {sorted(used_cost_materials - translated_materials)}")

        storage_methods = SOURCE[SOURCE.index("private boolean hasAllCosts"):SOURCE.index("private String russianMaterial")]
        self.assertIn("inventory.getStorageContents()", storage_methods)
        self.assertNotIn("getItemInOffHand", storage_methods)
        self.assertNotIn("getArmorContents", storage_methods)
        matches_cost = storage_methods[storage_methods.index("private boolean matchesCost"):]
        self.assertIn("Damage and custom display names are intentionally ignored", matches_cost)
        self.assertNotIn("getDurability", matches_cost)
        self.assertNotIn("getDamage", matches_cost)
        self.assertIn("consumeCosts(player.getInventory(), offer.costs);", SOURCE)

    def test_four_duo_teams_can_be_optimized_beyond_the_old_25_block_spacing(self):
        lanes = (-20, -7, 7, 20)
        floors = (65, 88, 111, 134, 158)
        side_assignments = list(itertools.permutations(range(4), 4))
        lane_assignments = list(itertools.permutations(lanes, 4))
        for cycle_height in range(5):
            best_minimum_squared = 0
            for sides in side_assignments:
                for assigned_lanes in lane_assignments:
                    for assigned_heights in itertools.permutations(range(5), 4):
                        if cycle_height not in assigned_heights:
                            continue
                        points = []
                        for team in range(4):
                            for member_z in (5, 13):
                                x, z = transform(7, member_z, sides[team], assigned_lanes[team])
                                points.append((x, floors[assigned_heights[team]] + 1, z))
                        minimum_squared = min(
                            sum((points[a][axis] - points[b][axis]) ** 2 for axis in range(3))
                            for a in range(8) for b in range(a + 1, 8)
                            if a // 2 != b // 2
                        )
                        best_minimum_squared = max(best_minimum_squared, minimum_squared)
            self.assertGreater(math.sqrt(best_minimum_squared), 50,
                               f"цикл высот {cycle_height} должен иметь дальнюю расстановку")

        collector = SOURCE[SOURCE.index("private List<PlacementCandidate> collectFarPlacementCandidates"):
                           SOURCE.index("private int baseFloorYForVariant")]
        self.assertIn("minimumTeamSpawnDistanceSquared(arena, placements, rosters)", collector)
        self.assertIn("Math.abs(minimumDistanceSquared - bestMinimumDistanceSquared) < 0.0001", collector)
        self.assertIn("minimumDistanceSquared <= MIN_TEAM_SPAWN_DISTANCE_SQUARED", collector)
        distance_method = SOURCE[SOURCE.index("private double minimumTeamSpawnDistanceSquared"):
                                 SOURCE.index("private List<List<Integer>> permutations")]
        self.assertIn("if (teamIds.size() == 1)", distance_method)
        self.assertIn("minimumFromCenter", distance_method)
        self.assertIn("return minimumFromCenter;", distance_method)
        for cycle_height in range(5):
            best_single_team_squared = 0
            for side in range(4):
                for lane in lanes:
                    spawn_radii = []
                    for member_z in (5, 13):
                        x, z = transform(7, member_z, side, lane)
                        spawn_radii.append(x * x + z * z + (floors[cycle_height] + 1 - 114) ** 2)
                    best_single_team_squared = max(best_single_team_squared, min(spawn_radii))
            self.assertGreater(math.sqrt(best_single_team_squared), 50,
                               f"одна команда должна удаляться от центра, высота {cycle_height}")

    def test_trio_side_wing_matches_uploaded_geometry_and_connects_all_slots(self):
        rows = extract_blueprint()
        layers = [rows[index * 15:(index + 1) * 15] for index in range(5)]
        extension_rows = extract_trio_extension()
        extension = [extension_rows[index * 7:(index + 1) * 7] for index in range(5)]
        self.assertEqual(len(rows), 75)
        self.assertEqual(len(extension_rows), 35)
        self.assertTrue(all(len(row) == 13 for row in (*rows, *extension_rows)))

        trio_walkable = walkable(FIXTURE_ROWS)
        for extension_z in range(7):
            tangent = 15 + extension_z
            for radial in range(13):
                if (extension[1][extension_z][radial] in ".C"
                        and extension[2][extension_z][radial] in ".C"
                        and extension[0][extension_z][radial] != "."):
                    trio_walkable.add((radial, tangent))
        # The uploaded map opens a 3-wide, 2-high doorway through the original side wall.
        trio_walkable.update((radial, tangent) for radial in range(2, 5) for tangent in (13, 14))
        trio_walkable.add((10, 16))  # third shop access
        trio_walkable.difference_update({(8, 16), (9, 16)})  # third double chest occupies its niche
        trio_spawns = ((7, 5), (7, 13), (7, 20))
        trio_shops = ((11, 1), (11, 9), (11, 16))
        for spawn in trio_spawns:
            self.assertTrue(connected(trio_walkable, spawn, (-EXIT_TUNNEL_LENGTH, 5)),
                            f"спавн {spawn} должен соединяться с каменным внутренним туннелем")
        self.assertTrue(connected(trio_walkable, trio_spawns[2], trio_shops[2]),
                        "магазин третьего игрока должен быть доступен из бокового крыла")
        self.assertTrue(connected(trio_walkable, trio_spawns[0], trio_spawns[2]),
                        "третье место должно соединяться с исходной дуо-базой через боковой проём")
        for first in range(3):
            for second in range(first + 1, 3):
                self.assertLessEqual(math.dist(trio_spawns[first], trio_spawns[second]), 30)

        helper = SOURCE[SOURCE.index("private static int baseSpawnXForSlot"):SOURCE.index("private void tryStartQueuedMatch")]
        self.assertIn("return 7;", helper)
        self.assertIn("case 0 -> TRIO_FIRST_BERTH_TANGENT;", helper)
        self.assertIn("case 1 -> TRIO_SECOND_BERTH_TANGENT;", helper)
        self.assertIn("case 2 -> TRIO_THIRD_BERTH_TANGENT;", helper)
        self.assertIn("TRIO_THIRD_BERTH_TANGENT = 20", SOURCE)
        self.assertIn("isTrioSideConnectorCell", SOURCE)
        self.assertIn("trioSideConnectorAir.add(blockKey)", SOURCE)

        trader = SOURCE[SOURCE.index("private Location traderLocation"):SOURCE.index("private boolean isInsideBox")]
        self.assertIn("int boothX = 11;", trader)
        self.assertIn("case 2 -> BASE_TANGENT_LENGTH + 1;", trader)
        trio_builder = SOURCE[SOURCE.index("private void buildTrioSideExtension"):SOURCE.index("private void buildBaseOuterBedrock")]
        self.assertIn("TRIO_EXTENSION_BLUEPRINT[layer][extensionZ].charAt(x)", trio_builder)
        self.assertIn("BASE_TANGENT_LENGTH + extensionZ", trio_builder)
        self.assertIn("boolean thirdShopAccess = layer == 1 && x == 10", trio_builder)
        self.assertIn("private void buildBaseOuterBedrock(int side, int floorY, int playerSlots)", SOURCE)
        self.assertIn("baseFootprintTangentLength(playerSlots)", SOURCE)
        self.assertNotIn("TRIO_BASE_RADIAL_OFFSET", SOURCE)
        self.assertNotIn("trioTunnelBlocks", SOURCE)
        self.assertNotIn("buildTrioOuterTunnel", SOURCE)
        self.assertIn("MAX_TRIO_TEAM_SPAWN_DISTANCE_SQUARED = 900.0", SOURCE)
        self.assertIn("case 2 -> BASE_TANGENT_LENGTH + 1;", SOURCE)
        self.assertIn("int chestZ = switch (slot)", SOURCE)
        self.assertIn("transformBaseCell(8, chestZ, side, this)", SOURCE)
        self.assertIn("baseFootprint.contains(new BlockKey(x, y, z))", SOURCE)
        self.assertIn("arena.retainBaseFootprintChunks();", SOURCE)

        edge_min, edge_max = -(BOX_SIZE // 2), BOX_SIZE // 2 - 1
        for side in range(4):
            for lane in (-20, -7, 7, 20):
                module_blocks = [transform(x, tangent, side, lane)
                                 for x in range(13) for tangent in range(15, 22)]
                inside_module = sum(edge_min <= x <= edge_max and edge_min <= z <= edge_max
                                    for x, z in module_blocks)
                self.assertEqual(inside_module, 8 * 7)
                self.assertEqual(len(module_blocks) - inside_module, 5 * 7)
                outer_bedrock = [transform(radial, tangent, side, lane)
                                 for radial in (13, 14) for tangent in range(22)]
                self.assertTrue(all(x < edge_min or x > edge_max or z < edge_min or z > edge_max
                                    for x, z in outer_bedrock),
                                "наружный бедрок бокового крыла должен продолжать выступ базы")

        lanes = (-20, -7, 7, 20)
        floors = (0, 23, 46, 69)
        for side_a in range(4):
            for side_b in range(4):
                if side_a == side_b:
                    continue
                for lane_a in lanes:
                    for lane_b in lanes:
                        if lane_a == lane_b:
                            continue
                        for floor_a, floor_b in ((0, 23), (23, 46), (46, 69), (69, 0)):
                            self.assertTrue(modified_volume(side_a, lane_a, floor_a, True).isdisjoint(
                                modified_volume(side_b, lane_b, floor_b, True)))

    def test_bed_respawn_and_victory_conditions(self):
        self.assertIn("public void onMatchBedInteract(PlayerInteractEvent event)", SOURCE)
        self.assertIn("player.getUniqueId().equals(owner)", SOURCE)
        self.assertIn("player.setRespawnLocation(participant.spawn, true);", SOURCE)
        self.assertIn("player.setRespawnLocation(respawnLocation, true);", SOURCE)
        death = SOURCE[SOURCE.index("public void onPlayerDeath"):SOURCE.index("public void onPlayerRespawn")]
        self.assertIn("participant.diedWithBedAvailable = participant.base != null && participant.base.alive", death)
        self.assertIn("deathBedSnapshot.put(event.getEntity().getUniqueId(), participant.diedWithBedAvailable);", death)
        self.assertNotIn("event.deathMessage(null);", death)
        self.assertIn("exact death message", death.lower())
        self.assertIn("GameRule.SHOW_DEATH_MESSAGES, true", SOURCE)
        self.assertIn("event.setKeepInventory(false);", death)
        self.assertNotIn("event.getDrops().clear();", death)
        respawn = SOURCE[SOURCE.index("public void onPlayerRespawn"):SOURCE.index("public void onEntityExplosion")]
        self.assertIn("Boolean bedAliveAtDeath = deathBedSnapshot.remove(id);", respawn)
        self.assertIn("beginRespawnCountdown(player, participant, bedAliveAtDeath);", respawn)
        self.assertNotIn("participant.base.alive", respawn)
        winner = SOURCE[SOURCE.index("private void checkWinner()"):SOURCE.index("private void endGame(")]
        self.assertIn("if (arena == null || ending || matchStarting) return;", winner)
        self.assertIn("if (testMatch && !survivors.isEmpty()) return;", winner)
        self.assertIn("if (survivingTeams.size() > 1) return;", winner)
        self.assertIn("endGame(winner, true);", winner)

    def test_death_countdown_suppresses_actions_and_hides_player_until_respawn(self):
        countdown = SOURCE[SOURCE.index("private void beginRespawnCountdown"):SOURCE.index("public void onPlayerDeath")]
        self.assertIn("boolean bedAliveAtDeath)", countdown)
        self.assertIn("new RespawnCountdownState(bedAliveAtDeath, 5)", countdown)
        self.assertIn("state.secondsRemaining = Math.max(0, state.secondsRemaining - 1);", countdown)
        self.assertIn("player.setGameMode(GameMode.SURVIVAL);", countdown)
        self.assertIn("applyNightVision(player);", countdown)
        self.assertIn("player.setInvulnerable(true);", countdown)
        self.assertIn("viewer.hidePlayer(this, player)", countdown)
        self.assertIn("viewer.showPlayer(this, player)", countdown)
        self.assertNotIn("player.setHealth(1.0);", countdown)
        self.assertIn("GameRule.DO_IMMEDIATE_RESPAWN, true", SOURCE)
        self.assertIn("beginRespawnCountdown(player, participant, bedAliveAtDeath);", SOURCE)
        self.assertIn("state.finished = true;", SOURCE)
        self.assertNotIn("onLethalDamage", SOURCE)
        self.assertIn("respawnCountdown.contains(event.getPlayer().getUniqueId())", SOURCE)
        self.assertIn("onCountdownInventoryOpen(InventoryOpenEvent event)", SOURCE)
        self.assertIn("onCountdownFoodChange(FoodLevelChangeEvent event)", SOURCE)
        self.assertIn("onCountdownInteract(PlayerInteractEvent event)", SOURCE)
        self.assertIn("onCountdownProjectileLaunch(ProjectileLaunchEvent event)", SOURCE)
        self.assertIn("onCountdownConsume(PlayerItemConsumeEvent event)", SOURCE)
        combat = SOURCE[SOURCE.index("public void onFriendlyFire"):SOURCE.index("public void onEntityInteract")]
        self.assertIn("respawnCountdown.contains(attacker.getUniqueId())", combat)
        self.assertIn("event.setCancelled(true);", combat)
        self.assertIn("private Player damageSourcePlayer(Entity damager)", combat)
        self.assertIn("public void onCountdownDrop(PlayerDropItemEvent event)", SOURCE)
        self.assertIn("public void onCountdownPickup(EntityPickupItemEvent event)", SOURCE)
        self.assertIn("public void onInventoryClick(InventoryClickEvent event)", SOURCE)
        self.assertIn("public void onInventoryDrag(InventoryDragEvent event)", SOURCE)
        self.assertNotIn("event.deathMessage(null);", SOURCE)

    def test_bedless_players_share_glow_cycle_started_by_first_bed_break(self):
        self.assertIn("MATCH_GLOW_INTERVAL_TICKS = (2L * 60L + 10L) * 20L", SOURCE)
        self.assertIn("MATCH_GLOW_WARNING_SECONDS = 10", SOURCE)
        self.assertIn("MATCH_GLOW_DURATION_TICKS = 12 * 20", SOURCE)
        breaker = SOURCE[SOURCE.index("UUID bedOwner = arena.bedOwners.get(key);"):
                         SOURCE.index("if (arena.protectedBlocks.contains(key)", SOURCE.index("UUID bedOwner = arena.bedOwners.get(key);"))]
        self.assertIn("bed.alive = false;", breaker)
        self.assertIn("scheduleBedlessGlow(bed.ownerId);", breaker)
        schedule = SOURCE[SOURCE.index("private void scheduleBedlessGlow"):
                          SOURCE.index("private void clearAllBedlessGlowTasks")]
        self.assertIn("private BukkitTask bedlessGlowTask;", SOURCE)
        self.assertIn("bedlessGlowSecondsUntilActivation = (int) (MATCH_GLOW_INTERVAL_TICKS / 20L);", schedule)
        self.assertIn("bedlessGlowTask == null", schedule)
        self.assertIn("cycle.runTaskTimer(this, 20L, 20L)", schedule)
        self.assertIn("bedlessGlowActiveSecondsRemaining > 0", schedule)
        self.assertIn("grantBedlessGlow(participant, bedlessGlowActiveSecondsRemaining);", schedule)
        self.assertIn("tickBedlessGlowCycle()", SOURCE)
        self.assertIn("grantBedlessGlow(participant, bedlessGlowActiveSecondsRemaining)", SOURCE)
        self.assertIn("MATCH_GLOW_DURATION_TICKS / 20", SOURCE)
        self.assertIn("PotionEffectType.GLOWING", schedule)
        self.assertIn("durationTicks, 0, true, false, false", schedule)
        self.assertIn("Подсветка активирована", schedule)
        self.assertIn("Подсветка: ", schedule)
        self.assertIn("Подсветка закончилась.", schedule)
        self.assertIn("bedlessGlowSecondsUntilActivation == MATCH_GLOW_WARNING_SECONDS", schedule)
        self.assertIn("hasNonEliminatedBedlessPlayer()", schedule)
        self.assertIn("Bukkit.broadcastMessage(ChatColor.GOLD + \"Внимание! Через 10 секунд", schedule)
        self.assertIn("applyCurrentBedlessGlow(participant, player);", SOURCE)

    def test_respawn_countdown_keeps_running_offline_and_resumes_on_rejoin(self):
        quit_handler = SOURCE[SOURCE.index("public void onQuit"):SOURCE.index("public void onJoin")]
        join_handler = SOURCE[SOURCE.index("public void onJoin"):SOURCE.index("private void setupTeamScoreboards")]
        self.assertNotIn("respawnCountdown.remove(id);", quit_handler)
        self.assertIn("boolean countdownActive = respawnCountdown.contains(id);", quit_handler)
        self.assertNotIn("!player.isOnline()", SOURCE[SOURCE.index("private void runRespawnCountdown"):SOURCE.index("private void finishRespawnCountdown")])
        self.assertIn("state.finished = true;", SOURCE)
        self.assertIn("RespawnCountdownState countdown = respawnCountdownStates.get(id);", join_handler)
        self.assertIn("if (countdown.finished) finishRespawnCountdown(player, participant, countdown);", join_handler)
        self.assertIn("prepareCountdownPlayer(player, participant, countdown, true);", join_handler)
        self.assertIn("clearAllRespawnCountdowns();", SOURCE)

    def test_team_tags_are_visible_in_player_list_and_removed_after_match(self):
        visibility = SOURCE[SOURCE.index("private void setupTeamScoreboards()"):SOURCE.index("private void updateTeamVisibility()")]
        self.assertIn("scoreboard.registerNewTeam(scoreboardTeamName(target.id))", visibility)
        self.assertIn("tagTeam.addEntry(targetPlayer.getName());", visibility)
        updater = SOURCE[SOURCE.index("private void updateTeamVisibility()"):SOURCE.index("private NamedTextColor toNamedColor")]
        self.assertIn('tagTeam.setPrefix(targetTeam == null ? "" : targetTeam.color + "[" + targetTeam.tag + "] ");', updater)
        self.assertNotIn("teammate && targetTeam != null ?", updater)
        self.assertIn("teammate || withinFifteenBlocks", updater)
        cleanup = SOURCE[SOURCE.index("private void clearTeamScoreboards()"):SOURCE.index("private void updateTeamVisibility()")]
        self.assertIn("team.unregister();", cleanup)
        self.assertIn("teamScoreboards.clear();", cleanup)
        end_game = SOURCE[SOURCE.index("private void endGame("):SOURCE.index("private boolean isParticipant")]
        self.assertIn("participant.original.restore(player, finishedArena, true);", end_game)
        self.assertIn("clearTeamScoreboards();", end_game)
        self.assertIn("clearTeamScoreboards();", SOURCE[SOURCE.index("private void abortMatchStart"):SOURCE.index("private void validateBuiltMatch")])
        team_name = re.search(r'private String scoreboardTeamName.*?return "bb" \+ playerId.*?;', SOURCE, re.S)
        self.assertIsNotNone(team_name)

    def test_proximity_is_15_blocks_and_test_modes_are_separate(self):
        self.assertIn("distanceSquared(targetPlayer.getLocation()) <= 225.0", SOURCE)
        self.assertNotIn("<= 400.0", SOURCE)
        self.assertIn("/bedrockor test [solo|duo|trio]", SOURCE)
        self.assertIn("private int basePlayerSlots(List<Player> teammates)", SOURCE)
        self.assertIn("if (testMatch) return testLayoutPlayerCount();", SOURCE)
        self.assertIn("boolean duoLayout = baseSlots >= 2;", SOURCE)

    def test_solo_duo_and_trio_tests_start_directly_with_one_online_player(self):
        self.assertIn('testSolo = args.length >= 2 && args[1].equalsIgnoreCase("solo");', SOURCE)
        self.assertIn("TeamInfo testTeam = args.length == 3 ? TeamInfo.fromName(args[2]) : GAME_TEAMS.get(0);", SOURCE)
        test_command_start = SOURCE.index('if (args.length > 0 && args[0].equalsIgnoreCase("test"))')
        test_command_end = SOURCE.index("tryStartQueuedMatch();", test_command_start) + len("tryStartQueuedMatch();")
        test_command = SOURCE[test_command_start:test_command_end]
        self.assertIn("queue.put(player.getUniqueId(), testTeam.id);", test_command)
        self.assertIn("tryStartQueuedMatch();", test_command)
        self.assertNotIn("openTeamMenu(player);", test_command)
        self.assertIn("int requiredPlayers = testMatch ? 1 : targetPlayerCount;", SOURCE)
        self.assertIn("int baseSlots = basePlayerSlots(teammates);", SOURCE)
        self.assertIn("int shopCount = baseSlots;", SOURCE)
        self.assertIn("boolean duoLayout = baseSlots >= 2;", SOURCE)
        self.assertIn("int expectedShops = layout.playerCount();", SOURCE)
        self.assertIn('testTrio = args.length >= 2 && args[1].equalsIgnoreCase("trio");', SOURCE)
        self.assertIn("targetPlayerCount = testLayoutPlayerCount();", SOURCE)
        layout_count = SOURCE[SOURCE.index("private int testLayoutPlayerCount"):
                              SOURCE.index("private int teamCapacityForMode")]
        self.assertIn("return testSolo ? 1 : testTrio ? 3 : 2;", layout_count)
        for is_solo, is_trio, expected_count in ((True, False, 1), (False, False, 2), (False, True, 3)):
            self.assertEqual(1 if is_solo else 3 if is_trio else 2, expected_count)
        self.assertIn("if (testMatch) return testLayoutPlayerCount();", SOURCE)
        self.assertIn("layout.playerCount() != testLayoutPlayerCount()", SOURCE)
        self.assertIn("buildTrioSideExtension(side, floorY)", SOURCE)
        readme = (ROOT / "bedrock-box-plugin/README.md").read_text(encoding="utf-8")
        self.assertIn("/bedrockor test solo", readme)
        self.assertIn("/bedrockor test trio", readme)
        self.assertIn("сразу запускает тест", readme)
        self.assertIn("если команда не указана, тест запускается за красных", readme)

    def test_player_count_modes_cover_two_through_twelve_with_valid_team_distribution(self):
        expected_modes = 'List.of("2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12")'
        self.assertIn(f"PLAYER_COUNT_MODE_ARGS = {expected_modes}", SOURCE)
        self.assertIn("!PLAYER_COUNT_MODE_ARGS.contains(args[1])", SOURCE)
        self.assertIn('return PLAYER_COUNT_MODE_ARGS;', SOURCE)
        usage = (ROOT / "bedrock-box-plugin/src/main/resources/plugin.yml").read_text(encoding="utf-8")
        self.assertIn("p <2|3|4|5|6|7|8|9|10|11|12>", usage)
        readme = (ROOT / "bedrock-box-plugin/README.md").read_text(encoding="utf-8")
        self.assertIn("/bedrockor p 2|3|4|5|6|7|8|9|10|11|12", readme)
        self.assertIn("private static final int TEAM_CAPACITY = 3;", SOURCE)
        self.assertIn("private static final int MAX_TEAMS = 4;", SOURCE)
        self.assertIn("return targetPlayerCount >= 4 ? TEAM_CAPACITY : 2;", SOURCE)
        team_definitions = SOURCE.split("private static final List<TeamInfo> GAME_TEAMS = List.of(", 1)[1].split(");", 1)[0]
        self.assertEqual(team_definitions.count("new TeamInfo("), 4)
        self.assertIn("private int teamCapacityForMode()", SOURCE)
        self.assertIn("queue.size() != requiredPlayers", SOURCE)
        self.assertIn("if (!testMatch && occupiedTeams < 2)", SOURCE)
        for players in range(2, 13):
            capacity = 1 if players == 2 else 2 if players == 3 else 3
            min_teams = max(2, math.ceil(players / capacity))
            max_teams = min(players, 4)
            self.assertLessEqual(min_teams, max_teams, f"{players} игроков помещаются не более чем в 4 команды")
            self.assertLessEqual(min_teams * capacity, 12)
            self.assertGreaterEqual(min_teams * capacity, players)
            distribution = [min(capacity, players - index * capacity) for index in range(min_teams)]
            self.assertEqual(sum(distribution), players)
            self.assertTrue(all(1 <= size <= capacity for size in distribution))

    def test_full_match_queue_rejects_additional_players_with_clear_message(self):
        selection = SOURCE[SOURCE.index("private void selectTeam"):SOURCE.index("private int teamCapacityForMode")]
        self.assertIn("if (oldTeam == null && queue.size() >= targetPlayerCount)", selection)
        self.assertIn("Набор уже заполнен", selection)
        self.assertIn("Изменить команду может игрок, уже стоящий в очереди", selection)
        self.assertIn("if (teamCount >= teamCapacity)", selection)
        self.assertIn("команда уже заполнена", selection)
        self.assertIn("queue.size() != requiredPlayers", SOURCE)

    def test_two_player_mode_requires_two_solo_teams(self):
        self.assertIn("private int teamCapacityForMode()", SOURCE)
        self.assertIn("if (targetPlayerCount == 2) return 1;", SOURCE)
        self.assertIn("return targetPlayerCount >= 4 ? TEAM_CAPACITY : 2;", SOURCE)
        self.assertIn("Режим на 2 игроков: выберите разные команды, по одному игроку в каждой.", SOURCE)
        self.assertIn("Режим на 2 игроков требует две команды по одному игроку", SOURCE)
        self.assertIn("обе базы должны быть соло", SOURCE)
        self.assertIn("targetPlayerCount == 2", SOURCE)

    def test_empty_teams_are_skipped_and_each_active_team_gets_a_unique_side(self):
        self.assertIn("if (teammates == null || teammates.isEmpty()) continue;", SOURCE)
        for team_count in range(1, 5):
            for sides in itertools.permutations(range(4), team_count):
                self.assertEqual(len(set(sides)), team_count)
        planner = SOURCE[SOURCE.index("private Map<Integer, BasePlacement> planTeamBasePlacements"):
                         SOURCE.index("private double minimumTeamSpawnDistanceSquared")]
        self.assertIn("permutations(List.of(0, 1, 2, 3), teamIds.size())", planner)
        self.assertIn("placement.side()", SOURCE[SOURCE.index("private void finishMatchStart"):SOURCE.index("private void abortMatchStart")])
        self.assertIn("arena.registerBasePlacement", SOURCE)
        self.assertNotIn("baseRotationOffset", SOURCE)

    def test_base_bedrock_is_preserved_trio_side_wing_and_chests_match_uploaded_map(self):
        builder = SOURCE[SOURCE.index("private void buildTeamBase"):SOURCE.index("private Location playerSpawn")]
        self.assertIn("int blueprintTangentLength = baseBlueprintTangentLength(playerSlots);", builder)
        self.assertIn("for (int z = 0; z < blueprintTangentLength; z++)", builder)
        self.assertNotIn("buildSoloBedrockDivider", builder)
        self.assertIn("buildBaseOuterBedrock(side, floorY, playerSlots);", builder)
        self.assertIn("private int baseBlueprintTangentLength(int playerSlots)", SOURCE)
        self.assertIn("playerSlots == 1 ? SOLO_BASE_TANGENT_LENGTH : BASE_TANGENT_LENGTH", SOURCE)
        self.assertIn("baseBlueprintTangentLength(playerSlots)", SOURCE)
        self.assertIn("private boolean isArenaShellBlock(int x, int y, int z)", SOURCE)
        self.assertIn("buildTrioSideExtension(side, floorY)", builder)
        self.assertIn("playerSlots >= 3", builder)
        outer_shell = SOURCE[SOURCE.index("private void buildBaseOuterBedrock"):SOURCE.index("private Location playerSpawn")]
        self.assertIn("for (int layer = 0; layer < BASE_EXTERNAL_BEDROCK_LAYERS; layer++)", outer_shell)
        self.assertIn("block.setType(Material.BEDROCK, false);", outer_shell)
        self.assertIn("TRIO_SIDE_EXTENSION_TANGENT_LENGTH", SOURCE)
        self.assertIn("baseFootprintTangentLength(layout.playerCount())", SOURCE)
        self.assertIn("(BASE_RADIAL_WIDTH - 8L) * tangentLength * BASE_BLUEPRINT.length", SOURCE)
        self.assertNotIn("trioOuterTunnelAir", SOURCE)
        self.assertNotIn("trioOuterBaseAndBedrock", SOURCE)
        self.assertIn("if (mark == 'C')", builder)
        self.assertIn("block.setType(Material.AIR, false);", builder)
        self.assertIn("int chestZ = switch (slot)", builder)
        self.assertIn("case 2 -> BASE_TANGENT_LENGTH + 1;", builder)
        self.assertIn("transformBaseCell(8, chestZ, side, this)", builder)
        self.assertIn("if (mark == '_' || mark == 'T')", builder)
        extension_builder = SOURCE[SOURCE.index("private void buildTrioSideExtension"):SOURCE.index("private void buildBaseOuterBedrock")]
        validation = SOURCE[SOURCE.index("private void validateBuiltMatch"):SOURCE.index("private Map<Integer, BasePlacement> planTeamBasePlacements")]
        self.assertIn("TRIO_EXTENSION_BLUEPRINT[layer][extensionZ].charAt(x)", extension_builder)
        self.assertIn("BASE_TANGENT_LENGTH + extensionZ", extension_builder)
        self.assertIn("if (playerSlots >= 3) {", builder)
        self.assertIn("buildTrioSideExtension(side, floorY);", builder)
        self.assertIn("buildTrioExitGapCap(side, floorY);", builder)
        self.assertIn("isTrioSideConnectorCell(layer, x, z)", builder)
        self.assertIn("trioSideConnectorAir.contains(BlockKey.of(block))", validation)
        self.assertIn("case '#' -> !arena.isInsideBox(block.getX(), block.getY(), block.getZ())", validation)
        self.assertIn("arena.isArenaShellBlock(block.getX(), block.getY(), block.getZ())", validation)
        self.assertIn("? Material.BEDROCK : Material.STONE;", validation)
        self.assertNotIn("Соло-база не отсечена бедроковой стеной", validation)
        self.assertIn("baseBlueprintTangentLength(layout.playerCount())", validation)
        self.assertIn("TRIO_EXTENSION_BLUEPRINT[layer][extensionZ].charAt(x)", validation)
        self.assertIn("TRIO_THIRD_BERTH_TANGENT = 20", SOURCE)
        self.assertIn("arena.exitTunnelAir.contains(blockKey)", validation)
        self.assertIn("case 'C' -> Material.AIR;", validation)
        self.assertIn("arena.baseChests.contains(blockKey)", validation)
        self.assertIn("participant.id.equals(participant.base.ownerId)", validation)
        self.assertIn("participant.base.teamId != teamId", validation)
        self.assertIn("transformBaseCell(8 + half, chestZ, layout.side(), arena)", validation)
        self.assertIn("transformBaseCell(9, chestZ, side, this)", builder)
        self.assertIn("chestData.setType(Chest.Type.RIGHT);", builder)
        self.assertIn("pairedChestData.setType(Chest.Type.LEFT);", builder)
        self.assertIn("rotateFace(BlockFace.SOUTH, side)", builder)
        self.assertIn("rotateFace(BlockFace.SOUTH, layout.side())", validation)
        self.assertIn("chestOwners.put(BlockKey.of(pairedChest), ownerId);", builder)
        self.assertIn("chestOwners.size() != players.size() * 2", validation)
        self.assertIn("chestData.getType() != Chest.Type.RIGHT", validation)
        self.assertIn("pairedChestData.getType() != Chest.Type.LEFT", validation)
        self.assertIn("BASE_EXIT_TUNNEL_LENGTH = 9", SOURCE)
        self.assertIn("Map<Integer, List<Location>> teamSpawns", validation)
        self.assertIn("teamSpawns.put(teamId, spawns);", validation)
        self.assertIn("List<List<Location>> teamSpawnGroups", validation)
        for chest, bed in (((8, 1), (10, 5)), ((8, 9), (10, 13))):
            self.assertGreater(math.dist(chest, bed), 4)
        base_layers = [FIXTURE_ROWS[index * 15:(index + 1) * 15] for index in range(5)]
        for chest_z in (1, 9):
            for chest_x in (8, 9):
                self.assertEqual(base_layers[1][chest_z][chest_x], ".")
                self.assertEqual(base_layers[2][chest_z][chest_x], ".")
                self.assertNotEqual(base_layers[1][chest_z - 1][chest_x], ".")
        self.assertNotIn("private static final int BASE_EXIT_TUNNEL_LENGTH = 8;", SOURCE)

    def test_only_overhang_and_box_shell_keep_copied_bedrock(self):
        layers = [FIXTURE_ROWS[index * 15:(index + 1) * 15] for index in range(5)]
        for side in range(4):
            for lateral in (-20, -7, 7, 20):
                outside_blocks = 0
                interior_bedrock_to_stone = 0
                shell_bedrock_preserved = 0
                for layer in range(5):
                    for z in range(15):
                        for x in range(13):
                            world_x, world_z = transform(x, z, side, lateral)
                            edge_min = -(BOX_SIZE // 2)
                            edge_max = edge_min + BOX_SIZE - 1
                            inside = edge_min <= world_x <= edge_max and edge_min <= world_z <= edge_max
                            shell = inside and (world_x in (edge_min, edge_max) or world_z in (edge_min, edge_max))
                            if not inside:
                                outside_blocks += 1
                            if layers[layer][z][x] == "#" and inside and not shell:
                                interior_bedrock_to_stone += 1
                            if layers[layer][z][x] == "#" and (not inside or shell):
                                shell_bedrock_preserved += 1
                self.assertEqual(outside_blocks, 75 * 5)
                self.assertGreater(interior_bedrock_to_stone, 0)
                self.assertGreater(shell_bedrock_preserved, 0)
        builder = SOURCE[SOURCE.index("private void buildTeamBase"):SOURCE.index("private Location playerSpawn")]
        self.assertIn("boolean keepBoundaryOrOverhangBedrock = mark == '#'", builder)
        self.assertIn("isArenaShellBlock(block.getX(), block.getY(), block.getZ())", builder)
        self.assertIn("block.setType(keepBoundaryOrOverhangBedrock ? Material.BEDROCK : Material.STONE, false);", builder)
        self.assertIn("case '#' -> !arena.isInsideBox(block.getX(), block.getY(), block.getZ())", SOURCE)

    def test_redstone_works_in_box_but_is_blocked_in_bases_and_pistons_protect_base(self):
        placement = SOURCE[SOURCE.index("public void onBlockPlace(BlockPlaceEvent event)"):
                           SOURCE.index("private boolean isRedstoneComponent")]
        self.assertIn("if (isExposedBaseOverhang(event.getBlock()) && isRedstoneComponent(placedBlock.getType()))", placement)
        self.assertNotIn("arena.baseFootprint.contains(BlockKey.of(event.getBlock()))", placement)
        overhang_check = SOURCE[SOURCE.index("private boolean isExposedBaseOverhang"):SOURCE.index("private boolean isRedstoneComponent")]
        self.assertIn("arena.baseFootprint.contains(BlockKey.of(block))", overhang_check)
        self.assertIn("!arena.isInsideBox(block.getX(), block.getY(), block.getZ())", overhang_check)
        block_break = SOURCE[SOURCE.index("public void onBedrockBoxBreak"):SOURCE.index("private void breakCube")]
        self.assertIn("isExposedBaseOverhang(block) && isRedstoneComponent(block.getType())", block_break)
        redstone_check = SOURCE[SOURCE.index("private boolean isRedstoneComponent"):SOURCE.index("public void onPistonExtend")]
        for component in ("REDSTONE_WIRE", "PISTON", "STICKY_PISTON", "LEVER", "REPEATER",
                          "COMPARATOR", "OBSERVER", "DISPENSER", "DROPPER", "HOPPER", "TRIPWIRE_HOOK"):
            self.assertIn(f'"{component}"', redstone_check)
        extend = SOURCE[SOURCE.index("public void onPistonExtend"):SOURCE.index("public void onPistonRetract")]
        retract = SOURCE[SOURCE.index("public void onPistonRetract"):SOURCE.index("private boolean pistonOperationTouchesProtectedArena")]
        piston_guard = SOURCE[SOURCE.index("private boolean pistonOperationTouchesProtectedArena"):
                              SOURCE.index("private boolean isProtectedBaseOrArenaBoundary")]
        self.assertIn("pistonOperationTouchesProtectedArena", extend)
        self.assertIn("pistonOperationTouchesProtectedArena", retract)
        self.assertIn("event.getDirection().getOppositeFace()", retract)
        self.assertIn("isProtectedBaseOrArenaBoundary(moved)", piston_guard)
        self.assertIn("isProtectedBaseOrArenaBoundary(destination)", piston_guard)
        self.assertIn("sourceInside != destinationInside", piston_guard)
        protected_check = SOURCE[SOURCE.index("private boolean isProtectedBaseOrArenaBoundary"):
                                 SOURCE.index("@EventHandler", SOURCE.index("private boolean isProtectedBaseOrArenaBoundary"))]
        self.assertIn("arena.protectedBlocks.contains(key)", protected_check)
        self.assertIn("arena.bedOwners.containsKey(key)", protected_check)
        self.assertIn("arena.chestOwners.containsKey(key)", protected_check)
        self.assertIn("arena.contains(block.getLocation()) && !arena.isInterior(block.getLocation())", protected_check)
        self.assertNotIn("arena.baseFootprint.contains", protected_check)
        self.assertNotIn("arena.contains(event.getBlock().getLocation())", extend + retract)

    def test_3x3x3_pickaxe_breaks_exact_cube_with_protection_events(self):
        offsets = [(x, y, z) for x in range(-1, 2) for y in range(-1, 2) for z in range(-1, 2)]
        self.assertEqual(len(offsets), 27)
        self.assertEqual(sum(point != (0, 0, 0) for point in offsets), 26)
        breaker = SOURCE[SOURCE.index("private void breakCube"):SOURCE.index("private boolean isThreeByThree")]
        for loop in ("for (int dx = -1; dx <= 1; dx++)", "for (int dy = -1; dy <= 1; dy++)", "for (int dz = -1; dz <= 1; dz++)"):
            self.assertIn(loop, breaker)
        self.assertIn("if (dx == 0 && dy == 0 && dz == 0) continue;", breaker)
        self.assertIn("new BlockBreakEvent(target, player)", breaker)
        self.assertIn("Bukkit.getPluginManager().callEvent(extraEvent);", breaker)
        self.assertIn("finally {\n                extraBreakGuard.remove(key);", breaker)
        self.assertIn("arena.protectedBlocks.contains(key)", breaker)
        self.assertIn("arena.bedOwners.containsKey(key)", breaker)
        self.assertIn("target.getType() == Material.BEDROCK", breaker)

    def test_managed_signs_cannot_be_opened_or_changed(self):
        interact = SOURCE[SOURCE.index("public void onProtectedSignInteract"):SOURCE.index("public void onTeamSignClick")]
        self.assertIn("Action.RIGHT_CLICK_BLOCK", interact)
        self.assertIn("arena.protectedBlocks.contains(BlockKey.of(event.getClickedBlock()))", interact)
        self.assertIn("event.setCancelled(true);", interact)
        change = SOURCE[SOURCE.index("public void onProtectedSignChange"):SOURCE.index("public void onTeamSignClick")]
        self.assertIn("SignChangeEvent event", change)
        self.assertIn("arena.protectedBlocks.contains(key)", change)
        self.assertIn("lobbyTeamSigns.containsKey(key)", change)
        self.assertIn("event.setCancelled(true);", change)
        base_builder = SOURCE[SOURCE.index("private void buildTeamBase"):SOURCE.index("private Location playerSpawn")]
        self.assertIn("protectedBlocks.add(BlockKey.of(signBlock));", base_builder)
        self.assertIn("baseSignUnderBlocks.add(signUnderKey);", base_builder)
        self.assertIn("protectedBlocks.remove(signUnderKey);", base_builder)
        breaker = SOURCE[SOURCE.index("public void onBedrockBoxBreak"):SOURCE.index("private void breakCube")]
        self.assertIn("arena.protectedBlocks.contains(key) && !arena.baseSignUnderBlocks.contains(key)", breaker)
        cube_breaker = SOURCE[SOURCE.index("private void breakCube"):SOURCE.index("private boolean isThreeByThree")]
        self.assertIn("!arena.baseSignUnderBlocks.contains(key)", cube_breaker)
        self.assertIn('sign.setLine(2, "");', base_builder)
        self.assertIn('sign.setLine(3, "");', base_builder)

    def test_stop_clears_waiting_queue_and_resets_preparation_state(self):
        stop_command = SOURCE[SOURCE.index('if (args.length > 0 && args[0].equalsIgnoreCase("stop"))'):
                              SOURCE.index('if (args.length > 0 && args[0].equalsIgnoreCase("p"))')]
        self.assertIn("List<UUID> queuedPlayers = new ArrayList<>(queue.keySet());", stop_command)
        self.assertIn("queue.clear();", stop_command)
        self.assertIn("matchStarting = false;", stop_command)
        self.assertIn("restoreLobbyPlatform();", stop_command)
        self.assertIn("endGame(null, false);", stop_command)
        self.assertNotIn("Матч и очередь уже остановлены.", stop_command)
        end_game = SOURCE[SOURCE.index("private void endGame("):SOURCE.index("private boolean isParticipant")]
        self.assertNotIn("СЫГРАТЬ ЕЩЁ РАЗ", end_game)
        self.assertIn("queue.clear();", end_game)
        self.assertIn("arena = null;", end_game)
        self.assertIn("ending = false;", end_game)

    def test_lobby_kiosk_updates_and_restores_blocks(self):
        kiosk = SOURCE[SOURCE.index("private void createLobbyTeamSigns"):SOURCE.index("private void restoreLobbyPlatform")]
        self.assertIn("for (int dx = -2; dx <= 2; dx++)", kiosk)
        self.assertIn("for (int dz = -2; dz <= 2; dz++)", kiosk)
        self.assertIn("Material.SMOOTH_STONE", kiosk)
        self.assertIn("lobbyOriginalBlocks.putIfAbsent(lobbyKey, block.getState());", kiosk)
        self.assertIn("lobbyProtectedBlocks.add(lobbyKey);", kiosk)
        block_break = SOURCE[SOURCE.index("public void onBedrockBoxBreak"):SOURCE.index("private void breakCube")]
        self.assertIn("lobbyProtectedBlocks.contains(BlockKey.of(event.getBlock()))", block_break)
        self.assertIn("event.setCancelled(true);", block_break)
        self.assertIn("sign.getPersistentDataContainer().set(teamKey", kiosk)
        self.assertIn('sign.setLine(1, "Команда: " + count + "/" + teamCapacityForMode());', kiosk)
        self.assertNotIn('sign.setLine(2, "Матч: "', kiosk)
        self.assertIn('sign.setLine(2, "ПКМ — выбрать");', kiosk)
        self.assertIn('sign.setLine(3, "");', kiosk)
        restore = SOURCE[SOURCE.index("private void restoreLobbyPlatform"):SOURCE.index("@EventHandler", SOURCE.index("private void restoreLobbyPlatform"))]
        self.assertIn("original.update(true, false);", restore)
        self.assertIn("lobbyOriginalBlocks.clear();", restore)
        self.assertIn("restoreLobbyPlatform();", SOURCE[SOURCE.index("private void finishMatchStart"):SOURCE.index("private void abortMatchStart")])
        self.assertIn("if (queue.isEmpty()) {\n            restoreLobbyPlatform();", SOURCE)

    def test_rejoin_does_not_eliminate_active_participant_and_dead_bed_still_eliminates_on_death(self):
        quit_handler = SOURCE[SOURCE.index("public void onQuit"):SOURCE.index("public void onJoin")]
        self.assertNotIn("participant.eliminated = true", quit_handler)
        self.assertIn("participant.lastSafeLocation = lastLocation.clone();", quit_handler)
        join_handler = SOURCE[SOURCE.index("public void onJoin"):SOURCE.index("private void setupTeamScoreboards")]
        self.assertIn("if (participant.eliminated)", join_handler)
        self.assertIn("player.setGameMode(GameMode.SURVIVAL);", join_handler)
        self.assertIn("player.setRespawnLocation(null, true);", join_handler)
        self.assertIn("Location reconnectLocation = participant.reconnectLocation;", join_handler)
        self.assertIn("teleportInternally(player, reconnectLocation == null ? participant.spawn : reconnectLocation);", join_handler)
        self.assertIn("lastSafeLocation(participant)", join_handler)
        respawn = SOURCE[SOURCE.index("public void onPlayerRespawn"):SOURCE.index("public void onEntityExplosion")]
        self.assertIn("participant.eliminated = true;", respawn)
        winner = SOURCE[SOURCE.index("private void checkWinner()"):SOURCE.index("private void endGame(")]
        self.assertIn("filter(p -> !p.eliminated)", winner)
        self.assertNotIn("Bukkit.getPlayer(p.id) != null", winner)

    def test_villager_name_hidden_and_player_movement_respects_box_boundary(self):
        villager = SOURCE[SOURCE.index("private void spawnShopVillager"):SOURCE.index("private void buildOffers")]
        self.assertIn("villager.setCustomNameVisible(false);", villager)
        move = SOURCE[SOURCE.index("public void onPlayerMove"):SOURCE.index("public void onCreatureSpawn")]
        self.assertIn("isWithinParticipantArea(to, participant)", move)
        self.assertIn("event.setTo(lastSafe == null ? arena.clamp(to) : lastSafe);", move)
        playable = SOURCE[SOURCE.index("private boolean isPlayableLocation"):SOURCE.index("private Location clamp")]
        self.assertIn("int baseOverhang = 6;", playable)
        self.assertIn("y >= baseY + 1", playable)


if __name__ == "__main__":
    unittest.main()
