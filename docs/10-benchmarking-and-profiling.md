# 10. Benchmarking and Profiling

> **Goal:** measure Java code correctly. JVM micro-benchmarks written like a Go `for i := 0; i < b.N; i++` loop with `System.nanoTime()` are usually wrong.

Benchmarks: [`benchmarks/`](../benchmarks)

## 10.1 Why naive timing lies on the JVM

- **Warm-up:** the same code runs interpreted, then C1-compiled, then C2-compiled. Early timings are meaningless.
- **Dead-code elimination:** if a result is unused, the JIT deletes the computation and you measure nothing.
- **Constant folding:** inputs known at compile time get precomputed.
- **On-stack replacement (OSR):** a long loop in `main` gets compiled differently from real code.
- **GC noise:** a collection may land inside one measurement.

The quick measurements in `examples/` mitigate some of this (warm-up loops, using results), and they report allocated bytes, which are much more stable than time. For decisions, use **JMH**.

## 10.2 JMH: Go's `testing.B` for Java

| Go | JMH |
|----|-----|
| `func BenchmarkX(b *testing.B)` | `@Benchmark public long x()` |
| `b.N` loop | Managed by JMH |
| `b.ResetTimer()` / setup | `@Setup` methods on a `@State` class |
| `b.ReportAllocs()` / `-benchmem` | `-prof gc` → `gc.alloc.rate.norm` (bytes/op) |
| `runtime.KeepAlive`, sink variables | Return the value, or `Blackhole.consume(x)` |
| `-count=5` | `@Fork`, `@Measurement(iterations = …)` |
| `-cpu=1,4` | `@Threads`, `-t` |
| `benchstat` | Score ± error columns; compare runs with JMH's JSON output (`-rf json`) |

Build and run:

```bash
cd benchmarks
mvn package
java -jar target/benchmarks.jar                       # everything, default settings
java -jar target/benchmarks.jar ParseBenchmark -prof gc
java -jar target/benchmarks.jar -wi 2 -i 3 -f 1 -prof gc   # quicker, less precise
java -jar target/benchmarks.jar -h                    # all options
```

### Results from this repository

A quick run (`-wi 2 -i 3 -f 1 -prof gc`, JDK 25, 4 vCPUs, so error bars are wide). Score is time per operation; `B/op` is `gc.alloc.rate.norm`:

| Benchmark | Time/op | Allocated/op |
|-----------|---------|--------------|
| `ParseBenchmark.splitAndParse` (1,000 lines) | 91.4 µs | 317,873 B |
| `ParseBenchmark.scanBytes` (1,000 lines) | **7.3 µs** | **≈0 B** |
| `BoxingBenchmark.boxedStream` (100k ints) | 1,186.7 µs | 4,799,640 B |
| `BoxingBenchmark.boxedListLoop` | 97.8 µs | ≈0 B |
| `BoxingBenchmark.intStream` | 5.8 µs | 256 B |
| `BoxingBenchmark.arrayLoop` | **6.0 µs** | **≈0 B** |
| `StringBuildBenchmark.format` | 186.4 ns | 632 B |
| `StringBuildBenchmark.concat` | 14.4 ns | 64 B |
| `StringBuildBenchmark.reusedBuilder` | **12.0 ns** | **≈0 B** |

Observations:

- Byte scanning is ~12× faster than `split` + `parseLong` and allocates nothing.
- `boxedListLoop` allocates nothing (the `Integer`s already exist) but is ~16× slower than the array: every element is a pointer chase to a separate object.
- `String.format` is roughly 10× slower than `+` concatenation, which the JDK compiles into an efficient, presized builder. Use `+` for one-off strings and `format` only off the hot path.

Read `gc.alloc.rate.norm` as "bytes allocated per operation". The optimized variants show ≈0 B/op.

### JMH rules

1. Always return results or feed them to a `Blackhole`.
2. Put inputs in `@State` fields, not constants, to avoid constant folding.
3. Use `@Fork(≥1)` so each benchmark runs in a fresh JVM with a clean profile.
4. Use `@State(Scope.Thread)` for per-thread mutable scratch objects.
5. Report the error column; a 3% difference with ±5% error is noise.
6. Benchmark on hardware and JVM flags similar to production.

## 10.3 Profiling

### Java Flight Recorder (JFR) — built-in, low overhead, production-safe

```bash
# Record from start-up
java -XX:StartFlightRecording=duration=60s,filename=app.jfr,settings=profile -jar app.jar

# Attach to a running process (like hitting /debug/pprof)
jcmd <pid> JFR.start duration=60s filename=app.jfr settings=profile
jcmd <pid> JFR.dump filename=app.jfr

# Summaries on the command line
jfr print --events jdk.ExecutionSample app.jfr | head
jfr summary app.jfr
```

Open `.jfr` files in **JDK Mission Control (JMC)** for CPU hot methods, allocation by site (`jdk.ObjectAllocationSample`), GC pauses, lock contention, I/O, and virtual-thread pinning.

### async-profiler — flame graphs like `pprof`

```bash
asprof -d 30 -e cpu   -f cpu.html   <pid>     # CPU flame graph
asprof -d 30 -e alloc -f alloc.html <pid>     # allocation flame graph (≈ pprof -alloc_space)
asprof -d 30 -e lock  -f lock.html  <pid>     # lock contention
```

With JMH: `java -jar target/benchmarks.jar X -prof async:libPath=/path/to/libasyncProfiler.so;output=flamegraph`.

### Other tools

| Need | Tool |
|------|------|
| Thread dump (≈ `SIGQUIT` goroutine dump) | `jcmd <pid> Thread.print`, or `jcmd <pid> Thread.dump_to_file -format=json f.json` (includes virtual threads) |
| Heap histogram | `jcmd <pid> GC.class_histogram` |
| Heap dump + leak analysis | `jcmd <pid> GC.heap_dump h.hprof` → Eclipse MAT |
| GC behavior | `-Xlog:gc*`, GCViewer / GCEasy |
| JIT decisions | `-XX:+PrintCompilation`, JITWatch |
| Live dashboard | JMC, VisualVM |
| Concurrency correctness | jcstress |

## 10.4 A workflow that works

1. Reproduce the performance problem with a load test (wrk, k6, Gatling) at realistic traffic.
2. Capture JFR (or async-profiler) during the load test. Look at CPU *and* allocation profiles.
3. Pick the top item. Write a JMH benchmark that isolates it.
4. Optimize; confirm with JMH (time **and** bytes/op).
5. Re-run the load test; check p99 latency and GC logs.
6. Keep the benchmark in the repo to prevent regressions.

## 10.5 Testing basics

Benchmarks are not tests. For unit tests use **JUnit 5** (≈ `testing.T`) with AssertJ:

```java
class PriceParserTest {
    @Test
    void parsesCents() {
        assertThat(PriceParser.parse("12.34")).isEqualTo(1234);
    }

    @ParameterizedTest                         // ≈ table-driven tests
    @CsvSource({"0.01,1", "1.00,100", "99.99,9999"})
    void table(String in, long cents) {
        assertThat(PriceParser.parse(in)).isEqualTo(cents);
    }
}
```

Run with `mvn test` or `gradle test`.

---

Prev: [9. High Performance and Low Allocation](09-high-performance-low-allocation.md) · Next: [11. Best Practices Cheat Sheet](11-best-practices-cheatsheet.md)
