package pl.atombomb.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Procedural geometry of the explosion (1 block = 1 m):
 *  - fireball (additive, grows to ~130 m in ~1.5 s, rises and cools),
 *  - mushroom cloud: stem + dust skirt + vortex-ring cap + dome (height up to 7 km, cap radius up to 1.9 km),
 *    grows for ~90 s, then slowly fades out (110-300 s),
 *  - the shock-wave dome expanding at 343 m/s and dying out at 2000 m.
 * Positions are camera-relative; vertices farther than {@code limit} are projected along their ray.
 */
final class NukeCloudRenderer {
    private static final int SEG = 40;
    private static final float TAU_RISE = 45f;
    private static final float CLOUD_TOP = 7000f;
    private static final float CAP_RADIUS = 1900f;
    private static final float STEM_RADIUS = 380f;
    private static final float FIREBALL_RADIUS = 130f;

    @FunctionalInterface
    private interface SphereShader {
        /** lat: 0..1 across the drawn latitude range; fills out[0..3] = r,g,b,a. */
        void color(float lat, float[] out);
    }

    static void draw(NukeEffect e, Vec3 cam, float limit) {
        final float t = e.age;
        final double ox = e.x - cam.x, oy = e.y - cam.y, oz = e.z - cam.z;
        final float life = 1f - smooth(110f, 300f, t);
        if (life <= 0.01f) return;

        RenderSystem.defaultBlendFunc();

        // 1) mushroom cloud
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        cloud(b, ox, oy, oz, limit, t, 0.94f * life);
        flush(b);

        // 2) shock-wave dome (343 m/s, disappears at 2000 m)
        final float rs = 343f * t;
        if (rs > 6f && rs < 2000f) {
            final float k = 1f - rs / 2000f;
            b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            sphere(b, ox, oy, oz, rs, 10, 56, 0.0, Math.PI / 2, limit, (lat, c) -> {
                float ring = (float) Math.pow(1f - lat, 3.0);
                c[0] = 0.96f;
                c[1] = 0.93f;
                c[2] = 0.88f;
                c[3] = (0.04f + 0.38f * ring) * k;
            });
            flush(b);
        }

        // 3) fireball (additive)
        final float rf = FIREBALL_RADIUS * (1f - (float) Math.exp(-t / 0.45f));
        final float fade = 1f - smooth(1.5f, 14f, t);
        if (rf > 1f && fade > 0.01f) {
            final float h = CLOUD_TOP * (1f - (float) Math.exp(-t / TAU_RISE));
            final float yf = 0.75f * rf + 0.5f * h;
            final float white = (float) Math.exp(-t / 1.4f);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            sphere(b, ox, oy + yf, oz, rf, 14, 32, -Math.PI / 2, Math.PI / 2, limit, (lat, c) -> {
                c[0] = 1.0f;
                c[1] = Mth.lerp(white, Mth.lerp(lat, 0.30f, 0.78f), 0.98f);
                c[2] = Mth.lerp(white, Mth.lerp(lat, 0.06f, 0.22f), 0.85f);
                c[3] = 0.95f * fade;
            });
            flush(b);
            RenderSystem.defaultBlendFunc();
        }
    }

    // ------------------------------------------------------------------ mushroom cloud

    private static void cloud(BufferBuilder b, double ox, double oy, double oz, float limit, float t, float alpha) {
        final float h = CLOUD_TOP * (1f - (float) Math.exp(-t / TAU_RISE));
        if (h < 40f) return;

        final float a = Math.min(CAP_RADIUS * (1f - (float) Math.exp(-t / 55f)), 0.45f * h);
        final float rho = Math.max(20f, 0.34f * a);              // vortex-ring tube radius
        final float rc = Math.max(a - rho, 1f);                  // ring (major) radius
        final float domeH = 0.35f * rho;
        final float yc = h - rho - domeH;                        // ring centre height
        final float yb = yc - 0.25f * rho;                       // where the stem enters the cap
        final float stemR = 12f + STEM_RADIUS * (1f - (float) Math.exp(-t / 16f));
        final float skirt = 260f * (1f - (float) Math.exp(-t / 10f)) * (float) Math.exp(-t / 120f);

        List<float[]> p = new ArrayList<>();

        // stem + dust skirt at the base
        final int stemN = 14;
        for (int s = 0; s <= stemN; s++) {
            float f = s / (float) stemN;
            float y = yb * f;
            float r = stemR * (0.85f + 0.35f * f * f) + skirt * (float) Math.exp(-y / 70f) + 0.6f * stemR * (float) Math.pow(f, 8.0);
            add(p, r, y, color(y / h, t, 0.55f));
        }
        final int iStem = p.size() - 1;
        final float rTop = p.get(iStem)[0];

        // cap underside
        final int underN = 10;
        for (int m = 1; m <= underN; m++) {
            float f = m / (float) underN;
            float sm = f * f * (3f - 2f * f);
            float r = Mth.lerp(f, rTop, rc);
            float y = Mth.lerp(sm, yb, yc - rho);
            add(p, r, y, color(y / h, t, 0.30f));
        }
        final int iUnder = p.size() - 1;

        // vortex-ring (outer rim)
        final int tubeN = 12;
        for (int k = 1; k <= tubeN; k++) {
            double th = -Math.PI / 2 + Math.PI * k / tubeN;
            float r = rc + rho * (float) Math.cos(th);
            float y = yc + rho * (float) Math.sin(th);
            add(p, r, y, color(y / h, t, 0.55f + 0.35f * (k / (float) tubeN)));
        }
        final int iTube = p.size() - 1;

        // dome
        final int domeN = 10;
        for (int k = 1; k <= domeN; k++) {
            double ph = (Math.PI / 2) * k / domeN;
            float r = rc * (float) Math.cos(ph);
            float y = yc + rho + domeH * (float) Math.sin(ph);
            add(p, r, y, color(y / h, t, 0.95f));
        }
        final int last = p.size() - 1;

        // painter's order (no depth writes): dome, rim, underside, stem
        lathe(b, p, iTube, last, ox, oy, oz, limit, t, alpha);
        lathe(b, p, iUnder, iTube, ox, oy, oz, limit, t, alpha);
        lathe(b, p, iStem, iUnder, ox, oy, oz, limit, t, alpha);
        lathe(b, p, 0, iStem, ox, oy, oz, limit, t, alpha);
    }

    private static void add(List<float[]> list, float r, float y, float[] c) {
        list.add(new float[] {r, y, c[0], c[1], c[2]});
    }

    /** Colour: glowing orange early on (heat) that cools to grey-brown; higher parts are lighter. */
    private static float[] color(float u, float t, float shade) {
        u = Mth.clamp(u, 0f, 1f);
        float grey = 0.26f + 0.55f * shade * (0.4f + 0.6f * u);
        float r = grey + 0.05f, g = grey, bl = grey - 0.03f;
        float heat = (float) Math.exp(-t / 24f) * (1f - 0.6f * u) * (0.5f + 0.5f * shade);
        r = Mth.lerp(heat, r, 1.0f);
        g = Mth.lerp(heat, g, 0.50f);
        bl = Mth.lerp(heat, bl, 0.12f);
        return new float[] {r, g, bl};
    }

    /** Surface of revolution between profile points [from..to]. */
    private static void lathe(BufferBuilder b, List<float[]> p, int from, int to,
                              double ox, double oy, double oz, float limit, float t, float alpha) {
        for (int i = from; i < to; i++) {
            float[] p0 = p.get(i), p1 = p.get(i + 1);
            for (int j = 0; j < SEG; j++) {
                double a0 = 2 * Math.PI * j / SEG, a1 = 2 * Math.PI * (j + 1) / SEG;
                float w00 = wobble(a0, p0[1], t), w01 = wobble(a1, p0[1], t);
                float w10 = wobble(a0, p1[1], t), w11 = wobble(a1, p1[1], t);
                float l0 = light(a0), l1 = light(a1);

                vert(b, ox + p0[0] * w00 * Math.cos(a0), oy + p0[1], oz + p0[0] * w00 * Math.sin(a0), limit,
                        p0[2] * l0, p0[3] * l0, p0[4] * l0, alpha);
                vert(b, ox + p0[0] * w01 * Math.cos(a1), oy + p0[1], oz + p0[0] * w01 * Math.sin(a1), limit,
                        p0[2] * l1, p0[3] * l1, p0[4] * l1, alpha);
                vert(b, ox + p1[0] * w11 * Math.cos(a1), oy + p1[1], oz + p1[0] * w11 * Math.sin(a1), limit,
                        p1[2] * l1, p1[3] * l1, p1[4] * l1, alpha);
                vert(b, ox + p1[0] * w10 * Math.cos(a0), oy + p1[1], oz + p1[0] * w10 * Math.sin(a0), limit,
                        p1[2] * l0, p1[3] * l0, p1[4] * l0, alpha);
            }
        }
    }

    private static float wobble(double ang, float y, float t) {
        return 1f + 0.035f * (float) Math.sin(ang * 7.0 + y * 0.004 + t * 0.25);
    }

    private static float light(double ang) {
        return 0.86f + 0.14f * (float) Math.cos(ang - 0.9);
    }

    // ------------------------------------------------------------------ spheres / domes

    private static void sphere(BufferBuilder b, double cx, double cy, double cz, float rad, int rows, int cols,
                               double phi0, double phi1, float limit, SphereShader sh) {
        float[] c0 = new float[4], c1 = new float[4];
        for (int i = 0; i < rows; i++) {
            double pa = Mth.lerp((double) i / rows, phi0, phi1);
            double pb = Mth.lerp((double) (i + 1) / rows, phi0, phi1);
            sh.color((float) i / rows, c0);
            sh.color((float) (i + 1) / rows, c1);
            double ya = Math.sin(pa) * rad, yb = Math.sin(pb) * rad;
            double ra = Math.cos(pa) * rad, rb = Math.cos(pb) * rad;
            for (int j = 0; j < cols; j++) {
                double a0 = 2 * Math.PI * j / cols, a1 = 2 * Math.PI * (j + 1) / cols;
                double s0 = Math.sin(a0), k0 = Math.cos(a0), s1 = Math.sin(a1), k1 = Math.cos(a1);
                vert(b, cx + ra * k0, cy + ya, cz + ra * s0, limit, c0[0], c0[1], c0[2], c0[3]);
                vert(b, cx + ra * k1, cy + ya, cz + ra * s1, limit, c0[0], c0[1], c0[2], c0[3]);
                vert(b, cx + rb * k1, cy + yb, cz + rb * s1, limit, c1[0], c1[1], c1[2], c1[3]);
                vert(b, cx + rb * k0, cy + yb, cz + rb * s0, limit, c1[0], c1[1], c1[2], c1[3]);
            }
        }
    }

    // ------------------------------------------------------------------ low-level

    private static void vert(BufferBuilder b, double x, double y, double z, float limit,
                             float r, float g, float bl, float a) {
        double len = Math.sqrt(x * x + y * y + z * z);
        if (len > limit) {
            double s = limit / len;
            x *= s;
            y *= s;
            z *= s;
        }
        b.addVertex((float) x, (float) y, (float) z).setColor(r, g, bl, a);
    }

    private static void flush(BufferBuilder b) {
        MeshData mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    private static float smooth(float a, float b, float x) {
        float t = Mth.clamp((x - a) / (b - a), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private NukeCloudRenderer() {}
}
