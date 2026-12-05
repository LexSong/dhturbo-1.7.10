package dhturbo17;

import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.chunk.storage.RegionFile;

/**
 * Chunks the real game generated: the test server's world, made by `just pregen`. Its chunks are decorated, so trees,
 * lakes, snow and ice stand on them.
 */
final class ServerChunks {

    /** The test server's world; its server.properties sets SEED. */
    private static final File REGIONS = new File("run/dhserver/world/region");
    static final long SEED = 20261206L;

    static {
        Vanilla.bootstrap();
    }

    /** Blocks decoration puts on the ground: the ground is the highest block that is not one of these. */
    static final Set<Block> DECORATION = new HashSet<>(
        Arrays.asList(
            Blocks.air,
            Blocks.log,
            Blocks.log2,
            Blocks.leaves,
            Blocks.leaves2,
            Blocks.tallgrass,
            Blocks.yellow_flower,
            Blocks.red_flower,
            Blocks.double_plant,
            Blocks.snow_layer,
            Blocks.reeds,
            Blocks.vine,
            Blocks.cactus,
            Blocks.pumpkin,
            Blocks.melon_block,
            Blocks.brown_mushroom,
            Blocks.red_mushroom,
            Blocks.waterlily,
            Blocks.deadbush,
            Blocks.cocoa));

    interface Visitor {

        /**
         * One decorated chunk: blocks indexed y << 8 | z << 4 | x like a chunk section, biomes z << 4 | x.
         */
        void chunk(int chunkX, int chunkZ, Block[] blocks, byte[] biomes);
    }

    private ServerChunks() {}

    /** Visits every decorated chunk; returns how many, 0 when the test server has no world yet. */
    static int forEach(Visitor visitor) throws IOException {
        File[] regionFiles = REGIONS.listFiles((dir, name) -> name.endsWith(".mca"));
        if (regionFiles == null) {
            return 0;
        }
        int chunks = 0;
        for (File regionFile : regionFiles) {
            String[] parts = regionFile.getName()
                .split("\\.");
            int regionX = Integer.parseInt(parts[1]);
            int regionZ = Integer.parseInt(parts[2]);
            RegionFile region = new RegionFile(regionFile);
            for (int localX = 0; localX < 32; localX++) {
                for (int localZ = 0; localZ < 32; localZ++) {
                    DataInputStream in = region.getChunkDataInputStream(localX, localZ);
                    if (in == null) {
                        continue;
                    }
                    NBTTagCompound level = CompressedStreamTools.read(in)
                        .getCompoundTag("Level");
                    // A chunk the game has not decorated yet waits for its neighbours; its blocks may still change.
                    if (!level.getBoolean("TerrainPopulated")) {
                        continue;
                    }
                    chunks++;
                    visitor.chunk(
                        regionX * 32 + localX,
                        regionZ * 32 + localZ,
                        blocks(level),
                        level.getByteArray("Biomes"));
                }
            }
            region.close();
        }
        return chunks;
    }

    /** Copies the column at x, z of a visited chunk's blocks into column, by y. */
    static void column(Block[] blocks, int x, int z, Block[] column) {
        for (int y = 0; y < 256; y++) {
            column[y] = blocks[y << 8 | z << 4 | x];
        }
    }

    /** The highest block of the column that decoration did not put there. */
    static int groundY(Block[] column) {
        for (int y = 255; y > 0; y--) {
            if (!DECORATION.contains(column[y])) {
                return y;
            }
        }
        return 0;
    }

    private static Block[] blocks(NBTTagCompound level) {
        Block[] blocks = new Block[65536];
        Arrays.fill(blocks, Blocks.air);
        NBTTagList sections = level.getTagList("Sections", 10);
        for (int i = 0; i < sections.tagCount(); i++) {
            NBTTagCompound section = sections.getCompoundTagAt(i);
            int base = (section.getByte("Y") & 255) << 12;
            byte[] low = section.getByteArray("Blocks");
            byte[] add = section.hasKey("Add", 7) ? section.getByteArray("Add") : null;
            for (int j = 0; j < 4096; j++) {
                int id = low[j] & 255;
                if (add != null) {
                    id |= ((add[j >> 1] >> ((j & 1) * 4)) & 15) << 8;
                }
                blocks[base | j] = Block.getBlockById(id);
            }
        }
        return blocks;
    }
}
