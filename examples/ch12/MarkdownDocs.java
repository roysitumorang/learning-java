/**
 * JEP 467 (Java 23): Markdown in documentation comments, using `///` lines instead of HTML in `/** ... * /`.
 * Run: java examples/ch12/MarkdownDocs.java
 * Generate docs: javadoc -d /tmp/docs examples/ch12/MarkdownDocs.java
 */
public class MarkdownDocs {

    /// Parses a price in **cents** from text such as `"12.34"`.
    ///
    /// Like a Go doc comment, but rendered as Markdown:
    ///
    /// - returns `-1` for malformed input instead of throwing (hot-path friendly)
    /// - never allocates
    ///
    /// ```java
    /// long cents = MarkdownDocs.parseCents("12.34"); // 1234
    /// ```
    ///
    /// @param s the text to parse
    /// @return the value in cents, or `-1` if `s` is malformed
    /// @see Long#parseLong(String)
    public static long parseCents(CharSequence s) {
        long v = 0;
        int dot = -1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '.') {
                if (dot >= 0) return -1;
                dot = i;
            } else if (c >= '0' && c <= '9') {
                v = v * 10 + (c - '0');
            } else {
                return -1;
            }
        }
        int decimals = dot < 0 ? 0 : s.length() - dot - 1;
        if (decimals > 2) return -1;
        for (int i = decimals; i < 2; i++) v *= 10;
        return v;
    }

    public static void main(String[] args) {
        for (String s : new String[] {"12.34", "7", "0.5", "1.2.3"}) System.out.println(s + " -> " + parseCents(s));
    }
}
