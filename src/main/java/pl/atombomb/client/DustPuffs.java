package pl.atombomb.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import pl.atombomb.ClientConfig;

/**
 * Pyl podrywany z powierzchni terenu w chwili, gdy przechodzi przez nia fala uderzeniowa (tylko blisko gracza;
 * dalej robi to warstwa pylu w shaderze). Sprite'y wyrenderowane w Blenderze (textures/effect/puffs.png, 4x3).
 */
final class DustPuffs {
    private static final ResourceLocation TEXTURE = ClientModEvents.id("textures/effect/puffs.png");
    private static final double WAVE_REACH = 2000.0;

    private static final class Puff {
        double x, y, z, distSq;
        float vx, vy, vz, startSize, endSize, age, life, angle, spin, shade;
        int sprite;
    }

    private final List<Puff> puffs = new ArrayList<>();
    private final RandomSource random = RandomSource.create();
    private double waveDone = 0.0;

    void spawn(ClientLevel level, NukeEffect e, Vec3 camera, ClientConfig.Quality quality) {
        double waveReach = WAVE_REACH * e.k;
        double radius = Math.min(343.0 * e.age, waveReach);
        if (radius <= waveDone) return;
        double previous = waveDone;
        waveDone = radius;

        double reach = Math.min(Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0, 230.0);
        double dzx = camera.x - e.x, dzz = camera.z - e.z;
        double camRho = Math.sqrt(dzx * dzx + dzz * dzz);
        if (camRho - reach > radius || camRho + reach < previous) return;

        float g = quality.puffSpacing;
        int x0 = Mth.floor((camera.x - reach) / g), x1 = Mth.floor((camera.x + reach) / g);
        int z0 = Mth.floor((camera.z - reach) / g), z1 = Mth.floor((camera.z + reach) / g);
        for (int gx = x0; gx <= x1; gx++) {
            for (int gz = z0; gz <= z1; gz++) {
                if (puffs.size() >= quality.maxPuffs) return;
                long h = gx * 341873128712L + gz * 132897987541L;
                h ^= h >>> 17;
                h *= 0x5DEECE66DL;
                double px = (gx + ((h >>> 12) & 1023L) / 1023.0) * g;
                double pz = (gz + ((h >>> 32) & 1023L) / 1023.0) * g;
                double rho = Math.sqrt((px - e.x) * (px - e.x) + (pz - e.z) * (pz - e.z));
                if (rho <= previous || rho > radius) continue;
                if ((px - camera.x) * (px - camera.x) + (pz - camera.z) * (pz - camera.z) > reach * reach) continue;
                int bx = Mth.floor(px), bz = Mth.floor(pz);
                if (!level.hasChunk(bx >> 4, bz >> 4)) continue;

                float strength = (float) Mth.clamp(1.0 - rho / waveReach, 0.0, 1.0);
                if (random.nextFloat() > 0.2f + 0.8f * strength) continue;

                double dx = (px - e.x) / Math.max(rho, 1.0), dz = (pz - e.z) / Math.max(rho, 1.0);
                float speed = (6f + 30f * strength * strength) * (0.6f + 0.8f * random.nextFloat());

                int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                if (surface <= level.getMinBuildHeight() + 1) continue; // chunk jeszcze niewczytany

                Puff p = new Puff();
                p.x = px;
                p.y = surface + 0.8;
                p.z = pz;
                p.vx = (float) dx * speed;
                p.vz = (float) dz * speed;
                p.vy = 1.0f + 7f * strength * random.nextFloat();
                float sizeScale = (float) Math.sqrt(e.k);
                p.startSize = (2.5f + 2.5f * random.nextFloat()) * sizeScale;
                p.endSize = (9f + 14f * random.nextFloat()) * (0.6f + 0.8f * strength) * sizeScale;
                p.life = 7f + 16f * random.nextFloat() * (0.4f + strength);
                p.angle = random.nextFloat() * Mth.TWO_PI;
                p.spin = (random.nextFloat() - 0.5f) * 0.5f;
                p.shade = 0.82f + 0.3f * random.nextFloat();
                p.sprite = random.nextInt(12);
                puffs.add(p);
            }
        }
    }

    void update(float dt) {
        if (dt <= 0f) return;
        float drag = (float) Math.exp(-dt * 0.9f);
        for (int i = puffs.size() - 1; i >= 0; i--) {
            Puff p = puffs.get(i);
            p.age += dt;
            if (p.age >= p.life) {
                puffs.set(i, puffs.get(puffs.size() - 1));
                puffs.remove(puffs.size() - 1);
                continue;
            }
            p.vx *= drag;
            p.vz *= drag;
            p.vy = p.vy * drag + (1f - drag) * 0.5f;
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.z += p.vz * dt;
            p.angle += p.spin * dt;
        }
    }

    void render(Matrix4f viewProj, Vec3 cam, Quaternionf camRotation, SkyLight light) {
        ShaderInstance shader = ClientModEvents.puffShader;
        if (shader == null || puffs.isEmpty()) return;

        for (Puff p : puffs) {
            double dx = p.x - cam.x, dy = p.y - cam.y, dz = p.z - cam.z;
            p.distSq = dx * dx + dy * dy + dz * dz;
        }
        puffs.sort(Comparator.comparingDouble((Puff p) -> p.distSq).reversed());

        Vector3f right = new Vector3f(1f, 0f, 0f).rotate(camRotation);
        Vector3f up = new Vector3f(0f, 1f, 0f).rotate(camRotation);
        float r = 0.74f * (light.sun.x * 0.62f + light.sky.x * 0.55f);
        float g = 0.62f * (light.sun.y * 0.62f + light.sky.y * 0.55f);
        float bl = 0.47f * (light.sun.z * 0.62f + light.sky.z * 0.55f);

        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (Puff p : puffs) {
            float t = p.age / p.life;
            float size = Mth.lerp((float) Math.sqrt(t), p.startSize, p.endSize);
            float alpha = 0.85f * Math.min(1f, p.age / 0.15f) * (1f - t * t);
            float dist = (float) Math.sqrt(p.distSq);
            alpha *= Mth.clamp((dist - 1.0f) / (size * 1.2f), 0f, 1f); // nie zaslaniaj calego ekranu tuz przy kamerze
            if (alpha < 0.01f) continue;

            float c = Mth.cos(p.angle) * size * 0.5f, s = Mth.sin(p.angle) * size * 0.5f;
            float ax = right.x * c + up.x * s, ay = right.y * c + up.y * s, az = right.z * c + up.z * s;
            float bx = -right.x * s + up.x * c, by = -right.y * s + up.y * c, bz = -right.z * s + up.z * c;
            float px = (float) (p.x - cam.x), py = (float) (p.y - cam.y), pz = (float) (p.z - cam.z);

            float u0 = (p.sprite % 4) / 4f, v0 = (p.sprite / 4) / 3f, u1 = u0 + 0.25f, v1 = v0 + 1f / 3f;
            float cr = Math.min(1f, r * p.shade), cg = Math.min(1f, g * p.shade), cb = Math.min(1f, bl * p.shade);
            b.addVertex(px - ax - bx, py - ay - by, pz - az - bz).setUv(u0, v1).setColor(cr, cg, cb, alpha);
            b.addVertex(px + ax - bx, py + ay - by, pz + az - bz).setUv(u1, v1).setColor(cr, cg, cb, alpha);
            b.addVertex(px + ax + bx, py + ay + by, pz + az + bz).setUv(u1, v0).setColor(cr, cg, cb, alpha);
            b.addVertex(px - ax + bx, py - ay + by, pz - az + bz).setUv(u0, v0).setColor(cr, cg, cb, alpha);
        }
        MeshData mesh = b.build();
        if (mesh == null) return;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        int previousTexture = RenderSystem.getShaderTexture(0);
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, TEXTURE);
        shader.safeGetUniform("ViewProj").set(viewProj);
        BufferUploader.drawWithShader(mesh);
        RenderSystem.setShaderTexture(0, previousTexture);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }
}
