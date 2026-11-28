package uk.co.crimecraft.crimeserveressentials.module.alts;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Binary address input avoids hostname lookup and textual IPv6 spelling differences. */
public final class AddressHasher {
    private final byte[] key;
    public AddressHasher(Path file) throws java.io.IOException {
        if (!Files.exists(file)) {
            byte[] generated = new byte[32];
            new SecureRandom().nextBytes(generated);
            Files.write(file, generated, java.nio.file.StandardOpenOption.CREATE_NEW);
        }
        key = Files.readAllBytes(file);
        if (key.length != 32) throw new java.io.IOException("Invalid alt-monitor key length.");
    }
    public String hash(InetAddress address) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(address.getAddress()));
        } catch (java.security.GeneralSecurityException failure) {
            throw new IllegalStateException("HMAC unavailable", failure);
        }
    }
}
