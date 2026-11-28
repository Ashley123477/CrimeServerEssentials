package uk.co.crimecraft.crimeserveressentials.licence;

import com.google.gson.JsonParser;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import uk.co.crimecraft.crimeserveressentials.api.licence.LicenceApi;

class PlotLicencesTest {
    static final BlockPos POS = new BlockPos(4, 70, 4);
    static final UUID OWNER = UUID.randomUUID(), MEMBER = UUID.randomUUID(), OUTSIDER = UUID.randomUUID();
    private final AtomicInteger tick = new AtomicInteger();
    private ServerLevel level;
    private final Set<UUID> licensed = new HashSet<>();
    private PlotLicences service;
    private PlotLicences.Territory territory;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() {
        level = mock(ServerLevel.class); var server = mock(MinecraftServer.class);
        when(level.getServer()).thenReturn(server); when(server.isSameThread()).thenReturn(true);
        when(server.getTickCount()).thenAnswer(c -> tick.get());
        territory = new PlotLicences.Territory("overworld@plot", Set.of(OWNER, MEMBER));
        service = new PlotLicences(policy(), (world, pos) -> pos.getX() < 10 ? Optional.of(territory) : Optional.empty(),
                (id, permission) -> licensed.contains(id));
    }
    static LicenceSettings policy() {
        return LicenceSettings.parse(JsonParser.parseString("""
            {"schema":1,"enabled":true,"licences":{"processors":"test.licence.processors"},"rules":[
              {"id":"presses","adapter":"ae2:inscriber","licence":"processors","machines":["minecraft:furnace"],"inputs":["minecraft:diamond"]}
            ]}
            """).getAsJsonObject());
    }
    private LicenceApi.Process process(Item input) {
        return LicenceApi.Process.single(level, LicenceApi.INSCRIBER, ResourceLocation.parse("minecraft:furnace"), POS, List.of(new ItemStack(input)), List.of());
    }
    @Test void ownerOrOfflineTeamMemberCanLicensePlotButOutsidersCannot() {
        assertFalse(service.check(process(Items.DIAMOND)).allowed());
        licensed.add(OUTSIDER); tick.incrementAndGet(); assertFalse(service.check(process(Items.DIAMOND)).allowed());
        licensed.add(MEMBER); tick.incrementAndGet(); assertTrue(service.check(process(Items.DIAMOND)).allowed());
        licensed.clear(); licensed.add(OWNER); tick.incrementAndGet(); assertTrue(service.check(process(Items.DIAMOND)).allowed());
    }
    @Test void revocationAndTeamChangeTakeEffectNextTick() {
        licensed.add(MEMBER); assertTrue(service.check(process(Items.DIAMOND)).allowed());
        licensed.clear(); tick.incrementAndGet(); assertFalse(service.check(process(Items.DIAMOND)).allowed());
        licensed.add(MEMBER); tick.incrementAndGet(); assertTrue(service.check(process(Items.DIAMOND)).allowed());
        territory = new PlotLicences.Territory("overworld@plot", Set.of(OWNER));
        tick.incrementAndGet(); assertFalse(service.check(process(Items.DIAMOND)).allowed());
    }
    @Test void unrestrictedRecipesContinueWithoutPlotOrLicence() {
        assertTrue(service.check(process(Items.IRON_INGOT)).allowed());
        territory = new PlotLicences.Territory("vacant", Set.of());
        assertTrue(service.check(process(Items.IRON_INGOT)).allowed());
        assertFalse(service.check(process(Items.DIAMOND)).allowed());
    }
    @Test void multiblockCannotExtendAcrossBoundaryOrIntoAnotherLicensedPlot() {
        LicenceApi.registerAdapter(ResourceLocation.parse("test:multiblock"), new LicenceApi.Capabilities(true, false, true));
        var settings = policy();
        var rule = settings.rules().getFirst();
        service.settings(new LicenceSettings(true, settings.licences(), List.of(new LicenceSettings.Rule(rule.id(), ResourceLocation.parse("test:multiblock"), rule.licence(), rule.machines(), rule.inputs(), rule.outputs()))));
        licensed.add(OWNER);
        var inside = new LicenceApi.Process(level, ResourceLocation.parse("test:multiblock"), ResourceLocation.parse("minecraft:furnace"), POS,
                List.of(POS, POS.above()), List.of(new ItemStack(Items.DIAMOND)), List.of());
        assertTrue(service.check(inside).allowed());
        var crossing = new LicenceApi.Process(level, inside.adapter(), inside.machine(), POS, List.of(POS, new BlockPos(10, 70, 4)), inside.inputs(), List.of());
        assertFalse(service.check(crossing).allowed());
        service = new PlotLicences(service.settings(), (world, pos) -> Optional.of(new PlotLicences.Territory(pos.getX() < 10 ? "plot1" : "plot2", Set.of(OWNER))), (id, node) -> true);
        assertFalse(service.check(crossing).allowed());
    }
    @Test void everyMatchingLicenceIsRequiredAndDifferentTeammatesCanSupplyThem() {
        var original = policy(); var rule = original.rules().getFirst();
        service = new PlotLicences(new LicenceSettings(true, Map.of("processors", "p.first", "second", "p.second"), List.of(rule,
                new LicenceSettings.Rule("second", rule.adapter(), "second", rule.machines(), rule.inputs(), rule.outputs()))),
                (world, pos) -> Optional.of(territory), (id, permission) -> permission.equals("p.first") && id.equals(OWNER) || permission.equals("p.second") && id.equals(MEMBER));
        assertTrue(service.check(process(Items.DIAMOND)).allowed());
    }
    @Test void checksSharedAcrossMachinesWithinOneTickAndReloadInvalidates() {
        var calls = new AtomicInteger();
        service = new PlotLicences(policy(), (world, pos) -> Optional.of(territory), (id, permission) -> { calls.incrementAndGet(); return true; });
        for (int i=0;i<100;i++) assertTrue(service.check(process(Items.DIAMOND)).allowed());
        assertEquals(2, calls.get()); tick.incrementAndGet(); service.check(process(Items.DIAMOND)); assertEquals(4, calls.get());
        service.settings(policy()); service.check(process(Items.DIAMOND)); assertEquals(6, calls.get());
    }
    @Test void outputsCanBeLicensedAndFinishedOutputIsNotTreatedAsInput() {
        var json = JsonParser.parseString("""
            {"schema":1,"enabled":true,"licences":{"p":"test.permission"},"rules":[
              {"id":"output","adapter":"ae2:inscriber","licence":"p","outputs":["minecraft:diamond"]}
            ]}
            """).getAsJsonObject();
        service.settings(LicenceSettings.parse(json));
        assertTrue(service.check(process(Items.DIAMOND)).allowed());
        var output = LicenceApi.Process.single(level, LicenceApi.INSCRIBER, ResourceLocation.parse("minecraft:furnace"), POS, List.of(), List.of(new ItemStack(Items.DIAMOND)));
        assertFalse(service.check(output).allowed());
    }
    @Test void disabledPolicyLeavesProcessingAlone() {
        service.settings(new LicenceSettings(false, policy().licences(), policy().rules()));
        assertTrue(service.check(process(Items.DIAMOND)).allowed()); assertTrue(service.activeAdapters().isEmpty());
    }
    @Test void apiRejectsMissingControllerAndUnknownAdaptersFailClosed() {
        assertThrows(IllegalArgumentException.class, () -> new LicenceApi.Process(level, LicenceApi.INSCRIBER, ResourceLocation.parse("minecraft:furnace"), POS,
                List.of(POS.above()), List.of(), List.of()));
        assertFalse(service.check(LicenceApi.Process.single(level, ResourceLocation.parse("test:unknown"), ResourceLocation.parse("minecraft:furnace"), POS, List.of(), List.of())).allowed());
    }
}
