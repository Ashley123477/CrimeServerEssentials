package uk.co.crimecraft.crimeserveressentials;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import uk.co.crimecraft.crimeserveressentials.module.ModuleManager;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.module.chat.network.TagNetwork;

@Mod(value = CrimeServerEssentials.MOD_ID, dist = Dist.DEDICATED_SERVER)
public final class CrimeServerEssentials {
    public static final String MOD_ID = "crimeserveressentials";

    public CrimeServerEssentials(IEventBus modBus, ModContainer container) {
        ConfigPaths.initialize();
        uk.co.crimecraft.crimeserveressentials.assets.AssetSyncServer.register(modBus, NeoForge.EVENT_BUS);
        uk.co.crimecraft.crimeserveressentials.module.chat.RealPlaytime.registerStat(modBus);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event)->event.enqueueWork(()->{
            if(net.neoforged.fml.ModList.get().isLoaded("ftbquests"))uk.co.crimecraft.crimeserveressentials.integration.FtbTagRewards.register();
        }));
        new uk.co.crimecraft.crimeserveressentials.module.chat.RealPlaytime().registerEvents(NeoForge.EVENT_BUS);
        uk.co.crimecraft.crimeserveressentials.module.chat.QuestTagGrants.registerEvents(NeoForge.EVENT_BUS);
        container.registerConfig(ModConfig.Type.COMMON, EssentialsConfig.SPEC, ConfigPaths.COMMON_FILE);
        uk.co.crimecraft.crimeserveressentials.presentation.TabPriorityPayload.register(modBus,(payload,context)->{});
        TagNetwork.register(modBus, (payload, context) -> {});
        uk.co.crimecraft.crimeserveressentials.module.utility.history.HistoryPayload.register(modBus,(payload,context)->{});
        uk.co.crimecraft.crimeserveressentials.module.disclaimer.DisclaimerPayload.register(modBus, (payload, context) -> {});
        uk.co.crimecraft.crimeserveressentials.module.essentials.NameplatePayload.register(modBus, (payload, context) -> {});
        uk.co.crimecraft.crimeserveressentials.module.utility.InspectionLabelsPayload.register(modBus, (payload, context) -> {});
        uk.co.crimecraft.crimeserveressentials.module.utility.FlightSpeedPayload.register(modBus, (payload, context) -> {});
        TagNetwork.registerServerEvents(NeoForge.EVENT_BUS);
        var permissions = new PermissionService();
        uk.co.crimecraft.crimeserveressentials.permission.PermissionSuggestions.register(NeoForge.EVENT_BUS);
        uk.co.crimecraft.crimeserveressentials.permission.NativeCommandBridge.register(NeoForge.EVENT_BUS);
        uk.co.crimecraft.crimeserveressentials.permission.CommandGate.register(permissions, NeoForge.EVENT_BUS);
        uk.co.crimecraft.crimeserveressentials.permission.NativeCommandAdapters.register(NeoForge.EVENT_BUS);
        var modules = new ModuleManager(permissions);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> modules.registerCommands(event));
        modules.registerEvents(NeoForge.EVENT_BUS);
        new uk.co.crimecraft.crimeserveressentials.presentation.TabListService(permissions).register(NeoForge.EVENT_BUS);
        uk.co.crimecraft.crimeserveressentials.module.utility.PlayerDataMigration.register(NeoForge.EVENT_BUS);
    }
}
