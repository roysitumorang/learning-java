# Learning Java (for Go Developers)

A practical Java tutorial, from basics to advanced, written for developers who already know **Go**. Every concept is mapped to the Go idiom you know, explained simply, backed by runnable code, and evaluated through one lens that Go developers care about: **performance and allocations**.

- Targets **Java 21 LTS** (notes where Java 25 LTS improves things).
- Every example is a single runnable file: `java examples/ch02/Basics.java`.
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

## Quick start

```bash
# Requires JDK 21+
java -version

# Run any example directly from source (like `go run`)
java examples/ch01/Hello.java
java examples/ch09/LowAllocation.java

# Compile all examples (add --run to run them all)
./scripts/compile-all.sh

# JMH benchmarks (like `go test -bench . -benchmem`)
cd benchmarks
mvn package
java -jar target/benchmarks.jar -prof gc
```

## Repository layout

```
docs/          11 chapters
examples/      runnable single-file examples, one folder per chapter
  common/      allocation-measuring helper (ThreadMXBean)
benchmarks/    Maven + JMH project with allocation profiling
scripts/       compile-all.sh
```

## Highlights: measured results

From the examples, on JDK 21 after JIT warm-up:

| What | Naive | Optimized |
|------|-------|-----------|
| Parse 10k CSV-like records | 3.2 MB allocated | **0 B**, 13× faster |
| Format 10k output lines | 7.1 MB allocated (`String.format`) | **0 B**, 9× faster |
| Count 200k int keys | `HashMap<Integer,Integer>`: 69 B/entry | open-addressing `int[]` map: 21 B/entry, no per-op allocation |
| Sum 100k ints | `Stream<Integer>`: 2.4 MB | `for` loop: **0 B** |
| 2M trades in memory | `Trade[]`: 36 B/trade | struct-of-arrays: 20 B/trade, 2.7× faster scan |
| 3 temp objects per loop iteration | 96 MB without escape analysis | **0 B** once C2 scalar-replaces them |
| 4 threads incrementing one counter | `AtomicLong`: 430 ms | `LongAdder`: 23 ms |

## The five rules that matter most

1. **Primitives over boxed types.** `int[]` not `List<Integer>`.
2. **Reuse, don't re-create** in hot paths: `clear()`, `setLength(0)`, preallocated buffers.
3. **Lay out large data as columns** (struct-of-arrays), not arrays of small objects.
4. **Measure bytes/op**, not just time: JMH `-prof gc`, JFR allocation profiling.
5. **Virtual threads for waiting, platform threads for computing.**

## License

[MIT](LICENSE)
