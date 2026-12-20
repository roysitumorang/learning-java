# Learning Java (for Go Developers)

A practical Java tutorial, from basics to advanced, written for developers who already know **Go**. Every concept is mapped to the Go idiom you know, explained simply, backed by runnable code, and evaluated through one lens that Go developers care about: **performance and allocations**.

- Targets **Java 25**, the latest LTS. [Chapter 12](docs/12-whats-new-java-22-to-25.md) covers every feature added since Java 21, final and preview, each with a runnable example.
- Every example is compiled and run on JDK 25. Chapters 1–11 also work on Java 21 unless noted.
- Examples run straight from source: `java examples/ch02/Basics.java`.
- Performance claims are **measured**: the examples print bytes allocated, and the `benchmarks/` module uses JMH with the GC profiler.

## Table of contents

### Basics
1. [Getting Started](docs/01-getting-started.md) — JDK, toolchain vs `go` command, packages, project layout
2. [Syntax and Types](docs/02-syntax-and-types.md) — primitives vs boxed types, strings, arrays vs slices, control flow, pattern matching
3. [Classes, Records, Interfaces, Enums](docs/03-classes-records-interfaces.md) — structs → records/classes, nominal interfaces, sealed types, object memory cost

### Intermediate
4. [Error Handling](docs/04-error-handling.md) — exceptions vs `error`, try-with-resources vs `defer`, the cost of stack traces
5. [Generics and Collections](docs/05-generics-and-collections.md) — erasure, slices/maps → `ArrayList`/`HashMap`, boxing costs, presizing
6. [Lambdas and Streams](docs/06-lambdas-and-streams.md) — function types, when lambdas allocate, streams vs loops

### Advanced
7. [Concurrency](docs/07-concurrency.md) — goroutines → virtual threads, channels → queues, context → interruption, atomics, false sharing
8. [JVM Memory, JIT and GC](docs/08-jvm-memory-and-gc.md) — escape analysis, warm-up, choosing and tuning a GC
9. [High Performance and Minimum Allocation](docs/09-high-performance-low-allocation.md) — the core chapter: zero-allocation techniques, data layout, pooling, off-heap
10. [Benchmarking and Profiling](docs/10-benchmarking-and-profiling.md) — JMH (`go test -bench` equivalent), JFR, async-profiler
11. [Best Practices Cheat Sheet](docs/11-best-practices-cheatsheet.md) — Go → Java idiom table, rules, common traps

### Java 25
12. [Everything New from Java 22 to 25](docs/12-whats-new-java-22-to-25.md) — compact source files, `_`, flexible constructors, module imports, Stream Gatherers, Scoped Values, FFM API, Class-File API, post-quantum crypto, no more virtual-thread pinning, compact object headers, AOT cache, GC changes, JFR method timing, plus the preview APIs (structured concurrency, stable values, primitive patterns, PEM, Vector API)

## Quick start

```bash
# Requires JDK 25
java -version

# Run any example directly from source (like `go run`)
java examples/ch01/Hello.java
java examples/ch09/LowAllocation.java
java --enable-preview examples/ch12/preview/StructuredConcurrency.java   # preview APIs need the flag

# Compile all examples (add --run to run them all, with the right flags)
./scripts/compile-all.sh

# JMH benchmarks (like `go test -bench . -benchmem`)
cd benchmarks
mvn package
java -jar target/benchmarks.jar -prof gc
```

## Repository layout

```
docs/          12 chapters
examples/      runnable single-file examples, one folder per chapter
  ch12/        Java 22–25 features (preview/ = needs --enable-preview, multifile/ = multi-file launch)
  common/      allocation-measuring helper (ThreadMXBean)
benchmarks/    Maven + JMH project with allocation profiling
scripts/       compile-all.sh
```

## Highlights: measured results

From the examples, on JDK 25 after JIT warm-up:

| What | Naive | Optimized |
|------|-------|-----------|
| Parse 10k CSV-like records | 3.2 MB allocated | **0 B**, 12× faster |
| Format 10k output lines | 7.1 MB allocated (`String.format`) | **0 B**, 9× faster |
| Count 200k int keys | `HashMap<Integer,Integer>`: 69 B/entry | open-addressing `int[]` map: 21 B/entry, no per-op allocation |
| Sum 100k ints | `Stream<Integer>`: 2.4 MB | `for` loop: **0 B** |
| 2M trades in memory | `Trade[]`: 36 B/trade | struct-of-arrays: 20 B/trade, 3× faster scan; FFM off-heap structs: 24 B/trade, invisible to GC |
| 3 temp objects per loop iteration | 96 MB without escape analysis | **0 B** once C2 scalar-replaces them |
| 4 threads incrementing one counter | `AtomicLong`: 417 ms | `LongAdder`: 37 ms |
| 200 virtual threads blocking in `synchronized` | Java 21: 5,027 ms (pinning) | Java 25: 115 ms |
| Float dot product, 1M elements | scalar loop: 19.6 ms | Vector API (incubator): 5.9 ms |

## The five rules that matter most

1. **Primitives over boxed types.** `int[]` not `List<Integer>`.
2. **Reuse, don't re-create** in hot paths: `clear()`, `setLength(0)`, preallocated buffers.
3. **Lay out large data as columns** (struct-of-arrays), not arrays of small objects.
4. **Measure bytes/op**, not just time: JMH `-prof gc`, JFR allocation profiling.
5. **Virtual threads for waiting, platform threads for computing.**

## License

[MIT](LICENSE)
