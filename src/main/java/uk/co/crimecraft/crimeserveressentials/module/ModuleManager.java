package uk.co.crimecraft.crimeserveressentials.module;

import java.util.List;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import uk.co.crimecraft.crimeserveressentials.module.essentials.EssentialsCoreModule;
import uk.co.crimecraft.crimeserveressentials.module.chat.ChatModule;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;

public final class ModuleManager {
    private final List<EssentialsModule> modules;
    private final PermissionService permissions;
    private final HealthDoctor doctor;

    public ModuleManager(PermissionService permissions) {
        this(permissions, List.of(new EssentialsCoreModule(permissions), new ChatModule(permissions),
                new uk.co.crimecraft.crimeserveressentials.presentation.ServerListService(),
                new uk.co.crimecraft.crimeserveressentials.module.alts.AltsModule(permissions),
                new uk.co.crimecraft.crimeserveressentials.module.disclaimer.DisclaimerModule(permissions),
                new uk.co.crimecraft.crimeserveressentials.module.audit.AuditModule(permissions),
                new uk.co.crimecraft.crimeserveressentials.module.snapshot.SnapshotModule(permissions),
                new uk.co.crimecraft.crimeserveressentials.licence.LicenceModule(permissions)));
    }
    ModuleManager(PermissionService permissions, List<EssentialsModule> modules) {
        this.permissions = permissions;
        this.doctor = new HealthDoctor(permissions);
        this.modules = List.copyOf(modules);
    }

    public void registerCommands(RegisterCommandsEvent event) {
        modules.stream().filter(EssentialsModule::enabled).forEach(module -> module.registerCommands(event));
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("csessentials")
                .requires(source -> permissions.has(source, uk.co.crimecraft.crimeserveressentials.permission.Permissions.RELOAD) || doctor.allowed(source))
                .then(net.minecraft.commands.Commands.literal("reload").requires(source -> permissions.has(source, uk.co.crimecraft.crimeserveressentials.permission.Permissions.RELOAD)).executes(context -> {
                    var source = context.getSource();
                    if (!permissions.has(source, uk.co.crimecraft.crimeserveressentials.permission.Permissions.RELOAD))
                        throw new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(
                                net.minecraft.network.chat.Component.literal("You do not have permission to do that.")).create();
                    try {
                        var prepared = new java.util.ArrayList<Runnable>();
                        // Include disabled modules; no live state changes until every module validates.
                        for (var module : modules) prepared.add(module.prepareReload(source.getServer()));
                        prepared.forEach(Runnable::run);
                    } catch (java.io.IOException | RuntimeException failure) {
                        source.sendFailure(net.minecraft.network.chat.Component.literal("Reload failed: " + failure.getMessage()));
                        return 0;
                    }
                    source.sendSuccess(() -> net.minecraft.network.chat.Component.literal(
                            "CrimeServerEssentials: all module settings reloaded. Online players receive a fresh idle timeout. Module switches require a restart."), true);
                    return 1;
                })));
        doctor.register(event.getDispatcher());
        // Alias the full root, including reload and doctor, after all children are registered.
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("cse")
                .requires(source -> doctor.allowed(source) || permissions.has(source, uk.co.crimecraft.crimeserveressentials.permission.Permissions.RELOAD))
                .redirect(event.getDispatcher().getRoot().getChild("csessentials")));
        new uk.co.crimecraft.crimeserveressentials.presentation.CrimeHelp(permissions,
                id -> modules.stream().anyMatch(module -> id.equals(module.id()) && module.enabled())).register(event.getDispatcher());
    }

    public void registerEvents(IEventBus bus) {
        modules.forEach(module -> module.registerEvents(bus));
        doctor.registerEvents(bus);
    }
}
