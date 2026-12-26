package pl.atombomb;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Ustawienia efektow (tylko klient): config/atombomb-client.toml lub ekran Mods -> Atomic Bomb -> Config. */
public final class ClientConfig {
    public enum Quality {
        LOW(0.34f, 56, 2, 18, 16f, 450),
        MEDIUM(0.42f, 72, 3, 24, 12f, 900),
        HIGH(0.5f, 96, 4, 32, 10f, 1400),
        ULTRA(0.75f, 128, 5, 40, 8f, 2400);

        public final float renderScale;
        public final int steps;
        public final int lightSteps;
        public final int dustSteps;
        public final float puffSpacing;
        public final int maxPuffs;

        Quality(float renderScale, int steps, int lightSteps, int dustSteps, float puffSpacing, int maxPuffs) {
            this.renderScale = renderScale;
            this.steps = steps;
            this.lightSteps = lightSteps;
            this.dustSteps = dustSteps;
            this.puffSpacing = puffSpacing;
            this.maxPuffs = maxPuffs;
        }
    }

    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    public static final ModConfigSpec.EnumValue<Quality> QUALITY = B
            .comment("Jakosc efektow wybuchu. Jesli masz za malo FPS, ustaw MEDIUM albo LOW.")
            .defineEnum("effectsQuality", Quality.HIGH);

    public static final ModConfigSpec.BooleanValue CAMERA_SHAKE = B
            .comment("Wstrzasy kamery.")
            .define("cameraShake", true);

    public static final ModConfigSpec.DoubleValue FLASH = B
            .comment("Jasnosc blysku na ekranie (0 = wylaczony).")
            .defineInRange("flashIntensity", 1.0, 0.0, 1.0);

    public static final ModConfigSpec SPEC = B.build();

    private ClientConfig() {}
}
