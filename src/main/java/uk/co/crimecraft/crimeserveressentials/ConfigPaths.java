package uk.co.crimecraft.crimeserveressentials;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.neoforged.fml.loading.FMLPaths;

/** Shared locations for generated configuration and command reloads. */
public final class ConfigPaths {
    public static final String COMMON_FILE = "crime/crimeserveressentials-common.toml";
    public static final String TAGS_FILE = "crime/crimeserveressentials-tags.json";

    private ConfigPaths() {}

    public static Path common() { return FMLPaths.CONFIGDIR.get().resolve(COMMON_FILE); }
    public static Path tags() { return FMLPaths.CONFIGDIR.get().resolve(TAGS_FILE); }

    public static void initialize() {
        try {
            migrate(FMLPaths.CONFIGDIR.get());
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot prepare config/crime configuration files", failure);
        }
    }

    static void migrate(Path configDirectory) throws IOException {
        Files.createDirectories(configDirectory.resolve("crime"));
        for (String name : new String[] {COMMON_FILE, TAGS_FILE}) {
            Path target = configDirectory.resolve(name);
            Path legacy = configDirectory.resolve(target.getFileName());
            if (Files.notExists(target) && Files.isRegularFile(legacy)) {
                // Retain the original as a backup; an existing new config always wins.
                Files.copy(legacy, target);
            }
        }
    }
}
