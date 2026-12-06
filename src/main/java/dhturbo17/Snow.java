package dhturbo17;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.world.biome.BiomeGenBase;

/**
 * The snow and ice that ChunkProviderGenerate.populate adds as its last step. That step reads only the column itself
 * and the biome's temperature, so it gives the game's result exactly, on the trees too.
 */
public final class Snow {

    /** World.canBlockFreezeBody and canSnowAtBody allow ice and snow at this temperature and below. */
    private static final float FREEZING = 0.15F;

    private Snow() {}

    /**
     * Freezes the top water and lays snow on the column at block x, z: blocks and metas by y, as LatticeSampler gives
     * them. Generated terrain has no block light, so the light checks of the game always pass.
     */
    public static void apply(int x, int z, BiomeGenBase biome, Block[] blocks, byte[] metas) {
        // Chunk.getPrecipitationHeight: the block above the highest one that blocks movement or is liquid.
        int top = 255;
        while (top > 0 && !blocks[top].getMaterial()
            .blocksMovement()
            && !blocks[top].getMaterial()
                .isLiquid()) {
            top--;
        }
        if (top == 0) {
            return;
        }
        Block surface = blocks[top];
        if ((surface == Blocks.water || surface == Blocks.flowing_water) && metas[top] == 0
            && biome.getFloatTemperature(x, top, z) <= FREEZING) {
            surface = Blocks.ice;
            blocks[top] = surface;
        }
        int above = top + 1;
        if (above < 256 && blocks[above].getMaterial() == Material.air
            && biome.getFloatTemperature(x, above, z) <= FREEZING
            && holdsSnow(surface, metas[top])) {
            blocks[above] = Blocks.snow_layer;
            metas[above] = 0;
        }
    }

    /** BlockSnow.canPlaceBlockAt, for the block below the snow. */
    private static boolean holdsSnow(Block block, byte meta) {
        if (block == Blocks.ice || block == Blocks.packed_ice) {
            return false;
        }
        if (block.getMaterial() == Material.leaves) {
            return true;
        }
        if (block == Blocks.snow_layer && (meta & 7) == 7) {
            return true;
        }
        return block.isOpaqueCube() && block.getMaterial()
            .blocksMovement();
    }
}
