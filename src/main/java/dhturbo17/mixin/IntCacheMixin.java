package dhturbo17.mixin;

import net.minecraft.world.gen.layer.IntCache;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import dhturbo17.ThreadIntCache;

@Mixin(IntCache.class)
public abstract class IntCacheMixin {

    /**
     * @author dhturbo17
     * @reason one cache per thread, see ThreadIntCache
     */
    @Overwrite
    public static int[] getIntCache(int size) {
        return ThreadIntCache.get()
            .take(size);
    }

    /**
     * @author dhturbo17
     * @reason one cache per thread, see ThreadIntCache
     */
    @Overwrite
    public static void resetIntCache() {
        ThreadIntCache.get()
            .reset();
    }

    /**
     * @author dhturbo17
     * @reason one cache per thread, see ThreadIntCache
     */
    @Overwrite
    public static String getCacheSizes() {
        return ThreadIntCache.get()
            .sizes();
    }
}
