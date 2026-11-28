package uk.co.crimecraft.crimeserveressentials.module.chat;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import net.luckperms.api.*;
import net.luckperms.api.model.user.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.AdminData;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class QuestTagGrantsTest {
    @Test void onlyScopedTagIdsAreAccepted(){
        for(String tag:List.of("vip","cannabis_tier1","s2_player"))assertTrue(QuestTagGrants.valid(tag));
        for(String tag:List.of("","*","admin.permission","vip true","x".repeat(49)))assertFalse(QuestTagGrants.valid(tag));
        assertThrows(IllegalArgumentException.class,()->QuestTagGrants.enqueue(null,"*"));
    }
    @Test void rewardsSavePendingGrantUntilLuckPermsConfirmsPersistence(){
        var data=new AdminData();var server=mock(MinecraftServer.class);var world=mock(ServerLevel.class);var storage=mock(DimensionDataStorage.class);
        when(server.overworld()).thenReturn(world);when(world.getDataStorage()).thenReturn(storage);when(storage.computeIfAbsent(any(),eq("crimeserveressentials_admin"))).thenReturn(data);
        doAnswer(c->{((Runnable)c.getArgument(0)).run();return null;}).when(server).execute(any(Runnable.class));
        var player=mock(ServerPlayer.class);UUID id=UUID.randomUUID();when(player.getUUID()).thenReturn(id);when(player.getServer()).thenReturn(server);
        var api=mock(LuckPerms.class);var users=mock(UserManager.class);when(api.getUserManager()).thenReturn(users);var user=mock(User.class,RETURNS_DEEP_STUBS);
        var saved=new CompletableFuture<Void>();
        when(users.modifyUser(eq(id),any())).thenAnswer(c->{return saved;});
        try(var provider=mockStatic(LuckPermsProvider.class)){
            provider.when(LuckPermsProvider::get).thenReturn(api);QuestTagGrants.enqueue(player,"cannabis_tier1");
            assertTrue(data.player(id).getCompound("pendingQuestTags").getBoolean("cannabis_tier1"));
            verify(users).modifyUser(eq(id),any());
            saved.complete(null);assertTrue(data.player(id).getCompound("pendingQuestTags").isEmpty());
        }
    }
    @Test void unavailableProviderLeavesEntitlementForRetryAndRestart(){
        var data=new AdminData();var server=mock(MinecraftServer.class);var world=mock(ServerLevel.class);var storage=mock(DimensionDataStorage.class);
        when(server.overworld()).thenReturn(world);when(world.getDataStorage()).thenReturn(storage);when(storage.computeIfAbsent(any(),anyString())).thenReturn(data);
        var player=mock(ServerPlayer.class);UUID id=UUID.randomUUID();when(player.getUUID()).thenReturn(id);when(player.getServer()).thenReturn(server);
        try(var provider=mockStatic(LuckPermsProvider.class)){
            provider.when(LuckPermsProvider::get).thenThrow(new IllegalStateException("Unavailable"));QuestTagGrants.enqueue(player,"s2_player");
        }
        var loaded=AdminData.load(data.save(new net.minecraft.nbt.CompoundTag(),null),null);assertTrue(loaded.player(id).getCompound("pendingQuestTags").getBoolean("s2_player"));
    }
}
