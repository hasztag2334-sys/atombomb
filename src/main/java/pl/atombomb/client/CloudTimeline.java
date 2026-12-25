package pl.atombomb.client;

/**
 * Time evolution of a ~15 kt surface burst (1 block = 1 m, t in seconds). Pure math, no Minecraft classes.
 * Cloud top: ~4.6 km after 1 min, ~8.5 km after 4 min, stabilises near 10 km after 8-10 min,
 * then the wind drifts and disperses it (gone after 20 min).
 */
final class CloudTimeline {
    static final float LIFETIME = 1200f;

    /** Everything the volume shader needs for one instant. */
    static final class State {
        float height, radius, frame, fade;
        float coreR, coreZ, capBase, gameCapBase, capHeat;
        float rollRate, rollPeriod, stemRadius, stemDensity;
        float fireY, fireRadius, fireTemp, fireWeight;
        float skirtRadius, skirtHeight, skirtDensity;
        float glow, shockRadius, shellAlpha, ringAlpha, windShift;
    }

    static State at(float t) {
        State s = new State();
        float rise = 10000f * (1f - exp(-(float) Math.pow(Math.max(t, 0f) / 110f, 0.8)));
        float cap = 170f + 2900f * (1f - exp(-(float) Math.pow(Math.max(t, 0f) / 150f, 0.65)));
        s.radius = Math.max(8f, cap * (1f - exp(-t / 0.25f)));
        s.height = Math.max(rise, 1.5f * s.radius);

        float stage = clamp((float) (Math.log(Math.max(t, 0.001f) / 0.6) / Math.log(90.0 / 0.6)), 0f, 1f);
        s.frame = stage * (CloudData.FRAMES - 1);
        int i = (int) s.frame;
        int j = Math.min(i + 1, CloudData.FRAMES - 1);
        float f = s.frame - i;
        s.coreR = lerp(f, CloudData.CORE_R[i], CloudData.CORE_R[j]);
        float simCoreZ = lerp(f, CloudData.CORE_Z[i], CloudData.CORE_Z[j]);
        s.capBase = lerp(f, CloudData.CAP_BASE[i], CloudData.CAP_BASE[j]);
        // the mature cloud has a wide, flat umbrella: squeeze the cap into the top ~30 % of the height
        s.gameCapBase = lerp(smooth(12f, 110f, t), s.capBase, Math.max(s.capBase, 0.69f));
        s.coreZ = simCoreZ < s.capBase
                ? simCoreZ * s.gameCapBase / Math.max(s.capBase, 0.001f)
                : s.gameCapBase + (simCoreZ - s.capBase) * (1f - s.gameCapBase) / Math.max(1f - s.capBase, 0.001f);

        s.fade = 1f - smooth(600f, LIFETIME, t);
        s.capHeat = 1.2f * exp(-t / 6f) + 0.26f * exp(-t / 32f);

        s.rollRate = 0.55f * exp(-t / 14f) + 0.035f;
        s.rollPeriod = clamp(1.8f / s.rollRate, 3f, 40f);

        s.stemRadius = 35f + 0.17f * s.radius;
        s.stemDensity = smooth(0.8f, 6f, t) * (1f - 0.75f * smooth(420f, 960f, t));

        s.skirtRadius = 220f + 1000f * (1f - exp(-t / 16f)) + 300f * smooth(60f, 600f, t);
        s.skirtHeight = 70f + 330f * (1f - exp(-t / 22f));
        s.skirtDensity = 1.3f * smooth(0.5f, 2.5f, t) * (1f - 0.55f * smooth(18f, 70f, t)) * (1f - 0.65f * smooth(70f, 360f, t)) * (1f - smooth(500f, 900f, t));

        float fr = 180f * (1f - exp(-t / 0.28f)) * (1f + 0.3f * smooth(2f, 14f, t));
        s.fireRadius = Math.max(4f, fr);
        s.fireY = Math.max(0.45f * fr, 0.62f * s.height - 0.3f * fr);
        s.fireTemp = 1.45f * exp(-t / 5.5f) + 0.25f * exp(-t / 25f);
        s.fireWeight = 1f - smooth(7f, 18f, t);

        s.glow = 2.2f * exp(-t / 2.5f) + 0.6f * exp(-t / 9f);

        s.shockRadius = 343f * t;
        s.shellAlpha = smooth(0.08f, 0.3f, t) * (1f - smooth(700f, 2000f, s.shockRadius));
        s.ringAlpha = 1f - smooth(1400f, 2000f, s.shockRadius);
        s.windShift = t > 150f ? (t - 150f) * 4.5f : 0f;
        return s;
    }

    static float clamp(float x, float a, float b) {
        return x < a ? a : (x > b ? b : x);
    }

    static float lerp(float f, float a, float b) {
        return a + (b - a) * f;
    }

    static float smooth(float a, float b, float x) {
        float t = clamp((x - a) / (b - a), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float exp(float x) {
        return (float) Math.exp(x);
    }

    private CloudTimeline() {}
}
