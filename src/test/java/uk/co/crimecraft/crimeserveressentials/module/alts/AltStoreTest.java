package uk.co.crimecraft.crimeserveressentials.module.alts;

import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AltStoreTest {
    @TempDir Path directory;
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
    private final AltSettings settings = new AltSettings(90,60);
    private final long now = 1_800_000_000_000L;
    @Test void exactMatchCooldownAndRestartPersistence() throws Exception {
        var path = directory.resolve("history.sqlite");
        try (var store = new AltStore(path)) {
            assertTrue(store.login(a,"Alice","address-one",now,settings).isEmpty());
            assertTrue(store.login(c,"Carol","address-two",now,settings).isEmpty());
            var matches = store.login(b,"Bob","address-one",now+1,settings);
            assertEquals(1,matches.size()); assertEquals(a,matches.getFirst().uuid());
            assertTrue(store.login(b,"Bob","address-one",now+2,settings).isEmpty());
        }
        try (var store = new AltStore(path)) {
            assertTrue(store.login(b,"Bob","address-one",now+3,settings).isEmpty());
            assertEquals(1,store.login(b,"Bob","address-one",now+settings.cooldownMillis()+1,settings).size());
            assertEquals(1,store.history("alice",1).matches().size());
        }
    }
    @Test void reviewsAreSymmetricAndHouseholdSuppressesAlerts() throws Exception {
        try (var store = new AltStore(directory.resolve("history.sqlite"))) {
            store.login(a,"Alice","one",now,settings); store.login(b,"Bob","one",now+1,settings);
            store.review("Bob","Alice","household","Siblings", "staff-uuid",now+2);
            assertTrue(store.login(a,"Alice","one",now+settings.cooldownMillis()+3,settings).isEmpty());
            var match = store.history("Bob",1).matches().getFirst();
            assertEquals("household",match.status()); assertEquals("Siblings",match.note()); assertEquals("staff-uuid",match.reviewer());
            store.review("Alice","Bob","confirmed","Player confirmed", "staff-uuid",now+4);
            assertEquals(1,store.login(b,"Bob","one",now+settings.cooldownMillis()+4,settings).size());
            assertThrows(IllegalArgumentException.class, () -> store.review("Alice","Alice","confirmed","note","staff",now));
            assertThrows(IllegalArgumentException.class, () -> store.review("Alice","Bob","invalid","note","staff",now));
            assertThrows(IllegalArgumentException.class, () -> store.review("Alice","Bob","confirmed"," ","staff",now));
        }
    }
    @Test void retentionRemovesEvidenceReviewsAndStaleAccountNames() throws Exception {
        try (var store = new AltStore(directory.resolve("history.sqlite"))) {
            store.login(a,"Alice","one",now,settings); store.login(b,"Bob","one",now+1,settings);
            store.review("Alice","Bob","confirmed","review","staff",now+2);
            store.purge(now+3);
            assertThrows(IllegalArgumentException.class, () -> store.resolve("Alice"));
            assertTrue(store.history(a.toString(),1).matches().isEmpty());
            assertTrue(store.login(c,"Carol","one",now+4,settings).isEmpty());
        }
    }
    @Test void sharedHistoryDoesNotProduceTransitiveLinksAndNameChangesUseUuid() throws Exception {
        try (var store = new AltStore(directory.resolve("history.sqlite"))) {
            store.login(a,"Alice","one",now,settings); store.login(b,"Bob","one",now+1,settings);
            store.login(b,"Renamed","two",now+2,settings); store.login(c,"Carol","two",now+3,settings);
            var matches = store.history("Alice",1).matches();
            assertEquals(1,matches.size()); assertEquals("Renamed",matches.getFirst().name());
            assertEquals(2,store.history("Renamed",1).matches().size());
        }
    }
    @Test void historyIsPaginatedAndDuplicateNamesRequireUuid() throws Exception {
        try (var store = new AltStore(directory.resolve("history.sqlite"))) {
            store.login(a,"Alice","one",now,settings);
            for (int i=0;i<12;i++) store.login(UUID.randomUUID(),"Player"+i,"one",now+i+1,settings);
            assertEquals(11,store.history("Alice",1).matches().size());
            assertEquals(2,store.history("Alice",2).matches().size());
            store.login(b,"Alice","two",now+30,settings);
            assertThrows(IllegalArgumentException.class,() -> store.history("Alice",1));
            assertEquals(11,store.history(a.toString(),1).matches().size());
        }
    }
}
