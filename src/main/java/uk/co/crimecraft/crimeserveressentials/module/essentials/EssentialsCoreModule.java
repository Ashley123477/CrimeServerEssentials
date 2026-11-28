package uk.co.crimecraft.crimeserveressentials.module.essentials;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.module.EssentialsModule;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;

import uk.co.crimecraft.crimeserveressentials.module.utility.UtilityCommands;
import uk.co.crimecraft.crimeserveressentials.module.utility.MovementState;
import uk.co.crimecraft.crimeserveressentials.module.afk.AfkService;




public final class EssentialsCoreModule implements EssentialsModule {
    private final UtilityCommands commands;
    private final MovementState movement;
    private final AfkService afk;
    private final uk.co.crimecraft.crimeserveressentials.module.afk.ManualAfkService manualAfk;
    private final uk.co.crimecraft.crimeserveressentials.module.utility.GamemodeCommands gamemodes;
    private final NameplateService nameplates;
    private final uk.co.crimecraft.crimeserveressentials.module.utility.PortableCommands portable;
    private final uk.co.crimecraft.crimeserveressentials.module.utility.InventoryCommands inventories;
    private final uk.co.crimecraft.crimeserveressentials.module.utility.ExtraCommands extras;
    private final uk.co.crimecraft.crimeserveressentials.module.utility.TravelCommands travel;
    private final uk.co.crimecraft.crimeserveressentials.module.utility.ModerationCommands moderation;
    private final uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState states;
    private final uk.co.crimecraft.crimeserveressentials.module.utility.Diagnostics diagnostics;
    private final uk.co.crimecraft.crimeserveressentials.module.utility.TimeCommands times;
    private final uk.co.crimecraft.crimeserveressentials.module.utility.SpawnMobCommands mobs;


    public EssentialsCoreModule(PermissionService permissions) {

        movement = new MovementState(permissions);
        commands = new UtilityCommands(permissions, movement);
        afk = new AfkService(permissions, this::enabled);
        manualAfk = new uk.co.crimecraft.crimeserveressentials.module.afk.ManualAfkService(permissions, this::enabled);
        gamemodes = new uk.co.crimecraft.crimeserveressentials.module.utility.GamemodeCommands(permissions, this::enabled);
        nameplates = new NameplateService(permissions, manualAfk, this::enabled);
        portable = new uk.co.crimecraft.crimeserveressentials.module.utility.PortableCommands(permissions, this::enabled);
        inventories = new uk.co.crimecraft.crimeserveressentials.module.utility.InventoryCommands(permissions, this::enabled);
        extras = new uk.co.crimecraft.crimeserveressentials.module.utility.ExtraCommands(permissions, this::enabled);
        travel = new uk.co.crimecraft.crimeserveressentials.module.utility.TravelCommands(permissions, this::enabled);
        moderation = new uk.co.crimecraft.crimeserveressentials.module.utility.ModerationCommands(permissions, this::enabled);
        states = new uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState(permissions, this::enabled);
        diagnostics = new uk.co.crimecraft.crimeserveressentials.module.utility.Diagnostics(permissions, this::enabled);
        times = new uk.co.crimecraft.crimeserveressentials.module.utility.TimeCommands(permissions, this::enabled);
        mobs = new uk.co.crimecraft.crimeserveressentials.module.utility.SpawnMobCommands(permissions, this::enabled);
    }

    @Override public String id() { return "essentials"; }
    @Override public boolean enabled() { return EssentialsConfig.UTILITIES_ENABLED.get(); }
    @Override public void registerCommands(RegisterCommandsEvent event) {
        commands.register(event.getDispatcher());
        gamemodes.register(event.getDispatcher());
        times.register(event.getDispatcher());
        mobs.register(event.getDispatcher());
        manualAfk.registerCommands(event.getDispatcher());
        portable.register(event.getDispatcher());
        inventories.register(event.getDispatcher());
        extras.register(event.getDispatcher()); travel.register(event.getDispatcher()); moderation.register(event.getDispatcher()); states.register(event.getDispatcher()); diagnostics.register(event.getDispatcher());
    }
    @Override public Runnable prepareReload(net.minecraft.server.MinecraftServer server) {
        var preparedAfk=afk.prepareReload(server);var preparedFeed=commands.prepareReload(uk.co.crimecraft.crimeserveressentials.ConfigPaths.common());
        return ()->{preparedAfk.run();preparedFeed.run();};
    }
    @Override public void registerEvents(IEventBus bus) { movement.registerEvents(bus); afk.registerEvents(bus); manualAfk.registerEvents(bus); nameplates.registerEvents(bus); inventories.registerEvents(bus); extras.registerEvents(bus); travel.registerEvents(bus); states.registerEvents(bus); diagnostics.registerEvents(bus); moderation.registerEvents(bus); }
}
