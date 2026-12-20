/**
 * JEP 513 (Java 25): flexible constructor bodies — statements before super(...) / this(...).
 * Run: java examples/ch12/FlexibleConstructors.java
 */
public class FlexibleConstructors {

    static class Account {
        final long balanceCents;
        Account(long balanceCents) {
            this.balanceCents = balanceCents;
            describe(); // calls an overridable method: dangerous before Java 25 (subclass fields unset)
        }
        void describe() { System.out.println("Account(" + balanceCents + ")"); }
    }

    static final class SavingsAccount extends Account {
        private final double rate;

        SavingsAccount(long balanceCents, double rate) {
            // Prologue: validate and compute BEFORE calling super, like a Go constructor function.
            if (rate < 0 || rate > 0.2) throw new IllegalArgumentException("bad rate " + rate);
            this.rate = rate;            // fields may be assigned before super(...) (not read)
            super(balanceCents);         // previously had to be the first statement
        }

        @Override void describe() {
            // Before Java 25 this printed rate=0.0, because super() ran before `rate` was set.
            System.out.println("SavingsAccount(" + balanceCents + ", rate=" + rate + ")");
        }
    }

    record Range(int lo, int hi) {
        Range(String spec) {           // parse first, then delegate: impossible before Java 25
            int dash = spec.indexOf('-');
            int lo = Integer.parseInt(spec, 0, dash, 10);
            int hi = Integer.parseInt(spec, dash + 1, spec.length(), 10);
            this(lo, hi);
        }
    }

    public static void main(String[] args) {
        new SavingsAccount(10_000, 0.05);
        System.out.println(new Range("10-20"));
        try {
            new SavingsAccount(1, 5);
        } catch (IllegalArgumentException e) {
            System.out.println("rejected before super(): " + e.getMessage());
        }
    }
}
