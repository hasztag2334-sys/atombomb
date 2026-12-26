package pl.atombomb.blast;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.atombomb.AtomBombMod;
import pl.atombomb.network.NukeEffectPayload;

/** Wybuchy sa zapisywane razem ze swiatem, zeby zniszczyc takze chunki wczytane pozniej. */
@EventBusSubscriber(modid = AtomBombMod.MODID)
public final class NukeBlastManager {
    private static final String NAME = "atombomb_blasts";
    private static final Map<ResourceKey<Level>, ConcurrentLinkedQueue<Long>> LOADED = new ConcurrentHashMap<>();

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
    public static void start(ServerLevel level, BlockPos pos) {
        level.removeBlock(pos, false);
        Blasts data = Blasts.of(level);
        data.list.add(new NukeBlast(level, pos));
        data.setDirty();
        PacketDistributor.sendToPlayersInDimension(level, new NukeEffectPayload(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        // tylko zapamietujemy: w trakcie wczytywania nie wolno ruszac swiata
        LOADED.computeIfAbsent(level.dimension(), k -> new ConcurrentLinkedQueue<>()).add(event.getChunk().getPos().toLong());
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Blasts data = Blasts.of(level);
        ConcurrentLinkedQueue<Long> loaded = LOADED.get(level.dimension());
        if (loaded != null) {
            for (Long key = loaded.poll(); key != null; key = loaded.poll()) {
                for (NukeBlast blast : data.list) blast.chunkLoaded(key);
            }
        }
        for (NukeBlast blast : data.list) {
            try {
                if (blast.tick()) data.setDirty();
            } catch (Exception ex) {
                LogUtils.getLogger().error("Nuke blast tick failed", ex);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        LOADED.clear();
    }

    private NukeBlastManager() {}
}
