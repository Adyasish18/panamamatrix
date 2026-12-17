package com.panamamatrix;

public class BaselineRun {
    public static void main(String[] args) {
        int rows = 100_000;
        int paths = 100;
        int runs = 5;

        // Make the same 100,000 cases and copy them to heap arrays
        OptionTable table = new OptionTable(rows);
        table.fillRandom(42);
        float[] spot = ScalarBaseline.column(table, OptionTable.SPOT);
        float[] strike = ScalarBaseline.column(table, OptionTable.STRIKE);
        float[] time = ScalarBaseline.column(table, OptionTable.TIME);
        float[] vol = ScalarBaseline.column(table, OptionTable.VOL);
        float[] rate = ScalarBaseline.column(table, OptionTable.RATE);
        table.close();

        float[] fee = new float[rows];

        // Warm-up run (not timed)
        ScalarBaseline.priceMonteCarlo(spot, strike, time, vol, rate, fee, paths, 1L);

        // Timed runs
        long total = 0;
        for (int r = 0; r < runs; r++) {
            long start = System.nanoTime();
            ScalarBaseline.priceMonteCarlo(spot, strike, time, vol, rate, fee, paths, 1L);
            long ms = (System.nanoTime() - start) / 1_000_000;
            System.out.println("Run " + (r + 1) + ": " + ms + " ms");
            total += ms;
        }
        System.out.println("Average: " + (total / runs) + " ms for " + rows
                + " options, " + paths + " paths");

        // A few sample results
        for (int i = 0; i < 3; i++) {
            System.out.printf("Row %d: spot=%.2f strike=%.2f fee=%.2f%n",
                    i, spot[i], strike[i], fee[i]);
        }
    }
}