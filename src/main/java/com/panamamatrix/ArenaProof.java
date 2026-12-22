
package com.panamamatrix;

import com.sun.management.OperatingSystemMXBean;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.management.ManagementFactory;

public class ArenaProof {

    static final OperatingSystemMXBean OS =
            (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();

    // Memory committed by the whole process (heap + off-heap + the JVM itself)
    static long processMb() {
        return OS.getCommittedVirtualMemorySize() / (1024 * 1024);
    }

    static long heapUsedMb() {
        Runtime rt = Runtime.getRuntime();
        return (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
    }

    static void report(String label) {
        System.out.printf("%-26s process memory: %6d MB | Java heap used: %4d MB%n",
                label, processMb(), heapUsedMb());
    }

    public static void main(String[] args) throws InterruptedException {
        long gigabyte = 1024L * 1024 * 1024;
        System.out.println("Max Java heap: " + Runtime.getRuntime().maxMemory() / (1024 * 1024) + " MB");

        report("1. Before allocation:");

        Arena arena = Arena.ofConfined();
        MemorySegment segment = arena.allocate(gigabyte, 64);   // 1 GB off-heap
        segment.setAtIndex(ValueLayout.JAVA_FLOAT, 0, 42.0f);
        System.out.println("   first value in the segment: " + segment.getAtIndex(ValueLayout.JAVA_FLOAT, 0));
        report("2. While Arena is open:");

        arena.close();                                          // memory goes back to the OS here
        Thread.sleep(500);
        report("3. After Arena.close():");

        try {
            segment.getAtIndex(ValueLayout.JAVA_FLOAT, 0);
            System.out.println("   unexpected: the segment can still be read");
        } catch (IllegalStateException e) {
            System.out.println("   reading after close fails: " + e.getMessage());
        }
        System.out.println("   System.gc() was never called.");

        // Same size on the Java heap
        try {
            float[] big = new float[(int) (gigabyte / Float.BYTES)];
            big[0] = 1f;
            System.out.println("Heap array of 1 GB: allocated (the heap limit is large enough)");
            report("4. With the heap array:");
        } catch (OutOfMemoryError e) {
            System.out.println("Heap array of 1 GB: FAILED with OutOfMemoryError (" + e.getMessage() + ")");
        }
    }
}