package dhturbo17;

import net.minecraft.init.Bootstrap;
import net.minecraft.world.WorldType;

import cpw.mods.fml.common.Loader;

/** Starts Minecraft's registries in a plain JUnit run, where Forge never loads. */
final class Vanilla {

    static {
        // Forge's block registry asks Loader.instance() which mod registers, and a real Loader needs Forge's class
        // loader. A Loader built without its constructor has no mod controller, so it answers none, and the registry
        // then gives the names vanilla's prefix "minecraft:".
        PrivateOverworld.setField(Loader.class, null, Loader.class, PrivateOverworld.allocate(Loader.class));
        // Fills the block and item registries; the Blocks and BiomeGenBase constants read them.
        Bootstrap.func_151354_b();
    }

    private Vanilla() {}

    /**
     * Runs the registry bootstrap above. The Blocks constants are read once, when their class loads, so a test class
     * that touches Blocks in its own static fields must call this first.
     */
    static void bootstrap() {}

    static PrivateOverworld overworld(long seed, WorldType type) {
        return new PrivateOverworld(seed, type);
    }
}
