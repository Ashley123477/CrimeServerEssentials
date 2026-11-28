package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Give modded clients time to rebuild registries and block-state caches before joining. */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ConfigurationHandoverTimeoutMixin {
    @ModifyConstant(method = "checkIfClosed", constant = @Constant(longValue = 15000L))
    private long cse$configurationHandoverGrace(long nativeTimeout) {
        return (Object) this instanceof ServerConfigurationPacketListenerImpl ? 60000L : nativeTimeout;
    }
}
