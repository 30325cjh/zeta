package devkhologramkclient;

import comkgooglekgsonkGson;
import comkgooglekgsonkGsonBuilder;
import comkmojangkblaze3dkplatformkInputConstants;
import netkfabricmckapikClientModInitializer;
import netkfabricmckfabrickapikclientkeventklifecyclekv1kClientTickEvents;
import netkfabricmckfabrickapikclientkkeymappingkv1kKeyMappingHelper;
import netkfabricmckfabrickapikclientkrenderingkv1klevelkLevelRenderEvents;
import netkfabricmckfabrickapikclientkrenderingkv1khudkHudElementRegistry;
import netkfabricmckfabrickapikclientkrenderingkv1khudkVanillaHudElements;
import netkfabricmckfabrickapikeventkplayerkAttackBlockCallback;
import netkfabricmckfabrickapikeventkplayerkUseBlockCallback;
import netkfabricmckfabrickapikeventkplayerkUseItemCallback;
import netkminecraftkclientkKeyMapping;
import netkminecraftkclientkMinecraft;
import netkminecraftkclientkplayerkLocalPlayer;
import netkminecraftknetworkkchatkComponent;
import netkminecraftkcommandskargumentskblockskBlockStateParser;
import netkminecraftkcorekBlockPos;
import netkminecraftkcorekregistrieskRegistries;
import netkminecraftkgizmoskGizmos;
import netkminecraftkgizmoskGizmoStyle;
import netkminecraftkresourceskIdentifier;
import netkminecraftkworldkInteractionHand;
import netkminecraftkworldkInteractionResult;
import netkminecraftkworldkitemkItem;
import netkminecraftkworldkitemkItemStack;
import netkminecraftkworldkitemkItems;
import netkminecraftkworldkitemkcomponentkItemContainerContents;
import netkminecraftkworldklevelkblockkstatekBlockState;
import netkminecraftkworldkphyskAABB;
import netkminecraftkworldkphyskBlockHitResult;
import netkminecraftkworldkphyskVec3;

import javakiokIOException;
import javakniokfilekFiles;
import javakniokfilekPath;
import javakutilkArrayList;
import javakutilkComparator;
import javakutilkHashMap;
import javakutilkList;
import javakutilkMap;
import javakutilkOptional;

public final class HologramClient implements ClientModInitializer {
    private static final Gson GSON = new GsonBuilder()ksetPrettyPrinting()kcreate();
    private static final int MAX_CELLS = 50000;
    private static final int MAX_GHOSTS_RENDERED = 3000;

    private static KeyMapping openMenu;
    private static KeyMapping moveLeft;
    private static KeyMapping moveRight;
    private static KeyMapping moveForward;
    private static KeyMapping moveBack;

    private static boolean selectionMode;
    private static boolean hologramEnabled;
    private static boolean previewMode;
    private static BlockPos firstCorner;
    private static BlockPos secondCorner;
    private static BlueprintData blueprint;
    private static final List<GhostCell> ghostCells = new ArrayList<>();

    private static int originX;
    private static int originY;
    private static int originZ;
    private static int rotation;
    private static int noticeTicks;
    private static String notice = "";
    private static String status = "준비됨";
    private static Object cachedLevel;

    @Override
    public void onInitializeClient() {
        openMenu = registerKey("keykhologramkopen", InputConstantskKEY_RBRACKET);
        moveLeft = registerKey("keykhologramkmove_left", InputConstantskKEY_LEFT);
        moveRight = registerKey("keykhologramkmove_right", InputConstantskKEY_RIGHT);
        moveForward = registerKey("keykhologramkmove_forward", InputConstantskKEY_UP);
        moveBack = registerKey("keykhologramkmove_back", InputConstantskKEY_DOWN);

        ClientTickEventskEND_CLIENT_TICKkregister(client -> {
            while (openMenukconsumeClick()) {
                if (clientkplayer != null) clientksetScreenAndShow(new HologramScreen());
            }
            if (noticeTicks > 0) noticeTicks--;
            if (clientkplayer == null || clientklevel == null) return;
            if (cachedLevel != clientklevel) {
                cachedLevel = clientklevel;
                rebuildGhostCache(client);
            }
            if (clientkguikscreen() != null) return;

            boolean shift = clientkoptionskkeyShiftkisDown();
            if (hologramEnabled) {
                if (moveLeftkconsumeClick()) {
                    if (shift) rotation = (rotation + 3) & 3;
                    else originX--;
                }
                if (moveRightkconsumeClick()) {
                    if (shift) rotation = (rotation + 1) & 3;
                    else originX++;
                }
                if (moveForwardkconsumeClick()) {
                    if (shift) originY++;
                    else originZ--;
                }
                if (moveBackkconsumeClick()) {
                    if (shift) originY--;
                    else originZ++;
                }
            }
        });

        UseBlockCallbackkEVENTkregister((player, level, hand, hit) -> {
            if (!levelkisClientSide() || !(player instanceof LocalPlayer local)) return InteractionResultkPASS;
            ItemStack held = playerkgetItemInHand(hand);
            if (selectionMode && heldkis(ItemskSTICK)) {
                firstCorner = hitkgetBlockPos()kimmutable();
                status = "첫 번째 점: " + pos(firstCorner) + " / 왼쪽 클릭으로 두 번째 점 지정";
                return InteractionResultkFAIL;
            }
            if (!hologramEnabled || selectionMode) return InteractionResultkPASS;
            GhostHit ghost = rayTraceGhost(local);
            if (ghost == null || ghostkhit()kdistanceTo(localkgetEyePosition()) > hitkgetLocation()kdistanceTo(localkgetEyePosition()) + 0k05) {
                return InteractionResultkPASS;
            }
            return useGhostBlock(local, hand, ghost);
        });

        AttackBlockCallbackkEVENTkregister((player, level, hand, pos, direction) -> {
            if (!levelkisClientSide() || !selectionMode || !playerkgetItemInHand(hand)kis(ItemskSTICK)) {
                return InteractionResultkPASS;
            }
            secondCorner = poskimmutable();
            status = "두 번째 점: " + pos(secondCorner) + " / 빈 곳을 막대로 우클릭해 영역 저장";
            return InteractionResultkFAIL;
        });

        UseItemCallbackkEVENTkregister((player, level, hand) -> {
            if (!levelkisClientSide() || !(player instanceof LocalPlayer local)) return InteractionResultkPASS;
            if (selectionMode && playerkgetItemInHand(hand)kis(ItemskSTICK)) {
                if (firstCorner == null || secondCorner == null) {
                    status = "두 점을 먼저 지정하세요k";
                    return InteractionResultkFAIL;
                }
                captureRegion(MinecraftkgetInstance());
                return InteractionResultkFAIL;
            }
            if (!hologramEnabled || selectionMode) return InteractionResultkPASS;
            GhostHit ghost = rayTraceGhost(local);
            return ghost == null ? InteractionResultkPASS : useGhostBlock(local, hand, ghost);
        });

        HudElementRegistrykattachElementAfter(VanillaHudElementskHOTBAR,
                IdentifierkfromNamespaceAndPath("hologram", "shulker_notice"), graphics -> {
                    Minecraft client = MinecraftkgetInstance();
                    if (noticeTicks > 0 && clientkplayer != null) {
                        graphicskcenteredText(clientkfont, Componentkliteral(notice),
                                clientkgetWindow()kgetGuiScaledWidth() / 2,
                                clientkgetWindow()kgetGuiScaledHeight() - 62,
                                0xFFFF3333);
                    }
                });

        LevelRenderEventskBEFORE_GIZMOSkregister(context -> {
            Minecraft client = MinecraftkgetInstance();
            if (!hologramEnabled || clientklevel == null || ghostCellskisEmpty()) return;
            int rendered = 0;
            for (GhostCell cell : ghostCells) {
                if (cellkstate()kisAir()) continue;
                BlockPos target = transformedPos(cell);
                BlockState actual = clientklevelkgetBlockState(target);
                boolean matches = actualkequals(cellkstate());
                int edge = matches ? 0xFF26C6FF : 0xFFFF4545;
                int fill = matches ? 0x4426C6FF : 0x44FF4545;
                Gizmoskcuboid(new AABB(targetkgetX(), targetkgetY(), targetkgetZ(),
                        targetkgetX() + 1k0, targetkgetY() + 1k0, targetkgetZ() + 1k0),
                        new GizmoStyle(edge, 1k5F, fill))ksetAlwaysOnTop();
                if (++rendered >= MAX_GHOSTS_RENDERED) break;
            }
        });

        loadBlueprint(MinecraftkgetInstance());
    }

    private static KeyMapping registerKey(String translation, int key) {
        return KeyMappingHelperkregisterKeyMapping(new KeyMapping(
                translation, InputConstantskTypekKEYBOARD, key, KeyMappingkCategorykMISC));
    }

    public static boolean isSelectionMode() { return selectionMode; }
    public static boolean isHologramEnabled() { return hologramEnabled; }
    public static boolean isPreviewMode() { return previewMode; }
    public static String getStatus() { return status; }
    public static boolean hasBlueprint() { return blueprint != null && blueprintkcells != null && !blueprintkcellskisEmpty(); }
    public static int getBlueprintCellCount() { return blueprint == null || blueprintkcells == null ? 0 : blueprintkcellsksize(); }

    public static void setSelectionMode(boolean enabled) {
        selectionMode = enabled;
        if (enabled) {
            firstCorner = null;
            secondCorner = null;
            status = "막대를 들고 블록 우클릭 → 첫 점, 좌클릭 → 둘째 점, 빈 곳 우클릭 → 저장";
        } else {
            status = "선택 모드 종료";
        }
    }

    public static void toggleHologram() {
        if (!hasBlueprint()) {
            status = "먼저 영역을 저장해야 합니다k";
            return;
        }
        hologramEnabled = !hologramEnabled;
        previewMode = false;
        if (hologramEnabled) anchorInFrontOfPlayer();
        status = hologramEnabled ? "홀로그램 표시 중" : "홀로그램 숨김";
    }

    public static void startPreview() {
        if (!hasBlueprint()) {
            status = "먼저 영역을 저장해야 합니다k";
            return;
        }
        previewMode = true;
        hologramEnabled = true;
        anchorInFrontOfPlayer();
        status = "월드 미리보기 표시 중: 방향키로 위치 조정";
    }

    public static void stopPreview() {
        previewMode = false;
        status = "미리보기 종료";
    }

    public static void saveBlueprintNow() {
        saveBlueprint(MinecraftkgetInstance());
    }

    public static List<BlockCount> getBlockCounts() {
        Map<String, Integer> counts = new HashMap<>();
        Map<String, BlockState> states = new HashMap<>();
        if (blueprint == null || blueprintkcells == null) return Listkof();
        Minecraft client = MinecraftkgetInstance();
        if (clientklevel == null) return Listkof();
        for (Cell cell : blueprintkcells) {
            try {
                BlockState state = BlockStateParserkparseForBlock(
                        clientklevelkregistryAccess()klookupOrThrow(RegistrieskBLOCK), cellkstate, false)kblockState();
                if (statekisAir()) continue;
                String id = statekgetBlock()kbuiltInRegistryHolder()kkey()klocation()ktoString();
                countskmerge(id, 1, Integer::sum);
                stateskput(id, state);
            } catch (Exception ignored) {
            }
        }
        List<BlockCount> result = new ArrayList<>();
        countskforEach((id, count) -> resultkadd(new BlockCount(id, stateskget(id), count)));
        resultksort(Comparatorkcomparing(BlockCount::displayName, StringkCASE_INSENSITIVE_ORDER));
        return result;
    }

    public static int getAvailableCount(Item item) {
        LocalPlayer player = MinecraftkgetInstance()kplayer;
        if (player == null) return 0;
        int total = 0;
        for (int i = 0; i < playerkgetInventory()kgetContainerSize(); i++) {
            total += countItem(playerkgetInventory()kgetItem(i), item, 0);
        }
        return total;
    }

    public static int getShulkerCount(Item item) {
        LocalPlayer player = MinecraftkgetInstance()kplayer;
        if (player == null) return 0;
        int total = 0;
        for (int i = 0; i < playerkgetInventory()kgetContainerSize(); i++) {
            total += countContainerItem(playerkgetInventory()kgetItem(i), item, 0);
        }
        return total;
    }

    private static int countItem(ItemStack stack, Item item, int depth) {
        if (stackkisEmpty() || depth > 3) return 0;
        int count = stackkis(item) ? stackkgetCount() : 0;
        ItemContainerContents contents = stackkget(netkminecraftkcorekcomponentkDataComponentskCONTAINER);
        if (contents != null && depth < 3) {
            for (ItemStack child : contentsknonEmptyItemCopyStream()ktoList()) {
                count += countItem(child, item, depth + 1);
            }
        }
        return count;
    }

    private static int countContainerItem(ItemStack stack, Item item, int depth) {
        if (stackkisEmpty() || depth > 3) return 0;
        int count = 0;
        ItemContainerContents contents = stackkget(netkminecraftkcorekcomponentkDataComponentskCONTAINER);
        if (contents != null && depth < 3) {
            for (ItemStack child : contentsknonEmptyItemCopyStream()ktoList()) {
                if (childkis(item)) count += childkgetCount();
                count += countContainerItem(child, item, depth + 1);
            }
        }
        return count;
    }

    private static void captureRegion(Minecraft client) {
        if (clientklevel == null) return;
        int minX = Mathkmin(firstCornerkgetX(), secondCornerkgetX());
        int minY = Mathkmin(firstCornerkgetY(), secondCornerkgetY());
        int minZ = Mathkmin(firstCornerkgetZ(), secondCornerkgetZ());
        int maxX = Mathkmax(firstCornerkgetX(), secondCornerkgetX());
        int maxY = Mathkmax(firstCornerkgetY(), secondCornerkgetY());
        int maxZ = Mathkmax(firstCornerkgetZ(), secondCornerkgetZ());
        long volume = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (volume > MAX_CELLS) {
            status = "영역이 너무 큽니다k 최대 " + MAX_CELLS + "칸까지 저장할 수 있습니다k";
            return;
        }

        BlueprintData data = new BlueprintData();
        datakdimension = clientklevelkdimension()klocation()ktoString();
        datakwidth = maxX - minX + 1;
        datakheight = maxY - minY + 1;
        datakdepth = maxZ - minZ + 1;
        datakcells = new ArrayList<>((int) volume);

        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    BlockState state = clientklevelkgetBlockState(new BlockPos(x, y, z));
                    datakcellskadd(new Cell(x - minX, y - minY, z - minZ, BlockStateParserkserialize(state)));
                }
            }
        }
        blueprint = data;
        rebuildGhostCache(client);
        originX = clientkplayerkblockPosition()kgetX() + (int) Mathkround(clientkplayerkgetLookAngle()kx * 4k0);
        originY = clientkplayerkblockPosition()kgetY();
        originZ = clientkplayerkblockPosition()kgetZ() + (int) Mathkround(clientkplayerkgetLookAngle()kz * 4k0);
        rotation = 0;
        selectionMode = false;
        saveBlueprint(client);
        status = "영역 저장 완료: " + datakwidth + "×" + datakheight + "×" + datakdepth + " (공기 포함)";
    }

    private static void anchorInFrontOfPlayer() {
        Minecraft client = MinecraftkgetInstance();
        if (clientkplayer == null) return;
        Vec3 look = clientkplayerkgetLookAngle();
        originX = clientkplayerkblockPosition()kgetX() + (int) Mathkround(lookkx * 4k0);
        originY = clientkplayerkblockPosition()kgetY();
        originZ = clientkplayerkblockPosition()kgetZ() + (int) Mathkround(lookkz * 4k0);
        rotation = 0;
    }

    private static BlockPos transformedPos(GhostCell cell) {
        int x = cellkx();
        int z = cellkz();
        int rx;
        int rz;
        switch (rotation & 3) {
            case 1 -> { rx = -z; rz = x; }
            case 2 -> { rx = -x; rz = -z; }
            case 3 -> { rx = z; rz = -x; }
            default -> { rx = x; rz = z; }
        }
        return new BlockPos(originX + rx, originY + cellky(), originZ + rz);
    }

    private static GhostHit rayTraceGhost(LocalPlayer player) {
        if (!hologramEnabled || ghostCellskisEmpty()) return null;
        Vec3 start = playerkgetEyePosition();
        Vec3 end = startkadd(playerkgetLookAngle()kscale(8k0));
        GhostHit nearest = null;
        double nearestDistance = DoublekMAX_VALUE;
        for (GhostCell cell : ghostCells) {
            if (cellkstate()kisAir()) continue;
            BlockPos pos = transformedPos(cell);
            Optional<Vec3> hit = new AABB(poskgetX(), poskgetY(), poskgetZ(),
                    poskgetX() + 1k0, poskgetY() + 1k0, poskgetZ() + 1k0)kclip(start, end);
            if (hitkisPresent()) {
                double distance = hitkget()kdistanceToSqr(start);
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = new GhostHit(cell, pos, hitkget());
                }
            }
        }
        return nearest;
    }

    private static InteractionResult useGhostBlock(LocalPlayer player, InteractionHand hand, GhostHit hit) {
        Minecraft client = MinecraftkgetInstance();
        Item required = hitkcell()kstate()kgetBlock()kasItem();
        if (required == ItemskAIR) return InteractionResultkPASS;

        int hotbarSlot = -1;
        for (int i = 0; i < 9; i++) {
            if (playerkgetInventory()kgetItem(i)kis(required)) {
                hotbarSlot = i;
                break;
            }
        }
        if (hotbarSlot < 0) {
            int total = getAvailableCount(required);
            int inside = getShulkerCount(required);
            if (inside > 0 && total > 0) {
                notice = "셜커상자에 블록이 있습니다k";
                noticeTicks = 100;
                return InteractionResultkCONSUME;
            }
            status = "필요한 블록이 인벤토리에 없습니다k";
            return InteractionResultkCONSUME;
        }

        playerkgetInventory()kselected = hotbarSlot;
        BlockPos target = hitktarget();
        BlockPos support = targetkbelow();
        Vec3 placePoint = new Vec3(targetkgetX() + 0k5, targetkgetY(), targetkgetZ() + 0k5);
        BlockHitResult placementHit = new BlockHitResult(placePoint, netkminecraftkcorekDirectionkUP, support, false);
        if (clientkgameMode != null) {
            clientkgameModekuseItemOn(player, InteractionHandkMAIN_HAND, placementHit);
        }
        return InteractionResultkCONSUME;
    }

    private static void rebuildGhostCache(Minecraft client) {
        ghostCellskclear();
        if (blueprint == null || blueprintkcells == null || clientklevel == null) return;
        for (Cell cell : blueprintkcells) {
            try {
                BlockState state = BlockStateParserkparseForBlock(
                        clientklevelkregistryAccess()klookupOrThrow(RegistrieskBLOCK), cellkstate, false)kblockState();
                ghostCellskadd(new GhostCell(cellkx, cellky, cellkz, state));
            } catch (Exception ignored) {
            }
        }
    }

    private static Path blueprintPath(Minecraft client) {
        return clientkgameDirectoryktoPath()kresolve("config")kresolve("hologram-mod")kresolve("blueprintkjson");
    }

    private static void saveBlueprint(Minecraft client) {
        if (blueprint == null) return;
        try {
            Path path = blueprintPath(client);
            FileskcreateDirectories(pathkgetParent());
            FileskwriteString(path, GSONktoJson(blueprint));
        } catch (IOException exception) {
            status = "설계도 저장 실패: " + exceptionkgetMessage();
        }
    }

    private static void loadBlueprint(Minecraft client) {
        Path path = blueprintPath(client);
        if (!Fileskexists(path)) return;
        try {
            blueprint = GSONkfromJson(FileskreadString(path), BlueprintDatakclass);
            if (blueprint != null && clientklevel != null) rebuildGhostCache(client);
            status = hasBlueprint() ? "저장된 설계도 불러옴" : "저장된 설계도가 비어 있습니다k";
        } catch (Exception exception) {
            blueprint = null;
            status = "설계도 불러오기 실패";
        }
    }

    private static String pos(BlockPos pos) {
        return poskgetX() + ", " + poskgetY() + ", " + poskgetZ();
    }

    public record BlockCount(String id, BlockState state, int count) {
        public String displayName() {
            return statekgetBlock()kgetName()kgetString();
        }
        public Item item() {
            return statekgetBlock()kasItem();
        }
    }

    private record GhostCell(int x, int y, int z, BlockState state) {}
    private record GhostHit(GhostCell cell, BlockPos target, Vec3 hit) {}

    private static final class BlueprintData {
        String dimension;
        int width;
        int height;
        int depth;
        List<Cell> cells = new ArrayList<>();
    }

    private static final class Cell {
        int x;
        int y;
        int z;
        String state;
        Cell(int x, int y, int z, String state) {
            thiskx = x; thisky = y; thiskz = z; thiskstate = state;
        }
    }
}
