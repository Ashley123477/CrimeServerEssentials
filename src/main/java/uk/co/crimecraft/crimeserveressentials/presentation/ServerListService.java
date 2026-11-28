package uk.co.crimecraft.crimeserveressentials.presentation;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import java.nio.file.Path;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import uk.co.crimecraft.crimeserveressentials.ConfigPaths;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.module.EssentialsModule;
import uk.co.crimecraft.crimeserveressentials.module.chat.StyledText;

/** Changes the description before Minecraft creates its cached status JSON. */
public final class ServerListService implements EssentialsModule {
    private static volatile Settings active;

    public record Settings(boolean enabled, String line1, String line2) {
        public Settings {
            if (!validLine(line1) || !validLine(line2))
                throw new IllegalArgumentException("[serverlist] line1 and line2 must be strings of at most 256 characters without control characters or line breaks.");
        }

        Component description() {
            return Component.empty().append(StyledText.parse(line1, true, true))
                    .append("\n").append(StyledText.parse(line2, true, true));
        }
    }

    public static boolean validLine(Object value) {
        return value instanceof String line && line.length() <= 256
                && line.chars().noneMatch(c -> Character.isISOControl(c) || c == 0x2028 || c == 0x2029);
    }

    public static ServerStatus decorate(ServerStatus original) {
        var settings = active;
        if (original == null || settings == null || !settings.enabled()) return original;
        return new ServerStatus(settings.description(), original.players(), original.version(),
                original.favicon(), original.enforcesSecureChat(), original.isModded());
    }

    public static Settings read(Path path) {
        try (var file = CommentedFileConfig.of(path)) {
            file.load();
            Object enabled = file.getOrElse("serverlist.enabled", true);
            Object line1 = file.getOrElse("serverlist.line1", EssentialsConfig.SERVER_LIST_LINE_ONE.getDefault());
            Object line2 = file.getOrElse("serverlist.line2", EssentialsConfig.SERVER_LIST_LINE_TWO.getDefault());
            if (!(enabled instanceof Boolean e) || !(line1 instanceof String first) || !(line2 instanceof String second))
                throw new IllegalArgumentException("[serverlist] requires a boolean enabled and string line1/line2.");
            return new Settings(e, first, second);
        }
    }

    public static Runnable prepareReload(Path path, MinecraftServer server) {
        var next = read(path);
        return () -> {
            active = next;
            server.invalidateStatus();
        };
    }

    @Override public String id() { return "serverlist"; }
    @Override public boolean enabled() { return true; }
    @Override public void registerCommands(RegisterCommandsEvent event) {}
    @Override public Runnable prepareReload(MinecraftServer server) { return prepareReload(ConfigPaths.common(), server); }

    @Override public void registerEvents(IEventBus bus) {
        bus.addListener((ServerAboutToStartEvent event) -> active = new Settings(
                EssentialsConfig.SERVER_LIST_ENABLED.get(), EssentialsConfig.SERVER_LIST_LINE_ONE.get(), EssentialsConfig.SERVER_LIST_LINE_TWO.get()));
        bus.addListener((ServerStoppedEvent event) -> active = null);
    }
}
