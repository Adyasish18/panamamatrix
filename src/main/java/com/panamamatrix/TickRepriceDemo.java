package com.panamamatrix;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.SplittableRandom;

/**
 * Week 3 - End-to-End Tick-to-Reprice Pipeline:
 * 1. Verifies OffHeapTickBuffer full-buffer guard (no silent overwrites).
 * 2. Ingests realistic +/-1% stock ticks off-heap.
 * 3. Drains ticks directly into OptionTable's off-heap SPOT column slice.
 * 4. Reprices 100,000 options via OffHeapVectorBlackScholes and prints before/after fees.
 */
public final class TickRepriceDemo {

    public static void main(String[] args) {
        int rows = 100_000;
        int tickBatch = 50_000;
        SplittableRandom rng = new SplittableRandom(42);

        // 1. Verify full-buffer guard prevents silent data loss
        try (OffHeapTickBuffer smallFeed = new OffHeapTickBuffer(1_024)) {
            int accepted = 0;
            int rejected = 0;
            for (int i = 0; i < 2_000; i++) {
                if (smallFeed.publish(i % rows, 100.0f, System.nanoTime())) {
                    accepted++;
                } else {
                    rejected++;
                }
            }
            System.out.println("=== 1. Full-Buffer Guard Check ===");
            System.out.println("Accepted: " + accepted + " | Rejected (full): " + rejected);
        }

        // 2. End-to-end tick ingestion -> OptionTable SPOT update -> SIMD reprice
        try (OptionTable table = new OptionTable(rows);
             Arena outArena = Arena.ofConfined();
             OffHeapTickBuffer feed = new OffHeapTickBuffer(65_536)) {

            table.fillRandom(42);

            MemorySegment feesBefore = outArena.allocate((long) rows * Float.BYTES, 64);
            MemorySegment feesAfter = outArena.allocate((long) rows * Float.BYTES, 64);

            // Warm-up JIT
            for (int w = 0; w < 30; w++) {
                OffHeapVectorBlackScholes.priceAll(table, feesBefore);
            }

            // Price before ticks
            OffHeapVectorBlackScholes.priceAll(table, feesBefore);

            // Slice the first column (SPOT) of OptionTable
            MemorySegment spotColumn = table.segment().asSlice(0, (long) rows * Float.BYTES);

            // Publish realistic +/-1% spot moves into off-heap ring buffer
            for (int i = 0; i < tickBatch; i++) {
                int idx = rng.nextInt(rows);
                float oldSpot = spotColumn.getAtIndex(ValueLayout.JAVA_FLOAT, idx);
                float pctMove = 0.99f + rng.nextFloat() * 0.02f; // +/-1%
                feed.publish(idx, oldSpot * pctMove, 0L);
            }

            // Measure warm drain + reprice latency
            long t0 = System.nanoTime();
            int applied = feed.drainIntoSpotColumn(spotColumn);
            OffHeapVectorBlackScholes.priceAll(table, feesAfter);
            long totalUs = (System.nanoTime() - t0) / 1_000;

            System.out.println("\n=== 2. End-to-End Tick-to-Reprice (100,000 options) ===");
            System.out.println("Ticks drained into OptionTable SPOT: " + applied);
            System.out.println("Drain + SIMD reprice latency:        " + totalUs + " us");

            System.out.println("\nSample Option Fees (Before vs After Ticks):");
            for (int r = 0; r < 5; r++) {
                float before = feesBefore.getAtIndex(ValueLayout.JAVA_FLOAT, r);
                float after = feesAfter.getAtIndex(ValueLayout.JAVA_FLOAT, r);
                System.out.printf("  Row %d: %.4f -> %.4f%n", r, before, after);
            }
        }
    }
}
