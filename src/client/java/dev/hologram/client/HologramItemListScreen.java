package dev.hologram.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class HologramItemListScreen extends Screen {
    private static final int ROW_HEIGHT = 42;
    private static final int MAX_ROWS = 9;
    private final Screen parent;
    private List<HologramClient.BlockCount> rows = new ArrayList<>();
    private int page;
    private boolean quantitySort;

    public HologramItemListScreen(Screen parent) {
        super(Component.literal("필요한 아이템 목록"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        refreshRows();
        int y = this.height - 31;
        int center = this.width / 2;

        addRenderableWidget(Button.builder(Component.literal("정렬: " + (quantitySort ? "수량순" : "이름순")), b -> {
            quantitySort = !quantitySort;
            refreshRows();
            page = 0;
            clearAndInit();
        }).bounds(center - 155, y, 90, 20).build());

        addRenderableWidget(Button.builder(Component.literal("새로고침"), b -> {
            refreshRows();
            page = Math.min(page, maxPage());
            clearAndInit();
        }).bounds(center - 60, y, 70, 20).build());

        addRenderableWidget(Button.builder(Component.literal("이전"), b ->
                page = Math.max(0, page - 1)).bounds(center + 15, y, 48, 20).build());

        addRenderableWidget(Button.builder(Component.literal("다음"), b ->
                page = Math.min(maxPage(), page + 1)).bounds(center + 68, y, 48, 20).build());

        addRenderableWidget(Button.builder(Component.literal("뒤로"), b ->
                Minecraft.getInstance().setScreenAndShow(parent))
                .bounds(center + 121, y, 50, 20).build());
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

    private int rowsPerPage() {
        return Math.max(1, Math.min(MAX_ROWS, (this.height - 104) / ROW_HEIGHT));
    }

    private int maxPage() {
        return Math.max(0, (rows.size() - 1) / rowsPerPage());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(this.font, this.title, this.width / 2, 13, 0xFFFFFFFF);
        graphics.centeredText(this.font,
                "필요한 종류 " + rows.size() + "개  ·  아이콘 왼쪽 / 필요량과 보유량 표시",
                this.width / 2, 29, 0xFFA8DFFF);
        graphics.text(this.font, "페이지 " + (page + 1) + " / " + (maxPage() + 1),
                this.width / 2 + 75, this.height - 45, 0xFFDDDDDD);

        int start = page * rowsPerPage();
        int left = this.width / 2 - 145;
        for (int i = 0; i < rowsPerPage() && start + i < rows.size(); i++) {
            HologramClient.BlockCount entry = rows.get(start + i);
            int y = 46 + i * ROW_HEIGHT;
            int available = HologramClient.getAvailableCount(entry.item());
            int inShulker = HologramClient.getShulkerCount(entry.item());
            int color = available >= entry.count() ? 0xFF67E8FF : 0xFFFF7777;

            graphics.item(new ItemStack(entry.item()), left, y + 11);
            graphics.text(this.font, entry.displayName(), left + 28, y + 4, 0xFFFFFFFF);
            graphics.text(this.font,
                    "필요 " + entry.count() + "개   ·   보유 " + available + "개"
                            + (inShulker > 0 ? "   ·   셜커 " + inShulker + "개" : ""),
                    left + 28, y + 19, color);
            graphics.text(this.font, entry.id(), left + 28, y + 30, 0xFF888888);
        }

        if (rows.isEmpty()) {
            graphics.centeredText(this.font, "저장된 설계도가 없습니다. 먼저 영역을 선택하세요.",
                    this.width / 2, 100, 0xFFFFAA55);
        }
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
