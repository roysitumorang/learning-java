import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Chapter 7: mutex vs atomic vs LongAdder, volatile flags, false sharing.
 * Run: java examples/ch07/SyncPrimitives.java
 */
public class SyncPrimitives {

    static final int THREADS = Math.max(4, Runtime.getRuntime().availableProcessors());
    static final int OPS_PER_THREAD = 2_000_000;

    static volatile boolean running = true; // visibility across threads, like an atomic.Bool

    public static void main(String[] args) throws Exception {
        System.out.println("threads=" + THREADS + ", ops/thread=" + OPS_PER_THREAD);
        for (int round = 0; round < 2; round++) { // round 0 = warm-up
            System.out.println("--- round " + round);
            ReentrantLock lock = new ReentrantLock();
            long[] guarded = new long[1];
            time("ReentrantLock", () -> {
                lock.lock();
                try { guarded[0]++; } finally { lock.unlock(); }
            });
            AtomicLong atomic = new AtomicLong();
            time("AtomicLong   ", atomic::incrementAndGet);
            LongAdder adder = new LongAdder();
            time("LongAdder    ", adder::increment);
            System.out.println("totals: lock=" + guarded[0] + " atomic=" + atomic.get() + " adder=" + adder.sum());

            falseSharing();
        }

        // --- volatile stop flag ----------------------------------------------------------
        Thread spinner = Thread.ofPlatform().start(() -> {
            long spins = 0;
            while (running) spins++; // without volatile this loop may never exit
            System.out.println("spinner stopped after " + spins + " spins");
        });
        Thread.sleep(50);
        running = false;
        spinner.join();

        // --- ConcurrentHashMap: sync.Map replacement ------------------------------------
        ConcurrentHashMap<String, LongAdder> hits = new ConcurrentHashMap<>();
        try (ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 1_000; i++) {
                String path = (i % 3 == 0) ? "/home" : "/api";
                ex.submit(() -> hits.computeIfAbsent(path, k -> new LongAdder()).increment());
            }
        }
        hits.forEach((k, v) -> System.out.println(k + " -> " + v.sum()));
    }

    static void time(String name, Runnable op) throws InterruptedException {
        CountDownLatch start = new CountDownLatch(1);
        Thread[] ts = new Thread[THREADS];
        for (int t = 0; t < THREADS; t++) {
            ts[t] = Thread.ofPlatform().start(() -> {
                try { start.await(); } catch (InterruptedException e) { return; }
                for (int i = 0; i < OPS_PER_THREAD; i++) op.run();
            });
        }
        long t0 = System.nanoTime();
        start.countDown();
        for (Thread t : ts) t.join();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.printf("%s: %5d ms%n", name, ms);
    }

    /** Each thread increments its own slot. Adjacent slots share a cache line; padded ones don't. */
    static void falseSharing() throws InterruptedException {
        int stride1 = 1;  // 8 bytes apart -> same 64-byte cache line
        int stride8 = 16; // 128 bytes apart -> separate lines (also defeats adjacent-line prefetch)
        for (int stride : new int[] {stride1, stride8}) {
            // AtomicLongArray forces a real memory write (atomic add) every iteration;
            // with a plain long[] the JIT keeps the counter in a register and hides the effect.
            AtomicLongArray slots = new AtomicLongArray(THREADS * stride + 16);
            Thread[] ts = new Thread[THREADS];
            long t0 = System.nanoTime();
            for (int t = 0; t < THREADS; t++) {
                int idx = 8 + t * stride;
                ts[t] = Thread.ofPlatform().start(() -> {
                    for (int i = 0; i < 20_000_000; i++) slots.getAndIncrement(idx);
                });
            }
            for (Thread t : ts) t.join();
            System.out.printf("per-thread slots %3d bytes apart: %5d ms%n",
                    stride * 8, (System.nanoTime() - t0) / 1_000_000);
        }
    }
}
