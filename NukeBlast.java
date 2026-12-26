package pl.atombomb.blast;

import static pl.atombomb.blast.NukeConstants.BLAST_SPEED_PER_TICK;
import static pl.atombomb.blast.NukeConstants.BUILDING_RADIUS;
import static pl.atombomb.blast.NukeConstants.CRATER_DEPTH;
import static pl.atombomb.blast.NukeConstants.CRATER_RADIUS;
import static pl.atombomb.blast.NukeConstants.FIRE_RADIUS;
import static pl.atombomb.blast.NukeConstants.GLASS_RADIUS;
import static pl.atombomb.blast.NukeConstants.INCINERATION_RADIUS;
import static pl.atombomb.blast.NukeConstants.WIND_RADIUS;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import pl.atombomb.Config;

/**
 * Jeden wybuch w toku. Fala uderzeniowa rozchodzi sie z predkoscia 343 m/s; kolejne chunki (od srodka na zewnatrz)
 * sa przetwarzane dopiero, gdy fala do nich dotrze, w limicie czasu na tick (Config.MAX_MS_PER_TICK).
 * Bloki sa niszczone tylko do 1500 m; od 1500 do 2000 m fala dziala juz tylko na encje (podmuch).
 */
public class NukeBlast {
    private record ChunkEntry(int cx, int cz, float dist) {}

    private static final int MAX_STRUCTURE_SCAN = 192;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private final ServerLevel level;
    private final BlockPos center;
    private final double cx0, cz0;
    private final RandomSource random = RandomSource.create();
    private final List<ChunkEntry> chunks = new ArrayList<>();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    private int cursor = 0;
    private int tick = 0;
    private double lastEntityRadius = -1.0;

    private static final long FIRE_WINDOW_TICKS = 2400; // chunki wczytane po 2 min nie zapalaja sie
    private static final int LOAD_RETRIES = 200;
    private final LongOpenHashSet done = new LongOpenHashSet();   // chunki juz zniszczone
    private final ArrayDeque<long[]> late = new ArrayDeque<>();   // {chunk, proby}: wczytane po przejsciu fali
    private long startTime;
    private boolean ignite = true;

    public NukeBlast(ServerLevel level, BlockPos center) {
        this.level = level;
        this.center = center.immutable();
        this.cx0 = center.getX() + 0.5;
        this.cz0 = center.getZ() + 0.5;

        int gcx = center.getX() >> 4, gcz = center.getZ() >> 4;
        int rc = (int) Math.ceil(FIRE_RADIUS / 16.0) + 1;
        for (int dx = -rc; dx <= rc; dx++) {
            for (int dz = -rc; dz <= rc; dz++) {
                int cx = gcx + dx, cz = gcz + dz;
                double nx = Mth.clamp(cx0, cx * 16.0, cx * 16.0 + 16.0);
                double nz = Mth.clamp(cz0, cz * 16.0, cz * 16.0 + 16.0);
                double dist = Math.hypot(nx - cx0, nz - cz0);
                if (dist <= FIRE_RADIUS) chunks.add(new ChunkEntry(cx, cz, (float) dist));
            }
        }
        chunks.sort(Comparator.comparingDouble(ChunkEntry::dist));
        this.startTime = level.getGameTime();
    }

    static NukeBlast load(ServerLevel level, CompoundTag tag) {
        NukeBlast b = new NukeBlast(level, BlockPos.of(tag.getLong("Center")));
        b.tick = tag.getInt("Tick");
        b.startTime = tag.getLong("Start");
        b.lastEntityRadius = Math.min(b.tick * BLAST_SPEED_PER_TICK, WIND_RADIUS);
        for (long key : tag.getLongArray("Done")) b.done.add(key);
        return b;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Center", center.asLong());
        tag.putInt("Tick", tick);
        tag.putLong("Start", startTime);
        tag.putLongArray("Done", done.toLongArray());
        return tag;
    }

    /** Chunk zostal wczytany: jesli jest w zasiegu i jeszcze caly, trafia do kolejki. */
    void chunkLoaded(long key) {
        if (!done.contains(key) && distanceTo(ChunkPos.getX(key), ChunkPos.getZ(key)) <= FIRE_RADIUS) {
            late.add(new long[] {key, 0});
        }
    }

    private double distanceTo(int cx, int cz) {
        double nx = Mth.clamp(cx0, cx * 16.0, cx * 16.0 + 16.0);
        double nz = Mth.clamp(cz0, cz * 16.0, cz * 16.0 + 16.0);
        return Math.hypot(nx - cx0, nz - cz0);
    }

    public ServerLevel level() {
        return level;
    }

    /** @return true, gdy zmienil sie stan do zapisania. */
    public boolean tick() {
        double wave = tick * BLAST_SPEED_PER_TICK;
        int doneBefore = done.size();
        boolean spreading = wave < WIND_RADIUS;

        if (tick == 0 && Config.DAMAGE_ENTITIES.get()) thermalPulse();

        if (Config.DAMAGE_BLOCKS.get()) {
            long deadline = System.nanoTime() + Config.MAX_MS_PER_TICK.get() * 1_000_000L;
            while (cursor < chunks.size() && System.nanoTime() <= deadline) {
                ChunkEntry e = chunks.get(cursor);
                if (e.dist() > wave) break;
                processChunk(e);
                cursor++;
            }
            // chunki wczytane pozniej (np. gdy gracz do nich doleci)
            for (int n = late.size(); n > 0 && System.nanoTime() <= deadline; n--) {
                long[] item = late.poll();
                long key = item[0];
                int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
                double dist = distanceTo(cx, cz);
                if (done.contains(key) || dist > wave) continue; // fala sama tam dotrze
                if (level.getChunkSource().getChunkNow(cx, cz) == null) {
                    if (++item[1] < LOAD_RETRIES) late.add(item);
                    continue;
                }
                processChunk(new ChunkEntry(cx, cz, (float) dist));
            }
        }

        if (spreading) {
            if (Config.DAMAGE_ENTITIES.get()) blastEntities(Math.min(wave, WIND_RADIUS));
            tick++;
        }
        return spreading || done.size() != doneBefore;
    }

    // ------------------------------------------------------------------ entities

    private List<Entity> snapshotEntities() {
        List<Entity> list = new ArrayList<>();
        for (Entity e : level.getAllEntities()) list.add(e);
        return list;
    }

    /** Blysk cieplny: w momencie detonacji podpala wszystko w promieniu 1500 m. */
    private void thermalPulse() {
        Vec3 c = Vec3.atCenterOf(center);
        for (Entity e : snapshotEntities()) {
            if (e.isRemoved() || e.fireImmune()) continue;
            if (e.position().distanceTo(c) <= FIRE_RADIUS) e.setRemainingFireTicks(20 * 10);
        }
    }

    private static float damageAt(double d) {
        if (d <= INCINERATION_RADIUS) return 100000f;
        if (d <= BUILDING_RADIUS) return Mth.lerp((float) ((d - INCINERATION_RADIUS) / (BUILDING_RADIUS - INCINERATION_RADIUS)), 200f, 60f);
        if (d <= GLASS_RADIUS) return Mth.lerp((float) ((d - BUILDING_RADIUS) / (GLASS_RADIUS - BUILDING_RADIUS)), 60f, 20f);
        if (d <= FIRE_RADIUS) return Mth.lerp((float) ((d - GLASS_RADIUS) / (FIRE_RADIUS - GLASS_RADIUS)), 20f, 6f);
        return 0f; // 1500-2000 m: sam podmuch
    }

    /** Fala uderzeniowa dociera do encji, ktore znalazly sie miedzy poprzednim a obecnym promieniem fali. */
    private void blastEntities(double radius) {
        double prev = lastEntityRadius;
        lastEntityRadius = radius;
        if (radius <= prev) return;

        Vec3 c = Vec3.atCenterOf(center);
        List<Entity> hit = new ArrayList<>();
        for (Entity e : snapshotEntities()) {
            double d = e.position().distanceTo(c);
            if (d > prev && d <= radius) hit.add(e);
        }
        if (hit.isEmpty()) return;

        DamageSource src = level.damageSources().explosion(null, null);
        for (Entity e : hit) {
            if (e.isRemoved()) continue;
            if (e instanceof Player p && p.isSpectator()) continue;

            double d = e.position().distanceTo(c);
            float dmg = damageAt(d);
            if (e instanceof LivingEntity le) {
                if (dmg > 0f) le.hurt(src, dmg);
            } else if (d <= BUILDING_RADIUS) {
                e.discard();
                continue;
            }

            Vec3 dir = new Vec3(e.getX() - c.x, 0, e.getZ() - c.z);
            if (dir.lengthSqr() < 1.0E-4) dir = new Vec3(random.nextDouble() - 0.5, 0, random.nextDouble() - 0.5);
            dir = dir.normalize();
            double s = Math.min(4.0, 0.35 + 3.0 * Math.pow(1.0 - d / WIND_RADIUS, 2.0));
            e.setDeltaMovement(e.getDeltaMovement().add(dir.x * s, 0.25 * s + 0.1, dir.z * s));
            e.hurtMarked = true;
        }
    }

    // ------------------------------------------------------------------ blocks

    private void processChunk(ChunkEntry e) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(e.cx(), e.cz());
        if (chunk == null) {
            if (Config.LOAD_MISSING_CHUNKS.get() && e.dist() <= Config.LOAD_MISSING_CHUNKS_RADIUS.get()) {
                chunk = level.getChunk(e.cx(), e.cz());
            } else {
                return; // chunk niezaladowany -> pomijamy
            }
        }
        if (!done.add(ChunkPos.asLong(e.cx(), e.cz()))) return;
        ignite = level.getGameTime() - startTime < FIRE_WINDOW_TICKS;
        int baseX = e.cx() << 4, baseZ = e.cz() << 4;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = baseX + lx, z = baseZ + lz;
                double dx = x + 0.5 - cx0, dz = z + 0.5 - cz0;
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > FIRE_RADIUS) continue;
                processColumn(chunk, lx, lz, x, z, d);
            }
        }
    }

    private void processColumn(LevelChunk chunk, int lx, int lz, int x, int z, double d) {
        final int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        if (level.dimensionType().hasCeiling()) maxY = Math.min(maxY, center.getY() + 48);

        int top = Math.min(chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz) + 1, maxY);
        while (top > minY && chunk.getBlockState(pos.set(x, top, z)).isAir()) top--;
        if (top <= minY) return;

        if (d <= CRATER_RADIUS) {
            carveCrater(chunk, x, z, d, top, minY);
            return;
        }

        // gdzie konczy sie "teren", a zaczyna zabudowa/roslinnosc
        int ground = top;
        int lowest = Math.max(minY, top - MAX_STRUCTURE_SCAN);
        for (int y = top; y >= lowest; y--) {
            if (isGround(chunk.getBlockState(pos.set(x, y, z)))) {
                ground = y;
                break;
            }
        }

        // 540-1500 m: fala uderzeniowa kladzie drzewa (zanim usuniemy liscie z tej kolumny)
        if (d > BUILDING_RADIUS && Config.FELL_TREES.get()) {
            TreeFeller.tryFell(level, random, x, z, ground, x + 0.5 - cx0, z + 0.5 - cz0, d);
        }

        int rubble = 0;
        if (d > INCINERATION_RADIUS && d <= BUILDING_RADIUS) {
            int maxR = 1 + (int) (3 * (d - INCINERATION_RADIUS) / (BUILDING_RADIUS - INCINERATION_RADIUS));
            rubble = random.nextInt(maxR + 1);
        }

        boolean leavesAbove = false;
        for (int y = top; y > ground; y--) {
            BlockState s = chunk.getBlockState(pos.set(x, y, z));
            if (s.isAir() || !s.getFluidState().isEmpty()) continue;
            if (s.is(BlockTags.LEAVES) && !isPersistentLeaf(s)) leavesAbove = true;
            BlockState ns = transform(s, d, y - ground, rubble, leavesAbove);
            if (ns != s) replace(x, y, z, s, ns);
        }

        scorchGround(chunk, x, z, ground, d);
        if (ignite && d > INCINERATION_RADIUS && Config.START_FIRES.get()) igniteColumn(chunk, x, z, top, ground, d);
    }

    /** Co dzieje sie z pojedynczym blokiem nad ziemia, zaleznie od odleglosci. */
    private BlockState transform(BlockState s, double d, int k, int rubble, boolean leavesAbove) {
        if (s.getBlock().getExplosionResistance() >= 1200f) return s; // obsydian, bedrock itp. przetrwaja

        if (d <= INCINERATION_RADIUS) return AIR; // 47-261 m: wszystko spopielone

        boolean leaves = s.is(BlockTags.LEAVES);
        boolean log = s.is(BlockTags.LOGS);

        if (d <= BUILDING_RADIUS) { // 261-540 m: budynki zniszczone, drzewa zweglone
            if (leaves || isVegetation(s)) return AIR;
            if (log && leavesAbove) return charred(s);
            if (k > rubble) return AIR;
            return random.nextFloat() < 0.35f ? AIR : s; // niskie zgliszcza
        }
        if (d <= GLASS_RADIUS) { // 540-1113 m: szyby wybite, drzewa zweglone
            if (leaves) return AIR;
            if (log && leavesAbove) return charred(s);
            if (isGlass(s)) return AIR;
        }
        return s; // 1113-1500 m: tylko pozar (igniteColumn)
    }

    private void scorchGround(LevelChunk chunk, int x, int z, int ground, double d) {
        BlockState g = chunk.getBlockState(pos.set(x, ground, z));
        if (!g.getFluidState().isEmpty()) return;
        if (!chunk.getBlockState(pos.set(x, ground + 1, z)).getFluidState().isEmpty()) return;

        if (d <= INCINERATION_RADIUS) {
            if (isGround(g) && !g.is(Blocks.BEDROCK)) replace(x, ground, z, g, ashBlock());
        } else if (d <= GLASS_RADIUS && (g.is(Blocks.GRASS_BLOCK) || g.is(Blocks.PODZOL) || g.is(Blocks.MYCELIUM))) {
            float p = d <= BUILDING_RADIUS ? 0.75f : 0.35f;
            if (random.nextFloat() < p) replace(x, ground, z, g, Blocks.COARSE_DIRT.defaultBlockState());
        }
    }

    private void igniteColumn(LevelChunk chunk, int x, int z, int top, int ground, double d) {
        float t = (float) ((d - INCINERATION_RADIUS) / (FIRE_RADIUS - INCINERATION_RADIUS));
        float p = Mth.lerp(t, 0.30f, 0.07f);

        int y = top;
        BlockState s = AIR;
        while (y >= ground) {
            s = chunk.getBlockState(pos.set(x, y, z));
            if (!s.isAir()) break;
            y--;
        }
        if (y < ground || y >= level.getMaxBuildHeight() - 2) return;
        if (!s.getFluidState().isEmpty()) return;
        if (s.ignitedByLava()) p = Math.min(1f, p * 2.5f);
        if (random.nextFloat() >= p) return;

        BlockPos spot = new BlockPos(x, y + 1, z);
        if (!chunk.getBlockState(spot).isAir()) return;
        BlockState fire = BaseFireBlock.getState(level, spot);
        if (fire.canSurvive(level, spot)) level.setBlock(spot, fire, FLAGS);
    }

    private void carveCrater(LevelChunk chunk, int x, int z, double d, int top, int minY) {
        double f = d / CRATER_RADIUS;
        int depth = (int) Math.round(CRATER_DEPTH * (1.0 - f * f)); // paraboloida: 23 m w srodku, 0 na brzegu
        int floorY = Math.max(center.getY() - depth, minY + 1);

        for (int y = top; y >= floorY; y--) {
            BlockState s = chunk.getBlockState(pos.set(x, y, z));
            if (s.isAir() || s.is(Blocks.BEDROCK)) continue;
            replace(x, y, z, s, AIR);
        }

        if (floorY - 1 >= minY) {
            BlockState below = chunk.getBlockState(pos.set(x, floorY - 1, z));
            if (!below.isAir() && below.getFluidState().isEmpty() && !below.is(Blocks.BEDROCK)) {
                replace(x, floorY - 1, z, below, craterFloor(d));
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private void replace(int x, int y, int z, BlockState old, BlockState ns) {
        pos.set(x, y, z);
        if (old.hasBlockEntity()) Clearable.tryClear(level.getBlockEntity(pos)); // zawartosc skrzyn "wyparowuje"
        level.setBlock(pos, ns, FLAGS);
    }

    private BlockState craterFloor(double d) {
        float r = random.nextFloat();
        if (d < 25 && r < 0.20f) return Blocks.MAGMA_BLOCK.defaultBlockState();
        if (d < 35 && r < 0.45f) return Blocks.OBSIDIAN.defaultBlockState();
        return Blocks.BLACKSTONE.defaultBlockState();
    }

    private BlockState ashBlock() {
        float r = random.nextFloat();
        if (r < 0.40f) return Blocks.COARSE_DIRT.defaultBlockState();
        if (r < 0.70f) return Blocks.TUFF.defaultBlockState();
        if (r < 0.90f) return Blocks.BLACKSTONE.defaultBlockState();
        return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
    }

    private static BlockState charred(BlockState log) {
        BlockState b = Blocks.BASALT.defaultBlockState();
        if (log.hasProperty(RotatedPillarBlock.AXIS)) b = b.setValue(RotatedPillarBlock.AXIS, log.getValue(RotatedPillarBlock.AXIS));
        return b;
    }

    private static boolean isPersistentLeaf(BlockState s) {
        return s.hasProperty(LeavesBlock.PERSISTENT) && s.getValue(LeavesBlock.PERSISTENT);
    }

    private static boolean isVegetation(BlockState s) {
        return s.canBeReplaced() || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.CROPS);
    }

    private static boolean isGlass(BlockState s) {
        return s.is(BlockTags.IMPERMEABLE) || (s.getBlock() instanceof IronBarsBlock && !s.is(Blocks.IRON_BARS));
    }

    private static boolean isGround(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.TERRACOTTA)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SNOW_BLOCK)
                || s.is(Blocks.ICE) || s.is(Blocks.PACKED_ICE)
                || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE)
                || s.is(Blocks.END_STONE) || s.is(Blocks.BEDROCK);
    }
}
