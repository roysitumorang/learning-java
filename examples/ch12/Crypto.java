import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Arrays;
import java.util.HexFormat;
import javax.crypto.KDF;
import javax.crypto.KEM;
import javax.crypto.SecretKey;
import javax.crypto.spec.HKDFParameterSpec;

/**
 * Java 24–25 security APIs:
 *  - JEP 510 (25): Key Derivation Function API (HKDF)           ~ golang.org/x/crypto/hkdf, crypto/hkdf
 *  - JEP 496 (24): ML-KEM post-quantum key encapsulation         ~ crypto/mlkem (Go 1.24)
 *  - JEP 497 (24): ML-DSA post-quantum signatures
 * Run: java examples/ch12/Crypto.java
 */
public class Crypto {
    public static void main(String[] args) throws Exception {
        HexFormat hex = HexFormat.of();

        // --- HKDF -----------------------------------------------------------------------------
        KDF hkdf = KDF.getInstance("HKDF-SHA256");
        byte[] ikm = "shared-secret-from-handshake".getBytes();
        SecretKey key = hkdf.deriveKey("AES", HKDFParameterSpec.ofExtract()
                .addIKM(ikm).addSalt("salt".getBytes())
                .thenExpand("app traffic key".getBytes(), 32));
        System.out.println("HKDF derived AES key: " + hex.formatHex(key.getEncoded()).substring(0, 16) + "...");

        // --- ML-KEM: quantum-resistant key exchange --------------------------------------------
        KeyPair receiver = KeyPairGenerator.getInstance("ML-KEM-768").generateKeyPair();
        KEM kem = KEM.getInstance("ML-KEM");
        KEM.Encapsulated enc = kem.newEncapsulator(receiver.getPublic()).encapsulate(); // sender side
        SecretKey senderKey = enc.key();
        SecretKey receiverKey = kem.newDecapsulator(receiver.getPrivate()).decapsulate(enc.encapsulation());
        System.out.println("ML-KEM shared secrets match: " + Arrays.equals(senderKey.getEncoded(), receiverKey.getEncoded())
                + " (ciphertext " + enc.encapsulation().length + " bytes)");

        // --- ML-DSA: quantum-resistant signatures ----------------------------------------------
        KeyPair signer = KeyPairGenerator.getInstance("ML-DSA-65").generateKeyPair();
        byte[] msg = "transfer 100 to alice".getBytes();
        Signature s = Signature.getInstance("ML-DSA");
        s.initSign(signer.getPrivate());
        s.update(msg);
        byte[] sig = s.sign();
        s.initVerify(signer.getPublic());
        s.update(msg);
        System.out.println("ML-DSA signature (" + sig.length + " bytes) valid: " + s.verify(sig));
    }
}
