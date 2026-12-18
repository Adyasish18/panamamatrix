package com.panamamatrix;

public final class BlackScholes {

    // Cumulative normal distribution N(x), Abramowitz and Stegun approximation
    public static double cnd(double x) {
        double t = 1.0 / (1.0 + 0.2316419 * Math.abs(x));
        double poly = t * (0.319381530 + t * (-0.356563782 + t * (1.781477937
                + t * (-1.821255978 + t * 1.330274429))));
        double w = 1.0 - Math.exp(-0.5 * x * x) / Math.sqrt(2.0 * Math.PI) * poly;
        return x >= 0 ? w : 1.0 - w;
    }

    // Fee of a European call option
    public static double call(double s, double k, double t, double vol, double rate) {
        double sqrtT = Math.sqrt(t);
        double d1 = (Math.log(s / k) + (rate + 0.5 * vol * vol) * t) / (vol * sqrtT);
        double d2 = d1 - vol * sqrtT;
        return s * cnd(d1) - k * Math.exp(-rate * t) * cnd(d2);
    }

    // Delta of a call option
    public static double callDelta(double s, double k, double t, double vol, double rate) {
        double d1 = (Math.log(s / k) + (rate + 0.5 * vol * vol) * t) / (vol * Math.sqrt(t));
        return cnd(d1);
    }

    // Scalar loop over all options
    public static void priceAll(float[] spot, float[] strike, float[] time,
                                float[] vol, float[] rate, float[] fee) {
        for (int i = 0; i < spot.length; i++) {
            fee[i] = (float) call(spot[i], strike[i], time[i], vol[i], rate[i]);
        }
    }
}