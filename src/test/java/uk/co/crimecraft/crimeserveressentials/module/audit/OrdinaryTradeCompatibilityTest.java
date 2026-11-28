package uk.co.crimecraft.crimeserveressentials.module.audit;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;
import static org.mockito.Mockito.*;

class OrdinaryTradeCompatibilityTest {
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    private static Class<?> modern() throws Exception {
        assumeTrue(net.neoforged.fml.ModList.get().isLoaded("ceconomy"));
        try { return Class.forName("com.ashley.ceconomy.api.trade.OrdinaryTradeService"); }
        catch(ClassNotFoundException legacy) { assumeTrue(false,"Legacy CEconomy has no ordinary trade service"); return null; }
    }
    @Test void modernServiceTransformsAndRejectedTradeReturnsNormally() throws Exception {
        var service=modern();
        assertTrue(java.util.Arrays.stream(service.getDeclaredMethods()).anyMatch(m->m.getName().contains("crimeserveressentials$ordinary")));
        var postType=Class.forName("com.ashley.ceconomy.block.entity.TradingPostBlockEntity");
        Object post=mock(postType);
        assertEquals("error.ceconomy.trading_post.invalid_trade",service.getMethod("trade",postType,Player.class,int.class).invoke(null,post,mock(ServerPlayer.class),1));
        assertNull(AuditContext.current());
    }
    @Test void receiptCapturesThePreCommitPriceCountDirectionAndIndependentStack() throws Exception {
        modern();
        var postType=Class.forName("com.ashley.ceconomy.block.entity.TradingPostBlockEntity"); Object post=mock(postType);
        var stack=new ItemStack(Items.DIAMOND,2);
        when(postType.getMethod("getTradeStack").invoke(post)).thenReturn(stack);
        when(postType.getMethod("getTradeAmount").invoke(post)).thenReturn(2);
        when(postType.getMethod("getBulkTradePrice",int.class).invoke(post,3)).thenReturn(123L);
        when(postType.getMethod("isBuyMode").invoke(post)).thenReturn(true);
        var receipt=EconomyAudit.ordinaryTrade(post,6);
        assertNotNull(receipt); assertEquals(123,receipt.price()); assertEquals(6,receipt.amount()); assertTrue(receipt.sell());
        stack.setCount(1); assertEquals(2,receipt.stack().getCount());
        assertNull(EconomyAudit.ordinaryTrade(post,5)); assertNull(EconomyAudit.ordinaryTrade(post,0));
    }

    private static final class Trade {
        final Class<?> service, postType;
        final Object post;
        final ServerPlayer player=mock(ServerPlayer.class);
        final BlockPos pos=new BlockPos(3,64,8);
        final ItemStack stack=new ItemStack(Items.DIAMOND,2);
        final AuditService audit=mock(AuditService.class);
        Trade(boolean sell) throws Exception {
            service=modern(); postType=Class.forName("com.ashley.ceconomy.block.entity.TradingPostBlockEntity"); post=mock(postType);
            var playerId=UUID.randomUUID();
            when(player.getUUID()).thenReturn(playerId);
            when(player.getGameProfile()).thenReturn(new com.mojang.authlib.GameProfile(playerId,"Trader"));
            var level=mock(ServerLevel.class);
            when(player.serverLevel()).thenReturn(level); when(player.level()).thenReturn(level);
            when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY).freeze());
            stack.set(DataComponents.CUSTOM_NAME,Component.literal("Original trade item"));
            when(postType.getMethod("getBlockPos").invoke(post)).thenReturn(pos);
            when(postType.getMethod("getTradeStack").invoke(post)).thenReturn(stack);
            when(postType.getMethod("getTradeAmount").invoke(post)).thenReturn(2);
            when(postType.getMethod("getBulkTradePrice",int.class).invoke(post,3)).thenReturn(123L);
            when(postType.getMethod("isBuyMode").invoke(post)).thenReturn(sell);
            when(postType.getMethod("getFileKey").invoke(post)).thenReturn("catalog/test");
            var ownerType=Class.forName("com.ashley.ceconomy.api.security.SecurityProfile"); var owner=mock(ownerType);
            when(postType.getMethod("getSecurityProfile").invoke(post)).thenReturn(owner);
            when(ownerType.getMethod("getOwnerName").invoke(owner)).thenReturn("Owner");
            when(ownerType.getMethod("getOwnerID").invoke(owner)).thenReturn(UUID.randomUUID());
        }
        String wrapped(Operation<String> operation) throws Exception {
            var handler=Arrays.stream(service.getDeclaredMethods()).filter(method->method.getName().contains("crimeserveressentials$ordinary")
                    && method.getParameterCount()==4).findFirst().orElseThrow();
            handler.setAccessible(true);
            return (String)handler.invoke(null,post,player,6,operation);
        }
    }

    @ParameterizedTest @ValueSource(booleans={false,true})
    void successfulBuyAndSellRecordOnceWithTheOriginalReceiptAndSharedContext(boolean sell) throws Exception {
        var trade=new Trade(sell);
        try(var active=mockStatic(AuditService.class,CALLS_REAL_METHODS);
            var outer=AuditContext.open(trade.player,"packet",BlockPos.ZERO)) {
            active.when(AuditService::active).thenReturn(trade.audit);
            var packetContext=AuditContext.current();
            assertNull(trade.wrapped(arguments->{
                var context=AuditContext.current();
                assertEquals(sell?"trade_sell":"trade_buy",context.cause()); assertEquals(trade.pos,context.anchor());
                assertEquals(packetContext.transaction(),context.transaction()); assertEquals(trade.player.getUUID().toString(),context.uuid());
                try {
                    when(trade.postType.getMethod("getBulkTradePrice",int.class).invoke(trade.post,3)).thenReturn(999L);
                } catch(Exception failure) { throw new AssertionError(failure); }
                trade.stack.set(DataComponents.CUSTOM_NAME,Component.literal("Changed after commit")); trade.stack.setCount(1);
                return null;
            }));
            var details=ArgumentCaptor.forClass(String.class); var item=ArgumentCaptor.forClass(String.class);
            verify(trade.audit).record(eq(trade.player),eq(sell?"trade_sell":"trade_buy"),eq(trade.pos),anyString(),details.capture(),eq(""),item.capture());
            assertTrue(details.getValue().contains("count=6; price=123;")); assertTrue(details.getValue().contains("fileKey=catalog/test"));
            assertTrue(item.getValue().contains("Original trade item")); assertFalse(item.getValue().contains("Changed after commit"));
            verifyNoMoreInteractions(trade.audit); assertEquals(packetContext,AuditContext.current());
        }
        assertNull(AuditContext.current());
    }

    @Test void rejectedAndThrowingTradesDoNotCreateSuccessRecordsOrLeakTheirContext() throws Exception {
        var trade=new Trade(true);
        try(var active=mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(trade.audit);
            assertEquals("rejected",trade.wrapped(arguments->"rejected")); assertNull(AuditContext.current());
            var failure=assertThrows(InvocationTargetException.class,()->trade.wrapped(arguments->{throw new IllegalStateException("Trade failed");}));
            assertEquals("Trade failed",failure.getCause().getMessage()); assertNull(AuditContext.current()); verifyNoInteractions(trade.audit);
        }
    }

    @Test void invalidQuoteRejectionDoesNotMakeAuditStorageUnhealthyButMissingSuccessReceiptIsReported() throws Exception {
        var trade=new Trade(false);
        when(trade.postType.getMethod("getBulkTradePrice",int.class).invoke(trade.post,3)).thenThrow(new IllegalArgumentException("Invalid quantity"));
        try(var active=mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(trade.audit);
            assertEquals("invalid_trade",trade.wrapped(arguments->"invalid_trade")); verifyNoInteractions(trade.audit);
            assertNull(trade.wrapped(arguments->null)); verify(trade.audit).captureFailure(any(IllegalStateException.class));
            verifyNoMoreInteractions(trade.audit); assertNull(AuditContext.current());
        }
    }

    @Test void inactiveAuditDoesNotInspectOrChangeTheTradeResult() throws Exception {
        var trade=new Trade(false); clearInvocations(trade.post);
        try(var active=mockStatic(AuditService.class)) {
            assertEquals("rejected",trade.wrapped(arguments->{ assertNull(AuditContext.current()); return "rejected"; }));
            verifyNoInteractions(trade.post,trade.audit);
        }
    }

    @ParameterizedTest @ValueSource(booleans={false,true})
    void legacyEntryPointsDelegateToTheModernServiceWithoutCrashingOrLoggingARejectedTrade(boolean sell) throws Exception {
        var trade=new Trade(sell);
        var helper=Class.forName("com.ashley.ceconomy.api.general.TradeHelper");
        var walletType=Class.forName("com.ashley.ceconomy.api.currency.inventory.ItemCurrencyInventory");
        try(var active=mockStatic(AuditService.class);
            var notifications=mockStatic(Class.forName("com.ashley.ceconomy.packet.TradingPostSendErrorMessage"))) {
            active.when(AuditService::active).thenReturn(trade.audit);
            helper.getMethod(sell?"handleSell":"handlePurchase",trade.postType,ItemStack.class,long.class,int.class,Player.class,walletType)
                    .invoke(null,trade.post,trade.stack,123L,6,trade.player,null);
            verifyNoInteractions(trade.audit); assertNull(AuditContext.current());
        }
    }
}
