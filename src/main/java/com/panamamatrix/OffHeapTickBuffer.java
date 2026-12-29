package com.panamamatrix;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.SplittableRandom;

/**
 * Week 3 - Data Ingestion:
 * Zero-allocation off-heap circular buffer for incoming stock ticks.
 * Each 16-byte slot stores:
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

    /** Writes an incoming tick off-heap; returns false instead of overwriting if full. */
    public boolean publish(int optionIndex, float newSpotPrice, long timestampNanos) {
        if (writeSeq - readSeq >= capacity) {
            return false;
        }
        long slotOffset = (writeSeq % capacity) * TICK_BYTES;
        ringBuffer.set(ValueLayout.JAVA_INT, slotOffset + OFFSET_INDEX, optionIndex);
        ringBuffer.set(ValueLayout.JAVA_FLOAT, slotOffset + OFFSET_SPOT, newSpotPrice);
        ringBuffer.set(ValueLayout.JAVA_LONG, slotOffset + OFFSET_TIME, timestampNanos);
        writeSeq++;
        return true;
    }

    /** Drains pending ticks into the off-heap SPOT column of OptionTable. */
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
}
