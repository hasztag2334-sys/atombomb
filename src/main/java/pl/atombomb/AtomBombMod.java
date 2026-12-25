package pl.atombomb;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import pl.atombomb.network.Network;

@Mod(AtomBombMod.MODID)
public class AtomBombMod {
    public static final String MODID = "atombomb";

    public AtomBombMod(IEventBus modBus, ModContainer container) {
        ModRegistry.register(modBus);
        modBus.addListener(Network::register);
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
    }
}
