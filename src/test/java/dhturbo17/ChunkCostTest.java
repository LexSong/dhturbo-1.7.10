package dhturbo17;

import net.minecraft.block.Block;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeGenBase;

import org.junit.jupiter.api.Test;

/** How long vanilla takes per chunk, by stage. */
class ChunkCostTest {

    @Test
    void chunkCost() {
        VanillaOverworld overworld = new VanillaOverworld(20261206L, WorldType.DEFAULT);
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
}
