package dev.hologram.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

public final class HologramBlueprintsScreen extends Screen {
    private static final int PAGE_SIZE = 5;
    private final Screen parent;
    private final String initialName;
    private EditBox nameField;
    private List<String> savedNames = List.of();
    private int page;

    public HologramBlueprintsScreen(Screen parent) {
        this(parent, "");
    }

    private HologramBlueprintsScreen(Screen parent, String initialName) {
        super(Component.literal("저장된 홀로그램 관리"));
        this.parent = parent;
        this.initialName = initialName == null ? "" : initialName;
    }

    @Override
    protected void init() {
        savedNames = HologramClient.getSavedBlueprintNames();
        nameField = new EditBox(this.font, this.width / 2 - 140, 42, 280, 20,
                Component.literal("저장할 홀로그램 이름"));
        nameField.setMaxLength(48);
        nameField.setValue(initialName);
        addRenderableWidget(nameField);

        addRenderableWidget(Button.builder(Component.literal("현재 홀로그램 이름 지정 저장"), button -> {
            String name = nameField.getValue();
            HologramClient.saveNamedBlueprint(name);
            Minecraft.getInstance().setScreenAndShow(new HologramBlueprintsScreen(parent, name));
        }).bounds(this.width / 2 - 140, 68, 280, 20).build());

        int start = page * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && start + i < savedNames.size(); i++) {
            String name = savedNames.get(start + i);
            int y = 112 + i * 27;
            String label = name.length() > 23 ? name.substring(0, 20) + "..." : name;
            addRenderableWidget(Button.builder(Component.literal("불러오기: " + label), button -> {
                if (HologramClient.loadNamedBlueprint(name)) {
                    Minecraft.getInstance().setScreenAndShow(parent);
                }
            }).bounds(this.width / 2 - 140, y, 218, 22).build());
            addRenderableWidget(Button.builder(Component.literal("삭제"), button -> {
                HologramClient.deleteNamedBlueprint(name);
                Minecraft.getInstance().setScreenAndShow(new HologramBlueprintsScreen(parent, nameField.getValue()));
            }).bounds(this.width / 2 + 84, y, 56, 22).build());
        }

        addRenderableWidget(Button.builder(Component.literal("이전"), button ->
                Minecraft.getInstance().setScreenAndShow(new HologramBlueprintsScreen(parent, nameField.getValue(), Math.max(0, page - 1))))
                .bounds(this.width / 2 - 140, this.height - 34, 55, 20).build());
        addRenderableWidget(Button.builder(Component.literal("다음"), button ->
                Minecraft.getInstance().setScreenAndShow(new HologramBlueprintsScreen(parent, nameField.getValue(),
                        Math.min(maxPage(), page + 1))))
                .bounds(this.width / 2 - 80, this.height - 34, 55, 20).build());
        addRenderableWidget(Button.builder(Component.literal("뒤로"), button ->
                Minecraft.getInstance().setScreenAndShow(parent))
                .bounds(this.width / 2 + 85, this.height - 34, 55, 20).build());
    }

    private HologramBlueprintsScreen(Screen parent, String initialName, int page) {
        this(parent, initialName);
        this.page = page;
    }

    private int maxPage() {
        return Math.max(0, (savedNames.size() - 1) / PAGE_SIZE);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(this.font, this.title, this.width / 2, 14, 0xFFFFFFFF);
        graphics.centeredText(this.font, "현재 활성 홀로그램을 이름을 붙여 별도 파일로 저장합니다.",
                this.width / 2, 29, 0xFFA8DFFF);
        graphics.centeredText(this.font, "저장된 항목 (" + savedNames.size() + ") · 클릭하면 현재 홀로그램을 교체합니다.",
                this.width / 2, 97, 0xFFFFFFFF);
        if (savedNames.isEmpty()) {
            graphics.centeredText(this.font, "저장된 홀로그램이 없습니다.",
                    this.width / 2, 132, 0xFFFFCC88);
        }
        graphics.centeredText(this.font, "페이지 " + (page + 1) + "/" + (maxPage() + 1),
                this.width / 2, this.height - 46, 0xFFBBBBBB);
        graphics.centeredText(this.font, HologramClient.getStatus(),
                this.width / 2, this.height - 60, 0xFFA8DFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
