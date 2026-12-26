package com.panamamatrix;

public class GreeksCompare {

    public static void main(String[] args) {
        run(100_003);   // not a multiple of 8, so this tests the tail
        run(100_000);
    }

    static void scalarGreeks(float[] spot, float[] strike, float[] time, float[] vol, float[] rate,
                             float[] delta, float[] gamma, float[] vega, float[] theta) {
        for (int i = 0; i < spot.length; i++) {
            Greeks.Result g = Greeks.call(spot[i], strike[i], time[i], vol[i], rate[i]);
            delta[i] = (float) g.delta();
            gamma[i] = (float) g.gamma();
            vega[i] = (float) g.vega();
            theta[i] = (float) g.theta();
        }
    }

    // Largest difference relative to the size of the value
    static double maxRelDiff(float[] a, float[] b) {
        double worst = 0;
        for (int i = 0; i < a.length; i++) {
            double scale = Math.max(Math.abs(a[i]), 1e-3);
            worst = Math.max(worst, Math.abs(a[i] - b[i]) / scale);
        }
        return worst;
    }

    static void run(int rows) {
        OptionTable table = new OptionTable(rows);
        table.fillRandom(42);
        float[] spot = ScalarBaseline.column(table, OptionTable.SPOT);
        float[] strike = ScalarBaseline.column(table, OptionTable.STRIKE);
        float[] time = ScalarBaseline.column(table, OptionTable.TIME);
        float[] vol = ScalarBaseline.column(table, OptionTable.VOL);
        float[] rate = ScalarBaseline.column(table, OptionTable.RATE);
        table.close();

        float[] sd = new float[rows], sg = new float[rows], sv = new float[rows], st = new float[rows];
        float[] vd = new float[rows], vg = new float[rows], vv = new float[rows], vt = new float[rows];

        scalarGreeks(spot, strike, time, vol, rate, sd, sg, sv, st);
        VectorGreeks.priceAll(spot, strike, time, vol, rate, vd, vg, vv, vt);

        double dd = maxRelDiff(sd, vd), dg = maxRelDiff(sg, vg), dv = maxRelDiff(sv, vv), dt = maxRelDiff(st, vt);
        boolean ok = dd < 1e-2 && dg < 1e-2 && dv < 1e-2 && dt < 1e-2;
        System.out.printf("rows=%d  max relative difference: delta=%.2e gamma=%.2e vega=%.2e theta=%.2e  match=%s%n",
                rows, dd, dg, dv, dt, ok);

        for (int w = 0; w < 50; w++) {                    // warm-up
            scalarGreeks(spot, strike, time, vol, rate, sd, sg, sv, st);
            VectorGreeks.priceAll(spot, strike, time, vol, rate, vd, vg, vv, vt);
        }
        int runs = 30;
        long scalarNs = 0;
        long vectorNs = 0;
        for (int r = 0; r < runs; r++) {
            long t0 = System.nanoTime();
            scalarGreeks(spot, strike, time, vol, rate, sd, sg, sv, st);
            long t1 = System.nanoTime();
            VectorGreeks.priceAll(spot, strike, time, vol, rate, vd, vg, vv, vt);
            long t2 = System.nanoTime();
            scalarNs += t1 - t0;
            vectorNs += t2 - t1;
        }
        double scalarMs = scalarNs / 1e6 / runs;
        double vectorMs = vectorNs / 1e6 / runs;
        System.out.printf("scalar Greeks %.2f ms | vector Greeks %.2f ms | ratio %.2fx%n",
                scalarMs, vectorMs, scalarMs / vectorMs);
    }
}