import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Chapter 2: syntax and types.
 * Run: java examples/ch02/Basics.java
 */
public class Basics {

    enum Day { MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY }

    public static void main(String[] args) {
        // --- primitives vs boxed -------------------------------------------
        int a = 1_000;
        int b = 1_000;
        Integer boxedA = a;   // autoboxing: may allocate a new Integer object
        Integer boxedB = b;
        System.out.println("primitive ==      : " + (a == b));            // true
        System.out.println("boxed ==          : " + (boxedA == boxedB));  // false! two objects
        System.out.println("boxed equals()    : " + boxedA.equals(boxedB)); // true

        // --- unsigned handling ---------------------------------------------
        byte raw = (byte) 0xFF;
        System.out.println("signed byte       : " + raw);                   // -1
        System.out.println("as unsigned       : " + Byte.toUnsignedInt(raw)); // 255
        int big = -1;
        System.out.println("uint32 view of -1 : " + Integer.toUnsignedString(big)); // 4294967295

        // --- overflow ---------------------------------------------------------
        int max = Integer.MAX_VALUE;
        System.out.println("wraps silently    : " + (max + 1));
        try {
            Math.addExact(max, 1);
        } catch (ArithmeticException e) {
            System.out.println("addExact throws   : " + e.getMessage());
        }

        // --- strings ------------------------------------------------------------
        String s = "héllo";
        System.out.println("length (UTF-16)   : " + s.length());
        System.out.println("UTF-8 bytes       : " + s.getBytes(StandardCharsets.UTF_8).length);
        String t = new String("héllo");
        System.out.println("s == t            : " + (s == t));      // false: different objects
        System.out.println("s.equals(t)       : " + s.equals(t));   // true

        String json = """
            {"name": "gopher", "age": 13}
            """;
        System.out.print("text block        : " + json);

        // --- arrays --------------------------------------------------------------
        int[] arr = {5, 3, 1, 4, 2};
        int[] copy = Arrays.copyOfRange(arr, 0, 3); // copies, unlike a Go slice
        copy[0] = 99;
        System.out.println("original unchanged: " + Arrays.toString(arr));
        Arrays.sort(arr);
        System.out.println("sorted            : " + Arrays.toString(arr));
        System.out.println("sum(arr, 1, 3)    : " + sum(arr, 1, 3));

        // --- switch expressions & pattern matching ----------------------------
        for (Day d : new Day[] {Day.MONDAY, Day.SUNDAY}) {
            String kind = switch (d) {
                case SATURDAY, SUNDAY -> "weekend";
                default -> "weekday";
            };
            System.out.println(d + " is a " + kind);
        }
        Object[] things = {42, 500, "gopher", 3.14, null};
        for (Object o : things) {
            System.out.println("describe(" + o + ") = " + describe(o));
        }

        // --- labeled break, like Go ------------------------------------------
        outer:
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (i * j == 2) {
                    System.out.println("found i=" + i + " j=" + j);
                    break outer;
                }
            }
        }
    }

    /** Go-style "slice" access without allocation: pass (array, offset, length). */
    static int sum(int[] data, int offset, int length) {
        int total = 0;
        for (int i = offset; i < offset + length; i++) {
            total += data[i];
        }
        return total;
    }

    /** Java's equivalent of a Go type switch. */
    static String describe(Object o) {
        return switch (o) {
            case Integer i when i > 100 -> "big int " + i;
            case Integer i -> "int " + i;
            case String str -> "string of length " + str.length();
            case null -> "null!";
            default -> "something else: " + o.getClass().getSimpleName();
        };
    }
}
