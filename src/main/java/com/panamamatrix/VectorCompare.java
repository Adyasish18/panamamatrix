package com.panamamatrix;

public class VectorCompare {
    public static void main(String[] args) {
        check(100_003);   // not a multiple of 8, so this tests the tail
        check(100_000);
    }

    static void check(int rows) {
        OptionTable table = new OptionTable(rows);
        table.fillRandom(42);
        float[] spot = ScalarBaseline.column(table, OptionTable.SPOT);
        float[] strike = ScalarBaseline.column(table, OptionTable.STRIKE);
        float[] time = ScalarBaseline.column(table, OptionTable.TIME);
        float[] vol = ScalarBaseline.column(table, OptionTable.VOL);
        float[] rate = ScalarBaseline.column(table, OptionTable.RATE);
        table.close();

        float[] scalarFee = new float[rows];
        float[] vectorFee = new float[rows];
        BlackScholes.priceAll(spot, strike, time, vol, rate, scalarFee);
        VectorBlackScholes.priceAll(spot, strike, time, vol, rate, vectorFee);

        double maxDiff = 0;
        for (int i = 0; i < rows; i++) {
            maxDiff = Math.max(maxDiff, Math.abs(scalarFee[i] - vectorFee[i]));
        }
        System.out.println("rows=" + rows + "  max difference=" + maxDiff
                + "  match=" + (maxDiff < 1e-3));

        for (int w = 0; w < 5; w++) {                    // warm-up
            BlackScholes.priceAll(spot, strike, time, vol, rate, scalarFee);
            VectorBlackScholes.priceAll(spot, strike, time, vol, rate, vectorFee);
        }
        int runs = 5;
        long scalarNs = 0;
        long vectorNs = 0;
        for (int r = 0; r < runs; r++) {
            long t0 = System.nanoTime();
            BlackScholes.priceAll(spot, strike, time, vol, rate, scalarFee);
            long t1 = System.nanoTime();
            VectorBlackScholes.priceAll(spot, strike, time, vol, rate, vectorFee);
            long t2 = System.nanoTime();
            scalarNs += t1 - t0;
            vectorNs += t2 - t1;
        }
        double scalarMs = scalarNs / 1e6 / runs;
        double vectorMs = vectorNs / 1e6 / runs;
        System.out.printf("scalar %.2f ms, vector %.2f ms, ratio %.2fx%n",
                scalarMs, vectorMs, scalarMs / vectorMs);
    }
}