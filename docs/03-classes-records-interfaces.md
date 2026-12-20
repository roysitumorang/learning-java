# 3. Classes, Records, Interfaces, Enums

> **Goal:** translate Go structs, methods, interfaces and embedding into idiomatic Java — and know what each costs in memory.

Example: [`examples/ch03/Types.java`](../examples/ch03/Types.java)

## 3.1 Struct → record (immutable data)

Go:

```go
type Point struct{ X, Y int }
```

Java 16+:

```java
record Point(int x, int y) {}
```

A `record` gives you, for free: a constructor, accessors `x()` and `y()`, `equals`, `hashCode`, and `toString`. Fields are `final`. Use records for DTOs, map keys, multiple return values, and messages between threads.

Validation goes in a **compact constructor**:

```java
record Range(int lo, int hi) {
    Range {
        if (lo > hi) throw new IllegalArgumentException("lo > hi");
    }
    int length() { return hi - lo; }     // methods are allowed
}
```

## 3.2 Struct → class (mutable state)

```java
public final class Counter {
    private long value;                 // zero-initialized, like Go

    public void increment() { value++; }
    public long value() { return value; }
}
```

- Methods are declared **inside** the class. There are no receiver declarations; `this` is the implicit receiver (always a "pointer receiver").
- Mark classes `final` unless designed for inheritance. It documents intent and helps the JIT.
- Constructors initialize state. Go's `NewCounter()` convention maps to either a constructor or a `static` factory method (`Counter.create()`), which can cache or return subtypes.

## 3.3 What an object costs in memory

Every Java object has a **header** (12 bytes on a typical 64-bit JVM with compressed pointers; 8 bytes with Java 25's `-XX:+UseCompactObjectHeaders`) plus fields, rounded up to 8 bytes.

| Value | Go size | Java size (typical) |
|-------|---------|---------------------|
| `int32` | 4 B | `int`: 4 B · `Integer`: **16 B** + 4 B reference |
| `struct{X, Y int32}` | 8 B | `record Point(int x, int y)`: **24 B** + reference |
| `[]Point` with 1M elements | 8 MB contiguous | `Point[]`: ~4 MB of references + 1M objects × 24 B = **~28 MB**, scattered |

> **Performance rule #2:** in Java, "an array of small objects" is an array of pointers. For large datasets, use **struct-of-arrays**: `int[] xs; int[] ys;` instead of `Point[]`. It is smaller, contiguous, and cache-friendly (Chapter 9).

## 3.4 Interfaces: nominal, not structural

Go satisfies interfaces implicitly. Java requires `implements`:

```java
interface Shape {
    double area();
    default String describe() { return "shape with area " + area(); } // default method
}

record Circle(double r) implements Shape {
    public double area() { return Math.PI * r * r; }
}
```

- Interfaces can have `default` and `static` methods.
- A **functional interface** has exactly one abstract method and can be implemented by a lambda (Chapter 6). Think `func(T) R` types.
- Keep interfaces small, like in Go. Accepting interfaces and returning concrete types is good advice in Java too.

### Performance note: call sites and megamorphism

The JIT inlines interface calls when a call site sees **one or two** concrete types (monomorphic/bimorphic). With three or more (megamorphic), it falls back to a virtual dispatch and loses inlining. In hot loops, avoid mixing many implementations through one interface call site.

## 3.5 Embedding → composition (and when to use inheritance)

Go embedding promotes methods. Java has `extends` (single inheritance), but **prefer composition**:

```java
final class Logger { void log(String m) { System.out.println(m); } }

final class Service {
    private final Logger logger;              // has-a, like an embedded field
    Service(Logger logger) { this.logger = logger; }
    void run() { logger.log("running"); }    // forward explicitly
}
```

Use `abstract class` only for genuine template-method designs where subclasses share code and state.

## 3.6 Sealed types: closed sum types

Go uses an interface plus a type switch for "one of these types". Java 17+ can make that **closed** and checked by the compiler:

```java
sealed interface Result<T> permits Ok, Err {}
record Ok<T>(T value) implements Result<T> {}
record Err<T>(String message) implements Result<T> {}

String render(Result<Integer> r) {
    return switch (r) {                  // no default needed: the compiler knows all cases
        case Ok<Integer>(Integer v) -> "ok " + v;   // record pattern (Java 21)
        case Err<Integer>(String m) -> "error " + m;
    };
}
```

## 3.7 Enums: much more than iota

```java
enum Status {
    ACTIVE(1), SUSPENDED(2);
    private final int code;
    Status(int code) { this.code = code; }
    int code() { return code; }
}
```

- Enums are singleton objects: compare with `==`, use in `switch`.
- `EnumMap` and `EnumSet` are array/bitmask-backed and far cheaper than `HashMap`/`HashSet`.
- **Gotcha:** `Status.values()` allocates a new array on *every* call. Cache it in a `static final` field if you call it in a hot path.

## 3.8 equals / hashCode contract

If you write a class (not a record) that is used as a map key, override **both** `equals` and `hashCode`. Records do this for you, which is one more reason to use them.

## 3.9 Nested classes

```java
class Outer {
    static class Nested { }   // no hidden reference to Outer. Prefer this.
    class Inner { }           // holds a hidden reference to Outer.this (memory leak risk)
}
```

Default to `static` nested classes.

## 3.10 Best practices summary

1. Use `record` for data; `final class` for stateful objects.
2. Make fields `private final` whenever possible. Immutability is free thread-safety.
3. Prefer composition over inheritance; prefer small interfaces.
4. Model closed alternatives with `sealed` + records + pattern-matching `switch`.
5. Use `EnumMap`/`EnumSet`; cache `values()`.
6. For millions of small elements, use parallel primitive arrays instead of object arrays.

---

Prev: [2. Syntax and Types](02-syntax-and-types.md) · Next: [4. Error Handling](04-error-handling.md)
