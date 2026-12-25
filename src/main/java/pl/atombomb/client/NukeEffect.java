package pl.atombomb.client;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Stan jednego wybuchu po stronie klienta. */
final class NukeEffect {
    final double x, y, z;
    final ResourceKey<Level> dim;
    final DustPuffs dust = new DustPuffs();
    float age = 0f;                 // sekundy od detonacji
    float rollPhase = 0f;           // faza toczenia sie pierscienia wirowego (0..1)
    boolean tremorDone = false;     // wstrzas gruntu (fala sejsmiczna)
    boolean blastDone = false;      // huk i podmuch (fala powietrzna, 343 m/s)

    NukeEffect(double x, double y, double z, ResourceKey<Level> dim) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.dim = dim;
    }
}
