# PanamaMatrix

An off-heap quantitative derivatives pricing engine in Java 25. It prices 100,000 European call options and compares a standard scalar baseline with a Vector API (SIMD) implementation operating directly on off-heap memory.

## Purpose
To demonstrate that modern Java can achieve native-level throughput for high-volume option pricing without JNI overhead and without Garbage Collection (GC) pauses.

## Tech Stack
- **Language & Runtime:** Java 25 (JDK 25.0.2)
- **Off-Heap Memory:** Project Panama Foreign Function & Memory API (`Arena`, `MemorySegment`, `ValueLayout`)
- **SIMD Acceleration:** Java Vector API (`jdk.incubator.vector`, `FloatVector.SPECIES_256`)
- **Build Tool:** Maven

## Off-Heap Memory Layout
All option data lives in a single contiguous off-heap block (`MemorySegment`) allocated with 64-byte cache-line alignment and stored in columnar Structure-of-Arrays (SoA) format:

```text
[ spot x N ][ strike x N ][ time x N ][ vol x N ][ rate x N ]
```

Each value is a 4-byte `float` (20 bytes per option), so 100,000 options occupy **2,000,000 bytes** (~1.91 MB) outside the Java heap. The memory block is scoped to a confined `Arena` and deterministically freed when the `Arena` closes.

## Project Structure
- `OptionTable.java` — Manages the off-heap `MemorySegment` lifecycle and columnar read/write operations.
- `BlackScholes.java` & `ScalarBaseline.java` — Standard single-threaded scalar Black-Scholes pricing baseline.
- `VectorBlackScholes.java` — 8-lane SIMD Black-Scholes implementation using `FloatVector` on heap arrays.
- `OffHeapVectorBlackScholes.java` — Zero-copy SIMD Black-Scholes reading inputs and writing option prices directly to off-heap `MemorySegment` blocks (with scalar tail handling for `N % 8` leftovers).
- `OffHeapCompare.java` — Accuracy verifier and three-way benchmark harness (50 JIT warm-up runs, 30 timed runs).

## Benchmark Results (100,000 Options)
Measured on JDK 25.0.2 (`FloatVector.SPECIES_256`, 8 floats per SIMD vector):

| Implementation | Avg Time (100k options) | Speedup vs. Scalar | Max Diff vs. Scalar |
| :--- | :---: | :---: | :---: |
| **Scalar Baseline (`float[]`)** | 4.91 ms | 1.00x | — |
| **Vector API (Heap `float[]`)** | 0.62 ms | **7.97x** | `< 2.0e-4` (`match=true`) |
| **Vector API (Off-Heap `MemorySegment`)** | 0.79 ms | **6.22x** | `< 2.0e-4` (`match=true`) |

## Build & Run
Because `jdk.incubator.vector` is an incubating module in Java 25, pass `--add-modules jdk.incubator.vector` at both compile and runtime:

```bash
mvn compile
java --add-modules jdk.incubator.vector -cp target/classes com.panamamatrix.OffHeapCompare
```

## Progress
- **Week 1:** Implemented columnar off-heap `OptionTable` using Project Panama `Arena` and `MemorySegment` (done). Largest size tested: **10,000,000** options (200 MB off-heap).
- **Week 2:** Implemented scalar Black-Scholes baseline, heap Vector API version, and zero-copy off-heap Vector API pricing (`OffHeapVectorBlackScholes`) with tail handling (`100,003` rows verified) and a three-way benchmark (`OffHeapCompare`) achieving **6.22x** off-heap SIMD speedup.
