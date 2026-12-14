# PanamaMatrix

An off-heap quantitative pricing engine in Java 25. It prices 100,000 options
and compares a standard scalar baseline with a Vector API (SIMD) version.

## Purpose
To show that modern Java can match native-code performance for high-volume
option pricing, without JNI and without garbage-collection pauses.

## Off-heap layout
All option data lives in one off-heap block (MemorySegment), stored by column:
[ spot x N ][ strike x N ][ time x N ][ vol x N ][ rate x N ]

Each value is a 4-byte float, so 100,000 options use 2,000,000 bytes.
The block is owned by an Arena and freed when the Arena is closed.

## Progress
- Week 1: off-heap OptionTable (done). Largest size tested: [write yours here]