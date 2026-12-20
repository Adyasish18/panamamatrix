package com.panamamatrix;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.SplittableRandom;

public final class OptionTable implements AutoCloseable {

    public static final int SPOT = 0;
    public static final int STRIKE = 1;
    public static final int TIME = 2;
    public static final int VOL = 3;
    public static final int RATE = 4;
    public static final int COLUMNS = 5;

    private final Arena arena;
    private final MemorySegment segment;
    private final int rows;

    public OptionTable(int rows) {
        this.rows = rows;
        this.arena = Arena.ofConfined();
        this.segment = arena.allocate((long) COLUMNS * rows * Float.BYTES, 64);
    }

    public int rows() { return rows; }
    public long byteSize() { return segment.byteSize(); }
    public MemorySegment segment() { return segment; }

    public float get(int column, int row) {
        return segment.getAtIndex(ValueLayout.JAVA_FLOAT, (long) column * rows + row);
    }

    public void set(int column, int row, float value) {
        segment.setAtIndex(ValueLayout.JAVA_FLOAT, (long) column * rows + row, value);
    }

    public void fillRandom(long seed) {
        SplittableRandom rnd = new SplittableRandom(seed);
        for (int i = 0; i < rows; i++) {
            float spot = 20f + (float) (rnd.nextDouble() * 480.0);
            set(SPOT, i, spot);
            set(STRIKE, i, spot * (0.8f + (float) (rnd.nextDouble() * 0.4)));
            set(TIME, i, 0.1f + (float) (rnd.nextDouble() * 1.9));
            set(VOL, i, 0.10f + (float) (rnd.nextDouble() * 0.40));
            set(RATE, i, 0.05f);
        }
    }

    @Override
    public void close() { arena.close(); }
}