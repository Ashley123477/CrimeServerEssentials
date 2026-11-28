package uk.co.crimecraft.crimeserveressentials.module.audit;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assumptions.*;
import static org.junit.jupiter.api.Assertions.*;

/** Class loading runs Mixin verification for optional bytecode, not just Java compilation. */
class EconomyMixinIntegrationTest {
    @Test void allCeconomyTargetsTransformWhenOptionalJarIsProvided() throws Exception {
        assumeTrue(net.neoforged.fml.ModList.get().isLoaded("ceconomy"));
        String[] targets={"api.currency.inventory.ItemCurrencyInventory","api.currency.inventory.BlockCurrencyInventory",
                "api.currency.inventory.EnderCurrencyInventory","block.entity.BankBlockEntity","api.general.TradeHelper","api.currency.CurrencyHelper",
                "packet.WalletDepositPacket","packet.WalletWithdrawPacket","packet.BankDepositPacket","packet.BankWithdrawPacket",
                "packet.EnderBankDepositPacket","packet.EnderBankWithdrawPacket","packet.TradingPostBulkTradePacket",
                "packet.TradingPostSetTradePriceC2SPacket","packet.TradingPostSetTradeAmountC2SPacket",
                "packet.TradingPostSetTradeStackC2SPacket","packet.TradingPostSetBuyModeC2SPacket"};
        for(String target:targets) {
            var transformed=Class.forName("com.ashley.ceconomy."+target);
            assertTrue(java.util.Arrays.stream(transformed.getDeclaredMethods()).anyMatch(m->m.getName().contains("crimeserveressentials$")),"Missing audit injection: "+target);
        }
        var bank=Class.forName("com.ashley.ceconomy.api.currency.inventory.BlockCurrencyInventory").getConstructor(long.class).newInstance(1000L);
        bank.getClass().getMethod("setCurrency",long.class).invoke(bank,50L);
        assertEquals(50L,EconomyAudit.balance(bank));
    }
}
