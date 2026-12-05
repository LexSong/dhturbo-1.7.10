package dhturbo17;

import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.WorldChunkManager;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.gen.ChunkProviderGenerate;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraft.world.gen.layer.IntCache;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiLevelLoadEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.seibel.distanthorizons.api.objects.DhApiResult;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;

@Mod(
    modid = "dhturbo17",
    version = Tags.VERSION,
    name = "DH Turbo 1.7.10",
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:distanthorizons")
public class DhTurbo17 {

    public static final Logger LOG = LogManager.getLogger("dhturbo17");

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        // Ends with "(per thread, dhturbo17)" once IntCacheMixin is applied; another mod's patch could keep it out.
        LOG.info("Vanilla IntCache: {}", IntCache.getCacheSizes());
        DhApi.events.bind(DhApiLevelLoadEvent.class, new DhApiLevelLoadEvent() {

            @Override
            public void onLevelLoad(DhApiEventParam<EventParam> event) {
                levelLoaded(event.value.levelWrapper);
            }
        });
    }

    private static void levelLoaded(IDhApiLevelWrapper levelWrapper) {
        // DH also fires this for the client's copy of a level, which generates nothing.
        if (!(levelWrapper.getWrappedMcObject() instanceof WorldServer world) || world.provider.dimensionId != 0) {
            return;
        }
        // PrivateOverworld rebuilds vanilla's generator and biome source, so a world that uses others (a terrain mod, a
        // modded world type) stays with DH's own generator.
        IChunkProvider generator = ((ChunkProviderServer) world.getChunkProvider()).currentChunkProvider;
        if (generator.getClass() != ChunkProviderGenerate.class || world.getWorldChunkManager()
            .getClass() != WorldChunkManager.class) {
            LOG.info(
                "Leaving {} to Distant Horizons: its generator is {} with {}",
                levelWrapper.getDimensionName(),
                generator.getClass()
                    .getName(),
                world.getWorldChunkManager()
                    .getClass()
                    .getName());
            return;
        }
        // DH fires this event on the server thread, where Trees must grow its samples.
        Trees trees = new Trees(world.getSeed());
        if (!trees.failed.isEmpty()) {
            LOG.warn("No distant trees for biomes whose tree generators failed: {}", trees.failed);
        }
        TurboGenerator turbo = new TurboGenerator(
            levelWrapper,
            world.getSeed(),
            world.getWorldInfo()
                .getTerrainType(),
            trees);
        DhApiResult<Void> result = DhApi.worldGenOverrides.registerWorldGeneratorOverride(levelWrapper, turbo);
        if (result.success) {
            LOG.info("Generating distant terrain of {} with DH Turbo 1.7.10", levelWrapper.getDimensionName());
        } else {
            LOG.warn(
                "Distant Horizons refused the generator for {}: {}",
                levelWrapper.getDimensionName(),
                result.message);
        }
    }
}
