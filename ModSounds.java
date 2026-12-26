package pl.atombomb;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/** Dzwieki: odliczanie (wanilia) i wlasne nagrania wybuchu z assets/atombomb/sounds. */
public final class ModSounds {
    public static final SoundEvent BEEP = SoundEvent.createVariableRangeEvent(
            ResourceLocation.withDefaultNamespace("block.note_block.pling"));
    public static final SoundEvent BLAST_NEAR = own("blast_near");
    public static final SoundEvent BLAST_FAR = own("blast_far");
    public static final SoundEvent WIND = own("wind");
    public static final SoundEvent TREMOR = own("tremor");

    private static SoundEvent own(String path) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(AtomBombMod.MODID, path));
    }

    private ModSounds() {}
}
