package com.panamamatrix;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

public final class OffHeapVectorBlackScholes {

    static final VectorSpecies<Float> SP = FloatVector.SPECIES_256;

    // Reads the five columns straight from the off-heap table and writes the fees off-heap
    public static void priceAll(OptionTable table, MemorySegment fee) {
        MemorySegment data = table.segment();
        int n = table.rows();
        long columnBytes = (long) n * Float.BYTES;
        ByteOrder order = ByteOrder.nativeOrder();

        int i = 0;
        int upper = SP.loopBound(n);
        for (; i < upper; i += SP.length()) {
            long offset = (long) i * Float.BYTES;

            FloatVector s = FloatVector.fromMemorySegment(SP, data, OptionTable.SPOT * columnBytes + offset, order);
            FloatVector k = FloatVector.fromMemorySegment(SP, data, OptionTable.STRIKE * columnBytes + offset, order);
            FloatVector t = FloatVector.fromMemorySegment(SP, data, OptionTable.TIME * columnBytes + offset, order);
            FloatVector v = FloatVector.fromMemorySegment(SP, data, OptionTable.VOL * columnBytes + offset, order);
            FloatVector r = FloatVector.fromMemorySegment(SP, data, OptionTable.RATE * columnBytes + offset, order);

            FloatVector volSqrtT = v.mul(t.lanewise(VectorOperators.SQRT));
            FloatVector drift = r.add(v.mul(v).mul(0.5f)).mul(t);
            FloatVector d1 = s.div(k).lanewise(VectorOperators.LOG).add(drift).div(volSqrtT);
            FloatVector d2 = d1.sub(volSqrtT);
            FloatVector discount = r.neg().mul(t).lanewise(VectorOperators.EXP);

            FloatVector price = s.mul(VectorBlackScholes.cnd(d1))
                    .sub(k.mul(discount).mul(VectorBlackScholes.cnd(d2)));
            price.intoMemorySegment(fee, offset, order);
        }

        for (; i < n; i++) {                                  // tail: the leftover options
            double value = BlackScholes.call(
                    table.get(OptionTable.SPOT, i), table.get(OptionTable.STRIKE, i),
                    table.get(OptionTable.TIME, i), table.get(OptionTable.VOL, i),
                    table.get(OptionTable.RATE, i));
            fee.setAtIndex(ValueLayout.JAVA_FLOAT, i, (float) value);
        }
    }
}