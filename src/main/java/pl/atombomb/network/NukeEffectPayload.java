package pl.atombomb.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import pl.atombomb.AtomBombMod;
import pl.atombomb.client.NukeEffects;

/** Serwer -> klient: w tym punkcie wlasnie wybuchla bomba (klient rysuje blysk, kule ognia, grzyb). */
public record NukeEffectPayload(double x, double y, double z, float yield) implements CustomPacketPayload {
    public static final Type<NukeEffectPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AtomBombMod.MODID, "nuke_effect"));

    public static final StreamCodec<ByteBuf, NukeEffectPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, NukeEffectPayload::x,
            ByteBufCodecs.DOUBLE, NukeEffectPayload::y,
            ByteBufCodecs.DOUBLE, NukeEffectPayload::z,
            ByteBufCodecs.FLOAT, NukeEffectPayload::yield,
            NukeEffectPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(NukeEffectPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> NukeEffects.add(payload.x(), payload.y(), payload.z(), payload.yield()));
    }
}
