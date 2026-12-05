package dhturbo17;

import java.util.ArrayList;
import java.util.List;

/**
 * Vanilla's IntCache, one per thread. Vanilla keeps one in static fields: the biome layers take arrays from it and
 * resetIntCache() hands every array back, also those another thread still fills. Biomes computed on two threads then
 * overwrite each other, and our generator threads run beside the server thread. IntCacheMixin routes vanilla's static
 * methods here. The logic is vanilla's.
 */
public final class ThreadIntCache {

    private static final ThreadLocal<ThreadIntCache> CACHES = ThreadLocal.withInitial(ThreadIntCache::new);

    private int largeSize = 256;
    private final List<int[]> freeSmall = new ArrayList<>();
    private final List<int[]> inUseSmall = new ArrayList<>();
    private final List<int[]> freeLarge = new ArrayList<>();
    private final List<int[]> inUseLarge = new ArrayList<>();

    public static ThreadIntCache get() {
        return CACHES.get();
    }

    public int[] take(int size) {
        int[] array;
        if (size <= 256) {
            array = freeSmall.isEmpty() ? new int[256] : freeSmall.remove(freeSmall.size() - 1);
            inUseSmall.add(array);
            return array;
        }
        if (size > largeSize) {
            largeSize = size;
            freeLarge.clear();
            inUseLarge.clear();
        }
        array = freeLarge.isEmpty() ? new int[largeSize] : freeLarge.remove(freeLarge.size() - 1);
        inUseLarge.add(array);
        return array;
    }

    public void reset() {
        // Vanilla drops one free array of each size on every reset.
        if (!freeLarge.isEmpty()) {
            freeLarge.remove(freeLarge.size() - 1);
        }
        if (!freeSmall.isEmpty()) {
            freeSmall.remove(freeSmall.size() - 1);
        }
        freeLarge.addAll(inUseLarge);
        freeSmall.addAll(inUseSmall);
        inUseLarge.clear();
        inUseSmall.clear();
    }

    public String sizes() {
        return "cache: " + freeLarge.size()
            + ", tcache: "
            + freeSmall.size()
            + ", allocated: "
            + inUseLarge.size()
            + ", tallocated: "
            + inUseSmall.size()
            + " (per thread, dhturbo17)";
    }
}
