package com.panamamatrix;

import java.util.SplittableRandom;

public final class ScalarBaseline {

    // Copies one column of the off-heap table into a normal float[] on the heap
    public static float[] column(OptionTable t, int col) {
        float[] a = new float[t.rows()];
        for (int i = 0; i < a.length; i++) {
            a[i] = t.get(col, i);
        }
        return a;
    }

    // Scalar Monte Carlo: one option at a time, one path at a time
    public static void priceMonteCarlo(float[] spot, float[] strike, float[] time,
                                       float[] vol, float[] rate, float[] fee,
                                       int paths, long seed) {
        SplittableRandom rng = new SplittableRandom(seed);
        for (int i = 0; i < spot.length; i++) {
            double drift = (rate[i] - 0.5 * vol[i] * vol[i]) * time[i];
            double diffusion = vol[i] * Math.sqrt(time[i]);
            double sum = 0;
            for (int p = 0; p < paths; p++) {
                double z = rng.nextGaussian();
                double priceAtExpiry = spot[i] * Math.exp(drift + diffusion * z);
                sum += Math.max(priceAtExpiry - strike[i], 0.0);
            }
            fee[i] = (float) (Math.exp(-rate[i] * time[i]) * (sum / paths));
        }
    }
}