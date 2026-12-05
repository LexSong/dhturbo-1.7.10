package dhturbo17;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Random;

import net.minecraft.world.gen.NoiseGeneratorOctaves;

import org.junit.jupiter.api.Test;

class ColumnNoiseTest {

    /** Every level must equal vanilla's full column bit for bit, for both scales the terrain uses. */
    @Test
    void matchesVanillaColumns() {
        double[][] scales = { { 684.412D, 684.412D, 684.412D },
            { 8.555150000000001D, 4.277575000000001D, 8.555150000000001D } };
        for (double[] s : scales) {
            NoiseGeneratorOctaves vanilla = new NoiseGeneratorOctaves(new Random(20261206L), 16);
            ColumnNoise ours = new ColumnNoise(vanilla, s[0], s[1], s[2]);
            double[] full = null;
            for (int x = -300; x < 300; x += 7) {
                for (int z = -300; z < 300; z += 11) {
                    full = vanilla.generateNoiseOctaves(full, x, 0, z, 1, 33, 1, s[0], s[1], s[2]);
                    ours.column(x, z);
                    for (int y = 0; y < 33; y++) {
                        assertEquals(
                            Double.doubleToLongBits(full[y]),
                            Double.doubleToLongBits(ours.at(y)),
                            "x " + x + " z " + z + " y " + y);
                    }
                }
            }
        }
    }
}
