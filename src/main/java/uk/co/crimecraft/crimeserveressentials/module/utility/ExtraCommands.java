package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import uk.co.crimecraft.crimeserveressentials.module.chat.StyledText;
import static uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.*;

public final class ExtraCommands {
    private final PermissionService permissions;
    private final BooleanSupplier enabled;
    private record ClearRequest(UUID target, ListTag contents, String token, long expires) {}
    private final Map<String, ClearRequest> clears = new HashMap<>();
    private final java.util.function.Function<ServerPlayer,java.util.concurrent.CompletableFuture<Long>> clearBackup;
    public ExtraCommands(PermissionService permissions, BooleanSupplier enabled) { this(permissions, enabled, uk.co.crimecraft.crimeserveressentials.module.snapshot.SnapshotModule::beforeClear); }
    ExtraCommands(PermissionService permissions, BooleanSupplier enabled, java.util.function.Function<ServerPlayer,java.util.concurrent.CompletableFuture<Long>> clearBackup) { this.permissions = permissions; this.enabled = enabled; this.clearBackup = clearBackup; }
    boolean has(CommandSourceStack source, String name) { return enabled.getAsBoolean() && permissions.has(source, Permissions.PREFIX + name); }
    void require(CommandSourceStack source, String name) throws CommandSyntaxException { if (!has(source, name)) throw error("You do not have permission to do that."); }
    private com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> root(String name) { return Commands.literal(name).requires(s -> has(s, name)); }
    private String actor(CommandSourceStack source) { return source.getEntity() == null ? "console" : source.getEntity().getUUID().toString(); }
    private ServerPlayer target(CommandSourceStack source, String name, String node) throws CommandSyntaxException {
        require(source, node); var target = name == null ? source.getPlayerOrException() : online(source.getServer(), name);
        if (source.getEntity() != target && !has(source, node + ".others")) throw error("You do not have permission to target another player."); return target;
    }
    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(root("clearinventory").executes(c -> clear(c.getSource(), null, null))
                .then(Commands.literal("confirm").then(Commands.argument("token", StringArgumentType.word()).executes(c -> clear(c.getSource(), null, StringArgumentType.getString(c, "token")))))
                .then(Commands.argument("player", StringArgumentType.word()).executes(c -> clear(c.getSource(), StringArgumentType.getString(c,"player"), null))));
        for (String alias : List.of("disposal", "trash")) dispatcher.register(Commands.literal(alias).requires(s -> has(s,"disposal")).executes(c -> trash(c.getSource())));
        var exp = root("exp");
        for (String mode : List.of("set", "add")) exp.then(Commands.literal(mode)
                .then(Commands.argument("levels", IntegerArgumentType.integer(mode.equals("set") ? 0 : -10000, 10000))
                        .executes(c -> xp(c.getSource(), mode, IntegerArgumentType.getInteger(c,"levels"), null))
                        .then(Commands.argument("player", StringArgumentType.word()).executes(c -> xp(c.getSource(),mode,IntegerArgumentType.getInteger(c,"levels"),StringArgumentType.getString(c,"player"))))));
        exp.executes(c -> { var p = c.getSource().getPlayerOrException(); require(c.getSource(),"exp"); return reply(c.getSource(),"Level " + p.experienceLevel + ", progress " + Math.round(p.experienceProgress * 100) + "%"); }); dispatcher.register(exp);
        dispatcher.register(root("hat").executes(c -> hat(c.getSource())));
        dispatcher.register(root("itemdb").executes(c -> {
            require(c.getSource(),"itemdb"); var stack = held(c.getSource());
            String components=stack.getComponents().toString(); if(components.length()>1200)components=components.substring(0,1200)+"...";
            return reply(c.getSource(), BuiltInRegistries.ITEM.getKey(stack.getItem()) + " | count " + stack.getCount() + "/" + stack.getMaxStackSize() + " | damage " + stack.getDamageValue() + "/" + stack.getMaxDamage() + " | components " + components);
        }));
        for (String name : List.of("itemname", "itemlore")) dispatcher.register(root(name)
                .then(Commands.literal("clear").executes(c -> text(c.getSource(),name,"",true)))
                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(c -> text(c.getSource(),name,StringArgumentType.getString(c,"text"),false))));
        dispatcher.register(root("firework").then(Commands.literal("power").then(Commands.argument("power", IntegerArgumentType.integer(0,3)).executes(c -> {
            require(c.getSource(),"firework"); var stack = held(c.getSource()); if (!stack.is(Items.FIREWORK_ROCKET)) throw error("Hold a firework rocket.");
            var old = stack.getOrDefault(DataComponents.FIREWORKS, new Fireworks(1,List.of()));
            stack.set(DataComponents.FIREWORKS, new Fireworks(IntegerArgumentType.getInteger(c,"power"), old.explosions()));
            c.getSource().getPlayerOrException().getInventory().setChanged(); return reply(c.getSource(),"Firework flight power updated.");
        }))));
        uk.co.crimecraft.crimeserveressentials.module.utility.CommandRoots.remove(dispatcher.getRoot(), "kill");
        dispatcher.register(root("kill").executes(c -> kill(c.getSource(),null))
                .then(Commands.argument("player",StringArgumentType.word()).executes(c -> kill(c.getSource(),StringArgumentType.getString(c,"player")))));
        CommandRoots.remove(dispatcher.getRoot(),"list");
        dispatcher.register(root("list").executes(c -> {
            require(c.getSource(),"list");var players=c.getSource().getServer().getPlayerList().getPlayers().stream()
                    .filter(p->!PlayerState.hiddenFrom(p,c.getSource().getEntity())).map(p->p.getGameProfile().getName()).toList();
            return reply(c.getSource(),players.size()+" online: "+String.join(", ",players));
        }));
        dispatcher.register(root("sudo").then(Commands.argument("player",StringArgumentType.word()).then(Commands.argument("command",StringArgumentType.greedyString()).executes(c -> {
            require(c.getSource(),"sudo"); var player = online(c.getSource().getServer(),StringArgumentType.getString(c,"player"));
            if (permissions.has(player,Permissions.PREFIX + "sudo.exempt")) throw error("That player is protected from sudo.");
            String command = StringArgumentType.getString(c,"command"); if (command.startsWith("/")) command = command.substring(1);
            if (command.isBlank() || command.length() > 2048 || command.split(" ",2)[0].equalsIgnoreCase("sudo")) throw error("Invalid command or nested sudo.");
            com.mojang.logging.LogUtils.getLogger().info("{} used sudo on {}", c.getSource().getTextName(), player.getGameProfile().getName());
            // No OP/permission escalation: the target's vanilla OP level is dropped, so only their LuckPerms grants apply.
            c.getSource().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(0), command);
            return reply(c.getSource(),"Command dispatched as " + player.getGameProfile().getName() + " using their permissions.");
        }))));
    }
    int clear(CommandSourceStack source, String name, String token) throws CommandSyntaxException {
        require(source,"clearinventory"); String key = actor(source);
        if (token == null) {
            var player = target(source,name,"clearinventory");
            String nonce = UUID.randomUUID().toString().substring(0,8);
            clears.put(key,new ClearRequest(player.getUUID(),player.getInventory().save(new ListTag()),nonce,System.nanoTime()+30_000_000_000L));
            return reply(source,"This deletes ALL main inventory, armour and offhand items of " + player.getGameProfile().getName() + ". Curios and ender chest are excluded. Within 30s run /clearinventory confirm " + nonce);
        }
        var request = clears.remove(key);
        if (request == null || !request.token.equals(token) || System.nanoTime() > request.expires) throw error("Invalid or expired confirmation; request again.");
        var player = source.getServer().getPlayerList().getPlayer(request.target);
        if (player == null) throw error("Target is no longer online.");
        target(source,player.getGameProfile().getName(),"clearinventory");
        player.closeContainer();
        if (!request.contents.equals(player.getInventory().save(new ListTag()))) throw error("Inventory changed since confirmation was requested; nothing cleared. Request again.");
        var backup = clearBackup.apply(player);
        if (backup == null) return applyClear(source, player, "");
        var issuer = source.getEntity(); var server = source.getServer();
        reply(source,"Saving inventory backup before clearing...");
        backup.whenComplete((id, failure) -> server.execute(() -> {
            if (issuer instanceof ServerPlayer staff && server.getPlayerList().getPlayer(staff.getUUID()) != staff) return;
            try {
                if (failure != null) throw error("Backup failed; nothing cleared. Check /cse doctor.");
                if (System.nanoTime() > request.expires || server.getPlayerList().getPlayer(player.getUUID()) != player || !player.isAlive()) throw error("Clear cancelled: confirmation expired or target session changed. Backup #" + id);
                target(source, player.getGameProfile().getName(), "clearinventory");
                player.closeContainer();
                if (!request.contents.equals(player.getInventory().save(new ListTag()))) throw error("Inventory changed while saving backup; nothing cleared. Backup #" + id);
                applyClear(source, player, " Previous contents: backup #" + id + ".");
            } catch (CommandSyntaxException cancelled) { source.sendFailure(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.error(cancelled.getRawMessage().getString())); }
        }));
        return 1;
    }
    private int applyClear(CommandSourceStack source, ServerPlayer player, String backup) {
        player.getInventory().clearContent(); player.getInventory().setChanged(); player.inventoryMenu.broadcastChanges();
        com.mojang.logging.LogUtils.getLogger().info("{} cleared inventory of {}{}",source.getTextName(),player.getGameProfile().getName(),backup);
        return reply(source,"Cleared inventory of " + player.getGameProfile().getName() + "." + backup);
    }
    int trash(CommandSourceStack source) throws CommandSyntaxException {
        require(source,"disposal"); var player = source.getPlayerOrException(); var items = new SimpleContainer(54);
        player.openMenu(new SimpleMenuProvider((id,inventory,owner) -> new ChestMenu(MenuType.GENERIC_9x6,id,inventory,items,6) {
            @Override public boolean stillValid(Player viewer) { return viewer == player && enabled.getAsBoolean() && permissions.has(player,Permissions.PREFIX+"disposal"); }
            @Override public void removed(Player viewer) { super.removed(viewer); items.clearContent(); }
        },Component.literal("Trash - items deleted on close")));
        return reply(source,"Items placed in Trash are permanently deleted when you close it.");
    }
    int xp(CommandSourceStack source, String mode, int levels, String name) throws CommandSyntaxException {
        var player = target(source,name,"exp");
        long result = mode.equals("set") ? levels : (long)player.experienceLevel + levels;
        if (result < 0 || result > 10000) throw error("Resulting level must be 0-10000.");
        player.setExperienceLevels((int)result); player.setExperiencePoints(0);
        player.totalExperience = totalXp((int)result);
        return reply(source,"Set " + player.getGameProfile().getName() + " to level " + result + " (progress reset).");
    }
    static int totalXp(int level) { return (int)(level <= 16 ? level*level+6L*level : level <= 31 ? (5L*level*level-81L*level+720)/2 : (9L*level*level-325L*level+4440)/2); }
    private ItemStack held(CommandSourceStack source) throws CommandSyntaxException { var stack = source.getPlayerOrException().getMainHandItem(); if (stack.isEmpty()) throw error("Hold an item in your main hand."); return stack; }
    int hat(CommandSourceStack source) throws CommandSyntaxException {
        require(source,"hat"); var player = source.getPlayerOrException(); var held = held(source);
        if (held.getCount() != 1) throw error("Hold exactly one item; helmet and held item will be swapped.");
        var old = player.getItemBySlot(EquipmentSlot.HEAD);
        if (net.minecraft.world.item.enchantment.EnchantmentHelper.has(old,net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE) && !player.isCreative()) throw error("Your helmet cannot be removed.");
        player.setItemSlot(EquipmentSlot.HEAD,held); player.setItemInHand(InteractionHand.MAIN_HAND,old); player.getInventory().setChanged(); return reply(source,"Hat equipped; previous helmet moved to your hand.");
    }
    private int text(CommandSourceStack source,String name,String value,boolean clear) throws CommandSyntaxException {
        require(source,name); var stack = held(source);
        if (value.length() > 1024) throw error("Text is limited to 1024 characters.");
        if (clear) stack.remove(name.equals("itemname") ? DataComponents.CUSTOM_NAME : DataComponents.LORE);
        else if (name.equals("itemname")) stack.set(DataComponents.CUSTOM_NAME,StyledText.parse(value,has(source,"chat.color"),has(source,"chat.format")));
        else { var lines = Arrays.stream(value.split("\\|",-1)).map(line -> (Component)StyledText.parse(line,has(source,"chat.color"),has(source,"chat.format"))).toList(); if (lines.size()>10) throw error("Maximum 10 lore lines; separate them with |."); stack.set(DataComponents.LORE,new ItemLore(lines)); }
        source.getPlayerOrException().getInventory().setChanged(); return reply(source,"Item text updated.");
    }
    private int kill(CommandSourceStack source,String name) throws CommandSyntaxException { var player = target(source,name,"kill"); player.kill(); return reply(source,"Killed " + player.getGameProfile().getName() + "."); }
    public void registerEvents(IEventBus bus) {
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> clears.remove(e.getEntity().getUUID().toString()));
        bus.addListener((ServerStoppedEvent e) -> clears.clear());
    }
}
