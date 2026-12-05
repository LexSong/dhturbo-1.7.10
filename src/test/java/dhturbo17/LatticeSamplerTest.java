package dhturbo17;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;

import org.junit.jupiter.api.Test;

class LatticeSamplerTest {

    private static final long SEED = 20261206L;
    /** Chunks -RADIUS to RADIUS - 1 on each axis. */
    private static final int RADIUS = 8;

    /** Compares sampled corner columns with the same columns of real chunks from vanilla's generator. */
    @Test
    void matchesVanillaAtLatticeCorners() {
        PrivateOverworld overworld = Vanilla.overworld(SEED, WorldType.DEFAULT);
        LatticeSampler sampler = new LatticeSampler(overworld, SEED);
        Block[] blocks = new Block[256];
        byte[] metas = new byte[256];
        int columns = 0;
        int sameBiome = 0;
        int sameHeight = 0;
        int sameSurface = 0;
        int sameColumn = 0;
        int lowerInVanilla = 0;
        for (int chunkX = -RADIUS; chunkX < RADIUS; chunkX++) {
            for (int chunkZ = -RADIUS; chunkZ < RADIUS; chunkZ++) {
                Chunk chunk = overworld.chunk(chunkX, chunkZ);
                for (int i = 0; i < 4; i++) {
                    for (int k = 0; k < 4; k++) {
                        int x = 4 * i;
                        int z = 4 * k;
                        BiomeGenBase biome = sampler.column(chunkX * 4 + i, chunkZ * 4 + k, blocks, metas);
                        columns++;
                        if (biome.biomeID == (chunk.getBiomeArray()[z << 4 | x] & 255)) {
                            sameBiome++;
                        }
                        int ourHeight = groundY(blocks);
                        int realHeight = groundY(chunk, x, z);
                        if (realHeight < ourHeight) {
                            lowerInVanilla++;
                        }
                        if (ourHeight == realHeight) {
                            sameHeight++;
                            if (blocks[ourHeight] == chunk.getBlock(x, realHeight, z)
                                && metas[ourHeight] == chunk.getBlockMetadata(x, realHeight, z)) {
                                sameSurface++;
                            }
                        }
                        // Above the bedrock, whose pattern comes from the chunk's random sequence.
                        boolean same = true;
                        for (int y = 5; y < 256; y++) {
                            same &= blocks[y] == chunk.getBlock(x, y, z);
                        }
                        if (same) {
                            sameColumn++;
                        }
                    }
                }
            }
        }
        double biomeShare = 100.0 * sameBiome / columns;
        double heightShare = 100.0 * sameHeight / columns;
        double surfaceShare = 100.0 * sameSurface / columns;
        double columnShare = 100.0 * sameColumn / columns;
        System.out.printf(
            "Lattice sampler against vanilla, %d corner columns: biome %.2f%%, ground height %.2f%% (lower in vanilla, as caves cut it, %.2f%%),"
                + " ground height and block %.2f%%, whole column above y 5 %.2f%%%n",
            columns,
            biomeShare,
            heightShare,
            100.0 * lowerInVanilla / columns,
            surfaceShare,
            columnShare);
        assertEquals(100.0, biomeShare, "biomes must be identical");
        assertTrue(heightShare > 95.0, "ground height");
        assertTrue(surfaceShare > 90.0, "ground block");
    }

    /** Biomes loaded for many corners at once must give the same columns as biomes loaded per column. */
    @Test
    void sharedBiomesGiveTheSameColumns() {
        PrivateOverworld overworld = Vanilla.overworld(SEED, WorldType.DEFAULT);
        LatticeSampler alone = new LatticeSampler(overworld, SEED);
        LatticeSampler shared = new LatticeSampler(overworld, SEED);
        shared.loadBiomes(-32, -32, 64);
        Block[] expected = new Block[256];
        Block[] blocks = new Block[256];
        byte[] metas = new byte[256];
        for (int x = -32; x < 32; x += 3) {
            for (int z = -32; z < 32; z += 3) {
                // Far apart, so each column loads its own biomes.
                alone.column(x, z + 1000, expected, metas);
                alone.column(x, z, expected, metas);
                shared.column(x, z, blocks, metas);
                assertArrayEquals(expected, blocks, "corner " + x + " " + z);
            }
        }
    }

    /** The highest block that is neither air nor a liquid. */
    private static int groundY(Block[] blocks) {
        for (int y = 255; y > 0; y--) {
            if (isGround(blocks[y])) {
                return y;
            }
        }
        return 0;
    }

    private static int groundY(Chunk chunk, int x, int z) {
        for (int y = 255; y > 0; y--) {
            if (isGround(chunk.getBlock(x, y, z))) {
                return y;
            }
        }
        return 0;
    }

    private static boolean isGround(Block block) {
        return block.getMaterial() != Material.air && !block.getMaterial()
            .isLiquid();
    }
}
