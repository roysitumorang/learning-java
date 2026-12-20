// javac-flags: --enable-preview --release 25
/**
 * JEP 507 (Java 25, third PREVIEW): primitive types in patterns, instanceof and switch.
 * Run: java --enable-preview examples/ch12/preview/PrimitivePatterns.java
 */
public class PrimitivePatterns {

    record Measurement(String name, double value) {}

    public static void main(String[] args) {
        for (int code : new int[] {200, 404, 503, 999}) System.out.println(code + " -> " + status(code));

        // instanceof with primitives = checked, lossless narrowing (no silent truncation)
        long[] values = {42, 3_000_000_000L};
        for (long v : values) {
            if (v instanceof int i) System.out.println(v + " fits in int: " + i);
            else System.out.println(v + " does NOT fit in int");
        }
        double d = 2.5;
        System.out.println("2.5 instanceof int? " + (d instanceof int));

        // primitive patterns inside record patterns
        for (var m : new Measurement[] {new Measurement("cpu", 0.93), new Measurement("mem", 12.0)}) {
            String s = switch (m) {
                case Measurement(String n, double v) when v < 1.0 -> n + " ratio " + (int) (v * 100) + "%";
                case Measurement(String n, double v) -> n + " absolute " + v;
            };
            System.out.println(s);
        }
    }

    static String status(int code) {
        return switch (code) {
            case 200 -> "ok";
            case int c when c >= 400 && c < 500 -> "client error " + c;
            case int c when c >= 500 && c < 600 -> "server error " + c;
            case int c -> "unknown " + c;
        };
    }
}
