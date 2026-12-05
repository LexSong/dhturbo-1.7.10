package dhturbo17;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.biome.WorldChunkManager;
import net.minecraft.world.gen.NoiseGeneratorOctaves;
import net.minecraft.world.gen.NoiseGeneratorPerlin;
import net.minecraft.world.gen.layer.GenLayer;
import net.minecraft.world.gen.layer.GenLayerVoronoiZoom;
import net.minecraft.world.gen.layer.IntCache;

/**
 * Vanilla's overworld terrain at single columns, without generating chunks. Not thread-safe: use one per thread.
 *
 * <p>
 * Vanilla computes a chunk's terrain noise on a lattice, one corner every 4 blocks across and 8 up, and interpolates
 * between the corners. A column that stands on a corner needs only that corner's 33 values, and vanilla's noise
 * functions give the same values for a grid of one corner as for the chunk's 5 x 5. The result is vanilla's terrain and
 * biome surface without caves and ravines. The biome surface draws one random per column, where vanilla draws them in
 * order through the chunk, so the depth of the dirt and the bedrock pattern may differ.
 *
 * <p>
 * Vanilla's biome layers cost about 90 us per call plus 0.06 us per biome, far more than the noise. So the
 * low-resolution biomes come from one call for many corners (see loadBiomes), and each column's full-resolution biome
 * is zoomed from them here, without another call.
 */
public final class LatticeSampler {

    /**
     * The most corners per side that one loadBiomes call takes. Vanilla's IntCache keeps arrays the size of the largest
     * call: after 260 x 260 biomes a thread keeps 33 arrays, about 9 MB, but after 1028 x 1028 it keeps 64 arrays of 4
     * MB.
     */
    public static final int MAX_BIOME_SPAN = 256;
    private static final int SEA_LEVEL = 63;
    /**
     * A bound on the limit noise, after vanilla divides it by 512. Its 16 octaves weigh 1, 2, 4 ... 32768, 65535 in
     * all,
     * and improved Perlin noise stays within about 1.04; a quarter more is a margin.
     */
    private static final double LIMIT_BOUND = 65535.0D / 512.0D * 1.25D;

    private final World world;
    private final WorldChunkManager biomes;
    private final WorldType type;
    private final ColumnNoise minLimitNoise;
    private final ColumnNoise maxLimitNoise;
    private final ColumnNoise mainNoise;
    private final NoiseGeneratorPerlin stoneNoise;
    private final NoiseGeneratorOctaves depthNoise;
    /** Vanilla's weights for the 5 x 5 biomes around a corner. */
    private final float[] parabolicField = new float[25];
    /**
     * Vanilla's full-resolution biome layer is a GenLayerVoronoiZoom with seed 10 over the low-resolution layer (see
     * GenLayer.initializeAllBiomeGenerators). This one reads its low-resolution biomes from the grid.
     */
    private final GenLayerVoronoiZoom fullResolution;

    /** Low-resolution biomes of lattice cells gridX, gridZ to gridX + gridSpan - 1, gridZ + gridSpan - 1. */
    private BiomeGenBase[] grid;
    private int gridX;
    private int gridZ;
    private int gridSpan;
    private double[] depthValues;
    private double[] stoneValue;
    private final double[] density = new double[33];
    private final double[] falloff = new double[33];
    /** Levels whose sign the bound leaves open; see sampleDensity. */
    private final boolean[] open = new boolean[33];
    /** Chunk-sized, because the biome surface code indexes a whole chunk; only one column is ever filled. */
    private final Block[] surfaceBlocks = new Block[65536];
    private final byte[] surfaceMetas = new byte[65536];
    private final Random random = new Random();

    public LatticeSampler(PrivateOverworld overworld, long seed) {
        world = overworld.world;
        biomes = world.getWorldChunkManager();
        type = world.getWorldInfo()
            .getTerrainType();
        // The same generators as vanilla's ChunkProviderGenerate, drawn from the seed in the same order.
        Random seedRandom = new Random(seed);
        minLimitNoise = new ColumnNoise(new NoiseGeneratorOctaves(seedRandom, 16), 684.412D, 684.412D, 684.412D);
        maxLimitNoise = new ColumnNoise(new NoiseGeneratorOctaves(seedRandom, 16), 684.412D, 684.412D, 684.412D);
        mainNoise = new ColumnNoise(
            new NoiseGeneratorOctaves(seedRandom, 8),
            8.555150000000001D,
            4.277575000000001D,
            8.555150000000001D);
        stoneNoise = new NoiseGeneratorPerlin(seedRandom, 4);
        new NoiseGeneratorOctaves(seedRandom, 10); // vanilla's unused noiseGen5
        depthNoise = new NoiseGeneratorOctaves(seedRandom, 16);
        fullResolution = new GenLayerVoronoiZoom(10L, new GridLayer());
        fullResolution.initWorldGenSeed(seed);
        for (int j = -2; j <= 2; ++j) {
            for (int k = -2; k <= 2; ++k) {
                parabolicField[j + 2 + (k + 2) * 5] = 10.0F / MathHelper.sqrt_float((float) (j * j + k * k) + 0.2F);
            }
        }
    }

    /**
     * Loads the low-resolution biomes for corners latticeX to latticeX + span - 1 on each axis (corner c lies at block
     * 4
     * * c): the biomes at the corners and 2 more on each side, whose heights blend into theirs. column loads the biomes
     * around its own corner when they are not loaded already.
     */
    public void loadBiomes(int latticeX, int latticeZ, int span) {
        if (span > MAX_BIOME_SPAN) {
            throw new IllegalArgumentException("span " + span + " is over " + MAX_BIOME_SPAN);
        }
        gridX = latticeX - 2;
        gridZ = latticeZ - 2;
        gridSpan = span + 4;
        grid = biomes.getBiomesForGeneration(grid, gridX, gridZ, gridSpan, gridSpan);
    }

    private boolean biomesLoaded(int latticeX, int latticeZ) {
        return grid != null && latticeX - 2 >= gridX
            && latticeZ - 2 >= gridZ
            && latticeX + 3 <= gridX + gridSpan
            && latticeZ + 3 <= gridZ + gridSpan;
    }

    private BiomeGenBase lowResBiome(int latticeX, int latticeZ) {
        return grid[latticeX - gridX + (latticeZ - gridZ) * gridSpan];
    }

    /**
     * Fills blocks and metas (256 each, by y) with the column at block 4 * latticeX, 4 * latticeZ, after the biome
     * surface; air is Blocks.air. Returns the column's biome.
     */
    public BiomeGenBase column(int latticeX, int latticeZ, Block[] blocks, byte[] metas) {
        if (!biomesLoaded(latticeX, latticeZ)) {
            loadBiomes(latticeX, latticeZ, 1);
        }
        sampleDensity(latticeX, latticeZ);
        int chunkX = latticeX >> 2;
        int chunkZ = latticeZ >> 2;
        int x = (latticeX & 3) * 4;
        int z = (latticeZ & 3) * 4;
        int base = (x * 16 + z) * 256;
        // Vanilla interpolates 8 blocks up from each corner level by adding an eighth of the difference each block.
        for (int level = 0; level < 32; level++) {
            double value = density[level];
            double step = (density[level + 1] - value) * 0.125D;
            for (int dy = 0; dy < 8; dy++) {
                int y = level * 8 + dy;
                surfaceBlocks[base + y] = value > 0.0D ? Blocks.stone : y < SEA_LEVEL ? Blocks.water : null;
                surfaceMetas[base + y] = 0;
                value += step;
            }
        }
        int blockX = latticeX * 4;
        int blockZ = latticeZ * 4;
        // Vanilla's callers reset the IntCache before each use; otherwise the arrays it hands out are never reused.
        IntCache.resetIntCache();
        BiomeGenBase biome = BiomeGenBase.getBiome(fullResolution.getInts(blockX, blockZ, 1, 1)[0]);
        stoneValue = stoneNoise.func_151599_a(stoneValue, blockX, blockZ, 1, 1, 0.0625D, 0.0625D, 1.0D);
        random.setSeed(blockX * 341873128712L + blockZ * 132897987541L);
        // Vanilla's surface code swaps x and z within the chunk: the column at x, z is written by the call that gets
        // the block position chunk + z, chunk + x. The swapped position only feeds the ice temperature.
        biome.genTerrainBlocks(
            world,
            random,
            surfaceBlocks,
            surfaceMetas,
            chunkX * 16 + z,
            chunkZ * 16 + x,
            stoneValue[0]);
        for (int y = 0; y < 256; y++) {
            Block block = surfaceBlocks[base + y];
            blocks[y] = block == null ? Blocks.air : block;
            metas[y] = surfaceMetas[base + y];
            surfaceBlocks[base + y] = null;
        }
        return biome;
    }

    /**
     * Computes the corner's 33 densities with vanilla's arithmetic from ChunkProviderGenerate.func_147423_a, where the
     * column's blocks depend on them.
     *
     * <p>
     * A density is the limit noise minus a falloff that grows with the distance from the corner's base height. The
     * noise takes nearly all the time, but it stays within LIMIT_BOUND, so a level whose falloff is beyond the bound
     * has its sign without the noise: air above, stone below. The 8 blocks between two levels depend on the values of
     * both, but only on their signs when the signs agree. So only the levels the bound leaves open, and their
     * neighbours, get the noise; the others get a value of the right sign. ColumnNoise gives each level bit for bit
     * what vanilla's full column gives it, so the blocks stay exact.
     */
    private void sampleDensity(int latticeX, int latticeZ) {
        depthValues = depthNoise.generateNoiseOctaves(depthValues, latticeX, latticeZ, 1, 1, 200.0D, 200.0D, 0.5D);
        float variation = 0.0F;
        float height = 0.0F;
        float weightSum = 0.0F;
        BiomeGenBase center = lowResBiome(latticeX, latticeZ);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BiomeGenBase biome = lowResBiome(latticeX + dx, latticeZ + dz);
                float rootHeight = biome.rootHeight;
                float heightVariation = biome.heightVariation;
                if (type == WorldType.AMPLIFIED && rootHeight > 0.0F) {
                    rootHeight = 1.0F + rootHeight * 2.0F;
                    heightVariation = 1.0F + heightVariation * 4.0F;
                }
                float weight = parabolicField[dx + 2 + (dz + 2) * 5] / (rootHeight + 2.0F);
                if (biome.rootHeight > center.rootHeight) {
                    weight /= 2.0F;
                }
                variation += heightVariation * weight;
                height += rootHeight * weight;
                weightSum += weight;
            }
        }
        variation /= weightSum;
        height /= weightSum;
        variation = variation * 0.9F + 0.1F;
        height = (height * 4.0F - 1.0F) / 8.0F;
        double depth = depthValues[0] / 8000.0D;
        if (depth < 0.0D) {
            depth = -depth * 0.3D;
        }
        depth = depth * 3.0D - 2.0D;
        if (depth < 0.0D) {
            depth /= 2.0D;
            if (depth < -1.0D) {
                depth = -1.0D;
            }
            depth /= 1.4D;
            depth /= 2.0D;
        } else {
            if (depth > 1.0D) {
                depth = 1.0D;
            }
            depth /= 8.0D;
        }
        double baseHeight = height;
        double scale = variation;
        baseHeight += depth * 0.2D;
        baseHeight = baseHeight * 8.5D / 8.0D;
        double base = 8.5D + baseHeight * 4.0D;
        for (int level = 0; level < 33; level++) {
            double f = ((double) level - base) * 12.0D * 128.0D / 256.0D / scale;
            if (f < 0.0D) {
                f *= 4.0D;
            }
            falloff[level] = f;
            // Above level 29 vanilla blends the density toward -10, which keeps a negative one negative only.
            boolean air = f > LIMIT_BOUND;
            boolean stone = level <= 29 && f < -LIMIT_BOUND;
            open[level] = !air && !stone;
        }
        mainNoise.column(latticeX, latticeZ);
        minLimitNoise.column(latticeX, latticeZ);
        maxLimitNoise.column(latticeX, latticeZ);
        for (int level = 0; level < 33; level++) {
            boolean needed = open[level] || (level > 0 && open[level - 1]) || (level < 32 && open[level + 1]);
            density[level] = needed ? exactDensity(level) : falloff[level] > 0.0D ? -LIMIT_BOUND : LIMIT_BOUND;
        }
    }

    /** The density of the level from the noise, as vanilla computes it. */
    private double exactDensity(int level) {
        double blend = (mainNoise.at(level) / 10.0D + 1.0D) / 2.0D;
        // denormalizeClamp returns one limit alone when the blend is outside 0 to 1, so only that one is computed.
        double limit;
        if (blend < 0.0D) {
            limit = minLimitNoise.at(level) / 512.0D;
        } else if (blend > 1.0D) {
            limit = maxLimitNoise.at(level) / 512.0D;
        } else {
            limit = MathHelper
                .denormalizeClamp(minLimitNoise.at(level) / 512.0D, maxLimitNoise.at(level) / 512.0D, blend);
        }
        double value = limit - falloff[level];
        if (level > 29) {
            double top = (double) ((float) (level - 29) / 3.0F);
            value = value * (1.0D - top) + -10.0D * top;
        }
        return value;
    }

    /** The low-resolution biome layer, answered from the grid. */
    private final class GridLayer extends GenLayer {

        GridLayer() {
            super(0L);
        }

        @Override
        public int[] getInts(int x, int z, int width, int height) {
            int[] ids = IntCache.getIntCache(width * height);
            for (int dz = 0; dz < height; dz++) {
                for (int dx = 0; dx < width; dx++) {
                    ids[dx + dz * width] = lowResBiome(x + dx, z + dz).biomeID;
                }
            }
            return ids;
        }
    }
}
