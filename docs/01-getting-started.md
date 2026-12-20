# 1. Getting Started: Java for Go Developers

> **Goal:** set up a JDK, run your first program, and map the Go toolchain you already know onto the Java world.

## 1.1 The mental model shift

| Go | Java |
|----|------|
| Compiles ahead-of-time to a native binary | Compiles to **bytecode** (`.class`), which the **JVM** interprets and then **JIT-compiles** to native code at runtime |
| Fast startup, steady performance from the first request | Slower startup, then *gets faster* as the JIT optimizes hot code ("warm-up") |
| One GC, tuned by `GOGC` / `GOMEMLIMIT` | Several GCs to choose from (G1, ZGC, Parallel, Serial, Epsilon) |
| Structural typing (interfaces satisfied implicitly) | Nominal typing (`implements` is explicit) |
| Errors are values | Errors are exceptions (mostly) |
| Goroutines | Virtual threads (Java 21+, no pinning since 24) |
| `go build`, `go test`, `go mod` | `javac`, plus a build tool: **Maven** or **Gradle** |

The single most important performance fact: **the JVM is an adaptive optimizing runtime**. Code you measure in the first second of a process is not the code that runs in production. Chapter 10 shows how to benchmark correctly.

## 1.2 Install a JDK

Use an LTS release. This tutorial targets **Java 25**, the latest LTS (September 2025). Everything in chapters 1–11 also works on Java 21 unless noted; [Chapter 12](12-whats-new-java-22-to-25.md) covers every feature added after Java 21.

```bash
# macOS
brew install openjdk@25
# Ubuntu / Debian
sudo apt install openjdk-25-jdk
# Any OS: SDKMAN! (similar to gvm / asdf)
curl -s "https://get.sdkman.io" | bash
sdk install java 25-tem

java -version
```

## 1.3 Hello, World

Go:

```go
package main

import "fmt"

func main() {
    fmt.Println("Hello, World")
}
```

Java ([`examples/ch01/Hello.java`](../examples/ch01/Hello.java)):

```java
public class Hello {
    public static void main(String[] args) {
        System.out.println("Hello, World");
    }
}
```

Run it directly from source, like `go run`:

```bash
java examples/ch01/Hello.java
```

Or compile and run explicitly, like `go build`:

```bash
javac -d out examples/ch01/Hello.java   # produces out/Hello.class
java -cp out Hello
```

Things to notice:

- Everything lives inside a **class**. There are no free functions. `static` methods are the closest thing to Go's package-level functions.
- `public static void main(String[] args)` is the entry point. `args` does **not** include the program name (unlike `os.Args`).
- Since Java 25 a script-style file is also a valid program — no class, no `static`, and `java.base` imported automatically ([Chapter 12](12-whats-new-java-22-to-25.md#compact-source-files-and-instance-main-jep-512)):

  ```java
  void main() {
      IO.println("Hello, World");
  }
  ```

  Most examples use the classic form because that's what you'll read in real codebases.
- Since Java 22, `java Main.java` also compiles other source files in the same directory on demand, so small multi-file programs run without a build tool, like `go run .`.

## 1.4 Packages and visibility

| Go | Java |
|----|------|
| `package user` (directory = package) | `package com.example.user;` (directory must match: `com/example/user/`) |
| Capitalized = exported | Explicit modifiers: `public`, `protected`, (package-private = no modifier), `private` |
| `import "github.com/x/y"` | `import com.x.y.ClassName;` (imports a *type*, not a package) |
| One module per `go.mod` | One artifact per `pom.xml` / `build.gradle`; optional JPMS `module-info.java` |

Java's **package-private** (no modifier) is the closest thing to Go's lowercase identifiers: visible inside the same package only.

## 1.5 Project layout and build tools

The de facto layout (used by Maven and Gradle):

```
my-app/
├── pom.xml                      # ≈ go.mod + Makefile
└── src/
    ├── main/java/com/example/   # production code
    │   └── App.java
    └── test/java/com/example/   # tests (≈ *_test.go, but in a separate tree)
        └── AppTest.java
```

| Go command | Maven | Gradle |
|------------|-------|--------|
| `go build` | `mvn package` | `gradle build` |
| `go test ./...` | `mvn test` | `gradle test` |
| `go run .` | `mvn exec:java` | `gradle run` |
| `go mod tidy` | dependencies in `pom.xml` | dependencies in `build.gradle(.kts)` |
| `go vet` / `staticcheck` | Error Prone, SpotBugs, PMD | same plugins |
| `gofmt` | `google-java-format`, Spotless | same |

Dependencies come from **Maven Central** (roughly the equivalent of `proxy.golang.org`). See [`benchmarks/pom.xml`](../benchmarks/pom.xml) for a real Maven file.

## 1.6 Running the examples in this repository

Every example under `examples/` is a single self-contained file:

```bash
java examples/ch02/Basics.java
```

To compile everything at once and catch errors:

```bash
./scripts/compile-all.sh
```

## 1.7 Useful JVM flags to know on day one

```bash
java -Xms512m -Xmx512m ...        # initial / max heap (≈ GOMEMLIMIT, but a hard cap)
java -XX:+UseZGC ...              # low-latency GC
java -Xlog:gc ...                 # print every GC event (≈ GODEBUG=gctrace=1)
java -XX:+PrintFlagsFinal -version | grep -i gc   # inspect defaults
```

**Best practice:** in containers, prefer `-XX:MaxRAMPercentage=75` over a fixed `-Xmx`, so the heap follows the container memory limit.

---

Next: [2. Syntax and Types](02-syntax-and-types.md)
