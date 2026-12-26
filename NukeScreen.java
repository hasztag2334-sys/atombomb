package pl.atombomb.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.atombomb.menu.NukeMenu;
import pl.atombomb.network.StartTimerPayload;

/** Wewnetrzne GUI bomby: tylko ustawienie timera i odpalenie. */
public class NukeScreen extends AbstractContainerScreen<NukeMenu> {
    private static final int MIN_S = 5;
    private static final int MAX_S = 3600;
    private int seconds = 30;

    public NukeScreen(NukeMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 220;
        this.imageHeight = 120;
    }

    @Override
    protected void init() {
        super.init();
        int[] deltas = {-60, -10, -1, 1, 10, 60};
        for (int i = 0; i < deltas.length; i++) {
            final int d = deltas[i];
            String label = (d > 0 ? "+" : "") + d;
            addRenderableWidget(Button.builder(Component.literal(label), b -> seconds = Mth.clamp(seconds + d, MIN_S, MAX_S))
                    .bounds(leftPos + 10 + i * 35, topPos + 52, 32, 20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.atombomb.arm").withStyle(ChatFormatting.RED), b -> arm())
                .bounds(leftPos + 20, topPos + 84, 180, 24).build());
    }

    private void arm() {
        PacketDistributor.sendToServer(new StartTimerPayload(menu.getPos(), seconds));
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF1E1E1E);
        g.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFFE8C21A);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawCenteredString(font, title, imageWidth / 2, 8, 0xFFE8C21A);
        g.drawCenteredString(font, Component.translatable("gui.atombomb.timer"), imageWidth / 2, 24, 0xFFAAAAAA);
        g.drawCenteredString(font, String.format("%02d:%02d", seconds / 60, seconds % 60), imageWidth / 2, 37, 0xFFFFFFFF);
    }
}
