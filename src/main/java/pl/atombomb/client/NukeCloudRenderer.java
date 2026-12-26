package pl.atombomb.client;

import java.util.List;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.AbstractUniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import pl.atombomb.ClientConfig;

/**
 * Wolumetryczny wybuch: ray marching w shaderze (assets/atombomb/shaders/core/nuke_volume.fsh) do bufora
 * o zmniejszonej rozdzielczosci, nastepnie nalozenie na obraz gry. Teren zaslania chmure dzieki teksturze glebi.
 * Bez dalekiej plaszczyzny odcinania, wiec grzyb widac z dowolnej odleglosci.
 */
final class NukeCloudRenderer {
    private static final ResourceLocation NOISE = ClientModEvents.id("textures/effect/noise3d.png");
    private static final ResourceLocation SIM = ClientModEvents.id("textures/effect/sim.png");
    private static final int GL_LINEAR = 9729;

    private static final int GL_FRAMEBUFFER = 36160;
    private static final int GL_DRAW_FRAMEBUFFER_BINDING = 36006;

    private static RenderTarget buffer;
    private static RenderTarget sceneDepth;
    private static boolean depthCaptured = false;

    /**
     * Kopiuje glebie sceny przed narysowaniem waniliowych chmur. Dzieki temu grzyb zaslania tylko teren
     * (chmury na wysokosci 192 nie wycinaja w nim dziur).
     */
    static void captureDepth() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (sceneDepth == null) {
            sceneDepth = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        } else if (sceneDepth.width != main.width || sceneDepth.height != main.height) {
            sceneDepth.resize(main.width, main.height, Minecraft.ON_OSX);
        }
        if (main.isStencilEnabled() && !sceneDepth.isStencilEnabled()) sceneDepth.enableStencil();
        int bound = GlStateManager._getInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        sceneDepth.copyDepthFrom(main);
        GlStateManager._glBindFramebuffer(GL_FRAMEBUFFER, bound);
        depthCaptured = true;
    }

    static void render(List<NukeEffect> effects, Matrix4f viewProj, Vec3 cam, Vector3f look,
                       SkyLight light, ClientConfig.Quality quality) {
        ShaderInstance volume = ClientModEvents.volumeShader;
        ShaderInstance composite = ClientModEvents.compositeShader;
        if (volume == null || composite == null) return;

        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        RenderTarget low = buffer(main, quality.renderScale);
        int depthTexture = depthCaptured ? sceneDepth.getDepthTextureId() : main.getDepthTextureId();
        depthCaptured = false;
        Matrix4f inverse = new Matrix4f(viewProj).invert();
        int[] previousTextures = {RenderSystem.getShaderTexture(0), RenderSystem.getShaderTexture(1), RenderSystem.getShaderTexture(2)};

        for (NukeEffect e : effects) {
            CloudTimeline.State s = CloudTimeline.at(e.age, e.yield);
            if (!potentiallyVisible(e, s, cam, look)) continue;
            float k = e.k;

            // 1) ray marching
            low.setClearColor(0f, 0f, 0f, 0f);
            low.clear(Minecraft.ON_OSX);
            low.bindWrite(true);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShader(() -> volume);
            RenderSystem.setShaderTexture(0, NOISE);
            RenderSystem.setShaderTexture(1, SIM);
            RenderSystem.setShaderTexture(2, depthTexture);

            // shader liczy w przestrzeni 15 kt: wszystkie odleglosci i czas fali dzielone przez k
            volume.safeGetUniform("InvViewProj").set(new Matrix4f().scaling(1f / k).mul(inverse));
            set(volume, "GroundZero", (float) (e.x - cam.x) / k, (float) (e.y - cam.y) / k, (float) (e.z - cam.z) / k);
            set(volume, "Time", e.age / k);
            set(volume, "Cloud", s.height, s.radius, s.frame, s.fade);
            set(volume, "Core", s.coreR, s.coreZ, s.capBase, s.capHeat);
            set(volume, "Roll", s.rollRate, s.rollPeriod, s.gameCapBase, e.rollPhase);
            set(volume, "Skirt", s.skirtRadius, s.skirtHeight, s.skirtDensity);
            set(volume, "Stem", s.stemRadius, s.stemDensity, s.windShift, s.ice);
            set(volume, "Fire", s.fireY, s.fireRadius, s.fireTemp, s.fireWeight);
            set(volume, "Shock", s.shockRadius, s.shellAlpha, s.ringAlpha, s.glow);
            set(volume, "SunDir", light.dir.x, light.dir.y, light.dir.z);
            set(volume, "SunColor", light.sun.x, light.sun.y, light.sun.z);
            set(volume, "SkyColor", light.sky.x, light.sky.y, light.sky.z);
            set(volume, "Quality", quality.steps, quality.lightSteps, quality.dustSteps, 0f);
            fullscreenQuad();

            // 2) nalozenie na ekran (alfa premultiplikowana)
            main.bindWrite(true);
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
            RenderSystem.setShader(() -> composite);
            RenderSystem.setShaderTexture(0, low.getColorTextureId());
            fullscreenQuad();
        }

        for (int i = 0; i < previousTextures.length; i++) RenderSystem.setShaderTexture(i, previousTextures[i]);
        main.bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static boolean potentiallyVisible(NukeEffect e, CloudTimeline.State s, Vec3 cam, Vector3f look) {
        if (s.fade <= 0.001f) return false;
        if (s.glow > 0.02f) return true; // swiatlo kuli ognia pada na teren takze za plecami patrzacego
        double radius = e.k * Math.max(s.radius * 1.9 + s.windShift + 400.0, Math.min(s.shockRadius, 2100f));
        double half = e.k * Math.max(s.height * 1.2, s.fireY + s.fireRadius * 1.5) * 0.5;
        double dx = e.x - cam.x, dy = e.y + half - cam.y, dz = e.z - cam.z;
        double bound = Math.sqrt(radius * radius + half * half);
        return dx * look.x + dy * look.y + dz * look.z > -bound;
    }

    private static RenderTarget buffer(RenderTarget main, float scale) {
        int w = Math.max(1, Math.round(main.width * scale));
        int h = Math.max(1, Math.round(main.height * scale));
        if (buffer == null) {
            buffer = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            buffer.setFilterMode(GL_LINEAR);
        } else if (buffer.width != w || buffer.height != h) {
            buffer.resize(w, h, Minecraft.ON_OSX);
            buffer.setFilterMode(GL_LINEAR);
        }
        return buffer;
    }

    private static void set(ShaderInstance shader, String name, float... v) {
        AbstractUniform u = shader.safeGetUniform(name);
        switch (v.length) {
            case 1 -> u.set(v[0]);
            case 3 -> u.set(v[0], v[1], v[2]);
            case 4 -> u.set(v[0], v[1], v[2], v[3]);
            default -> throw new IllegalArgumentException(name);
        }
    }

    private static void fullscreenQuad() {
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        b.addVertex(-1f, -1f, 0f);
        b.addVertex(1f, -1f, 0f);
        b.addVertex(1f, 1f, 0f);
        b.addVertex(-1f, 1f, 0f);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    private NukeCloudRenderer() {}
}
