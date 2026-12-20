/**
 * JEP 458 (Java 22): launch multi-file programs from source, like `go run .`
 * The launcher compiles Main.java and, on demand, any other .java file in the same directory tree.
 * Run: java examples/ch12/multifile/Main.java
 */
public class Main {
    public static void main(String[] args) {
        var calc = new PriceCalculator(0.11); // defined in PriceCalculator.java, no build tool needed
        System.out.println("price with 11% VAT: " + calc.withTax(10_000) + " cents");
    }
}
