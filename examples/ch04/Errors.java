import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Chapter 4: exceptions, try-with-resources, and the cost of stack traces.
 * Run: java examples/ch04/Errors.java
 */
public class Errors {

    // --- custom unchecked exception with data ----------------------------------
    static final class InsufficientFundsException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final long shortBy;
        InsufficientFundsException(long shortBy) {
            super("insufficient funds, short by " + shortBy);
            this.shortBy = shortBy;
        }
        long shortBy() { return shortBy; }
    }

    // --- stackless exception for hot paths ---------------------------------------
    static final class FastFail extends RuntimeException {
        private static final long serialVersionUID = 1L;
        static final FastFail INSTANCE = new FastFail("fast fail");
        FastFail(String msg) { super(msg, null, false, false); }
    }

    // --- AutoCloseable: the "defer" replacement ----------------------------------
    static final class Resource implements AutoCloseable {
        private final String name;
        Resource(String name) { this.name = name; System.out.println("open  " + name); }
        @Override public void close() { System.out.println("close " + name); }
    }

    // --- value-based result instead of exceptions --------------------------------
    sealed interface ParseResult permits Parsed, Invalid {}
    record Parsed(int value) implements ParseResult {}
    record Invalid(int position, char found) implements ParseResult {}

    static ParseResult parseDigits(String s) {
        int v = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch < '0' || ch > '9') return new Invalid(i, ch);
            v = v * 10 + (ch - '0');
        }
        return new Parsed(v);
    }

    static Optional<String> findUser(long id) {
        return id == 1 ? Optional.of("gopher") : Optional.empty();
    }

    static String readConfig(Path p) {
        try {
            return Files.readString(p);
        } catch (NoSuchFileException e) {
            return "defaults";
        } catch (IOException e) {
            throw new UncheckedIOException("reading " + p, e); // keep the cause!
        }
    }

    public static void main(String[] args) {
        // try-with-resources closes in reverse order, like stacked defers
        try (var a = new Resource("a"); var b = new Resource("b")) {
            System.out.println("using " + a.name + " and " + b.name);
        }

        try {
            withdraw(100, 250);
        } catch (InsufficientFundsException e) {
            System.out.println(e.getMessage() + " (shortBy=" + e.shortBy() + ")");
        }

        System.out.println("config: " + readConfig(Path.of("/definitely/missing.conf")));

        for (String in : new String[] {"1234", "12x4"}) {
            String out = switch (parseDigits(in)) {
                case Parsed(int v) -> "parsed " + v;
                case Invalid(int pos, char c) -> "invalid '" + c + "' at " + pos;
            };
            System.out.println(in + " -> " + out);
        }

        System.out.println("user 1: " + findUser(1).orElse("<none>"));
        System.out.println("user 2: " + findUser(2).orElse("<none>"));

        // --- cost of exceptions (rough; use JMH for real numbers, see chapter 10)
        int n = 200_000;
        for (int round = 0; round < 3; round++) { // repeat so the JIT warms up
            long t0 = System.nanoTime();
            int caught = 0;
            for (int i = 0; i < n; i++) {
                try { throw new RuntimeException("x"); } catch (RuntimeException e) { caught++; }
            }
            long t1 = System.nanoTime();
            for (int i = 0; i < n; i++) {
                try { throw FastFail.INSTANCE; } catch (FastFail e) { caught++; }
            }
            long t2 = System.nanoTime();
            System.out.printf("round %d: with stack trace %6.1f ns/op, preallocated stackless %6.1f ns/op (%d)%n",
                    round, (t1 - t0) / (double) n, (t2 - t1) / (double) n, caught);
        }
    }

    static void withdraw(long balance, long amount) {
        if (amount > balance) throw new InsufficientFundsException(amount - balance);
    }
}
