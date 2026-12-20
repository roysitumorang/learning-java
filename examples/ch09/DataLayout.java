import java.util.ArrayDeque;

/**
 * Chapter 9: data layout (array-of-objects vs struct-of-arrays), flyweight cursors, and pooling.
 * Run: java -Xmx1g examples/ch09/DataLayout.java
 */
public class DataLayout {

    // ---------------------------------------------------------------------------------
    // Array of objects: what Go's []Trade would be if every element were a *Trade
    // ---------------------------------------------------------------------------------
    record Trade(long id, double price, int qty) {}

    // ---------------------------------------------------------------------------------
    // Struct of arrays: contiguous primitive columns, like a columnar store
    // ---------------------------------------------------------------------------------
    static final class Trades {
        final long[] id;
        final double[] price;
        final int[] qty;
        int size;

        Trades(int capacity) {
            id = new long[capacity];
            price = new double[capacity];
            qty = new int[capacity];
        }

        void add(long i, double p, int q) {
            id[size] = i; price[size] = p; qty[size] = q; size++;
        }

        /** A reusable "view" object: OO-style access without one object per element. */
        Cursor cursor() { return new Cursor(this); }
    }

    static final class Cursor {
        private final Trades t;
        private int index;
        Cursor(Trades t) { this.t = t; }
        Cursor at(int i) { index = i; return this; }
        long id() { return t.id[index]; }
        double price() { return t.price[index]; }
        int qty() { return t.qty[index]; }
        double notional() { return price() * qty(); }
    }

    // ---------------------------------------------------------------------------------
    // A minimal, single-threaded object pool for genuinely expensive objects
    // ---------------------------------------------------------------------------------
    static final class BufferPool {
        private final ArrayDeque<byte[]> free = new ArrayDeque<>();
        private final int bufferSize;
        BufferPool(int bufferSize, int prealloc) {
            this.bufferSize = bufferSize;
            for (int i = 0; i < prealloc; i++) free.push(new byte[bufferSize]);
        }
        byte[] acquire() { byte[] b = free.poll(); return b != null ? b : new byte[bufferSize]; }
        void release(byte[] b) { free.push(b); } // caller must not use b afterwards
    }

    static long usedHeap() {
        Runtime rt = Runtime.getRuntime();
        for (int i = 0; i < 3; i++) System.gc(); // demo only: never call System.gc() in production code
        return rt.totalMemory() - rt.freeMemory();
    }

    public static void main(String[] args) {
        final int n = 2_000_000;

        long base = usedHeap();
        Trade[] objects = new Trade[n];
        for (int i = 0; i < n; i++) objects[i] = new Trade(i, 100.0 + (i % 100), 1 + (i % 10));
        long aosBytes = usedHeap() - base;

        base = usedHeap();
        Trades columns = new Trades(n);
        for (int i = 0; i < n; i++) columns.add(i, 100.0 + (i % 100), 1 + (i % 10));
        long soaBytes = usedHeap() - base;

        System.out.printf("Trade[] (objects): %,d bytes (~%d B/trade)%n", aosBytes, aosBytes / n);
        System.out.printf("Trades (columns) : %,d bytes (~%d B/trade)%n", soaBytes, soaBytes / n);

        Cursor c = columns.cursor();
        for (int round = 0; round < 5; round++) {
            long t0 = System.nanoTime();
            double s1 = 0;
            for (Trade t : objects) s1 += t.price() * t.qty();
            long t1 = System.nanoTime();
            double s2 = 0;
            for (int i = 0; i < columns.size; i++) s2 += columns.price[i] * columns.qty[i];
            long t2 = System.nanoTime();
            double s3 = 0;
            for (int i = 0; i < columns.size; i++) s3 += c.at(i).notional();
            long t3 = System.nanoTime();
            if (s1 != s2 || s2 != s3) throw new AssertionError();
            System.out.printf("round %d: objects %5.1f ms | columns %5.1f ms | flyweight cursor %5.1f ms%n",
                    round, (t1 - t0) / 1e6, (t2 - t1) / 1e6, (t3 - t2) / 1e6);
        }

        BufferPool pool = new BufferPool(64 * 1024, 4);
        byte[] buf = pool.acquire();
        try {
            buf[0] = 42; // ... fill and write the buffer ...
        } finally {
            pool.release(buf);
        }
        System.out.println("pooled buffer reused: " + (pool.acquire() == buf));
    }
}
