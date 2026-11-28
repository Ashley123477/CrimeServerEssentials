package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uk.co.crimecraft.crimeserveressentials.module.utility.SidedNetworkCodec;

/** oωo 0.12.15.5 targets a return ordinal changed in NeoForge 21.1.262.
 * Unwrap only its codec after all normal registry/direction checks, on every return.
 */
@Mixin(value=NetworkRegistry.class,remap=false)
public abstract class OwoNetworkCodecMixin {
    @SuppressWarnings("unchecked")
    @Inject(method="getCodec",at=@At("RETURN"),cancellable=true,remap=false)
    private static void cse$unwrapCodec(ResourceLocation id,ConnectionProtocol protocol,PacketFlow flow,
            CallbackInfoReturnable<StreamCodec<? super FriendlyByteBuf,? extends CustomPacketPayload>> result) {
        if(result.getReturnValue() instanceof SidedNetworkCodec sided) {
            result.setReturnValue((StreamCodec<? super FriendlyByteBuf,? extends CustomPacketPayload>)sided.cse$codec(flow));
        }
    }
}
