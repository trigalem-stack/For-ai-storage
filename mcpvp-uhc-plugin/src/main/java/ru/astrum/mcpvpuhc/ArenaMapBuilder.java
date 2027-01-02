package ru.astrum.mcpvpuhc;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Builds the bundled, MIT-licensed Colosseum UHC map from its block-layout data. */
final class ArenaMapBuilder {
    private static final int MIN_X = -36;
    private static final int MAX_X = 36;
    private static final int MIN_Z = -21;
    private static final int MAX_Z = 21;
    private static final int FLOOR_Y = 100;
    private static final int CLEAR_TOP = 130;

    private ArenaMapBuilder() { }

    static void build(World world) {
        clearArenaVolume(world);
        int commands = 0;
        try (InputStream resource = ArenaMapBuilder.class.getResourceAsStream("/arena-colosseum.mcfunction")) {
            if (resource == null) throw new IllegalStateException("Bundled Colosseum map data is missing");
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    apply(world, line);
                    commands++;
                }
            }
        } catch (IOException | IllegalArgumentException exception) {
            throw new IllegalStateException("Could not build the bundled Colosseum map", exception);
        }
        if (commands < 300) throw new IllegalStateException("Bundled Colosseum map data is incomplete: " + commands + " commands");

        // The upstream map provides two opposing pads. Add matching side pads so
        // all four UHC teams have equivalent, clearly marked starting positions.
        spawnPad(world, 0, -14);
        spawnPad(world, 0, 14);
        world.setSpawnLocation(0, FLOOR_Y + 1, 0);
        world.getChunkAt(0, 0).setForceLoaded(true);
    }

    private static void clearArenaVolume(World world) {
        for (int x = MIN_X; x <= MAX_X; x++) {
            for (int z = MIN_Z; z <= MAX_Z; z++) {
                for (int y = FLOOR_Y + 1; y <= CLEAR_TOP; y++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (block.getType() != Material.AIR) block.setType(Material.AIR, false);
                }
            }
        }
    }

    private static void apply(World world, String line) {
        String[] token = line.split("\\s+");
        if (token[0].equals("setblock") && token.length == 5) {
            set(world, integer(token[1]), integer(token[2]), integer(token[3]), token[4]);
            return;
        }
        if (token[0].equals("fill") && token.length == 8) {
            int x1 = integer(token[1]), y1 = integer(token[2]), z1 = integer(token[3]);
            int x2 = integer(token[4]), y2 = integer(token[5]), z2 = integer(token[6]);
            BlockData data = Bukkit.createBlockData("minecraft:" + token[7]);
            for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
                for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                    for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                        world.getBlockAt(x, y, z).setBlockData(data, false);
            return;
        }
        throw new IllegalArgumentException("Unsupported map instruction: " + line);
    }

    private static int integer(String value) {
        return Integer.parseInt(value);
    }

    private static void set(World world, int x, int y, int z, String material) {
        world.getBlockAt(x, y, z).setBlockData(Bukkit.createBlockData("minecraft:" + material), false);
    }

    private static void spawnPad(World world, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Material material = (Math.abs(dx) + Math.abs(dz)) % 2 == 0
                    ? Material.CHISELED_SANDSTONE : Material.CUT_SANDSTONE;
            world.getBlockAt(x + dx, FLOOR_Y, z + dz).setType(material, false);
        }
        world.getBlockAt(x, FLOOR_Y + 1, z).setType(Material.AIR, false);
        world.getBlockAt(x, FLOOR_Y + 2, z).setType(Material.AIR, false);
    }
}
