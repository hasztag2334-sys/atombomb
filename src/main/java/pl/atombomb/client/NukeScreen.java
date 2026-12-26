package pl.atombomb.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.EditBox;
import pl.atombomb.block.CustomNukeBlock;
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
    private float yield = 15f;
    private EditBox yieldBox;
    private YieldSlider slider;
    private boolean syncing = false;
    private final boolean adjustable;

    public NukeScreen(NukeMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 220;
        this.adjustable = inv.player.level().getBlockState(menu.getPos()).getBlock() instanceof CustomNukeBlock;
        this.imageHeight = adjustable ? 172 : 120;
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
                .bounds(leftPos + 20, topPos + (adjustable ? 136 : 84), 180, 24).build());
        if (adjustable) {
            slider = addRenderableWidget(new YieldSlider(leftPos + 10, topPos + 104, 140, 20));
            yieldBox = addRenderableWidget(new EditBox(font, leftPos + 156, topPos + 104, 54, 20, Component.literal("kt")));
            yieldBox.setMaxLength(6);
            yieldBox.setValue(label(yield));
            yieldBox.setResponder(text -> {
                if (syncing) return;
                try {
                    float v = Float.parseFloat(text.replace(',', '.'));
                    if (v >= 0.1f && v <= 100f) {
                        yield = v;
                        slider.show(v);
                    }
                } catch (NumberFormatException ignored) {
                }
            });
        }
    }

    private static String label(float kt) {
        return String.format(java.util.Locale.ROOT, "%.1f", kt);
    }

    /** Suwak logarytmiczny 0,1-100 kt. */
    private class YieldSlider extends AbstractSliderButton {
        YieldSlider(int x, int y, int w, int h) {
            super(x, y, w, h, Component.empty(), Math.log10(yield / 0.1) / 3.0);
            updateMessage();
        }

        void show(float kt) {
            value = Math.log10(kt / 0.1) / 3.0;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(label(yield) + " kt"));
        }

        @Override
        protected void applyValue() {
            yield = Math.round(Math.pow(10.0, value * 3.0 - 1.0) * 10.0) / 10f;
            syncing = true;
            if (yieldBox != null) yieldBox.setValue(label(yield));
            syncing = false;
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        // w polu z liczba klawisz ekwipunku nie moze zamykac okna
        if (key != 256 && yieldBox != null && yieldBox.isFocused()) {
            yieldBox.keyPressed(key, scan, modifiers);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private void arm() {
        PacketDistributor.sendToServer(new StartTimerPayload(menu.getPos(), seconds, yield));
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
