package dev.hologram.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class HologramScreen extends Screen {
    public HologramScreen() {
        super(Component.translatable("screen.hologram.title"));
    }

    @Override
    protected void init() {
        int left = this.width / 2 - 155;
        int right = this.width / 2 + 5;
        int y = 52;

        addRenderableWidget(Button.builder(Component.literal("영역 선택 모드"), button -> {
            HologramClient.setSelectionMode(!HologramClient.isSelectionMode());
            this.onClose();
        }).bounds(left, y, 150, 22).build());

        addRenderableWidget(Button.builder(Component.literal("홀로그램 켜기 / 끄기"), button ->
                HologramClient.toggleHologram()).bounds(right, y, 150, 22).build());

        addRenderableWidget(Button.builder(Component.literal("아이템 목록"), button ->
                Minecraft.getInstance().setScreenAndShow(new HologramItemListScreen(this)))
                .bounds(left, y + 28, 150, 22).build());

        addRenderableWidget(Button.builder(Component.literal("월드 미리보기 켜기"), button -> {
            HologramClient.startPreview();
            this.onClose();
        }).bounds(right, y + 28, 150, 22).build());

        addRenderableWidget(Button.builder(Component.literal("미리보기 끄기"), button ->
                HologramClient.stopPreview()).bounds(left, y + 56, 150, 22).build());

        addRenderableWidget(Button.builder(Component.literal("설명서"), button ->
                Minecraft.getInstance().setScreenAndShow(new HologramHelpScreen(this)))
                .bounds(right, y + 56, 150, 22).build());

        addRenderableWidget(Button.builder(Component.literal("자동 설치 시작 / 중지"), button -> {
            HologramClient.toggleAutoBuild();
            this.onClose();
        }).bounds(left, y + 84, 150, 22).build());

        addRenderableWidget(Button.builder(Component.literal("이름 지정 저장 / 불러오기"), button ->
                Minecraft.getInstance().setScreenAndShow(new HologramBlueprintsScreen(this)))
                .bounds(right, y + 84, 150, 22).build());

        addRenderableWidget(Button.builder(Component.literal("닫기"), button -> this.onClose())
                .bounds(this.width / 2 - 55, this.height - 34, 110, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(this.font, this.title, this.width / 2, 16, 0xFFFFFFFF);
        graphics.centeredText(this.font,
                "저장된 설계도: " + HologramClient.getBlueprintCellCount() + "칸",
                this.width / 2, 32, 0xFFA8DFFF);
        graphics.centeredText(this.font, HologramClient.getStatus(),
                this.width / 2, this.height - 52, 0xFFBBBBBB);
        graphics.centeredText(this.font,
                "조작 키는 설정 → 조작 → 키 지정에서 변경할 수 있습니다.",
                this.width / 2, this.height - 68, 0xFF999999);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
