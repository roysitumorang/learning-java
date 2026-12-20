import java.time.Duration;
import java.util.concurrent.Executors;

/**
 * JEP 491 (Java 24): virtual threads no longer pin their carrier inside `synchronized`.
 * On Java 21 this program takes ~N_TASKS/cores x 100 ms because each blocked virtual thread
 * holds a carrier thread; on Java 24+ it finishes in ~100 ms like goroutines.
 *
 * Run: java examples/ch12/NoPinning.java
 */
public class NoPinning {
    static final int N_TASKS = 200;

    public static void main(String[] args) {
        Object[] locks = new Object[N_TASKS];
        for (int i = 0; i < N_TASKS; i++) locks[i] = new Object();
        long t0 = System.nanoTime();
        try (var ex = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < N_TASKS; i++) {
                Object lock = locks[i];
                ex.submit(() -> {
                    synchronized (lock) {                 // pinned on Java 21, fine on Java 24+
                        try {
                            Thread.sleep(Duration.ofMillis(100));
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                });
            }
        }
        System.out.printf("Java %s: %d virtual threads sleeping 100 ms inside synchronized took %d ms%n",
                Runtime.version().feature(), N_TASKS, (System.nanoTime() - t0) / 1_000_000);
    }
}
