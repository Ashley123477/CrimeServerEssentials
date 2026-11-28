package uk.co.crimecraft.crimeserveressentials.module.alts;

import java.net.InetAddress;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AddressHasherTest {
    @TempDir Path directory;
    @Test void stableAcrossRestartsButDifferentAcrossKeysAndAddresses() throws Exception {
        var key = directory.resolve("address.key");
        var address = InetAddress.getByAddress(new byte[]{1,2,3,4});
        var hash = new AddressHasher(key).hash(address);
        assertEquals(64,hash.length());
        assertEquals(hash,new AddressHasher(key).hash(address));
        assertNotEquals(hash,new AddressHasher(directory.resolve("other.key")).hash(address));
        assertNotEquals(hash,new AddressHasher(key).hash(InetAddress.getByAddress(new byte[]{1,2,3,5})));
        Files.write(key,new byte[3]);
        assertThrows(java.io.IOException.class,() -> new AddressHasher(key));
    }
}
