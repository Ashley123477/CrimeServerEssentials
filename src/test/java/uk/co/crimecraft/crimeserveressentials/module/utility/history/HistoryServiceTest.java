package uk.co.crimecraft.crimeserveressentials.module.utility.history;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.*;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HistoryServiceTest {
    private HistoryService service;private ServerPlayer staff,other;private AdminData data;private UUID target;private CommandSourceStack source;
    private final Set<String> grants=new HashSet<>();private final AtomicLong clock=new AtomicLong();
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}
    @BeforeEach void setup(){
        grants.clear();clock.set(0);var permissions=mock(PermissionService.class);var server=mock(MinecraftServer.class);var world=mock(ServerLevel.class);var storage=mock(DimensionDataStorage.class);var players=mock(PlayerList.class);data=new AdminData();
        when(server.overworld()).thenReturn(world);when(world.getDataStorage()).thenReturn(storage);when(storage.computeIfAbsent(any(),eq("crimeserveressentials_admin"))).thenReturn(data);when(server.getPlayerList()).thenReturn(players);
        staff=mock(ServerPlayer.class);other=mock(ServerPlayer.class);when(staff.getUUID()).thenReturn(UUID.randomUUID());when(other.getUUID()).thenReturn(UUID.randomUUID());when(staff.getServer()).thenReturn(server);
        target=UUID.randomUUID();var victim=mock(ServerPlayer.class);when(victim.getGameProfile()).thenReturn(new com.mojang.authlib.GameProfile(target,"Target"));when(players.getPlayerByName("Target")).thenReturn(victim);
        when(permissions.has(eq(staff),anyString())).thenAnswer(c->grants.contains(c.getArgument(1)));service=new HistoryService(permissions,()->true,clock::get);
        source=mock(CommandSourceStack.class);when(source.getServer()).thenReturn(server);when(source.getTextName()).thenReturn("Moderator");
        grants.add(Permissions.PREFIX+"warnings");grants.add(Permissions.PREFIX+"warnings.gui");
        for(int i=0;i<12;i++)ModerationHistory.record(source,target,i%2==0?"warn":"tempban","Reason "+i,i%2==0?0:2000000);
    }
    @Test void pagedHistoryFiltersReasonsAndStaffWithoutMutatingRecords()throws Exception{
        var first=service.start(staff,"Target");assertEquals(12,first.total());assertEquals(5,first.entries().size());assertEquals("Reason 11",first.entries().getFirst().reason());
        var second=service.handle(staff,new HistoryPayload.Action(first.token(),"page","",1));assertEquals(1,second.page());assertEquals("Reason 6",second.entries().getFirst().reason());
        clock.addAndGet(300000000);var bans=service.handle(staff,new HistoryPayload.Action(first.token(),"filter","ban",0));assertEquals(6,bans.total());
        clock.addAndGet(300000000);var searched=service.handle(staff,new HistoryPayload.Action(first.token(),"query","reason 11",0));assertEquals(1,searched.total());
        assertEquals(12,ModerationHistory.entries(data,target).size());
    }
    @Test void tokensAreScopedToStaffAndPermissionRevocationClosesView()throws Exception{
        var first=service.start(staff,"Target");assertNull(service.handle(other,new HistoryPayload.Action(first.token(),"refresh","",0)));assertNull(service.handle(staff,new HistoryPayload.Action(UUID.randomUUID(),"refresh","",0)));
        grants.remove(Permissions.PREFIX+"warnings.gui");var denied=service.handle(staff,new HistoryPayload.Action(first.token(),"refresh","",0));assertFalse(denied.allowed());assertTrue(denied.entries().isEmpty());
        assertNull(service.handle(staff,new HistoryPayload.Action(first.token(),"refresh","",0)));
    }
    @Test void invalidFiltersPagesAndMutationRequestsAreRejectedAndOpeningIsLimited()throws Exception{
        var first=service.start(staff,"Target");assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->service.start(staff,"Target"));
        assertNull(service.handle(staff,new HistoryPayload.Action(first.token(),"ban","Target",0)));clock.addAndGet(300000000);
        assertNull(service.handle(staff,new HistoryPayload.Action(first.token(),"filter","invalid",0)));clock.addAndGet(300000000);
        assertNull(service.handle(staff,new HistoryPayload.Action(first.token(),"page","",Integer.MAX_VALUE)));clock.addAndGet(300000000);
        var snapshot=service.handle(staff,new HistoryPayload.Action(first.token(),"refresh","",0));assertEquals(12,snapshot.total());assertEquals(12,ModerationHistory.entries(data,target).size());
        clock.set(600000000001L);assertFalse(service.handle(staff,new HistoryPayload.Action(first.token(),"refresh","",0)).allowed());
    }
    @Test void notesNeedSeparatePermissionAndDisappearImmediatelyOnRevocation()throws Exception{
        StaffNotes.add(source,target,"Investigate missing diamonds");var first=service.start(staff,"Target");
        var denied=service.handle(staff,new HistoryPayload.Action(first.token(),"filter","notes",0));assertEquals(0,denied.total());assertTrue(denied.feedback().contains("permission"));
        grants.add(Permissions.PREFIX+"dossier.notes");clock.addAndGet(300000000);
        var notes=service.handle(staff,new HistoryPayload.Action(first.token(),"refresh","",0));assertEquals(1,notes.total());assertEquals("note",notes.entries().getFirst().action());
        grants.remove(Permissions.PREFIX+"dossier.notes");clock.addAndGet(300000000);
        assertEquals(0,service.handle(staff,new HistoryPayload.Action(first.token(),"refresh","",0)).total());
        assertEquals(12,ModerationHistory.entries(data,target).size());assertEquals(1,StaffNotes.entries(data,target).size());
    }
    @Test void activeRestrictionsDoNotInferBansFromHistoricalEntries()throws Exception{
        var first=service.start(staff,"Target");
        var active=service.handle(staff,new HistoryPayload.Action(first.token(),"filter","active",0));assertEquals(0,active.total());
        data.player(target).putLong("mutedUntil",System.currentTimeMillis()+60000);clock.addAndGet(300000000);
        var muted=service.handle(staff,new HistoryPayload.Action(first.token(),"refresh","",0));assertEquals(1,muted.total());assertEquals("active-mute",muted.entries().getFirst().action());
        data.player(target).putLong("mutedUntil",0);clock.addAndGet(300000000);
        assertEquals(0,service.handle(staff,new HistoryPayload.Action(first.token(),"refresh","",0)).total());
    }
    @Test void recoveryLinksRequireTheirOwnPermissions()throws Exception{
        var first=service.start(staff,"Target");
        var denied=service.handle(staff,new HistoryPayload.Action(first.token(),"snapshots","",0));assertTrue(denied.feedback().contains("snapshots.view"));
        clock.addAndGet(300000000);denied=service.handle(staff,new HistoryPayload.Action(first.token(),"audit","",0));assertTrue(denied.feedback().contains("audit.lookup"));
    }
    @Test void staffNotesPersistWithWorldDataWithoutBecomingPunishments(){
        StaffNotes.add(source,target,"Private staff context");
        var saved=data.save(new net.minecraft.nbt.CompoundTag(),null);var loaded=AdminData.load(saved,null);
        assertEquals("Private staff context",StaffNotes.entries(loaded,target).getCompound(0).getString("reason"));
        assertEquals(12,ModerationHistory.entries(loaded,target).size());
    }

    @Test void activeBanUsesCurrentBanListAndDisappearsOnRemoval()throws Exception{
        var bans=mock(net.minecraft.server.players.UserBanList.class);var players=staff.getServer().getPlayerList();when(players.getBans()).thenReturn(bans);
        var ban=new net.minecraft.server.players.UserBanListEntry(new com.mojang.authlib.GameProfile(target,"Target"),new Date(),"Administrator",null,"Current ban reason");
        when(bans.isBanned(any())).thenReturn(true);when(bans.get(any(com.mojang.authlib.GameProfile.class))).thenReturn(ban);
        var first=service.start(staff,"Target");var active=service.handle(staff,new HistoryPayload.Action(first.token(),"filter","active",0));
        assertEquals(1,active.total());assertEquals("Current ban reason",active.entries().getFirst().reason());assertEquals(Long.MAX_VALUE,active.entries().getFirst().expiry());
        when(bans.isBanned(any())).thenReturn(false);clock.addAndGet(300000000);
        assertEquals(0,service.handle(staff,new HistoryPayload.Action(first.token(),"refresh","",0)).total());
    }

    @Test void dossierShowsCorrectedAndWithdrawnStatesAndSearchesRevisionReasons()throws Exception{
        UUID id=StaffNotes.add(source,target,"Original claim");StaffNotes.revise(source,target,id,"Corrected claim","Reviewed video",false);
        grants.add(Permissions.PREFIX+"dossier.notes");var first=service.start(staff,"Target");
        var notes=service.handle(staff,new HistoryPayload.Action(first.token(),"filter","notes",0));
        assertEquals("note-corrected",notes.entries().getFirst().action());assertEquals("Corrected claim",notes.entries().getFirst().reason());assertEquals(id.toString(),notes.entries().getFirst().noteId());
        clock.addAndGet(300000000);var search=service.handle(staff,new HistoryPayload.Action(first.token(),"query","Reviewed video",0));assertEquals(1,search.total());
        StaffNotes.revise(source,target,id,"","Withdrawn after review",true);clock.addAndGet(300000000);
        assertEquals("note-withdrawn",service.handle(staff,new HistoryPayload.Action(first.token(),"refresh","",0)).entries().getFirst().action());
        grants.remove(Permissions.PREFIX+"dossier.notes");clock.addAndGet(300000000);
        assertTrue(service.handle(staff,new HistoryPayload.Action(first.token(),"notehistory",id.toString(),0)).entries().isEmpty());
    }
    @Test void dossierRejectsForgedNoteIdForAnotherPlayer()throws Exception{
        var id=StaffNotes.add(source,UUID.randomUUID(),"Other player's confidential note");grants.add(Permissions.PREFIX+"dossier.notes");var first=service.start(staff,"Target");
        var result=service.handle(staff,new HistoryPayload.Action(first.token(),"notehistory",id.toString(),0));assertTrue(result.feedback().contains("Unknown note ID"));
    }

}
