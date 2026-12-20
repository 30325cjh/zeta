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
    private List<HologramClient.RawMaterialCount> rawRows = new ArrayList<>();
    private boolean showRawMaterials;
    private int page;
    private boolean quantitySort;
    // 0 = all, 1 = missing, 2 = complete
    private int collectionFilter;

    public HologramItemListScreen(Screen parent) {
        super(Component.literal("필요한 아이템 목록"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        refreshRows();
        int center = this.width / 2;
        int y = this.height - 31;
        addRenderableWidget(Button.builder(Component.literal("원재료 보기"), b -> {
            showRawMaterials = !showRawMaterials;
            refreshRows();
            page = 0;
            b.setMessage(Component.literal(showRawMaterials ? "블록 목록 보기" : "원재료 보기"));
        }).bounds(center - 205, y, 85, 20).build());
        addRenderableWidget(Button.builder(sortLabel(), b -> {
            quantitySort = !quantitySort;
            refreshRows();
            page = 0;
            b.setMessage(sortLabel());
        }).bounds(center - 235, y, 86, 20).build());
        addRenderableWidget(Button.builder(filterLabel(), b -> {
            collectionFilter = (collectionFilter + 1) % 3;
            refreshRows();
            page = 0;
            b.setMessage(filterLabel());
        }).bounds(center - 145, y, 105, 20).build());
        addRenderableWidget(Button.builder(Component.literal("새로고침"), b -> {
            refreshRows();
            page = Math.min(page, maxPage());
        }).bounds(center - 35, y, 65, 20).build());
        addRenderableWidget(Button.builder(Component.literal("이전"), b ->
                page = Math.max(0, page - 1)).bounds(center + 35, y, 45, 20).build());
        addRenderableWidget(Button.builder(Component.literal("다음"), b ->
                page = Math.min(maxPage(), page + 1)).bounds(center + 85, y, 45, 20).build());
        addRenderableWidget(Button.builder(Component.literal("뒤로"), b ->
                Minecraft.getInstance().setScreenAndShow(parent))
                .bounds(center + 135, y, 50, 20).build());
    }

    private Component sortLabel() {
        return Component.literal(quantitySort ? "정렬: 수량순" : "정렬: 이름순");
    }

    private Component filterLabel() {
        return Component.literal("표시: " + switch (collectionFilter) {
            case 1 -> "미수집";
            case 2 -> "수집 완료";
            default -> "전체";
        });
    }

    private boolean matchesCollectionFilter(net.minecraft.world.item.Item item, long needed) {
        int available = HologramClient.getAvailableCount(item);
        return switch (collectionFilter) {
            case 1 -> available < needed;
            case 2 -> available >= needed;
            default -> true;
        };
    }

    private void refreshRows() {
        rows = new ArrayList<>(HologramClient.getBlockCounts());
        rawRows = new ArrayList<>(HologramClient.getRawMaterialCounts());
        rows.removeIf(entry -> !matchesCollectionFilter(entry.item(), entry.count()));
        rawRows.removeIf(entry -> !matchesCollectionFilter(entry.item(), entry.count()));

        Comparator<String> names = String.CASE_INSENSITIVE_ORDER;
        if (quantitySort) {
            rows.sort(Comparator.comparingInt(HologramClient.BlockCount::count).reversed()
                    .thenComparing(HologramClient.BlockCount::displayName, names));
            rawRows.sort(Comparator.comparingLong(HologramClient.RawMaterialCount::count).reversed()
                    .thenComparing(HologramClient.RawMaterialCount::displayName, names));
        } else {
            rows.sort(Comparator.comparing(HologramClient.BlockCount::displayName, names));
            rawRows.sort(Comparator.comparing(HologramClient.RawMaterialCount::displayName, names));
        }
    }

    private int rowsPerColumn() {
        return Math.max(1, Math.min(14, (this.height - 90) / ROW_HEIGHT));
    }

    private int rowsPerPage() {
        return rowsPerColumn() * 2;
    }

    private int maxPage() {
        int size = showRawMaterials ? rawRows.size() : rows.size();
        return Math.max(0, (size - 1) / rowsPerPage());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        graphics.centeredText(this.font,
                showRawMaterials
                        ? "원재료 " + rawRows.size() + "종 · " + (quantitySort ? "수량순" : "이름순")
                                + " · " + filterLabel().getString()
                        : "총 " + rows.size() + "종 · " + (quantitySort ? "수량순" : "이름순")
                                + " · " + filterLabel().getString() + " · 필요 / 보유 / 셜커",
                this.width / 2, 27, 0xFFA8DFFF);
        graphics.text(this.font, "페이지 " + (page + 1) + "/" + (maxPage() + 1),
                this.width / 2 + 88, this.height - 45, 0xFFDDDDDD);

        int start = page * rowsPerPage();
        int colWidth = Math.min(270, (this.width - 40) / 2);
        int left = this.width / 2 - colWidth - 4;
        int visibleSize = showRawMaterials ? rawRows.size() : rows.size();
        for (int i = 0; i < rowsPerPage() && start + i < visibleSize; i++) {
            int column = i / rowsPerColumn();
            int row = i % rowsPerColumn();
            int x = left + column * (colWidth + 8);
            int y = 43 + row * ROW_HEIGHT;
            if (showRawMaterials) {
                HologramClient.RawMaterialCount entry = rawRows.get(start + i);
                int maxStack = entry.maxStackSize();
                long fullStacks = entry.count() / maxStack;
                long remainder = entry.count() % maxStack;
                graphics.item(new ItemStack(entry.item()), x, y + 5);
                graphics.text(this.font, entry.displayName(), x + 22, y + 1, 0xFFFFFFFF);
                int available = HologramClient.getAvailableCount(entry.item());
                int inShulker = HologramClient.getShulkerCount(entry.item());
                int color = available >= entry.count() ? 0xFF67E8FF : 0xFFFF7777;
                String sets = fullStacks + "세트" + (remainder > 0 ? " +" + remainder + "개" : "");
                String counts = "필요 " + entry.count() + "개 (" + sets + ") · 보유 " + available
                        + (inShulker > 0 ? " (셜커 " + inShulker + ")" : "");
                graphics.text(this.font, counts, x + 22, y + 14, color);
            } else {
                HologramClient.BlockCount entry = rows.get(start + i);
                int available = HologramClient.getAvailableCount(entry.item());
                int inShulker = HologramClient.getShulkerCount(entry.item());
                int color = available >= entry.count() ? 0xFF67E8FF : 0xFFFF7777;
                graphics.item(new ItemStack(entry.item()), x, y + 5);
                graphics.text(this.font, entry.displayName(), x + 22, y + 1, 0xFFFFFFFF);
                String counts = "필요 " + entry.count() + "  보유 " + available
                        + (inShulker > 0 ? "  셜커 " + inShulker : "");
                graphics.text(this.font, counts, x + 22, y + 14, color);
            }
        }
        if (visibleSize == 0) {
            graphics.centeredText(this.font, showRawMaterials ? "계산할 원재료가 없습니다." : "저장된 설계도가 없습니다. 먼저 영역을 선택하세요.",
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
