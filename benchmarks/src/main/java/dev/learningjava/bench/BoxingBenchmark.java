package dev.learningjava.bench;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Summing numbers: boxed list vs primitive array vs streams.
 *
 * Run: java -jar target/benchmarks.jar BoxingBenchmark -prof gc
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
@State(Scope.Benchmark)
public class BoxingBenchmark {

    static final int N = 100_000;
    int[] primitives;
    List<Integer> boxed;

    @Setup
    public void setup() {
        primitives = new int[N];
        boxed = new ArrayList<>(N);
        for (int i = 0; i < N; i++) {
            primitives[i] = i * 7;
            boxed.add(i * 7);
        }
    }

    @Benchmark
    public long arrayLoop() {
        long s = 0;
        for (int x : primitives) s += x;
        return s;
    }

    @Benchmark
    public long boxedListLoop() {
        long s = 0;
        for (Integer x : boxed) s += x; // pointer chase + unboxing
        return s;
    }

    @Benchmark
    public long intStream() {
        return IntStream.of(primitives).asLongStream().sum();
    }

    @Benchmark
    public long boxedStream() {
        return boxed.stream().map(x -> (long) x).reduce(0L, Long::sum); // allocates a Long per element
    }
}
