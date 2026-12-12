package com.worldfindermap.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class SeedScreen extends Screen {
    private final String seed;

    public SeedScreen(String seed) {
        super(Component.literal("World Seed"));
        this.seed = seed;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, width, height, 0xE610151C);

        String title = "WORLD SEED";
        graphics.text(font, Component.literal(title), (width - font.width(title)) / 2,
                height / 2 - 34, 0xFF9BB7C9, false);

        String value = seed == null ? "서버에서 시드를 공개하지 않았습니다." : seed;
        int valueColor = seed == null ? 0xFFFFC875 : 0xFFFFFFFF;
        graphics.text(font, Component.literal(value), (width - font.width(value)) / 2,
                height / 2 - 4, valueColor, false);

        String hint = seed == null
                ? "멀티플레이에서는 서버가 시드를 제공해야 확인할 수 있습니다."
                : "싱글플레이 월드의 실제 시드입니다.";
        graphics.text(font, Component.literal(hint), (width - font.width(hint)) / 2,
                height / 2 + 22, 0xFFAFBBC7, false);

        String close = "ESC - 닫기";
        graphics.text(font, Component.literal(close), (width - font.width(close)) / 2,
                height - 28, 0xFF8996A3, false);
        super.extractRenderState(graphics);
    }
}
