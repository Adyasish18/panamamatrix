package com.panamamatrix;

public class GreeksCheck {

    public static void main(String[] args) {
        double rate = 0.05;
        double[][] cases = {
                {100, 105, 1.0, 0.20},
                {250, 240, 0.5, 0.25},
                {48, 50, 2.0, 0.30},
                {2400, 2500, 0.25, 0.35},
                {75, 70, 1.0, 0.22}
        };

        for (int i = 0; i < cases.length; i++) {
            double s = cases[i][0], k = cases[i][1], t = cases[i][2], v = cases[i][3];
            Greeks.Result g = Greeks.call(s, k, t, v, rate);

            // Independent check: bump one input and watch how the fee changes
            double hs = s * 0.01, hv = 0.001, ht = 0.001;
            double up = BlackScholes.call(s + hs, k, t, v, rate);
            double mid = BlackScholes.call(s, k, t, v, rate);
            double down = BlackScholes.call(s - hs, k, t, v, rate);

            double deltaFd = (up - down) / (2 * hs);
            double gammaFd = (up - 2 * mid + down) / (hs * hs);
            double vegaFd = (BlackScholes.call(s, k, t, v + hv, rate)
                    - BlackScholes.call(s, k, t, v - hv, rate)) / (2 * hv);
            double thetaFd = -(BlackScholes.call(s, k, t + ht, v, rate)
                    - BlackScholes.call(s, k, t - ht, v, rate)) / (2 * ht);

            boolean ok = close(g.delta(), deltaFd) && close(g.gamma(), gammaFd)
                    && close(g.vega(), vegaFd) && close(g.theta(), thetaFd);

            System.out.printf("#%d  delta=%.4f  gamma=%.5f  vega=%.3f  theta=%.3f   matches bump test: %s%n",
                    i + 1, g.delta(), g.gamma(), g.vega(), g.theta(), ok);
        }
    }

    static boolean close(double a, double b) {
        return Math.abs(a - b) <= 0.01 * Math.max(1.0, Math.abs(a));
    }
}