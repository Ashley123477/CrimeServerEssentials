package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.players.*;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.*;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModerationCommandsTest {
    @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory;
    private static final class FailingBans extends UserBanList {
        boolean fail;
        FailingBans(java.nio.file.Path file) { super(file.toFile()); }
        @Override public void save() throws java.io.IOException { if (fail) throw new java.io.IOException("disk failure"); super.save(); }
    }
    private static final class FailingIpBans extends IpBanList {
        boolean fail;
        FailingIpBans(java.nio.file.Path file) { super(file.toFile()); }
        @Override public void save() throws java.io.IOException { if (fail) throw new java.io.IOException("disk failure"); super.save(); }
    }
    private AdminData data; private ServerPlayer target; private CommandSourceStack source;
    private ModerationCommands commands; private PermissionService permissions;
    private final Set<String> grants=new HashSet<>();
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}
    @BeforeEach void setup(){
        grants.clear();data=new AdminData();source=mock(CommandSourceStack.class);permissions=mock(PermissionService.class);
        var server=mock(MinecraftServer.class);var players=mock(PlayerList.class);var world=mock(ServerLevel.class);var storage=mock(DimensionDataStorage.class);
        when(source.getServer()).thenReturn(server);when(source.getTextName()).thenReturn("Staff");when(server.overworld()).thenReturn(world);when(world.getDataStorage()).thenReturn(storage);
        when(storage.computeIfAbsent(any(),eq("crimeserveressentials_admin"))).thenReturn(data);when(server.getPlayerList()).thenReturn(players);
        target=mock(ServerPlayer.class);UUID id=UUID.randomUUID();when(target.getUUID()).thenReturn(id);when(target.getGameProfile()).thenReturn(new com.mojang.authlib.GameProfile(id,"Target"));
        when(players.getPlayerByName("Target")).thenReturn(target);when(players.getPlayer(id)).thenReturn(target);
        when(permissions.has(eq(source),anyString())).thenAnswer(c->grants.contains(c.getArgument(1)));when(permissions.targetHas(any(),any(),anyString())).thenAnswer(c->{ServerPlayer online=c.getArgument(1);
            return java.util.Optional.of(online!=null&&permissions.has(online,(String)c.getArgument(2)));});
        commands=new ModerationCommands(permissions,()->true);
    }
    @Test void warningRequiresPermissionAndRespectsExemption()throws Exception{
        assertThrows(CommandSyntaxException.class,()->commands.warn(source,"Target","reason"));grants.add(Permissions.PREFIX+"warn");
        when(permissions.has(target,Permissions.PREFIX+"warn.exempt")).thenReturn(true);assertThrows(CommandSyntaxException.class,()->commands.warn(source,"Target","reason"));
        assertTrue(ModerationHistory.entries(data,target.getUUID()).isEmpty());verify(target,never()).sendSystemMessage(any(Component.class));
        when(permissions.has(target,Permissions.PREFIX+"warn.exempt")).thenReturn(false);commands.warn(source,"Target","reason");
        var entries=ModerationHistory.entries(data,target.getUUID());assertEquals("reason",entries.getCompound(0).getString("reason"));assertEquals("Staff",entries.getCompound(0).getString("staff"));verify(target).sendSystemMessage(any(Component.class));
    }
    @Test void historyPersistsByUuidAndPaginationIsBounded()throws Exception{
        for(int i=0;i<10;i++)ModerationHistory.append(data,target.getUUID(),"warn","reason "+i,"Staff","",i+1,0);
        var loaded=AdminData.load(data.save(new net.minecraft.nbt.CompoundTag(),null),null);assertEquals(10,ModerationHistory.entries(loaded,target.getUUID()).size());
        assertTrue(ModerationHistory.entries(loaded,UUID.randomUUID()).isEmpty());
        grants.add(Permissions.PREFIX+"warnings");commands.warnings(source,"Target",1);
        org.mockito.ArgumentCaptor<java.util.function.Supplier<Component>> messages=org.mockito.ArgumentCaptor.forClass(java.util.function.Supplier.class);
        verify(source,times(10)).sendSuccess(messages.capture(),eq(false));
        var navigation=messages.getAllValues().getLast().get();assertTrue(navigation.getString().contains("Next"));
        assertEquals("/warnings Target 2",navigation.getSiblings().getLast().getStyle().getClickEvent().getValue());
        assertThrows(CommandSyntaxException.class,()->commands.warnings(source,"Target",3));assertThrows(CommandSyntaxException.class,()->commands.warnings(source,"Target",Integer.MAX_VALUE));
        var dispatcher=new CommandDispatcher<CommandSourceStack>();commands.register(dispatcher);var parsed=dispatcher.parse("warnings Target 2",source);grants.clear();assertThrows(CommandSyntaxException.class,()->dispatcher.execute(parsed));
    }
    @Test void historyRetentionKeepsNewestAndReturnsDefensiveCopies(){
        for(int i=0;i<1001;i++)ModerationHistory.append(data,target.getUUID(),"warn","reason "+i,"Staff","",i,0);
        var entries=ModerationHistory.entries(data,target.getUUID());assertEquals(1000,entries.size());assertEquals("reason 1",entries.getCompound(0).getString("reason"));
        entries.clear();assertEquals(1000,ModerationHistory.entries(data,target.getUUID()).size());
        data.ipSubjects("192.0.2.1",List.of(target.getUUID()));var loaded=AdminData.load(data.save(new net.minecraft.nbt.CompoundTag(),null),null);
        assertEquals(List.of(target.getUUID()),loaded.ipSubjects("192.0.2.1"));assertFalse(loaded.save(new net.minecraft.nbt.CompoundTag(),null).toString().contains("192.0.2.1"));
    }
    @Test void offlineTargetsKeepExemptionsAndUnverifiableTargetsAreRefused()throws Exception{
        var players=source.getServer().getPlayerList();var bans=mock(UserBanList.class);when(players.getBans()).thenReturn(bans);
        var id=target.getUUID();when(players.getPlayer(id)).thenReturn(null);
        grants.addAll(List.of(Permissions.PREFIX+"ban",Permissions.PREFIX+"warn"));
        var dispatcher=new CommandDispatcher<CommandSourceStack>();commands.register(dispatcher);
        when(permissions.targetHas(id,null,Permissions.PREFIX+"ban.exempt")).thenReturn(java.util.Optional.of(true));
        when(permissions.targetHas(id,null,Permissions.PREFIX+"warn.exempt")).thenReturn(java.util.Optional.of(true));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("ban Target Cheating",source));
        assertThrows(CommandSyntaxException.class,()->commands.warn(source,"Target","reason"));
        when(permissions.targetHas(id,null,Permissions.PREFIX+"ban.exempt")).thenReturn(java.util.Optional.empty());
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("ban Target Cheating",source));
        verify(bans,never()).add(any());assertTrue(ModerationHistory.entries(data,id).isEmpty());
    }
    @Test void permanentAndTemporaryBansRetainReasonsAfterUnban()throws Exception{
        var players=source.getServer().getPlayerList();var bans=mock(UserBanList.class);when(players.getBans()).thenReturn(bans);var id=target.getUUID();when(players.getPlayer(id)).thenReturn(null);
        var current=new HashMap<com.mojang.authlib.GameProfile,UserBanListEntry>();
        when(bans.get(any())).thenAnswer(c->current.get(c.getArgument(0)));
        var targetProfile=target.getGameProfile();doAnswer(c->{UserBanListEntry entry=c.getArgument(0);current.put(targetProfile,entry);return null;}).when(bans).add(any());
        doAnswer(c->{current.remove(c.getArgument(0));return null;}).when(bans).remove(any(com.mojang.authlib.GameProfile.class));
        grants.addAll(List.of(Permissions.PREFIX+"ban",Permissions.PREFIX+"tempban",Permissions.PREFIX+"unban"));
        var dispatcher=new CommandDispatcher<CommandSourceStack>();dispatcher.register(net.minecraft.commands.Commands.literal("ban").then(net.minecraft.commands.Commands.argument("targets",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c->99)));commands.register(dispatcher);
        assertNull(dispatcher.getRoot().getChild("ban").getChild("targets"));dispatcher.execute("ban Target Cheating",source);
        assertNull(current.get(target.getGameProfile()).getExpires());assertThrows(CommandSyntaxException.class,()->dispatcher.execute("tempban Target 2m Spam",source));
        dispatcher.execute("unban Target",source);dispatcher.execute("tempban Target 2m Harassment",source);
        var history=ModerationHistory.entries(data,id);assertEquals(3,history.size());assertEquals("Cheating",history.getCompound(0).getString("reason"));assertEquals(Long.MAX_VALUE,history.getCompound(0).getLong("expires"));
        assertEquals("unban",history.getCompound(1).getString("action"));assertEquals("Harassment",history.getCompound(2).getString("reason"));assertTrue(history.getCompound(2).getLong("expires")>System.currentTimeMillis());
    }
    @Test void failedBanSaveDoesNotReportSuccessfulPunishmentInHistory()throws Exception{
        var players=source.getServer().getPlayerList();var bans=mock(UserBanList.class);when(players.getBans()).thenReturn(bans);var id=target.getUUID();when(players.getPlayer(id)).thenReturn(null);
        doThrow(new java.io.IOException("disk failure")).when(bans).save();grants.add(Permissions.PREFIX+"ban");
        var dispatcher=new CommandDispatcher<CommandSourceStack>();commands.register(dispatcher);assertThrows(CommandSyntaxException.class,()->dispatcher.execute("ban Target Reason",source));assertTrue(ModerationHistory.entries(data,id).isEmpty());
    }

    @Test void failedNativeBanAndUnbanRestoreMemoryAndAllowRetry() throws Exception {
        var bans = new FailingBans(directory.resolve("bans.json"));
        when(source.getServer().getPlayerList().getBans()).thenReturn(bans);
        when(source.getServer().getPlayerList().getPlayer(target.getUUID())).thenReturn(null);
        grants.addAll(List.of(Permissions.PREFIX + "ban", Permissions.PREFIX + "tempban", Permissions.PREFIX + "unban"));
        var dispatcher = new CommandDispatcher<CommandSourceStack>(); commands.register(dispatcher);
        bans.fail = true;
        for (String command : List.of("ban Target Reason", "tempban Target 2h Reason")) {
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(command, source));
            assertFalse(bans.isBanned(target.getGameProfile()));
            assertTrue(ModerationHistory.entries(data, target.getUUID()).isEmpty());
        }
        bans.fail = false; dispatcher.execute("ban Target Reason", source);
        var original = bans.get(target.getGameProfile()); bans.fail = true;
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("unban Target", source));
        assertSame(original, bans.get(target.getGameProfile()));
        assertEquals(1, ModerationHistory.entries(data, target.getUUID()).size());
        bans.fail = false; dispatcher.execute("unban Target", source);
        assertFalse(bans.isBanned(target.getGameProfile()));
        assertEquals(2, ModerationHistory.entries(data, target.getUUID()).size());
    }

    @Test void failedNativeIpEditsRestoreMemoryAndKeepHistoryAndSubjectsUnchanged() throws Exception {
        var bans = new FailingIpBans(directory.resolve("ip-bans.json"));
        when(source.getServer().getPlayerList().getIpBans()).thenReturn(bans);
        when(source.getServer().getPlayerList().getPlayers()).thenReturn(List.of());
        grants.addAll(List.of(Permissions.PREFIX + "banip", Permissions.PREFIX + "tempbanip", Permissions.PREFIX + "unbanip"));
        var dispatcher = new CommandDispatcher<CommandSourceStack>(); commands.register(dispatcher);
        bans.fail = true;
        for (String command : List.of("banip 192.0.2.1 Reason", "tempbanip 192.0.2.1 2h Reason")) {
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(command, source));
            assertNull(bans.get("192.0.2.1"));
        }
        bans.fail = false; dispatcher.execute("banip 192.0.2.1 Reason", source);
        data.ipSubjects("192.0.2.1", List.of(target.getUUID()));
        var original = bans.get("192.0.2.1"); bans.fail = true;
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("unbanip 192.0.2.1", source));
        assertSame(original, bans.get("192.0.2.1")); assertEquals(List.of(target.getUUID()), data.ipSubjects("192.0.2.1"));
        assertTrue(ModerationHistory.entries(data, target.getUUID()).isEmpty());
        bans.fail = false; dispatcher.execute("unbanip 192.0.2.1", source);
        assertNull(bans.get("192.0.2.1")); assertTrue(data.ipSubjects("192.0.2.1").isEmpty());
        assertEquals("unbanip", ModerationHistory.entries(data, target.getUUID()).getCompound(0).getString("action"));
    }
    @Test void ipUnbanRetainsHistoryForPlayersWhoAreNowOffline()throws Exception{
        var players=source.getServer().getPlayerList();var bans=mock(IpBanList.class);when(players.getIpBans()).thenReturn(bans);when(target.getIpAddress()).thenReturn("192.0.2.1");when(players.getPlayers()).thenReturn(List.of(target));
        target.connection=mock(net.minecraft.server.network.ServerGamePacketListenerImpl.class);
        var current=new java.util.concurrent.atomic.AtomicReference<IpBanListEntry>();when(bans.get("192.0.2.1")).thenAnswer(c->current.get());
        doAnswer(c->{current.set(c.getArgument(0));return null;}).when(bans).add(any());doAnswer(c->{current.set(null);return null;}).when(bans).remove("192.0.2.1");
        grants.add(Permissions.PREFIX+"tempbanip");grants.add(Permissions.PREFIX+"unbanip");var dispatcher=new CommandDispatcher<CommandSourceStack>();commands.register(dispatcher);
        dispatcher.execute("tempbanip Target 2h Abuse",source);when(players.getPlayers()).thenReturn(List.of());dispatcher.execute("unbanip 192.0.2.1",source);
        var entries=ModerationHistory.entries(data,target.getUUID());assertEquals(2,entries.size());assertEquals("Abuse",entries.getCompound(0).getString("reason"));assertEquals("unbanip",entries.getCompound(1).getString("action"));assertTrue(data.ipSubjects("192.0.2.1").isEmpty());
    }
}
