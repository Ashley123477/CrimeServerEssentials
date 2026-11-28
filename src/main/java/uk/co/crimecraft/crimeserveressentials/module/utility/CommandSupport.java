package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;

public final class CommandSupport {
    private CommandSupport() {}
    public static CommandSyntaxException error(String message) { return new SimpleCommandExceptionType(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.error(message)).create(); }
    public static int reply(CommandSourceStack source, String message) { source.sendSuccess(() -> uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME",message), false); return 1; }
    public static ServerPlayer online(MinecraftServer server, String name) throws CommandSyntaxException {
        var player = server.getPlayerList().getPlayerByName(name);
        if (player == null) try { player = server.getPlayerList().getPlayer(UUID.fromString(name)); } catch (IllegalArgumentException ignored) {}
        if (player == null) throw error("Player is not online."); return player;
    }
    public static GameProfile profile(MinecraftServer server, String name) throws CommandSyntaxException {
        var online = server.getPlayerList().getPlayerByName(name); if (online != null) return online.getGameProfile();
        try { UUID id = UUID.fromString(name); return server.getProfileCache().get(id).orElse(new GameProfile(id, id.toString())); } catch (IllegalArgumentException ignored) {}
        var indexed=SavedPlayerIndex.find(server,name);if(indexed.isPresent())return indexed.get();
        if(SavedPlayerIndex.ambiguous(server,name))throw error("Multiple saved players share that name; use their UUID.");
        var cache = server.getServerDirectory().resolve("usercache.json");
        try {
            if (java.nio.file.Files.size(cache) > 4 * 1024 * 1024) throw error("Profile cache too large.");
            try (var reader = java.nio.file.Files.newBufferedReader(cache)) {
                for (var entry : com.google.gson.JsonParser.parseReader(reader).getAsJsonArray()) {
                    var value = entry.getAsJsonObject();
                    if (value.get("name").getAsString().equalsIgnoreCase(name)) return new GameProfile(UUID.fromString(value.get("uuid").getAsString()), value.get("name").getAsString());
                }
            }
        } catch (java.io.IOException | RuntimeException ignored) {}
        throw error("Unknown cached player; use their UUID.");
    }
    public static long duration(String text) throws CommandSyntaxException {
        if (!text.matches("[1-9][0-9]{0,6}[smhd]")) throw error("Use a duration such as 30m, 2h or 7d (maximum 365 days).");
        long unit = switch (text.charAt(text.length() - 1)) { case 's' -> 1000; case 'm' -> 60000; case 'h' -> 3600000; default -> 86400000; };
        long result = Long.parseLong(text.substring(0, text.length() - 1)) * unit;
        if (result > 365L * 86400000) throw error("Maximum duration is 365 days."); return result;
    }
}
