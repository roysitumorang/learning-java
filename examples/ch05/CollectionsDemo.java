import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Chapter 5: generics and collections, with allocation measurements.
 * Run: java examples/ch05/CollectionsDemo.java
 */
public class CollectionsDemo {

    static final com.sun.management.ThreadMXBean MX =
            (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();

    static long allocated() { return MX.getCurrentThreadAllocatedBytes(); }

    // --- generics -----------------------------------------------------------------
    static <T extends Comparable<T>> T max(T a, T b) { return a.compareTo(b) >= 0 ? a : b; }

    static double sum(List<? extends Number> xs) { // PECS: producer extends
        double s = 0;
        for (Number n : xs) s += n.doubleValue();
        return s;
    }

    static <T> List<T> repeat(Supplier<T> factory, int n) { // no `new T()`: pass a factory
        List<T> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(factory.get());
        return out;
    }

    record User(String name, int age) {}

    /**
     * Minimal open-addressing int->int map: no boxing, no per-entry objects.
     * Keys must be != EMPTY. This is roughly how Go's map and fastutil's Int2IntOpenHashMap store data.
     */
    static final class IntIntMap {
        private static final int EMPTY = Integer.MIN_VALUE;
        private int[] keys;
        private int[] values;
        private int size;
        private int mask;

        IntIntMap(int expected) {
            int cap = Integer.highestOneBit(Math.max(4, expected * 2) - 1) << 1; // power of two, load <= 0.5
            keys = new int[cap];
            values = new int[cap];
            Arrays.fill(keys, EMPTY);
            mask = cap - 1;
        }

        private static int mix(int k) { int h = k * 0x9E3779B9; return h ^ (h >>> 16); }

        void addTo(int key, int delta) {
            int i = mix(key) & mask;
            while (true) {
                int k = keys[i];
                if (k == key) { values[i] += delta; return; }
                if (k == EMPTY) {
                    keys[i] = key; values[i] = delta;
                    if (++size * 2 > keys.length) grow();
                    return;
                }
                i = (i + 1) & mask;
            }
        }

        int get(int key, int defaultValue) {
            int i = mix(key) & mask;
            while (true) {
                int k = keys[i];
                if (k == key) return values[i];
                if (k == EMPTY) return defaultValue;
                i = (i + 1) & mask;
            }
        }

        private void grow() {
            int[] oldK = keys, oldV = values;
            keys = new int[oldK.length * 2];
            values = new int[oldK.length * 2];
            Arrays.fill(keys, EMPTY);
            mask = keys.length - 1;
            size = 0;
            for (int i = 0; i < oldK.length; i++) if (oldK[i] != EMPTY) addTo(oldK[i], oldV[i]);
        }

        int size() { return size; }
    }

    public static void main(String[] args) {
        System.out.println("max(3, 7)        = " + max(3, 7));
        System.out.println("max(\"go\",\"java\") = " + max("go", "java"));
        System.out.println("sum(List.of(1, 2.5, 3L)) = " + sum(List.of(1, 2.5, 3L)));
        System.out.println("repeat: " + repeat(StringBuilder::new, 3).size() + " builders");

        // --- Go idioms ----------------------------------------------------------------
        List<String> words = List.of("go", "java", "go", "rust", "go", "java");
        Map<String, Integer> counts = HashMap.newHashMap(8); // presized
        for (String w : words) counts.merge(w, 1, Integer::sum);
        System.out.println("counts = " + counts);

        Map<Integer, List<String>> byLength = new HashMap<>();
        for (String w : words) byLength.computeIfAbsent(w.length(), k -> new ArrayList<>()).add(w);
        System.out.println("byLength = " + byLength);

        ArrayDeque<Integer> stack = new ArrayDeque<>();
        stack.push(1); stack.push(2);
        System.out.println("stack pop = " + stack.pop());

        List<User> users = new ArrayList<>(List.of(new User("bob", 30), new User("alice", 30), new User("carol", 25)));
        users.sort(Comparator.comparingInt(User::age).thenComparing(User::name));
        System.out.println("sorted users = " + users);
        System.out.println("first/last (Java 21) = " + users.getFirst().name() + "/" + users.getLast().name());

        // --- boxing cost: HashMap<Integer,Integer> vs IntIntMap ------------------
        final int n = 200_000;
        int[] keys = new int[n];
        for (int i = 0; i < n; i++) keys[i] = i * 7 + 1000; // outside the Integer cache

        for (int warm = 0; warm < 5; warm++) { // warm up so the JIT compiles both paths
            boxedCount(keys);
            primitiveCount(keys);
        }
        long b0 = allocated();
        int r1 = boxedCount(keys);
        long b1 = allocated();
        int r2 = primitiveCount(keys);
        long b2 = allocated();
        System.out.printf("HashMap<Integer,Integer>: %,d bytes allocated (%.1f B/entry), size=%d%n",
                b1 - b0, (b1 - b0) / (double) n, r1);
        System.out.printf("IntIntMap (presized)    : %,d bytes allocated (%.1f B/entry), size=%d%n",
                b2 - b1, (b2 - b1) / (double) n, r2);

        // --- reuse with clear(), like s = s[:0] ----------------------------------
        List<Integer> scratch = new ArrayList<>(64);
        for (int round = 0; round < 1000; round++) {
            scratch.clear(); // keeps the backing array
            for (int i = 0; i < 50; i++) scratch.add(i); // small ints come from the Integer cache
        }
        long c0 = allocated();
        for (int round = 0; round < 1000; round++) {
            scratch.clear();
            for (int i = 0; i < 50; i++) scratch.add(i);
        }
        System.out.println("1000 rounds of clear()+refill allocated " + (allocated() - c0) + " bytes");
    }

    static int boxedCount(int[] keys) {
        Map<Integer, Integer> m = new HashMap<>();
        for (int k : keys) m.merge(k, 1, Integer::sum);
        return m.size();
    }

    static int primitiveCount(int[] keys) {
        IntIntMap m = new IntIntMap(keys.length);
        for (int k : keys) m.addTo(k, 1);
        return m.size();
    }
}
