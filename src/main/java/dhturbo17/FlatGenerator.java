package dhturbo17;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.biome.BiomeGenBase;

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

/** Spike: stone up to y 64 everywhere, to check that DH on 1.7.10 asks a registered generator for its tiles. */
public class FlatGenerator implements IDhApiWorldGenerator {

    private static final int GROUND = 64;
    /** DH's coarsest detail level: columns 4096 blocks wide. */
    private static final byte MAX_DETAIL = 12;
    /**
     * On 1.7.10 DH has no surface generator, so it forces its plan to CHUNKS_ONLY and wants every column at FEATURES.
     * A column at an earlier step counts as unfinished, and DH would ask for it again.
     */
    private static final EDhApiWorldGenerationStep STEP = EDhApiWorldGenerationStep.FEATURES;

    private final IDhApiLevelWrapper levelWrapper;

    public FlatGenerator(IDhApiLevelWrapper levelWrapper) {
        this.levelWrapper = levelWrapper;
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
                fill(dataSource);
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

    private void fill(IDhApiFullDataSource dataSource) {
        IDhApiBiomeWrapper plains = DhApi.Delayed.wrapperFactory
            .getBiomeWrapper(new Object[] { BiomeGenBase.plains }, levelWrapper);
        IDhApiBlockStateWrapper stone = DhApi.Delayed.wrapperFactory
            .getBlockStateWrapper(new Object[] { Blocks.stone, 0, Block.getIdFromBlock(Blocks.stone) }, levelWrapper);
        IDhApiBlockStateWrapper air = DhApi.Delayed.wrapperFactory.getAirBlockStateWrapper();
        List<DhApiTerrainDataPoint> column = new ArrayList<>();
        // DH draws air without sky light as black, so the air above the ground needs full sky light.
        column.add(DhApiTerrainDataPoint.create((byte) 0, 0, 0, 0, GROUND, stone, plains));
        column.add(DhApiTerrainDataPoint.create((byte) 0, 0, 15, GROUND, levelWrapper.getMaxHeight(), air, plains));
        int width = dataSource.getWidthInDataColumns();
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < width; z++) {
                dataSource.setApiDataPointColumn(x, z, STEP, new ArrayList<>(column));
            }
        }
    }

    @Override
    public void preGeneratorTaskStart() {}

    @Override
    public void close() {}
}
