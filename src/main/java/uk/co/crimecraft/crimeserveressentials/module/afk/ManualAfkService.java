package uk.co.crimecraft.crimeserveressentials.module.afk;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.*;

public final class ManualAfkService {
    private static ManualAfkService active;
    private final ManualAfkState state = new ManualAfkState();
    private final PermissionService permissions;
    private final BooleanSupplier enabled;
    private final java.util.function.LongSupplier clock;
    public ManualAfkService(PermissionService permissions, BooleanSupplier enabled) { this(permissions, enabled, System::nanoTime); }
    ManualAfkService(PermissionService permissions, BooleanSupplier enabled, java.util.function.LongSupplier clock) {
        this.permissions = permissions; this.enabled = enabled; this.clock = clock; active = this;
    }
    public boolean isAway(ServerPlayer player) { return enabled.getAsBoolean() && permissions.has(player, Permissions.AFK) && state.isAway(player.getUUID()); }
    public static boolean away(ServerPlayer player) { return active != null && active.isAway(player); }
    public void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("afk").requires(source -> enabled.getAsBoolean() && permissions.has(source, Permissions.AFK))
                .executes(context -> {
                    var source = context.getSource();
                    if (!enabled.getAsBoolean() || !permissions.has(source, Permissions.AFK))
                        throw new SimpleCommandExceptionType(error("You do not have permission to do that.")).create();
                    var player = source.getPlayerOrException();
                    var change = state.toggle(player.getUUID(), clock.getAsLong());
                    if (!change.accepted()) { source.sendFailure(error("Wait 5 seconds between /afk toggles.")); return 0; }
                    publish(player, change);
                    return 1;
                }));
    }
    public void registerEvents(IEventBus bus) {
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> state.remove(event.getEntity().getUUID()));
        bus.addListener((ServerStoppedEvent event) -> state.clear());
        bus.addListener((ServerTickEvent.Post event) -> tick(event.getServer()));
    }
    void tick(net.minecraft.server.MinecraftServer server) {
        for (var player : server.getPlayerList().getPlayers())
            if (state.isAway(player.getUUID()) && !isAway(player)) publish(player, state.activity(player.getUUID(), clock.getAsLong()));
    }
    public static void activity(ServerPlayer player) {
        var service = active;
        if (service != null) {
            var change = service.state.activity(player.getUUID(), service.clock.getAsLong());
            if (change.accepted()) service.publish(player, change);
        }
    }
    private void publish(ServerPlayer player, ManualAfkState.Change change) {
        if (change.announce() && !uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState.vanished(player.getUUID())) player.getServer().getPlayerList().broadcastSystemMessage(
                notice("CRIME",player.getGameProfile().getName() + (change.away() ? " is now AFK." : " is no longer AFK.")), false);
        else player.sendSystemMessage(notice("CRIME",change.away() ? "You are now AFK." : "You are no longer AFK."));
    }
}
