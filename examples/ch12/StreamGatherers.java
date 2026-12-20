import java.util.List;
import java.util.stream.Gatherer;
import java.util.stream.Gatherers;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * JEP 485 (Java 24): Stream Gatherers — custom intermediate operations.
 * Run: java examples/ch12/StreamGatherers.java
 */
public class StreamGatherers {

    record Tick(long time, double price) {}

    public static void main(String[] args) {
        // Built-in gatherers
        System.out.println("windowFixed(3)  : " + IntStream.rangeClosed(1, 8).boxed().gather(Gatherers.windowFixed(3)).toList());
        System.out.println("windowSliding(3): " + Stream.of(1, 2, 3, 4, 5).gather(Gatherers.windowSliding(3)).toList());
        System.out.println("scan (running)  : " + Stream.of(1, 2, 3, 4).gather(Gatherers.scan(() -> 0, Integer::sum)).toList());
        System.out.println("fold            : " + Stream.of(1, 2, 3, 4).gather(Gatherers.fold(() -> 1, (a, b) -> a * b)).toList());

        // mapConcurrent: run a blocking call per element on virtual threads, at most N at a time,
        // preserving order — like a bounded errgroup / semaphore fan-out in Go.
        long t0 = System.nanoTime();
        List<String> pages = Stream.of(1, 2, 3, 4, 5, 6, 7, 8)
                .gather(Gatherers.mapConcurrent(4, StreamGatherers::fetch))
                .toList();
        System.out.printf("mapConcurrent(4): %s in %d ms (8 x 100 ms calls)%n", pages, (System.nanoTime() - t0) / 1_000_000);

        // A custom gatherer: drop consecutive duplicates (like `uniq`)
        System.out.println("dedupConsecutive: " + Stream.of("a", "a", "b", "b", "b", "a").gather(dedupConsecutive()).toList());

        // A stateful custom gatherer with early termination: take ticks until the price moved 5%
        List<Tick> ticks = List.of(new Tick(1, 100), new Tick(2, 101), new Tick(3, 103), new Tick(4, 106), new Tick(5, 99));
        System.out.println("untilMoved(5%)  : " + ticks.stream().gather(untilMoved(0.05)).toList());
    }

    static String fetch(int id) {
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return "page" + id;
    }

    static <T> Gatherer<T, ?, T> dedupConsecutive() {
        class State { T last; boolean seen; }
        return Gatherer.ofSequential(State::new, (state, element, downstream) -> {
            if (state.seen && java.util.Objects.equals(state.last, element)) return true;
            state.seen = true;
            state.last = element;
            return downstream.push(element);
        });
    }

    static Gatherer<Tick, ?, Tick> untilMoved(double pct) {
        class State { double first = Double.NaN; }
        return Gatherer.ofSequential(State::new, (state, tick, downstream) -> {
            if (Double.isNaN(state.first)) state.first = tick.price();
            boolean pushed = downstream.push(tick);
            return pushed && Math.abs(tick.price() - state.first) / state.first < pct; // false = stop
        });
    }
}
