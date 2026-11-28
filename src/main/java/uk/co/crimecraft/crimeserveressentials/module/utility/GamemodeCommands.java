package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;

public final class GamemodeCommands {
    private final PermissionService permissions;
    private final BooleanSupplier enabled;
    public GamemodeCommands(PermissionService permissions, BooleanSupplier enabled) { this.permissions = permissions; this.enabled = enabled; }
    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        register(dispatcher, "gmc", GameType.CREATIVE);
        register(dispatcher, "gms", GameType.SURVIVAL);
        register(dispatcher, "gmsp", GameType.SPECTATOR);
        register(dispatcher, "gma", GameType.ADVENTURE);
    }
    private void register(CommandDispatcher<CommandSourceStack> dispatcher, String alias, GameType type) {
        String node = Permissions.gamemode(type);
        dispatcher.register(Commands.literal(alias).requires(source -> enabled.getAsBoolean() && permissions.has(source, node))
                .executes(context -> change(context.getSource(), context.getSource().getPlayerOrException(), type, false))
                .then(Commands.argument("player", EntityArgument.player())
                        .requires(source -> permissions.has(source, Permissions.others(node)))
                        .executes(context -> change(context.getSource(), EntityArgument.getPlayer(context, "player"), type, true))));
    }
    private int change(CommandSourceStack source, net.minecraft.server.level.ServerPlayer target, GameType type, boolean targeted)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String node = Permissions.gamemode(type);
        if (!enabled.getAsBoolean() || !permissions.has(source, node) || targeted && !permissions.has(source, Permissions.others(node)))
            throw new SimpleCommandExceptionType(Component.literal("You do not have permission to do that.")).create();
        target.setGameMode(type);
        source.sendSuccess(() -> uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME","Gamemode set to " + type.getName() + " for " + target.getGameProfile().getName() + "."), false);
        return 1;
    }
}
