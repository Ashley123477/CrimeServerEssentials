package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.*;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.*;
import net.minecraft.nbt.Tag;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.*;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StaffNotesTest {
    private AdminData data;
    private CommandSourceStack source;
    private UUID target, author;
    private final Set<String> grants=new HashSet<>();
    private CommandDispatcher<CommandSourceStack> dispatcher;
    private boolean enabled;
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}
    @BeforeEach void setup(){
        grants.clear();enabled=true;data=new AdminData();target=UUID.randomUUID();author=UUID.randomUUID();
        source=mock(CommandSourceStack.class);var server=mock(MinecraftServer.class);var world=mock(ServerLevel.class);
        var storage=mock(DimensionDataStorage.class);var players=mock(PlayerList.class);var staff=mock(ServerPlayer.class);var victim=mock(ServerPlayer.class);
        when(source.getServer()).thenReturn(server);when(source.getTextName()).thenReturn("OriginalAuthor");when(source.getEntity()).thenReturn(staff);when(staff.getUUID()).thenReturn(author);
        when(server.overworld()).thenReturn(world);when(world.getDataStorage()).thenReturn(storage);when(storage.computeIfAbsent(any(),eq("crimeserveressentials_admin"))).thenReturn(data);
        when(server.getPlayerList()).thenReturn(players);when(players.getPlayerByName("Target")).thenReturn(victim);when(victim.getGameProfile()).thenReturn(new com.mojang.authlib.GameProfile(target,"Target"));
        var permissions=mock(PermissionService.class);when(permissions.has(eq(source),anyString())).thenAnswer(c->grants.contains(c.getArgument(1)));
        dispatcher=new CommandDispatcher<>();new StaffNoteCommands(permissions,()->enabled).register(dispatcher);
    }
    private void grant(String... actions){grants.add(Permissions.PREFIX+"dossier.notes");for(String action:actions)grants.add(Permissions.PREFIX+"dossier.notes."+action);}
    @Test void correctionsAndWithdrawalPreserveOriginalAndAllAttributedRevisionsAcrossRestart(){
        UUID id=StaffNotes.add(source,target,"Original allegation");var original=StaffNotes.find(data,target,id);
        UUID editor=UUID.randomUUID();when(source.getTextName()).thenReturn("Reviewer");when(source.getEntity().getUUID()).thenReturn(editor);
        StaffNotes.revise(source,target,id,"Corrected account","Reviewed evidence",false);
        StaffNotes.revise(source,target,id,"Further clarification","Additional evidence",false);
        StaffNotes.revise(source,target,id,"","Allegation disproven",true);
        var loaded=AdminData.load(data.save(new CompoundTag(),null),null);var note=StaffNotes.find(loaded,target,id);
        for(String key:List.of("reason","staff","staffId","time","noteId"))assertEquals(original.get(key),note.get(key));
        assertEquals("withdrawn",StaffNotes.status(note));assertEquals("Further clarification",StaffNotes.currentText(note));
        var revisions=note.getList("revisions",Tag.TAG_COMPOUND);assertEquals(3,revisions.size());
        assertEquals("Corrected account",revisions.getCompound(0).getString("text"));assertEquals("Reviewed evidence",revisions.getCompound(0).getString("reason"));
        for(int i=0;i<3;i++){assertEquals("Reviewer",revisions.getCompound(i).getString("staff"));assertEquals(editor.toString(),revisions.getCompound(i).getString("staffId"));assertTrue(revisions.getCompound(i).getLong("time")>0);}
        assertThrows(IllegalArgumentException.class,()->StaffNotes.revise(source,target,id,"Again","No",false));
        assertThrows(IllegalArgumentException.class,()->StaffNotes.revise(source,target,id,"","Again",true));
        assertTrue(ModerationHistory.entries(loaded,target).isEmpty());
    }
    @Test void legacyIdsAreStableAndSurviveRetentionAndRestart(){
        var legacy=new CompoundTag();legacy.putString("reason","Legacy text");legacy.putString("staff","Legacy author");legacy.putLong("time",123);
        var list=new ListTag();list.add(legacy);data.player(target).put("staffNotes",list);
        var migrated=StaffNotes.entries(data,target).getCompound(0);UUID id=migrated.getUUID("noteId");assertEquals(legacy.getString("reason"),migrated.getString("reason"));
        assertEquals(id,StaffNotes.entries(data,target).getCompound(0).getUUID("noteId"));
        var loaded=AdminData.load(data.save(new CompoundTag(),null),null);assertEquals(id,StaffNotes.find(loaded,target,id).getUUID("noteId"));
        UUID kept=StaffNotes.add(source,target,"Keep me");for(int i=0;i<999;i++)StaffNotes.add(source,target,"New "+i);
        assertEquals(1000,StaffNotes.entries(data,target).size());assertEquals("Keep me",StaffNotes.find(data,target,kept).getString("reason"));
        assertThrows(IllegalArgumentException.class,()->StaffNotes.find(data,target,id));
    }
    @Test void unknownIdsWrongPlayersAndInvalidInputNeverAlterTheNote(){
        UUID id=StaffNotes.add(source,target,"Original");var before=StaffNotes.find(data,target,id);
        assertThrows(IllegalArgumentException.class,()->StaffNotes.revise(source,UUID.randomUUID(),id,"Other","Reason",false));
        assertThrows(IllegalArgumentException.class,()->StaffNotes.revise(source,target,UUID.randomUUID(),"Other","Reason",false));
        for(String bad:List.of(""," ","x".repeat(257))){
            assertThrows(IllegalArgumentException.class,()->StaffNotes.revise(source,target,id,bad,"Reason",false));
            assertThrows(IllegalArgumentException.class,()->StaffNotes.revise(source,target,id,"Other",bad,true));
        }
        assertEquals(before,StaffNotes.find(data,target,id));
        var copy=StaffNotes.find(data,target,id);copy.putString("reason","Tampered");assertEquals(before,StaffNotes.find(data,target,id));
    }
    @Test void revisionLimitKeepsHistoryAndStillAllowsWithdrawal(){
        UUID id=StaffNotes.add(source,target,"Original");
        for(int i=0;i<StaffNotes.MAX_REVISIONS;i++)StaffNotes.revise(source,target,id,"Replacement "+i,"Reason "+i,false);
        assertThrows(IllegalArgumentException.class,()->StaffNotes.revise(source,target,id,"Overflow","Reason",false));
        StaffNotes.revise(source,target,id,"","Withdraw after review",true);
        assertEquals(101,StaffNotes.find(data,target,id).getList("revisions",Tag.TAG_COMPOUND).size());
        assertEquals("Original",StaffNotes.find(data,target,id).getString("reason"));
    }
    @Test void commandsRequireSeparateGrantsAndRecheckParsedCommands()throws Exception{
        UUID id=StaffNotes.add(source,target,"Original");grant("add");
        String correction="staffnote correct Target "+id+" \"Evidence review\" Corrected text";
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute(correction,source));
        grant("correct");var parsed=dispatcher.parse(correction,source);grants.remove(Permissions.PREFIX+"dossier.notes.correct");
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute(parsed));assertEquals("original",StaffNotes.status(StaffNotes.find(data,target,id)));
        grant("correct");assertEquals(1,dispatcher.execute(correction,source));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("staffnote withdraw Target "+id+" Wrong evidence",source));
        grant("withdraw");var withdrawal=dispatcher.parse("staffnote withdraw Target "+id+" Wrong evidence",source);enabled=false;
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute(withdrawal));enabled=true;assertEquals(1,dispatcher.execute(withdrawal));
        assertEquals("withdrawn",StaffNotes.status(StaffNotes.find(data,target,id)));
    }
    @Test void readOnlyStaffCanListAndReadHistoryWithoutAddOrEditGrant()throws Exception{
        UUID id=StaffNotes.add(source,target,"Original");grant();
        assertEquals(1,dispatcher.execute("staffnote list Target",source));
        assertEquals(1,dispatcher.execute("staffnote history Target "+id,source));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("staffnote Target Add attempt",source));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("staffnote list Target 2",source));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("staffnote history Target "+id+" 2",source));
    }
}
