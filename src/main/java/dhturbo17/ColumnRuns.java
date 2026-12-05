package dhturbo17;

import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.world.chunk.Chunk;

/** One column of a chunk as runs of equal blocks, the shape Distant Horizons stores. */
public final class ColumnRuns {

    /** Blocks from bottom (inclusive) to top (exclusive), with the light DH stores for them. */
    public static final class Run {

        public final int bottom;
        public final int top;
        public final Block block;
        public final int meta;
        public final int blockLight;
        public final int skyLight;

        Run(int bottom, int top, Block block, int meta, int blockLight, int skyLight) {
            this.bottom = bottom;
            this.top = top;
            this.block = block;
            this.meta = meta;
            this.blockLight = blockLight;
            this.skyLight = skyLight;
        }
    }

    private ColumnRuns() {}

    /**
     * Replaces the contents of runs with the column at chunk-relative x, z, from the top down.
     *
     * <p>
     * DH lights a run with the light just above its top block. Sky light here only falls straight down: 15 in the open,
     * less by each block's opacity below (3 per block of water), so caves stay dark. Block light is the run's own glow
     * (lava 15); its spread to the blocks around is not drawn.
     */
    public static void of(Chunk chunk, int x, int z, List<Run> runs) {
        runs.clear();
        int lightAbove = 15;
        int runTop = 256;
        Block runBlock = chunk.getBlock(x, 255, z);
        int runMeta = chunk.getBlockMetadata(x, 255, z);
        int runSky = lightAbove;
        for (int y = 254; y >= -1; y--) {
            lightAbove = Math.max(
                0,
                lightAbove - chunk.getBlock(x, y + 1, z)
                    .getLightOpacity());
            Block block = y >= 0 ? chunk.getBlock(x, y, z) : null;
            int meta = y >= 0 ? chunk.getBlockMetadata(x, y, z) : 0;
            if (block != runBlock || meta != runMeta || lightAbove != runSky) {
                runs.add(new Run(y + 1, runTop, runBlock, runMeta, runBlock.getLightValue(), runSky));
                runTop = y + 1;
                runBlock = block;
                runMeta = meta;
                runSky = lightAbove;
            }
        }
    }
}
