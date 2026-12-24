package practice.papergame;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class SettingsScreen extends Screen {
    SettingsScreen() { super(Component.literal("PaperGame Practice Settings")); }

    @Override
    protected void init() {
        int x = width / 2 - 100, y = height / 2 - 34;
        addRenderableWidget(Button.builder(modeLabel(), button -> {
            PaperGameClient.biased = !PaperGameClient.biased;
            button.setMessage(modeLabel());
        }).bounds(x, y, 200, 20).build());

        addRenderableWidget(new AbstractSliderButton(x, y + 24, 200, 20,
                Component.empty(), PaperGameClient.winRate / 100.0) {
            { updateMessage(); }
            @Override protected void updateMessage() {
                setMessage(Component.literal("Diamond win rate (biased): " + PaperGameClient.winRate + "%"));
            }
            @Override protected void applyValue() {
                PaperGameClient.winRate = (int) Math.round(value * 100);
            }
        });

        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
            .bounds(x, y + 52, 200, 20).build());
    }

    private static Component modeLabel() {
        return Component.literal("Mode: " + (PaperGameClient.biased ? "Biased practice" : "Fair"));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 56, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
