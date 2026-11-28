package uk.co.crimecraft.crimeserveressentials.module.disclaimer;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import uk.co.crimecraft.crimeserveressentials.CrimeServerEssentials;

public record DisclaimerPayload(UUID token, boolean open, boolean accepted, String title, String text, String url, String feedback) implements CustomPacketPayload {
    public DisclaimerPayload { text=DisclaimerSettings.displayText(text); }
    public static final Type<DisclaimerPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CrimeServerEssentials.MOD_ID,"disclaimer"));
    public static final StreamCodec<RegistryFriendlyByteBuf,DisclaimerPayload> CODEC = StreamCodec.of((b,p)->{
        b.writeUUID(p.token());b.writeBoolean(p.open());b.writeBoolean(p.accepted());b.writeUtf(p.title(),128);b.writeUtf(p.text(),8192);b.writeUtf(p.url(),2048);b.writeUtf(p.feedback(),256);
    },b->new DisclaimerPayload(b.readUUID(),b.readBoolean(),b.readBoolean(),b.readUtf(128),b.readUtf(8192),b.readUtf(2048),b.readUtf(256)));
    @Override public Type<DisclaimerPayload> type(){return TYPE;}
    public record Acknowledge(UUID token, boolean readAndAcknowledged, boolean ageOrConsent, boolean decline) implements CustomPacketPayload {
        public static final Type<Acknowledge> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(CrimeServerEssentials.MOD_ID,"disclaimer_ack"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Acknowledge> CODEC=StreamCodec.of((b,p)->{b.writeUUID(p.token());b.writeBoolean(p.readAndAcknowledged());b.writeBoolean(p.ageOrConsent());b.writeBoolean(p.decline());},b->new Acknowledge(b.readUUID(),b.readBoolean(),b.readBoolean(),b.readBoolean()));
        @Override public Type<Acknowledge> type(){return TYPE;}
    }
    public static void register(IEventBus bus,IPayloadHandler<DisclaimerPayload> clientHandler){
        bus.addListener((RegisterPayloadHandlersEvent event)->{
            var registrar=event.registrar("1").optional();
            registrar.playToClient(TYPE,CODEC,clientHandler);
            registrar.playToServer(Acknowledge.TYPE,Acknowledge.CODEC,(payload,context)->{
                if(context.player() instanceof net.minecraft.server.level.ServerPlayer player && DisclaimerModule.active()!=null)
                    DisclaimerModule.active().respond(player,payload);
            });
        });
    }
}
