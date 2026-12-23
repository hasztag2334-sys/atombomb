package pl.atombomb.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class Network {
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar reg = event.registrar("1");
        reg.playToServer(StartTimerPayload.TYPE, StartTimerPayload.STREAM_CODEC, StartTimerPayload::handle);
        reg.playToClient(NukeEffectPayload.TYPE, NukeEffectPayload.STREAM_CODEC, NukeEffectPayload::handle);
    }

    private Network() {}
}
