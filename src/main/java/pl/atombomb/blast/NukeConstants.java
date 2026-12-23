package pl.atombomb.blast;

/** Skala: 1 blok = 1 metr. Wszystkie odleglosci w metrach, liczone poziomo od srodka bomby (encje: w 3D). */
public final class NukeConstants {
    public static final double CRATER_RADIUS = 47.0;
    public static final double CRATER_DEPTH = 23.0;
    public static final double INCINERATION_RADIUS = 261.0;
    public static final double BUILDING_RADIUS = 540.0;
    public static final double GLASS_RADIUS = 1113.0;
    public static final double FIRE_RADIUS = 1500.0;
    public static final double WIND_RADIUS = 2000.0;

    public static final double SOUND_SPEED = 343.0;                        // m/s
    public static final double BLAST_SPEED_PER_TICK = SOUND_SPEED / 20.0;   // m/tick

    private NukeConstants() {}
}
