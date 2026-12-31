package panamamatrix;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Random;
import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorSpecies;

public class BenchmarkCliReport {

    private static final VectorSpecies<Float> SPECIES = FloatVector.SPECIES_PREFERRED;
    private static final int NUM_OPTIONS = 100_000;
    private static final int WARMUP_RUNS = 50;
    private static final int TIMED_RUNS = 30;

    public static void main(String[] args) {
        System.out.println("=========================================================================");
        System.out.println("               PANAMAMATRIX - WEEK 4 CLI BENCHMARK REPORT                ");
        System.out.println("=========================================================================");
        System.out.printf("Java Version : %s | SIMD Lanes: %d (%s)%n",
                System.getProperty("java.version"), SPECIES.length(), SPECIES);
        System.out.printf("Workload     : %,d Options | Warmup: %d | Timed Runs: %d%n",
                NUM_OPTIONS, WARMUP_RUNS, TIMED_RUNS);
        printGcInfo();
        System.out.println("-------------------------------------------------------------------------");

        long offHeapBytes = (long) NUM_OPTIONS * 6 * Float.BYTES; // 5 inputs + 1 price output
        long heapBeforeMb = usedHeapMb();

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment table = arena.allocate(offHeapBytes, Float.BYTES);
            populateRandomOptions(table, NUM_OPTIONS);

            // 1. Scalar Baseline Benchmark
            for (int i = 0; i < WARMUP_RUNS; i++) runScalarPricing(table, NUM_OPTIONS);
            long scalarTotalNs = 0;
            for (int i = 0; i < TIMED_RUNS; i++) {
                long t0 = System.nanoTime();
                runScalarPricing(table, NUM_OPTIONS);
                scalarTotalNs += (System.nanoTime() - t0);
            }
            double scalarAvgMs = (scalarTotalNs / (double) TIMED_RUNS) / 1_000_000.0;

            // 2. Off-Heap Vector API (SIMD) Benchmark
            for (int i = 0; i < WARMUP_RUNS; i++) runSimdPricing(table, NUM_OPTIONS);
            long simdTotalNs = 0;
            for (int i = 0; i < TIMED_RUNS; i++) {
                long t0 = System.nanoTime();
                runSimdPricing(table, NUM_OPTIONS);
                simdTotalNs += (System.nanoTime() - t0);
            }
            double simdAvgMs = (simdTotalNs / (double) TIMED_RUNS) / 1_000_000.0;

            double speedup = scalarAvgMs / simdAvgMs;
            double throughputMillions = (NUM_OPTIONS / (simdAvgMs / 1000.0)) / 1_000_000.0;

            System.out.println("\n[1] PRICING LATENCY & THROUGHPUT (100,000 OPTIONS)");
            System.out.printf("  Scalar Off-Heap Latency : %6.3f ms  (1.00x baseline)%n", scalarAvgMs);
            System.out.printf("  SIMD Off-Heap Latency   : %6.3f ms  (%.2fx speedup)%n", simdAvgMs, speedup);
            System.out.printf("  Peak SIMD Throughput    : %6.2f Million options/sec%n", throughputMillions);
            System.out.printf("  Sample Option #0 Price  : $%.4f%n",
                    table.getAtIndex(ValueLayout.JAVA_FLOAT, 5L * NUM_OPTIONS));

            System.out.println("\n[2] MEMORY & GARBAGE COLLECTION AUDIT");
            System.out.printf("  Off-Heap Allocated      : %,d bytes (%.2f MB)%n",
                    table.byteSize(), table.byteSize() / (1024.0 * 1024.0));
            System.out.printf("  Java Heap Used          : %d MB (before) -> %d MB (during)%n",
                    heapBeforeMb, usedHeapMb());
            printGcStats();
        }

        System.out.println("  Arena Status            : CLOSED (Off-heap memory deterministically freed)");
        System.out.println("=========================================================================");
    }

    private static void populateRandomOptions(MemorySegment seg, int n) {
        Random rng = new Random(42);
        for (int i = 0; i < n; i++) {
            seg.setAtIndex(ValueLayout.JAVA_FLOAT, i, 90f + rng.nextFloat() * 30f);          // spot
            seg.setAtIndex(ValueLayout.JAVA_FLOAT, n + i, 95f + rng.nextFloat() * 20f);      // strike
            seg.setAtIndex(ValueLayout.JAVA_FLOAT, 2L * n + i, 0.25f + rng.nextFloat());     // time
            seg.setAtIndex(ValueLayout.JAVA_FLOAT, 3L * n + i, 0.15f + rng.nextFloat() * 0.2f); // vol
            seg.setAtIndex(ValueLayout.JAVA_FLOAT, 4L * n + i, 0.05f);                       // rate
        }
    }

    private static void runScalarPricing(MemorySegment seg, int n) {
        long sOff = 0, kOff = (long) n * 4, tOff = 2L * n * 4, vOff = 3L * n * 4, rOff = 4L * n * 4, outOff = 5L * n * 4;
        for (int i = 0; i < n; i++) {
            long idx = (long) i * 4;
            float s = seg.get(ValueLayout.JAVA_FLOAT, sOff + idx);
            float k = seg.get(ValueLayout.JAVA_FLOAT, kOff + idx);
            float t = seg.get(ValueLayout.JAVA_FLOAT, tOff + idx);
            float v = seg.get(ValueLayout.JAVA_FLOAT, vOff + idx);
            float r = seg.get(ValueLayout.JAVA_FLOAT, rOff + idx);

            float volSqrtT = v * (float) Math.sqrt(t);
            float d1 = ((float) Math.log(s / k) + (r + 0.5f * v * v) * t) / volSqrtT;
            float d2 = d1 - volSqrtT;
            float price = s * fastCnd(d1) - k * (float) Math.exp(-r * t) * fastCnd(d2);
            seg.set(ValueLayout.JAVA_FLOAT, outOff + idx, price);
        }
    }

    private static void runSimdPricing(MemorySegment seg, int n) {
        long sOff = 0, kOff = (long) n * 4, tOff = 2L * n * 4, vOff = 3L * n * 4, rOff = 4L * n * 4, outOff = 5L * n * 4;
        int step = SPECIES.length();
        int limit = SPECIES.loopBound(n);

        for (int i = 0; i < limit; i += step) {
            long byteOffset = (long) i * 4;
            FloatVector s = FloatVector.fromMemorySegment(SPECIES, seg, sOff + byteOffset, java.nio.ByteOrder.nativeOrder());
            FloatVector k = FloatVector.fromMemorySegment(SPECIES, seg, kOff + byteOffset, java.nio.ByteOrder.nativeOrder());
            FloatVector t = FloatVector.fromMemorySegment(SPECIES, seg, tOff + byteOffset, java.nio.ByteOrder.nativeOrder());
            FloatVector v = FloatVector.fromMemorySegment(SPECIES, seg, vOff + byteOffset, java.nio.ByteOrder.nativeOrder());
            FloatVector r = FloatVector.fromMemorySegment(SPECIES, seg, rOff + byteOffset, java.nio.ByteOrder.nativeOrder());

            FloatVector sqrtT = t.lanewise(jdk.incubator.vector.VectorOperators.SQRT);
            FloatVector volSqrtT = v.mul(sqrtT);
            FloatVector logSK = s.div(k).lanewise(jdk.incubator.vector.VectorOperators.LOG);
            FloatVector drift = r.add(v.mul(v).mul(0.5f)).mul(t);
            FloatVector d1 = logSK.add(drift).div(volSqrtT);
            FloatVector d2 = d1.sub(volSqrtT);

            FloatVector discK = k.mul(r.neg().mul(t).lanewise(jdk.incubator.vector.VectorOperators.EXP));
            FloatVector price = s.mul(simdCnd(d1)).sub(discK.mul(simdCnd(d2)));
            price.intoMemorySegment(seg, outOff + byteOffset, java.nio.ByteOrder.nativeOrder());
        }
    }

    // Abramowitz & Stegun fast normal CDF approximation for scalar & SIMD parity
    private static float fastCnd(float x) {
        float absX = Math.abs(x);
        float t = 1.0f / (1.0f + 0.2316419f * absX);
        float poly = t * (0.319381530f + t * (-0.356563782f + t * (1.781477937f + t * (-1.821255978f + t * 1.330274429f))));
        float pdf = 0.39894228f * (float) Math.exp(-0.5f * x * x);
        float cnd = 1.0f - pdf * poly;
        return x >= 0 ? cnd : 1.0f - cnd;
    }

    private static FloatVector simdCnd(FloatVector x) {
        FloatVector absX = x.abs();
        FloatVector t = FloatVector.broadcast(SPECIES, 1.0f).div(absX.mul(0.2316419f).add(1.0f));
        FloatVector poly = t.mul(1.330274429f).add(-1.821255978f)
                .mul(t).add(1.781477937f)
                .mul(t).add(-0.356563782f)
                .mul(t).add(0.319381530f)
                .mul(t);
        FloatVector pdf = x.mul(x).mul(-0.5f).lanewise(jdk.incubator.vector.VectorOperators.EXP).mul(0.39894228f);
        FloatVector posCnd = FloatVector.broadcast(SPECIES, 1.0f).sub(pdf.mul(poly));
        FloatVector negCnd = FloatVector.broadcast(SPECIES, 1.0f).sub(posCnd);
        return posCnd.blend(negCnd, x.lt(0.0f));
    }

    private static long usedHeapMb() {
        Runtime rt = Runtime.getRuntime();
        return (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
    }

    private static void printGcInfo() {
        List<GarbageCollectorMXBean> beans = ManagementFactory.getGarbageCollectorMXBeans();
        String names = String.join(", ", beans.stream().map(GarbageCollectorMXBean::getName).toList());
        System.out.println("Active GC    : " + names);
    }

    private static void printGcStats() {
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            System.out.printf("  GC [%s] -> Collections: %d | Total Pause Time: %d ms%n",
                    gc.getName(), gc.getCollectionCount(), gc.getCollectionTime());
        }
    }
}
