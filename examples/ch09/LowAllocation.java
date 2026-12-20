import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Chapter 9: allocation-free techniques, each measured against the "naive" version.
 *
 * Run: java examples/ch09/LowAllocation.java
 * Prove the zero-allocation paths with Epsilon GC (crashes if the heap fills up):
 *   java -XX:+UnlockExperimentalVMOptions -XX:+UseEpsilonGC -Xmx64m examples/ch09/LowAllocation.java zero
 */
public class LowAllocation {

    static final com.sun.management.ThreadMXBean MX =
            (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();

    static long allocated() { return MX.getCurrentThreadAllocatedBytes(); }

    // A batch of records in a wire format: "id,price_cents,qty\n"
    static final byte[] INPUT = buildInput(10_000);

    static byte[] buildInput(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(i).append(',').append(1000 + i % 500).append(',').append(1 + i % 9).append('\n');
        return sb.toString().getBytes(StandardCharsets.US_ASCII);
    }

    // =====================================================================================
    // 1. Parsing: String.split + Integer.parseInt vs scanning bytes in place
    // =====================================================================================

    /** Naive: creates a String per line, a String[] per split, Strings per field. */
    static long totalNaive(byte[] input) {
        String text = new String(input, StandardCharsets.US_ASCII);
        long total = 0;
        for (String line : text.split("\n")) {
            String[] f = line.split(",");
            total += Long.parseLong(f[1]) * Long.parseLong(f[2]);
        }
        return total;
    }

    /** Zero-allocation: walk the bytes once, parse numbers directly (like bytes.IndexByte + manual atoi). */
    static long totalZeroAlloc(byte[] input) {
        long total = 0;
        int i = 0, n = input.length;
        while (i < n) {
            // skip id
            while (input[i] != ',') i++;
            i++;
            long price = 0;
            byte b;
            while ((b = input[i++]) != ',') price = price * 10 + (b - '0');
            long qty = 0;
            while ((b = input[i++]) != '\n') qty = qty * 10 + (b - '0');
            total += price * qty;
        }
        return total;
    }

    // =====================================================================================
    // 2. Formatting output: String concat / String.format vs a reused byte buffer
    // =====================================================================================

    static int formatNaive(int n) {
        int bytes = 0;
        for (int i = 0; i < n; i++) {
            String line = String.format("order=%d total=%d%n", i, i * 3L);
            bytes += line.getBytes(StandardCharsets.US_ASCII).length;
        }
        return bytes;
    }

    /** Reused output buffer, like a bytes.Buffer you Reset() and strconv.AppendInt. */
    static final class ByteSink {
        byte[] buf = new byte[256];
        int len;

        void reset() { len = 0; }

        ByteSink ascii(String s) { // for constant labels; no allocation
            ensure(s.length());
            for (int i = 0; i < s.length(); i++) buf[len++] = (byte) s.charAt(i);
            return this;
        }

        ByteSink num(long v) { // strconv.AppendInt without the intermediate String
            ensure(20);
            if (v == 0) { buf[len++] = '0'; return this; }
            if (v < 0) { buf[len++] = '-'; v = -v; } // Long.MIN_VALUE not handled: demo code
            int start = len;
            while (v > 0) { buf[len++] = (byte) ('0' + v % 10); v /= 10; }
            for (int a = start, z = len - 1; a < z; a++, z--) { byte t = buf[a]; buf[a] = buf[z]; buf[z] = t; }
            return this;
        }

        ByteSink ch(char c) { ensure(1); buf[len++] = (byte) c; return this; }

        private void ensure(int extra) {
            if (len + extra > buf.length) buf = java.util.Arrays.copyOf(buf, Math.max(buf.length * 2, len + extra));
        }
    }

    static final ByteSink SINK = new ByteSink();

    static int formatReused(int n) {
        int bytes = 0;
        for (int i = 0; i < n; i++) {
            SINK.reset();
            SINK.ascii("order=").num(i).ascii(" total=").num(i * 3L).ch('\n');
            bytes += SINK.len; // in real code: out.write(SINK.buf, 0, SINK.len)
        }
        return bytes;
    }

    // =====================================================================================
    // 3. Collections: new list per call vs reused list; boxed vs primitive
    // =====================================================================================

    static long evensNaive(int[] data) {
        List<Integer> evens = new ArrayList<>(); // new list + growth + boxing every call
        for (int x : data) if ((x & 1) == 0) evens.add(x);
        long s = 0;
        for (int x : evens) s += x;
        return s;
    }

    static final int[] SCRATCH = new int[1 << 16];

    static long evensReused(int[] data) {
        int count = 0; // reuse a preallocated primitive scratch array: s = s[:0]
        for (int x : data) if ((x & 1) == 0) SCRATCH[count++] = x;
        long s = 0;
        for (int i = 0; i < count; i++) s += SCRATCH[i];
        return s;
    }

    // =====================================================================================
    // 4. Hidden allocations: varargs, values(), iterator, autoboxing in logging
    // =====================================================================================

    enum Side { BUY, SELL }

    static final Side[] SIDES = Side.values(); // cache: values() clones the array each call
    static boolean debugEnabled = false;

    static int hiddenNaive(int n) {
        int acc = 0;
        for (int i = 0; i < n; i++) {
            acc += Side.values()[i & 1].ordinal();         // array clone per call
            acc += max(i, acc, 7);                          // varargs array per call
            log("processing order %d of %d", i, n);         // varargs + boxing even when disabled
        }
        return acc;
    }

    static int hiddenFixed(int n) {
        int acc = 0;
        for (int i = 0; i < n; i++) {
            acc += SIDES[i & 1].ordinal();
            acc += max3(i, acc, 7);
            if (debugEnabled) log("processing order %d of %d", i, n); // guard: no work when off
        }
        return acc;
    }

    static int max(int... xs) { int m = Integer.MIN_VALUE; for (int x : xs) m = Math.max(m, x); return m; }
    static int max3(int a, int b, int c) { return Math.max(a, Math.max(b, c)); }
    static void log(String fmt, Object... args) { if (debugEnabled) System.out.printf(fmt + "%n", args); }

    // =====================================================================================

    interface Job { long run(); }

    static void measure(String name, Job naive, Job fast) {
        for (int i = 0; i < 300; i++) { naive.run(); fast.run(); } // warm-up for the JIT
        long a0 = allocated();
        long t0 = System.nanoTime();
        long r1 = naive.run();
        long t1 = System.nanoTime();
        long a1 = allocated();
        long r2 = fast.run();
        long t2 = System.nanoTime();
        long a2 = allocated();
        if (r1 != r2) throw new AssertionError(name + ": results differ " + r1 + " vs " + r2);
        System.out.printf("%-22s naive: %,11d B %,8d us | optimized: %,7d B %,6d us%n",
                name, a1 - a0, (t1 - t0) / 1000, a2 - a1, (t2 - t1) / 1000);
    }

    public static void main(String[] args) {
        int[] data = new int[50_000];
        for (int i = 0; i < data.length; i++) data[i] = i * 31 + 7;

        if (args.length > 0 && args[0].equals("zero")) {
            // Only the optimized paths, many times. Under Epsilon GC with a 64 MB heap this
            // would crash with OutOfMemoryError if they allocated per call.
            long sink = 0;
            for (int i = 0; i < 20_000; i++) {
                sink += totalZeroAlloc(INPUT) + formatReused(1_000) + evensReused(data) + hiddenFixed(1_000);
            }
            System.out.println("Survived Epsilon GC: optimized paths allocate nothing per call. " + sink);
            return;
        }

        measure("parse records", () -> totalNaive(INPUT), () -> totalZeroAlloc(INPUT));
        measure("format output", () -> formatNaive(10_000), () -> formatReused(10_000));
        measure("filter collection", () -> evensNaive(data), () -> evensReused(data));
        measure("hidden allocations", () -> hiddenNaive(10_000), () -> hiddenFixed(10_000));
    }
}
