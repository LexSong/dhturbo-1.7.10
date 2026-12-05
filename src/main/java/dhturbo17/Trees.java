package dhturbo17;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.gen.feature.WorldGenAbstractTree;

/**
 * Stand-ins for the trees that decoration grows, drawn into columns of terrain without decoration.
 *
 * <p>
 * Vanilla places trees with the chunk's random sequence. Earlier decoration steps (lakes, dungeons, ores) advance that
 * sequence by amounts that depend on the world's blocks, so the real positions cannot be predicted. Instead a hash of
 * the position places trees at the density the biome asks for, BiomeDecorator.treesPerChunk. Their shapes are real:
 * each biome's own tree generators grow sample trees once into a private world, and every placed tree is one of those
 * samples. A column samples the tree at its position, so wide columns show the right share of canopy on average.
 */
public final class Trees {

    /** Sample trees grown per biome. */
    private static final int SAMPLES = 32;

    private final long seed;
    /** By biome id; null for a biome without trees. */
    private final Look[] looks = new Look[256];
    /** Biomes whose decorator asks for trees but whose generators grew none in the private world. */
    public final List<String> failed = new ArrayList<>();

    /**
     * Grows the sample trees. Call it on the server thread: vanilla's tree generators keep state in fields, and some
     * biomes hand out one shared generator, which the server thread uses to decorate chunks.
     */
    public Trees(long seed) {
        this.seed = seed;
        TreeWorld world = TreeWorld.create();
        Random random = new Random(seed);
        for (BiomeGenBase biome : BiomeGenBase.getBiomeGenArray()) {
            if (biome == null || biome.theBiomeDecorator == null) {
                continue;
            }
            double attempts = attempts(biome);
            if (attempts <= 0) {
                continue;
            }
            List<Stamp> stamps = new ArrayList<>();
            for (int i = 0; i < SAMPLES; i++) {
                world.clear();
                try {
                    WorldGenAbstractTree generator = biome.func_150567_a(random);
                    generator.setScale(1.0D, 1.0D, 1.0D);
                    if (generator.generate(world, random, 0, TreeWorld.GROUND_Y, 0)) {
                        Stamp stamp = world.stamp();
                        if (stamp != null) {
                            stamps.add(stamp);
                        }
                    }
                } catch (RuntimeException e) {
                    // A modded generator that needs more of a world than TreeWorld offers: no sample.
                }
            }
            if (stamps.isEmpty()) {
                failed.add(biome.biomeName);
            } else {
                looks[biome.biomeID] = new Look(attempts, stamps.toArray(new Stamp[0]));
            }
        }
    }

    /** How many trees the biome tries to grow per chunk, on average. */
    private static double attempts(BiomeGenBase biome) {
        // Roofed Forest and its M variant set treesPerChunk below 0 and try trees in their own decorate(): one in
        // each cell of a 4 x 4 grid per chunk, but a huge mushroom instead in 1 of 20 cells.
        BiomeGenBase roofed = BiomeGenBase.roofedForest;
        if (biome == roofed || biome.biomeID == roofed.biomeID + 128) {
            return 16 * 19 / 20.0D;
        }
        // The decorator tries treesPerChunk trees, and one more in a tenth of the chunks; below 0 it tries none.
        int perChunk = biome.theBiomeDecorator.treesPerChunk;
        return perChunk < 0 ? 0 : perChunk + 0.1D;
    }

    /**
     * Adds the tree that stands over the column at block x, z: blocks and metas by y, as LatticeSampler gives them.
     * Like
     * a sapling, a tree needs grass or dirt with air above, here in the column itself; it fills only air.
     */
    public void apply(int x, int z, BiomeGenBase biome, Block[] blocks, byte[] metas) {
        Look look = looks[biome.biomeID];
        if (look == null) {
            return;
        }
        int ground = 255;
        while (ground > 0 && blocks[ground] == Blocks.air) {
            ground--;
        }
        if (ground == 255 || (blocks[ground] != Blocks.grass && blocks[ground] != Blocks.dirt)) {
            return;
        }
        Run[] column = look.columnAt(seed, x, z);
        if (column == null) {
            return;
        }
        for (Run run : column) {
            for (int y = ground + 1 + run.from; y < ground + 1 + run.to && y < 256; y++) {
                if (blocks[y] == Blocks.air) {
                    blocks[y] = run.block;
                    metas[y] = run.meta;
                }
            }
        }
    }

    /** A run of one block in a tree's column, in blocks above the ground: from inclusive, to exclusive. */
    private static final class Run {

        final int from;
        final int to;
        final Block block;
        final byte meta;

        Run(int from, int to, Block block, byte meta) {
            this.from = from;
            this.to = to;
            this.block = block;
            this.meta = meta;
        }
    }

    /** One grown tree: its columns around the trunk, each a list of runs, lowest first. */
    private static final class Stamp {

        final int radius;
        /** By (dx + radius) * (2 * radius + 1) + dz + radius; null where the tree has nothing. */
        final Run[][] columns;

        Stamp(int radius, Run[][] columns) {
            this.radius = radius;
            this.columns = columns;
        }

        Run[] column(int dx, int dz) {
            if (Math.abs(dx) > radius || Math.abs(dz) > radius) {
                return null;
            }
            return columns[(dx + radius) * (2 * radius + 1) + dz + radius];
        }
    }

    /** A biome's trees: how many per chunk and what they look like. */
    private static final class Look {

        final Stamp[] stamps;
        final int radius;
        /** Each cell of cell x cell blocks holds at most one tree, with this chance. */
        final int cell;
        final double chance;

        /** @param attempts trees the decorator tries per chunk, on average */
        Look(double attempts, Stamp[] stamps) {
            this.stamps = stamps;
            int radius = 0;
            double footprint = 0;
            for (Stamp stamp : stamps) {
                radius = Math.max(radius, stamp.radius);
                for (Run[] column : stamp.columns) {
                    footprint += column == null ? 0 : 1;
                }
            }
            this.radius = radius;
            footprint /= stamps.length;
            // The decorator tries each tree on the column's top block, and under canopy that is a leaf, so the try
            // fails. With covered share c each try succeeds with chance 1 - c and adds (1 - c) * footprint / 256, so
            // the cover grows to k / (1 + k), with k = attempts * footprint / 256. Trees placed independently cover
            // 1 - e^-k', so k' = ln(1 + k) gives the same cover.
            double k = attempts * footprint / 256.0D;
            double perChunk = attempts * Math.log1p(k) / k;
            // The largest cell whose chance stays at most 1, so dense forests keep their density.
            cell = Math.max(2, Math.min(16, (int) Math.sqrt(256.0D / perChunk)));
            chance = Math.min(1.0D, perChunk * cell * cell / 256.0D);
        }

        /**
         * The column at block x, z of the first tree that reaches it, or null. In the game the first tree takes the
         * space and later ones that would overlap it fail; the hash bits that decide the chance also give the order.
         */
        Run[] columnAt(long seed, int x, int z) {
            int cellX = Math.floorDiv(x, cell);
            int cellZ = Math.floorDiv(z, cell);
            int reach = (radius + cell - 1) / cell;
            Run[] best = null;
            long bestOrder = Long.MAX_VALUE;
            for (int i = cellX - reach; i <= cellX + reach; i++) {
                for (int k = cellZ - reach; k <= cellZ + reach; k++) {
                    long hash = hash(seed, i, k);
                    // Top bits for the chance, low bits for the position and the sample.
                    long order = hash >>> 40;
                    if (order / (double) (1L << 24) >= chance) {
                        continue;
                    }
                    int treeX = i * cell + (int) ((hash & 0xFF) % cell);
                    int treeZ = k * cell + (int) (((hash >>> 8) & 0xFF) % cell);
                    Stamp stamp = stamps[(int) (((hash >>> 16) & 0xFFFF) % stamps.length)];
                    Run[] column = stamp.column(x - treeX, z - treeZ);
                    if (column != null && order < bestOrder) {
                        best = column;
                        bestOrder = order;
                    }
                }
            }
            return best;
        }
    }

    private static long hash(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    /**
     * A world of flat grass at GROUND_Y, where tree generators grow one tree at 0, GROUND_Y, 0. It keeps the blocks
     * they
     * set within HALF blocks of the trunk; it answers grass, dirt and air everywhere else.
     */
    private static final class TreeWorld extends World {

        static final int GROUND_Y = 64;
        static final int HALF = 16;
        static final int HEIGHT = 64;
        static final int SIDE = 2 * HALF + 1;

        private Block[] blocks;
        private byte[] metas;

        @SuppressWarnings("unused")
        private TreeWorld() {
            // Never runs: create() allocates the object without a constructor.
            super(null, null, (WorldSettings) null, null, null);
        }

        static TreeWorld create() {
            TreeWorld world = PrivateOverworld.allocate(TreeWorld.class);
            world.blocks = new Block[SIDE * SIDE * HEIGHT];
            world.metas = new byte[SIDE * SIDE * HEIGHT];
            return world;
        }

        void clear() {
            Arrays.fill(blocks, null);
            Arrays.fill(metas, (byte) 0);
        }

        private static int index(int x, int y, int z) {
            if (Math.abs(x) > HALF || Math.abs(z) > HALF || y < GROUND_Y || y >= GROUND_Y + HEIGHT) {
                return -1;
            }
            return ((x + HALF) * SIDE + z + HALF) * HEIGHT + y - GROUND_Y;
        }

        /** The grown tree, or null when nothing grew. */
        Stamp stamp() {
            int radius = -1;
            for (int x = -HALF; x <= HALF; x++) {
                for (int z = -HALF; z <= HALF; z++) {
                    for (int y = GROUND_Y; y < GROUND_Y + HEIGHT; y++) {
                        if (blocks[index(x, y, z)] != null) {
                            radius = Math.max(radius, Math.max(Math.abs(x), Math.abs(z)));
                            break;
                        }
                    }
                }
            }
            if (radius < 0) {
                return null;
            }
            int width = 2 * radius + 1;
            Run[][] columns = new Run[width * width][];
            List<Run> runs = new ArrayList<>();
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    runs.clear();
                    int y = GROUND_Y;
                    while (y < GROUND_Y + HEIGHT) {
                        int i = index(x, y, z);
                        Block block = blocks[i];
                        if (block == null || block == Blocks.air) {
                            y++;
                            continue;
                        }
                        int from = y;
                        while (y < GROUND_Y + HEIGHT && blocks[index(x, y, z)] == block
                            && metas[index(x, y, z)] == metas[i]) {
                            y++;
                        }
                        runs.add(new Run(from - GROUND_Y, y - GROUND_Y, block, metas[i]));
                    }
                    if (!runs.isEmpty()) {
                        columns[(x + radius) * width + z + radius] = runs.toArray(new Run[0]);
                    }
                }
            }
            return new Stamp(radius, columns);
        }

        @Override
        public Block getBlock(int x, int y, int z) {
            int i = index(x, y, z);
            if (i >= 0 && blocks[i] != null) {
                return blocks[i];
            }
            if (y >= GROUND_Y) {
                return Blocks.air;
            }
            return y == GROUND_Y - 1 ? Blocks.grass : Blocks.dirt;
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            int i = index(x, y, z);
            return i >= 0 ? metas[i] : 0;
        }

        @Override
        public boolean setBlock(int x, int y, int z, Block block, int meta, int flags) {
            int i = index(x, y, z);
            if (i >= 0) {
                blocks[i] = block;
                metas[i] = (byte) meta;
            }
            return true;
        }

        @Override
        public boolean setBlockMetadataWithNotify(int x, int y, int z, int meta, int flags) {
            int i = index(x, y, z);
            if (i >= 0) {
                metas[i] = (byte) meta;
            }
            return true;
        }

        @Override
        public boolean isAirBlock(int x, int y, int z) {
            return getBlock(x, y, z) == Blocks.air;
        }

        @Override
        public int getHeight() {
            return 256;
        }

        @Override
        public int getActualHeight() {
            return 256;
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
