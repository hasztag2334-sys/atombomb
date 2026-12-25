package pl.atombomb.client;

import org.joml.Vector3f;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;

/** Kierunek i kolor swiatla dla dymu i pylu, zaleznie od pory dnia i pogody. */
final class SkyLight {
    final Vector3f dir;
    final Vector3f sun;
    final Vector3f sky;

    private SkyLight(Vector3f dir, Vector3f sun, Vector3f sky) {
        this.dir = dir;
        this.sun = sun;
        this.sky = sky;
    }

    static SkyLight of(ClientLevel level) {
        if (!level.dimensionType().hasSkyLight()) {
            return new SkyLight(new Vector3f(0.3f, 0.9f, 0.2f).normalize(),
                    new Vector3f(0.45f, 0.36f, 0.30f), new Vector3f(0.34f, 0.24f, 0.22f));
        }
        float angle = level.getSunAngle(1.0f);
        float height = Mth.cos(angle);                       // 1 w poludnie, -1 o polnocy
        float day = Mth.clamp(height * 2.0f + 0.35f, 0f, 1f);
        float dusk = Mth.clamp(1f - Math.abs(height) * 3.0f, 0f, 1f);

        Vector3f dir = new Vector3f(-Mth.sin(angle), height, 0.28f);
        if (height < -0.15f) dir.set(Mth.sin(angle), -height, -0.28f); // w nocy swieci ksiezyc
        dir.y = Math.max(dir.y, 0.12f);
        dir.normalize();

        Vector3f sun = new Vector3f(0.24f, 0.29f, 0.42f).lerp(new Vector3f(1.12f, 1.02f, 0.90f), day);
        sun.lerp(new Vector3f(1.15f, 0.56f, 0.28f), dusk * 0.7f);
        Vector3f sky = new Vector3f(0.13f, 0.17f, 0.29f).lerp(new Vector3f(0.50f, 0.62f, 0.86f), day);

        float rain = level.getRainLevel(1.0f);
        sun.mul(1f - 0.6f * rain);
        sky.lerp(new Vector3f(sky.y, sky.y, sky.y).mul(0.85f), rain);
        return new SkyLight(dir, sun, sky);
    }
}
