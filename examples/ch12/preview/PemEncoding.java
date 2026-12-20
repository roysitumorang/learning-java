// javac-flags: --enable-preview --release 25
import java.security.KeyPairGenerator;
import java.security.PEMDecoder;
import java.security.PEMEncoder;
import java.security.PublicKey;

/**
 * JEP 470 (Java 25, PREVIEW): PEM encoding and decoding of keys and certificates — encoding/pem in Go.
 * Run: java --enable-preview examples/ch12/preview/PemEncoding.java
 */
public class PemEncoding {
    public static void main(String[] args) throws Exception {
        var kp = KeyPairGenerator.getInstance("EC").generateKeyPair();
        String pem = PEMEncoder.of().encodeToString(kp.getPublic());
        System.out.println(pem);
        PublicKey decoded = PEMDecoder.of().decode(pem, PublicKey.class);
        System.out.println("round-trip equal: " + decoded.equals(kp.getPublic()));
    }
}
