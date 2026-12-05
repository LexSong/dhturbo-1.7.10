package dhturbo17;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.RegionFile;

import org.junit.jupiter.api.Test;

/**
 * Compares the harness with chunks the real game generated: the test server's world, made by `just pregen` with the
 * same seed. Its chunks are decorated, so trees, lakes, snow and ice stand on them. Biomes do not change in decoration,
 * and the ground height changes only under lakes.
 */
class VanillaOverworldServerTest {

    /** The test server's world; its server.properties sets this seed. */
    private static final File REGIONS = new File("run/dhserver/world/region");
    private static final long SEED = 20261206L;

    static {
        VanillaOverworld.bootstrap();
    }

    /** Blocks decoration puts on the ground: the ground is the highest block that is not one of these. */
    private static final Set<Block> DECORATION = new HashSet<>(
        Arrays.asList(
            Blocks.air,
            Blocks.log,
            Blocks.log2,
            Blocks.leaves,
            Blocks.leaves2,
            Blocks.tallgrass,
            Blocks.yellow_flower,
            Blocks.red_flower,
            Blocks.double_plant,
            Blocks.snow_layer,
            Blocks.reeds,
            Blocks.vine,
            Blocks.cactus,
            Blocks.pumpkin,
            Blocks.melon_block,
            Blocks.brown_mushroom,
            Blocks.red_mushroom,
            Blocks.waterlily,
            Blocks.deadbush,
            Blocks.cocoa));

    @Test
    void harnessMatchesServerChunks() throws IOException {
        File[] regionFiles = REGIONS.listFiles((dir, name) -> name.endsWith(".mca"));
        assumeTrue(regionFiles != null && regionFiles.length > 0, "no test server world; run `just pregen` first");
        VanillaOverworld overworld = new VanillaOverworld(SEED, WorldType.DEFAULT);
        long columns = 0;
        long sameBiome = 0;
        long sameGround = 0;
        int chunks = 0;
        for (File regionFile : regionFiles) {
            String[] parts = regionFile.getName()
                .split("\\.");
            int regionX = Integer.parseInt(parts[1]);
            int regionZ = Integer.parseInt(parts[2]);
            RegionFile region = new RegionFile(regionFile);
            for (int localX = 0; localX < 32; localX++) {
                for (int localZ = 0; localZ < 32; localZ++) {
                    DataInputStream in = region.getChunkDataInputStream(localX, localZ);
                    if (in == null) {
                        continue;
                    }
                    NBTTagCompound level = CompressedStreamTools.read(in)
                        .getCompoundTag("Level");
                    // A chunk the game has not decorated yet waits for its neighbours; its blocks may still change.
                    if (!level.getBoolean("TerrainPopulated")) {
                        continue;
                    }
                    chunks++;
                    Block[] blocks = blocks(level);
                    byte[] biomes = level.getByteArray("Biomes");
                    Chunk ours = overworld.chunk(regionX * 32 + localX, regionZ * 32 + localZ);
                    byte[] ourBiomes = ours.getBiomeArray();
                    for (int x = 0; x < 16; x++) {
                        for (int z = 0; z < 16; z++) {
                            columns++;
                            if (biomes[z << 4 | x] == ourBiomes[z << 4 | x]) {
                                sameBiome++;
                            }
                            if (groundY(blocks, x, z) == groundY(ours, x, z)) {
                                sameGround++;
                            }
                        }
                    }
                }
            }
            region.close();
        }
        assumeTrue(columns > 0, "the test server world has no decorated chunks");
        double biomeShare = 100.0 * sameBiome / columns;
        double groundShare = 100.0 * sameGround / columns;
        System.out.printf(
            "Harness against %d server chunks: biome %.2f%%, ground height %.2f%% of %d columns%n",
            chunks,
            biomeShare,
            groundShare,
            columns);
        assertTrue(biomeShare == 100.0, "biomes must be identical");
        // Lakes are the only decoration that moves the ground, and they cover a few percent of the land.
        assertTrue(groundShare > 95.0, "ground height");
    }

    /** The blocks of a saved chunk, indexed y << 8 | z << 4 | x like a chunk section. */
    private static Block[] blocks(NBTTagCompound level) {
        Block[] blocks = new Block[65536];
        Arrays.fill(blocks, Blocks.air);
        NBTTagList sections = level.getTagList("Sections", 10);
        for (int i = 0; i < sections.tagCount(); i++) {
            NBTTagCompound section = sections.getCompoundTagAt(i);
            int base = (section.getByte("Y") & 255) << 12;
            byte[] low = section.getByteArray("Blocks");
            byte[] add = section.hasKey("Add", 7) ? section.getByteArray("Add") : null;
            for (int j = 0; j < 4096; j++) {
                int id = low[j] & 255;
                if (add != null) {
                    id |= ((add[j >> 1] >> ((j & 1) * 4)) & 15) << 8;
                }
                blocks[base | j] = Block.getBlockById(id);
            }
        }
        return blocks;
    }

    private static int groundY(Block[] blocks, int x, int z) {
        for (int y = 255; y > 0; y--) {
            if (!DECORATION.contains(blocks[y << 8 | z << 4 | x])) {
                return y;
            }
        }
        return 0;
    }

    private static int groundY(Chunk chunk, int x, int z) {
        for (int y = 255; y > 0; y--) {
            if (!DECORATION.contains(chunk.getBlock(x, y, z))) {
                return y;
            }
        }
        return 0;
    }
}
