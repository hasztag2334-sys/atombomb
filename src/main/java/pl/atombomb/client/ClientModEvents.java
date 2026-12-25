package pl.atombomb.client;

import java.io.IOException;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;

import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import pl.atombomb.AtomBombMod;
import pl.atombomb.ModRegistry;

@EventBusSubscriber(modid = AtomBombMod.MODID, value = Dist.CLIENT)
public final class ClientModEvents {
    static ShaderInstance volumeShader;
    static ShaderInstance compositeShader;
    static ShaderInstance puffShader;

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModRegistry.NUKE_MENU.get(), NukeScreen::new);
    }

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("nuke_volume"), DefaultVertexFormat.POSITION),
                shader -> volumeShader = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("nuke_composite"), DefaultVertexFormat.POSITION),
                shader -> compositeShader = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("nuke_puff"), DefaultVertexFormat.POSITION_TEX_COLOR),
                shader -> puffShader = shader);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(AtomBombMod.MODID, path);
    }

    private ClientModEvents() {}
}
