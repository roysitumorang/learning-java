# 7. Concurrency: Goroutines, Channels, and the Java Equivalents

> **Goal:** write concurrent Java the way you write concurrent Go — cheap tasks, clear ownership, no data races — and avoid contention and allocation in hot paths.

Examples:
- [`examples/ch07/VirtualThreads.java`](../examples/ch07/VirtualThreads.java) — goroutines, WaitGroup, errgroup, timeouts
- [`examples/ch07/Channels.java`](../examples/ch07/Channels.java) — channels, pipelines, worker pools, cancellation
- [`examples/ch07/SyncPrimitives.java`](../examples/ch07/SyncPrimitives.java) — mutexes, atomics, `LongAdder`, false sharing

## 7.1 The map

| Go | Java 25 |
|----|----------|
| `go f()` | `Thread.startVirtualThread(f)` or `executor.submit(f)` on a virtual-thread executor |
| goroutine (cheap, M:N scheduled) | **virtual thread** (cheap, M:N scheduled onto carrier threads) |
| `sync.WaitGroup` | `try (var ex = Executors.newVirtualThreadPerTaskExecutor()) { ... }` (close waits), or `CountDownLatch` |
| `errgroup.Group` | `ExecutorService.invokeAll` / futures; `StructuredTaskScope` (preview, [Chapter 12](12-whats-new-java-22-to-25.md#structured-concurrency-jep-505-fifth-preview)) |
| `chan T` (buffered) | `ArrayBlockingQueue<T>` (`put` / `take`) |
| `chan T` (unbuffered) | `SynchronousQueue<T>` |
| `select` | No direct equivalent; use one queue of a sealed message type, or `poll(timeout)` |
| `context.WithValue` | `ScopedValue` (final in Java 25) |
| `context.Context` cancel | `Thread.interrupt()` / `Future.cancel(true)` + checking interruption |
| `context.WithTimeout` | `future.get(timeout, unit)`, `queue.poll(timeout, unit)` |
| `sync.Mutex` | `ReentrantLock` or `synchronized` |
| `sync.RWMutex` | `ReentrantReadWriteLock`, `StampedLock` |
| `sync.Once` / `sync.OnceValue` | `static final` field (class init is lazy and thread-safe), holder idiom, or `StableValue` (preview in 25) |
| `sync/atomic` | `AtomicInteger`, `AtomicLong`, `AtomicReference`, `VarHandle` |
| `sync.Pool` | No built-in; see Chapter 9 |
| `sync.Map` | `ConcurrentHashMap` |
| `time.Ticker` | `ScheduledExecutorService.scheduleAtFixedRate` |
| race detector (`-race`) | No equivalent built in; use immutability, tools like jcstress, and code review |

## 7.2 Virtual threads = goroutines

```java
try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
    for (int i = 0; i < 10_000; i++) {
        int id = i;
        executor.submit(() -> {
            Thread.sleep(Duration.ofMillis(100));   // parks the virtual thread, frees the carrier
            return id;
        });
    }
}   // close() waits for all tasks — like wg.Wait()
```

10,000 sleeping tasks finish in ~100 ms, just like 10,000 goroutines. Virtual threads:

- Are cheap to create (a few hundred bytes plus a growable stack on the heap). **Don't pool them**; create one per task.
- Block cheaply on I/O, `sleep`, locks, and `BlockingQueue` operations.
- Are scheduled on a `ForkJoinPool` of carrier platform threads (≈ `GOMAXPROCS` = number of cores).

When to still use **platform threads** (a fixed pool, `Executors.newFixedThreadPool(nCores)`): long-running **CPU-bound** work. Virtual threads don't make computation faster; they make *waiting* cheap.

### Pinning (only on Java 21–23)

On Java 21, a virtual thread that blocks **inside a `synchronized` block** pins its carrier thread, and so do native calls. If enough are pinned, throughput collapses. If you're stuck on Java 21:

- Prefer `ReentrantLock` over `synchronized` around blocking operations.
- Diagnose with `-Djdk.tracePinnedThreads=full` or the JFR event `jdk.VirtualThreadPinned`.

Java 24 (JEP 491) removed pinning for `synchronized`. On Java 25 the same 200-task test takes 116 ms instead of 5,027 ms ([`NoPinning.java`](../examples/ch12/NoPinning.java)), so `synchronized` is fine again. Only blocking inside native code still pins.

### ThreadLocal and virtual threads

A `ThreadLocal` cache (a popular trick for reusing buffers) is **per thread**. With a million short-lived virtual threads you get a million caches and no reuse. Use explicit pools or pass buffers as parameters instead. For passing immutable context (request IDs, the current user) down a call tree, use `ScopedValue`, final in Java 25 ([example](../examples/ch12/ScopedValues.java)).

## 7.3 Channels → BlockingQueue

```java
BlockingQueue<Job> jobs = new ArrayBlockingQueue<>(100);   // make(chan Job, 100)

// producer
jobs.put(job);                 // blocks when full  (ch <- job)
// consumer
Job j = jobs.take();           // blocks when empty (j := <-ch)
Job k = jobs.poll(1, SECONDS); // receive with timeout (select + time.After)
```

There is **no `close(ch)`**. The idiomatic signal is a **poison pill**: a special sentinel value sent once per consumer. With a sealed message type, this is type-safe:

```java
sealed interface Msg permits Data, Done {}
record Data(int value) implements Msg {}
enum Done implements Msg { INSTANCE }
```

Which queue?

| Queue | Like | Notes |
|-------|------|-------|
| `ArrayBlockingQueue` | buffered chan | Preallocated ring buffer: **no per-element allocation**. Best default |
| `LinkedBlockingQueue` | buffered chan | Allocates a node per element; optionally unbounded |
| `SynchronousQueue` | unbuffered chan | Hand-off |
| `LinkedTransferQueue` | – | High throughput, unbounded |
| `ConcurrentLinkedQueue` | – | Non-blocking, unbounded, allocates nodes |

For extreme throughput (millions of messages/s between threads) use specialized ring buffers: the **LMAX Disruptor**, **JCTools** (`MpscArrayQueue`, `SpscArrayQueue`), or **Agrona**. They avoid locks and garbage.

## 7.4 Cancellation: interruption is Java's `ctx.Done()`

```java
Future<?> f = executor.submit(task);
f.cancel(true);              // interrupts the thread running the task
```

Inside the task, blocking methods (`sleep`, `take`, `put`, `join`, most I/O on virtual threads) throw `InterruptedException`. CPU loops must check:

```java
while (!Thread.currentThread().isInterrupted()) { doChunk(); }
```

**Rule:** never swallow `InterruptedException`. Either propagate it, or restore the flag:

```java
catch (InterruptedException e) {
    Thread.currentThread().interrupt();
    return;
}
```

## 7.5 errgroup-style fan-out with timeout

```java
try (var ex = Executors.newVirtualThreadPerTaskExecutor()) {
    Future<User> user   = ex.submit(() -> fetchUser(id));
    Future<List<Order>> orders = ex.submit(() -> fetchOrders(id));
    return new Page(user.get(1, SECONDS), orders.get(1, SECONDS));
}
```

`StructuredTaskScope` cancels siblings automatically when one fails — the closest thing to `errgroup.WithContext` — but in Java 25 it's still a preview API (`--enable-preview`), so this chapter uses plain futures. See [Chapter 12](12-whats-new-java-22-to-25.md#structured-concurrency-jep-505-fifth-preview) and [`StructuredConcurrency.java`](../examples/ch12/preview/StructuredConcurrency.java) for the Java 25 version. For bounded, ordered fan-out over a stream, `Gatherers.mapConcurrent(n, f)` (final in Java 24) is a one-liner. `CompletableFuture` is the asynchronous-callback alternative; with virtual threads, straightforward blocking code is usually clearer.

## 7.6 Mutexes and atomics

```java
private final ReentrantLock lock = new ReentrantLock();
void transfer(...) {
    lock.lock();
    try { ... } finally { lock.unlock(); }   // ≈ mu.Lock(); defer mu.Unlock()
}

// or the built-in monitor:
synchronized void increment() { count++; }
```

For counters, prefer lock-free classes:

| Need | Use |
|------|-----|
| Counter with frequent reads | `AtomicLong` |
| Counter with **heavy concurrent writes**, rare reads (metrics) | `LongAdder` — stripes the count across cells to avoid contention |
| Compare-and-swap on a reference | `AtomicReference.compareAndSet` |
| Lock-free on a field without a wrapper object | `VarHandle` |
| Mostly-read data | Immutable snapshot in a `volatile` field / `AtomicReference`, replaced on write (copy-on-write) |

Sample run of `SyncPrimitives.java` (4 threads × 2,000,000 increments, JDK 25):

```
ReentrantLock:   225 ms
AtomicLong   :   417 ms     <- every thread CASes the same cache line
LongAdder    :    37 ms     <- striped cells, ~11x faster under contention
```

## 7.7 The memory model in 60 seconds

Like Go, Java guarantees visibility only through **happens-before** edges:

- Unlocking a lock happens-before the next lock of the same lock.
- A write to a `volatile` field happens-before every subsequent read of it (≈ an atomic store/load in Go).
- `Thread.start()` and `Thread.join()`, `Future.get()`, `BlockingQueue.put/take` create edges.
- `final` fields are safely visible after the constructor finishes (if `this` doesn't escape).

A plain `boolean running` flag read in a loop by another thread may **never** see the update — use `volatile`. `volatile` gives visibility, **not** atomicity: `volatileCount++` is still a race.

## 7.8 False sharing

Two hot fields written by different threads that share a 64-byte cache line will slow each other down ("false sharing"). Go has the same problem. Fixes:

- Give each thread its own accumulator and combine at the end (best).
- Pad hot fields (the JDK uses the internal `@Contended` annotation; libraries use padding fields).
- Use `LongAdder`, which pads its cells.

The example gives each thread its own counter slot and only changes the distance between slots:

```
per-thread slots   8 bytes apart:  2144 ms   <- same cache line, ping-pongs between cores
per-thread slots 128 bytes apart:   164 ms
```

Same work, 4–13x slower across runs, purely from memory layout.

## 7.9 Best practices summary

1. Use virtual threads for I/O-bound concurrency; one task per virtual thread; don't pool them.
2. Use a fixed pool of platform threads (≈ number of cores) for CPU-bound work.
3. Prefer message passing (`ArrayBlockingQueue`) and immutable records shared between threads.
4. Always use try-with-resources on executors so tasks are awaited (no leaked "goroutines").
5. Propagate or restore `InterruptedException`; check interruption in long loops.
6. On Java 25, `synchronized` is fine with virtual threads. (On Java 21, use `ReentrantLock` around blocking calls.)
7. Use `LongAdder` for hot counters, `ConcurrentHashMap` for shared maps.
8. Don't rely on `ThreadLocal` caches with virtual threads.
9. Avoid false sharing: per-thread state, combined at the end.
10. Use `ScopedValue` instead of `ThreadLocal` for request context.

---

Prev: [6. Lambdas and Streams](06-lambdas-and-streams.md) · Next: [8. JVM Memory and GC](08-jvm-memory-and-gc.md)
