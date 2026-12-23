package pl.atombomb.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import pl.atombomb.AtomBombMod;
import pl.atombomb.ModRegistry;

@EventBusSubscriber(modid = AtomBombMod.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientModEvents {
    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModRegistry.NUKE_MENU.get(), NukeScreen::new);
    }

    private ClientModEvents() {}
}
