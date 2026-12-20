import module java.base;      // JEP 511 (Java 25): imports every exported package of the module
import module java.net.http;  // ...like a Go import of a whole module, instead of class by class

/**
 * Run: java examples/ch12/ModuleImports.java
 */
public class ModuleImports {
    public static void main(String[] args) {
        // java.util, java.time, java.util.stream, java.nio.file ... all available without separate imports
        Map<String, Duration> timeouts = new TreeMap<>(Map.of("connect", Duration.ofSeconds(2), "read", Duration.ofSeconds(5)));
        Path tmp = Path.of(System.getProperty("java.io.tmpdir"));
        HttpClient client = HttpClient.newBuilder().connectTimeout(timeouts.get("connect")).build();
        System.out.println("timeouts=" + timeouts + " tmp=" + tmp + " http=" + client.version());
        // Ambiguity rule: if two imported modules export the same simple name (e.g. java.util.List and
        // java.awt.List), add a single-type import (`import java.util.List;`) to resolve it.
    }
}
