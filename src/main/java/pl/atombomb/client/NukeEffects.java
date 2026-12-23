package pl.atombomb.client;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import pl.atombomb.AtomBombMod;
import pl.atombomb.ModSounds;

/**
 * Efekty klienckie wybuchu: blysk (predkosc swiatla), grzyb i kula ognia (rysowane wlasna geometria,
 * widoczne z bardzo daleka), dzwiek docierajacy z opoznieniem d / 343 m/s.
 */
@EventBusSubscriber(modid = AtomBombMod.MODID, value = Dist.CLIENT)
public final class NukeEffects {
    private static final List<NukeEffect> EFFECTS = new ArrayList<>();
    private static final float LIFETIME = 300f; // sekundy
    private static long lastNanos = 0L;

    public static void add(double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        EFFECTS.add(new NukeEffect(x, y, z, mc.level.dimension()));
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (EFFECTS.isEmpty()) {
            lastNanos = 0L;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        long now = System.nanoTime();
        float dt = lastNanos == 0L ? 0f : Math.min(0.1f, (now - lastNanos) / 1.0e9f);
        lastNanos = now;
        if (mc.isPaused()) dt = 0f;

        List<NukeEffect> visible = new ArrayList<>();
        Iterator<NukeEffect> it = EFFECTS.iterator();
        while (it.hasNext()) {
            NukeEffect e = it.next();
            e.age += dt;
            if (e.age > LIFETIME) {
                it.remove();
                continue;
            }
            if (!e.dim.equals(mc.level.dimension())) continue;
            updateSound(e, mc);
            visible.add(e);
        }
        if (visible.isEmpty()) return;

        Vec3 cam = event.getCamera().getPosition();
        // Plaszczyzna odcinajaca w vanilli to 4 * render distance; wierzcholki dalsze niz limit sa rzutowane
        // wzdluz promienia na sfere o tym promieniu (kierunek -> obraz sie nie zmienia), dzieki czemu
        // grzyb jest widoczny takze z wielu kilometrow.
        float far = mc.options.getEffectiveRenderDistance() * 16f * 4f;
        float limit = far * 0.9f;

        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        for (NukeEffect e : visible) NukeCloudRenderer.draw(e, cam, limit);

        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setShaderFogEnd(fogEnd);
    }

    private static void updateSound(NukeEffect e, Minecraft mc) {
        if (e.soundDone) return;
        double dist = mc.player.position().distanceTo(new Vec3(e.x, e.y, e.z));
        if (e.age < dist / 343.0) return; // dzwiek leci 343 m/s
        e.soundDone = true;
        float vol = (float) Mth.clamp(1.6 - dist / 4000.0, 0.15, 1.0);
        var sm = mc.getSoundManager();
        sm.play(SimpleSoundInstance.forUI(ModSounds.EXPLODE, 0.55f, vol));
        sm.play(SimpleSoundInstance.forUI(ModSounds.EXPLODE, 0.80f, vol * 0.8f));
        sm.play(SimpleSoundInstance.forUI(ModSounds.THUNDER, 0.50f, vol));
    }

    /** Jasny blysk na ekranie: natychmiastowy, silniejszy gdy patrzymy w strone wybuchu, slabszy pod ziemia. */
    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (EFFECTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        float best = 0f;
        for (NukeEffect e : EFFECTS) {
            if (!e.dim.equals(mc.level.dimension()) || e.age > 8f) continue;
            double dist = mc.player.position().distanceTo(new Vec3(e.x, e.y, e.z));
            float distFactor = (float) Mth.clamp(1.0 - dist / 9000.0, 0.0, 1.0);
            Vec3 dir = new Vec3(e.x, e.y + 300.0, e.z).subtract(mc.player.getEyePosition()).normalize();
            float look = (float) Math.max(0.0, mc.player.getLookAngle().dot(dir));
            float facing = 0.35f + 0.65f * look * look;
            float sky = mc.level.canSeeSky(mc.player.blockPosition()) ? 1f : 0.2f;
            float decay = e.age < 0.15f ? 1f : (float) Math.exp(-(e.age - 0.15f) / 1.6f);
            best = Math.max(best, distFactor * facing * sky * decay);
        }
        if (best <= 0.01f) return;
        int a = (int) (Mth.clamp(best, 0f, 1f) * 255f);
        var g = event.getGuiGraphics();
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), (a << 24) | 0xFFFFF0);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        EFFECTS.clear();
        lastNanos = 0L;
    }

    private NukeEffects() {}
}
