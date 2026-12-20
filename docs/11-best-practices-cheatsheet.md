# 11. Best Practices Cheat Sheet

> A one-page summary to keep open while you write Java with a Go background.

## 11.1 Go idiom → Java idiom

| Go | Java |
|----|------|
| `x := 5` | `var x = 5;` |
| `type T struct{...}` (data) | `record T(...) {}` |
| `type T struct{...}` (stateful) | `final class T { private ... }` |
| `func NewT() *T` | constructor or `static T create()` |
| `func (t *T) M()` | instance method |
| implicit interface | `implements` |
| embedding | composition + forwarding |
| `interface{}` / `any` | `Object` (avoid; use generics or sealed types) |
| type switch | `switch` with patterns |
| `iota` enum | `enum` |
| `(T, error)` | return `T`, throw on failure; or sealed result type |
| `defer x.Close()` | try-with-resources |
| `panic`/`recover` | unchecked exception / catch at top level |
| `[]T` | `ArrayList<T>` or `T[]` / primitive arrays |
| `map[K]V` | `HashMap<K, V>` |
| `make([]T, 0, n)` | `new ArrayList<>(n)` |
| `s = s[:0]` | `list.clear()` |
| `strings.Builder` | `StringBuilder` (reuse with `setLength(0)`) |
| `bytes.Buffer` | `ByteArrayOutputStream`, `ByteBuffer` |
| `go f()` | virtual thread |
| `sync.WaitGroup` | try-with-resources executor, `CountDownLatch` |
| `chan T` | `ArrayBlockingQueue<T>` |
| `context.Context` | interruption, timeouts on `Future.get`/`poll`; `ScopedValue` for values |
| `errgroup.WithContext` | `StructuredTaskScope` (preview in 25), or futures |
| `_` blank identifier | `_` (unnamed variables, Java 22+) |
| `sync.OnceValue` | `StableValue.supplier(...)` (preview in 25) or holder idiom |
| `cgo` / `unsafe` memory | Foreign Function & Memory API (`Arena`, `MemorySegment`, `Linker`) |
| `go run .` | `java Main.java` (multi-file since Java 22) |
| `package main` script | compact source file: `void main() { IO.println(...); }` (Java 25) |
| `sync.Mutex` | `ReentrantLock` |
| `atomic.Int64` | `AtomicLong` / `LongAdder` |
| `sync.Pool` | explicit pool for large buffers only |
| `go test -bench -benchmem` | JMH with `-prof gc` |
| `pprof` | JFR + JMC, async-profiler |
| `gofmt` | google-java-format / Spotless |
| `go vet` | Error Prone, SpotBugs |

## 11.2 Code style and design

1. Immutable by default: `final` fields, records, `List.copyOf`.
2. Small interfaces, composition over inheritance, `final` classes.
3. Keep methods short; name things fully (Java style prefers `customerRepository` over `cr`).
4. Validate arguments at public boundaries (`Objects.requireNonNull`, compact constructors).
5. Never return `null` collections; use `Optional` only as a return type.
6. Don't overuse frameworks or annotations for simple code; plain Java is fine.
7. Use `java.time` (`Instant`, `Duration`, `LocalDate`), never `Date`/`Calendar`.
8. Specify charsets explicitly (`StandardCharsets.UTF_8`).
9. Close every resource with try-with-resources.
10. Write table-driven tests with JUnit 5 `@ParameterizedTest`.

## 11.3 Performance and allocation rules

1. **Measure first**, with JFR/async-profiler and JMH (`-prof gc`). Optimize only hot paths.
2. Primitives over wrappers; primitive arrays/collections over `List<Integer>`.
3. Struct-of-arrays for large datasets; flyweight cursors for OO access.
4. Presize collections; reuse them with `clear()`.
5. Parse and format bytes in place; avoid `split`, `String.format`, and `+` in loops.
6. Cache `Enum.values()`; avoid varargs and capturing lambdas in hot loops.
7. Guard debug logging.
8. No exceptions for normal control flow.
9. Streams for business logic; loops for hot inner loops.
10. Pool only large/expensive objects; let the young GC handle small short-lived ones.
11. Off-heap (`allocateDirect`, `MemorySegment`) for big long-lived buffers and I/O.
12. Keep hot methods small and call sites monomorphic so the JIT can inline.
13. Single-writer state + preallocated ring buffers for inter-thread messaging.
14. Avoid false sharing; use `LongAdder` for hot counters.
15. Right-size the heap, choose the GC deliberately (G1 default, ZGC for latency, Parallel for throughput).
16. Warm up before measuring or serving latency-sensitive traffic.

## 11.4 Concurrency rules

1. Virtual threads for I/O-bound work; fixed platform pool (≈ cores) for CPU-bound work.
2. Don't pool virtual threads; don't use `ThreadLocal` caches with them.
3. Share immutable data; communicate with queues.
4. Always shut down executors (try-with-resources).
5. Propagate or restore `InterruptedException`.
6. On Java 25 `synchronized` is fine with virtual threads; on Java 21 prefer `ReentrantLock` around blocking calls.
7. `volatile` for flags, atomics for counters, locks for compound invariants.
8. Use `ScopedValue`, not `ThreadLocal`, for request context.

## 11.5 Common traps for Go developers

| Trap | Why |
|------|-----|
| `str1 == str2` | Compares references; use `equals` |
| `Integer a = 1000, b = 1000; a == b` | `false`: two boxed objects |
| `int` overflow at ~2.1 billion | Java `int` is always 32-bit |
| Signed `byte` | `(byte) 200 == -56`; use `b & 0xFF` |
| `Arrays.copyOfRange` thought to share memory | It copies; Go slices share |
| `list.remove(1)` on `List<Integer>` | Removes the element **at index 1**, not the value 1 (`remove(Integer.valueOf(1))`) |
| Modifying a list during for-each | `ConcurrentModificationException` |
| Missing `hashCode` when overriding `equals` | Broken `HashMap` behavior |
| Swallowing `InterruptedException` | Breaks cancellation |
| Benchmarking with `nanoTime` in `main` | JIT warm-up and dead-code elimination; use JMH |
| `HashMap` from multiple threads | Not thread-safe; use `ConcurrentHashMap` |
| Expecting `defer`-like order with `finally` blocks you forgot | Use try-with-resources for every resource |
| `sun.misc.Unsafe` tricks from old blog posts | Deprecated and warns on Java 24+; use FFM or `VarHandle` |

## 11.6 What to learn next

- **Build tools:** Maven or Gradle in depth, multi-module projects.
- **Frameworks:** Spring Boot (most common), Quarkus or Micronaut (fast start-up, GraalVM native), Helidon Níma (virtual-thread-native).
- **Networking:** Netty for high-performance servers (`ByteBuf` pooling, event loops).
- **Low-latency libraries:** Agrona, JCTools, LMAX Disruptor, Chronicle, fastutil.
- **Native images:** GraalVM Native Image for Go-like binaries.
- **Java 22–25 features:** see [Chapter 12](12-whats-new-java-22-to-25.md).
- **Upcoming:** Project Valhalla (value classes: Go-like structs held by value), more Leyden start-up improvements.

---

Prev: [10. Benchmarking and Profiling](10-benchmarking-and-profiling.md) · Next: [12. What's New in Java 22–25](12-whats-new-java-22-to-25.md)
