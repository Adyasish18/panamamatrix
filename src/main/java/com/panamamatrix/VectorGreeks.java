package com.panamamatrix;

import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

public final class VectorGreeks {

    static final VectorSpecies<Float> SP = FloatVector.SPECIES_256;

    // Delta, Gamma, Vega and Theta of a call option for 8 options per step
    public static void priceAll(float[] spot, float[] strike, float[] time,
                                float[] vol, float[] rate,
                                float[] delta, float[] gamma, float[] vega, float[] theta) {
        int n = spot.length;
        int i = 0;
        int upper = SP.loopBound(n);

        for (; i < upper; i += SP.length()) {
            FloatVector s = FloatVector.fromArray(SP, spot, i);
            FloatVector k = FloatVector.fromArray(SP, strike, i);
            FloatVector t = FloatVector.fromArray(SP, time, i);
            FloatVector v = FloatVector.fromArray(SP, vol, i);
            FloatVector r = FloatVector.fromArray(SP, rate, i);

            FloatVector sqrtT = t.lanewise(VectorOperators.SQRT);
            FloatVector volSqrtT = v.mul(sqrtT);
            FloatVector drift = r.add(v.mul(v).mul(0.5f)).mul(t);
            FloatVector d1 = s.div(k).lanewise(VectorOperators.LOG).add(drift).div(volSqrtT);
            FloatVector d2 = d1.sub(volSqrtT);
            FloatVector discount = r.neg().mul(t).lanewise(VectorOperators.EXP);

            // standard normal density at d1
            FloatVector pdf = d1.mul(d1).mul(-0.5f).lanewise(VectorOperators.EXP).mul(0.39894228f);

            FloatVector d = VectorBlackScholes.cnd(d1);
            FloatVector g = pdf.div(s.mul(volSqrtT));
            FloatVector ve = s.mul(pdf).mul(sqrtT);
            FloatVector th = s.mul(pdf).mul(v).div(sqrtT.mul(2f)).neg()
                    .sub(r.mul(k).mul(discount).mul(VectorBlackScholes.cnd(d2)));

            d.intoArray(delta, i);
            g.intoArray(gamma, i);
            ve.intoArray(vega, i);
            th.intoArray(theta, i);
        }

        for (; i < n; i++) {                              // tail: the leftover options
            Greeks.Result g = Greeks.call(spot[i], strike[i], time[i], vol[i], rate[i]);
            delta[i] = (float) g.delta();
            gamma[i] = (float) g.gamma();
            vega[i] = (float) g.vega();
            theta[i] = (float) g.theta();
        }
    }
}