package uk.co.crimecraft.crimeserveressentials.module.chat;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;

public final class ChatService {
    private static final SimpleCommandExceptionType DENIED = error("You do not have permission to do that.");
    private static final SimpleCommandExceptionType INVALID_NICK = error("Nicknames must contain 1-32 letters, numbers or underscores. Use off to reset.");
    private static final SimpleCommandExceptionType NICK_STYLE = error("You do not have permission for those nickname colours or formatting.");
    private final PermissionService permissions;
    private final TagCatalog catalog;
    private final BooleanSupplier enabled;
    private final Function<ServerPlayer, ChatPlayerData> playerData;

    public ChatService(PermissionService permissions, TagCatalog catalog, BooleanSupplier enabled) {
        this(permissions, catalog, enabled, player -> ChatPlayerData.get(player.getServer()));
    }

    ChatService(PermissionService permissions, TagCatalog catalog, BooleanSupplier enabled, Function<ServerPlayer, ChatPlayerData> playerData) {
        this.permissions = permissions;
        this.catalog = catalog;
        this.enabled = enabled;
        this.playerData = playerData;
    }

    public boolean enabled() { return enabled.getAsBoolean(); }
    public boolean has(ServerPlayer player, String node) { return enabled() && permissions.has(player, node); }
    public boolean has(CommandSourceStack source, String node) { return enabled() && permissions.has(source, node); }
    /** A protection held by a possibly offline target; empty when LuckPerms cannot answer. */
    public java.util.Optional<Boolean> targetHas(java.util.UUID target, ServerPlayer online, String node) {
        return permissions.targetHas(target, online, node);
    }
    public TagCatalog catalog() { return catalog; }

    public String selectedTag(ServerPlayer player) { return playerData.apply(player).tag(player.getUUID()); }

    public void selectTag(ServerPlayer player, String id) throws CommandSyntaxException {
        if (!has(player, Permissions.TAGS) || catalog.find(id) == null || !has(player, Permissions.tag(id))) throw DENIED.create();
        playerData.apply(player).tag(player.getUUID(), id);
    }

    public void clearTag(ServerPlayer player) throws CommandSyntaxException {
        if (!has(player, Permissions.TAGS)) throw DENIED.create();
        playerData.apply(player).tag(player.getUUID(), "");
    }

    public void nickname(CommandSourceStack actor, ServerPlayer target, String text) throws CommandSyntaxException {
        if (!has(actor, Permissions.NICK) || (actor.getEntity() != target && !has(actor, Permissions.others(Permissions.NICK)))) throw DENIED.create();
        String nickname = text.equalsIgnoreCase("off") ? "" : text;
        if (!nickname.isEmpty()) {
            String plain = StyledText.plain(nickname);
            if (nickname.length() > 128 || !plain.matches("[A-Za-z0-9_]{1,32}")) throw INVALID_NICK.create();
            // Compare fully styled output against permitted output. Reject forbidden codes rather than storing them.
            Component full = StyledText.parse(nickname, true, true);
            Component allowed = StyledText.parse(nickname, has(actor, Permissions.NICK_COLOR), has(actor, Permissions.NICK_FORMAT));
            if (!full.equals(allowed)) throw NICK_STYLE.create();
        }
        playerData.apply(target).nickname(target.getUUID(), nickname);
    }

    public MutableComponent name(ServerPlayer player) {
        String original = player.getGameProfile().getName();
        String nickname = playerData.apply(player).nickname(player.getUUID());
        MutableComponent name = nickname.isEmpty() || !has(player, Permissions.NICK)
                ? Component.literal(original)
                : StyledText.parse(nickname, has(player, Permissions.NICK_COLOR), has(player, Permissions.NICK_FORMAT));
        // Apply hover to every segment too: parsing creates children with their own Style values.
        var hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Original name: " + original));
        name.withStyle(style -> style.withHoverEvent(hover));
        name.getSiblings().forEach(segment -> {
            if (segment instanceof MutableComponent mutable) mutable.withStyle(style -> style.withHoverEvent(hover));
        });
        return name;
    }

    public MutableComponent header(ServerPlayer player) {
        var header = Component.empty();
        String prefix = permissions.prefix(player);
        if (!StyledText.plain(prefix).isBlank()) header.append(StyledText.parse(prefix.strip(), true, true)).append(" ");
        String selected = selectedTag(player);
        var tag = catalog.find(selected);
        if (tag != null && has(player, Permissions.TAGS) && has(player, Permissions.tag(selected))) {
            header.append(StyledText.parse(tag.display(), true, true)).append(" ");
        }
        header.append("[").append(name(player)).append("]");
        return header;
    }

    public MutableComponent tabName(ServerPlayer player) {
        return tabName(player, uk.co.crimecraft.crimeserveressentials.module.afk.ManualAfkService.away(player));
    }
    public MutableComponent tabName(ServerPlayer player, boolean away) {
        var name=Component.empty();
        String prefix=permissions.prefix(player);
        if(prefix.length()>256)prefix=prefix.substring(0,256);
        if(!StyledText.plain(prefix).isBlank())name.append(StyledText.parse(prefix.strip(),true,true)).append(" ");
        if(away) {
            name.append(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.afkBadge()).append(" ");
        } else if(enabled()) {
            String selected=selectedTag(player);var tag=catalog.find(selected);
            if(tag!=null&&has(player,Permissions.TAGS)&&has(player,Permissions.tag(selected)))
                name.append(StyledText.parse(tag.display(),true,true)).append(" ");
        }
        return name.append(Component.literal(player.getGameProfile().getName()).withStyle(s->s.withColor(0xedf0f5)));
    }

    public MutableComponent message(ServerPlayer player, String text) {
        return StyledText.parse(text, has(player, Permissions.CHAT_COLOR), has(player, Permissions.CHAT_FORMAT));
    }

    private static SimpleCommandExceptionType error(String text) { return new SimpleCommandExceptionType(Component.literal(text)); }
}
