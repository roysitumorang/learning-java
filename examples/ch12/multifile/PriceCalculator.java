/** Lives in its own file; found automatically by the source launcher. */
public record PriceCalculator(double taxRate) {
    public long withTax(long cents) {
        return Math.round(cents * (1 + taxRate));
    }
}
