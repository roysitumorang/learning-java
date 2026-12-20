package dev.learningjava.bench;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * String.split + parseLong vs scanning bytes in place.
 *
 * Run: java -jar target/benchmarks.jar ParseBenchmark -prof gc
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
@State(Scope.Benchmark)
public class ParseBenchmark {

    @Param({"1000"})
    int lines;

    byte[] input;

    @Setup
    public void setup() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines; i++) {
            sb.append(i).append(',').append(1000 + i % 500).append(',').append(1 + i % 9).append('\n');
        }
        input = sb.toString().getBytes(StandardCharsets.US_ASCII);
    }

    @Benchmark
    public long splitAndParse() {
        long total = 0;
        for (String line : new String(input, StandardCharsets.US_ASCII).split("\n")) {
            String[] f = line.split(",");
            total += Long.parseLong(f[1]) * Long.parseLong(f[2]);
        }
        return total; // returning the result prevents dead-code elimination
    }

    @Benchmark
    public long scanBytes() {
        byte[] in = input;
        long total = 0;
        int i = 0;
        while (i < in.length) {
            while (in[i] != ',') i++;
            i++;
            long price = 0;
            byte b;
            while ((b = in[i++]) != ',') price = price * 10 + (b - '0');
            long qty = 0;
            while ((b = in[i++]) != '\n') qty = qty * 10 + (b - '0');
            total += price * qty;
        }
        return total;
    }
}
