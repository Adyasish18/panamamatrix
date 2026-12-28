package com.panamamatrix;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.SplittableRandom;

/**
 * Week 3 - Data Ingestion:
 * Zero-allocation off-heap ring buffer for incoming market stock ticks.
 * Each 16-byte slot in the ring buffer stores:
 *   [0..3]  int   optionIndex (4 bytes)
 *   [4..7]  float newSpotPrice (4 bytes)
 *   [8..15] long  timestampNanos (8 bytes)
 */
public final class OffHeapTickBuffer implements AutoCloseable {

    private static final long TICK_BYTES = 16L;
    private static final long OFFSET_INDEX = 0L;
    private static final long OFFSET_SPOT = 4L;
    private static final long OFFSET_TIME = 8L;

    private final Arena arena;
    private final MemorySegment ringBuffer;
    private final int capacity;
    private long writeSeq = 0;
    private long readSeq = 0;

    public OffHeapTickBuffer(int capacity) {
        this.capacity = capacity;
        this.arena = Arena.ofConfined();
        this.ringBuffer = arena.allocate((long) capacity * TICK_BYTES, 64);
    }

    /** Writes an incoming stock tick directly into off-heap memory (zero Java objects created). */
    public void publish(int optionIndex, float newSpotPrice, long timestampNanos) {
        long slotOffset = (writeSeq % capacity) * TICK_BYTES;
        ringBuffer.set(ValueLayout.JAVA_INT, slotOffset + OFFSET_INDEX, optionIndex);
        ringBuffer.set(ValueLayout.JAVA_FLOAT, slotOffset + OFFSET_SPOT, newSpotPrice);
        ringBuffer.set(ValueLayout.JAVA_LONG, slotOffset + OFFSET_TIME, timestampNanos);
        writeSeq++;
    }

    /** Drains pending off-heap ticks and updates the off-heap spot price column in place. */
    public int drainIntoSpotColumn(MemorySegment spotColumn) {
        int processed = 0;
        while (readSeq < writeSeq) {
            long slotOffset = (readSeq % capacity) * TICK_BYTES;
            int idx = ringBuffer.get(ValueLayout.JAVA_INT, slotOffset + OFFSET_INDEX);
            float spot = ringBuffer.get(ValueLayout.JAVA_FLOAT, slotOffset + OFFSET_SPOT);

            spotColumn.setAtIndex(ValueLayout.JAVA_FLOAT, idx, spot);
            readSeq++;
            processed++;
        }
        return processed;
    }

    @Override
    public void close() {
        arena.close();
    }

    public static void main(String[] args) {
        int totalOptions = 100_000;
        int tickBatch = 50_000;
        SplittableRandom rng = new SplittableRandom(42);

        try (Arena dataArena = Arena.ofConfined();
             OffHeapTickBuffer feed = new OffHeapTickBuffer(65_536)) {

            MemorySegment offHeapSpotPrices = dataArena.allocate((long) totalOptions * Float.BYTES, 64);
            for (int i = 0; i < totalOptions; i++) {
                offHeapSpotPrices.setAtIndex(ValueLayout.JAVA_FLOAT, i, 100.0f);
            }

            long t0 = System.nanoTime();
            for (int i = 0; i < tickBatch; i++) {
                int optionIdx = rng.nextInt(totalOptions);
                float updatedSpot = 50.0f + rng.nextFloat() * 450.0f;
                feed.publish(optionIdx, updatedSpot, System.nanoTime());
            }

            int applied = feed.drainIntoSpotColumn(offHeapSpotPrices);
            long elapsedUs = (System.nanoTime() - t0) / 1_000;

            System.out.println("=== Week 3: Off-Heap Market Tick Ingestion ===");
            System.out.println("Off-heap ring buffer size: " + (65_536L * TICK_BYTES) + " bytes");
            System.out.println("Ticks ingested & applied:  " + applied);
            System.out.println("Sample updated spot:   " + offHeapSpotPrices.getAtIndex(ValueLayout.JAVA_FLOAT, 0));
            System.out.println("Total ingestion latency:   " + elapsedUs + " us (0 heap objects allocated)");
        }
    }
}
