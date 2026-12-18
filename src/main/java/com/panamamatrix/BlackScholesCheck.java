package com.panamamatrix;

public class BlackScholesCheck {
    public static void main(String[] args) {
        double[][] cases = {
                {100, 105, 1.0, 0.20, 8.02},
                {250, 240, 0.5, 0.25, 26.17},
                {48, 50, 2.0, 0.30, 9.29},
                {2400, 2500, 0.25, 0.35, 137.49},
                {75, 70, 1.0, 0.22, 11.29}
        };
        for (int i = 0; i < cases.length; i++) {
            double[] c = cases[i];
            double fee = BlackScholes.call(c[0], c[1], c[2], c[3], 0.05);
            System.out.printf("#%d  expected=%.2f  got=%.4f  delta=%.4f%n", i + 1, c[4], fee,
                    BlackScholes.callDelta(c[0], c[1], c[2], c[3], 0.05));
        }
    }
}