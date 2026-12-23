package pl.atombomb;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/** Wanilowe dzwieki opakowane przez ResourceLocation (bez rejestracji wlasnych plikow audio). */
public final class ModSounds {
    public static final SoundEvent BEEP = vanilla("block.note_block.pling");
    public static final SoundEvent EXPLODE = vanilla("entity.generic.explode");
    public static final SoundEvent THUNDER = vanilla("entity.lightning_bolt.thunder");

    private static SoundEvent vanilla(String path) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.withDefaultNamespace(path));
    }

    private ModSounds() {}
}
