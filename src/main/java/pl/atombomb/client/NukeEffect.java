package pl.atombomb.client;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Stan jednego wybuchu po stronie klienta. */
final class NukeEffect {
    final double x, y, z;
    final ResourceKey<Level> dim;
    final DustPuffs dust = new DustPuffs();
    final float yield;
    final float k;                  // skala dlugosci: (yield/15)^(1/3)
    float age = 0f;                 // sekundy od detonacji
    float rollPhase = 0f;           // faza toczenia sie pierscienia wirowego (0..1)
    boolean tremorDone = false;     // wstrzas gruntu (fala sejsmiczna)
    boolean blastDone = false;      // huk i podmuch (fala powietrzna, 343 m/s)

    NukeEffect(double x, double y, double z, float yield, ResourceKey<Level> dim) {
        this.yield = yield;
        this.k = (float) Math.cbrt(yield / 15.0);
        this.x = x;
        this.y = y;
        this.z = z;
        this.dim = dim;
    }
}
