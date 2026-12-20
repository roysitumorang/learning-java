// javac-flags: --add-modules jdk.incubator.vector
import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

/**
 * JEP 508 (Java 25, tenth INCUBATOR): the Vector API — explicit SIMD, portable across CPUs.
 * Go has no portable SIMD in the standard library; this is like hand-written assembly made safe.
 *
 * Run: java --add-modules jdk.incubator.vector examples/ch12/preview/VectorApi.java
 */
public class VectorApi {

    static final VectorSpecies<Float> SPECIES = FloatVector.SPECIES_PREFERRED; // e.g. 8 floats with AVX2

    static float dotScalar(float[] a, float[] b) {
        float s = 0;
        for (int i = 0; i < a.length; i++) s += a[i] * b[i];
        return s;
    }

    static float dotVector(float[] a, float[] b) {
        var acc = FloatVector.zero(SPECIES);
        int i = 0;
        int upper = SPECIES.loopBound(a.length);
        for (; i < upper; i += SPECIES.length()) {
            var va = FloatVector.fromArray(SPECIES, a, i);
            var vb = FloatVector.fromArray(SPECIES, b, i);
            acc = va.fma(vb, acc);                       // fused multiply-add on all lanes
        }
        float s = acc.reduceLanes(VectorOperators.ADD);
        for (; i < a.length; i++) s += a[i] * b[i];      // tail
        return s;
    }

    public static void main(String[] args) {
        int n = 1 << 20;
        float[] a = new float[n], b = new float[n];
        for (int i = 0; i < n; i++) { a[i] = (i % 7) * 0.5f; b[i] = (i % 5) * 0.25f; }
        System.out.println("lanes per vector: " + SPECIES.length());
        for (int round = 0; round < 5; round++) {
            long t0 = System.nanoTime();
            float s1 = 0;
            for (int k = 0; k < 20; k++) s1 += dotScalar(a, b);
            long t1 = System.nanoTime();
            float s2 = 0;
            for (int k = 0; k < 20; k++) s2 += dotVector(a, b);
            long t2 = System.nanoTime();
            System.out.printf("round %d: scalar %6.1f ms | vector %6.1f ms | results %.4g vs %.4g%n",
                    round, (t1 - t0) / 1e6, (t2 - t1) / 1e6, s1, s2);
        }
    }
}
