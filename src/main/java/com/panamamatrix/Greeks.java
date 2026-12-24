package com.panamamatrix;

public final class Greeks {

    // Vega is per 1.00 change in volatility, Theta is per year
    public record Result(double delta, double gamma, double vega, double theta) { }

    static double pdf(double x) {
        return Math.exp(-0.5 * x * x) / Math.sqrt(2.0 * Math.PI);
    }

    public static Result call(double s, double k, double t, double vol, double rate) {
        double sqrtT = Math.sqrt(t);
        double d1 = (Math.log(s / k) + (rate + 0.5 * vol * vol) * t) / (vol * sqrtT);
        double d2 = d1 - vol * sqrtT;

        double delta = BlackScholes.cnd(d1);
        double gamma = pdf(d1) / (s * vol * sqrtT);
        double vega = s * pdf(d1) * sqrtT;
        double theta = -s * pdf(d1) * vol / (2.0 * sqrtT)
                - rate * k * Math.exp(-rate * t) * BlackScholes.cnd(d2);
        return new Result(delta, gamma, vega, theta);
    }
}