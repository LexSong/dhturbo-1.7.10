package dhturbo17;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;

import org.junit.jupiter.api.Test;

/**
 * Compares our snow and ice with the test server's decorated chunks: per kind, the share of columns topped by it in
 * either world that are topped by it in both. We leave out our trees, because they stand at other positions than the
 * game's (see Trees); snow on a canopy and snow on the ground both count as snow.
 *
 * <p>
 * The game lays snow while it decorates a chunk, on the blocks 8 to 23 from the chunk's corner. So a column gets its
 * snow from the chunk 8 blocks lower on both axes, and we compare only columns whose snow chunk is decorated.
 *
 * <p>
 * Decoration also digs lakes, which freeze in cold biomes, at positions we cannot predict for the same reason as trees.
 * So we compare only columns whose ground decoration left at our height.
 */
class SnowServerTest {

    @Test
    void snowMatchesServerChunks() throws IOException {
        PrivateOverworld overworld = Vanilla.overworld(ServerChunks.SEED, WorldType.DEFAULT);
        Set<Long> decorated = new HashSet<>();
        ServerChunks.forEach((chunkX, chunkZ, blocks, biomes) -> decorated.add(key(chunkX, chunkZ)));
        Block[] real = new Block[256];
        Block[] ours = new Block[256];
        byte[] metas = new byte[256];
        // Per kind (snow, ice): columns topped by it in the real world, in ours, in both.
        long[][] counts = new long[2][3];
        int chunks = ServerChunks.forEach((chunkX, chunkZ, blocks, biomes) -> {
            Chunk chunk = overworld.chunk(chunkX, chunkZ);
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int blockX = chunkX * 16 + x;
                    int blockZ = chunkZ * 16 + z;
                    if (!decorated.contains(key((blockX - 8) >> 4, (blockZ - 8) >> 4))) {
                        continue;
                    }
                    BiomeGenBase biome = BiomeGenBase.getBiome(biomes[z << 4 | x] & 255);
                    ServerChunks.column(blocks, x, z, real);
                    ColumnRuns.read(chunk, x, z, ours, metas);
                    if (ServerChunks.groundY(real) != ServerChunks.groundY(ours)) {
                        continue;
                    }
                    Snow.apply(blockX, blockZ, biome, ours, metas);
                    int realKind = kind(real);
                    int ourKind = kind(ours);
                    if (realKind >= 0) {
                        counts[realKind][0]++;
                    }
                    if (ourKind >= 0) {
                        counts[ourKind][1]++;
                    }
                    if (realKind >= 0 && realKind == ourKind) {
                        counts[realKind][2]++;
                    }
                }
            }
        });
        assumeTrue(chunks > 0, "no decorated chunks on the test server; run `just pregen` first");
        String[] names = { "snow", "ice" };
        for (int k = 0; k < 2; k++) {
            long[] c = counts[k];
            long either = c[0] + c[1] - c[2];
            double agreement = either == 0 ? 1.0 : (double) c[2] / either;
            System.out.printf(
                "%s against %d server chunks: real %d, ours %d, both %d columns; agreement %.1f%%%n",
                names[k],
                chunks,
                c[0],
                c[1],
                c[2],
                100.0 * agreement);
            assertTrue(agreement > 0.9, names[k] + " agreement");
        }
    }

    private static long key(int chunkX, int chunkZ) {
        return (long) chunkX << 32 | (chunkZ & 0xffffffffL);
    }

    /** 0 when the column's top block is snow, 1 when it is ice, else -1. */
    private static int kind(Block[] column) {
        int top = 255;
        while (top > 0 && column[top] == Blocks.air) {
            top--;
        }
        return column[top] == Blocks.snow_layer ? 0 : column[top] == Blocks.ice ? 1 : -1;
    }
}
