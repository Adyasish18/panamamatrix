package com.panamamatrix;

import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorMask;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

public final class VectorBlackScholes {

    static final VectorSpecies<Float> SP = FloatVector.SPECIES_256;

    // N(x) for 8 values at once (same approximation as the scalar version)
    static FloatVector cnd(FloatVector x) {
        FloatVector one = FloatVector.broadcast(SP, 1f);
        FloatVector t = one.div(x.abs().mul(0.2316419f).add(1f));
        FloatVector h = t.mul(1.330274429f).add(-1.821255978f);
        h = t.mul(h).add(1.781477937f);
        h = t.mul(h).add(-0.356563782f);
        h = t.mul(h).add(0.319381530f);
        FloatVector poly = t.mul(h);
        FloatVector pdf = x.mul(x).mul(-0.5f).lanewise(VectorOperators.EXP).mul(0.39894228f);
        FloatVector w = one.sub(pdf.mul(poly));
        VectorMask<Float> negative = x.lt(0f);
        return w.blend(one.sub(w), negative);
    }

    public static void priceAll(float[] spot, float[] strike, float[] time,
                                float[] vol, float[] rate, float[] fee) {
        int n = spot.length;
        int i = 0;
        int upper = SP.loopBound(n);

        for (; i < upper; i += SP.length()) {          // 8 options per step
            FloatVector s = FloatVector.fromArray(SP, spot, i);
            FloatVector k = FloatVector.fromArray(SP, strike, i);
            FloatVector t = FloatVector.fromArray(SP, time, i);
            FloatVector v = FloatVector.fromArray(SP, vol, i);
            FloatVector r = FloatVector.fromArray(SP, rate, i);

            FloatVector volSqrtT = v.mul(t.lanewise(VectorOperators.SQRT));
            FloatVector drift = r.add(v.mul(v).mul(0.5f)).mul(t);
            FloatVector d1 = s.div(k).lanewise(VectorOperators.LOG).add(drift).div(volSqrtT);
            FloatVector d2 = d1.sub(volSqrtT);
            FloatVector discount = r.neg().mul(t).lanewise(VectorOperators.EXP);

            FloatVector price = s.mul(cnd(d1)).sub(k.mul(discount).mul(cnd(d2)));
            price.intoArray(fee, i);
        }

        for (; i < n; i++) {                             // tail: the leftover options
            fee[i] = (float) BlackScholes.call(spot[i], strike[i], time[i], vol[i], rate[i]);
        }
    }
}