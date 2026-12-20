/**
 * Run: java examples/ch01/Hello.java Alice Bob
 */
public class Hello {
    public static void main(String[] args) {
        System.out.println("Hello, World");
        // Unlike Go's os.Args, args[0] is the first real argument.
        for (String name : args) {
            System.out.println("Hello, " + name);
        }
    }
}
