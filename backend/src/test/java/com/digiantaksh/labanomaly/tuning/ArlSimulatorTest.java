package com.digiantaksh.labanomaly.tuning;

import com.digiantaksh.labanomaly.model.Transform;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArlSimulatorTest {

    private static final int ITERATIONS = 40_000;
    private static final long SEED = 20260826L;

    private final ArlSimulator simulator = new ArlSimulator();

    /** A clean in-control pool: normal, centred on 1.0, CV 16%. */
    private static double[] pool(int size, double center, double sigma) {
        Random random = new Random(99);
        double[] values = new double[size];
        for (int i = 0; i < size; i++) {
            values[i] = center + random.nextGaussian() * sigma;
        }
        return values;
    }

    @Test
    @DisplayName("mean and sample SD recover the parameters the pool was drawn from")
    void recoversPoolStatistics() {
        double[] values = pool(20_000, 1.0, 0.16);

        assertEquals(1.0, ArlSimulator.mean(values), 0.01);
        assertEquals(0.16, ArlSimulator.standardDeviation(values), 0.01);
    }

    @Test
    @DisplayName("a wider control limit lengthens ARL0 — the monotonicity the bisection relies on")
    void arl0IncreasesWithZ() {
        double[] values = pool(5_000, 1.0, 0.16);

        double arlAt2 = simulator.estimate(values, 60, 1.0, 0.16, 2.0, 0.08,
                Transform.LINEAR, ITERATIONS, SEED).arl0();
        double arlAt3 = simulator.estimate(values, 60, 1.0, 0.16, 3.0, 0.08,
                Transform.LINEAR, ITERATIONS, SEED).arl0();

        assertTrue(arlAt3 > arlAt2, "ARL0 must rise with Z: " + arlAt2 + " -> " + arlAt3);
    }

    @Test
    @DisplayName("a wider control limit costs detection power — ARL1 rises with Z too")
    void arl1IncreasesWithZ() {
        double[] values = pool(5_000, 1.0, 0.16);

        double arlAt2 = simulator.estimate(values, 60, 1.0, 0.16, 2.0, 0.08,
                Transform.LINEAR, ITERATIONS, SEED).arl1();
        double arlAt4 = simulator.estimate(values, 60, 1.0, 0.16, 4.0, 0.08,
                Transform.LINEAR, ITERATIONS, SEED).arl1();

        assertTrue(arlAt4 > arlAt2, "a wider limit must be slower to detect: " + arlAt2 + " -> " + arlAt4);
    }

    @Test
    @DisplayName("a 3s limit on a normal pool gives roughly the textbook false-alarm rate")
    void falseAlarmRateMatchesTheory() {
        double[] values = pool(20_000, 1.0, 0.16);

        var estimate = simulator.estimate(values, 60, ArlSimulator.mean(values),
                ArlSimulator.standardDeviation(values), 3.0, 0.08, Transform.LINEAR, ITERATIONS, SEED);

        // Two-sided 3-sigma on a normal mean is ~0.0027, i.e. an ARL0 near 370.
        assertTrue(estimate.falseAlarmRate() > 0.001 && estimate.falseAlarmRate() < 0.006,
                "false alarm rate was " + estimate.falseAlarmRate());
    }

    @Test
    @DisplayName("tuning lands on a limit meeting the ARL0 target")
    void tuneMeetsTarget() {
        double[] values = pool(5_000, 1.0, 0.16);

        var estimate = simulator.tune(values, 60, 1.0, 0.16, 500.0, 0.08,
                Transform.LINEAR, ITERATIONS, SEED);

        assertTrue(estimate.arl0() >= 500.0, "ARL0 was " + estimate.arl0());
        assertTrue(estimate.controlLimitZ() > 1.0 && estimate.controlLimitZ() <= 6.0);
    }

    @Test
    @DisplayName("a larger bias is detected sooner")
    void largerBiasDetectedSooner() {
        double[] values = pool(5_000, 1.0, 0.16);

        double small = simulator.estimate(values, 60, 1.0, 0.16, 3.0, 0.03,
                Transform.LINEAR, ITERATIONS, SEED).arl1();
        double large = simulator.estimate(values, 60, 1.0, 0.16, 3.0, 0.15,
                Transform.LINEAR, ITERATIONS, SEED).arl1();

        assertTrue(large < small, "a 15% bias should be caught faster than a 3% one");
    }

    @Test
    @DisplayName("bias is additive in log space for LOG tests and multiplicative for LINEAR ones")
    void biasApplicationMatchesTransform() {
        assertEquals(1.08, ArlSimulator.applyBias(1.0, 0.08, Transform.LINEAR), 1e-9);
        assertEquals(Math.log1p(0.08), ArlSimulator.applyBias(0.0, 0.08, Transform.LOG), 1e-9);
        assertEquals(0.5, ArlSimulator.applyBias(0.5, 0.0, Transform.LINEAR), 1e-9);
    }

    @Test
    @DisplayName("an 8% bias in log space is the same proportional shift a LOG pool would see")
    void logBiasIsProportional() {
        // A ferritin value 8% above its stratum median normalizes to log(1.08).
        double normalized = Math.log(1.0);
        double shifted = ArlSimulator.applyBias(normalized, 0.08, Transform.LOG);

        assertEquals(0.08, Math.expm1(shifted), 1e-9);
    }

    @Test
    @DisplayName("the same seed reproduces the same estimate")
    void isDeterministic() {
        double[] values = pool(2_000, 1.0, 0.16);

        var first = simulator.estimate(values, 60, 1.0, 0.16, 3.0, 0.08, Transform.LINEAR, 10_000, 42L);
        var second = simulator.estimate(values, 60, 1.0, 0.16, 3.0, 0.08, Transform.LINEAR, 10_000, 42L);

        assertEquals(first, second);
    }

    @Test
    @DisplayName("degenerate inputs are rejected rather than producing a meaningless limit")
    void rejectsDegenerateInputs() {
        double[] values = pool(100, 1.0, 0.16);

        assertThrows(IllegalArgumentException.class, () ->
                simulator.estimate(new double[0], 60, 1.0, 0.16, 3.0, 0.08, Transform.LINEAR, 100, SEED));
        assertThrows(IllegalArgumentException.class, () ->
                simulator.estimate(values, 0, 1.0, 0.16, 3.0, 0.08, Transform.LINEAR, 100, SEED));
        assertThrows(IllegalArgumentException.class, () ->
                simulator.estimate(values, 60, 1.0, 0.0, 3.0, 0.08, Transform.LINEAR, 100, SEED));
    }
}
