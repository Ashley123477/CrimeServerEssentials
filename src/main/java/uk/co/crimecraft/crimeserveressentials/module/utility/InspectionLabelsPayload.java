package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import uk.co.crimecraft.crimeserveressentials.CrimeServerEssentials;

public record InspectionLabelsPayload(int menu, List<String> labels) implements CustomPacketPayload {
    public static final Type<InspectionLabelsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CrimeServerEssentials.MOD_ID, "inspection_labels"));
    public static final StreamCodec<RegistryFriendlyByteBuf, InspectionLabelsPayload> CODEC = StreamCodec.of(
            (buffer, value) -> { buffer.writeVarInt(value.menu()); if (value.labels().size() > 54) throw new IllegalArgumentException("Too many labels");
                buffer.writeVarInt(value.labels().size()); for (var label : value.labels()) buffer.writeUtf(label, 80); },
            buffer -> { int menu = buffer.readVarInt(), count = buffer.readVarInt(); if (count < 0 || count > 54) throw new IllegalArgumentException("Invalid label count");
                var labels = new ArrayList<String>(); for (int i = 0; i < count; i++) labels.add(buffer.readUtf(80)); return new InspectionLabelsPayload(menu, List.copyOf(labels)); });
    @Override public Type<InspectionLabelsPayload> type() { return TYPE; }
    public static void register(IEventBus bus, IPayloadHandler<InspectionLabelsPayload> handler) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional().playToClient(TYPE, CODEC, handler));
    }
}
