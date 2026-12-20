// javac-flags: --enable-preview --release 25
import java.time.Duration;
import java.util.List;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;

/**
 * JEP 505 (Java 25, fifth PREVIEW): structured concurrency — errgroup.WithContext done right.
 * Subtasks can't outlive the scope; the first failure cancels the siblings; timeouts are built in.
 * The API changed between previews; this is the Java 25 version.
 *
 * Run: java --enable-preview examples/ch12/preview/StructuredConcurrency.java
 */
public class StructuredConcurrency {

    record User(long id, String name) {}
    record Order(long id, long cents) {}
    record Page(User user, List<Order> orders) {}

    public static void main(String[] args) throws Exception {
        System.out.println(loadPage(42));

        // First failure cancels the rest (default joiner = "all succeed or throw").
        try {
            failFast();
        } catch (StructuredTaskScope.FailedException e) {
            System.out.println("failed fast: " + e.getCause().getMessage());
        }

        // Race: first successful result wins, others are cancelled (like hedged requests).
        System.out.println("fastest replica: " + race());

        // Timeout for the whole scope (context.WithTimeout).
        try {
            withTimeout();
        } catch (StructuredTaskScope.TimeoutException e) {
            System.out.println("scope timed out, all subtasks cancelled");
        }
    }

    static Page loadPage(long id) throws InterruptedException {
        try (var scope = StructuredTaskScope.open()) {          // each fork runs in a new virtual thread
            Subtask<User> user = scope.fork(() -> fetchUser(id));
            Subtask<List<Order>> orders = scope.fork(() -> fetchOrders(id));
            scope.join();                                       // wait for both, or throw on first failure
            return new Page(user.get(), orders.get());
        }
    }

    static void failFast() throws InterruptedException {
        try (var scope = StructuredTaskScope.open()) {
            scope.fork(() -> { Thread.sleep(5_000); return "slow"; });     // gets cancelled
            scope.fork(() -> { throw new IllegalStateException("inventory service down"); });
            scope.join();
        }
    }

    static String race() throws InterruptedException {
        try (var scope = StructuredTaskScope.open(Joiner.<String>anySuccessfulResultOrThrow())) {
            scope.fork(() -> query("replica-a", 300));
            scope.fork(() -> query("replica-b", 50));
            scope.fork(() -> query("replica-c", 200));
            return scope.join();
        }
    }

    static void withTimeout() throws InterruptedException {
        try (var scope = StructuredTaskScope.open(Joiner.awaitAllSuccessfulOrThrow(),
                cf -> cf.withTimeout(Duration.ofMillis(100)))) {
            scope.fork(() -> query("slow", 2_000));
            scope.join();
        }
    }

    static String query(String name, long ms) throws InterruptedException {
        Thread.sleep(ms);
        return name;
    }

    static User fetchUser(long id) throws InterruptedException { Thread.sleep(50); return new User(id, "gopher"); }

    static List<Order> fetchOrders(long id) throws InterruptedException {
        Thread.sleep(80);
        return List.of(new Order(1, 1999));
    }
}
