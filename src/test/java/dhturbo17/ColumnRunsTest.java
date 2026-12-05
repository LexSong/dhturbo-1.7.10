package dhturbo17;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;

import org.junit.jupiter.api.Test;

class ColumnRunsTest {

    @Test
    void runsRebuildTheColumn() {
        PrivateOverworld overworld = Vanilla.overworld(20261206L, WorldType.DEFAULT);
        List<ColumnRuns.Run> runs = new ArrayList<>();
        Block[] blocks = new Block[256];
        byte[] metas = new byte[256];
        int columns = 0;
        int runCount = 0;
        for (int chunkX = -2; chunkX < 2; chunkX++) {
            for (int chunkZ = -2; chunkZ < 2; chunkZ++) {
                Chunk chunk = overworld.chunk(chunkX, chunkZ);
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        ColumnRuns.read(chunk, x, z, blocks, metas);
                        ColumnRuns.of(blocks, metas, runs);
                        columns++;
                        runCount += runs.size();
                        // From the top down, without gaps, from the world top to the bedrock.
                        int expectedTop = 256;
                        for (ColumnRuns.Run run : runs) {
                            assertEquals(expectedTop, run.top);
                            for (int y = run.bottom; y < run.top; y++) {
                                assertSame(chunk.getBlock(x, y, z), run.block, "block at y " + y);
                                assertEquals(chunk.getBlockMetadata(x, y, z), run.meta, "meta at y " + y);
                            }
                            expectedTop = run.bottom;
                        }
                        assertEquals(0, expectedTop);
                        ColumnRuns.Run sky = runs.get(0);
                        assertSame(Blocks.air, sky.block);
                        assertEquals(15, sky.skyLight);
                        // The ground below the open sky is lit by it.
                        assertEquals(15, runs.get(1).skyLight);
                    }
                }
            }
        }
        System.out.printf("%.1f runs per column%n", (double) runCount / columns);
    }
}
