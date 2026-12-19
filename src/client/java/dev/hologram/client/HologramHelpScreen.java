package dev.hologram.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class HologramHelpScreen extends Screen {
    private final Screen parent;

    public HologramHelpScreen(Screen parent) {
        super(Component.literal("홀로그램 모드 설명서"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.literal("돌아가기"), button -> onClose())
                .bounds(this.width / 2 - 55, this.height - 34, 110, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(this.font, this.title, this.width / 2, 18, 0xFFFFFFFF);
        String[] lines = {
                "1. 막대기를 들고 첫 블록을 우클릭해 시작점을 지정합니다.",
                "2. 두 번째 블록을 좌클릭한 뒤, 빈 곳을 막대기로 우클릭하면 영역을 저장합니다.",
                "3. 메인 창에서 홀로그램을 켜고 실제 블록 모양의 미리보기를 확인합니다.",
                "4. 방향키 이동: X/Z, Shift+↑↓: Y축 높이, Shift+←→: 90° 회전.",
                "   U/J와 ,/. 키도 Y 이동·회전 단축키이며 모두 키 설정에서 변경할 수 있습니다.",
                "5. 설정 → 조작 → 키 지정에서 홀로그램 모드 키를 모두 변경할 수 있습니다.",
                "6. 홀로그램 블록을 클릭하면 필요한 블록을 핫바에서 골라 설치를 시도합니다.",
                "   클릭 콜백과 분리해 다음 게임 틱에서 처리하므로 직접 월드에 설치할 때 충돌을 줄입니다.",
                "7. 설계도는 config/hologram-mod/blueprint.json에 자동 저장됩니다.",
                "8. 상자·표지판 등의 블록 엔티티 데이터도 설계도에 저장됩니다.",
                "9. 저장된 블록 엔티티 데이터를 월드에 복원하려면 명령어 권한이 필요합니다.",
                "   권한이 없는 서버에서는 블록은 설치되어도 내용물은 복원되지 않습니다."
        };
        int y = 54;
        for (String line : lines) {
            graphics.centeredText(this.font, line, this.width / 2, y, 0xFFE0E0E0);
            y += 20;
        }
        graphics.centeredText(this.font, "키 설정은 Minecraft의 조작 설정에서 변경하세요.",
                this.width / 2, y + 8, 0xFF80D8FF);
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
