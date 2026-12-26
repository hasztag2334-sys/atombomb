package pl.atombomb.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import pl.atombomb.AtomBombMod;
import pl.atombomb.block.NukeBlockEntity;
import pl.atombomb.menu.NukeMenu;

/** Klient -> serwer: uzbroj bombe na pos z timerem w sekundach. */
public record StartTimerPayload(BlockPos pos, int seconds, float yield) implements CustomPacketPayload {
    public static final Type<StartTimerPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(AtomBombMod.MODID, "start_timer"));

    public static final StreamCodec<ByteBuf, StartTimerPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, StartTimerPayload::pos,
            ByteBufCodecs.VAR_INT, StartTimerPayload::seconds,
            ByteBufCodecs.FLOAT, StartTimerPayload::yield,
            StartTimerPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(StartTimerPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            if (!(player.containerMenu instanceof NukeMenu menu) || !menu.getPos().equals(payload.pos())) return;
            if (player.distanceToSqr(Vec3.atCenterOf(payload.pos())) > 64.0) return;
            if (player.level().getBlockEntity(payload.pos()) instanceof NukeBlockEntity be) {
                if (be.start(Mth.clamp(payload.seconds(), 5, 3600), payload.yield())) {
                    player.closeContainer();
                }
            }
        });
    }
}
