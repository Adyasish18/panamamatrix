package com.panamamatrix;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

public class NativeDemo {

    public static void main(String[] args) throws Throwable {
        Linker linker = Linker.nativeLinker();
        SymbolLookup stdlib = linker.defaultLookup();

        // Part 1: call strlen from the C library
        MethodHandle strlen = linker.downcallHandle(
                stdlib.find("strlen").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment text = arena.allocateFrom("PanamaMatrix");
            long length = (long) strlen.invokeExact(text);
            System.out.println("C strlen(\"PanamaMatrix\") = " + length);
        }

        // Part 2: call memcpy from the C library on the off-heap option data
        MethodHandle memcpy = linker.downcallHandle(
                stdlib.find("memcpy").orElseThrow(),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                        ValueLayout.JAVA_LONG));

        int rows = 100_000;
        long bytes = (long) rows * Float.BYTES;

        try (OptionTable table = new OptionTable(rows);
             Arena arena = Arena.ofConfined()) {
            table.fillRandom(42);

            MemorySegment source = table.segment().asSlice(0, bytes);   // the stock price column
            MemorySegment copy = arena.allocate(bytes, 64);

            memcpy.invokeExact(copy, source, bytes);                    // C copies the data

            boolean identical = true;
            for (int i = 0; i < rows; i++) {
                if (copy.getAtIndex(ValueLayout.JAVA_FLOAT, i) != table.get(OptionTable.SPOT, i)) {
                    identical = false;
                    break;
                }
            }
            System.out.println("C memcpy copied " + bytes + " bytes, identical: " + identical);
        }
    }
}