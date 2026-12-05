package dhturbo17;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;

import net.minecraft.block.Block;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;

import org.junit.jupiter.api.Test;

/**
 * Compares the harness with chunks the real game generated, on the same seed. Biomes do not change in decoration, and
 * the ground height changes only under lakes.
 */
class VanillaOverworldServerTest {

    @Test
    void harnessMatchesServerChunks() throws IOException {
        PrivateOverworld overworld = Vanilla.overworld(ServerChunks.SEED, WorldType.DEFAULT);
        Block[] real = new Block[256];
        Block[] ours = new Block[256];
        byte[] metas = new byte[256];
        long[] counts = new long[3]; // columns, same biome, same ground
        int chunks = ServerChunks.forEach((chunkX, chunkZ, blocks, biomes) -> {
            Chunk chunk = overworld.chunk(chunkX, chunkZ);
            byte[] ourBiomes = chunk.getBiomeArray();
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    counts[0]++;
                    if (biomes[z << 4 | x] == ourBiomes[z << 4 | x]) {
                        counts[1]++;
                    }
                    ServerChunks.column(blocks, x, z, real);
                    ColumnRuns.read(chunk, x, z, ours, metas);
                    if (ServerChunks.groundY(real) == ServerChunks.groundY(ours)) {
                        counts[2]++;
                    }
                }
            }
        });
        assumeTrue(chunks > 0, "no decorated chunks on the test server; run `just pregen` first");
        double biomeShare = 100.0 * counts[1] / counts[0];
        double groundShare = 100.0 * counts[2] / counts[0];
        System.out.printf(
            "Harness against %d server chunks: biome %.2f%%, ground height %.2f%% of %d columns%n",
            chunks,
            biomeShare,
            groundShare,
            counts[0]);
        assertTrue(biomeShare == 100.0, "biomes must be identical");
        // Lakes are the only decoration that moves the ground, and they cover a few percent of the land.
        assertTrue(groundShare > 95.0, "ground height");
    }
}
