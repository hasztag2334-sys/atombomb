package pl.atombomb.blast;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.atombomb.AtomBombMod;
import pl.atombomb.network.NukeEffectPayload;

@EventBusSubscriber(modid = AtomBombMod.MODID)
public final class NukeBlastManager {
    private static final List<NukeBlast> ACTIVE = new ArrayList<>();

    /** Detonacja: usuwa blok bomby, uruchamia silnik wybuchu i efekty po stronie klientow. */
    public static void start(ServerLevel level, BlockPos pos) {
        level.removeBlock(pos, false);
        ACTIVE.add(new NukeBlast(level, pos));
        PacketDistributor.sendToPlayersInDimension(level, new NukeEffectPayload(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Iterator<NukeBlast> it = ACTIVE.iterator();
        while (it.hasNext()) {
            NukeBlast blast = it.next();
            if (blast.level() != level) continue;
            try {
                if (blast.tick()) it.remove();
            } catch (Exception ex) {
                LogUtils.getLogger().error("Nuke blast failed, aborting", ex);
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE.clear();
    }

    private NukeBlastManager() {}
}
