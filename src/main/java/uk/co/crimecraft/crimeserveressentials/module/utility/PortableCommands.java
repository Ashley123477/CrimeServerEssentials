package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;

public final class PortableCommands {
    private final PermissionService permissions;
    private final BooleanSupplier enabled;
    public PortableCommands(PermissionService permissions, BooleanSupplier enabled) { this.permissions = permissions; this.enabled = enabled; }
    public boolean has(CommandSourceStack source, String node) { return enabled.getAsBoolean() && permissions.has(source, node); }
    private boolean has(ServerPlayer player, String node) { return enabled.getAsBoolean() && permissions.has(player, node); }
    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        menu(dispatcher, "anvil", Permissions.ANVIL);
        menu(dispatcher, "workbench", Permissions.WORKBENCH);
        menu(dispatcher, "furnace", Permissions.FURNACE);
        for (String name : java.util.List.of("cartographytable", "grindstone", "loom", "smithingtable", "stonecutter")) menu(dispatcher, name, Permissions.PREFIX + name);
        dispatcher.register(Commands.literal("burn").requires(source -> has(source, Permissions.BURN))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> burn(context.getSource(), EntityArgument.getPlayer(context, "player"), 10))
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 300))
                                .executes(context -> burn(context.getSource(), EntityArgument.getPlayer(context, "player"), IntegerArgumentType.getInteger(context, "seconds"))))));
        dispatcher.register(Commands.literal("enderchest").requires(source -> has(source, Permissions.ENDERCHEST))
                .executes(context -> { open(context.getSource(), Permissions.ENDERCHEST); return 1; }));
    }
    private void menu(CommandDispatcher<CommandSourceStack> dispatcher, String name, String node) {
        dispatcher.register(Commands.literal(name).requires(source -> has(source, node))
                .executes(context -> { open(context.getSource(), node); return 1; }));
    }
    public void require(CommandSourceStack source, String node) throws CommandSyntaxException {
        if (!has(source, node)) throw new SimpleCommandExceptionType(Component.literal("You do not have permission to do that.")).create();
    }
    private void open(CommandSourceStack source, String node) throws CommandSyntaxException {
        require(source, node);
        var player = source.getPlayerOrException();
        var operator = player;
        player.openMenu(new SimpleMenuProvider((id, inventory, owner) -> {
            var access = ContainerLevelAccess.create(player.level(), player.blockPosition());
            String command = node.substring(Permissions.PREFIX.length());
            if (command.equals("cartographytable")) return new CartographyTableMenu(id, inventory, access) {
                @Override public boolean stillValid(Player viewer) { return viewer == operator && has(operator, node); }
            };
            if (command.equals("grindstone")) return new GrindstoneMenu(id, inventory, access) {
                @Override public boolean stillValid(Player viewer) { return viewer == operator && has(operator, node); }
            };
            if (command.equals("loom")) return new LoomMenu(id, inventory, access) {
                @Override public boolean stillValid(Player viewer) { return viewer == operator && has(operator, node); }
            };
            if (command.equals("smithingtable")) return new SmithingMenu(id, inventory, access) {
                @Override public boolean stillValid(Player viewer) { return viewer == operator && has(operator, node); }
            };
            if (command.equals("stonecutter")) return new StonecutterMenu(id, inventory, access) {
                @Override public boolean stillValid(Player viewer) { return viewer == operator && has(operator, node); }
            };
            if (node.equals(Permissions.ANVIL)) return new AnvilMenu(id, inventory, ContainerLevelAccess.NULL) {
                @Override public boolean stillValid(Player viewer) { return viewer == operator && has(operator, node); }
                @Override public void removed(Player viewer) { super.removed(viewer); clearContainer(viewer, inputSlots); }
            };
            if (node.equals(Permissions.WORKBENCH)) return new CraftingMenu(id, inventory, ContainerLevelAccess.create(player.level(), player.blockPosition())) {
                @Override public boolean stillValid(Player viewer) { return viewer == player && has(player, node); }
            };
            if (node.equals(Permissions.ENDERCHEST)) return new ChestMenu(MenuType.GENERIC_9x3, id, inventory, player.getEnderChestInventory(), 3) {
                @Override public boolean stillValid(Player viewer) { return viewer == player && has(player, node); }
            };
            var furnace = new VirtualFurnace();
            return new FurnaceMenu(id, inventory, furnace, furnace.data) {
                { var result = new FurnaceResultSlot(player, furnace, 2, 116, 35) {
                    @Override public void onTake(Player viewer, net.minecraft.world.item.ItemStack stack) { super.onTake(viewer, stack); furnace.award(player); }
                }; result.index = 2; slots.set(2, result); }
                @Override public boolean stillValid(Player viewer) { return viewer == player && has(player, node); }
                @Override public void broadcastChanges() { if (has(player, node)) furnace.tick(player.level()); super.broadcastChanges(); }
                @Override public void removed(Player viewer) { super.removed(viewer); furnace.close(player); }
            };
        }, Component.literal(node.substring(Permissions.PREFIX.length()))));
    }
    int burn(CommandSourceStack source, ServerPlayer target, int seconds) throws CommandSyntaxException {
        require(source, Permissions.BURN);
        if (seconds < 1 || seconds > 300 || !target.isAlive()) throw new SimpleCommandExceptionType(Component.literal("The target must be alive; duration must be 1-300 seconds.")).create();
        target.igniteForSeconds(seconds);
        source.sendSuccess(() -> uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME","Set " + target.getGameProfile().getName() + " on fire for " + seconds + " seconds."), false);
        return 1;
    }
}
