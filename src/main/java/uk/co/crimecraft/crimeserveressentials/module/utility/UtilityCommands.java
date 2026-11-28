package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import java.util.function.BooleanSupplier;

public final class UtilityCommands {
    private static final SimpleCommandExceptionType DENIED = error("You do not have permission to do that.");
    private static final SimpleCommandExceptionType TARGET_DENIED = error("That player needs the corresponding movement permission first.");
    private static final SimpleCommandExceptionType DEAD = error("That player must be alive.");
    private static final SimpleCommandExceptionType NOT_REPAIRABLE = error("The held item is not damaged or cannot be repaired.");
    private final PermissionService permissions;
    private final MovementState movement;
    private final BooleanSupplier enabled;
    private final java.util.function.LongSupplier clock;
    private final java.util.function.IntSupplier cooldown;
    private Integer loadedCooldown;

    public UtilityCommands(PermissionService permissions, MovementState movement) {
        this(permissions, movement, () -> EssentialsConfig.UTILITIES_ENABLED.get());
    }

    UtilityCommands(PermissionService permissions, MovementState movement, BooleanSupplier enabled) {
        this(permissions,movement,enabled,System::currentTimeMillis,()->EssentialsConfig.FEED_COOLDOWN_SECONDS.get());
    }
    UtilityCommands(PermissionService permissions,MovementState movement,BooleanSupplier enabled,java.util.function.LongSupplier clock,java.util.function.IntSupplier cooldown) {
        this.permissions = permissions;
        this.movement = movement;
        this.enabled = enabled;
        this.clock=clock;this.cooldown=cooldown;
    }
    public Runnable prepareReload(java.nio.file.Path path){
        try(var file=com.electronwill.nightconfig.core.file.CommentedFileConfig.of(path)){
            file.load();Object value=file.get("essentials.feedCooldownSeconds");
            if(!(value instanceof Integer seconds)||seconds<0||seconds>604800)throw new IllegalArgumentException("essentials.feedCooldownSeconds must be 0–604800.");
            return ()->loadedCooldown=seconds;
        }
    }

    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(fly());
        var speed = Commands.literal("speed").requires(source -> enabled.getAsBoolean() && (permissions.has(source, Permissions.SPEED_FLY)
                || permissions.has(source, Permissions.SPEED_WALK)));
        speed.then(Commands.argument("speed", IntegerArgumentType.integer(0, 10))
                .executes(this::automaticSpeed));
        speed.then(speedBranch("fly", true, Permissions.SPEED_FLY));
        speed.then(speedBranch("walk", false, Permissions.SPEED_WALK));
        dispatcher.register(speed);
        dispatcher.register(action("heal", Permissions.HEAL, this::heal));
        dispatcher.register(action("feed", Permissions.FEED, this::feed));
        dispatcher.register(action("repair", Permissions.REPAIR, this::repair));
    }

    private LiteralArgumentBuilder<CommandSourceStack> fly() {
        var command = Commands.literal("fly").requires(source -> enabled.getAsBoolean() && permissions.has(source, Permissions.FLY))
                .executes(context -> fly(context, false, null));
        command.then(Commands.literal("on").executes(context -> fly(context, false, true))
                .then(Commands.argument("player", EntityArgument.player())
                        .requires(source -> permissions.has(source, Permissions.others(Permissions.FLY)))
                        .executes(context -> fly(context, true, true))));
        command.then(Commands.literal("off").executes(context -> fly(context, false, false))
                .then(Commands.argument("player", EntityArgument.player())
                        .requires(source -> permissions.has(source, Permissions.others(Permissions.FLY)))
                        .executes(context -> fly(context, true, false))));
        command.then(Commands.argument("player", EntityArgument.player())
                .requires(source -> permissions.has(source, Permissions.others(Permissions.FLY)))
                .executes(context -> fly(context, true, null))
                .then(Commands.literal("on").executes(context -> fly(context, true, true)))
                .then(Commands.literal("off").executes(context -> fly(context, true, false))));
        return command;
    }

    private int fly(CommandContext<CommandSourceStack> context, boolean targeted, Boolean requested) throws CommandSyntaxException {
        var target = target(context, targeted, Permissions.FLY);
        boolean enabled = requested != null ? requested : !movement.hasFlight(target);
        if (enabled) {
            requireAlive(target);
            if (!permissions.has(target, Permissions.FLY)) throw TARGET_DENIED.create();
        }
        movement.flight(target, enabled);
        notify(context.getSource(), target, "Flight " + (enabled ? "enabled" : "disabled"));
        return 1;
    }

    private LiteralArgumentBuilder<CommandSourceStack> speedBranch(String type, boolean flying, String node) {
        return Commands.literal(type).requires(source -> permissions.has(source, node))
                .then(Commands.argument("speed", IntegerArgumentType.integer(0, 10))
                        .executes(context -> speed(context, false, flying, node))
                        .then(Commands.argument("player", EntityArgument.player())
                                .requires(source -> permissions.has(source, Permissions.others(node)))
                                .executes(context -> speed(context, true, flying, node))));
    }

    private int speed(CommandContext<CommandSourceStack> context, boolean targeted, boolean flying, String node) throws CommandSyntaxException {
        var target = target(context, targeted, node);
        requireAlive(target);
        if (!permissions.has(target, node)) throw TARGET_DENIED.create();
        int speed = IntegerArgumentType.getInteger(context, "speed");
        movement.speed(target, flying, speed);
        notify(context.getSource(), target, (flying ? "Fly" : "Walk") + " speed set to " + speed);
        return 1;
    }

    private int automaticSpeed(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        boolean flying = context.getSource().getPlayerOrException().getAbilities().flying;
        return speed(context, false, flying, flying ? Permissions.SPEED_FLY : Permissions.SPEED_WALK);
    }

    private LiteralArgumentBuilder<CommandSourceStack> action(String name, String node, PlayerAction action) {
        return Commands.literal(name).requires(source -> enabled.getAsBoolean() && permissions.has(source, node))
                .executes(context -> apply(context, false, node, action))
                .then(Commands.argument("player", EntityArgument.player())
                        .requires(source -> permissions.has(source, Permissions.others(node)))
                        .executes(context -> apply(context, true, node, action)));
    }

    private int apply(CommandContext<CommandSourceStack> context, boolean targeted, String node, PlayerAction action) throws CommandSyntaxException {
        var target = target(context, targeted, node);
        requireAlive(target);
        boolean limited=node.equals(Permissions.FEED)&&context.getSource().getEntity() instanceof ServerPlayer&&!permissions.has(context.getSource(),Permissions.PREFIX+"feed.cooldown.bypass");
        if(limited)checkFeed(context.getSource().getPlayerOrException());
        String message = action.apply(target);
        if(limited){var actor=context.getSource().getPlayerOrException();var data=AdminData.get(actor.getServer());data.player(actor.getUUID()).putLong("feedLastUsedAt",clock.getAsLong());data.setDirty();}
        notify(context.getSource(), target, message);
        return 1;
    }
    private void checkFeed(ServerPlayer actor)throws CommandSyntaxException{
        int seconds=loadedCooldown==null?cooldown.getAsInt():loadedCooldown;
        var meta=permissions.meta(actor,"feed-cooldown-seconds");
        if(meta.isPresent()){
            String value=meta.get().trim();
            if(!value.matches("[0-9]{1,6}")||Integer.parseInt(value)>604800)throw error("Invalid feed-cooldown-seconds metadata. Ask staff to set an integer from 0 to 604800.").create();
            seconds=Integer.parseInt(value);
        }
        long interval=seconds*1000L;
        var data=AdminData.get(actor.getServer()).player(actor.getUUID());
        if(interval<=0||!data.contains("feedLastUsedAt"))return;
        long elapsed=Math.max(0,clock.getAsLong()-data.getLong("feedLastUsedAt"));long remaining=interval-elapsed;
        if(remaining>0)throw error("Wait "+((remaining+999)/1000)+" seconds before using /feed again.").create();
    }

    private ServerPlayer target(CommandContext<CommandSourceStack> context, boolean targeted, String node) throws CommandSyntaxException {
        var source = context.getSource();
        // Recheck at execution as cached Brigadier command trees can outlive a permission change.
        if (!enabled.getAsBoolean() || !permissions.has(source, node) || (targeted && !permissions.has(source, Permissions.others(node)))) throw DENIED.create();
        return targeted ? EntityArgument.getPlayer(context, "player") : source.getPlayerOrException();
    }

    private String heal(ServerPlayer target) {
        target.setHealth(target.getMaxHealth());
        target.clearFire();
        return "Health restored";
    }

    private String feed(ServerPlayer target) {
        target.getFoodData().setFoodLevel(20);
        target.getFoodData().setSaturation(20);
        target.getFoodData().setExhaustion(0);
        return "Hunger restored";
    }

    private String repair(ServerPlayer target) throws CommandSyntaxException {
        var held = target.getMainHandItem();
        if (!held.isDamageableItem() || !held.isDamaged()) throw NOT_REPAIRABLE.create();
        held.setDamageValue(0);
        target.containerMenu.broadcastChanges();
        return "Held item repaired";
    }

    private static void notify(CommandSourceStack source, ServerPlayer target, String message) {
        source.sendSuccess(() -> uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME",message + " for " + target.getGameProfile().getName() + "."), false);
        if (source.getEntity() != target) target.sendSystemMessage(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME",message + "."));
    }

    private static void requireAlive(ServerPlayer player) throws CommandSyntaxException {
        if (!player.isAlive()) throw DEAD.create();
    }

    private static SimpleCommandExceptionType error(String message) {
        return new SimpleCommandExceptionType(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.error(message));
    }

    @FunctionalInterface
    private interface PlayerAction { String apply(ServerPlayer player) throws CommandSyntaxException; }
}
