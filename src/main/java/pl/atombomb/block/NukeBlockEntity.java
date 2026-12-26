package pl.atombomb.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import pl.atombomb.ModRegistry;
import pl.atombomb.ModSounds;
import pl.atombomb.blast.NukeBlastManager;

public class NukeBlockEntity extends BlockEntity {
    private int ticksLeft = -1;
    private float yield = 15f;
    private boolean forcedChunk = false; // czy to my wymusilismy ladowanie chunka

    public NukeBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.NUKE_BE.get(), pos, state);
    }

    public boolean isArmed() {
        return ticksLeft >= 0;
    }

    /** Uzbraja bombe. Zwraca false, jesli juz odliczala. */
    public boolean start(int seconds, float kilotons) {
        if (ticksLeft >= 0) return false;
        yield = getBlockState().getBlock() instanceof CustomNukeBlock ? Math.max(0.1f, Math.min(100f, kilotons)) : 15f;
        ticksLeft = Math.max(1, seconds) * 20;
        if (level instanceof ServerLevel sl) {
            // bez tego timer staje, gdy gracz odleci i chunk sie wyladuje
            forcedChunk = sl.setChunkForced(worldPosition.getX() >> 4, worldPosition.getZ() >> 4, true);
        }
        setChanged();
        if (level != null) {
            level.playSound(null, worldPosition, ModSounds.BEEP, SoundSource.BLOCKS, 2.0F, 0.6F);
        }
        return true;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, NukeBlockEntity be) {
        if (be.ticksLeft < 0 || !(level instanceof ServerLevel sl)) return;

        if (be.ticksLeft == 0) {
            be.releaseChunk(sl);
            NukeBlastManager.start(sl, pos, be.yield);
            return;
        }

        if (be.ticksLeft % 20 == 0) {
            int secs = be.ticksLeft / 20;
            if (secs <= 10 || secs % 5 == 0) {
                float pitch = secs <= 10 ? 1.0F + (10 - secs) * 0.08F : 1.0F;
                sl.playSound(null, pos, ModSounds.BEEP, SoundSource.BLOCKS, 3.0F, pitch);
            }
            Component msg = Component.translatable("message.atombomb.countdown", String.format("%02d:%02d", secs / 60, secs % 60));
            Vec3 c = Vec3.atCenterOf(pos);
            for (ServerPlayer p : sl.players()) {
                if (p.distanceToSqr(c) < 128.0 * 128.0) p.displayClientMessage(msg, true);
            }
        }
        be.ticksLeft--;
    }

    public void releaseBrokenBomb(ServerLevel sl) {
        releaseChunk(sl);
    }

    /** Przestaje wymuszac chunk (po wybuchu albo zniszczeniu bomby). */
    void releaseChunk(ServerLevel sl) {
        if (ticksLeft < 0) return;
        ticksLeft = -1;
        for (BlockEntity other : sl.getChunkAt(worldPosition).getBlockEntities().values()) {
            if (other != this && other instanceof NukeBlockEntity bomb && bomb.isArmed()) {
                bomb.forcedChunk |= forcedChunk; // inna uzbrojona bomba w tym samym chunku
                bomb.setChanged();
                return;
            }
        }
        if (forcedChunk) sl.setChunkForced(worldPosition.getX() >> 4, worldPosition.getZ() >> 4, false);
        forcedChunk = false;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("TicksLeft", ticksLeft);
        tag.putFloat("Yield", yield);
        tag.putBoolean("ForcedChunk", forcedChunk);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ticksLeft = tag.contains("TicksLeft") ? tag.getInt("TicksLeft") : -1;
        forcedChunk = tag.getBoolean("ForcedChunk");
        yield = tag.contains("Yield") ? tag.getFloat("Yield") : 15f;
    }
}
