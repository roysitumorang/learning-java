import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * JEP 456 (Java 22): unnamed variables and patterns with `_` — Go's blank identifier.
 * Run: java examples/ch12/UnnamedVariables.java
 */
public class UnnamedVariables {

    sealed interface Shape permits Circle, Square, Rect {}
    record Circle(double r) implements Shape {}
    record Square(double side) implements Shape {}
    record Rect(double w, double h) implements Shape {}

    record Point(int x, int y) {}
    record Line(Point from, Point to) {}

    public static void main(String[] args) {
        // for _ := range items
        List<String> items = List.of("a", "b", "c");
        int count = 0;
        for (var _ : items) count++;
        System.out.println("count=" + count);

        // _, err := strconv.Atoi(s)  ->  catch parameter you don't use
        try {
            Integer.parseInt("x");
        } catch (NumberFormatException _) {
            System.out.println("not a number (exception ignored with _)");
        }

        // unused lambda parameters
        Map<String, Integer> m = Map.of("k", 1);
        AtomicInteger calls = new AtomicInteger();
        m.forEach((_, _) -> calls.incrementAndGet());
        System.out.println("forEach calls=" + calls);

        // unnamed patterns: match structure, ignore components
        Line l = new Line(new Point(0, 0), new Point(3, 4));
        if (l instanceof Line(Point(var x1, _), Point(var x2, _))) {
            System.out.println("horizontal extent=" + (x2 - x1));
        }

        // several cases in one arm when you don't need the bindings
        for (Shape s : List.of(new Circle(1), new Square(2), new Rect(2, 3))) {
            String kind = switch (s) {
                case Circle _ -> "round";
                case Square _, Rect _ -> "angular";
            };
            System.out.println(s + " is " + kind);
        }
    }
}
