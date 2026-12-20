# 2. Syntax and Types

> **Goal:** read and write everyday Java, and understand *which* types cost an allocation.

Example: [`examples/ch02/Basics.java`](../examples/ch02/Basics.java)

## 2.1 Primitives vs references — the most important distinction

Java has exactly **8 primitive types**. Everything else is a **reference** to an object on the heap.

| Go | Java primitive | Size | Boxed wrapper (heap object!) |
|----|----------------|------|------------------------------|
| `bool` | `boolean` | JVM-defined | `Boolean` |
| `int8` | `byte` | 8 bit | `Byte` |
| `int16` | `short` | 16 bit | `Short` |
| `rune` (≈) | `char` (UTF-16 code unit, **unsigned**) | 16 bit | `Character` |
| `int32` | `int` | 32 bit | `Integer` |
| `int64` / `int` | `long` | 64 bit | `Long` |
| `float32` | `float` | 32 bit | `Float` |
| `float64` | `double` | 64 bit | `Double` |

Key differences from Go:

- **`int` is always 32-bit** in Java. Use `long` where Go code would use `int` for sizes/offsets that may exceed 2³¹.
- **No unsigned types** (except `char`). Use `Integer.toUnsignedString`, `Integer.divideUnsigned`, `Byte.toUnsignedInt(b)`, or `b & 0xFF` when you need unsigned semantics.
- **No pointers, no pointer arithmetic.** Every non-primitive variable *is* a reference (like a Go pointer that can be `null`).
- **No user-defined value types (yet).** A Go `struct` held by value has no direct equivalent; a Java object always lives on the heap (unless the JIT removes it — Chapter 8). Project Valhalla will add value classes in a future release.

> **Performance rule #1:** primitives are free; boxed types (`Integer`, `Long`, …) are heap objects. `List<Integer>` stores *pointers to objects*, not ints. In hot paths prefer `int[]` / `long[]`.

## 2.2 Variables

```java
int count = 0;                 // explicit type
var name = "gopher";           // local type inference (like :=), locals only
final long limit = 1_000_000;  // final ≈ cannot be reassigned (not deep immutability)
```

- There are **no zero values for local variables**: the compiler rejects reading an unassigned local. Fields and array elements *do* get zero values (`0`, `false`, `null`).
- No multiple assignment (`a, b = b, a`) and no multiple return values. Return a `record` instead (Chapter 3).
- Constants: `static final int MAX = 10;` (compile-time constant if initialized with a literal).

## 2.3 Strings

```java
String s = "héllo";
int n = s.length();            // number of UTF-16 code units, NOT bytes (Go's len() is bytes)
char c = s.charAt(1);          // 'é'
byte[] utf8 = s.getBytes(StandardCharsets.UTF_8);
boolean same = s.equals("héllo");   // ALWAYS use equals(), never == for content
```

- Strings are **immutable** (same as Go).
- `==` compares **references**, not content. This is the #1 Java bug for newcomers.
- Concatenation with `+` in a loop creates garbage. Use `StringBuilder` (≈ `strings.Builder`) and **reuse** it (Chapter 9).
- Text blocks (multi-line, like Go raw strings but with indentation stripping):

```java
String json = """
    {"name": "gopher", "age": 13}
    """;
```

## 2.4 Arrays and "slices"

Java arrays are fixed-size, heap-allocated, bounds-checked, and know their length.

```java
int[] a = new int[4];          // zeroed, like make([]int, 4)
int[] b = {1, 2, 3};
int len = b.length;            // field, not a method
int[] c = Arrays.copyOfRange(b, 0, 2);   // COPIES (Go slicing shares memory!)
```

There is **no slicing that shares memory** for arrays. The idiomatic replacements:

- Pass `(array, offset, length)` triples — the JDK itself does this everywhere (`OutputStream.write(byte[], int, int)`). Zero allocation.
- `ByteBuffer.wrap(arr, off, len)` / `buffer.slice()` for byte data (shares memory).
- `list.subList(from, to)` returns a *view* for `List`s.
- `ArrayList<T>` is the equivalent of an `append`-grown slice of references.

## 2.5 Control flow

```java
if (x > 0) { ... } else if (x < 0) { ... } else { ... }   // parentheses required

for (int i = 0; i < n; i++) { ... }          // classic for
for (String s : list) { ... }                // ≈ for _, s := range list
while (cond) { ... }                         // ≈ for cond { }
do { ... } while (cond);

outer:                                        // labels work like Go's
for (...) { for (...) { if (done) break outer; } }
```

### Switch expressions (Java 14+) — closer to Go's switch

```java
String kind = switch (day) {
    case SATURDAY, SUNDAY -> "weekend";       // no fallthrough with ->
    default -> "weekday";
};
```

Old-style `case X:` *does* fall through like C. Always prefer the arrow form.

### Pattern matching (Java 21)

```java
static String describe(Object o) {
    return switch (o) {
        case Integer i when i > 100 -> "big int " + i;
        case Integer i              -> "int " + i;
        case String s               -> "string of length " + s.length();
        case null                   -> "null!";
        default                     -> "something else";
    };
}
```

This is Java's version of a Go **type switch** (`switch v := o.(type)`).

## 2.6 Operators and numeric gotchas

- Integer overflow **wraps silently** (same as Go). Use `Math.addExact`, `Math.multiplyExact` to throw on overflow.
- Integer division by zero throws `ArithmeticException` (Go panics).
- `>>` is arithmetic shift, `>>>` is logical (unsigned) shift.
- Mixed arithmetic is **implicitly widened** (`int + long → long`) — Go would refuse to compile. Narrowing needs a cast: `(int) someLong`.
- `byte` is signed: `(byte) 0xFF == -1`. Use `b & 0xFF` to read it as 0..255.

## 2.7 Methods (functions)

```java
static int add(int a, int b) { return a + b; }

// Overloading (Go doesn't have it):
static long add(long a, long b) { return a + b; }

// Varargs (≈ ...int) — WARNING: allocates an array on every call
static int sum(int... xs) { int s = 0; for (int x : xs) s += x; return s; }
```

- Parameters are **always passed by value**. For objects, the value is the reference (same as passing a Go pointer).
- No default parameters and no named results. Use overloading or a builder.

## 2.8 Best practices summary

1. Prefer primitives (`int`, `long`, `double`) and primitive arrays in data-heavy code.
2. Compare strings and objects with `.equals()`, never `==`.
3. Use `var` for locals when the type is obvious from the right-hand side.
4. Use `long` for sizes, counters, and timestamps that can exceed 2 billion.
5. Avoid varargs and string `+` inside hot loops.
6. Use switch expressions and pattern matching instead of `if/else instanceof` chains.

---

Prev: [1. Getting Started](01-getting-started.md) · Next: [3. Classes, Records, Interfaces](03-classes-records-interfaces.md)
