package com.panamamatrix;

import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorSpecies;

public class VectorHello {
    static final VectorSpecies<Float> SPECIES = FloatVector.SPECIES_256;

    public static void main(String[] args) {
        int n = 1003;
        float[] a = new float[n];
        float[] b = new float[n];
        float[] out = new float[n];
        for (int k = 0; k < n; k++) {
            a[k] = k;
            b[k] = 2f * k;
        }

        int i = 0;
        int upper = SPECIES.loopBound(n);
        for (; i < upper; i += SPECIES.length()) {
            FloatVector va = FloatVector.fromArray(SPECIES, a, i);
            FloatVector vb = FloatVector.fromArray(SPECIES, b, i);
            va.mul(vb).intoArray(out, i);
        }
        for (; i < n; i++) {          // tail: the leftover 3 elements
            out[i] = a[i] * b[i];
        }

        boolean ok = true;
        for (int k = 0; k < n; k++) {
            if (out[k] != a[k] * b[k]) ok = false;
        }
        System.out.println("Lanes: " + SPECIES.length() + ", results match scalar: " + ok);
    }
}