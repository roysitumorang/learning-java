import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Chapter 7: virtual threads as goroutines, WaitGroup, errgroup, timeouts.
 * Run: java examples/ch07/VirtualThreads.java
 */
public class VirtualThreads {

    record User(long id, String name) {}
    record Order(long id, long amountCents) {}
    record Page(User user, List<Order> orders) {}

    public static void main(String[] args) throws Exception {
        // --- 1. 10,000 "goroutines" that each sleep 100 ms ------------------------
        long t0 = System.nanoTime();
        AtomicInteger done = new AtomicInteger();
        try (ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 10_000; i++) {
                ex.submit(() -> {
                    Thread.sleep(Duration.ofMillis(100));
                    done.incrementAndGet();
                    return null;
                });
            }
        } // close() == wg.Wait()
        System.out.printf("10,000 virtual threads, 100 ms sleep each: %d done in %d ms%n",
                done.get(), (System.nanoTime() - t0) / 1_000_000);

        // --- 2. raw "go f()" + WaitGroup via CountDownLatch ----------------------
        CountDownLatch wg = new CountDownLatch(3);
        for (int i = 0; i < 3; i++) {
            int id = i;
            Thread.startVirtualThread(() -> {
                System.out.println("worker " + id + " on " + Thread.currentThread());
                wg.countDown();
            });
        }
        wg.await();

        // --- 3. fan-out / fan-in with a timeout (errgroup-like) --------------------
        System.out.println(loadPage(42));

        // --- 4. a slow call cancelled by timeout (context.WithTimeout) -------------
        try (ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<String> slow = ex.submit(() -> {
                try {
                    Thread.sleep(Duration.ofSeconds(5));
                    return "finished";
                } catch (InterruptedException e) {
                    System.out.println("slow task: interrupted, cleaning up");
                    Thread.currentThread().interrupt(); // restore the flag
                    throw e;
                }
            });
            try {
                slow.get(200, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                System.out.println("timed out after 200 ms, cancelling");
                slow.cancel(true); // interrupt == ctx cancel
            }
        }

        // --- 5. first error cancels the rest ---------------------------------------
        try {
            firstErrorWins();
        } catch (ExecutionException e) {
            System.out.println("group failed: " + e.getCause().getMessage());
        }

        // --- 6. ReentrantLock instead of synchronized around blocking calls -------
        ReentrantLock lock = new ReentrantLock();
        List<Integer> shared = new ArrayList<>();
        try (ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 100; i++) {
                int v = i;
                ex.submit(() -> {
                    lock.lock();
                    try {
                        shared.add(v);
                    } finally {
                        lock.unlock();
                    }
                });
            }
        }
        System.out.println("shared list size under lock: " + shared.size());
    }

    static Page loadPage(long id) throws Exception {
        try (ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<User> user = ex.submit(() -> fetchUser(id));
            Future<List<Order>> orders = ex.submit(() -> fetchOrders(id));
            return new Page(user.get(1, TimeUnit.SECONDS), orders.get(1, TimeUnit.SECONDS));
        }
    }

    static User fetchUser(long id) throws InterruptedException {
        Thread.sleep(50); // pretend I/O
        return new User(id, "gopher");
    }

    static List<Order> fetchOrders(long id) throws InterruptedException {
        Thread.sleep(80);
        return List.of(new Order(1, 1999), new Order(2, 4999));
    }

    /** errgroup semantics: wait for all, but stop early and cancel siblings on first failure. */
    static void firstErrorWins() throws InterruptedException, ExecutionException {
        List<Callable<String>> tasks = List.of(
                () -> { Thread.sleep(50); return "a"; },
                () -> { Thread.sleep(10); throw new IllegalStateException("task b failed"); },
                () -> { Thread.sleep(2_000); return "c"; });
        try (ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<String>> futures = new ArrayList<>();
            for (Callable<String> t : tasks) futures.add(ex.submit(t));
            try {
                // invokeAny/invokeAll exist too; this loop shows the mechanics.
                for (Future<String> f : futures) f.get();
            } finally {
                for (Future<String> f : futures) f.cancel(true);
            }
        }
    }
}
