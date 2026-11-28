package uk.co.crimecraft.crimeserveressentials.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import uk.co.crimecraft.crimeserveressentials.CrimeServerEssentials;
import uk.co.crimecraft.crimeserveressentials.module.chat.network.TagNetwork;

/** Client entry point loads no LuckPerms API or server modules. */
@Mod(value = CrimeServerEssentials.MOD_ID, dist = Dist.CLIENT)
public final class CrimeServerEssentialsClient {
    public CrimeServerEssentialsClient(IEventBus modBus) {
        new AssetSyncClient().register(modBus,net.neoforged.neoforge.common.NeoForge.EVENT_BUS);
        uk.co.crimecraft.crimeserveressentials.module.chat.RealPlaytime.registerStat(modBus);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event)->event.enqueueWork(()->{
            if(net.neoforged.fml.ModList.get().isLoaded("ftbquests"))uk.co.crimecraft.crimeserveressentials.integration.FtbTagRewards.register();
        }));
        uk.co.crimecraft.crimeserveressentials.presentation.TabPriorityPayload.register(modBus,(payload,context)->TabPriorities.receive(payload));
        TabPriorities.registerEvents(net.neoforged.neoforge.common.NeoForge.EVENT_BUS);
        TagNetwork.register(modBus, (payload, context) -> TagsScreen.receive(payload));
        uk.co.crimecraft.crimeserveressentials.module.utility.history.HistoryPayload.register(modBus,(payload,context)->PunishmentsScreen.receive(payload));
        uk.co.crimecraft.crimeserveressentials.module.disclaimer.DisclaimerPayload.register(modBus, (payload, context) -> DisclaimerScreen.receive(payload));
        DisclaimerScreen.registerEvents(net.neoforged.neoforge.common.NeoForge.EVENT_BUS);
        uk.co.crimecraft.crimeserveressentials.module.essentials.NameplatePayload.register(modBus, (payload, context) -> Nameplates.receive(payload));
        Nameplates.registerEvents(net.neoforged.neoforge.common.NeoForge.EVENT_BUS);
        uk.co.crimecraft.crimeserveressentials.module.utility.InspectionLabelsPayload.register(modBus, (payload, context) -> InspectionLabels.receive(payload));
        InspectionLabels.registerEvents(net.neoforged.neoforge.common.NeoForge.EVENT_BUS);
        uk.co.crimecraft.crimeserveressentials.module.utility.FlightSpeedPayload.register(modBus, (payload, context) -> SpectatorFlightSpeed.receive(payload));
        SpectatorFlightSpeed.registerEvents(net.neoforged.neoforge.common.NeoForge.EVENT_BUS);
    }
}
