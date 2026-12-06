package dhturbo17;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiDistantGeneratorMode;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGeneratorReturnType;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBiomeWrapper;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper;
import com.seibel.distanthorizons.api.interfaces.override.worldGenerator.IDhApiWorldGenerator;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;
import com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource;

/**
 * Fills DH's tiles with vanilla's terrain, on a private generator per thread. Columns 1 or 2 blocks wide come from real
 * chunks, exact with caves and ravines: a tile needs 16 or 64 of them. Wider columns stand on corners of vanilla's
 * terrain lattice and come from LatticeSampler, at about the same cost at every width.
 */
public class TurboGenerator implements IDhApiWorldGenerator {

    /** DH's coarsest detail level: columns 4096 blocks wide. */
    private static final byte MAX_DETAIL = 12;
    /**
     * On 1.7.10 DH has no surface generator, so it forces its plan to CHUNKS_ONLY and wants every column at FEATURES.
     * A column at an earlier step counts as unfinished, and DH would ask for it again.
     */
    private static final EDhApiWorldGenerationStep STEP = EDhApiWorldGenerationStep.FEATURES;
    /** Vanilla's terrain lattice has a corner every 4 blocks; wider columns come from LatticeSampler. */
    private static final int LATTICE_SPACING = 4;

    private final IDhApiLevelWrapper levelWrapper;
    private final ThreadLocal<Worker> workers;
    private final Trees trees;
    /** Keyed by block id << 4 | meta. */
    private final Map<Integer, IDhApiBlockStateWrapper> blockWrappers = new ConcurrentHashMap<>();
    private final Map<Integer, IDhApiBiomeWrapper> biomeWrappers = new ConcurrentHashMap<>();

    public TurboGenerator(IDhApiLevelWrapper levelWrapper, long seed, WorldType type, Trees trees) {
        this.levelWrapper = levelWrapper;
        this.trees = trees;
        this.workers = ThreadLocal.withInitial(() -> new Worker(seed, type));
    }

    @Override
    public byte getSmallestDataDetailLevel() {
        return 0;
    }

    @Override
    public byte getLargestDataDetailLevel() {
        return MAX_DETAIL;
    }

    @Override
    public EDhApiWorldGeneratorReturnType getReturnType() {
        return EDhApiWorldGeneratorReturnType.API_DATA_SOURCES;
    }

    @Override
    public CompletableFuture<Void> generateLod(int chunkPosMinX, int chunkPosMinZ, int lodPosX, int lodPosZ,
        byte detailLevel, IDhApiFullDataSource dataSource, EDhApiDistantGeneratorMode generatorMode,
        ExecutorService threadPool, Consumer<IDhApiFullDataSource> resultConsumer) {
        return CompletableFuture.runAsync(() -> {
            try {
                fill(chunkPosMinX * 16, chunkPosMinZ * 16, 1 << detailLevel, dataSource);
            } catch (RuntimeException | Error e) {
                // DH drops a failed future without a word, and the tile is only a hole in the horizon.
                DhTurbo17.LOG.error(
                    "Failed to generate LOD tile at chunk {} {}, detail {}",
                    chunkPosMinX,
                    chunkPosMinZ,
                    detailLevel,
                    e);
                throw e;
            }
            resultConsumer.accept(dataSource);
        }, threadPool);
    }

    /** Fills the tile whose first column starts at block minX, minZ; each column is spacing blocks wide. */
    private void fill(int minX, int minZ, int spacing, IDhApiFullDataSource dataSource) {
        Worker worker = workers.get();
        int width = dataSource.getWidthInDataColumns();
        if (spacing < LATTICE_SPACING) {
            fillFromChunks(worker, minX, minZ, spacing, width, dataSource);
            return;
        }
        // Lattice corners from one column of the tile to the next.
        int step = spacing / LATTICE_SPACING;
        // Squares of block x block columns share one call for their biomes, as LatticeSampler.loadBiomes allows. A
        // square under 8 x 8 columns costs more per column than the call per column that column() makes itself.
        int block = Math.min(width, (LatticeSampler.MAX_BIOME_SPAN - 1) / step + 1);
        boolean shareBiomes = block >= 8;
        if (!shareBiomes) {
            block = width;
        }
        for (int blockI = 0; blockI < width; blockI += block) {
            for (int blockJ = 0; blockJ < width; blockJ += block) {
                if (shareBiomes) {
                    worker.sampler.loadBiomes(
                        (minX + blockI * spacing) >> 2,
                        (minZ + blockJ * spacing) >> 2,
                        (block - 1) * step + 1);
                }
                for (int i = blockI; i < blockI + block; i++) {
                    for (int j = blockJ; j < blockJ + block; j++) {
                        int x = minX + i * spacing;
                        int z = minZ + j * spacing;
                        BiomeGenBase biome = worker.sampler.column(x >> 2, z >> 2, worker.blocks, worker.metas);
                        emit(worker, i, j, x, z, biome, dataSource);
                    }
                }
            }
        }
    }

    /**
     * Columns 1 or 2 blocks wide fall between lattice corners, so they come from real chunks. Tiles start on a chunk
     * corner, so every chunk holds a square of columns.
     */
    private void fillFromChunks(Worker worker, int minX, int minZ, int spacing, int width,
        IDhApiFullDataSource dataSource) {
        int perChunk = 16 / spacing;
        for (int chunkI = 0; chunkI < width; chunkI += perChunk) {
            for (int chunkJ = 0; chunkJ < width; chunkJ += perChunk) {
                Chunk chunk = worker.overworld.chunk((minX + chunkI * spacing) >> 4, (minZ + chunkJ * spacing) >> 4);
                byte[] biomes = chunk.getBiomeArray();
                for (int i = chunkI; i < chunkI + perChunk; i++) {
                    for (int j = chunkJ; j < chunkJ + perChunk; j++) {
                        int x = minX + i * spacing;
                        int z = minZ + j * spacing;
                        ColumnRuns.read(chunk, x & 15, z & 15, worker.blocks, worker.metas);
                        BiomeGenBase biome = BiomeGenBase.getBiome(biomes[(z & 15) << 4 | (x & 15)] & 255);
                        emit(worker, i, j, x, z, biome, dataSource);
                    }
                }
            }
        }
    }

    /**
     * Adds trees, snow and ice to the worker's current column, at block x, z, and writes it to the tile's column i, j.
     */
    private void emit(Worker worker, int i, int j, int x, int z, BiomeGenBase biome, IDhApiFullDataSource dataSource) {
        trees.apply(x, z, biome, worker.blocks, worker.metas);
        Snow.apply(x, z, biome, worker.blocks, worker.metas);
        ColumnRuns.of(worker.blocks, worker.metas, worker.runs);
        IDhApiBiomeWrapper biomeWrapper = biomeWrapper(biome.biomeID);
        worker.points.clear();
        for (ColumnRuns.Run run : worker.runs) {
            worker.points.add(
                DhApiTerrainDataPoint.create(
                    (byte) 0,
                    run.blockLight,
                    run.skyLight,
                    run.bottom,
                    run.top,
                    blockWrapper(run.block, run.meta),
                    biomeWrapper));
        }
        dataSource.setApiDataPointColumn(i, j, STEP, worker.points);
    }

    /** What one generator thread works with. */
    private static final class Worker {

        final PrivateOverworld overworld;
        final LatticeSampler sampler;
        final Block[] blocks = new Block[256];
        final byte[] metas = new byte[256];
        final List<ColumnRuns.Run> runs = new ArrayList<>();
        final List<DhApiTerrainDataPoint> points = new ArrayList<>();

        Worker(long seed, WorldType type) {
            overworld = new PrivateOverworld(seed, type);
            sampler = new LatticeSampler(overworld, seed);
        }
    }

    private IDhApiBlockStateWrapper blockWrapper(Block block, int meta) {
        int id = Block.getIdFromBlock(block);
        return blockWrappers.computeIfAbsent(
            id << 4 | meta,
            key -> block == Blocks.air ? DhApi.Delayed.wrapperFactory.getAirBlockStateWrapper()
                : DhApi.Delayed.wrapperFactory.getBlockStateWrapper(new Object[] { block, meta, id }, levelWrapper));
    }

    private IDhApiBiomeWrapper biomeWrapper(int biomeId) {
        return biomeWrappers.computeIfAbsent(
            biomeId,
            key -> DhApi.Delayed.wrapperFactory
                .getBiomeWrapper(new Object[] { BiomeGenBase.getBiome(biomeId) }, levelWrapper));
    }

    @Override
    public void preGeneratorTaskStart() {}

    @Override
    public void close() {}
}
