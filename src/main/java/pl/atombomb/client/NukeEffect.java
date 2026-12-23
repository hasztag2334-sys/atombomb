package pl.atombomb.client;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Stan jednego wybuchu po stronie klienta. */
final class NukeEffect {
    final double x, y, z;
    final ResourceKey<Level> dim;
    float age = 0f;          // sekundy od detonacji
    boolean soundDone = false;

    NukeEffect(double x, double y, double z, ResourceKey<Level> dim) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.dim = dim;
    }
}
