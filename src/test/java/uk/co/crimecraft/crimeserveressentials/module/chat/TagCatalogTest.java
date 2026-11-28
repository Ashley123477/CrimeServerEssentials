package uk.co.crimecraft.crimeserveressentials.module.chat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class TagCatalogTest {
    @TempDir Path directory;

    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

    @Test void createsDefaultsAndSearchesVisibleTextIdsAndDescriptions() throws IOException {
        var file = directory.resolve("tags.json");
        var catalog = new TagCatalog(file);
        catalog.load();
        assertTrue(Files.exists(file));
        assertEquals("vip", catalog.search("ViP").getFirst().id());
        assertEquals("law", catalog.search("keeping order").getFirst().id());
        assertEquals(58, catalog.search("").size());
        assertNotNull(catalog.find("cannabis_tier3"));
        assertNotNull(catalog.find("s2_player"));
        assertEquals("minecraft:bundle",catalog.find("cannabis_tier1").icon());
        assertEquals("grower", catalog.search("secret harvest").getFirst().id());
        // Content mods are optional: generated defaults must still load without them.
        assertEquals("minecraft:brewing_stand", catalog.find("chemist").icon());
        assertTrue(catalog.search("&6").isEmpty());
    }

    @Test void reloadIsAtomicAndRejectsDuplicateIdsAndUnknownIcons() throws IOException {
        var file = directory.resolve("tags.json");
        var catalog = new TagCatalog(file);
        catalog.load();
        Files.writeString(file, """
            {"tags":[
                {"id":"duplicate","display":"One","description":"","icon":"minecraft:paper","order":1},
                {"id":"duplicate","display":"Two","description":"","icon":"minecraft:paper","order":2}
            ]}
            """);
        assertThrows(IOException.class, catalog::load);
        assertNotNull(catalog.find("vip"));
        Files.writeString(file, """
            {"tags":[{"id":"bad","display":"Bad","description":"","icon":"minecraft:unknown","order":1}]}
            """);
        assertThrows(IOException.class, catalog::load);
        assertEquals(58, catalog.search("").size());
    }

    @Test void sortsByConfiguredOrderAndSupportsEmptyCatalog() throws IOException {
        var file = directory.resolve("tags.json");
        Files.writeString(file, """
            {"tags":[
                {"id":"second","display":"Two","description":"","icon":"minecraft:paper","order":20},
                {"id":"first","display":"One","description":"","icon":"minecraft:paper","order":10}
            ]}
            """);
        var catalog = new TagCatalog(file);
        catalog.load();
        assertEquals("first", catalog.search("").getFirst().id());
        Files.writeString(file, "{\"tags\":[]}");
        catalog.load();
        assertTrue(catalog.search("").isEmpty());
    }
}
