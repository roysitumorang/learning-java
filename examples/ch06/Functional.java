import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Chapter 6: lambdas and streams, with allocation measurements.
 * Run: java examples/ch06/Functional.java
 */
public class Functional {

    static final com.sun.management.ThreadMXBean MX =
            (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();

    static long allocated() { return MX.getCurrentThreadAllocatedBytes(); }

    record User(String name, int age, String country) {}

    public static void main(String[] args) {
        // --- function values ----------------------------------------------------
        IntUnaryOperator square = x -> x * x;
        IntBinaryOperator add = Integer::sum;
        IntPredicate even = x -> (x & 1) == 0;
        System.out.println("square(7)=" + square.applyAsInt(7) + " add(2,3)=" + add.applyAsInt(2, 3)
                + " even(4)=" + even.test(4));

        // Non-capturing lambdas are singletons; capturing ones are new objects.
        System.out.println("non-capturing same instance: " + (nonCapturing() == nonCapturing()));
        System.out.println("capturing same instance    : " + (capturing(2) == capturing(2)));

        // --- streams for business logic ---------------------------------------------
        List<User> users = List.of(
                new User("ana", 34, "ID"), new User("budi", 17, "ID"),
                new User("chen", 25, "SG"), new User("dewi", 41, "ID"));

        List<String> adults = users.stream()
                .filter(u -> u.age() >= 18)
                .map(User::name)
                .sorted()
                .toList();
        Map<String, Long> byCountry = users.stream()
                .collect(Collectors.groupingBy(User::country, Collectors.counting()));
        double avgAge = users.stream().mapToInt(User::age).average().orElse(0);
        System.out.println("adults=" + adults + " byCountry=" + byCountry + " avgAge=" + avgAge);

        // --- loop vs IntStream vs Stream<Integer> ----------------------------------------
        int n = 100_000;
        int[] data = IntStream.range(0, n).toArray();
        List<Integer> boxed = new ArrayList<>(n);
        for (int x : data) boxed.add(x);

        for (int i = 0; i < 2_000; i++) { // warm up
            loopSum(data);
            intStreamSum(data);
            boxedStreamSum(boxed);
        }

        long t0 = allocated();
        long s1 = loopSum(data);
        long t1 = allocated();
        long s2 = intStreamSum(data);
        long t2 = allocated();
        long s3 = boxedStreamSum(boxed);
        long t3 = allocated();
        System.out.printf("for loop        : sum=%d  %,d bytes allocated%n", s1, t1 - t0);
        System.out.printf("IntStream       : sum=%d  %,d bytes allocated%n", s2, t2 - t1);
        System.out.printf("Stream<Integer> : sum=%d  %,d bytes allocated%n", s3, t3 - t2);
    }

    static IntUnaryOperator nonCapturing() { return x -> x * 2; }

    static IntUnaryOperator capturing(int factor) { return x -> x * factor; }

    /** Sum of squares of even numbers: plain loop. */
    static long loopSum(int[] data) {
        long s = 0;
        for (int x : data) if ((x & 1) == 0) s += (long) x * x;
        return s;
    }

    static long intStreamSum(int[] data) {
        return IntStream.of(data).filter(x -> (x & 1) == 0).mapToLong(x -> (long) x * x).sum();
    }

    static long boxedStreamSum(List<Integer> data) {
        return data.stream().filter(x -> (x & 1) == 0).map(x -> (long) x * x).reduce(0L, Long::sum);
    }
}
