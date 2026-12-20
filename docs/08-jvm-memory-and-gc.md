# 8. JVM Memory, the JIT, and Garbage Collection

> **Goal:** understand where Java objects live, how the JIT can remove allocations for you, and how to pick and tune a garbage collector — compared with what you know from Go.

Example: [`examples/ch08/EscapeAnalysis.java`](../examples/ch08/EscapeAnalysis.java)

## 8.1 Stack vs heap: same idea, different rules

| | Go | Java |
|-|----|------|
| Who decides stack vs heap | Compiler escape analysis, **at build time** (`go build -gcflags=-m`) | Primitives and references live in stack frames/registers. **Objects are always heap-allocated semantically**; the JIT may eliminate them **at runtime** |
| Value types | Structs, arrays held by value | Only the 8 primitives (value classes are coming with Project Valhalla) |
| Object header | None for plain structs | 12 bytes (8 with compact headers in Java 25) per object |
| Arrays | Contiguous values | Primitive arrays contiguous; object arrays are arrays of references |

### Escape analysis and scalar replacement

When the C2 JIT compiler inlines a method and proves an object **never escapes** (not stored in a field, not returned, not passed to non-inlined code), it **scalar-replaces** it: the fields become local variables in registers and no allocation happens. This is Java's version of Go keeping a struct on the stack — but it happens at runtime and only in hot, compiled code.

Output of the example (1M iterations, 3 temporary `Vec` records per iteration in `noEscape`):

```
round 0: noEscape 29,492,560 B | escapes 32,000,000 B | primitives 0 B   <- interpreter / C1
round 1: noEscape  9,437,088 B | escapes 32,000,000 B | primitives 0 B   <- C2 compiled mid-way
round 2: noEscape          0 B | escapes 32,000,000 B | primitives 0 B   <- fully scalar-replaced
```

With `-XX:-DoEscapeAnalysis`, `noEscape` allocates 96,000,000 B every round (3 × 32 B × 1M). With Java 25's `-XX:+UseCompactObjectHeaders`, each `Vec` drops from 32 to 24 bytes, so `escapes` allocates 24,000,000 B instead of 32,000,000 B.

What defeats escape analysis:

- Storing the object in a field, array, or collection; returning it from a non-inlined method.
- The method being too big to inline (`-XX:MaxInlineSize`, `FreqInlineSize`) or megamorphic call sites.
- Control flow where the object *may* escape on some path (C2 is conservative with merges).
- Running in the interpreter or C1 (start-up, rarely executed code).

> **Takeaway:** you *may* get small short-lived objects for free, but you can't rely on it. For guaranteed zero allocation in hot paths, use primitives and reused buffers (Chapter 9), and **verify by measuring** allocated bytes.

## 8.2 The JIT: tiered compilation and warm-up

1. **Interpreter** runs bytecode first.
2. **C1** compiles warm methods quickly with light optimization and profiling.
3. **C2** recompiles hot methods aggressively, using the profile: inlining, escape analysis, loop unrolling, vectorization, null-check elimination, devirtualization.
4. If a speculative assumption breaks (a new subclass appears), the code is **deoptimized** and recompiled.

Consequences for a Go developer:

- The first thousands of calls are slow. Benchmarks must warm up (JMH does this; Chapter 10).
- Latency-sensitive services should warm up before taking traffic (replay requests, readiness probes).
- Java 25's **AOT cache** (Project Leyden) stores loaded classes *and* method profiles from a training run, so the next start loads faster and the JIT compiles hot code sooner: `java -XX:AOTCacheOutput=app.aot -jar app.jar` once, then `java -XX:AOTCache=app.aot -jar app.jar` ([Chapter 12](12-whats-new-java-22-to-25.md#ahead-of-time-cache-faster-start-up-and-warm-up-jeps-483-514-515)).
- **GraalVM Native Image** compiles Java ahead-of-time into a native binary — Go-like start-up and memory, with somewhat lower peak throughput and some reflection restrictions.

Useful diagnostics:

```bash
java -XX:+PrintCompilation ...                                  # methods as they get compiled
java -XX:+UnlockDiagnosticVMOptions -XX:+PrintInlining ...      # inlining decisions
```

## 8.3 Heap layout and generational GC

Most JVM collectors are **generational**: new objects go to a young generation (the "eden"), which is collected frequently and cheaply because most objects die young; survivors are promoted to the old generation.

Allocation itself is very cheap: each thread has a **TLAB** (thread-local allocation buffer) and allocation is a pointer bump. The cost of garbage is paid later, in GC work proportional to **live** data and in **allocation rate** (how often young collections run).

Compared with Go: Go's GC is non-generational, concurrent mark-sweep, tuned for low latency with a single knob. The JVM trades simplicity for choice.

## 8.4 Choosing a collector

| Collector | Flag | Best for | Pause behavior |
|-----------|------|----------|----------------|
| **G1** (default) | `-XX:+UseG1GC` | General purpose, heaps from ~1 GB to tens of GB | Target pause `-XX:MaxGCPauseMillis=200` (default) |
| **ZGC** | `-XX:+UseZGC` (always generational since Java 24; on Java 21 add `-XX:+ZGenerational`) | Low latency, large heaps | Sub-millisecond pauses, independent of heap size; costs some throughput and memory |
| **Parallel** | `-XX:+UseParallelGC` | Batch jobs, max throughput | Longer stop-the-world pauses |
| **Serial** | `-XX:+UseSerialGC` | Tiny heaps, single-CPU containers | Stop-the-world |
| **Shenandoah** | `-XX:+UseShenandoahGC` (+ `-XX:ShenandoahGCMode=generational`, product in Java 25) | Low latency (in most OpenJDK builds, not Oracle's) | Concurrent compaction |
| **Epsilon** | `-XX:+UnlockExperimentalVMOptions -XX:+UseEpsilonGC` | Allocation testing, very short-lived jobs | Never collects: OOM when the heap is full |

Rules of thumb:

- Start with **G1** and default settings. Set heap size; don't micro-tune.
- If p99 latency matters (APIs, trading, games), try **generational ZGC**. It is the closest to Go's GC philosophy.
- For throughput batch processing, try **Parallel**.
- Use **Epsilon** in tests to prove a code path allocates nothing: it will crash if it does.

## 8.5 Sizing the heap

```bash
-Xms4g -Xmx4g                 # fixed heap: avoids resizing; common for servers
-XX:MaxRAMPercentage=75       # in containers: heap = 75% of the memory limit
-XX:+AlwaysPreTouch           # touch heap pages at start-up: no page-fault stalls later
```

Go's `GOMEMLIMIT` is a soft limit; `-Xmx` is a **hard** limit (`OutOfMemoryError` when exceeded). Remember the JVM also uses native memory outside the heap: metaspace (class metadata), thread stacks, code cache, direct `ByteBuffer`s, GC structures. Leave 20–30% of the container for that.

## 8.6 Observing memory and GC

| Go | Java |
|----|------|
| `GODEBUG=gctrace=1` | `-Xlog:gc` (or `-Xlog:gc*:file=gc.log` for details) |
| `runtime.ReadMemStats` | `MemoryMXBean`, `GarbageCollectorMXBean`, `ThreadMXBean.getThreadAllocatedBytes` |
| `pprof` heap / alloc profiles | **JFR** (`-XX:StartFlightRecording`), async-profiler `-e alloc` |
| `go tool pprof` | JDK Mission Control (JMC), async-profiler flame graphs |
| – | `jcmd <pid> GC.heap_info`, `jcmd <pid> GC.class_histogram`, `jcmd <pid> Thread.print` |
| heap dump | `jcmd <pid> GC.heap_dump file.hprof` → Eclipse MAT |

Chapter 10 covers profiling workflows in detail.

## 8.7 Reference types and leaks

Java has no `runtime.SetFinalizer`-style idioms you should use. Avoid `finalize()` (deprecated). Use `java.lang.ref.Cleaner` if you must release native resources as a fallback, and `try-with-resources` as the primary mechanism.

Common leak sources:

- Static maps used as caches without eviction (use Caffeine with a size bound).
- Listeners/callbacks never unregistered.
- `ThreadLocal`s in thread pools never removed.
- Non-static inner classes and lambdas capturing a large outer object.

`WeakReference`, `SoftReference`, and `WeakHashMap` exist for caches keyed by object identity, but a bounded cache library is almost always the better choice.

## 8.8 Best practices summary

1. Think of every `new` as a heap allocation; treat escape analysis as a bonus, not a guarantee.
2. Measure allocated bytes, not just time.
3. Start with G1 and a properly sized heap; try generational ZGC for latency-sensitive services.
4. In containers, use `MaxRAMPercentage` and leave room for non-heap memory.
5. Turn on `-Xlog:gc` (cheap) and JFR (low overhead) in production.
6. Warm up before measuring or serving latency-sensitive traffic.

---

Prev: [7. Concurrency](07-concurrency.md) · Next: [9. High Performance and Low Allocation](09-high-performance-low-allocation.md)
