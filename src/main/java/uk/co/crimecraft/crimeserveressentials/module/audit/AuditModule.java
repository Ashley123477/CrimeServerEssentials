package uk.co.crimecraft.crimeserveressentials.module.audit;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.minecraft.server.level.ServerPlayer;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.module.EssentialsModule;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;

public final class AuditModule implements EssentialsModule {
    private final AuditCommands commands;
    public AuditModule(PermissionService permissions) { commands=new AuditCommands(permissions); }
    @Override public String id() { return "audit"; }
    @Override public boolean enabled() { return EssentialsConfig.AUDIT_ENABLED.get(); }
    @Override public void registerCommands(RegisterCommandsEvent event) { commands.register(event.getDispatcher()); }
    @Override public Runnable prepareReload(net.minecraft.server.MinecraftServer server) { return commands::clearPreviews; }
    @Override public void registerEvents(IEventBus bus) {
        // Start before chunks load so the first machine/container mutation has a baseline.
        bus.addListener((ServerAboutToStartEvent e) -> { if(enabled()) new AuditService(e.getServer()); });
        bus.addListener((ServerStoppingEvent e) -> { var a=AuditService.active(); if(a!=null) a.stop(); commands.shutdown(); });
        bus.addListener((ServerTickEvent.Post e) -> { var a=AuditService.active(); if(a!=null) a.tick(); commands.expire(); });
        bus.addListener((net.neoforged.neoforge.event.level.ChunkEvent.Load e) -> {
            if(e.getLevel() instanceof net.minecraft.server.level.ServerLevel level && e.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk)
                level.getServer().execute(()->chunk.getBlockEntities().values().forEach(AuditService::baseline));
        });
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> simple(e.getEntity(),"login",""));
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { simple(e.getEntity(),"logout",""); if(e.getEntity() instanceof ServerPlayer p) commands.logout(p); });
        bus.addListener((PlayerContainerEvent.Open e) -> simple(e.getEntity(),"container_open",e.getContainer().getClass().getName()));
        bus.addListener((PlayerContainerEvent.Close e) -> simple(e.getEntity(),"container_close",e.getContainer().getClass().getName()));
        bus.addListener((ItemEntityPickupEvent.Post e) -> {
            if(e.getPlayer() instanceof ServerPlayer p && AuditService.active()!=null) {
                var original=e.getOriginalStack(); int count=original.getCount()-e.getCurrentStack().getCount();
                AuditService.active().record(p,"item_pickup",e.getItemEntity().blockPosition(),original.getItem().toString(),"count="+count,AuditService.item(original,p.serverLevel()),AuditService.item(e.getCurrentStack(),p.serverLevel()));
            }
        });
        bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST,false,LivingDeathEvent.class,e -> {
            if(!e.isCanceled()&&e.getEntity().level() instanceof net.minecraft.server.level.ServerLevel level && AuditService.active()!=null) {
                var source=e.getSource().getEntity();
                AuditService.active().record(level,e.getEntity().blockPosition(),source==null?"":source.getUUID().toString(),source==null?"#environment":source.getName().getString(),
                        "death",e.getEntity().getUUID().toString(),"type="+e.getEntity().getType()+"; damage="+e.getSource().getMsgId(),"","",java.util.UUID.randomUUID().toString());
            }
        });
        bus.addListener((PlayerInteractEvent.LeftClickBlock e) -> {
            if(e.getEntity() instanceof ServerPlayer p && commands.inspect(p,e.getPos())) e.setCanceled(true);
        });
        bus.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if(e.getEntity() instanceof ServerPlayer p && commands.inspect(p,e.getPos())) e.setCanceled(true);
        });
    }
    private void simple(net.minecraft.world.entity.player.Player entity,String action,String details) {
        if(entity instanceof ServerPlayer player && AuditService.active()!=null) AuditService.active().record(player,action,player.blockPosition(),"",details,"","");
    }
}
