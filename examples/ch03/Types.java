import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Chapter 3: records, classes, interfaces, sealed types, enums.
 * Run: java examples/ch03/Types.java
 */
public class Types {

    // --- records: Go structs with equals/hashCode/toString for free ------------
    record Point(int x, int y) {}

    record Range(int lo, int hi) {
        Range { // compact constructor = validation
            if (lo > hi) throw new IllegalArgumentException("lo > hi: " + lo + " > " + hi);
        }
        int length() { return hi - lo; }
    }

    /** Multiple return values: return a small record. */
    record MinMax(int min, int max) {}

    static MinMax minMax(int[] xs) {
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int x : xs) {
            if (x < min) min = x;
            if (x > max) max = x;
        }
        return new MinMax(min, max);
    }

    // --- mutable class ----------------------------------------------------------
    static final class Counter {
        private long value;
        void increment() { value++; }
        long value() { return value; }
    }

    // --- interfaces -------------------------------------------------------------
    interface Shape {
        double area();
        default String describe() { return getClass().getSimpleName() + " area=" + String.format("%.2f", area()); }
    }
    record Circle(double r) implements Shape {
        public double area() { return Math.PI * r * r; }
    }
    record Rect(double w, double h) implements Shape {
        public double area() { return w * h; }
    }

    // --- composition instead of embedding -----------------------------------------
    static final class Logger {
        private final String prefix;
        Logger(String prefix) { this.prefix = prefix; }
        void log(String msg) { System.out.println(prefix + msg); }
    }
    static final class Service {
        private final Logger logger;
        Service(Logger logger) { this.logger = logger; }
        void run() { logger.log("service running"); }
    }

    // --- sealed sum type ----------------------------------------------------------
    sealed interface Result<T> permits Ok, Err {}
    record Ok<T>(T value) implements Result<T> {}
    record Err<T>(String message) implements Result<T> {}

    static Result<Integer> parse(String s) {
        try {
            return new Ok<>(Integer.parseInt(s));
        } catch (NumberFormatException e) {
            return new Err<>("not a number: " + s);
        }
    }

    static String render(Result<Integer> r) {
        return switch (r) { // exhaustive: no default required
            case Ok<Integer>(Integer v) -> "ok " + v;
            case Err<Integer>(String m) -> "error " + m;
        };
    }

    // --- enums ----------------------------------------------------------------------
    enum Status {
        ACTIVE(1), SUSPENDED(2), CLOSED(3);
        private static final Status[] VALUES = values(); // cache: values() clones each call
        private final int code;
        Status(int code) { this.code = code; }
        int code() { return code; }
        static Status fromCode(int code) {
            for (Status s : VALUES) if (s.code == code) return s;
            throw new IllegalArgumentException("unknown code " + code);
        }
    }

    public static void main(String[] args) {
        Point p1 = new Point(1, 2), p2 = new Point(1, 2);
        System.out.println(p1 + " equals " + p2 + " -> " + p1.equals(p2));

        Map<Point, String> grid = new HashMap<>();
        grid.put(p1, "treasure");
        System.out.println("lookup by equal key: " + grid.get(p2));

        System.out.println("range length: " + new Range(3, 10).length());
        try {
            new Range(10, 3);
        } catch (IllegalArgumentException e) {
            System.out.println("validation: " + e.getMessage());
        }

        MinMax mm = minMax(new int[] {4, -2, 9, 7});
        System.out.println("min=" + mm.min() + " max=" + mm.max());

        Counter c = new Counter();
        for (int i = 0; i < 5; i++) c.increment();
        System.out.println("counter=" + c.value());

        List<Shape> shapes = List.of(new Circle(1), new Rect(2, 3));
        for (Shape s : shapes) System.out.println(s.describe());

        new Service(new Logger("[svc] ")).run();

        for (String in : new String[] {"42", "x"}) System.out.println(render(parse(in)));

        Map<Status, Integer> counts = new EnumMap<>(Status.class);
        counts.merge(Status.ACTIVE, 1, Integer::sum);
        counts.merge(Status.ACTIVE, 1, Integer::sum);
        counts.merge(Status.CLOSED, 1, Integer::sum);
        System.out.println("enum map: " + counts + ", fromCode(2)=" + Status.fromCode(2));
    }
}
