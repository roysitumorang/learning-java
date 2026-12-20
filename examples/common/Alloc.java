// This file is a template. Each example that measures allocations contains a copy of
// the small helper below (single-file programs can't import each other on Java 21).
//
//   static final com.sun.management.ThreadMXBean MX =
//       (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
//
//   /** Bytes allocated so far by the current thread (≈ runtime.MemStats.TotalAlloc). */
//   static long allocated() { return MX.getCurrentThreadAllocatedBytes(); }
//
// Usage:
//   long before = allocated();
//   doWork();
//   long bytes = allocated() - before;
//
// Always warm up first (run the code a few thousand times) so the JIT has compiled it;
// interpreted code allocates things that compiled code eliminates.
public class Alloc {
    static final com.sun.management.ThreadMXBean MX =
            (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();

    static long allocated() {
        return MX.getCurrentThreadAllocatedBytes();
    }

    public static void main(String[] args) {
        long before = allocated();
        byte[] b = new byte[1024];
        long after = allocated();
        System.out.println("new byte[1024] allocated " + (after - before) + " bytes (header + data), len=" + b.length);
    }
}
