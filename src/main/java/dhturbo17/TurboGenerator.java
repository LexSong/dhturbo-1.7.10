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
 * Fills DH's tiles from real chunks of a private vanilla generator per thread. A chunk gives every column of a tile
 * that falls in it, so a tile costs at most one chunk per column: 4096 chunks for columns 16 blocks wide or wider.
 */
public class TurboGenerator implements IDhApiWorldGenerator {

    /** DH's coarsest detail level: columns 4096 blocks wide. */
    private static final byte MAX_DETAIL = 12;
    /**
     * On 1.7.10 DH has no surface generator, so it forces its plan to CHUNKS_ONLY and wants every column at FEATURES.
     * A column at an earlier step counts as unfinished, and DH would ask for it again.
     */
    private static final EDhApiWorldGenerationStep STEP = EDhApiWorldGenerationStep.FEATURES;

    private final IDhApiLevelWrapper levelWrapper;
    private final ThreadLocal<PrivateOverworld> overworlds;
    /** Keyed by block id << 4 | meta. */
    private final Map<Integer, IDhApiBlockStateWrapper> blockWrappers = new ConcurrentHashMap<>();
    private final Map<Integer, IDhApiBiomeWrapper> biomeWrappers = new ConcurrentHashMap<>();

    public TurboGenerator(IDhApiLevelWrapper levelWrapper, long seed, WorldType type) {
        this.levelWrapper = levelWrapper;
        this.overworlds = ThreadLocal.withInitial(() -> new PrivateOverworld(seed, type));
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
        PrivateOverworld overworld = overworlds.get();
        int width = dataSource.getWidthInDataColumns();
        // Tiles start on a chunk corner, so with narrow columns every chunk holds a square of them.
        int perChunk = Math.max(1, 16 / spacing);
        List<ColumnRuns.Run> runs = new ArrayList<>();
        List<DhApiTerrainDataPoint> points = new ArrayList<>();
        for (int chunkI = 0; chunkI < width; chunkI += perChunk) {
            for (int chunkJ = 0; chunkJ < width; chunkJ += perChunk) {
                Chunk chunk = overworld.chunk((minX + chunkI * spacing) >> 4, (minZ + chunkJ * spacing) >> 4);
                byte[] biomes = chunk.getBiomeArray();
                for (int i = chunkI; i < chunkI + perChunk; i++) {
                    for (int j = chunkJ; j < chunkJ + perChunk; j++) {
                        int x = (minX + i * spacing) & 15;
                        int z = (minZ + j * spacing) & 15;
                        ColumnRuns.of(chunk, x, z, runs);
                        IDhApiBiomeWrapper biome = biomeWrapper(biomes[z << 4 | x] & 255);
                        points.clear();
                        for (ColumnRuns.Run run : runs) {
                            points.add(
                                DhApiTerrainDataPoint.create(
                                    (byte) 0,
                                    run.blockLight,
                                    run.skyLight,
                                    run.bottom,
                                    run.top,
                                    blockWrapper(run.block, run.meta),
                                    biome));
                        }
                        dataSource.setApiDataPointColumn(i, j, STEP, points);
                    }
                }
            }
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
