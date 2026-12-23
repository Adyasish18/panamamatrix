# PanamaMatrix

An off-heap quantitative pricing engine in Java 25. It prices 100,000 options
with Black-Scholes and compares a scalar version against a Vector API (SIMD)
version, with the data stored off-heap using Project Panama.

## Purpose
To show that modern Java can match native-code performance for high-volume
option pricing, without JNI and without garbage-collection pauses.

## Results (100,000 options, 50 warm-up runs and 30 timed runs)
| Version | Time | Speedup |
|---|---|---|
| Scalar Black-Scholes (heap float[]) | 4.58 ms | 1.0x |
| Vector API (heap float[]) | 0.51 ms | 8.96x |
| Vector API (off-heap MemorySegment) | 0.63 ms | 7.24x |

Vector fees match the scalar fees (maximum difference about 0.0002).
Scalar Monte Carlo baseline (100 paths per option): about 156 ms for the batch.

## Off-heap layout
All option data lives in one off-heap block (MemorySegment) owned by an Arena,
stored by column:
[ spot x N ][ strike x N ][ time x N ][ vol x N ][ rate x N ]
Each value is a 4-byte float, so 100,000 options use 2,000,000 bytes.

## Memory proof (ArenaProof)
1 GB off-heap block: process memory 208 MB -> 1238 MB while the Arena is open
-> 214 MB after close(). The Java heap stayed at 5-6 MB and System.gc() was
not called. Reading the segment after close throws an exception.

## C interop (NativeDemo)
Linker and SymbolLookup call strlen and memcpy from the C library, passing
pointers into the off-heap option data (400,000 bytes copied and verified).

## How to run
Add these VM options in IntelliJ (or on the java command line):
- Vector API classes: --add-modules jdk.incubator.vector
- NativeDemo: --enable-native-access=ALL-UNNAMED

Main classes:
- OptionTable: off-heap option data
- BaselineRun: scalar Monte Carlo baseline
- BlackScholesCheck: scalar Black-Scholes against reference prices
- VectorHello: small Vector API test
- VectorCompare: scalar against vector Black-Scholes
- OffHeapCompare: scalar, vector heap and vector off-heap
- NativeDemo: C library calls
- ArenaProof: off-heap memory freed on Arena.close()

## Progress
- Week 1: off-heap OptionTable and scalar baseline (done)
- Week 2: Vector API, C-library binding, benchmark and Arena proof (done)
- Weeks 3 and 4: Greeks, market ticks with a ring buffer, ZGC, CLI report (next)