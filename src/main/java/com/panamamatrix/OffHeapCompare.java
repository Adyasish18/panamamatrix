package com.panamamatrix;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

public class OffHeapCompare {

    public static void main(String[] args) {
        run(100_003);   // not a multiple of 8, so this tests the tail
        run(100_000);
    }

    static void run(int rows) {
        try (OptionTable table = new OptionTable(rows);
             Arena arena = Arena.ofConfined()) {
            table.fillRandom(42);

            float[] spot = ScalarBaseline.column(table, OptionTable.SPOT);
            float[] strike = ScalarBaseline.column(table, OptionTable.STRIKE);
            float[] time = ScalarBaseline.column(table, OptionTable.TIME);
            float[] vol = ScalarBaseline.column(table, OptionTable.VOL);
            float[] rate = ScalarBaseline.column(table, OptionTable.RATE);

            float[] scalarFee = new float[rows];
            float[] vectorFee = new float[rows];
            MemorySegment offHeapFee = arena.allocate((long) rows * Float.BYTES, 64);

            BlackScholes.priceAll(spot, strike, time, vol, rate, scalarFee);
            VectorBlackScholes.priceAll(spot, strike, time, vol, rate, vectorFee);
            OffHeapVectorBlackScholes.priceAll(table, offHeapFee);

            double diffHeap = 0;
            double diffOff = 0;
            for (int i = 0; i < rows; i++) {
                diffHeap = Math.max(diffHeap, Math.abs(scalarFee[i] - vectorFee[i]));
                diffOff = Math.max(diffOff,
                        Math.abs(scalarFee[i] - offHeapFee.getAtIndex(ValueLayout.JAVA_FLOAT, i)));
            }
            System.out.println("rows=" + rows
                    + "  vector(heap) diff=" + diffHeap + " match=" + (diffHeap < 1e-3)
                    + "  vector(off-heap) diff=" + diffOff + " match=" + (diffOff < 1e-3));

            for (int w = 0; w < 50; w++) {                    // warm-up
                BlackScholes.priceAll(spot, strike, time, vol, rate, scalarFee);
                VectorBlackScholes.priceAll(spot, strike, time, vol, rate, vectorFee);
                OffHeapVectorBlackScholes.priceAll(table, offHeapFee);
            }

            int runs = 30;
            long scalarNs = 0;
            long vectorNs = 0;
            long offNs = 0;
            for (int r = 0; r < runs; r++) {
                long t0 = System.nanoTime();
                BlackScholes.priceAll(spot, strike, time, vol, rate, scalarFee);
                long t1 = System.nanoTime();
                VectorBlackScholes.priceAll(spot, strike, time, vol, rate, vectorFee);
                long t2 = System.nanoTime();
                OffHeapVectorBlackScholes.priceAll(table, offHeapFee);
                long t3 = System.nanoTime();
                scalarNs += t1 - t0;
                vectorNs += t2 - t1;
                offNs += t3 - t2;
            }
            double scalarMs = scalarNs / 1e6 / runs;
            double vectorMs = vectorNs / 1e6 / runs;
            double offMs = offNs / 1e6 / runs;
            System.out.printf("scalar %.2f ms | vector heap %.2f ms (%.2fx) | vector off-heap %.2f ms (%.2fx)%n",
                    scalarMs, vectorMs, scalarMs / vectorMs, offMs, scalarMs / offMs);
        }
    }
}