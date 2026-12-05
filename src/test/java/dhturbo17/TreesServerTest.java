package dhturbo17;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;

import org.junit.jupiter.api.Test;

/**
 * Compares our trees with the trees on the test server's decorated chunks. Trees stand at other positions than the
 * game's (see Trees), so this compares per biome: the share of columns under canopy, and the canopy's height above the
 * ground.
 */
class TreesServerTest {

    /** Per biome: columns, canopy columns and their summed canopy height, real and ours. */
    private static final class Tally {

        long columns;
        long realCanopy;
        long realHeight;
        long ourCanopy;
        long ourHeight;
    }

    @Test
    void canopyMatchesServerChunks() throws IOException {
        PrivateOverworld overworld = Vanilla.overworld(ServerChunks.SEED, WorldType.DEFAULT);
        Trees trees = new Trees(ServerChunks.SEED);
        Map<String, Tally> tallies = new TreeMap<>();
        Tally all = new Tally();
        Block[] real = new Block[256];
        Block[] ours = new Block[256];
        byte[] metas = new byte[256];
        int chunks = ServerChunks.forEach((chunkX, chunkZ, blocks, biomes) -> {
            Chunk chunk = overworld.chunk(chunkX, chunkZ);
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    BiomeGenBase biome = BiomeGenBase.getBiome(biomes[z << 4 | x] & 255);
                    ServerChunks.column(blocks, x, z, real);
                    ColumnRuns.read(chunk, x, z, ours, metas);
                    trees.apply(chunkX * 16 + x, chunkZ * 16 + z, biome, ours, metas);
                    for (Tally tally : new Tally[] { tallies.computeIfAbsent(biome.biomeName, k -> new Tally()),
                        all }) {
                        tally.columns++;
                        int realHeight = canopyHeight(real);
                        if (realHeight > 0) {
                            tally.realCanopy++;
                            tally.realHeight += realHeight;
                        }
                        int ourHeight = canopyHeight(ours);
                        if (ourHeight > 0) {
                            tally.ourCanopy++;
                            tally.ourHeight += ourHeight;
                        }
                    }
                }
            }
        });
        assumeTrue(chunks > 0, "no decorated chunks on the test server; run `just pregen` first");
        System.out.printf("Trees against %d server chunks, if any trees failed to grow: %s%n", chunks, trees.failed);
        System.out.println("biome               columns  canopy real / ours   height real / ours");
        tallies.put("(all)", all);
        tallies.forEach(
            (name, t) -> System.out.printf(
                "%-18s %8d     %5.1f%% / %5.1f%%     %5.1f / %5.1f%n",
                name,
                t.columns,
                100.0 * t.realCanopy / t.columns,
                100.0 * t.ourCanopy / t.columns,
                t.realCanopy == 0 ? 0.0 : (double) t.realHeight / t.realCanopy,
                t.ourCanopy == 0 ? 0.0 : (double) t.ourHeight / t.ourCanopy));
        double realShare = 100.0 * all.realCanopy / all.columns;
        double ourShare = 100.0 * all.ourCanopy / all.columns;
        assertTrue(Math.abs(realShare - ourShare) < 5.0, "canopy share over all columns");
        double realHeight = (double) all.realHeight / all.realCanopy;
        double ourHeight = (double) all.ourHeight / all.ourCanopy;
        assertTrue(Math.abs(realHeight - ourHeight) < 2.0, "canopy height over all columns");
    }

    /** How far the column's top block stands above the ground when it is part of a tree, else 0. */
    private static int canopyHeight(Block[] column) {
        int top = 255;
        while (top > 0 && column[top] == Blocks.air) {
            top--;
        }
        Block block = column[top];
        boolean tree = block == Blocks.leaves || block == Blocks.leaves2
            || block == Blocks.log
            || block == Blocks.log2
            || block == Blocks.vine
            || block == Blocks.cocoa;
        return tree ? top - ServerChunks.groundY(column) : 0;
    }
}
