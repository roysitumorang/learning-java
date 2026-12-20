import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Chapter 7: channels with BlockingQueue, a pipeline, a worker pool, and poison pills.
 * Run: java examples/ch07/Channels.java
 */
public class Channels {

    /** A closed message type: data or "channel closed". */
    sealed interface Msg permits Data, Done {}
    record Data(int value) implements Msg {}
    enum Done implements Msg { INSTANCE }

    public static void main(String[] args) throws Exception {
        // --- pipeline: generator -> square -> sink ------------------------------
        BlockingQueue<Msg> numbers = new ArrayBlockingQueue<>(16); // make(chan Msg, 16)
        BlockingQueue<Msg> squares = new ArrayBlockingQueue<>(16);

        try (ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor()) {
            ex.submit(() -> { // generator
                for (int i = 1; i <= 10; i++) numbers.put(new Data(i));
                numbers.put(Done.INSTANCE); // close(numbers)
                return null;
            });
            ex.submit(() -> { // stage
                while (true) {
                    switch (numbers.take()) {
                        case Data(int v) -> squares.put(new Data(v * v));
                        case Done d -> { squares.put(d); return null; }
                    }
                }
            });
            long sum = 0;
            loop:
            while (true) { // sink: for v := range squares
                switch (squares.take()) {
                    case Data(int v) -> sum += v;
                    case Done d -> { break loop; }
                }
            }
            System.out.println("pipeline sum of squares 1..10 = " + sum);
        }

        // --- worker pool: N workers draining one job queue ------------------------
        int workers = Runtime.getRuntime().availableProcessors();
        BlockingQueue<Long> jobs = new ArrayBlockingQueue<>(1024);
        final long poison = -1L; // one sentinel per worker
        AtomicLong total = new AtomicLong();
        try (ExecutorService pool = Executors.newFixedThreadPool(workers)) { // CPU-bound: platform threads
            for (int w = 0; w < workers; w++) {
                pool.submit(() -> {
                    long local = 0; // accumulate locally, publish once: no contention
                    while (true) {
                        long job = jobs.take();
                        if (job == poison) break;
                        local += cpuWork(job);
                    }
                    total.addAndGet(local);
                    return null;
                });
            }
            for (long j = 0; j < 10_000; j++) jobs.put(j);
            for (int w = 0; w < workers; w++) jobs.put(poison);
        }
        System.out.println(workers + " workers processed 10,000 jobs, checksum=" + total.get());

        // --- receive with timeout: select { case v := <-ch: ... case <-time.After(...) } --
        BlockingQueue<String> replies = new ArrayBlockingQueue<>(1);
        Thread.startVirtualThread(() -> {
            try {
                Thread.sleep(300);
                replies.put("late reply");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        String r = replies.poll(100, TimeUnit.MILLISECONDS);
        System.out.println("poll with 100 ms timeout -> " + (r == null ? "timeout" : r));
        System.out.println("poll with 1 s timeout    -> " + replies.poll(1, TimeUnit.SECONDS));
    }

    static long cpuWork(long x) {
        long h = x;
        for (int i = 0; i < 100; i++) h = h * 6364136223846793005L + 1442695040888963407L;
        return h & 0xFFFF;
    }
}
