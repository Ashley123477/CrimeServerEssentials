package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.time.Instant;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.resources.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.*;

public final class TravelCommands {
    private final PermissionService permissions; private final BooleanSupplier enabled;
    private final BackService back;
    public TravelCommands(PermissionService permissions, BooleanSupplier enabled) { this(permissions, enabled, new BackService(enabled)); }
    TravelCommands(PermissionService permissions, BooleanSupplier enabled, BackService back) { this.permissions=permissions;this.enabled=enabled;this.back=back; }
    private boolean has(CommandSourceStack s,String node) { return enabled.getAsBoolean() && permissions.has(s,Permissions.PREFIX+node); }
    private void require(CommandSourceStack s,String node) throws CommandSyntaxException { if (!has(s,node)) throw error("You do not have permission to do that."); }
    private com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> root(String name) { return Commands.literal(name).requires(s -> has(s,name)); }
    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(root("back").executes(c -> {
            require(c.getSource(),"back");
            back.goBack(c.getSource().getPlayerOrException());
            return reply(c.getSource(),"Returned to your previous location.");
        }));
        dispatcher.register(root("discord").executes(c -> {
            require(c.getSource(),"discord"); String url = EssentialsConfig.DISCORD_URL.get();
            if (!url.matches("https://(discord\\.gg/|discord\\.com/invite/)[A-Za-z0-9-]+")) throw error("No valid Discord invite is configured.");
            c.getSource().sendSuccess(() -> Component.literal(url).withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL,url))),false); return 1;
        }));
        dispatcher.register(root("setspawn").executes(c -> {
            require(c.getSource(),"setspawn"); var player=c.getSource().getPlayerOrException(); var tag=location(player); AdminData.get(player.getServer()).spawn(tag);
            // SavedData is explicitly flushed for this administrative write.
            player.getServer().overworld().getDataStorage().save(); return reply(c.getSource(),"Server spawn saved in " + player.level().dimension().location() + ".");
        }));
        dispatcher.register(root("spawn").executes(c -> spawn(c.getSource(),null)).then(Commands.argument("player",StringArgumentType.word()).executes(c -> spawn(c.getSource(),StringArgumentType.getString(c,"player")))));
        dispatcher.register(root("top").executes(c -> {
            require(c.getSource(),"top"); top(c.getSource().getPlayerOrException());
            return reply(c.getSource(),"Teleported to the highest safe surface.");
        }));
        dispatcher.register(root("near").executes(c -> near(c.getSource(),100)).then(Commands.argument("radius",IntegerArgumentType.integer(1,1000)).executes(c -> near(c.getSource(),IntegerArgumentType.getInteger(c,"radius")))));
        dispatcher.register(root("seen").then(Commands.argument("player",StringArgumentType.word()).executes(c -> {
            require(c.getSource(),"seen"); var profile=profile(c.getSource().getServer(),StringArgumentType.getString(c,"player")); var online=c.getSource().getServer().getPlayerList().getPlayer(profile.getId());
            if (online!=null && !PlayerState.hiddenFrom(online,c.getSource().getEntity())) return reply(c.getSource(),profile.getName()+" is online.");
            long last=AdminData.get(c.getSource().getServer()).player(profile.getId()).getLong("lastSeen");
            return reply(c.getSource(),profile.getName()+ (last==0 ? ": no recorded logout." : " last seen " + Instant.ofEpochMilli(last) + "."));
        })));
        dispatcher.register(root("tpoffline").then(Commands.argument("player",StringArgumentType.word()).executes(c -> {
            require(c.getSource(),"tpoffline"); var server=c.getSource().getServer(); var profile=profile(server,StringArgumentType.getString(c,"player"));
            if (server.getPlayerList().getPlayer(profile.getId())!=null) throw error("Target is online; use normal teleport commands.");
            CompoundTag tag;
            try { tag=new OfflineInventory(server.getWorldPath(LevelResource.PLAYER_DATA_DIR),profile.getId()).data(); } catch (java.io.IOException e) { throw error("Cannot read saved location: "+e.getMessage()); }
            var pos=tag.getList("Pos",Tag.TAG_DOUBLE); var rot=tag.getList("Rotation",Tag.TAG_FLOAT); if(pos.size()!=3)throw error("Invalid saved position.");
            var level=level(server,tag.getString("Dimension")); teleport(c.getSource().getPlayerOrException(),level,new Vec3(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2)),rot.size()==2?rot.getFloat(0):0,rot.size()==2?rot.getFloat(1):0);
            return reply(c.getSource(),"Teleported to " + profile.getName() + "'s saved position; target data was not changed.");
        })));
    }
    private int spawn(CommandSourceStack source,String name) throws CommandSyntaxException {
        require(source,"spawn"); var player=name==null?source.getPlayerOrException():online(source.getServer(),name);
        if(source.getEntity()!=player&&!has(source,"spawn.others"))throw error("Missing spawn.others permission.");
        var tag=AdminData.get(source.getServer()).spawn();
        if(tag.isEmpty()) { var world=source.getServer().overworld(); var pos=world.getSharedSpawnPos(); teleport(player,world,Vec3.atBottomCenterOf(pos),world.getSharedSpawnAngle(),0); }
        else teleport(player,level(source.getServer(),tag.getString("dimension")),new Vec3(tag.getDouble("x"),tag.getDouble("y"),tag.getDouble("z")),tag.getFloat("yaw"),tag.getFloat("pitch"));
        return reply(source,"Teleported to spawn.");
    }
    private int near(CommandSourceStack source,int radius) throws CommandSyntaxException {
        require(source,"near");var player=source.getPlayerOrException();var found=player.getServer().getPlayerList().getPlayers().stream()
                .filter(p->p!=player&&p.level()==player.level()&&!PlayerState.hiddenFrom(p,player)&&p.distanceToSqr(player)<=radius*(double)radius)
                .sorted(java.util.Comparator.comparingDouble(p->p.distanceToSqr(player)))
                .map(p->p.getGameProfile().getName()+" ("+Math.round(p.distanceTo(player))+"m)").toList();
        return reply(source,found.isEmpty()?"No nearby players.":String.join(", ",found));
    }
    private static CompoundTag location(ServerPlayer p) { var tag=new CompoundTag();tag.putString("dimension",p.level().dimension().location().toString());tag.putDouble("x",p.getX());tag.putDouble("y",p.getY());tag.putDouble("z",p.getZ());tag.putFloat("yaw",p.getYRot());tag.putFloat("pitch",p.getXRot());return tag; }
    private static ServerLevel level(net.minecraft.server.MinecraftServer server,String id) throws CommandSyntaxException { ResourceLocation location=ResourceLocation.tryParse(id);if(location==null)throw error("Invalid dimension.");var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,location));if(level==null)throw error("Saved dimension is unavailable.");return level; }
    static void top(ServerPlayer player) throws CommandSyntaxException {
        var level = player.serverLevel();
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, player.getBlockX(), player.getBlockZ());
        // The heightmap returns air above the surface. Land in its top water block.
        if (water(level.getBlockState(new BlockPos(player.getBlockX(), y - 1, player.getBlockZ())).getFluidState())) y--;
        teleport(player, level, new Vec3(player.getBlockX() + 0.5, y, player.getBlockZ() + 0.5), player.getYRot(), player.getXRot(), true);
    }
    static void teleport(ServerPlayer p,ServerLevel level,Vec3 pos,float yaw,float pitch) throws CommandSyntaxException {
        teleport(p, level, pos, yaw, pitch, false);
    }
    private static void teleport(ServerPlayer p,ServerLevel level,Vec3 pos,float yaw,float pitch, boolean allowWater) throws CommandSyntaxException {
        if(!Double.isFinite(pos.x)||!Double.isFinite(pos.y)||!Double.isFinite(pos.z)||!Float.isFinite(yaw)||!Float.isFinite(pitch)||!level.getWorldBorder().isWithinBounds(BlockPos.containing(pos)))throw error("Destination is invalid or outside the world border.");
        if(pos.y<level.getMinBuildHeight()||pos.y>=level.getMaxBuildHeight())throw error("Destination is outside build height.");
        level.getChunk(BlockPos.containing(pos)); var box=p.getBoundingBox().move(pos.subtract(p.position()));
        var feet=BlockPos.containing(pos);var floor=feet.below();
        boolean swimming = allowWater && water(level.getBlockState(feet).getFluidState());
        if(!level.noCollision(p,box)||!safeFluid(level.getBlockState(feet), allowWater)||!safeFluid(level.getBlockState(feet.above()), allowWater)
                ||(allowWater && !safeFluid(level.getBlockState(floor), true))||(!swimming && !level.getBlockState(floor).isFaceSturdy(level,floor,net.minecraft.core.Direction.UP)
                && !(allowWater && (level.getBlockState(floor).is(net.minecraft.tags.BlockTags.LEAVES) || level.getBlockState(floor).getBlock() instanceof net.minecraft.world.level.block.LeavesBlock)))
                || hazardous(level.getBlockState(feet))||hazardous(level.getBlockState(feet.above()))||hazardous(level.getBlockState(floor)))throw error("Destination has no safe footing or is obstructed/hazardous; teleport cancelled.");
        p.stopRiding();p.teleportTo(level,pos.x,pos.y,pos.z,java.util.Set.of(),yaw,pitch);p.setDeltaMovement(Vec3.ZERO);p.fallDistance=0;
    }
    private static boolean safeFluid(net.minecraft.world.level.block.state.BlockState state, boolean allowWater) {
        var fluid = state.getFluidState();
        return fluid.isEmpty() || allowWater && water(fluid);
    }
    private static boolean water(net.minecraft.world.level.material.FluidState fluid) {
        return fluid.is(net.minecraft.tags.FluidTags.WATER) || fluid.getType() == net.minecraft.world.level.material.Fluids.WATER
                || fluid.getType() == net.minecraft.world.level.material.Fluids.FLOWING_WATER;
    }
    private static boolean hazardous(net.minecraft.world.level.block.state.BlockState state){var block=state.getBlock();return block instanceof net.minecraft.world.level.block.BaseFireBlock||block instanceof net.minecraft.world.level.block.CactusBlock||block instanceof net.minecraft.world.level.block.MagmaBlock||block instanceof net.minecraft.world.level.block.CampfireBlock||block instanceof net.minecraft.world.level.block.SweetBerryBushBlock||block instanceof net.minecraft.world.level.block.PowderSnowBlock;}
    public void registerEvents(IEventBus bus) {
        back.registerEvents(bus);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{if(e.getEntity() instanceof ServerPlayer p){var data=AdminData.get(p.getServer());var tag=data.player(p.getUUID());tag.putLong("lastSeen",System.currentTimeMillis());tag.putString("name",p.getGameProfile().getName());data.setDirty();}});
    }
}
