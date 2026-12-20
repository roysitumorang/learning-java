# 5. Generics and Collections

> **Goal:** use the collections framework like Go slices and maps — without drowning in boxing and resizing garbage.

Example: [`examples/ch05/CollectionsDemo.java`](../examples/ch05/CollectionsDemo.java)

## 5.1 Generics in one page

```java
// Generic method (≈ func Max[T cmp.Ordered](a, b T) T)
static <T extends Comparable<T>> T max(T a, T b) {
    return a.compareTo(b) >= 0 ? a : b;
}

// Generic type
final class Box<T> {
    private T value;
    void set(T v) { value = v; }
    T get() { return value; }
}
```

Differences from Go generics:

| Go | Java |
|----|------|
| Type parameters can be any type, including `int` | **Only reference types.** `List<int>` is illegal; you get `List<Integer>` (boxed) |
| Implementation uses GC-shape stenciling | **Type erasure**: one compiled body, `T` becomes `Object` at runtime |
| Constraints: `interface{ ~int \| ~float64 }` | Bounds: `<T extends Number & Comparable<T>>` |
| No variance annotations | Use-site wildcards: `List<? extends Number>` (read), `List<? super Integer>` (write) |

Consequences of erasure:

- You can't do `new T()` or `new T[n]`; pass a `Class<T>` or a factory (`Supplier<T>`) instead.
- **Every `T` value is a heap reference.** A generic container of numbers is a container of boxed objects.

Wildcard rule of thumb, **PECS**: *Producer `extends`, Consumer `super`*.

```java
static double sum(Collection<? extends Number> xs) { ... }      // reads Numbers
static void fill(List<? super Integer> out) { out.add(42); }      // writes Integers
```

## 5.2 Go → Java collection map

| Go | Java | Notes |
|----|------|-------|
| `[]T` (growable) | `ArrayList<T>` | Backed by `Object[]`; grows ×1.5 |
| `[]int` (fixed) | `int[]` | Use primitives for numbers |
| `map[K]V` | `HashMap<K, V>` | Unordered, like Go |
| ordered map | `LinkedHashMap` (insertion order), `TreeMap` (sorted) | |
| `map[K]struct{}` (set) | `HashSet<K>` | Internally a `HashMap` — heavy |
| `container/list` | `ArrayDeque<T>` (not `LinkedList`) | `ArrayDeque` is a ring buffer: stack + queue |
| `container/heap` | `PriorityQueue<T>` | |
| `sync.Map` | `ConcurrentHashMap<K, V>` | Use this for concurrent maps |
| buffered channel | `ArrayBlockingQueue<T>` | Chapter 7 |

Immutable literals:

```java
var xs = List.of(1, 2, 3);                 // unmodifiable
var m  = Map.of("a", 1, "b", 2);           // unmodifiable, no nulls
var copy = List.copyOf(mutableList);       // defensive, unmodifiable copy
```

Java 21 added **sequenced collections**: `list.getFirst()`, `list.getLast()`, `list.reversed()`.

## 5.3 Iteration

```java
for (String s : list) { ... }               // uses an Iterator (may allocate one)
for (int i = 0; i < list.size(); i++) { list.get(i); }   // index loop: no iterator
for (var e : map.entrySet()) { e.getKey(); e.getValue(); }  // ≈ for k, v := range m
map.forEach((k, v) -> ...);                 // no Entry objects for HashMap
```

Modifying a collection while iterating with a for-each throws `ConcurrentModificationException`. Use `iterator.remove()` or `list.removeIf(...)`.

## 5.4 Map idioms that save lookups and allocations

```java
counts.merge(word, 1, Integer::sum);                          // count
index.computeIfAbsent(key, k -> new ArrayList<>()).add(v);    // multimap
int n = counts.getOrDefault(word, 0);                         // read with default
```

`merge`/`computeIfAbsent` do one hash lookup instead of `get` + `put`. Note `computeIfAbsent(key, k -> new ArrayList<>())` uses a **non-capturing** lambda, which is a singleton: no allocation per call (Chapter 6).

## 5.5 Performance: the hidden costs

### Boxing

`Map<Integer, Integer>` with 1M entries holds ~1M `HashMap.Node` objects (32 B each) plus up to 2M boxed `Integer`s (16 B each) plus the table. That's ~60–80 MB for what Go stores in ~16 MB. (The JVM caches `Integer` values only for -128..127.)

Solutions, in order of preference:

1. **Primitive arrays** if keys are dense small ints: `int[] counts = new int[maxKey + 1]`.
2. **Primitive collection libraries** — [fastutil](https://fastutil.di.unimi.it/), [Eclipse Collections](https://eclipse.dev/collections/), [HPPC](https://github.com/carrotsearch/hppc), [Agrona](https://github.com/real-logic/agrona) — give you `Int2IntOpenHashMap`, `LongArrayList`, etc., with no boxing and open addressing (Go-like layout).
3. Write a tiny specialized structure yourself. The example contains a 40-line `IntIntMap` with open addressing that allocates **zero** bytes per `put`/`get` once sized.

Measured by the example on JDK 21 (200,000 distinct keys):

```
HashMap<Integer,Integer>: 13,794,544 bytes allocated (69.0 B/entry)
IntIntMap (presized)    :  4,194,336 bytes allocated (21.0 B/entry)   <- just the two int[] tables, allocated once
1000 rounds of clear()+refill allocated 0 bytes
```

### Presizing

Like `make([]T, 0, n)` / `make(map[K]V, n)`:

```java
new ArrayList<>(expectedSize);
HashMap.newHashMap(expectedSize);   // Java 19+: accounts for the 0.75 load factor
// Before 19: new HashMap<>((int) (expected / 0.75f) + 1)
```

Every resize copies the backing array and leaves the old one as garbage.

### Reuse instead of re-create

`list.clear()` keeps the backing array — exactly like Go's `s = s[:0]`. In a loop that rebuilds a list each iteration, allocate it once outside and `clear()` it.

### `LinkedList` and `Stack`: don't

`LinkedList` allocates a node per element and has terrible cache locality. `Stack` and `Vector` are legacy synchronized classes. Use `ArrayDeque`.

## 5.6 Sorting and comparing

```java
Arrays.sort(intArray);                                   // primitives: dual-pivot quicksort, no allocation
list.sort(Comparator.comparingInt(User::age)
                    .thenComparing(User::name));          // objects: TimSort (stable)
```

`comparingInt` avoids boxing the key; `comparing(User::age)` would box every comparison.

## 5.7 Best practices summary

1. Declare by interface (`List<T> xs = new ArrayList<>()`), but choose the implementation deliberately.
2. Presize collections when you know (or can estimate) the size.
3. Reuse collections with `clear()` in loops.
4. Avoid boxed collections for large numeric data: use primitive arrays or a primitive-collection library.
5. Use `ArrayDeque`, never `LinkedList`/`Stack`.
6. Use `merge`, `computeIfAbsent`, `getOrDefault` to minimize lookups.
7. Use `comparingInt/Long/Double` to avoid boxing in comparators.
8. Return immutable collections (`List.copyOf`) from APIs.

---

Prev: [4. Error Handling](04-error-handling.md) · Next: [6. Lambdas and Streams](06-lambdas-and-streams.md)
