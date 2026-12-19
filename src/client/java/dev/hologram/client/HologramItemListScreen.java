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
    private static final int ROW_HEIGHT = 31;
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
        int center = this.width / 2;
        int y = this.height - 31;
        addRenderableWidget(Button.builder(Component.literal("이름/수량 정렬"), b -> {
            quantitySort = !quantitySort;
            refreshRows();
            page = Math.min(page, maxPage());
        }).bounds(center - 160, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("새로고침"), b -> {
            refreshRows();
            page = Math.min(page, maxPage());
        }).bounds(center - 55, y, 75, 20).build());
        addRenderableWidget(Button.builder(Component.literal("이전"), b ->
                page = Math.max(0, page - 1)).bounds(center + 25, y, 48, 20).build());
        addRenderableWidget(Button.builder(Component.literal("다음"), b ->
                page = Math.min(maxPage(), page + 1)).bounds(center + 78, y, 48, 20).build());
        addRenderableWidget(Button.builder(Component.literal("뒤로"), b ->
                Minecraft.getInstance().setScreenAndShow(parent))
                .bounds(center + 132, y, 50, 20).build());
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

    private int rowsPerColumn() {
        return Math.max(1, Math.min(14, (this.height - 90) / ROW_HEIGHT));
    }

    private int rowsPerPage() {
        return rowsPerColumn() * 2;
    }

    private int maxPage() {
        return Math.max(0, (rows.size() - 1) / rowsPerPage());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        graphics.centeredText(this.font,
                "총 " + rows.size() + "종 · " + (quantitySort ? "필요 수량순" : "이름순")
                        + " · 아이콘 / 필요 / 보유 / 셜커",
                this.width / 2, 27, 0xFFA8DFFF);
        graphics.text(this.font, "페이지 " + (page + 1) + "/" + (maxPage() + 1),
                this.width / 2 + 88, this.height - 45, 0xFFDDDDDD);

        int start = page * rowsPerPage();
        int colWidth = Math.min(270, (this.width - 40) / 2);
        int left = this.width / 2 - colWidth - 4;
        for (int i = 0; i < rowsPerPage() && start + i < rows.size(); i++) {
            HologramClient.BlockCount entry = rows.get(start + i);
            int column = i / rowsPerColumn();
            int row = i % rowsPerColumn();
            int x = left + column * (colWidth + 8);
            int y = 43 + row * ROW_HEIGHT;
            int available = HologramClient.getAvailableCount(entry.item());
            int inShulker = HologramClient.getShulkerCount(entry.item());
            int color = available >= entry.count() ? 0xFF67E8FF : 0xFFFF7777;
            graphics.item(new ItemStack(entry.item()), x, y + 5);
            graphics.text(this.font, entry.displayName(), x + 22, y + 1, 0xFFFFFFFF);
            String counts = "필요 " + entry.count() + "  보유 " + available
                    + (inShulker > 0 ? "  셜커 " + inShulker : "");
            graphics.text(this.font, counts, x + 22, y + 14, color);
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
