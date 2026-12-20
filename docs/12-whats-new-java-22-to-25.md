# 12. Everything New from Java 22 to Java 25 (LTS)

> **Goal:** know every feature that Java 25 — the current LTS — adds on top of Java 21, what it replaces, and how it affects performance and allocations. Every language and library feature has a runnable example in [`examples/ch12/`](../examples/ch12).

This chapter covers **all 35 JEPs** delivered in JDK 22–25 that matter to application developers ([official list](https://openjdk.org/projects/jdk/25/jeps-since-jdk-21)): 30 final features plus 5 preview/incubator APIs, grouped by topic. The final ones need no flags.

## 12.0 Overview

| Area | Final in Java 25 | Since | Go analogue |
|------|------------------|-------|-------------|
| Language | Compact source files & instance `main` (JEP 512) | 25 | `package main` without ceremony |
| Language | Module import declarations (JEP 511) | 25 | importing a whole module |
| Language | Flexible constructor bodies (JEP 513) | 25 | logic before init in a `NewT()` |
| Language | Unnamed variables & patterns `_` (JEP 456) | 22 | blank identifier `_` |
| Library | Stream Gatherers (JEP 485) | 24 | custom iterator adapters (`iter.Seq`) |
| Library | Scoped Values (JEP 506) | 25 | `context.WithValue` |
| Library | Foreign Function & Memory API (JEP 454) | 22 | `cgo` + `unsafe`, but safe |
| Library | Class-File API (JEP 484) | 24 | `go/ast` for bytecode |
| Library | Key Derivation Function API (JEP 510) | 25 | `crypto/hkdf` |
| Security | ML-KEM (JEP 496), ML-DSA (JEP 497) post-quantum crypto | 24 | `crypto/mlkem` |
| Concurrency | Virtual threads no longer pin in `synchronized` (JEP 491) | 24 | goroutines never pin |
| Runtime | Compact object headers (JEP 519) | 25 | smaller objects |
| Runtime | AOT class loading/linking, method profiling, ergonomics (JEPs 483, 515, 514) | 24–25 | faster start-up, like a compiled binary |
| GC | Generational ZGC is the only ZGC (JEPs 474, 490) | 23–24 | low-latency GC |
| GC | Generational Shenandoah (JEP 521), G1 region pinning (JEP 423), G1 late barrier expansion (JEP 475) | 22–25 | |
| Tooling | Multi-file source launch (JEP 458) | 22 | `go run .` |
| Tooling | Markdown doc comments (JEP 467) | 23 | Go doc comments |
| Tooling | JFR cooperative sampling, method timing & tracing, CPU-time profiling (JEPs 518, 520, 509) | 25 | `pprof` |
| Tooling | Linking run-time images without JMODs (JEP 493) | 24 | smaller `jlink` images |
| Platform | Security Manager disabled (486), JNI restrictions (472), `Unsafe` memory methods deprecated & warning (471, 498), 32-bit x86 removed (479, 501, 503) | 23–25 | |

| Preview / incubator in Java 25 | JEP | Flag |
|--------------------------------|-----|------|
| Structured Concurrency (5th preview) | 505 | `--enable-preview` |
| Stable Values | 502 | `--enable-preview` |
| Primitive types in patterns (3rd preview) | 507 | `--enable-preview` |
| PEM encodings | 470 | `--enable-preview` |
| Vector API (10th incubator) | 508 | `--add-modules jdk.incubator.vector` |

---

## 12.1 Language features

### Compact source files and instance `main` (JEP 512)

[`CompactSource.java`](../examples/ch12/CompactSource.java)

```java
void main() {
    IO.println("Hello from a compact source file");
    List<String> langs = List.of("Go", "Java");   // java.base is imported automatically
    for (var l : langs) IO.println(greet(l));
}

String greet(String who) { return "hello, " + who; }
```

- No class declaration, no `static`, no `String[] args`. The file is an implicit class.
- The whole `java.base` module is imported automatically (`List`, `Map`, `Path`, `Duration`...).
- `java.lang.IO` provides `println`, `print`, and `readln` — like `fmt.Println`/`bufio.Scanner` for scripts.
- A normal class can also declare an instance `void main()`; the launcher creates the object.

Use it for scripts, tools, and learning. For libraries and services, keep normal classes and packages.

### Module import declarations (JEP 511)

[`ModuleImports.java`](../examples/ch12/ModuleImports.java)

```java
import module java.base;      // every exported package: java.util, java.time, java.nio.file, ...
import module java.net.http;  // HttpClient and friends
```

Works in any code, modular or not. If two modules export the same simple name (`java.util.List` vs `java.awt.List`), add a single-type import to choose. Most teams keep explicit imports in production code; module imports shine in scripts, tests, and examples.

### Flexible constructor bodies (JEP 513)

[`FlexibleConstructors.java`](../examples/ch12/FlexibleConstructors.java)

Statements may now appear **before** `super(...)` or `this(...)`:

```java
SavingsAccount(long balanceCents, double rate) {
    if (rate < 0 || rate > 0.2) throw new IllegalArgumentException("bad rate " + rate);
    this.rate = rate;          // assign own fields before super(...)
    super(balanceCents);
}
```

Three wins:

1. **Fail fast:** validate arguments before the superclass does any (possibly expensive) work.
2. **Compute arguments:** parse or transform inputs, then delegate (`this(lo, hi)`), without static helper methods.
3. **Safer initialization:** assigning fields before `super()` means overridden methods called from the superclass constructor see initialized values. The example prints `rate=0.05`; before Java 25 the same design printed `rate=0.0`.

The prologue may not read `this` (other than assigning fields) or call instance methods.

### Unnamed variables and patterns (JEP 456)

[`UnnamedVariables.java`](../examples/ch12/UnnamedVariables.java)

The `_` you know from Go:

```java
for (var _ : items) count++;                          // for range items
catch (NumberFormatException _) { ... }               // ignored exception
map.forEach((_, _) -> calls.incrementAndGet());       // ignored lambda params
if (l instanceof Line(Point(var x1, _), Point(var x2, _))) { ... }  // ignored components
case Square _, Rect _ -> "angular";                   // several patterns, one arm
```

It documents intent and removes "unused variable" warnings. Use it everywhere a name would be noise.

---

## 12.2 Library features

### Stream Gatherers (JEP 485)

[`StreamGatherers.java`](../examples/ch12/StreamGatherers.java)

`Stream.gather(...)` adds **custom intermediate operations**, the way `collect` allows custom terminal operations. Built-ins in `java.util.stream.Gatherers`:

| Gatherer | Does |
|----------|------|
| `windowFixed(n)` | `[[1,2,3],[4,5,6],[7,8]]` — batching |
| `windowSliding(n)` | `[[1,2,3],[2,3,4],...]` — moving windows |
| `scan(init, f)` | running totals |
| `fold(init, f)` | single result, as a stream element |
| `mapConcurrent(n, f)` | apply a blocking function on **virtual threads**, at most `n` at once, order preserved |

`mapConcurrent` is the one Go developers will love — a bounded, ordered fan-out:

```java
List<String> pages = ids.stream()
        .gather(Gatherers.mapConcurrent(4, this::fetch))   // 8 × 100 ms calls → ~200 ms
        .toList();
```

Custom gatherers are written with `Gatherer.ofSequential(initializer, integrator)`; the integrator returns `false` to stop early (short-circuit), which `map`/`filter` cannot do. The example implements `dedupConsecutive()` and a stateful `untilMoved(5%)`.

**Performance note:** gatherers are still streams — fine for business logic; the same rule applies as in Chapter 6: plain loops for hot inner loops.

### Scoped Values (JEP 506)

[`ScopedValues.java`](../examples/ch12/ScopedValues.java)

```java
static final ScopedValue<RequestContext> CTX = ScopedValue.newInstance();

ScopedValue.where(CTX, ctx).run(() -> handle());   // ctx bound for this call tree only
...
static void repository() { log(CTX.get().requestId()); }   // deep down, no parameter
```

Compared with `ThreadLocal`:

| | `ThreadLocal` | `ScopedValue` |
|-|---------------|---------------|
| Mutability | `set()` anywhere | Immutable; rebinding only for a nested scope |
| Lifetime | Until `remove()` (leaks in pools) | Exactly the `run`/`call` extent |
| Cost per virtual thread | A map per thread | Cheap, shared binding |
| Inheritance to child tasks | Copying (`InheritableThreadLocal`) | Automatic in structured concurrency, no copying |

Use it for request IDs, security principals, and transaction context — everything you'd put in `context.Context` *values*. (Cancellation is still interruption or structured concurrency.)

### Foreign Function & Memory API (JEP 454)

[`ForeignMemory.java`](../examples/ch12/ForeignMemory.java) — run with `--enable-native-access=ALL-UNNAMED`

This is the most important feature for **low-allocation** work:

- `Arena` + `MemorySegment`: off-heap memory with **deterministic** lifetime (closed at the end of a `try` block), bounds checks, and use-after-free protection.
- `MemoryLayout`: define C-like structs and arrays of structs — **real Go-style `[]Trade` with no object headers and no GC involvement**.
- `Linker`: call C functions directly (no JNI glue code), like `cgo` without the build step.

From the example (1,000,000 `Trade` structs of 24 bytes, off-heap):

```
round 2: 1,000,000 trades x 24 B off-heap, notional=830500000, 4.0 ms, 104 B allocated on heap
strlen via FFM = 19
bounds checked: IndexOutOfBoundsException
use-after-free prevented: Already closed
```

Compare with Chapter 9: `Trade[]` objects cost ~36 B each and are scanned by the GC; this costs exactly 24 B, contiguous, and is invisible to the GC. `Arena` kinds: `ofConfined()` (one thread), `ofShared()` (many threads), `ofAuto()` (GC-managed), `global()` (never freed).

This API replaces `sun.misc.Unsafe` memory access, which is now deprecated for removal and **prints a warning** when used (JEPs 471, 498). Libraries such as Netty, Agrona, and Chronicle are migrating to it.

Native access is restricted (JEP 472): applications should opt in with `--enable-native-access=ALL-UNNAMED` (or a module name), or the JVM prints warnings.

### Class-File API (JEP 484)

[`ClassFileApi.java`](../examples/ch12/ClassFileApi.java)

A standard API to read, write, and transform `.class` files — what ASM/ByteBuddy do, now in the JDK and always up to date with the newest class-file version. The example generates a class with `add(int, int)` at runtime, loads it, calls it, and parses `java.lang.Integer`. Mostly for framework, agent, and tooling authors.

### Key Derivation Function API (JEP 510)

[`Crypto.java`](../examples/ch12/Crypto.java)

```java
KDF hkdf = KDF.getInstance("HKDF-SHA256");
SecretKey key = hkdf.deriveKey("AES", HKDFParameterSpec.ofExtract()
        .addIKM(secret).addSalt(salt)
        .thenExpand(info, 32));
```

### Post-quantum cryptography: ML-KEM (JEP 496) and ML-DSA (JEP 497)

Same example. FIPS 203/204 algorithms, built in:

```
ML-KEM shared secrets match: true (ciphertext 1088 bytes)
ML-DSA signature (3309 bytes) valid: true
```

Use `KeyPairGenerator.getInstance("ML-KEM-768")` with `javax.crypto.KEM`, and `"ML-DSA-65"` with `java.security.Signature`. TLS hybrid key exchange support is evolving in later releases.

---

## 12.3 Concurrency: pinning is gone (JEP 491)

[`NoPinning.java`](../examples/ch12/NoPinning.java)

On Java 21, a virtual thread that blocks inside `synchronized` pins its carrier thread. The same program on both versions (200 virtual threads, each sleeping 100 ms inside its own `synchronized` block, 4 cores):

```
Java 21: 200 virtual threads sleeping 100 ms inside synchronized took 5027 ms
Java 25: 200 virtual threads sleeping 100 ms inside synchronized took 116 ms
```

On Java 25 you can use `synchronized` freely with virtual threads again. The remaining pinning cases are rare (blocking in native code / some class initializers). Chapter 7's advice to prefer `ReentrantLock` is now about features (timeouts, `tryLock`, fairness), not correctness.

---

## 12.4 Runtime and performance

### Compact object headers (JEP 519)

```bash
java -XX:+UseCompactObjectHeaders ...
```

Shrinks every object header from 12 to **8 bytes** on 64-bit. It's a product feature in Java 25 but **off by default**. Measured with Chapter 8's example (a `record Vec(double x, double y)`):

```
escapes 32,000,000 B   (default: 12 B header + 16 B fields → 32 B with 8-byte alignment)
escapes 24,000,000 B   (-XX:+UseCompactObjectHeaders: 8 + 16 = 24 B)
```

25% less memory for that object, with no code change. Whether an object shrinks depends on alignment: `Trade(long, double, int)` stays at 32 B either way (20 B of fields). Typical applications see 10–20% smaller heaps and less GC work. Try it, and measure.

### Ahead-of-time cache: faster start-up and warm-up (JEPs 483, 514, 515)

Project Leyden's first results. A training run records which classes are loaded and linked and which methods are hot; production runs map that cache instead of redoing the work.

```bash
# 1. Training run (Java 25 one-step ergonomics, JEP 514)
java -XX:AOTCacheOutput=app.aot -jar app.jar

# 2. Production runs
java -XX:AOTCache=app.aot -jar app.jar
```

- JEP 483 (Java 24): classes are loaded and linked from the cache.
- JEP 515 (Java 25): method execution **profiles** are stored too, so the JIT compiles hot methods sooner — less warm-up (the JVM weakness from Chapter 8).

In this repository's environment, a small app using `HttpClient` and streams went from ~510 ms to ~440 ms (~15%). The gain grows with the number of classes loaded at start-up; the JEP reports around 40% for a Spring application. Use the same JDK, class path, and flags for training and production.

### Garbage collectors

- **Generational ZGC** is now the default ZGC mode (JEP 474, Java 23), and the non-generational mode was removed (JEP 490, Java 24). `-XX:+UseZGC` is all you need; `-XX:+ZGenerational` is obsolete.
- **Generational Shenandoah** became a product feature (JEP 521, Java 25): `-XX:+UseShenandoahGC -XX:ShenandoahGCMode=generational`.
- **G1 region pinning** (JEP 423, Java 22): JNI critical regions no longer stall the whole G1 collector.
- **G1 late barrier expansion** (JEP 475, Java 24): simpler, faster JIT compilation of G1 barriers; nothing to configure.

---

## 12.5 Tooling

### Multi-file source programs (JEP 458)

[`multifile/`](../examples/ch12/multifile)

```bash
java examples/ch12/multifile/Main.java
```

`Main.java` uses `PriceCalculator` from a sibling file; the launcher compiles it on demand. Finally a `go run .` for small projects, with no Maven/Gradle. Add `--class-path 'libs/*'` for jar dependencies.

### Markdown documentation comments (JEP 467)

[`MarkdownDocs.java`](../examples/ch12/MarkdownDocs.java)

```java
/// Parses a price in **cents** from text such as `"12.34"`.
///
/// - returns `-1` for malformed input instead of throwing
///
/// @param s the text to parse
public static long parseCents(CharSequence s) { ... }
```

`///` comments use CommonMark (lists, code fences, `**bold**`) instead of HTML tags. `javadoc` renders them; IDEs display them.

### JDK Flight Recorder improvements (JEPs 518, 520, 509)

- **Cooperative sampling** (JEP 518): more stable, safer stack sampling in JFR.
- **Method timing and tracing** (JEP 520): measure specific methods precisely without code changes:

  ```bash
  java '-XX:StartFlightRecording:jdk.MethodTiming#filter=com.example.OrderService::place,filename=t.jfr' -jar app.jar
  jfr view method-timing t.jfr
  ```

- **CPU-time profiling** (JEP 509, experimental, Linux): samples by actual CPU time like `pprof`'s CPU profile, using the `jdk.CPUTimeSample` event.

### Linking run-time images without JMODs (JEP 493)

`jlink` can build custom runtimes from a JDK installed without the `jmods` directory (when the JDK build enables it), making JDK distributions ~25% smaller. Relevant for slim container images:

```bash
jlink --add-modules java.base,java.net.http --output /opt/myjre --strip-debug --no-header-files --no-man-pages
```

---

## 12.6 Platform clean-ups to know about

| JEP | Change | What to do |
|-----|--------|------------|
| 486 (24) | Security Manager permanently disabled | Remove any `System.setSecurityManager` / `-Djava.security.manager` use |
| 472 (24) | Warnings for JNI and FFM native access | Add `--enable-native-access=...` for apps that load native code |
| 471 / 498 (23/24) | `sun.misc.Unsafe` memory-access methods deprecated for removal, warn on first use | Upgrade libraries (Netty, etc.); use FFM or `VarHandle` |
| 479 / 501 / 503 (24/25) | 32-bit x86 ports removed | Use 64-bit JDKs |

---

## 12.7 Preview and incubator features (Java 25)

These work in Java 25 with a flag. Their APIs **may change**; don't build production systems on them without a plan to update. Examples live in [`examples/ch12/preview/`](../examples/ch12/preview).

### Structured Concurrency (JEP 505, fifth preview)

[`StructuredConcurrency.java`](../examples/ch12/preview/StructuredConcurrency.java)

```java
try (var scope = StructuredTaskScope.open()) {           // errgroup.WithContext
    Subtask<User> user = scope.fork(() -> fetchUser(id));
    Subtask<List<Order>> orders = scope.fork(() -> fetchOrders(id));
    scope.join();                                         // first failure cancels the other
    return new Page(user.get(), orders.get());
}
```

- Subtasks cannot outlive the `try` block — no leaked "goroutines".
- Policies via `Joiner`: all must succeed (default), `anySuccessfulResultOrThrow()` (hedged requests / races), `awaitAll()`, or custom.
- Scope-wide timeout: `StructuredTaskScope.open(joiner, cf -> cf.withTimeout(Duration.ofMillis(100)))`.
- Scoped values are inherited by forked subtasks automatically.
- The Java 25 API (`open()` + `Joiner`) differs from the Java 21 preview (`new ShutdownOnFailure()`).

### Stable Values (JEP 502)

[`StableValues.java`](../examples/ch12/preview/StableValues.java)

```java
static final Supplier<ExpensiveClient> CLIENT = StableValue.supplier(ExpensiveClient::new);  // sync.OnceValue
static final List<Long> FACTORIALS = StableValue.list(21, StableValues::factorial);         // lazy table
```

Set-once, thread-safe, lazily initialized — and, unlike a hand-written lazy holder, the JIT can **constant-fold** a stable value like a `static final`. Replaces double-checked locking and the holder-class idiom. (Renamed `LazyConstant` in later JDKs.)

### Primitive types in patterns (JEP 507, third preview)

[`PrimitivePatterns.java`](../examples/ch12/preview/PrimitivePatterns.java)

```java
case int c when c >= 500 && c < 600 -> "server error " + c;
if (someLong instanceof int i) { ... }   // true only if the value fits without loss
```

Safe, checked narrowing: `3_000_000_000L instanceof int` is `false` instead of silently truncating like a cast.

### PEM encodings (JEP 470)

[`PemEncoding.java`](../examples/ch12/preview/PemEncoding.java) — `PEMEncoder` / `PEMDecoder` for keys and certificates, like Go's `encoding/pem` + `x509` parsing.

### Vector API (JEP 508, tenth incubator)

[`VectorApi.java`](../examples/ch12/preview/VectorApi.java)

Portable SIMD: write `FloatVector.fromArray(...).fma(...)` and the JIT emits AVX/AVX-512/NEON instructions. A dot product over 1M floats (compiled, AVX-512 with 16 lanes):

```
round 4: scalar 19.6 ms | vector 5.9 ms
```

~3.3× faster. The scalar loop can't be auto-vectorized because floating-point addition order must be preserved; the Vector API makes the reordering explicit. It stays in incubation until Project Valhalla's value classes are available.

---

## 12.8 Upgrade checklist from Java 21 to 25

1. Build with `--release 25` (Maven: `<maven.compiler.release>25</maven.compiler.release>`).
2. Upgrade libraries that use `Unsafe` or the Security Manager; watch start-up warnings.
3. Add `--enable-native-access=ALL-UNNAMED` if you use JNI or FFM.
4. Remove `-XX:+ZGenerational` (obsolete) if you used it.
5. Revisit `synchronized` → `ReentrantLock` workarounds made for virtual-thread pinning.
6. Replace `ThreadLocal` request context with `ScopedValue`.
7. Try `-XX:+UseCompactObjectHeaders` and measure heap size and GC.
8. Add an AOT cache training step to your container build to cut start-up and warm-up.
9. Move off-heap code from `ByteBuffer`/`Unsafe` to `MemorySegment`.

---

Prev: [11. Best Practices Cheat Sheet](11-best-practices-cheatsheet.md) · Back to [README](../README.md)
