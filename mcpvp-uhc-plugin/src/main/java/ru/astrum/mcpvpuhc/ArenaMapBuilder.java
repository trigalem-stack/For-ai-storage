package ru.astrum.mcpvpuhc;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Builds the bundled, MIT-licensed Colosseum UHC map from its block-layout data. */
final class ArenaMapBuilder {
    private static final int MIN_X = -36;
    private static final int MAX_X = 36;
    private static final int MIN_Z = -21;
    private static final int MAX_Z = 21;
    private static final int EXPANDED_MIN_X = -43;
    private static final int EXPANDED_MAX_X = 43;
    private static final int EXPANDED_MIN_Z = -29;
    private static final int EXPANDED_MAX_Z = 29;
    private static final int FLOOR_Y = 100;
    private static final int CLEAR_TOP = 130;
    private static final int BLOCKS_PER_TICK = 1_500;
    private static final Map<Material, BlockData> MATERIAL_DATA = new EnumMap<>(Material.class);

    private ArenaMapBuilder() { }

    static CompletableFuture<Void> preloadChunks(World world) {
        List<CompletableFuture<Chunk>> chunks = new ArrayList<>();
        int minChunkX = Math.floorDiv(EXPANDED_MIN_X, 16);
        int maxChunkX = Math.floorDiv(EXPANDED_MAX_X, 16);
        int minChunkZ = Math.floorDiv(EXPANDED_MIN_Z, 16);
        int maxChunkZ = Math.floorDiv(EXPANDED_MAX_Z, 16);
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                chunks.add(world.getChunkAtAsync(chunkX, chunkZ, true, true));
            }
        }
        return CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new));
    }

    /** Plans the map quickly, then applies a bounded batch per tick to avoid watchdog stalls. */
    static CompletableFuture<Void> buildAsync(World world, Plugin plugin) {
        List<BlockChange> changes = new ArrayList<>();
        int commands = 0;
        try (InputStream resource = ArenaMapBuilder.class.getResourceAsStream("/arena-colosseum.mcfunction")) {
            if (resource == null) throw new IllegalStateException("Bundled Colosseum map data is missing");
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    collect(changes, line);
                    commands++;
                }
            }
        } catch (IOException | IllegalArgumentException exception) {
            throw new IllegalStateException("Could not plan the bundled Colosseum map", exception);
        }
        if (commands < 300) throw new IllegalStateException("Bundled Colosseum map data is incomplete: " + commands + " commands");

        spawnPad(changes, 0, -14);
        spawnPad(changes, 0, 14);
        expandAndDecorate(changes);

        CompletableFuture<Void> completion = new CompletableFuture<>();
        new BukkitRunnable() {
            private int index;

            @Override
            public void run() {
                try {
                    int end = Math.min(index + BLOCKS_PER_TICK, changes.size());
                    for (; index < end; index++) {
                        BlockChange change = changes.get(index);
                        world.getBlockAt(change.x(), change.y(), change.z()).setBlockData(change.data(), false);
                    }
                    if (index == changes.size()) {
                        world.setSpawnLocation(0, FLOOR_Y + 1, 0);
                        world.getChunkAt(0, 0).setForceLoaded(true);
                        completion.complete(null);
                        cancel();
                    }
                } catch (Throwable failure) {
                    completion.completeExceptionally(failure);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
        return completion;
    }

    private static void collect(List<BlockChange> changes, String line) {
        String[] token = line.split("\\s+");
        if (token[0].equals("setblock") && token.length == 5) {
            add(changes, integer(token[1]), integer(token[2]), integer(token[3]),
                    Bukkit.createBlockData("minecraft:" + token[4]));
            return;
        }
        if (token[0].equals("fill") && token.length == 8) {
            int x1 = integer(token[1]), y1 = integer(token[2]), z1 = integer(token[3]);
            int x2 = integer(token[4]), y2 = integer(token[5]), z2 = integer(token[6]);
            BlockData data = Bukkit.createBlockData("minecraft:" + token[7]);
            for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
                for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                    for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) add(changes, x, y, z, data);
            return;
        }
        throw new IllegalArgumentException("Unsupported map instruction: " + line);
    }

    private static void expandAndDecorate(List<BlockChange> changes) {
        // Fresh match worlds are void, so don't scan/clear ~90k air blocks. Load the
        // new outer play area and extend the floor, perimeter and sealed roof outward.
        for (int x = EXPANDED_MIN_X; x <= EXPANDED_MAX_X; x++) {
            for (int z = EXPANDED_MIN_Z; z <= EXPANDED_MAX_Z; z++) {
                if (x >= MIN_X && x <= MAX_X && z >= MIN_Z && z <= MAX_Z) continue;
                add(changes, x, FLOOR_Y - 1, z, Material.SANDSTONE);
                Material floor = (x == EXPANDED_MIN_X || x == EXPANDED_MAX_X
                        || z == EXPANDED_MIN_Z || z == EXPANDED_MAX_Z)
                        ? Material.CUT_SANDSTONE : Material.SMOOTH_SANDSTONE;
                add(changes, x, FLOOR_Y, z, floor);
            }
        }

        // Remove the old outer cage so the newly-built, wider arena remains playable.
        BlockData air = Bukkit.createBlockData(Material.AIR);
        for (int y = FLOOR_Y + 1; y <= CLEAR_TOP; y++) {
            for (int z = MIN_Z; z <= MAX_Z; z++) {
                add(changes, MIN_X + 1, y, z, air);
                add(changes, MAX_X - 1, y, z, air);
            }
            for (int x = MIN_X; x <= MAX_X; x++) {
                add(changes, x, y, MIN_Z + 1, air);
                add(changes, x, y, MAX_Z - 1, air);
            }
        }

        BlockData cutSandstone = Bukkit.createBlockData(Material.CUT_SANDSTONE);
        for (int y = FLOOR_Y + 1; y <= 108; y++) {
            for (int z = EXPANDED_MIN_Z; z <= EXPANDED_MAX_Z; z++) {
                add(changes, EXPANDED_MIN_X, y, z, cutSandstone);
                add(changes, EXPANDED_MAX_X, y, z, cutSandstone);
            }
            for (int x = EXPANDED_MIN_X; x <= EXPANDED_MAX_X; x++) {
                add(changes, x, y, EXPANDED_MIN_Z, cutSandstone);
                add(changes, x, y, EXPANDED_MAX_Z, cutSandstone);
            }
        }
        // Invisible upper safety walls and roof keep combat inside the void arena.
        BlockData barrier = Bukkit.createBlockData(Material.BARRIER);
        for (int y = 109; y <= CLEAR_TOP; y++) {
            for (int z = EXPANDED_MIN_Z; z <= EXPANDED_MAX_Z; z++) {
                add(changes, EXPANDED_MIN_X, y, z, barrier);
                add(changes, EXPANDED_MAX_X, y, z, barrier);
            }
            for (int x = EXPANDED_MIN_X; x <= EXPANDED_MAX_X; x++) {
                add(changes, x, y, EXPANDED_MIN_Z, barrier);
                add(changes, x, y, EXPANDED_MAX_Z, barrier);
            }
        }
        for (int x = EXPANDED_MIN_X; x <= EXPANDED_MAX_X; x++)
            for (int z = EXPANDED_MIN_Z; z <= EXPANDED_MAX_Z; z++)
                add(changes, x, CLEAR_TOP, z, barrier);

        // Sandstone gate-towers with lantern crowns add landmarks around the larger ring.
        for (int x : new int[]{-39, 39}) for (int z : new int[]{-25, 25}) {
            for (int y = FLOOR_Y + 1; y <= 107; y++)
                add(changes, x, y, z, (y == FLOOR_Y + 1 || y == 107)
                        ? Material.CHISELED_SANDSTONE : Material.CUT_SANDSTONE);
            add(changes, x, 108, z, Material.LANTERN);
            add(changes, x - 1, 107, z, Material.SANDSTONE_SLAB);
            add(changes, x + 1, 107, z, Material.SANDSTONE_SLAB);
            add(changes, x, 107, z - 1, Material.SANDSTONE_SLAB);
            add(changes, x, 107, z + 1, Material.SANDSTONE_SLAB);
        }
    }

    private static void spawnPad(List<BlockChange> changes, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Material material = (Math.abs(dx) + Math.abs(dz)) % 2 == 0
                    ? Material.CHISELED_SANDSTONE : Material.CUT_SANDSTONE;
            add(changes, x + dx, FLOOR_Y, z + dz, material);
        }
        add(changes, x, FLOOR_Y + 1, z, Material.AIR);
        add(changes, x, FLOOR_Y + 2, z, Material.AIR);
    }

    private static void add(List<BlockChange> changes, int x, int y, int z, Material material) {
        add(changes, x, y, z, MATERIAL_DATA.computeIfAbsent(material, Bukkit::createBlockData));
    }

    private static void add(List<BlockChange> changes, int x, int y, int z, BlockData data) {
        changes.add(new BlockChange(x, y, z, data));
    }

    private static int integer(String value) {
        return Integer.parseInt(value);
    }

    private record BlockChange(int x, int y, int z, BlockData data) { }
}
