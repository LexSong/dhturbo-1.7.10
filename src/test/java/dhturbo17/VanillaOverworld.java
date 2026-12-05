package dhturbo17;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Random;

import net.minecraft.entity.Entity;
import net.minecraft.init.Bootstrap;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.biome.WorldChunkManager;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.gen.ChunkProviderGenerate;
import net.minecraft.world.storage.WorldInfo;

import cpw.mods.fml.common.Loader;
import sun.misc.Unsafe;

/**
 * Vanilla's overworld generator without a server: real chunks of one seed, after terrain, biome surface, caves and
 * ravines, before decoration (trees, lakes, ores).
 */
final class VanillaOverworld {

    static {
        // Forge's block registry asks Loader.instance() which mod registers, and a real Loader needs Forge's class
        // loader. A Loader built without its constructor has no mod controller, so it answers none, and the registry
        // then gives the names vanilla's prefix "minecraft:".
        setField(Loader.class, null, "instance", allocate(Loader.class));
        // Fills the block and item registries; the Blocks and BiomeGenBase constants read them.
        Bootstrap.func_151354_b();
    }

    /**
     * Runs the registry bootstrap above. The Blocks constants are read once, when their class loads, so a test class
     * that touches Blocks in its own static fields must call this first.
     */
    static void bootstrap() {}

    final World world;
    final ChunkProviderGenerate generator;

    VanillaOverworld(long seed, WorldType type) {
        world = StubWorld.create(seed, type);
        // Map features off: structure generation loads saved structure data from the world's storage, which the stub
        // world lacks. Before decoration, structures only record where they start, so the blocks do not change.
        generator = new ChunkProviderGenerate(world, seed, false);
    }

    Chunk chunk(int chunkX, int chunkZ) {
        return generator.provideChunk(chunkX, chunkZ);
    }

    /** An object of the class, built without running a constructor. */
    static <T> T allocate(Class<T> type) {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            return type.cast(((Unsafe) unsafeField.get(null)).allocateInstance(type));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Sets a private or final field; target null for a static field. */
    static void setField(Class<?> owner, Object target, String name, Object value) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * A World built without its constructor, which wants a save handler and a server. The generator only asks it for
     * the seed, the world type and the biome source.
     */
    static final class StubWorld extends World {

        @SuppressWarnings("unused")
        private StubWorld() {
            // Never runs: create() allocates the object without a constructor.
            super(null, null, (WorldSettings) null, null, null);
        }

        static StubWorld create(long seed, WorldType type) {
            StubWorld world = allocate(StubWorld.class);
            world.worldInfo = new WorldInfo(
                new WorldSettings(seed, WorldSettings.GameType.SURVIVAL, true, false, type),
                "test");
            world.rand = new Random();
            // Lighting a new chunk notifies the renderers that watch the world: none here.
            world.worldAccesses = new ArrayList<>();
            WorldProvider provider = new WorldProviderSurface();
            provider.worldObj = world;
            provider.terrainType = type;
            provider.worldChunkMgr = new WorldChunkManager(seed, type);
            setField(World.class, world, "provider", provider);
            return world;
        }

        /**
         * The real World reads the biome from a loaded chunk when there is one, else from the biome source. A loaded
         * chunk holds what the biome source gave it, so reading the source alone gives the same biomes.
         */
        @Override
        public BiomeGenBase getBiomeGenForCoordsBody(int x, int z) {
            return provider.worldChunkMgr.getBiomeGenAt(x, z);
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            throw new UnsupportedOperationException();
        }

        @Override
        protected int func_152379_p() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Entity getEntityByID(int id) {
            throw new UnsupportedOperationException();
        }
    }
}
