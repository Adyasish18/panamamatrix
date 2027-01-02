package com.panamamatrix;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.ByteOrder;
import java.util.Random;
import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

/**
 * Week 4 CLI report.
 * Usage: BenchmarkCliReport [numberOfOptions] [timedRuns]
 * Defaults: 100000 options, 30 timed runs.
 * Run with: --add-modules jdk.incubator.vector -XX:+UseZGC
 */
public class BenchmarkCliReport {

    private static final VectorSpecies<Float> SPECIES = FloatVector.SPECIES_256;   // 8 floats per step
    private static final ByteOrder ORDER = ByteOrder.nativeOrder();
    private static final int WARMUP_RUNS = 400;
    private static final int OUTPUT_COLUMN = 5;          // columns 0-4 are inputs, column 5 is the fee

    public static void main(String[] args) {
        int numOptions = args.length > 0 ? Integer.parseInt(args[0]) : 100_000;
        int timedRuns = args.length > 1 ? Integer.parseInt(args[1]) : 30;

        System.out.println("=========================================================================");
        System.out.println("               PANAMAMATRIX - WEEK 4 CLI BENCHMARK REPORT                ");
        System.out.println("=========================================================================");
        System.out.printf("Java Version : %s | SIMD Lanes: %d (%s)%n",
                System.getProperty("java.version"), SPECIES.length(), SPECIES);
        System.out.printf("Workload     : %,d Options | Warmup: %d | Timed Runs: %d%n",
                numOptions, WARMUP_RUNS, timedRuns);
        printGcInfo();
        System.out.println("-------------------------------------------------------------------------");

        long offHeapBytes = (long) numOptions * (OUTPUT_COLUMN + 1) * Float.BYTES;
        long heapBeforeMb = usedHeapMb();

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment table = arena.allocate(offHeapBytes, 64);
            populateRandomOptions(table, numOptions);

            // 1. Scalar baseline (off-heap data, one option per step)
            for (int i = 0; i < WARMUP_RUNS; i++) priceScalar(table, numOptions, 0, numOptions);
            long scalarTotalNs = 0;
            for (int i = 0; i < timedRuns; i++) {
                long t0 = System.nanoTime();
                priceScalar(table, numOptions, 0, numOptions);
                scalarTotalNs += System.nanoTime() - t0;
            }
            double scalarAvgMs = scalarTotalNs / (double) timedRuns / 1_000_000.0;

            float[] scalarFees = readFees(table, numOptions);      // keep them for the correctness check

            // 2. Vector API (SIMD) version (off-heap data, 8 options per step)
            for (int i = 0; i < WARMUP_RUNS; i++) priceSimd(table, numOptions);
            long simdTotalNs = 0;
            for (int i = 0; i < timedRuns; i++) {
                long t0 = System.nanoTime();
                priceSimd(table, numOptions);
                simdTotalNs += System.nanoTime() - t0;
            }
            double simdAvgMs = simdTotalNs / (double) timedRuns / 1_000_000.0;

            // 3. Correctness: the SIMD fees must equal the scalar fees
            float[] simdFees = readFees(table, numOptions);
            double maxDiff = 0;
            for (int i = 0; i < numOptions; i++) {
                maxDiff = Math.max(maxDiff, Math.abs(scalarFees[i] - simdFees[i]));
            }

            double speedup = scalarAvgMs / simdAvgMs;
            double throughputMillions = numOptions / (simdAvgMs / 1000.0) / 1_000_000.0;

            System.out.printf("%n[1] PRICING LATENCY & THROUGHPUT (%,d OPTIONS)%n", numOptions);
            System.out.printf("  Scalar Off-Heap Latency : %8.3f ms  (1.00x baseline)%n", scalarAvgMs);
            System.out.printf("  SIMD Off-Heap Latency   : %8.3f ms  (%.2fx speedup)%n", simdAvgMs, speedup);
            System.out.printf("  SIMD Throughput         : %8.2f Million options/sec%n", throughputMillions);
            System.out.printf("  Sample Option #0 Fee    : %.4f%n", simdFees[0]);

            System.out.println("\n[2] CORRECTNESS CHECK");
            System.out.printf("  Max |scalar - SIMD| fee difference : %.6f  ->  %s%n",
                    maxDiff, maxDiff < 1e-3 ? "PASS" : "FAIL");

            System.out.println("\n[3] MEMORY & GARBAGE COLLECTION AUDIT");
            System.out.printf("  Off-Heap Allocated      : %,d bytes (%.2f MB)%n",
                    table.byteSize(), table.byteSize() / (1024.0 * 1024.0));
            System.out.printf("  Java Heap Used          : %d MB (before) -> %d MB (during)%n",
                    heapBeforeMb, usedHeapMb());
            printGcStats();
        }

        System.out.println("  Arena Status            : CLOSED (off-heap memory freed deterministically)");
        System.out.println("=========================================================================");
    }

    private static long columnOffset(int n, int column) {
        return (long) column * n * Float.BYTES;
    }

    private static void populateRandomOptions(MemorySegment seg, int n) {
        Random rng = new Random(42);
        for (int i = 0; i < n; i++) {
            seg.setAtIndex(ValueLayout.JAVA_FLOAT, i, 90f + rng.nextFloat() * 30f);              // spot
            seg.setAtIndex(ValueLayout.JAVA_FLOAT, n + i, 95f + rng.nextFloat() * 20f);          // strike
            seg.setAtIndex(ValueLayout.JAVA_FLOAT, 2L * n + i, 0.25f + rng.nextFloat());         // time
            seg.setAtIndex(ValueLayout.JAVA_FLOAT, 3L * n + i, 0.15f + rng.nextFloat() * 0.2f);  // volatility
            seg.setAtIndex(ValueLayout.JAVA_FLOAT, 4L * n + i, 0.05f);                           // rate
        }
    }

    private static float[] readFees(MemorySegment seg, int n) {
        float[] fees = new float[n];
        for (int i = 0; i < n; i++) {
            fees[i] = seg.getAtIndex(ValueLayout.JAVA_FLOAT, (long) OUTPUT_COLUMN * n + i);
        }
        return fees;
    }

    // Scalar pricing of options from (inclusive) to to (exclusive)
    private static void priceScalar(MemorySegment seg, int n, int from, int to) {
        long sOff = columnOffset(n, 0), kOff = columnOffset(n, 1), tOff = columnOffset(n, 2);
        long vOff = columnOffset(n, 3), rOff = columnOffset(n, 4), outOff = columnOffset(n, OUTPUT_COLUMN);
        for (int i = from; i < to; i++) {
            long idx = (long) i * Float.BYTES;
            float s = seg.get(ValueLayout.JAVA_FLOAT, sOff + idx);
            float k = seg.get(ValueLayout.JAVA_FLOAT, kOff + idx);
            float t = seg.get(ValueLayout.JAVA_FLOAT, tOff + idx);
            float v = seg.get(ValueLayout.JAVA_FLOAT, vOff + idx);
            float r = seg.get(ValueLayout.JAVA_FLOAT, rOff + idx);

            float volSqrtT = v * (float) Math.sqrt(t);
            float d1 = ((float) Math.log(s / k) + (r + 0.5f * v * v) * t) / volSqrtT;
            float d2 = d1 - volSqrtT;
            float price = s * scalarCnd(d1) - k * (float) Math.exp(-r * t) * scalarCnd(d2);
            seg.set(ValueLayout.JAVA_FLOAT, outOff + idx, price);
        }
    }

    private static void priceSimd(MemorySegment seg, int n) {
        long sOff = columnOffset(n, 0), kOff = columnOffset(n, 1), tOff = columnOffset(n, 2);
        long vOff = columnOffset(n, 3), rOff = columnOffset(n, 4), outOff = columnOffset(n, OUTPUT_COLUMN);
        int step = SPECIES.length();
        int limit = SPECIES.loopBound(n);

        for (int i = 0; i < limit; i += step) {
            long byteOffset = (long) i * Float.BYTES;
            FloatVector s = FloatVector.fromMemorySegment(SPECIES, seg, sOff + byteOffset, ORDER);
            FloatVector k = FloatVector.fromMemorySegment(SPECIES, seg, kOff + byteOffset, ORDER);
            FloatVector t = FloatVector.fromMemorySegment(SPECIES, seg, tOff + byteOffset, ORDER);
            FloatVector v = FloatVector.fromMemorySegment(SPECIES, seg, vOff + byteOffset, ORDER);
            FloatVector r = FloatVector.fromMemorySegment(SPECIES, seg, rOff + byteOffset, ORDER);

            FloatVector volSqrtT = v.mul(t.lanewise(VectorOperators.SQRT));
            FloatVector drift = r.add(v.mul(v).mul(0.5f)).mul(t);
            FloatVector d1 = s.div(k).lanewise(VectorOperators.LOG).add(drift).div(volSqrtT);
            FloatVector d2 = d1.sub(volSqrtT);

            FloatVector discountedStrike = k.mul(r.neg().mul(t).lanewise(VectorOperators.EXP));
            FloatVector price = s.mul(simdCnd(d1)).sub(discountedStrike.mul(simdCnd(d2)));
            price.intoMemorySegment(seg, outOff + byteOffset, ORDER);
        }

        priceScalar(seg, n, limit, n);      // tail: options left over when n is not a multiple of 8
    }

    // Abramowitz and Stegun normal CDF approximation (scalar)
    private static float scalarCnd(float x) {
        float absX = Math.abs(x);
        float t = 1.0f / (1.0f + 0.2316419f * absX);
        float poly = t * (0.319381530f + t * (-0.356563782f + t * (1.781477937f + t * (-1.821255978f + t * 1.330274429f))));
        float pdf = 0.39894228f * (float) Math.exp(-0.5f * x * x);
        float cnd = 1.0f - pdf * poly;
        return x >= 0 ? cnd : 1.0f - cnd;
    }

    // Same approximation for 8 values at once
    private static FloatVector simdCnd(FloatVector x) {
        FloatVector one = FloatVector.broadcast(SPECIES, 1.0f);
        FloatVector t = one.div(x.abs().mul(0.2316419f).add(1.0f));
        FloatVector poly = t.mul(1.330274429f).add(-1.821255978f)
                .mul(t).add(1.781477937f)
                .mul(t).add(-0.356563782f)
                .mul(t).add(0.319381530f)
                .mul(t);
        FloatVector pdf = x.mul(x).mul(-0.5f).lanewise(VectorOperators.EXP).mul(0.39894228f);
        FloatVector positive = one.sub(pdf.mul(poly));
        return positive.blend(one.sub(positive), x.lt(0.0f));
    }

    private static long usedHeapMb() {
        Runtime rt = Runtime.getRuntime();
        return (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
    }

    private static void printGcInfo() {
        StringBuilder names = new StringBuilder();
        boolean zgc = false;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (names.length() > 0) names.append(", ");
            names.append(gc.getName());
            if (gc.getName().startsWith("ZGC")) zgc = true;
        }
        System.out.println("Active GC    : " + names);
        if (!zgc) {
            System.out.println("Note         : not running with ZGC. Add -XX:+UseZGC to the VM options.");
        }
    }

    private static void printGcStats() {
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            System.out.printf("  GC [%s] -> Collections: %d | Total Time: %d ms%n",
                    gc.getName(), gc.getCollectionCount(), gc.getCollectionTime());
        }
        System.out.println("  (A pause total of 0 ms means every pause was shorter than 1 ms."
                + " Use -Xlog:gc for exact pause times.)");
    }
}