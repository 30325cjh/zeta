package dev.hologram.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class HologramScreen extends Screen {
    private static final int MAX_PAGE_SIZE = 10;
    private int page;
    private boolean quantitySort;
    private List<HologramClient.BlockCount> rows = new ArrayList<>();

    public HologramScreen() {
        super(Component.translatable("screen.hologram.title"));
    }

    @Override
    protected void init() {
        refreshRows();
        int left = this.width / 2 - 155;
        int right = this.width / 2 + 5;
        int y = 47;

        addRenderableWidget(Button.builder(Component.literal("영역 선택 모드 전환"), button -> {
            HologramClient.setSelectionMode(!HologramClient.isSelectionMode());
            this.onClose();
        }).bounds(left, y, 150, 20).build());

        addRenderableWidget(Button.builder(Component.literal("홀로그램 켜기 / 끄기"), button -> {
            HologramClient.toggleHologram();
        }).bounds(right, y, 150, 20).build());

        addRenderableWidget(Button.builder(Component.literal("개수 새로고침"), button -> {
            refreshRows();
            page = 0;
        }).bounds(left, y + 23, 150, 20).build());

        addRenderableWidget(Button.builder(Component.literal("정렬 방식 전환"), button -> {
            quantitySort = !quantitySort;
            refreshRows();
            page = 0;
        }).bounds(right, y + 23, 150, 20).build());

        addRenderableWidget(Button.builder(Component.literal("월드 미리보기 켜기"), button -> {
            HologramClient.startPreview();
            this.onClose();
        }).bounds(left, y + 46, 150, 20).build());

        addRenderableWidget(Button.builder(Component.literal("미리보기 끄기"), button -> {
            HologramClient.stopPreview();
        }).bounds(right, y + 46, 150, 20).build());

        addRenderableWidget(Button.builder(Component.literal("설명서"), button -> {
            Minecraft.getInstance().setScreen(new HologramHelpScreen(this));
        }).bounds(left, y + 69, 150, 20).build());

        addRenderableWidget(Button.builder(Component.literal("이전 페이지"), button -> {
            page = Math.max(0, page - 1);
        }).bounds(left, this.height - 36, 70, 20).build());

        addRenderableWidget(Button.builder(Component.literal("다음 페이지"), button -> {
            page = Math.min(maxPage(), page + 1);
        }).bounds(left + 78, this.height - 36, 80, 20).build());

        addRenderableWidget(Button.builder(Component.literal("닫기"), button -> this.onClose())
                .bounds(right + 75, this.height - 36, 80, 20).build());
    }

    private void refreshRows() {
        rows = new ArrayList<>(HologramClient.getBlockCounts());
        if (quantitySort) {
            rows.sort(Comparator.comparingInt(HologramClient.BlockCount::count).reversed()
                    .thenComparing(HologramClient.BlockCount::displayName, String.CASE_INSENSITIVE_ORDER));
        } else {
            rows.sort(Comparator.comparing(HologramClient.BlockCount::displayName, String.CASE_INSENSITIVE_ORDER));
        }
    }

    private int pageSize() {
        int lastListY = this.height - 45;
        return Math.max(1, Math.min(MAX_PAGE_SIZE, (lastListY - 146) / 12 + 1));
    }

    private int maxPage() {
        return Math.max(0, (rows.size() - 1) / pageSize());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(this.font, this.title, this.width / 2, 14, 0xFFFFFFFF);
        graphics.centeredText(this.font,
                "설계도: " + HologramClient.getBlueprintCellCount() + "칸 (공기 포함)",
                this.width / 2, 29, 0xFFA8DFFF);
        graphics.centeredText(this.font,
                "막대기: 블록 우클릭 → 첫 점 / 좌클릭 → 둘째 점 / 빈 곳 우클릭 → 저장",
                this.width / 2, 39, 0xFFCCCCCC);

        graphics.text(this.font, "블록 종류: " + rows.size(), this.width / 2 - 154, 130, 0xFFFFFFFF);
        graphics.text(this.font, "정렬: " + (quantitySort ? "수량순" : "이름순"),
                this.width / 2 + 65, 130, 0xFFA8DFFF);
        graphics.text(this.font, "페이지: " + (page + 1) + " / " + (maxPage() + 1),
                this.width / 2 + 65, this.height - 51, 0xFFFFFFFF);

        int start = page * pageSize();
        for (int i = 0; i < pageSize() && start + i < rows.size(); i++) {
            HologramClient.BlockCount entry = rows.get(start + i);
            int y = 146 + i * 12;
            int available = HologramClient.getAvailableCount(entry.item());
            int inShulker = HologramClient.getShulkerCount(entry.item());
            int needed = entry.count();
            int color = available >= needed ? 0xFF55FFFF : 0xFFFF5555;
            String line = entry.displayName() + " × " + needed + " / 보유 " + available
                    + (inShulker > 0 ? " (셜커 " + inShulker + ")" : "");
            graphics.text(this.font, line, this.width / 2 - 154, y, color);
        }

        if (rows.isEmpty()) {
            graphics.centeredText(this.font, "저장된 설계도가 없습니다. 먼저 영역을 선택하세요.",
                    this.width / 2, 160, 0xFFFFAA55);
        }

        graphics.centeredText(this.font, HologramClient.getStatus(),
                this.width / 2, this.height - 15, 0xFFBBBBBB);

        graphics.text(this.font, "방향키: X/Z 이동 · 별도 키로 Y 이동 및 90° 회전",
                this.width / 2 - 154, 116, 0xFFA8DFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
