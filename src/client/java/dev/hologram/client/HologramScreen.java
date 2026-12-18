package dev.hologram.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class HologramScreen extends Screen {
    public HologramScreen() {
        super(Component.translatable("screen.hologram.title"));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        this.renderBackground(graphics, mouseX, mouseY, delta);
        super.render(graphics, mouseX, mouseY, delta);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 28, 0xFFFFFF);
        graphics.drawCenteredString(this.font,
                Component.translatable("screen.hologram.coming_soon"),
                this.width / 2, 52, 0xB8DFFF);
    }
}
