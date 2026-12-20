# 6. Lambdas, Functional Interfaces, and Streams

> **Goal:** use closures and streams for clarity, and know exactly when they allocate.

Example: [`examples/ch06/Functional.java`](../examples/ch06/Functional.java)

## 6.1 Function values

Go has function types: `func(int) int`. Java has **functional interfaces** — any interface with a single abstract method.

| Go | Java (`java.util.function`) |
|----|-----------------------------|
| `func()` | `Runnable` |
| `func() T` | `Supplier<T>` |
| `func(T)` | `Consumer<T>` |
| `func(T) R` | `Function<T, R>` |
| `func(T) bool` | `Predicate<T>` |
| `func(T, U) R` | `BiFunction<T, U, R>` |
| `func(int) int` | `IntUnaryOperator` (primitive — no boxing) |
| `func(int, int) int` | `IntBinaryOperator` |
| `func(T) int` | `ToIntFunction<T>` |

```java
IntUnaryOperator square = x -> x * x;
Function<String, Integer> len = String::length;          // method reference
BiFunction<Integer, Integer, Integer> add = Integer::sum; // boxes! prefer IntBinaryOperator
```

> **Rule:** whenever a primitive specialization exists (`IntFunction`, `ToLongFunction`, `IntPredicate`, `DoubleUnaryOperator`…), use it. `Function<Integer, Integer>` boxes on every call unless the JIT manages to remove it.

Captured variables must be **effectively final** (Go lets you mutate captured variables; Java doesn't). To accumulate, use a local array or an `AtomicLong`, or better, a plain loop.

## 6.2 When does a lambda allocate?

| Lambda | Allocation |
|--------|------------|
| Non-capturing: `x -> x * 2`, `String::length` | **None.** A single instance is created once and reused |
| Capturing: `x -> x * factor` | **A new object each time the lambda expression is evaluated** (escape analysis may remove it if everything inlines) |
| Bound method ref: `this::handle`, `list::add` | Allocates (captures the receiver) |

Hot-path tip: hoist capturing lambdas out of loops, or store them in a field:

```java
// Bad: allocates a new Predicate per iteration
for (Order o : orders) { if (matches(o, x -> x.price() > limit)) ... }

// Good: allocate once
Predicate<Order> expensive = x -> x.price() > limit;
for (Order o : orders) { if (matches(o, expensive)) ... }
```

## 6.3 Streams

Streams are lazy pipelines, roughly a typed version of chaining `filter`/`map` helpers with Go 1.23 iterators.

```java
List<String> names = users.stream()
        .filter(u -> u.age() >= 18)
        .map(User::name)
        .sorted()
        .toList();                         // Java 16+

Map<String, Long> byCountry = users.stream()
        .collect(Collectors.groupingBy(User::country, Collectors.counting()));

int total = orders.stream().mapToInt(Order::quantity).sum();   // IntStream: no boxing
```

Primitive streams: `IntStream`, `LongStream`, `DoubleStream`. `IntStream.range(0, n)` replaces `for i := 0; i < n; i++` when you want a pipeline.

### Streams and performance

Streams are excellent for business logic and readability. For **hot inner loops**, they have costs:

- Each pipeline allocates several objects (the stream stages, spliterator, lambdas, collector state).
- Using `Stream<Integer>` instead of `IntStream` boxes every element.
- Collectors such as `groupingBy` create maps, lists, and boxed values.
- Debugging and profiling are harder (deep stack traces).

The example computes the sum of squares of even numbers over 100,000 ints three ways (JDK 21, after warm-up):

```
for loop        : 0 bytes allocated
IntStream       : 344 bytes allocated          <- constant pipeline overhead
Stream<Integer> : 2,400,048 bytes allocated    <- ~48 B per surviving element (boxed Long + reduce)
```

> **Guidance:** use streams in code that runs per request; use plain loops over arrays in code that runs per element of a large dataset, per packet, or per message in a tight loop.

### Parallel streams

`.parallel()` runs on the shared `ForkJoinPool.commonPool()`. It only helps for large, CPU-bound, easily splittable work (arrays, `ArrayList`, `IntStream.range`), and it can starve other users of the common pool. Don't sprinkle it on I/O-bound code. Measure first.

## 6.4 Optional chaining

```java
String city = findUser(id)
        .map(User::address)
        .map(Address::city)
        .orElse("unknown");
```

Readable, but each step may allocate an `Optional`. Fine for request-level code; avoid it inside tight loops.

## 6.5 Best practices summary

1. Use primitive functional interfaces (`IntPredicate`, `ToLongFunction`) to avoid boxing.
2. Prefer non-capturing lambdas and method references; hoist capturing lambdas out of loops.
3. Use streams for clarity in non-hot code; use `IntStream/LongStream/DoubleStream` for numbers.
4. Use plain `for` loops over arrays in performance-critical inner loops.
5. Don't use `.parallel()` without measuring, and never for blocking I/O.
6. Prefer `toList()` (unmodifiable) over `collect(Collectors.toList())`.

---

Prev: [5. Generics and Collections](05-generics-and-collections.md) · Next: [7. Concurrency](07-concurrency.md)
