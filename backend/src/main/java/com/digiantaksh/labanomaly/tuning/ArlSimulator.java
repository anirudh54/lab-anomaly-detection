package com.digiantaksh.labanomaly.tuning;

import com.digiantaksh.labanomaly.model.Transform;

import java.util.Random;

/**
 * Bootstrap estimation of average run length, used to pick a defensible control-limit {@code Z}.
 *
 * <p><strong>What it models.</strong> The runtime evaluator takes a fresh trailing window of
 * normalized patient results each batch and compares its mean to the baseline centre. This
 * simulator mirrors exactly that: it resamples windows of the same size from the characterization
 * pool and asks how often such a window would alarm. ARL0 is the reciprocal of the false-alarm
 * rate on the unshifted pool — how many batches you would expect between nuisance alarms. ARL1 is
 * the reciprocal of the detection rate on a pool shifted by a clinically meaningful bias — how
 * many batches you would expect to wait before catching a shift of that size.
 *
 * <p><strong>What it does not model.</strong> Each window is drawn independently, which matches
 * how the runtime pipeline evaluates but is <em>not</em> a continuously updated single-point
 * control chart. That is a legitimate simplification for choosing {@code Z}, whose operating
 * characteristic depends only on the window's sampling distribution. It is not sufficient for
 * tuning a memory-carrying statistic: an EWMA's run length depends on the correlation between
 * successive statistics, which independent draws destroy by construction. This is why
 * {@code ewma_lambda} is carried in config but consumed by neither the tuner nor the evaluator.
 *
 * <p>Resampling with replacement also assumes the characterization pool is itself in control and
 * representative. Feeding it a reference period that contains real drift will produce an
 * optimistic sigma and a control limit that is too wide.
 */
public final class ArlSimulator {

    /** Alarm rates below this are reported as this, to keep ARL finite and comparable. */
    private static final double MIN_RATE = 1e-6;

    /**
     * One simulated operating point.
     *
     * @param controlLimitZ  the limit evaluated, in standard errors of the window mean
     * @param arl0           expected batches between false alarms on the in-control pool
     * @param arl1           expected batches to detection once {@code detectBias} is present
     * @param falseAlarmRate probability one in-control window alarms
     * @param detectionRate  probability one shifted window alarms
     */
    public record ArlEstimate(double controlLimitZ, double arl0, double arl1,
                              double falseAlarmRate, double detectionRate,
                              int windowSize, double detectBias, int iterations) {
    }

    /** Estimates ARL0 and ARL1 at a single control limit. */
    public ArlEstimate estimate(double[] pool, int windowSize, double center, double sigma,
                                double controlLimitZ, double detectBias, Transform transform,
                                int iterations, long seed) {
        if (pool == null || pool.length == 0) {
            throw new IllegalArgumentException("characterization pool is empty");
        }
        if (windowSize <= 0) throw new IllegalArgumentException("windowSize must be > 0");
        if (!(sigma > 0)) throw new IllegalArgumentException("sigma must be > 0");

        double limit = controlLimitZ * sigma / Math.sqrt(windowSize);

        Random random = new Random(seed);
        int falseAlarms = 0;
        int detections = 0;

        for (int i = 0; i < iterations; i++) {
            double inControlSum = 0;
            double shiftedSum = 0;
            for (int j = 0; j < windowSize; j++) {
                double v = pool[random.nextInt(pool.length)];
                inControlSum += v;
                shiftedSum += applyBias(v, detectBias, transform);
            }
            if (Math.abs(inControlSum / windowSize - center) > limit) falseAlarms++;
            if (Math.abs(shiftedSum / windowSize - center) > limit) detections++;
        }

        double falseAlarmRate = Math.max((double) falseAlarms / iterations, MIN_RATE);
        double detectionRate = Math.max((double) detections / iterations, MIN_RATE);

        return new ArlEstimate(controlLimitZ, 1.0 / falseAlarmRate, 1.0 / detectionRate,
                falseAlarmRate, detectionRate, windowSize, detectBias, iterations);
    }

    /**
     * Searches for the smallest {@code Z} whose ARL0 reaches {@code targetArl0}.
     *
     * <p>ARL0 rises monotonically with {@code Z}, so a bisection over the bracket is enough. The
     * smallest qualifying limit is the right choice: anything wider costs detection power (a
     * longer ARL1) without buying any additional protection from nuisance alarms.
     */
    public ArlEstimate tune(double[] pool, int windowSize, double center, double sigma,
                            double targetArl0, double detectBias, Transform transform,
                            int iterations, long seed) {
        double low = 1.0;
        double high = 6.0;
        ArlEstimate best = estimate(pool, windowSize, center, sigma, high, detectBias, transform, iterations, seed);

        for (int i = 0; i < 24; i++) {
            double mid = (low + high) / 2.0;
            ArlEstimate candidate = estimate(pool, windowSize, center, sigma, mid, detectBias,
                    transform, iterations, seed);
            if (candidate.arl0() >= targetArl0) {
                best = candidate;
                high = mid;
            } else {
                low = mid;
            }
        }
        return best;
    }

    /** LOG tests take the bias additively in log-ratio space; LINEAR tests multiplicatively. */
    static double applyBias(double normalizedValue, double bias, Transform transform) {
        if (bias == 0) return normalizedValue;
        return transform == Transform.LOG
                ? normalizedValue + Math.log1p(bias)
                : normalizedValue * (1.0 + bias);
    }

    public static double mean(double[] values) {
        double sum = 0;
        for (double v : values) sum += v;
        return sum / values.length;
    }

    /** Sample standard deviation (n-1), which is what a characterization pool warrants. */
    public static double standardDeviation(double[] values) {
        if (values.length < 2) return 0;
        double mean = mean(values);
        double sumSquares = 0;
        for (double v : values) {
            double d = v - mean;
            sumSquares += d * d;
        }
        return Math.sqrt(sumSquares / (values.length - 1));
    }
}
