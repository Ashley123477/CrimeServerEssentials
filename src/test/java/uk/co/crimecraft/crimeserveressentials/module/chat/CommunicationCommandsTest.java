package uk.co.crimecraft.crimeserveressentials.module.chat;
import java.util.*;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.AdminData;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommunicationCommandsTest {
    private ChatService service;private ServerPlayer sender,receiver,spy;private CommandSourceStack source;private CommunicationCommands commands;private AdminData data;private final Set<String> grants=new HashSet<>();
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}
    @BeforeEach void setup()throws Exception{
        grants.clear();service=mock(ChatService.class);when(service.targetHas(any(),any(),anyString())).thenAnswer(c->{ServerPlayer online=c.getArgument(1);
            return java.util.Optional.of(online!=null&&service.has(online,(String)c.getArgument(2)));});source=mock(CommandSourceStack.class);when(source.getTextName()).thenReturn("Staff");var server=mock(MinecraftServer.class);var players=mock(PlayerList.class);var world=mock(ServerLevel.class);var storage=mock(DimensionDataStorage.class);
        when(server.overworld()).thenReturn(world);when(world.getDataStorage()).thenReturn(storage);data=new AdminData();when(storage.computeIfAbsent(any(),eq("crimeserveressentials_admin"))).thenReturn(data);
        sender=player(server,"Sender");receiver=player(server,"Receiver");spy=player(server,"Spy");when(source.getPlayerOrException()).thenReturn(sender);when(source.getEntity()).thenReturn(sender);when(source.getServer()).thenReturn(server);
        when(server.getPlayerList()).thenReturn(players);when(players.getPlayerByName("Receiver")).thenReturn(receiver);when(players.getPlayerByName("Sender")).thenReturn(sender);when(players.getPlayers()).thenReturn(List.of(sender,receiver,spy));
        when(players.getPlayerByName("Spy")).thenReturn(spy);
        when(source.getLevel()).thenReturn(world);when(source.getPosition()).thenReturn(net.minecraft.world.phys.Vec3.ZERO);
        when(world.getPlayers(any(),anyInt())).thenAnswer(c->{java.util.function.Predicate<ServerPlayer> predicate=c.getArgument(0);int limit=c.getArgument(1);return new ArrayList<>(List.of(sender,receiver,spy).stream().filter(predicate).limit(limit).toList());});
        position(sender,10);position(receiver,3);position(spy,20);
        when(players.getPlayer(sender.getUUID())).thenReturn(sender);when(players.getPlayer(receiver.getUUID())).thenReturn(receiver);
        when(service.enabled()).thenReturn(true);when(service.has(eq(source),anyString())).thenAnswer(c->grants.contains(c.getArgument(1)));
        when(service.name(any())).thenAnswer(c->Component.literal(((ServerPlayer)c.getArgument(0)).getGameProfile().getName()));when(service.message(eq(sender),anyString())).thenAnswer(c->Component.literal(c.getArgument(1)));
        commands=new CommunicationCommands(service);grants.add(Permissions.PREFIX+"msg");
    }
    private ServerPlayer player(MinecraftServer server,String name){var p=mock(ServerPlayer.class);UUID id=UUID.randomUUID();when(p.getUUID()).thenReturn(id);when(p.getGameProfile()).thenReturn(new com.mojang.authlib.GameProfile(id,name));when(p.getServer()).thenReturn(server);when(p.getName()).thenReturn(Component.literal(name));when(p.isAlive()).thenReturn(true);return p;}
    private void position(ServerPlayer player,double x){var position=new net.minecraft.world.phys.Vec3(x,0,0);when(player.position()).thenReturn(position);when(player.getBoundingBox()).thenReturn(new net.minecraft.world.phys.AABB(x-.3,0,-.3,x+.3,1.8,.3));when(player.distanceToSqr(any(net.minecraft.world.phys.Vec3.class))).thenAnswer(c->position.distanceToSqr(c.getArgument(0)));}
    private CommandSourceStack blockSource(int level,net.minecraft.world.entity.Entity executor){
        return new CommandSourceStack(mock(net.minecraft.world.level.BaseCommandBlock.class),net.minecraft.world.phys.Vec3.ZERO,net.minecraft.world.phys.Vec2.ZERO,source.getLevel(),level,"Narrator",Component.literal("Narrator"),source.getServer(),executor);
    }
    private CommandDispatcher<CommandSourceStack> dispatcher(){var dispatcher=new CommandDispatcher<CommandSourceStack>();commands.register(dispatcher);return dispatcher;}

    @Test void nearestPlayerRewardCanTargetExecutorOnceThroughAllAliases()throws Exception{
        when(source.hasPermission(2)).thenReturn(true);when(source.getPosition()).thenReturn(new net.minecraft.world.phys.Vec3(10,0,0));
        grants.add(Permissions.PREFIX+"reply");
        for(String alias:List.of("msg","tell","w")){
            commands=new CommunicationCommands(service);clearInvocations(sender,receiver,spy);
            assertEquals(1,dispatcher().execute(alias+" @p Quest complete!",source));
            var captured=org.mockito.ArgumentCaptor.forClass(Component.class);verify(sender).sendSystemMessage(captured.capture());
            assertEquals("CRIME • PM » Sender → Sender » Quest complete!",captured.getValue().getString());
            verify(receiver,never()).sendSystemMessage(any(Component.class));verify(spy,never()).sendSystemMessage(any(Component.class));
            assertThrows(CommandSyntaxException.class,()->commands.replyMessage(source,"No self conversation"));
            assertThrows(CommandSyntaxException.class,()->dispatcher().execute(alias+" @p Too soon",source));
        }
    }
    @Test void selfTargetRewardPreservesExistingReplyTarget()throws Exception{
        var server=source.getServer();var replySource=mock(CommandSourceStack.class);when(replySource.getPlayerOrException()).thenReturn(receiver);when(replySource.getEntity()).thenReturn(receiver);when(replySource.getServer()).thenReturn(server);
        when(service.has(eq(replySource),anyString())).thenReturn(true);when(service.message(eq(receiver),anyString())).thenAnswer(c->Component.literal(c.getArgument(1)));
        commands.message(replySource,"Sender","Conversation");clearInvocations(sender,receiver);
        when(source.hasPermission(2)).thenReturn(true);when(source.getPosition()).thenReturn(new net.minecraft.world.phys.Vec3(10,0,0));
        assertEquals(1,dispatcher().execute("msg @p Quest complete!",source));
        grants.add(Permissions.PREFIX+"reply");data.flag(receiver.getUUID(),"msgtoggle",true);
        // Recipient checks run before cooldown: this error proves /reply still addresses Receiver.
        var failure=assertThrows(CommandSyntaxException.class,()->commands.replyMessage(source,"Still replying to Receiver"));
        assertTrue(failure.getMessage().contains("not accepting messages"));
        verify(sender).sendSystemMessage(any(Component.class));verify(receiver,never()).sendSystemMessage(any(Component.class));
    }
    @Test void selfMessagesRetainPermissionMuteAndIncomingToggleChecks()throws Exception{
        grants.clear();assertThrows(CommandSyntaxException.class,()->commands.message(source,"Sender","Denied"));
        grants.add(Permissions.PREFIX+"msg");data.player(sender.getUUID()).putLong("mutedUntil",Long.MAX_VALUE);
        assertThrows(CommandSyntaxException.class,()->commands.message(source,"Sender","Muted"));
        data.player(sender.getUUID()).putLong("mutedUntil",0);data.flag(sender.getUUID(),"msgtoggle",true);
        assertThrows(CommandSyntaxException.class,()->commands.message(source,"Sender","Blocked"));
        data.flag(sender.getUUID(),"msgtoggle",false);assertEquals(1,commands.message(source,"Sender","Allowed"));
        verify(sender).sendSystemMessage(any(Component.class));
    }

    @Test void commandBlockNearestSelectorUsesPositionAndAllAliases()throws Exception{
        var block=blockSource(2,null);var dispatcher=dispatcher();
        for(String alias:List.of("msg","tell","w"))assertEquals(1,dispatcher.execute(alias+" @p Welcome",block));
        var text=org.mockito.ArgumentCaptor.forClass(Component.class);verify(receiver,times(3)).sendSystemMessage(text.capture());
        assertEquals("CRIME • PM » Narrator → Receiver » Welcome",text.getValue().getString());
        verify(sender,never()).sendSystemMessage(any(Component.class));verify(spy,never()).sendSystemMessage(any(Component.class));
        assertEquals(1,dispatcher.execute("msg @p Positioned",block.withPosition(new net.minecraft.world.phys.Vec3(19,0,0))));
        verify(spy).sendSystemMessage(any(Component.class));
    }
    @Test void commandBlockAllRandomFilteredAndNoMatchSelectorsUseVanillaResolution()throws Exception{
        var block=blockSource(2,null);var dispatcher=dispatcher();
        assertEquals(3,dispatcher.execute("msg @a All players",block));
        verify(sender).sendSystemMessage(any(Component.class));verify(receiver).sendSystemMessage(any(Component.class));verify(spy).sendSystemMessage(any(Component.class));
        clearInvocations(sender,receiver,spy);
        assertEquals(1,dispatcher.execute("msg @a[distance=..5] Nearby",block));verify(receiver).sendSystemMessage(any(Component.class));
        clearInvocations(sender,receiver,spy);
        assertEquals(1,dispatcher.execute("msg @r Random",block));
        assertEquals(1,java.util.stream.Stream.of(sender,receiver,spy).mapToInt(p->(int)mockingDetails(p).getInvocations().stream().filter(i->i.getMethod().getName().equals("sendSystemMessage")).count()).sum());
        clearInvocations(sender,receiver,spy);
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("msg @p[distance=..2] None",block));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("msg @s None",block));
        for(var player:List.of(sender,receiver,spy))verify(player,never()).sendSystemMessage(any(Component.class));
    }
    @Test void commandBlockPermissionExceptionIsScopedAndRechecked()throws Exception{
        var dispatcher=dispatcher();var block=blockSource(2,null);var parsed=dispatcher.parse("msg @p Hello",block);
        assertFalse(dispatcher.getRoot().getChild("mute").canUse(block));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("msg @p Denied",blockSource(0,null)));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("msg @p Denied",blockSource(4,sender)));
        var arbitrary=new CommandSourceStack(mock(net.minecraft.commands.CommandSource.class),net.minecraft.world.phys.Vec3.ZERO,net.minecraft.world.phys.Vec2.ZERO,source.getLevel(),4,"Other",Component.literal("Other"),source.getServer(),null);
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("msg @p Denied",arbitrary));
        when(service.enabled()).thenReturn(false);assertThrows(CommandSyntaxException.class,()->dispatcher.execute(parsed));
        verify(receiver,never()).sendSystemMessage(any(Component.class));
    }
    @Test void commandBlockMessagesRespectToggleAndDoNotReplacePlayerReplyTargets()throws Exception{
        commands.message(source,"Receiver","Conversation");
        var block=blockSource(2,null);var dispatcher=dispatcher();data.flag(receiver.getUUID(),"msgtoggle",true);
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("msg Receiver Blocked",block));
        assertEquals(2,dispatcher.execute("msg @a Filtered",block));
        data.flag(receiver.getUUID(),"msgtoggle",false);assertEquals(1,dispatcher.execute("msg Receiver Automated",block));
        var server=source.getServer();var replySource=mock(CommandSourceStack.class);when(replySource.getPlayerOrException()).thenReturn(receiver);when(replySource.getEntity()).thenReturn(receiver);when(replySource.getServer()).thenReturn(server);
        when(service.has(eq(replySource),anyString())).thenReturn(true);when(service.message(eq(receiver),anyString())).thenAnswer(c->Component.literal(c.getArgument(1)));
        commands.replyMessage(replySource,"Reply to Sender");
        var captured=org.mockito.ArgumentCaptor.forClass(Component.class);verify(sender,times(3)).sendSystemMessage(captured.capture());assertTrue(captured.getValue().getString().endsWith("Receiver → Sender » Reply to Sender"));
    }
    @Test void playerSelectorBatchUsesOneCooldownAndKeepsPrivacyChecks()throws Exception{
        when(source.hasPermission(2)).thenReturn(true);data.flag(receiver.getUUID(),"msgtoggle",true);
        assertEquals(1,dispatcher().execute("msg @a hello",source));
        verify(receiver,never()).sendSystemMessage(any(Component.class));verify(spy).sendSystemMessage(any(Component.class));
        assertThrows(CommandSyntaxException.class,()->dispatcher().execute("msg Spy spam",source));
    }
    @Test void commandBlocksRejectEmptyOversizedTextAndSupportNamedUuidTargets()throws Exception{
        var block=blockSource(2,null);var dispatcher=dispatcher();
        assertEquals(1,dispatcher.execute("msg Receiver Named",block));assertEquals(1,dispatcher.execute("msg "+receiver.getUUID()+" UUID",block));
        clearInvocations(receiver);
        assertThrows(CommandSyntaxException.class,()->commands.message(block,"Receiver"," "));
        assertThrows(CommandSyntaxException.class,()->commands.message(block,"Receiver","x".repeat(257)));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("msg @p[broken] Invalid",block));
        verify(receiver,never()).sendSystemMessage(any(Component.class));
    }
    @Test void minecartCommandBlocksAndConsoleCanMessageWithoutPlayerReplySessions()throws Exception{
        var dispatcher=dispatcher();assertEquals(1,dispatcher.execute("w @p Minecart",blockSource(2,mock(net.minecraft.world.entity.vehicle.MinecartCommandBlock.class))));
        var server=source.getServer();var console=new CommandSourceStack(server,net.minecraft.world.phys.Vec3.ZERO,net.minecraft.world.phys.Vec2.ZERO,source.getLevel(),4,"Console",Component.literal("Console"),server,null);
        when(service.has(eq(console),anyString())).thenReturn(true);assertEquals(1,dispatcher.execute("msg @p Console",console));
        var replySource=mock(CommandSourceStack.class);when(replySource.getPlayerOrException()).thenReturn(receiver);when(service.has(eq(replySource),anyString())).thenReturn(true);
        assertThrows(CommandSyntaxException.class,()->commands.replyMessage(replySource,"No player conversation"));
        verify(receiver,times(2)).sendSystemMessage(any(Component.class));
    }
    @Test void playerSelectorsRetainVanillaSelectorPermissionRequirement()throws Exception{
        var dispatcher=dispatcher();assertThrows(CommandSyntaxException.class,()->dispatcher.execute("msg @a Denied selector",source));
        verify(receiver,never()).sendSystemMessage(any(Component.class));assertEquals(1,dispatcher.execute("msg Receiver Named still works",source));
    }
    @Test void privateMessageThemeDoesNotStyleUnformattedBodyOrOverwritePermittedStyle() throws Exception {
        commands.message(source,"Receiver","hello");
        var captured=org.mockito.ArgumentCaptor.forClass(Component.class);verify(receiver).sendSystemMessage(captured.capture());
        assertEquals("CRIME • PM » Sender → Receiver » hello",captured.getValue().getString());
        captured.getValue().visit((style,value)->{if(value.equals("hello")){assertFalse(style.isBold());assertNull(style.getColor());}return Optional.empty();},net.minecraft.network.chat.Style.EMPTY);
        commands=new CommunicationCommands(service);clearInvocations(receiver);
        when(service.message(sender,"styled")).thenReturn(Component.literal("styled").withStyle(style->style.withColor(0xaa00cc).withItalic(true)));
        commands.message(source,"Receiver","styled");verify(receiver).sendSystemMessage(captured.capture());
        captured.getValue().visit((style,value)->{if(value.equals("styled")){assertTrue(style.isItalic());assertEquals(0xaa00cc,style.getColor().getValue());assertFalse(style.isBold());}return Optional.empty();},net.minecraft.network.chat.Style.EMPTY);
    }
    @Test void blockedMessagesDoNotReachRecipientOrSpies()throws Exception{
        data.flag(receiver.getUUID(),"msgtoggle",true);assertThrows(CommandSyntaxException.class,()->commands.message(source,"Receiver","hello"));
        data.flag(receiver.getUUID(),"msgtoggle",false);data.player(sender.getUUID()).putLong("mutedUntil",Long.MAX_VALUE);assertThrows(CommandSyntaxException.class,()->commands.message(source,"Receiver","hello"));
        verify(receiver,never()).sendSystemMessage(any(Component.class));verify(spy,never()).sendSystemMessage(any(Component.class));
    }
    @Test void ignoreExpiryFiltersBothPublicAndPrivateChat()throws Exception{
        var ignored=new net.minecraft.nbt.CompoundTag();ignored.putLong(sender.getUUID().toString(),System.currentTimeMillis()+60000);data.player(receiver.getUUID()).put("ignored",ignored);
        assertFalse(CommunicationCommands.deliverPublic(receiver,sender));assertThrows(CommandSyntaxException.class,()->commands.message(source,"Receiver","hello"));
        ignored.putLong(sender.getUUID().toString(),System.currentTimeMillis()-1);assertTrue(CommunicationCommands.deliverPublic(receiver,sender));commands.message(source,"Receiver","hello");verify(receiver).sendSystemMessage(any(Component.class));
    }
    @Test void socialSpyRequiresPermissionAndToggleAndThrottleApplies()throws Exception{
        data.flag(spy.getUUID(),"socialspy",true);commands.message(source,"Receiver","hello");verify(spy,never()).sendSystemMessage(any(Component.class));
        assertThrows(CommandSyntaxException.class,()->commands.message(source,"Receiver","spam"));
        commands=new CommunicationCommands(service);when(service.has(spy,Permissions.PREFIX+"socialspy")).thenReturn(true);commands.message(source,"Receiver","next");verify(spy).sendSystemMessage(any(Component.class));
    }
    @Test void parsedMessageRechecksPermissionAndVanillaAliasesAreReplaced()throws Exception{
        var dispatcher=new CommandDispatcher<CommandSourceStack>();dispatcher.register(net.minecraft.commands.Commands.literal("msg").requires(s->true).then(net.minecraft.commands.Commands.argument("targets",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c->99)));
        commands.register(dispatcher);assertNull(dispatcher.getRoot().getChild("msg").getChild("targets"));var parsed=dispatcher.parse("msg Receiver hello",source);grants.clear();assertThrows(CommandSyntaxException.class,()->dispatcher.execute(parsed));verify(receiver,never()).sendSystemMessage(any(Component.class));
    }
    @Test void replyUsesLatestSuccessfulConversationAndSharedCooldown()throws Exception{
        grants.add(Permissions.PREFIX+"reply");assertThrows(CommandSyntaxException.class,()->commands.replyMessage(source,"no target"));
        commands.message(source,"Receiver","hello");assertThrows(CommandSyntaxException.class,()->commands.replyMessage(source,"spam"));
        var server=source.getServer();var receiverSource=mock(CommandSourceStack.class);when(receiverSource.getPlayerOrException()).thenReturn(receiver);when(receiverSource.getEntity()).thenReturn(receiver);when(receiverSource.getServer()).thenReturn(server);
        when(service.has(receiverSource,Permissions.PREFIX+"msg")).thenReturn(true);when(service.has(receiverSource,Permissions.PREFIX+"reply")).thenReturn(true);
        when(service.message(eq(receiver),anyString())).thenAnswer(c->Component.literal(c.getArgument(1)));
        commands.replyMessage(receiverSource,"response");verify(sender,times(2)).sendSystemMessage(any(Component.class));
        var dispatcher=new CommandDispatcher<CommandSourceStack>();commands.register(dispatcher);
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("r spam",receiverSource));
        commands.forget(sender.getUUID());assertThrows(CommandSyntaxException.class,()->commands.replyMessage(receiverSource,"after logout"));
    }
    @Test void replyRechecksPermissionsAndPrivacyAfterConversationWasEstablished()throws Exception{
        commands.message(source,"Receiver","hello");var server=source.getServer();var receiverSource=mock(CommandSourceStack.class);
        when(receiverSource.getPlayerOrException()).thenReturn(receiver);when(receiverSource.getEntity()).thenReturn(receiver);when(receiverSource.getServer()).thenReturn(server);
        when(service.has(receiverSource,Permissions.PREFIX+"reply")).thenReturn(true);when(service.has(receiverSource,Permissions.PREFIX+"msg")).thenReturn(true);
        var dispatcher=new CommandDispatcher<CommandSourceStack>();commands.register(dispatcher);var parsed=dispatcher.parse("reply response",receiverSource);
        when(service.has(receiverSource,Permissions.PREFIX+"reply")).thenReturn(false);assertThrows(CommandSyntaxException.class,()->dispatcher.execute(parsed));
        when(service.has(receiverSource,Permissions.PREFIX+"reply")).thenReturn(true);when(service.has(receiverSource,Permissions.PREFIX+"msg")).thenReturn(false);assertThrows(CommandSyntaxException.class,()->commands.replyMessage(receiverSource,"blocked"));
        when(service.has(receiverSource,Permissions.PREFIX+"msg")).thenReturn(true);data.flag(sender.getUUID(),"msgtoggle",true);assertThrows(CommandSyntaxException.class,()->commands.replyMessage(receiverSource,"blocked"));
        data.flag(sender.getUUID(),"msgtoggle",false);data.player(receiver.getUUID()).putLong("mutedUntil",Long.MAX_VALUE);assertThrows(CommandSyntaxException.class,()->commands.replyMessage(receiverSource,"muted"));
        verify(sender,times(1)).sendSystemMessage(any(Component.class));verify(spy,never()).sendSystemMessage(any(Component.class));
    }
    @Test void muteAndUnmuteAppendPersistentHistory()throws Exception{
        grants.add(Permissions.PREFIX+"mute");
        var dispatcher=new CommandDispatcher<CommandSourceStack>();commands.register(dispatcher);dispatcher.execute("mute Receiver 2m Chat spam",source);dispatcher.execute("unmute Receiver",source);
        var entries=uk.co.crimecraft.crimeserveressentials.module.utility.ModerationHistory.entries(data,receiver.getUUID());
        assertEquals(2,entries.size());assertEquals("mute",entries.getCompound(0).getString("action"));assertTrue(entries.getCompound(0).getLong("expires")>System.currentTimeMillis());assertEquals("unmute",entries.getCompound(1).getString("action"));
        assertEquals("Chat spam",entries.getCompound(0).getString("reason"));
    }
    @Test void timedMuteExpiryNotifiesOnceAndRetainsOriginalPunishment()throws Exception{
        var now=new java.util.concurrent.atomic.AtomicLong(1000000);commands=new CommunicationCommands(service,now::get,()->true);grants.add(Permissions.PREFIX+"mute");
        var dispatcher=new CommandDispatcher<CommandSourceStack>();commands.register(dispatcher);dispatcher.execute("mute Receiver 2m Spam",source);assertTrue(CommunicationCommands.muted(receiver));
        now.addAndGet(120001);assertFalse(CommunicationCommands.muted(receiver));commands.expireMute(receiver);commands.expireMute(receiver);
        verify(receiver,times(1)).sendSystemMessage(any(Component.class));var entries=uk.co.crimecraft.crimeserveressentials.module.utility.ModerationHistory.entries(data,receiver.getUUID());assertEquals(2,entries.size());assertEquals("Spam",entries.getCompound(0).getString("reason"));assertEquals("mute-expired",entries.getCompound(1).getString("action"));
    }
}
