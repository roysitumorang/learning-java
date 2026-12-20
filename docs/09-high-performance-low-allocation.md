# 9. High Performance and Minimum Allocation

> **Goal:** write Java hot paths that allocate nothing per operation and run at Go-or-better speed — using the same instincts you use with `sync.Pool`, `strconv.AppendInt`, `bytes.Buffer.Reset()` and `s = s[:0]`.

Examples:
- [`examples/ch09/LowAllocation.java`](../examples/ch09/LowAllocation.java) — parsing, formatting, collections, hidden allocations (each measured)
- [`examples/ch09/DataLayout.java`](../examples/ch09/DataLayout.java) — struct-of-arrays, flyweight cursors, pooling
- [`benchmarks/`](../benchmarks) — JMH benchmarks with the allocation profiler (Chapter 10)

## 9.1 Why allocation matters on the JVM

Allocation on the JVM is cheap (a pointer bump in the thread's TLAB). Garbage is not:

- A high **allocation rate** triggers frequent young-generation collections. Each one has a pause (G1) or consumes CPU (ZGC).
- Objects that survive a few collections are **copied** and promoted, which costs more.
- Allocating touches fresh memory, which evicts useful data from CPU caches.

The goal is not "zero allocations everywhere". It is **zero allocations per operation in the hot path** (per message, per request byte, per element), with allocations confined to start-up, configuration, and rare events.

## 9.2 The process

1. **Measure first.** Find the hot path with a profiler (JFR or async-profiler, Chapter 10).
2. **Count bytes allocated per operation.** Use JMH with `-prof gc`, or `ThreadMXBean.getCurrentThreadAllocatedBytes()` as in the examples.
3. **Remove allocations** with the techniques below, one at a time, measuring each.
4. **Lock it in** with a benchmark or a test that runs under Epsilon GC.

## 9.3 Results from the examples

`LowAllocation.java`, after JIT warm-up (JDK 25, 4 vCPUs):

```
parse records          naive:   3,208,304 B    870 us | optimized: 0 B   73 us
format output          naive:   7,116,632 B  1,678 us | optimized: 0 B  187 us
filter collection      naive:     779,736 B    218 us | optimized: 0 B   20 us
hidden allocations     naive:     240,000 B     45 us | optimized: 0 B   16 us
```

Every optimized path allocates **0 bytes** and runs **3–12× faster**. The proof under Epsilon GC (which never frees memory) completes 20,000 iterations inside a 64 MB heap:

```bash
java -XX:+UnlockExperimentalVMOptions -XX:+UseEpsilonGC -Xmx64m examples/ch09/LowAllocation.java zero
```

## 9.4 Technique catalogue

### 1. Use primitives, not wrappers

| Instead of | Use |
|------------|-----|
| `List<Integer>`, `Map<Long, Double>` | `int[]`, `long[]`, or fastutil / Eclipse Collections / Agrona primitive collections |
| `Function<Integer, Integer>` | `IntUnaryOperator` |
| `Stream<Integer>` | `IntStream` |
| `Optional<Integer>` | `OptionalInt`, or a sentinel value |
| `Comparator.comparing(X::age)` | `Comparator.comparingInt(X::age)` |

Watch for **autoboxing** in generic code, varargs (`Object...`), `String.format`, logging calls, and `Map.get(intKey)`.

### 2. Parse bytes in place (no `String`, no `split`)

Go developers parse `[]byte` with `bytes.IndexByte` and manual `atoi`. Do the same in Java: keep data as `byte[]` (or `ByteBuffer`) and walk it with an index.

```java
long price = 0;
byte b;
while ((b = input[i++]) != ',') price = price * 10 + (b - '0');
```

`String.split` compiles a regex (for multi-char patterns), creates an array and a `String` per field. `new String(bytes)` copies and decodes. Avoid both in hot paths.

### 3. Format into reused buffers

`String.format`, `+` concatenation, and `Integer.toString` all allocate. For output in a hot loop, write digits directly into a reused `byte[]` (the example's `ByteSink` is ~30 lines — the Java version of `strconv.AppendInt`). For text you build repeatedly, keep one `StringBuilder` and call `setLength(0)` instead of creating a new one.

### 4. Reuse collections and scratch arrays

```java
private final ArrayList<Order> batch = new ArrayList<>(1024);
void onTick() {
    batch.clear();            // s = s[:0]: keeps capacity
    ...
}
```

Preallocate scratch arrays as fields sized for the maximum, or grow them rarely (×2) and keep them.

### 5. Avoid hidden allocations

| Hidden allocation | Fix |
|-------------------|-----|
| `Enum.values()` clones an array every call | Cache in a `static final` array |
| Varargs `f(a, b, c)` creates an array | Add fixed-arity overloads (`f(a)`, `f(a, b)`) |
| `log.debug("x={}", x)` boxes `x` and creates a varargs array even when disabled | Guard with `if (log.isDebugEnabled())`, or use fixed-arity logger methods |
| For-each over a `List` allocates an `Iterator` (often eliminated, not always) | Index loop over `ArrayList` / arrays |
| Capturing lambdas (`x -> x > limit`) | Hoist out of the loop, or store in a field |
| `map.entrySet()` iteration on `TreeMap` | `forEach((k, v) -> ...)` |
| `string.getBytes(UTF_8)` / `new String(bytes)` | Keep data as bytes end-to-end |
| `Integer.valueOf` outside -128..127 | Primitives |
| `toString()` called for logging/metrics keys | Precompute or use an enum/int id |
| Exceptions for control flow | Result values; stackless preallocated exceptions (Chapter 4) |

### 6. Lay data out like Go: struct of arrays

A `Trade[]` is an array of pointers to objects with headers. Parallel primitive arrays are contiguous and header-free. From `DataLayout.java` (2,000,000 trades):

```
Trade[] (objects): 72,749,024 bytes (~36 B/trade)
Trades (columns) : 41,943,248 bytes (~20 B/trade)
round 4: objects 6.5 ms | columns 2.1 ms | flyweight cursor 2.1 ms
```

Columns use ~45% less memory and scan ~3× faster — and that's the *best case* for objects, because they were allocated in order and sit next to each other in memory. In a long-running service they get scattered by GC and the gap grows.

The **flyweight cursor** gives you an object-oriented API (`c.at(i).price()`) over the columns, with one cursor object reused for every element. After JIT inlining it costs nothing.

### 7. Pool only what is actually expensive

Unlike Go, the JVM's young-generation GC makes short-lived small objects cheap, and pooling them can make things *worse* (pooled objects become old-generation objects, and pools add synchronization and bugs like use-after-release).

Pool:

- Large buffers (≥ tens of KB), especially **direct `ByteBuffer`s**, which are expensive to allocate and free.
- Objects with expensive construction (crypto contexts, compiled regex `Pattern`s, `MessageDigest` per thread).
- Message objects in ultra-low-latency systems (trading, games), where the goal is *no GC at all* during the session.

Don't pool small value-like objects; let escape analysis or the young GC handle them. If you pool, keep the pool per-thread or lock-free (Agrona, JCTools), and never use a pooled object after releasing it.

### 8. Off-heap and zero-copy I/O

- `ByteBuffer.allocateDirect(n)` lives outside the heap: no GC copying, and the OS can read/write it without an extra copy. Allocate once, reuse forever.
- `FileChannel.map(...)` memory-maps a file (`mmap`).
- `FileChannel.transferTo` uses `sendfile` for file → socket copies.
- The **Foreign Function & Memory API** (`java.lang.foreign`, final since Java 22) gives you `MemorySegment`, `Arena` and `MemoryLayout` — safe, deterministic off-heap memory with explicit lifetimes, similar to manual memory in Go with `unsafe` but bounds-checked. You can lay out a real array of C-like structs: 1M 24-byte trades, contiguous, invisible to the GC, scanned with 0 heap allocation ([`ForeignMemory.java`](../examples/ch12/ForeignMemory.java)). It replaces `sun.misc.Unsafe`, whose memory methods now print deprecation warnings.

### 9. Strings and text

- Keep identifiers as `int`/`long` or enums internally; convert to `String` only at the edges.
- `String.intern()` is rarely worth it; use your own canonicalizing map if you need deduplication, or `-XX:+UseStringDeduplication` (G1) for long-lived duplicates.
- Java stores Latin-1 strings with 1 byte/char ("compact strings", on by default), so ASCII-heavy text is already compact.

### 10. Use SIMD where it pays off

For numeric kernels (dot products, distance functions, checksums), the incubating **Vector API** in Java 25 gives explicit SIMD. In [`VectorApi.java`](../examples/ch12/preview/VectorApi.java) a float dot product runs 3.3× faster than the scalar loop on AVX-512. It requires `--add-modules jdk.incubator.vector`, and its API may still change.

### 11. Help the JIT

- Keep hot methods **small** so they inline (default limits: ~35 bytes of bytecode for non-hot methods, ~325 for hot ones).
- Keep hot call sites **monomorphic** (one implementation type).
- Make classes and fields `final`; prefer `static final` constants (they're constant-folded).
- Use simple counted `for` loops over arrays; the JIT removes bounds checks and can vectorize them.
- Avoid `synchronized`/locks in hot paths; use single-writer designs.

## 9.5 Concurrency + low allocation

- **Single-writer principle:** give each piece of mutable state one owning thread. Communicate with preallocated ring buffers (LMAX Disruptor, JCTools `SpscArrayQueue`/`MpscArrayQueue`). This avoids locks *and* garbage.
- `ArrayBlockingQueue` allocates no node per element; `LinkedBlockingQueue` does.
- Use `LongAdder` for hot counters, and per-thread accumulators combined at the end.
- Pad or separate data written by different threads (false sharing, Chapter 7).

## 9.6 JVM flags for performance work

```bash
-Xms8g -Xmx8g -XX:+AlwaysPreTouch       # fixed, pre-faulted heap
-XX:+UseZGC                             # low latency (generational; on Java 21 add -XX:+ZGenerational)
-XX:+UseParallelGC                      # max throughput batch jobs
-XX:+UseLargePages                      # with OS huge pages configured
-XX:+UseCompactObjectHeaders            # Java 25: 8-byte headers, less memory for small objects
-XX:AOTCache=app.aot                    # Java 25: faster start-up and warm-up (Chapter 12)
-Xlog:gc*:file=gc.log:time,uptime       # GC log
-XX:StartFlightRecording=duration=60s,filename=rec.jfr   # profile
```

Don't copy flag lists from the internet. Each flag should be justified by a measurement.

## 9.7 Checklist for a hot path

- [ ] Measured with a profiler; this really is the hot path.
- [ ] Bytes/op measured with JMH `-prof gc` (target: ≈0 B/op).
- [ ] No boxing, no varargs, no streams, no `String.format`, no `split`.
- [ ] Collections and buffers preallocated and reused.
- [ ] Data in primitive arrays / struct-of-arrays where the volume is large.
- [ ] No exceptions for expected outcomes.
- [ ] Logging guarded.
- [ ] Methods small and call sites monomorphic.
- [ ] Shared mutable state minimized; no false sharing.
- [ ] A benchmark or Epsilon-GC test guards against regressions.

---

Prev: [8. JVM Memory and GC](08-jvm-memory-and-gc.md) · Next: [10. Benchmarking and Profiling](10-benchmarking-and-profiling.md)
