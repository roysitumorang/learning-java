package dev.learningjava.bench;

import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

/**
 * Building a log/wire line: String.format vs concatenation vs a reused StringBuilder.
 *
 * Run: java -jar target/benchmarks.jar StringBuildBenchmark -prof gc
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
@State(Scope.Thread) // one instance per benchmark thread, so the builder is not shared
public class StringBuildBenchmark {

    long orderId = 123_456_789L;
    int qty = 42;
    final StringBuilder reused = new StringBuilder(64);

    @Benchmark
    public String format() {
        return String.format("order=%d qty=%d", orderId, qty);
    }

    @Benchmark
    public String concat() {
        return "order=" + orderId + " qty=" + qty;
    }

    @Benchmark
    public void reusedBuilder(Blackhole bh) {
        StringBuilder sb = reused;
        sb.setLength(0); // like bytes.Buffer.Reset()
        sb.append("order=").append(orderId).append(" qty=").append(qty);
        bh.consume(sb.length()); // in real code: write sb to an output without toString()
    }
}
