// javac-flags: --enable-preview --release 25
import java.util.List;
import java.util.function.Supplier;

/**
 * JEP 502 (Java 25, PREVIEW): stable values — lazy, thread-safe, set-once values that the JIT
 * treats as constants (like `static final`), but initialized on first use. Java's sync.Once / sync.OnceValue.
 *
 * Run: java --enable-preview examples/ch12/preview/StableValues.java
 */
public class StableValues {

    static final class ExpensiveClient {
        ExpensiveClient() { System.out.println("  (connecting ExpensiveClient...)"); }
        String call() { return "pong"; }
    }

    // sync.OnceValue(func() *Client { ... })
    static final Supplier<ExpensiveClient> CLIENT = StableValue.supplier(ExpensiveClient::new);

    // A lazily computed table: each element is computed once on first access
    static final List<Long> FACTORIALS = StableValue.list(21, StableValues::factorial);

    public static void main(String[] args) {
        System.out.println("startup done, client not created yet");
        System.out.println("call 1: " + CLIENT.get().call());
        System.out.println("call 2: " + CLIENT.get().call()); // no second "connecting"
        System.out.println("20! = " + FACTORIALS.get(20));

        StableValue<String> config = StableValue.of();     // set at most once
        System.out.println("trySet first : " + config.trySet("prod"));
        System.out.println("trySet second: " + config.trySet("dev") + ", value=" + config.orElseThrow());
    }

    static long factorial(int n) {
        long f = 1;
        for (int i = 2; i <= n; i++) f *= i;
        return f;
    }
}
