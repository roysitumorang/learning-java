// JEP 512 (Java 25): compact source files and instance main methods.
// No class declaration, no `static`, no `String[] args`, and java.base is imported automatically.
// Run: java examples/ch12/CompactSource.java

void main() {
    IO.println("Hello from a compact source file");           // java.lang.IO: println/print/readln
    List<String> langs = List.of("Go", "Java");                // java.util is auto-imported (module java.base)
    for (var l : langs) IO.println(greet(l));
    IO.println("records and helper methods work too: " + new Pair(1, 2));
}

String greet(String who) {                                     // instance method, no `static`
    return "hello, " + who;
}

record Pair(int a, int b) {}
