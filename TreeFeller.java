package pl.atombomb.blast;

import static pl.atombomb.blast.NukeConstants.FIRE_RADIUS;
import static pl.atombomb.blast.NukeConstants.GLASS_RADIUS;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Powalanie drzew przez fale uderzeniowa: pien lezy na ziemi i wskazuje od epicentrum.
 * 540-1113 m: wszystkie drzewa, zweglone. 1113-1500 m: czesc drzew, z polamana korona na koncu.
 */
final class TreeFeller {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int[][] CROWN = {
            {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {1, 1, 0}, {0, 1, 1},
            {1, 0, 1}, {-1, 0, -1}, {2, 0, 0}, {0, 0, 2}, {-1, 1, 0}, {0, 1, -1}};
    private static final int[][] LEAF_CHECK = {
            {0, 1, 0}, {0, 2, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1}};

    /**
     * @param ground poziom gruntu w kolumnie (x, z)
     * @param dirX   wektor od epicentrum do drzewa
     * @param dist   pozioma odleglosc od epicentrum
     */
    static void tryFell(ServerLevel level, RandomSource random, int x, int z, int ground, double dirX, double dirZ, double dist) {
        int base = ground + 1;
        BlockState first = get(level, x, base, z);
        if (first == null || !isTrunk(first)) return;
        int height = 1;
        while (height < 40) {
            BlockState s = get(level, x, base + height, z);
            if (s == null || !isTrunk(s)) break;
            height++;
        }
        if (height < 3) return;
        BlockState leaves = naturalLeavesNear(level, x, base + height - 1, z);
        if (leaves == null) return; // slup z klocow bez lisci to budowla, nie drzewo

        boolean heavy = dist <= GLASS_RADIUS;
        if (!heavy) {
            float chance = Mth.lerp((float) ((dist - GLASS_RADIUS) / (FIRE_RADIUS - GLASS_RADIUS)), 0.65f, 0.15f);
            if (random.nextFloat() >= chance) return;
        }

        for (int i = 1; i < height; i++) set(level, x, base + i, z, Blocks.AIR.defaultBlockState());
        if (heavy) set(level, x, base, z, Blocks.BASALT.defaultBlockState()); // zweglony pniak
        clearCrown(level, x, base + height - 1, z);

        double len = Math.max(Math.sqrt(dirX * dirX + dirZ * dirZ), 1.0e-3);
        double dx = dirX / len, dz = dirZ / len;
        Direction.Axis axis = Math.abs(dx) >= Math.abs(dz) ? Direction.Axis.X : Direction.Axis.Z;
        BlockState lying = heavy ? Blocks.BASALT.defaultBlockState() : first;
        if (lying.hasProperty(BlockStateProperties.AXIS)) lying = lying.setValue(BlockStateProperties.AXIS, axis);

        int y = base, lastX = x, lastZ = z;
        for (int i = 1; i < height; i++) {
            int tx = x + (int) Math.round(dx * i);
            int tz = z + (int) Math.round(dz * i);
            int ty = y;
            if (!free(level, tx, ty, tz)) ty++;          // maly prog terenu
            if (!free(level, tx, ty, tz)) break;         // przeszkoda: pien sie lamie
            for (int k = 0; k < 4 && free(level, tx, ty - 1, tz); k++) ty--; // opadanie po zboczu
            set(level, tx, ty, tz, lying);
            y = ty;
            lastX = tx;
            lastZ = tz;
        }

        if (!heavy && leaves.hasProperty(LeavesBlock.PERSISTENT)) {
            BlockState crown = leaves.setValue(LeavesBlock.PERSISTENT, true);
            for (int[] o : CROWN) {
                int cx = lastX + o[0], cy = y + o[1], cz = lastZ + o[2];
                if (random.nextFloat() < 0.65f && free(level, cx, cy, cz)) set(level, cx, cy, cz, crown);
            }
        }
    }

    private static boolean isTrunk(BlockState s) {
        return s.is(BlockTags.LOGS)
                && (!s.hasProperty(BlockStateProperties.AXIS) || s.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y);
    }

    private static boolean isNaturalLeaves(BlockState s) {
        return s.is(BlockTags.LEAVES) && s.hasProperty(LeavesBlock.PERSISTENT) && !s.getValue(LeavesBlock.PERSISTENT);
    }

    private static BlockState naturalLeavesNear(ServerLevel level, int x, int y, int z) {
        for (int[] o : LEAF_CHECK) {
            BlockState s = get(level, x + o[0], y + o[1], z + o[2]);
            if (s != null && isNaturalLeaves(s)) return s;
        }
        return null;
    }

    /** Usuwa korone (liscie i boczne konary), zeby nie wisiala w powietrzu. */
    private static void clearCrown(ServerLevel level, int x, int topY, int z) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -2; dy <= 3; dy++) {
                    BlockState s = get(level, x + dx, topY + dy, z + dz);
                    if (s == null) continue;
                    boolean branch = dy >= 0 && Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && s.is(BlockTags.LOGS) && !isTrunk(s);
                    if (branch || isNaturalLeaves(s)) set(level, x + dx, topY + dy, z + dz, Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static boolean free(ServerLevel level, int x, int y, int z) {
        BlockState s = get(level, x, y, z);
        return s != null && (s.isAir() || (s.getFluidState().isEmpty() && (s.canBeReplaced() || s.is(BlockTags.LEAVES))));
    }

    /** @return stan bloku albo null, gdy chunk nie jest zaladowany. */
    private static BlockState get(ServerLevel level, int x, int y, int z) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        return chunk == null ? null : chunk.getBlockState(new BlockPos(x, y, z));
    }

    private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return;
        level.setBlock(new BlockPos(x, y, z), state, FLAGS);
    }

    private TreeFeller() {}
}
