PanamaMatrix

An off-heap quantitative pricing engine in Java 25. It prices 100,000 options with
Black-Scholes and the Greeks, comparing a scalar baseline with a Vector API (SIMD)
version. The data is stored off-heap using Project Panama, and mock market ticks
are written directly into off-heap buffers.

Purpose

To show that modern Java can match native-code performance for high-volume option
pricing, without JNI and without garbage-collection pauses.

Results (100,000 options, 50 warm-up runs and 30 timed runs)

Black-Scholes:

Version	Time	Speedup
Scalar (heap float[])
4.58 ms	1.0x
Vector API (heap float[])
0.51 ms	8.96x
Vector API (off-heap MemorySegment)
0.63 ms	7.24x

Greeks (Delta, Gamma, Vega, Theta):

Version	Time	Speedup
Scalar
6.72 ms	1.0x
Vector API
1.03 ms	6.54x

Vector results match scalar results (Black-Scholes fees within 0.0002; Greeks within
float rounding). The scalar Monte Carlo baseline (100 paths per option) takes about
156 ms for the same batch, but it is a different algorithm, so it is not used for
the SIMD speedup.

Off-heap layout

All option data lives in one off-heap block (MemorySegment) owned by an Arena, stored
by column: [ spot x N ][ strike x N ][ time x N ][ vol x N ][ rate x N ]
Each value is a 4-byte float, so 100,000 options use 2,000,000 bytes.

Memory proof (ArenaProof)

1 GB off-heap block: process memory 208 MB -> 1238 MB while the Arena is open -> 214 MB
after close(). The Java heap stayed at 5-6 MB and System.gc() was not called. Reading
the segment after close throws an exception.

C interop (NativeDemo)

Linker and SymbolLookup call strlen and memcpy from the C library, passing pointers
into the off-heap option data (400,000 bytes copied and verified).

Market tick ingestion (OffHeapTickBuffer, TickRepriceDemo)

An off-heap ring buffer with 16-byte slots (int option index, float new price, long
timestamp). Ticks are written as primitive values, so no Java object is created per
tick. publish() returns false when the buffer is full instead of overwriting unread
ticks (2,000 ticks into 1,024 slots: 1,024 accepted, 976 rejected). The demo drains
50,000 ticks into the SPOT column of the OptionTable and reprices all 100,000 options
with the off-heap vector Black-Scholes.
Limitation: the buffer is single-threaded (confined Arena); a multi-producer version
would use the LMAX Disruptor.

Generational ZGC & CLI Audit (BenchmarkCliReport)

Executed 100,000 off-heap options (400 C2 JIT warm-up runs, 30 timed runs) on
256-bit SIMD (Species[float, 8, S_256_BIT]) with -XX:+UseZGC:
• Latency & Speedup: 5.594 ms scalar off-heap -> 0.771 ms SIMD off-heap (7.26x speedup).
• Peak CLI Throughput: 129.74 Million options/sec (max fee difference vs. scalar: 0.000034 -> PASS).
• ZGC Pause Audit: 0 ms total stop-the-world pause time across all 15 ZGC pause events (every pause < 1 ms).
• Memory Cleanup: 2,400,000 bytes (2.29 MB) off-heap MemorySegment deterministically freed on Arena.close().

How to run

VM options in IntelliJ (or on the java command line):
• Classes that use the Vector API: --add-modules jdk.incubator.vector
• NativeDemo (removes a warning): --enable-native-access=ALL-UNNAMED
• BenchmarkCliReport (Generational ZGC + GC logging): -XX:+UseZGC -Xlog:gc*:file=gc.log:time,uptime,level,tags --add-modules jdk.incubator.vector
Main classes:
• BaselineRun: scalar Monte Carlo baseline
• BlackScholesCheck: scalar Black-Scholes against five reference prices
• VectorHello: small Vector API test
• VectorCompare: scalar against vector Black-Scholes
• OffHeapCompare: scalar, vector (heap) and vector (off-heap)
• GreeksCheck: Greeks verified with a bump test
• GreeksCompare: scalar against vector Greeks
• NativeDemo: C library calls
• ArenaProof: off-heap memory freed on Arena.close()
• OffHeapTickBuffer, TickRepriceDemo: tick ingestion and repricing
• BenchmarkCliReport: unified CLI latency, throughput, correctness, and ZGC pause audit

Notes

• The vector code uses float and the scalar code uses double, so part of the speedup
comes from the data type.
• On a 2 MB table the heap vector version is slightly faster than the off-heap one.
Off-heap memory is about GC independence, memory control and direct use by C code,
not raw speed.

Progress

• Week 1: off-heap OptionTable and scalar baseline (done)
• Week 2: Vector API, C-library binding, benchmark and Arena proof (done)
• Week 3: Greeks and off-heap tick ingestion (done)
• Week 4: Generational ZGC and CLI latency/throughput report (done)