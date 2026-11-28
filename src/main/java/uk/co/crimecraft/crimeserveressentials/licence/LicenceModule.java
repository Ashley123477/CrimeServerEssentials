package uk.co.crimecraft.crimeserveressentials.licence;

import java.io.IOException;
import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.*;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import uk.co.crimecraft.crimeserveressentials.api.licence.LicenceApi;
import uk.co.crimecraft.crimeserveressentials.module.EssentialsModule;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;

public final class LicenceModule implements EssentialsModule {
    private final PermissionService permissions;
    private PlotLicences service;
    private OfflineLicencePermissions offline;
    public LicenceModule(PermissionService permissions) { this.permissions = permissions; }
    @Override public String id() { return "licences"; }
    @Override public boolean enabled() { return true; }
    private LicenceSettings read() throws IOException { return LicenceSettings.load(FMLPaths.CONFIGDIR.get().resolve(LicenceSettings.FILE)); }
    @Override public Runnable prepareReload(MinecraftServer server) throws IOException {
        var prepared = read();
        return () -> { if (service != null) { service.settings(prepared); LicenceApi.install(service::check, service.activeAdapters(), service::mayApply); } };
    }
    @Override public void registerEvents(IEventBus bus) {
        bus.addListener((ServerAboutToStartEvent event) -> {
            try {
                offline = new OfflineLicencePermissions();
                PlotLicences.Territories territories = ModList.get().isLoaded("cplots") ? new CPlotsTerritories() : (level, pos) -> Optional.empty();
                service = new PlotLicences(read(), territories, offline);
                LicenceApi.install(service::check, service.activeAdapters(), service::mayApply);
                com.mojang.logging.LogUtils.getLogger().info("CSE licences: {} rules; CPlots available: {}", service.settings().rules().size(), ModList.get().isLoaded("cplots"));
            } catch (IOException failure) { throw new java.io.UncheckedIOException("Cannot start licence protection", failure); }
        });
        bus.addListener(EventPriority.HIGHEST, (ServerStoppingEvent event) -> {
            LicenceApi.install(null, Set.of(), (adapter, machine) -> false); if (offline != null) offline.close(); offline = null; service = null;
        });
        bus.addListener((ServerTickEvent.Post event) -> { if (offline != null && event.getServer().getTickCount() % 1200 == 0) offline.prune(); });
        bus.addListener(this::rightClickItem);
        bus.addListener(this::rightClickBlock);
        bus.addListener(this::useOnEntity);
        bus.addListener(this::useOnEntitySpecific);
        bus.addListener((net.neoforged.neoforge.event.OnDatapackSyncEvent event) -> { if (service != null) service.invalidate(); });
    }
    private boolean allowed(net.minecraft.commands.CommandSourceStack source) {
        return permissions.has(source, "crimeserveressentials.licence.admin");
    }
    @Override public void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cslicence").requires(this::allowed)
                .executes(c -> status(c.getSource()))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("reload").executes(c -> {
                    if (!allowed(c.getSource())) return 0;
                    try { prepareReload(c.getSource().getServer()).run(); }
                    catch (IOException | RuntimeException failure) { c.getSource().sendFailure(Component.literal("Licence reload failed: " + failure.getMessage())); return 0; }
                    c.getSource().sendSuccess(() -> Component.literal("Licence rules reloaded."), true); return 1;
                }))
                .then(Commands.literal("check").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    if (!allowed(c.getSource())) return 0;
                    var level = c.getSource().getLevel(); var pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
                    var block = level.getBlockEntity(pos);
                    if (block == null) { c.getSource().sendFailure(Component.literal("No machine at that position.")); return 0; }
                    var result = diagnose(block);
                    c.getSource().sendSuccess(() -> Component.literal((result.allowed() ? "Allowed" : "Paused") + ": " + result.reason()
                            + (result.missingLicences().isEmpty() ? "" : " (" + String.join(", ", result.missingLicences()) + ")")), false); return result.allowed() ? 1 : 0;
                }))));
    }
    private int status(net.minecraft.commands.CommandSourceStack source) {
        if (!allowed(source)) return 0;
        source.sendSuccess(() -> Component.literal(service == null ? "Licence protection is not ready." : "Licences " + (service.settings().enabled() ? "enabled" : "disabled")
                + ": " + service.settings().licences().size() + " licences, " + service.settings().rules().size() + " rules; offline loads pending: " + offline.pendingLoads()
                + ". Registered adapters: " + LicenceApi.adapters().keySet()), false); return 1;
    }
    private boolean itemAllowed(PlayerInteractEvent event) {
        if (!LicenceApi.active(LicenceApi.ITEM_USE)) return true;
        if (!(event.getLevel() instanceof ServerLevel level) || event.getItemStack().isEmpty()) return true;
        var process = LicenceApi.Process.single(level, LicenceApi.ITEM_USE,
                BuiltInRegistries.BLOCK.getKey(level.getBlockState(event.getPos()).getBlock()), event.getPos(), List.of(event.getItemStack()), List.of());
        var result = LicenceApi.check(process);
        if (!result.allowed()) event.getEntity().displayClientMessage(Component.literal("This plot needs a production licence: " + String.join(", ", result.missingLicences())), true);
        return result.allowed();
    }
    private void rightClickItem(PlayerInteractEvent.RightClickItem event) { if (!itemAllowed(event)) event.setCanceled(true); }
    private void rightClickBlock(PlayerInteractEvent.RightClickBlock event) { if (!itemAllowed(event)) event.setCanceled(true); }
    private void useOnEntity(PlayerInteractEvent.EntityInteract event) { if (!itemAllowed(event)) event.setCanceled(true); }
    private void useOnEntitySpecific(PlayerInteractEvent.EntityInteractSpecific event) { if (!itemAllowed(event)) event.setCanceled(true); }
    private LicenceApi.Decision diagnose(net.minecraft.world.level.block.entity.BlockEntity block) {
        if (ModList.get().isLoaded("ae2") && block.getClass().getName().equals("appeng.blockentity.misc.InscriberBlockEntity"))
            return InscriberLicences.check((appeng.blockentity.misc.InscriberBlockEntity)block);
        return LicenceHooks.blockTick(block) ? LicenceApi.Decision.allow() : LicenceApi.Decision.deny("Plot team lacks a whole-machine licence", Set.of());
    }
}
