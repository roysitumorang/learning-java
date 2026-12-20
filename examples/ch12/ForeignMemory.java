// run-flags: --enable-native-access=ALL-UNNAMED
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;

/**
 * JEP 454 (Java 22): Foreign Function & Memory API — off-heap memory with deterministic lifetimes
 * and calling C without JNI. The safe replacement for sun.misc.Unsafe (whose memory methods now warn: JEP 498).
 *
 * Run: java --enable-native-access=ALL-UNNAMED examples/ch12/ForeignMemory.java
 */
public class ForeignMemory {

    static final com.sun.management.ThreadMXBean MX =
            (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();

    // A C-like struct: struct Trade { int64 id; double price; int32 qty; int32 pad; }
    static final MemoryLayout TRADE = MemoryLayout.structLayout(
            ValueLayout.JAVA_LONG.withName("id"),
            ValueLayout.JAVA_DOUBLE.withName("price"),
            ValueLayout.JAVA_INT.withName("qty"),
            MemoryLayout.paddingLayout(4));
    static final VarHandle PRICE = TRADE.arrayElementVarHandle(MemoryLayout.PathElement.groupElement("price"));
    static final VarHandle QTY = TRADE.arrayElementVarHandle(MemoryLayout.PathElement.groupElement("qty"));
    static final VarHandle ID = TRADE.arrayElementVarHandle(MemoryLayout.PathElement.groupElement("id"));

    public static void main(String[] args) throws Throwable {
        int n = 1_000_000;

        // --- 1. off-heap array of structs: Go-like []Trade, contiguous, no headers, invisible to GC ---
        try (Arena arena = Arena.ofConfined()) {                 // freed deterministically at the end of the block
            MemorySegment trades = arena.allocate(TRADE, n);
            for (long i = 0; i < n; i++) {
                ID.set(trades, 0L, i, i);
                PRICE.set(trades, 0L, i, 100.0 + (i % 100));
                QTY.set(trades, 0L, i, (int) (1 + i % 10));
            }
            for (int round = 0; round < 3; round++) {
                long a0 = MX.getCurrentThreadAllocatedBytes();
                long t0 = System.nanoTime();
                double notional = 0;
                for (long i = 0; i < n; i++) notional += (double) PRICE.get(trades, 0L, i) * (int) QTY.get(trades, 0L, i);
                System.out.printf("round %d: %,d trades x %d B off-heap, notional=%.0f, %.1f ms, %d B allocated on heap%n",
                        round, n, TRADE.byteSize(), notional, (System.nanoTime() - t0) / 1e6,
                        MX.getCurrentThreadAllocatedBytes() - a0);
            }
        } // memory released here; using `trades` afterwards throws IllegalStateException (no use-after-free)

        // --- 2. calling a C function: size_t strlen(const char*) ----------------------------------
        Linker linker = Linker.nativeLinker();
        SymbolLookup libc = linker.defaultLookup();
        MethodHandle strlen = linker.downcallHandle(
                libc.find("strlen").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment cString = arena.allocateFrom("Hello from Java 25!");
            long len = (long) strlen.invokeExact(cString);
            System.out.println("strlen via FFM = " + len);
        }

        // --- 3. bounds and lifetime safety ---------------------------------------------------------
        MemorySegment escaped;
        try (Arena arena = Arena.ofConfined()) {
            escaped = arena.allocate(16);
            try {
                escaped.get(ValueLayout.JAVA_LONG, 16); // out of bounds
            } catch (IndexOutOfBoundsException e) {
                System.out.println("bounds checked: " + e.getClass().getSimpleName());
            }
        }
        try {
            escaped.get(ValueLayout.JAVA_LONG, 0); // after the arena closed
        } catch (IllegalStateException e) {
            System.out.println("use-after-free prevented: " + e.getMessage());
        }
    }
}
