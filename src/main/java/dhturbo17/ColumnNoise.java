package dhturbo17;

import net.minecraft.util.MathHelper;
import net.minecraft.world.gen.NoiseGeneratorImproved;
import net.minecraft.world.gen.NoiseGeneratorOctaves;

/**
 * Vanilla's 3D octave noise for one column of the terrain lattice, at any single level. Not thread-safe: use one per
 * thread.
 *
 * <p>
 * The value equals what NoiseGeneratorOctaves.generateNoiseOctaves gives for that level of the full column, levels 0
 * to 32, bit for bit. A call for fewer levels cannot give that: vanilla's loop keeps the gradients of a noise cell
 * while
 * consecutive levels stay in it, and reuses them with the first level's position. So a level's value depends on which
 * level first entered its cell. Here each octave finds that first level and copies the quirk.
 */
final class ColumnNoise {

    private final NoiseGeneratorImproved[] octaves;
    private final int[][] permutations;
    private final double scaleX;
    private final double scaleY;
    private final double scaleZ;
    /** Per octave, for the current column: the x and z cell, the offset in it and its fade. */
    private final int[] cellX;
    private final int[] cellZ;
    private final double[] offsetX;
    private final double[] offsetZ;
    private final double[] fadeX;
    private final double[] fadeZ;

    ColumnNoise(NoiseGeneratorOctaves noise, double scaleX, double scaleY, double scaleZ) {
        octaves = PrivateOverworld.getField(NoiseGeneratorOctaves.class, noise, NoiseGeneratorImproved[].class);
        permutations = new int[octaves.length][];
        for (int i = 0; i < octaves.length; i++) {
            permutations[i] = PrivateOverworld.getField(NoiseGeneratorImproved.class, octaves[i], int[].class);
        }
        this.scaleX = scaleX;
        this.scaleY = scaleY;
        this.scaleZ = scaleZ;
        cellX = new int[octaves.length];
        cellZ = new int[octaves.length];
        offsetX = new double[octaves.length];
        offsetZ = new double[octaves.length];
        fadeX = new double[octaves.length];
        fadeZ = new double[octaves.length];
    }

    /** Moves to the column at lattice corner x, z, with the arithmetic of generateNoiseOctaves and the noise loop. */
    void column(int x, int z) {
        double scale = 1.0D;
        for (int i = 0; i < octaves.length; i++) {
            double startX = wrap((double) x * scale * scaleX);
            double startZ = wrap((double) z * scale * scaleZ);
            double px = startX + 0.0D * (scaleX * scale) + octaves[i].xCoord;
            int ix = floor(px);
            px -= ix;
            cellX[i] = ix & 255;
            offsetX[i] = px;
            fadeX[i] = fade(px);
            double pz = startZ + 0.0D * (scaleZ * scale) + octaves[i].zCoord;
            int iz = floor(pz);
            pz -= iz;
            cellZ[i] = iz & 255;
            offsetZ[i] = pz;
            fadeZ[i] = fade(pz);
            scale /= 2.0D;
        }
    }

    /** The noise at level y (0 to 32) of the current column. */
    double at(int y) {
        double sum = 0.0D;
        double scale = 1.0D;
        for (int i = 0; i < octaves.length; i++) {
            NoiseGeneratorImproved octave = octaves[i];
            int[] p = permutations[i];
            double stepY = scaleY * scale;
            // The column starts at y 0 in vanilla's call, so its start in y is 0 for every octave.
            double py = 0.0D + (double) y * stepY + octave.yCoord;
            int iy = floor(py);
            int masked = iy & 255;
            double weight = fade(py - iy);
            // Vanilla compares only the cell masked to 0-255, against the level before.
            int first = y;
            while (first > 0 && (floor(0.0D + (double) (first - 1) * stepY + octave.yCoord) & 255) == masked) {
                first--;
            }
            double gy = 0.0D + (double) first * stepY + octave.yCoord;
            gy -= floor(gy);
            int j2 = cellX[i];
            int i3 = cellZ[i];
            double gx = offsetX[i];
            double gz = offsetZ[i];
            double fx = fadeX[i];
            int k4 = p[j2] + masked;
            int l4 = p[k4] + i3;
            int i5 = p[k4 + 1] + i3;
            int j5 = p[j2 + 1] + masked;
            int k5 = p[j5] + i3;
            int l5 = p[j5 + 1] + i3;
            double d8 = octave.lerp(fx, octave.grad(p[l4], gx, gy, gz), octave.grad(p[k5], gx - 1.0D, gy, gz));
            double d9 = octave
                .lerp(fx, octave.grad(p[i5], gx, gy - 1.0D, gz), octave.grad(p[l5], gx - 1.0D, gy - 1.0D, gz));
            double d10 = octave
                .lerp(fx, octave.grad(p[l4 + 1], gx, gy, gz - 1.0D), octave.grad(p[k5 + 1], gx - 1.0D, gy, gz - 1.0D));
            double d11 = octave.lerp(
                fx,
                octave.grad(p[i5 + 1], gx, gy - 1.0D, gz - 1.0D),
                octave.grad(p[l5 + 1], gx - 1.0D, gy - 1.0D, gz - 1.0D));
            double d18 = octave.lerp(weight, d8, d9);
            double d19 = octave.lerp(weight, d10, d11);
            sum += octave.lerp(fadeZ[i], d18, d19) * (1.0D / scale);
            scale /= 2.0D;
        }
        return sum;
    }

    /** generateNoiseOctaves keeps the start within 2^24 cells, so the doubles keep their precision. */
    private static double wrap(double start) {
        long cell = MathHelper.floor_double_long(start);
        start -= (double) cell;
        cell %= 16777216L;
        return start + (double) cell;
    }

    /** The noise loop's floor: an int cast, one less for negative fractions. */
    private static int floor(double value) {
        int i = (int) value;
        return value < (double) i ? i - 1 : i;
    }

    private static double fade(double t) {
        return t * t * t * (t * (t * 6.0D - 15.0D) + 10.0D);
    }
}
