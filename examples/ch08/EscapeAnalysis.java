/**
 * Chapter 8: escape analysis and scalar replacement.
 *
 * Run and compare:
 *   java examples/ch08/EscapeAnalysis.java
 *   java -XX:-DoEscapeAnalysis examples/ch08/EscapeAnalysis.java
 *   java -Xlog:gc examples/ch08/EscapeAnalysis.java      (watch GC events, like GODEBUG=gctrace=1)
 */
public class EscapeAnalysis {

    static final com.sun.management.ThreadMXBean MX =
            (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();

    static long allocated() { return MX.getCurrentThreadAllocatedBytes(); }

    record Vec(double x, double y) {
        Vec plus(Vec o) { return new Vec(x + o.x, y + o.y); }
        double dot(Vec o) { return x * o.x + y * o.y; }
    }

    static Vec leaked; // a field write makes the object escape

    /** Creates 2 Vec objects per iteration, but none escape: the JIT can scalar-replace them. */
    static double noEscape(int n) {
        double acc = 0;
        for (int i = 0; i < n; i++) {
            Vec a = new Vec(i, i + 1);
            Vec b = a.plus(new Vec(1, 1));
            acc += b.dot(a);
        }
        return acc;
    }

    /** Same work, but every 1st object is published to a field: it must live on the heap. */
    static double escapes(int n) {
        double acc = 0;
        for (int i = 0; i < n; i++) {
            Vec a = new Vec(i, i + 1);
            leaked = a;
            acc += a.dot(a);
        }
        return acc;
    }

    /** The "struct of primitives" version never allocates, regardless of JIT decisions. */
    static double primitives(int n) {
        double acc = 0;
        for (int i = 0; i < n; i++) {
            double ax = i, ay = i + 1;
            double bx = ax + 1, by = ay + 1;
            acc += bx * ax + by * ay;
        }
        return acc;
    }

    public static void main(String[] args) {
        int n = 1_000_000;
        for (int round = 0; round < 5; round++) {
            long a0 = allocated();
            double r1 = noEscape(n);
            long a1 = allocated();
            double r2 = escapes(n);
            long a2 = allocated();
            double r3 = primitives(n);
            long a3 = allocated();
            System.out.printf("round %d: noEscape %,12d B | escapes %,12d B | primitives %,6d B  (%.0f %.0f %.0f)%n",
                    round, a1 - a0, a2 - a1, a3 - a2, r1, r2, r3);
        }
        System.out.println("Early rounds run interpreted/C1 code and allocate; once C2 compiles noEscape(),");
        System.out.println("its allocations disappear. Run with -XX:-DoEscapeAnalysis to see them come back.");
    }
}
