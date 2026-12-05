package dhturbo17;

import net.minecraft.block.Block;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeGenBase;

import org.junit.jupiter.api.Test;

/** How long vanilla takes per chunk, by stage. */
class ChunkCostTest {

    @Test
    void chunkCost() {
        PrivateOverworld overworld = Vanilla.overworld(20261206L, WorldType.DEFAULT);
        int side = 24;
        // Warm up the JIT first; the first chunks are many times slower.
        for (int i = 0; i < 2; i++) {
            long full = 0, terrain = 0, surface = 0;
            for (int cx = 0; cx < side; cx++) {
                for (int cz = 0; cz < side; cz++) {
                    int x = cx + i * 100;
                    long t0 = System.nanoTime();
                    overworld.chunk(x, cz);
                    long t1 = System.nanoTime();
                    Block[] blocks = new Block[65536];
                    overworld.generator.func_147424_a(x, cz, blocks);
                    long t2 = System.nanoTime();
                    BiomeGenBase[] biomes = overworld.world.getWorldChunkManager()
                        .loadBlockGeneratorData(null, x * 16, cz * 16, 16, 16);
                    overworld.generator.replaceBlocksForBiome(x, cz, blocks, new byte[65536], biomes);
                    long t3 = System.nanoTime();
                    full += t1 - t0;
                    terrain += t2 - t1;
                    surface += t3 - t2;
                }
            }
            int n = side * side;
            System.out.printf(
                "pass %d: whole chunk %.2f ms, terrain noise %.2f ms, biome surface %.2f ms, rest (caves, ravines, lighting) %.2f ms%n",
                i,
                full / 1e6 / n,
                terrain / 1e6 / n,
                surface / 1e6 / n,
                (full - terrain - surface) / 1e6 / n);
        }
        System.out.println("Java " + System.getProperty("java.version"));
    }

    /** What a 64 x 64 tile costs from LatticeSampler, with one biome call per tile as TurboGenerator makes it. */
    @Test
    void latticeTileCost() {
        PrivateOverworld overworld = Vanilla.overworld(20261206L, WorldType.DEFAULT);
        LatticeSampler sampler = new LatticeSampler(overworld, 20261206L);
        Block[] blocks = new Block[256];
        byte[] metas = new byte[256];
        for (int pass = 0; pass < 2; pass++) {
            for (int step : new int[] { 1, 2, 4 }) {
                int originX = (pass * 10 + step) * 1000;
                long t0 = System.nanoTime();
                sampler.loadBiomes(originX, 0, 63 * step + 1);
                long t1 = System.nanoTime();
                for (int i = 0; i < 64; i++) {
                    for (int j = 0; j < 64; j++) {
                        sampler.column(originX + i * step, j * step, blocks, metas);
                    }
                }
                long t2 = System.nanoTime();
                System.out.printf(
                    "pass %d: columns %d blocks wide, %.0f ms per 64 x 64 tile, of which biomes %.0f ms%n",
                    pass,
                    step * 4,
                    (t2 - t0) / 1e6,
                    (t1 - t0) / 1e6);
            }
        }
    }
}
