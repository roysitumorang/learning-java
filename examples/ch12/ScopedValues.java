import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * JEP 506 (Java 25): ScopedValue — immutable, inheritable per-call context.
 * The closest Java analogue to passing values through context.Context, without adding a parameter
 * to every method, and much cheaper than ThreadLocal with millions of virtual threads.
 * Run: java examples/ch12/ScopedValues.java
 */
public class ScopedValues {

    record RequestContext(String requestId, String user) {}

    static final ScopedValue<RequestContext> CTX = ScopedValue.newInstance();

    public static void main(String[] args) throws Exception {
        try (ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 1; i <= 3; i++) {
                var ctx = new RequestContext("req-" + i, "user" + i);
                ex.submit(() -> ScopedValue.where(CTX, ctx).run(ScopedValues::handle)); // ctx = context.WithValue(...)
            }
        }
        System.out.println("outside any scope, bound=" + CTX.isBound());

        // Rebinding for a nested call (like deriving a child context)
        ScopedValue.where(CTX, new RequestContext("outer", "alice")).run(() -> {
            log("before nested");
            ScopedValue.where(CTX, new RequestContext("outer/sub", "alice")).run(() -> log("nested"));
            log("after nested"); // the old value is restored automatically
        });

        // Returning a value from a scope
        String user = ScopedValue.where(CTX, new RequestContext("r", "bob")).call(() -> CTX.get().user());
        System.out.println("call() returned " + user);
    }

    static void handle() {
        log("handling");
        repository();
    }

    static void repository() { // deep in the call stack, no ctx parameter needed
        log("querying database");
    }

    static void log(String msg) {
        RequestContext c = CTX.isBound() ? CTX.get() : null;
        System.out.println("[" + (c == null ? "-" : c.requestId()) + "] " + msg);
    }
}
