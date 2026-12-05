package dhturbo17;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.TreeMap;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;

import org.junit.jupiter.api.Test;

/** Checks the harness itself: vanilla's generator must run without a server and give the same chunk every time. */
class VanillaOverworldTest {

    private static final long SEED = 20261206L;

    @Test
    void sameChunkFromTwoGenerators() {
        Chunk a = Vanilla.overworld(SEED, WorldType.DEFAULT)
            .chunk(3, -5);
        Chunk b = Vanilla.overworld(SEED, WorldType.DEFAULT)
            .chunk(3, -5);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 0; y < 256; y++) {
                    assertSame(a.getBlock(x, y, z), b.getBlock(x, y, z), "block at " + x + " " + y + " " + z);
                }
            }
        }
    }

    @Test
    void chunksLookLikeTerrain() {
        PrivateOverworld overworld = Vanilla.overworld(SEED, WorldType.DEFAULT);
        Map<String, Integer> topBlocks = new TreeMap<>();
        Map<String, Integer> biomes = new TreeMap<>();
        int minTop = 256;
        int maxTop = -1;
        for (int chunkX = -4; chunkX < 4; chunkX++) {
            for (int chunkZ = -4; chunkZ < 4; chunkZ++) {
                Chunk chunk = overworld.chunk(chunkX, chunkZ);
                byte[] biomeIds = chunk.getBiomeArray();
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        assertSame(Blocks.bedrock, chunk.getBlock(x, 0, z));
                        int top = topY(chunk, x, z);
                        minTop = Math.min(minTop, top);
                        maxTop = Math.max(maxTop, top);
                        topBlocks
                            .merge(Block.blockRegistry.getNameForObject(chunk.getBlock(x, top, z)), 1, Integer::sum);
                        biomes.merge(BiomeGenBase.getBiome(biomeIds[z << 4 | x] & 255).biomeName, 1, Integer::sum);
                    }
                }
            }
        }
        System.out.println("Top y " + minTop + " to " + maxTop + "; top blocks " + topBlocks + "; biomes " + biomes);
        // Sea level is 63, so every column reaches at least the water surface at y 62.
        assertTrue(minTop >= 62, "lowest top " + minTop);
        assertTrue(maxTop < 200, "highest top " + maxTop);
    }

    /** The highest block that is not air. */
    static int topY(Chunk chunk, int x, int z) {
        for (int y = 255; y > 0; y--) {
            if (chunk.getBlock(x, y, z) != Blocks.air) {
                return y;
            }
        }
        return 0;
    }
}
