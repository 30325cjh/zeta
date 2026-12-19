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
                "3. 메인 창에서 홀로그램을 켜면 반투명 모델과 바깥으로 드러난 모서리만 표시됩니다.",
                "4. Shift+마우스 휠: 최하단부터 층별 보기, 전체 보기로 순환합니다.",
                "5. 방향키 이동: X/Z, Shift+↑↓: Y축 높이, Shift+←→: 90° 회전.",
                "   U/J와 ,/. 키도 Y 이동·회전 단축키이며 모두 키 설정에서 변경할 수 있습니다.",
                "6. 설정 → 조작 → 키 지정에서 홀로그램 모드 키를 모두 변경할 수 있습니다.",
                "7. 홀로그램 블록을 클릭하면 인벤토리의 필요한 블록을 자동으로 핫바에 가져와 설치합니다.",
                "8. '자동 설치 시작 / 중지' 버튼을 누르면 길을 찾아 이동하며 순서대로 설치합니다.",
                "   F6은 중지 키입니다. 막힌 길, 받침 블록 없음, 아이템 부족 시 자동으로 중지합니다.",
                "9. 기본 설계도는 config/hologram-mod/blueprint.json에 저장되며, 이름 지정 저장은 별도 목록으로 관리합니다.",
                "   저장한 홀로그램은 다른 월드에서도 불러올 수 있고, 불러오면 현재 홀로그램을 교체합니다.",
                "   영역 선택은 최대 250,000칸까지 저장할 수 있습니다.",
                "10. 상자·표지판 등의 블록 엔티티 데이터도 설계도에 저장됩니다.",
                "11. 저장된 블록 엔티티 데이터를 월드에 복원하려면 명령어 권한이 필요합니다.",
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
