package uk.co.crimecraft.crimeserveressentials.module.chat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import uk.co.crimecraft.crimeserveressentials.module.chat.network.TagNetwork;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;

public final class ChatCommands {
    private static final SimpleCommandExceptionType DENIED = new SimpleCommandExceptionType(Component.literal("You do not have permission to do that."));
    private final ChatService service;

    public ChatCommands(ChatService service) { this.service = service; }

    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("tags").requires(source -> service.has(source, Permissions.TAGS))
                .executes(context -> openTags(context, ""))
                .then(Commands.literal("search").requires(source -> service.has(source, Permissions.TAGS_SEARCH))
                        .then(Commands.argument("query", StringArgumentType.greedyString())
                                .executes(context -> openTags(context, StringArgumentType.getString(context, "query")))))
                .then(Commands.literal("clear").executes(context -> {
                    service.clearTag(context.getSource().getPlayerOrException());
                    context.getSource().sendSuccess(() -> uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME","Tag cleared."), false);
                    return 1;
                }))
                .then(Commands.literal("select").then(Commands.argument("tag", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            var player = context.getSource().getPlayer();
                            if (player != null) service.catalog().search(builder.getRemaining()).stream()
                                    .filter(tag -> service.has(player, Permissions.tag(tag.id()))).forEach(tag -> builder.suggest(tag.id()));
                            return builder.buildFuture();
                        })
                        .executes(context -> {
                            var player = context.getSource().getPlayerOrException();
                            service.selectTag(player, StringArgumentType.getString(context, "tag"));
                            context.getSource().sendSuccess(() -> uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME","Tag selected."), false);
                            return 1;
                        }))));
        dispatcher.register(Commands.literal("nick").requires(source -> service.has(source, Permissions.NICK))
                .then(Commands.argument("nickname", StringArgumentType.string()).executes(context -> nickname(context, false))
                        .then(Commands.argument("player", EntityArgument.player())
                                .requires(source -> service.has(source, Permissions.others(Permissions.NICK)))
                                .executes(context -> nickname(context, true)))));
    }

    private int openTags(CommandContext<CommandSourceStack> context, String query) throws CommandSyntaxException {
        if (!service.has(context.getSource(), Permissions.TAGS) || (!query.isEmpty() && !service.has(context.getSource(), Permissions.TAGS_SEARCH))) throw DENIED.create();
        TagNetwork.open(context.getSource().getPlayerOrException(), service, query);
        return 1;
    }

    private int nickname(CommandContext<CommandSourceStack> context, boolean targeted) throws CommandSyntaxException {
        var source = context.getSource();
        if (targeted && !service.has(source, Permissions.others(Permissions.NICK))) throw DENIED.create();
        var target = targeted ? EntityArgument.getPlayer(context, "player") : source.getPlayerOrException();
        service.nickname(source, target, StringArgumentType.getString(context, "nickname"));
        source.sendSuccess(() -> uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME","Nickname updated for " + target.getGameProfile().getName() + "."), false);
        return 1;
    }
}
