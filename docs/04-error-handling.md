# 4. Error Handling: from `if err != nil` to Exceptions

> **Goal:** use exceptions correctly, replace `defer` with try-with-resources, and keep error paths cheap.

Example: [`examples/ch04/Errors.java`](../examples/ch04/Errors.java)

## 4.1 The model

| Go | Java |
|----|------|
| `return nil, err` | `throw new SomeException(...)` |
| `if err != nil { return err }` | Do nothing: exceptions propagate automatically |
| `fmt.Errorf("ctx: %w", err)` | `throw new MyException("ctx", cause)` |
| `errors.Is` / `errors.As` | `catch (SpecificException e)` / `e.getCause()` |
| `panic` | Unchecked exception (`RuntimeException`) or `Error` |
| `recover()` | `catch (Throwable t)` (rarely appropriate) |
| `defer f.Close()` | `try (var f = ...) { }` (try-with-resources) |

The hierarchy:

```
Throwable
├── Error                 // JVM trouble: OutOfMemoryError, StackOverflowError. Don't catch.
└── Exception             // CHECKED: compiler forces you to catch or declare (IOException)
    └── RuntimeException  // UNCHECKED: programming errors (NullPointerException, IllegalArgumentException)
```

**Checked exceptions** are the closest Java gets to Go's "the signature tells you it can fail":

```java
String read(Path p) throws IOException { ... }   // callers must handle or re-declare
```

## 4.2 Catching and wrapping

```java
try {
    config = loadConfig(path);
} catch (NoSuchFileException e) {
    config = Config.defaults();                     // handle a specific case
} catch (IOException e) {
    throw new UncheckedIOException("loading " + path, e);   // wrap with context, keep the cause
}
```

- Always pass the **cause** when wrapping, or you lose the original stack trace (like `%v` instead of `%w`).
- Catch the most specific type you can actually handle. Don't `catch (Exception e)` everywhere.
- Never swallow: an empty `catch {}` is worse than `_ = err`.

## 4.3 `defer` → try-with-resources

```java
try (var in = Files.newBufferedReader(path);
     var out = Files.newBufferedWriter(dest)) {
    // use in and out
}   // closed automatically, in reverse order, even if an exception is thrown
```

Any class implementing `AutoCloseable` works. If `close()` also throws, that exception is attached to the primary one as *suppressed* (`e.getSuppressed()`), so nothing is lost.

For non-resource cleanup (`defer mu.Unlock()`), use `try/finally`:

```java
lock.lock();
try {
    // critical section
} finally {
    lock.unlock();
}
```

## 4.4 Custom exceptions

```java
public class InsufficientFundsException extends RuntimeException {
    private final long shortBy;
    public InsufficientFundsException(long shortBy) {
        super("insufficient funds, short by " + shortBy);
        this.shortBy = shortBy;
    }
    public long shortBy() { return shortBy; }
}
```

Checked vs unchecked? Modern practice (and most frameworks) prefers **unchecked** exceptions for most application errors, with checked exceptions reserved for recoverable I/O-style conditions callers must think about.

## 4.5 Performance: exceptions are *not* free

Creating an exception calls `fillInStackTrace()`, which walks the stack. This is the expensive part, not `throw`.

Rules:

1. **Never use exceptions for normal control flow** (e.g. "not found" in a hot lookup). Return a sentinel, an `Optional`, or a result record instead.
2. For **expected** failures on a hot path (parsers, validators), model the outcome as a value, Go-style:

   ```java
   sealed interface ParseResult permits Parsed, Invalid {}
   record Parsed(int value) implements ParseResult {}
   record Invalid(int position) implements ParseResult {}
   ```

   Or, for zero allocation, return a primitive with a sentinel (`-1`) and document it.
3. If you truly need a high-frequency exception, disable stack-trace capture:

   ```java
   class FastFail extends RuntimeException {
       FastFail(String msg) { super(msg, null, false, false); } // no suppression, no stack trace
   }
   ```

   A preallocated `static final` instance of such an exception costs nothing to throw.

The example measures the difference. A sample run on JDK 21:

```
round 2: with stack trace  609.4 ns/op, preallocated stackless    0.0 ns/op
```

The `0.0` is not a typo: once the throw and catch are compiled together, the JIT turns a preallocated stackless throw into a plain jump. A fresh exception with a stack trace still costs hundreds of nanoseconds, and the cost grows with stack depth.

## 4.6 `null` and `Optional`

`NullPointerException` is Java's nil-pointer panic.

- `Optional<T>` is for **return values** that may be absent: `Optional<User> findById(long id)`.
- Don't use `Optional` for fields, parameters, or collections — and not in hot paths, since it is an allocation (unless the JIT eliminates it).
- `Objects.requireNonNull(arg, "arg")` at API boundaries fails fast with a clear message.
- Return empty collections (`List.of()`), never `null`.

## 4.7 Best practices summary

1. Let exceptions propagate; catch only where you can handle or add context.
2. Always chain the cause when wrapping.
3. Use try-with-resources for every `AutoCloseable` (files, sockets, locks wrappers, JDBC).
4. Don't use exceptions for expected, high-frequency outcomes. Use result values.
5. Prefer unchecked custom exceptions with useful fields.
6. Don't catch `Throwable`/`Error` except at the very top of a thread to log and exit.

---

Prev: [3. Classes, Records, Interfaces](03-classes-records-interfaces.md) · Next: [5. Generics and Collections](05-generics-and-collections.md)
