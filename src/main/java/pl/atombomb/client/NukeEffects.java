package pl.atombomb.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

import org.joml.Matrix4f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import pl.atombomb.AtomBombMod;
import pl.atombomb.ClientConfig;
import pl.atombomb.ModSounds;

/**
 * Efekty klienckie: blysk (natychmiast, podwojny impuls), wolumetryczna chmura, pyl, wstrzas gruntu
 * (fala sejsmiczna), a po d/343 s huk, podmuch i wstrzas kamery od fali uderzeniowej.
 */
@EventBusSubscriber(modid = AtomBombMod.MODID, value = Dist.CLIENT)
public final class NukeEffects {
    private static final List<NukeEffect> EFFECTS = new ArrayList<>();
    private static final int MAX_DRAWN = 3;
    private static long lastNanos = 0L;
    private static double shakeClock = 0.0;

    public static void add(double x, double y, double z, float yield) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        EFFECTS.add(new NukeEffect(x, y, z, yield, mc.level.dimension()));
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            if (!EFFECTS.isEmpty()) NukeCloudRenderer.captureDepth();
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (EFFECTS.isEmpty()) {
            lastNanos = 0L;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;

        long now = System.nanoTime();
        float dt = lastNanos == 0L ? 0f : Math.min(0.1f, (now - lastNanos) / 1.0e9f);
        lastNanos = now;
        if (mc.isPaused()) dt = 0f;
        shakeClock += dt;

        Vec3 cam = event.getCamera().getPosition();
        ClientConfig.Quality quality = ClientConfig.QUALITY.get();

        List<NukeEffect> visible = new ArrayList<>();
        Iterator<NukeEffect> it = EFFECTS.iterator();
        while (it.hasNext()) {
            NukeEffect e = it.next();
            e.age += dt;
            if (e.age > CloudTimeline.LIFETIME) {
                it.remove();
                continue;
            }
            if (!e.dim.equals(level.dimension())) continue;
            e.rollPhase = (e.rollPhase + dt / CloudTimeline.at(e.age, e.yield).rollPeriod) % 1f;
            updateSounds(e, mc);
            e.dust.spawn(level, e, cam, quality);
            e.dust.update(dt);
            visible.add(e);
        }
        if (visible.isEmpty()) return;

        // od najdalszego; przy wielu bombach rysujemy tylko kilka najblizszych
        visible.sort(Comparator.comparingDouble((NukeEffect e) -> cam.distanceToSqr(e.x, e.y, e.z)).reversed());
        if (visible.size() > MAX_DRAWN) visible = visible.subList(visible.size() - MAX_DRAWN, visible.size());

        Matrix4f viewProj = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        SkyLight light = SkyLight.of(level);
        NukeCloudRenderer.render(visible, viewProj, cam, event.getCamera().getLookVector(), light, quality);
        for (NukeEffect e : visible) {
            e.dust.render(viewProj, cam, event.getCamera().rotation(), light);
        }
    }

    // ------------------------------------------------------------------ dzwiek

    private static void updateSounds(NukeEffect e, Minecraft mc) {
        if (e.blastDone && e.tremorDone) return;
        double dist = mc.player.position().distanceTo(new Vec3(e.x, e.y, e.z));

        if (!e.tremorDone && e.age >= dist / 3000.0) { // fala sejsmiczna jest duzo szybsza od dzwieku
            e.tremorDone = true;
            if (dist < 1800.0 * e.k) play(mc, ModSounds.TREMOR, 1.0f, (float) Mth.clamp((1.0 - dist / (2200.0 * e.k)) * Math.min(1f, e.k), 0.1, 1.0));
        }
        if (!e.blastDone && e.age >= dist / 343.0) {
            e.blastDone = true;
            float volume = (float) Mth.clamp((1.2 - dist / (9000.0 * e.k)) * Math.min(1.0, 0.4 + 0.6 * e.k), 0.08, 1.0);
            float pitch = (float) Mth.clamp((1.03 - dist / 25000.0) * Math.pow(15.0 / e.yield, 0.06), 0.75, 1.4);
            play(mc, dist < 800.0 * e.k ? ModSounds.BLAST_NEAR : ModSounds.BLAST_FAR, pitch, volume);
            if (dist < 2000.0 * e.k) play(mc, ModSounds.WIND, 1.0f, (float) Mth.clamp(1.0 - dist / (2300.0 * e.k), 0.15, 1.0));
        }
    }

    private static void play(Minecraft mc, SoundEvent sound, float pitch, float volume) {
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    // ------------------------------------------------------------------ wstrzasy kamery

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (EFFECTS.isEmpty() || !ClientConfig.CAMERA_SHAKE.get()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        float shake = 0f;
        float kick = 0f;
        for (NukeEffect e : EFFECTS) {
            if (!e.dim.equals(mc.level.dimension())) continue;
            double dist = mc.player.position().distanceTo(new Vec3(e.x, e.y, e.z));
            double seismic = dist / 3000.0;
            if (e.age >= seismic && dist < 2500.0 * e.k) {
                shake += Math.min(1.5f, e.k) * (float) (1.0 - dist / (2500.0 * e.k)) * (float) Math.exp(-(e.age - seismic) / 1.2);
            }
            double arrival = dist / 343.0;
            if (e.age >= arrival) {
                float since = (float) (e.age - arrival);
                double sd = dist / e.k; // odleglosc przeliczona na 15 kt
                float peak = sd < 2000.0
                        ? 0.35f + 7.0f * (float) Math.pow(1.0 - sd / 2100.0, 1.7)
                        : 0.3f * (float) Math.exp(-(sd - 2000.0) / 4000.0);
                peak *= Math.min(1.3f, (float) Math.sqrt(e.k));
                shake += peak * ((float) Math.exp(-since / 0.8) + 0.16f * (float) Math.exp(-since / 4.5));
                kick += peak * 0.7f * (float) Math.exp(-since / 0.22);
            }
        }
        if (shake < 0.01f && kick < 0.01f) return;
        shake = Math.min(shake, 8f);
        event.setPitch(event.getPitch() + shake * noise(shakeClock, 13.0, 0.0) - Math.min(kick, 7f));
        event.setYaw(event.getYaw() + shake * 0.8f * noise(shakeClock, 11.0, 2.1));
        event.setRoll(event.getRoll() + shake * 1.1f * noise(shakeClock, 8.0, 4.4));
    }

    private static float noise(double t, double freq, double phase) {
        double a = t * freq * Math.PI * 2.0;
        return (float) (Math.sin(a + phase) * 0.62 + Math.sin(a * 1.87 + phase * 2.3) * 0.38);
    }

    // ------------------------------------------------------------------ blysk

    /** Podwojny impuls blysku prawdziwego wybuchu: szczyt, krotkie przygasniecie, drugi szczyt i zanik. */
    private static float flashCurve(float t, float hold) {
        if (t < 0.04f) return 1f;
        if (t < 0.11f) return Mth.lerp((t - 0.04f) / 0.07f, 1f, 0.35f);
        if (t < 0.24f) return Mth.lerp((t - 0.11f) / 0.13f, 0.35f, 1f);
        return (float) Math.exp(-(t - 0.24f) / hold);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (EFFECTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        float best = 0f;
        for (NukeEffect e : EFFECTS) {
            if (!e.dim.equals(mc.level.dimension()) || e.age > 9f * Math.max(1f, e.k)) continue;
            double dist = mc.player.position().distanceTo(new Vec3(e.x, e.y, e.z));
            float distFactor = (float) Mth.clamp(1.15 - dist / (7000.0 * e.k), 0.0, 1.0);
            Vec3 dir = new Vec3(e.x, e.y + 200.0, e.z).subtract(mc.player.getEyePosition()).normalize();
            float look = (float) Math.max(0.0, mc.player.getLookAngle().dot(dir));
            float facing = 0.30f + 0.70f * look * look;
            float sky = mc.level.canSeeSky(mc.player.blockPosition()) ? 1f : 0.2f;
            float hold = (0.55f + 1.1f * (float) Math.max(0.0, 1.0 - dist / (1500.0 * e.k))) * (float) Math.sqrt(e.k);
            best = Math.max(best, distFactor * facing * sky * flashCurve(e.age / (float) Math.sqrt(e.k), hold));
        }
        best *= ClientConfig.FLASH.get().floatValue();
        if (best <= 0.01f) return;
        int a = (int) (Mth.clamp(best, 0f, 1f) * 255f);
        var g = event.getGuiGraphics();
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), (a << 24) | 0xFFF8E8);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        EFFECTS.clear();
        lastNanos = 0L;
    }

    private NukeEffects() {}
}
