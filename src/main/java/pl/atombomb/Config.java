package pl.atombomb;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue MAX_MS_PER_TICK = B
            .comment("Maksymalny czas (ms) na tick poswiecony na niszczenie blokow. Mniej = mniej lagow, ale wolniej postepuje zniszczenie.")
            .defineInRange("maxMillisPerTick", 30, 5, 200);

    public static final ModConfigSpec.BooleanValue DAMAGE_BLOCKS = B
            .comment("Czy wybuch niszczy bloki.")
            .define("damageBlocks", true);

    public static final ModConfigSpec.BooleanValue DAMAGE_ENTITIES = B
            .comment("Czy wybuch rani/zabija encje i odpycha je (podmuch).")
            .define("damageEntities", true);

    public static final ModConfigSpec.BooleanValue START_FIRES = B
            .comment("Czy wybuch podpala teren (do 1500 m).")
            .define("startFires", true);

    public static final ModConfigSpec.BooleanValue FELL_TREES = B
            .comment("Czy fala uderzeniowa powala drzewa (540-1500 m).")
            .define("fellTrees", true);

    public static final ModConfigSpec.BooleanValue LOAD_MISSING_CHUNKS = B
            .comment("Jesli true, chunki niezaladowane w momencie nadejscia fali zostana wczytane (blokujaco!) i zniszczone. Domyslnie niszczone sa tylko juz zaladowane chunki.")
            .define("loadMissingChunks", false);

    public static final ModConfigSpec.IntValue LOAD_MISSING_CHUNKS_RADIUS = B
            .comment("Promien (w blokach/metrach) do ktorego wczytywane sa brakujace chunki, o ile loadMissingChunks = true.")
            .defineInRange("loadMissingChunksRadius", 600, 0, 1500);

    public static final ModConfigSpec SPEC = B.build();

    private Config() {}
}
