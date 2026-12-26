package pl.atombomb.blast;

import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.atombomb.AtomBombMod;
import pl.atombomb.network.NukeEffectPayload;

/** Wybuchy sa zapisywane razem ze swiatem, zeby zniszczyc takze chunki wczytane pozniej. */
@EventBusSubscriber(modid = AtomBombMod.MODID)
public final class NukeBlastManager {
    private static final String NAME = "atombomb_blasts";

    private static final class Blasts extends SavedData {
        final List<NukeBlast> list = new ArrayList<>();

        static Blasts of(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(
                    new SavedData.Factory<Blasts>(Blasts::new, (tag, registries) -> load(level, tag)), NAME);
        }

        static Blasts load(ServerLevel level, CompoundTag tag) {
            Blasts data = new Blasts();
            ListTag entries = tag.getList("Blasts", Tag.TAG_COMPOUND);
            for (int i = 0; i < entries.size(); i++) data.list.add(NukeBlast.load(level, entries.getCompound(i)));
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag entries = new ListTag();
            for (NukeBlast blast : list) entries.add(blast.save());
            tag.put("Blasts", entries);
            return tag;
        }
    }

    /** Detonacja: usuwa blok bomby, uruchamia silnik wybuchu i efekty po stronie klientow. */
    public static void start(ServerLevel level, BlockPos pos, float yield) {
        level.removeBlock(pos, false);
        Blasts data = Blasts.of(level);
        data.list.add(new NukeBlast(level, pos, yield));
        data.setDirty();
        LogUtils.getLogger().info("[atombomb] detonacja {} kt w {}", yield, pos);
        PacketDistributor.sendToPlayersInDimension(level,
                new NukeEffectPayload(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yield));
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Blasts data = Blasts.of(level);
        for (var it = data.list.iterator(); it.hasNext(); ) {
            NukeBlast blast = it.next();
            try {
                if (blast.tick()) data.setDirty();
                if (blast.complete()) {
                    LogUtils.getLogger().info("[atombomb] zakonczony: {}", blast.status());
                    lastFinished = blast.status();
                    lastFailed = blast.failedCount();
                    it.remove();
                    data.setDirty();
                }
            } catch (Exception ex) {
                LogUtils.getLogger().error("Nuke blast tick failed", ex);
            }
        }
    }

    static String lastFinished = null;
    static int lastFailed = 0;

    static boolean idle(ServerLevel level) {
        return Blasts.of(level).list.isEmpty();
    }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("atombomb").then(Commands.literal("status").executes(ctx -> {
            List<NukeBlast> list = Blasts.of(ctx.getSource().getLevel()).list;
            for (NukeBlast b : list) ctx.getSource().sendSuccess(() -> Component.literal(b.status()), false);
            if (list.isEmpty()) {
                String text = lastFinished == null ? "Brak wybuchow w toku." : "Zakonczony " + lastFinished;
                ctx.getSource().sendSuccess(() -> Component.literal(text), false);
            }
            return list.size();
        })));
    }

    private NukeBlastManager() {}
}
