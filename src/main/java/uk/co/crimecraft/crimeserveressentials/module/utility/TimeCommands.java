package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;

/** Time shortcuts use vanilla /time set values and apply to all server dimensions. */
public final class TimeCommands {
    private final PermissionService permissions;
    private final BooleanSupplier enabled;

    public TimeCommands(PermissionService permissions, BooleanSupplier enabled) {
        this.permissions = permissions;
        this.enabled = enabled;
    }

    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        register(dispatcher, "day", 1000, Permissions.TIME_DAY);
        register(dispatcher, "night", 13000, Permissions.TIME_NIGHT);
        register(dispatcher, "midnight", 18000, Permissions.TIME_MIDNIGHT);
        register(dispatcher, "noon", 6000, Permissions.TIME_NOON);
    }

    private void register(CommandDispatcher<CommandSourceStack> dispatcher, String name, int ticks, String node) {
        dispatcher.register(Commands.literal(name)
                .requires(source -> enabled.getAsBoolean() && permissions.has(source, node))
                .executes(context -> set(context.getSource(), name, ticks, node)));
    }

    private int set(CommandSourceStack source, String name, int ticks, String node) throws CommandSyntaxException {
        if (!enabled.getAsBoolean() || !permissions.has(source, node))
            throw CommandSupport.error("You do not have permission to do that.");
        for (var level : source.getServer().getAllLevels()) level.setDayTime(ticks);
        return CommandSupport.reply(source, "Time set to " + name + " (" + ticks + " ticks) across all server dimensions.");
    }
}
