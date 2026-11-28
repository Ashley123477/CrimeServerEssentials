package uk.co.crimecraft.crimeserveressentials;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ConfigPathsTest {
    @TempDir Path directory;

    @Test void createsDirectoryForFreshInstall() throws Exception {
        ConfigPaths.migrate(directory);
        assertTrue(Files.isDirectory(directory.resolve("crime")));
    }

    @Test void copiesLegacyConfigsAndKeepsOriginals() throws Exception {
        for (String name : new String[] {ConfigPaths.COMMON_FILE, ConfigPaths.TAGS_FILE}) {
            Files.writeString(directory.resolve(Path.of(name).getFileName()), "existing settings");
        }
        ConfigPaths.migrate(directory);
        for (String name : new String[] {ConfigPaths.COMMON_FILE, ConfigPaths.TAGS_FILE}) {
            assertEquals("existing settings", Files.readString(directory.resolve(name)));
            assertEquals("existing settings", Files.readString(directory.resolve(Path.of(name).getFileName())));
        }
    }

    @Test void neverOverwritesNewConfigsOnRepeatedStartup() throws Exception {
        Files.writeString(directory.resolve("crimeserveressentials-common.toml"), "legacy");
        ConfigPaths.migrate(directory);
        Files.writeString(directory.resolve(ConfigPaths.COMMON_FILE), "updated");
        ConfigPaths.migrate(directory);
        assertEquals("updated", Files.readString(directory.resolve(ConfigPaths.COMMON_FILE)));
    }
}
