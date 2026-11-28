package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.lang.reflect.Method;
import java.util.Arrays;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.disclaimer.DisclaimerModule;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FreezePacketsTest {
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @Test void inventoryGuardsRespectFreezeDisclaimerAndReleaseOnTheServerThread() throws Exception {
        var listener = mock(ServerGamePacketListenerImpl.class); var player = mock(ServerPlayer.class);
        var server = mock(MinecraftServer.class); listener.player = player;
        when(player.getServer()).thenReturn(server); when(server.isSameThread()).thenReturn(true);
        Method guard = Arrays.stream(ServerGamePacketListenerImpl.class.getDeclaredMethods())
                .filter(method -> method.getName().contains("cse$disclaimer")).findFirst().orElseThrow();
        guard.setAccessible(true);
        try (var states = mockStatic(PlayerState.class); var disclaimer = mockStatic(DisclaimerModule.class)) {
            for (boolean frozen : new boolean[]{false, true}) for (boolean pending : new boolean[]{false, true}) {
                states.when(() -> PlayerState.frozen(player)).thenReturn(frozen);
                disclaimer.when(() -> DisclaimerModule.blocked(player)).thenReturn(pending);
                var callback = new CallbackInfo("handleSetCreativeModeSlot", true); guard.invoke(listener, callback);
                assertEquals(frozen || pending, callback.isCancelled());
            }
            when(server.isSameThread()).thenReturn(false);
            var callback = new CallbackInfo("handleSetCreativeModeSlot", true); guard.invoke(listener, callback);
            assertFalse(callback.isCancelled(), "Off-thread packets must reach normal server-thread dispatch first");
        }
    }
    @Test void frozenCreativeInventoryAndDropPacketsReturnBeforeAccessingInventory() {
        var listener = mock(ServerGamePacketListenerImpl.class); var player = mock(ServerPlayer.class);
        var server = mock(MinecraftServer.class); listener.player = player;
        when(player.getServer()).thenReturn(server); when(server.isSameThread()).thenReturn(true);
        doCallRealMethod().when(listener).handleSetCreativeModeSlot(any());
        try (var states = mockStatic(PlayerState.class)) {
            states.when(() -> PlayerState.frozen(player)).thenReturn(true);
            listener.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(-1, new ItemStack(Items.DIAMOND)));
            listener.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(36, new ItemStack(Items.DIAMOND)));
            verify(player, never()).getInventory(); verify(player, never()).drop(any(ItemStack.class), anyBoolean());
        }
    }
}
