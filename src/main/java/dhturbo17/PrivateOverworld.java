package dhturbo17;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Random;

import net.minecraft.entity.Entity;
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

import sun.misc.Unsafe;

/**
 * Vanilla's overworld generator on a world of its own: real chunks of one seed, after terrain, biome surface, caves and
 * ravines, before decoration (trees, lakes, ores). Not thread-safe: use one per thread.
 *
 * <p>
 * Vanilla's generator and its caves ask their world for biomes. The real world answers from biome layers that store the
 * current position in fields and from a biome cache in plain hash maps, both shared with the server thread. So each
 * PrivateOverworld has a stub world with its own biome layers.
 */
public final class PrivateOverworld {

    public final World world;
    public final ChunkProviderGenerate generator;

    public PrivateOverworld(long seed, WorldType type) {
        world = StubWorld.create(seed, type);
        // Map features off: structure generation loads saved structure data from the world's storage, which the stub
        // world lacks. Before decoration, structures only record where they start, so the blocks do not change.
        generator = new ChunkProviderGenerate(world, seed, false);
    }

    public Chunk chunk(int chunkX, int chunkZ) {
        return generator.provideChunk(chunkX, chunkZ);
    }

    /** An object of the class, built without running a constructor. */
    public static <T> T allocate(Class<T> type) {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            return type.cast(((Unsafe) unsafeField.get(null)).allocateInstance(type));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Sets the owner class's one field of the given type, even private or final; target null for a static field. */
    public static void setField(Class<?> owner, Object target, Class<?> fieldType, Object value) {
        try {
            fieldOfType(owner, fieldType).set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Reads the owner class's one field of the given type, even private; target null for a static field. */
    public static <T> T getField(Class<?> owner, Object target, Class<T> fieldType) {
        try {
            return fieldType.cast(fieldOfType(owner, fieldType).get(target));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Found by type, because in the game Minecraft's field names are obfuscated (World.provider is field_73011_w),
     * while tests run with readable names.
     */
    private static Field fieldOfType(Class<?> owner, Class<?> fieldType) {
        Field found = null;
        for (Field field : owner.getDeclaredFields()) {
            if (field.getType() == fieldType) {
                if (found != null) {
                    throw new IllegalStateException(owner + " has more than one field of " + fieldType);
                }
                found = field;
            }
        }
        if (found == null) {
            throw new IllegalStateException(owner + " has no field of " + fieldType);
        }
        found.setAccessible(true);
        return found;
    }

    /**
     * A World built without its constructor, which wants a save handler and a server. The generator only asks it for
     * the seed, the world type and biomes.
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
                "dhturbo17");
            world.rand = new Random();
            // Lighting a new chunk notifies the renderers that watch the world: none here.
            world.worldAccesses = new ArrayList<>();
            WorldProvider provider = new WorldProviderSurface();
            provider.worldObj = world;
            provider.terrainType = type;
            // The constructor fires Forge's biome layer event, so mods that add biomes this way (BuildCraft's oil
            // biomes) shape these layers as they shape the real world's.
            provider.worldChunkMgr = new WorldChunkManager(seed, type);
            setField(World.class, world, WorldProvider.class, provider);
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
