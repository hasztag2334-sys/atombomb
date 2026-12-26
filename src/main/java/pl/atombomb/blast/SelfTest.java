package pl.atombomb.blast;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pl.atombomb.AtomBombMod;

/** Test dla GitHub Actions (plaski swiat, bez graczy). Dziala tylko ze zmienna ATOMBOMB_SELFTEST. */
@EventBusSubscriber(modid = AtomBombMod.MODID)
public final class SelfTest {
    private static final boolean ENABLED = System.getenv("ATOMBOMB_SELFTEST") != null;
    private static final int[][] POINTS = {{40, 40}, {-120, 0}, {0, 300}, {-350, -350}, {880, 0}, {0, -1050}};
    private static final int HEIGHT = 8;
    private static int ticks = 0;
    private static int surface;
    private static boolean untouched = false;

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (!ENABLED) return;
        ServerLevel level = event.getServer().overworld();
        ticks++;
        if (ticks == 20) {
            level.getChunk(0, 0);
            surface = -61;
            while (!level.getBlockState(new BlockPos(0, surface + 1, 0)).isAir()) surface++;
            for (int[] p : POINTS) level.setBlock(marker(p), Blocks.GLASS.defaultBlockState(), 2);
        } else if (ticks == 400) {
            NukeBlastManager.start(level, new BlockPos(0, surface + 1, 0), 15f);
        } else if (ticks == 900) {
            // nikogo nie bylo daleko: tamten teren ma byc nadal caly
            BlockPos far = marker(POINTS[4]);
            level.getChunk(far.getX() >> 4, far.getZ() >> 4);
            untouched = !level.getBlockState(far).isAir() && NukeBlastManager.destroyedChunks(level) == 0;
            LogUtils.getLogger().info("ATOMBOMB SELFTEST przed wejsciem nietkniete: {}", untouched);
        } else if (ticks == 950) {
            // "gracz wchodzi" w kazdy z punktow
            for (int[] p : POINTS) {
                BlockPos m = marker(p);
                level.setChunkForced(m.getX() >> 4, m.getZ() >> 4, true);
                NukeBlast.TEST_OBSERVERS.add(new ChunkPos(m.getX() >> 4, m.getZ() >> 4));
            }
        } else if (ticks == 2000) {
            boolean ok = untouched;
            for (int[] p : POINTS) {
                boolean gone = level.getBlockState(marker(p)).isAir();
                LogUtils.getLogger().info("ATOMBOMB SELFTEST punkt {} {}: {}", p[0], p[1], gone ? "zniszczony" : "CALY");
                ok &= gone;
            }
            int n = NukeBlastManager.destroyedChunks(level);
            LogUtils.getLogger().info("ATOMBOMB SELFTEST zniszczonych chunkow: {}", n);
            finish(ok && n < 2000);
        }
    }

    private static BlockPos marker(int[] p) {
        return new BlockPos(p[0], surface + HEIGHT, p[1]);
    }

    private static void finish(boolean ok) {
        LogUtils.getLogger().info("ATOMBOMB SELFTEST {}", ok ? "PASS" : "FAIL");
        try { Thread.sleep(2000); } catch (InterruptedException ignored) { }
        Runtime.getRuntime().halt(ok ? 0 : 1);
    }

    private SelfTest() {}
}
