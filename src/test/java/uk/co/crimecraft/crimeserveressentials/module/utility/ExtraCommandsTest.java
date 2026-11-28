package uk.co.crimecraft.crimeserveressentials.module.utility;
import java.util.*;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExtraCommandsTest {
    private PermissionService permissions; private MinecraftServer server; private ServerPlayer player;private CommandSourceStack source;private ExtraCommands commands;private final Set<String> grants=new HashSet<>();
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}
    @BeforeEach void setup()throws Exception{
        grants.clear();player=mock(ServerPlayer.class);source=mock(CommandSourceStack.class);permissions=mock(PermissionService.class);server=mock(MinecraftServer.class);var players=mock(PlayerList.class);
        UUID id=UUID.randomUUID();var profile=new com.mojang.authlib.GameProfile(id,"Tester");
        when(player.getUUID()).thenReturn(id);when(player.getInventory()).thenReturn(new Inventory(player));when(player.getGameProfile()).thenReturn(profile);
        when(player.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY).freeze());
        var menuField=net.minecraft.world.entity.player.Player.class.getDeclaredField("inventoryMenu");menuField.setAccessible(true);menuField.set(player,mock(InventoryMenu.class));
        when(source.getPlayerOrException()).thenReturn(player);when(source.getEntity()).thenReturn(player);when(source.getServer()).thenReturn(server);when(server.getPlayerList()).thenReturn(players);when(players.getPlayer(id)).thenReturn(player);when(players.getPlayerByName("Tester")).thenReturn(player);
        when(permissions.has(eq(source),anyString())).thenAnswer(c->grants.contains(c.getArgument(1)));commands=new ExtraCommands(permissions,()->true,p->null);
        when(player.getServer()).thenReturn(server);when(player.isAlive()).thenReturn(true);
        doAnswer(c->{((Runnable)c.getArgument(0)).run();return null;}).when(server).execute(any(Runnable.class));
    }
    private String token(){var capture=ArgumentCaptor.forClass(java.util.function.Supplier.class);verify(source,atLeastOnce()).sendSuccess(capture.capture(),eq(false));String text=((Component)capture.getValue().get()).getString();return text.substring(text.lastIndexOf(' ')+1);}
    @Test void clearRequiresPermissionConfirmationAndUnchangedSnapshot()throws Exception{
        player.getInventory().setItem(0,new ItemStack(Items.DIAMOND,3));
        assertThrows(CommandSyntaxException.class,()->commands.clear(source,null,null));grants.add(Permissions.PREFIX+"clearinventory");commands.clear(source,null,null);
        assertEquals(3,player.getInventory().getItem(0).getCount());String token=token();player.getInventory().setItem(1,new ItemStack(Items.GOLD_INGOT));
        assertThrows(CommandSyntaxException.class,()->commands.clear(source,null,token));assertEquals(3,player.getInventory().getItem(0).getCount());
        commands.clear(source,null,null);String fresh=token();commands.clear(source,null,fresh);assertTrue(player.getInventory().isEmpty());assertThrows(CommandSyntaxException.class,()->commands.clear(source,null,fresh));
    }
    @Test void clearingRechecksPermissionBeforeDestructiveAction()throws Exception{
        grants.add(Permissions.PREFIX+"clearinventory");player.getInventory().setItem(0,new ItemStack(Items.DIAMOND));commands.clear(source,null,null);String token=token();grants.clear();
        assertThrows(CommandSyntaxException.class,()->commands.clear(source,null,token));assertTrue(player.getInventory().getItem(0).is(Items.DIAMOND));
    }
    @Test void xpBoundsAndTotalFormula()throws Exception{
        grants.add(Permissions.PREFIX+"exp");player.experienceLevel=10000;
        assertThrows(CommandSyntaxException.class,()->commands.xp(source,"add",1,null));
        assertEquals(0,ExtraCommands.totalXp(0));assertEquals(352,ExtraCommands.totalXp(16));assertEquals(1507,ExtraCommands.totalXp(31));assertEquals(1628,ExtraCommands.totalXp(32));
        commands.xp(source,"set",32,null);verify(player).setExperienceLevels(32);verify(player).setExperiencePoints(0);assertEquals(1628,player.totalExperience);
    }
    @Test void killRootReplacesVanillaPermissionAndRejectsSelectors()throws Exception{
        var dispatcher=new CommandDispatcher<CommandSourceStack>();dispatcher.register(net.minecraft.commands.Commands.literal("kill").requires(s->true).then(net.minecraft.commands.Commands.argument("targets",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c->99)));
        commands.register(dispatcher);assertNull(dispatcher.getRoot().getChild("kill").getChild("targets"));assertThrows(CommandSyntaxException.class,()->dispatcher.execute("kill",source));
        grants.add(Permissions.PREFIX+"kill");dispatcher.execute("kill",source);verify(player).kill();
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("kill @a",source));
    }
    @Test void durationParsingIsBoundedAndRejectsAmbiguousInput()throws Exception{
        assertEquals(120000,CommandSupport.duration("2m"));assertEquals(86400000,CommandSupport.duration("1d"));
        for(String bad:List.of("0m","-1m","forever","2","9999999d","1w"))assertThrows(CommandSyntaxException.class,()->CommandSupport.duration(bad));
    }
    @Test void clearWaitsForDurableBackupAndReportsRecoveryId()throws Exception{
        var pending=new java.util.concurrent.CompletableFuture<Long>();commands=new ExtraCommands(permissions,()->true,p->pending);
        grants.add(Permissions.PREFIX+"clearinventory");player.getInventory().setItem(0,new ItemStack(Items.DIAMOND));
        commands.clear(source,null,null);String nonce=token();commands.clear(source,null,nonce);
        assertFalse(player.getInventory().isEmpty());pending.complete(42L);assertTrue(player.getInventory().isEmpty());
        assertTrue(token().endsWith("#42."));
    }
    @Test void backupFailureCancelsClear()throws Exception{
        var pending=new java.util.concurrent.CompletableFuture<Long>();commands=new ExtraCommands(permissions,()->true,p->pending);
        grants.add(Permissions.PREFIX+"clearinventory");player.getInventory().setItem(0,new ItemStack(Items.DIAMOND));
        commands.clear(source,null,null);commands.clear(source,null,token());pending.completeExceptionally(new java.io.IOException("disk full"));
        assertFalse(player.getInventory().isEmpty());verify(source).sendFailure(argThat(c->c.getString().contains("Backup failed")));
    }
    @Test void changingInventoryDuringClearBackupCancelsClear()throws Exception{
        var pending=new java.util.concurrent.CompletableFuture<Long>();commands=new ExtraCommands(permissions,()->true,p->pending);
        grants.add(Permissions.PREFIX+"clearinventory");player.getInventory().setItem(0,new ItemStack(Items.DIAMOND));
        commands.clear(source,null,null);commands.clear(source,null,token());player.getInventory().setItem(1,new ItemStack(Items.APPLE));pending.complete(42L);
        assertTrue(player.getInventory().getItem(1).is(Items.APPLE));assertTrue(player.getInventory().getItem(0).is(Items.DIAMOND));
        verify(source).sendFailure(argThat(c->c.getString().contains("Inventory changed")));
    }
    @Test void revokingPermissionDuringClearBackupCancelsClear()throws Exception{
        var pending=new java.util.concurrent.CompletableFuture<Long>();commands=new ExtraCommands(permissions,()->true,p->pending);
        grants.add(Permissions.PREFIX+"clearinventory");player.getInventory().setItem(0,new ItemStack(Items.DIAMOND));
        commands.clear(source,null,null);commands.clear(source,null,token());grants.clear();pending.complete(42L);
        assertFalse(player.getInventory().isEmpty());verify(source).sendFailure(any());
    }

}
