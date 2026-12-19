package dev.hologram.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.renderer.v1.render.ChunkSectionLayerHelper;
import net.fabricmc.fabric.api.client.renderer.v1.render.FabricOrderedSubmitNodeCollector;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class HologramClient implements ClientModInitializer {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int MAX_CELLS = 50000;
    private static final int MAX_GHOSTS_RENDERED = 3000;

    private static KeyMapping openMenu;
    private static KeyMapping moveLeft;
    private static KeyMapping moveRight;
    private static KeyMapping moveForward;
    private static KeyMapping moveBack;
    private static KeyMapping moveUp;
    private static KeyMapping moveDown;
    private static KeyMapping rotateLeft;
    private static KeyMapping rotateRight;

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
    private static int pendingHotbarSlot = -1;
    private static BlockPos pendingPlacementTarget;
    private static String pendingBlockEntityData;
    private static int pendingBlockEntityTicks;
    private static boolean internalPlacement;
    private static int noticeColor = 0xFFFF3333;

    @Override
    public void onInitializeClient() {
        openMenu = registerKey("key.hologram.open", InputConstants.KEY_RBRACKET);
        moveLeft = registerKey("key.hologram.move_left", InputConstants.KEY_LEFT);
        moveRight = registerKey("key.hologram.move_right", InputConstants.KEY_RIGHT);
        moveForward = registerKey("key.hologram.move_forward", InputConstants.KEY_UP);
        moveBack = registerKey("key.hologram.move_back", InputConstants.KEY_DOWN);
        moveUp = registerKey("key.hologram.move_up", InputConstants.KEY_U);
        moveDown = registerKey("key.hologram.move_down", InputConstants.KEY_J);
        rotateLeft = registerKey("key.hologram.rotate_left", InputConstants.KEY_COMMA);
        rotateRight = registerKey("key.hologram.rotate_right", InputConstants.KEY_PERIOD);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenu.consumeClick()) {
                if (client.player != null) client.setScreenAndShow(new HologramScreen());
            }
            if (noticeTicks > 0) noticeTicks--;
            if (client.player == null || client.level == null) return;

            if (pendingHotbarSlot >= 0) {
                int slot = pendingHotbarSlot;
                BlockPos target = pendingPlacementTarget;
                String savedData = pendingBlockEntityData;
                pendingHotbarSlot = -1;
                pendingPlacementTarget = null;
                pendingBlockEntityData = null;

                client.player.getInventory().setSelectedSlot(slot);
                if (target != null && client.gameMode != null) {
                    BlockPos support = target.below();
                    Vec3 placePoint = new Vec3(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
                    BlockHitResult placementHit = new BlockHitResult(placePoint,
                            net.minecraft.core.Direction.UP, support, false);
                    internalPlacement = true;
                    try {
                        client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, placementHit);
                        if (savedData != null && !savedData.isBlank()) {
                            pendingBlockEntityData = savedData;
                            pendingPlacementTarget = target;
                            pendingBlockEntityTicks = 6;
                        }
                    } catch (RuntimeException exception) {
                        notice = "블록 설치 동작이 거부됐습니다. 월드 상태를 확인해 주세요.";
                        noticeColor = 0xFFFF5555;
                        noticeTicks = 100;
                        status = "블록 설치 중 오류: " + exception.getClass().getSimpleName();
                    } finally {
                        internalPlacement = false;
                    }
                }
            }

            if (pendingBlockEntityTicks > 0 && --pendingBlockEntityTicks == 0) {
                String savedData = pendingBlockEntityData;
                BlockPos target = pendingPlacementTarget;
                pendingBlockEntityData = null;
                pendingPlacementTarget = null;
                if (savedData != null && target != null && client.getConnection() != null) {
                    String command = "data merge block " + target.getX() + " " + target.getY() + " "
                            + target.getZ() + " " + savedData;
                    client.getConnection().sendCommand(command);
                    status = "블록 엔티티 데이터 복원 명령을 전송했습니다. 서버 권한이 없으면 거부됩니다.";
                }
            }

            if (cachedLevel != client.level) {
                cachedLevel = client.level;
                rebuildGhostCache(client);
            }
            if (client.gui.screen() != null) return;

            if (hologramEnabled) {
                boolean shift = client.options.keyShift.isDown();
                if (moveLeft.consumeClick()) {
                    if (shift) rotation = (rotation + 3) & 3;
                    else originX--;
                }
                if (moveRight.consumeClick()) {
                    if (shift) rotation = (rotation + 1) & 3;
                    else originX++;
                }
                if (moveForward.consumeClick()) {
                    if (shift) originY++;
                    else originZ--;
                }
                if (moveBack.consumeClick()) {
                    if (shift) originY--;
                    else originZ++;
                }
                if (moveUp.consumeClick()) originY++;
                if (moveDown.consumeClick()) originY--;
                if (rotateLeft.consumeClick()) rotation = (rotation + 3) & 3;
                if (rotateRight.consumeClick()) rotation = (rotation + 1) & 3;
            }
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!level.isClientSide() || !(player instanceof LocalPlayer local)) return InteractionResult.PASS;
            if (internalPlacement) return InteractionResult.PASS;
            ItemStack held = player.getItemInHand(hand);
            if (selectionMode && held.is(Items.STICK)) {
                if (firstCorner == null) {
                    firstCorner = hit.getBlockPos().immutable();
                    status = "첫 번째 점: " + pos(firstCorner) + " / 왼쪽 클릭으로 두 번째 점 지정";
                    notice = "첫 번째 지점 지정됨";
                    noticeColor = 0xFF55FF66;
                    noticeTicks = 80;
                } else {
                    notice = "첫 번째 지점은 이미 지정됐어요. 두 번째는 좌클릭하세요.";
                    noticeColor = 0xFF55FF66;
                    noticeTicks = 80;
                }
                return InteractionResult.FAIL;
            }
            if (!hologramEnabled || selectionMode) return InteractionResult.PASS;
            GhostHit ghost = rayTraceGhost(local);
            if (ghost == null || ghost.hit().distanceTo(local.getEyePosition()) > hit.getLocation().distanceTo(local.getEyePosition()) + 0.05) {
                return InteractionResult.PASS;
            }
            return scheduleGhostPlacement(local, ghost);
        });

        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
            if (!level.isClientSide() || !selectionMode || !player.getItemInHand(hand).is(Items.STICK)) {
                return InteractionResult.PASS;
            }
            if (firstCorner == null) {
                notice = "먼저 막대로 첫 번째 지점을 우클릭하세요.";
                noticeColor = 0xFFFF5555;
                noticeTicks = 80;
                status = notice;
                return InteractionResult.FAIL;
            }
            secondCorner = pos.immutable();
            status = "두 번째 점: " + pos(secondCorner) + " / 빈 곳을 막대로 우클릭해 영역 저장";
            notice = "두 번째 지점 지정됨";
            noticeColor = 0xFF4C83FF;
            noticeTicks = 80;
            return InteractionResult.FAIL;
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (!level.isClientSide() || !(player instanceof LocalPlayer local)) return InteractionResult.PASS;
            if (internalPlacement) return InteractionResult.PASS;
            if (selectionMode && player.getItemInHand(hand).is(Items.STICK)) {
                if (firstCorner == null || secondCorner == null) {
                    status = "두 점을 먼저 지정하세요.";
                    return InteractionResult.FAIL;
                }
                captureRegion(Minecraft.getInstance());
                return InteractionResult.FAIL;
            }
            if (!hologramEnabled || selectionMode) return InteractionResult.PASS;
            GhostHit ghost = rayTraceGhost(local);
            return ghost == null ? InteractionResult.PASS : scheduleGhostPlacement(local, ghost);
        });

        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("hologram", "shulker_notice"), graphics -> {
                    Minecraft client = Minecraft.getInstance();
                    if (client.player == null) return;
                    int centerX = client.getWindow().getGuiScaledWidth() / 2;
                    int bottomY = client.getWindow().getGuiScaledHeight();
                    if (selectionMode) {
                        if (firstCorner != null) {
                            graphics.centeredText(client.font,
                                    Component.literal("첫 번째 지정: " + pos(firstCorner)),
                                    centerX, bottomY - 106, 0xFF55FF66);
                        }
                        if (secondCorner != null) {
                            graphics.centeredText(client.font,
                                    Component.literal("두 번째 지정: " + pos(secondCorner)),
                                    centerX, bottomY - 91, 0xFF4C83FF);
                        }
                    }
                    if (noticeTicks > 0) {
                        graphics.centeredText(client.font, Component.literal(notice),
                                centerX, bottomY - 62, noticeColor);
                    }
                });

        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            Minecraft client = Minecraft.getInstance();
            if (!hologramEnabled || client.level == null || ghostCells.isEmpty()) return;
            FabricOrderedSubmitNodeCollector collector =
                    (FabricOrderedSubmitNodeCollector) context.submitNodeCollector();
            var poseStack = context.poseStack();
            Vec3 camera = client.gameRenderer.mainCamera().position();
            int rendered = 0;
            for (GhostCell cell : ghostCells) {
                BlockPos target = transformedPos(cell);
                BlockState expected = transformedState(cell);
                if (expected.isAir() || expected.getRenderShape() != RenderShape.MODEL) continue;
                List<BlockStateModelPart> parts = new ArrayList<>();
                client.getModelManager().getBlockStateModelSet().get(expected)
                        .collectParts(RandomSource.create(expected.getSeed(target)), parts);
                if (!parts.isEmpty()) {
                    boolean matches = client.level.getBlockState(target).equals(expected);
                    int outline = matches ? 0xFF26C6FF : 0xFFFF4545;
                    poseStack.pushPose();
                    poseStack.translate(target.getX() - camera.x, target.getY() - camera.y,
                            target.getZ() - camera.z);
                    collector.submitBlockModel(poseStack,
                            ChunkSectionLayerHelper::getMovingBlockRenderType,
                            true, parts, null, new int[0], 0x00F000F0, 0, outline);
                    poseStack.popPose();
                }
                if (++rendered >= MAX_GHOSTS_RENDERED) break;
            }
        });

        // Air cells and non-model blocks stay visible as lightweight boxes.
        LevelRenderEvents.BEFORE_GIZMOS.register(context -> {
            Minecraft client = Minecraft.getInstance();
            if (client.level == null) return;
            if (selectionMode && firstCorner != null) {
                Gizmos.cuboid(new AABB(firstCorner.getX(), firstCorner.getY(), firstCorner.getZ(),
                        firstCorner.getX() + 1.0, firstCorner.getY() + 1.0, firstCorner.getZ() + 1.0),
                        new GizmoStyle(0xFF38FF70, 2.0F, 0x5538FF70)).setAlwaysOnTop();
            }
            if (selectionMode && secondCorner != null) {
                Gizmos.cuboid(new AABB(secondCorner.getX(), secondCorner.getY(), secondCorner.getZ(),
                        secondCorner.getX() + 1.0, secondCorner.getY() + 1.0, secondCorner.getZ() + 1.0),
                        new GizmoStyle(0xFF153FBD, 2.5F, 0x88305ACB)).setAlwaysOnTop();
            }
            if (!hologramEnabled || ghostCells.isEmpty()) return;
            int rendered = 0;
            for (GhostCell cell : ghostCells) {
                if (!cell.state().isAir() && cell.state().getRenderShape() == RenderShape.MODEL) continue;
                BlockPos target = transformedPos(cell);
                BlockState expected = transformedState(cell);
                boolean matches = client.level.getBlockState(target).equals(expected);
                int edge = matches ? 0xFF26C6FF : 0xFFFF4545;
                int fill = matches ? 0x1426C6FF : 0x44FF4545;
                Gizmos.cuboid(new AABB(target.getX(), target.getY(), target.getZ(),
                        target.getX() + 1.0, target.getY() + 1.0, target.getZ() + 1.0),
                        new GizmoStyle(edge, 1.5F, fill)).setAlwaysOnTop();
                if (++rendered >= MAX_GHOSTS_RENDERED) break;
            }
        });

        loadBlueprint(Minecraft.getInstance());
    }

    private static KeyMapping registerKey(String translation, int key) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(
                translation, InputConstants.Type.KEYBOARD, key, KeyMapping.Category.MISC));
    }

    public static boolean isSelectionMode() { return selectionMode; }
    public static boolean isHologramEnabled() { return hologramEnabled; }
    public static boolean isPreviewMode() { return previewMode; }
    public static String getStatus() { return status; }
    public static boolean hasBlueprint() { return blueprint != null && blueprint.cells != null && !blueprint.cells.isEmpty(); }
    public static int getBlueprintCellCount() { return blueprint == null || blueprint.cells == null ? 0 : blueprint.cells.size(); }

    public static void setSelectionMode(boolean enabled) {
        selectionMode = enabled;
        if (enabled) {
            firstCorner = null;
            secondCorner = null;
            status = "막대를 들고 블록 우클릭 → 첫 점, 좌클릭 → 둘째 점, 빈 곳 우클릭 → 저장";
        } else {
            firstCorner = null;
            secondCorner = null;
            status = "선택 모드 종료";
        }
    }

    public static void toggleHologram() {
        if (!hasBlueprint()) {
            status = "먼저 영역을 저장해야 합니다.";
            return;
        }
        hologramEnabled = !hologramEnabled;
        previewMode = false;
        if (hologramEnabled) anchorInFrontOfPlayer();
        status = hologramEnabled ? "홀로그램 표시 중" : "홀로그램 숨김";
    }

    public static void startPreview() {
        if (!hasBlueprint()) {
            status = "먼저 영역을 저장해야 합니다.";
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
        saveBlueprint(Minecraft.getInstance());
    }

    public static List<BlockCount> getBlockCounts() {
        Map<String, Integer> counts = new HashMap<>();
        Map<String, BlockState> states = new HashMap<>();
        if (blueprint == null || blueprint.cells == null) return List.of();
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return List.of();
        for (Cell cell : blueprint.cells) {
            try {
                BlockState state = BlockStateParser.parseForBlock(
                        client.level.registryAccess().lookupOrThrow(Registries.BLOCK), cell.state, false).blockState();
                if (state.isAir()) continue;
                String id = state.getBlock().builtInRegistryHolder().key().identifier().toString();
                counts.merge(id, 1, Integer::sum);
                states.put(id, state);
            } catch (Exception ignored) {
            }
        }
        List<BlockCount> result = new ArrayList<>();
        counts.forEach((id, count) -> result.add(new BlockCount(id, states.get(id), count)));
        result.sort(Comparator.comparing(BlockCount::displayName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    public static int getAvailableCount(Item item) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return 0;
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            total += countItem(player.getInventory().getItem(i), item, 0);
        }
        return total;
    }

    public static int getShulkerCount(Item item) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return 0;
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            total += countContainerItem(player.getInventory().getItem(i), item, 0);
        }
        return total;
    }

    private static int countItem(ItemStack stack, Item item, int depth) {
        if (stack.isEmpty() || depth > 3) return 0;
        int count = stack.is(item) ? stack.getCount() : 0;
        ItemContainerContents contents = stack.get(net.minecraft.core.component.DataComponents.CONTAINER);
        if (contents != null && depth < 3) {
            for (ItemStack child : contents.nonEmptyItemCopyStream().toList()) {
                count += countItem(child, item, depth + 1);
            }
        }
        return count;
    }

    private static int countContainerItem(ItemStack stack, Item item, int depth) {
        if (stack.isEmpty() || depth > 3) return 0;
        int count = 0;
        ItemContainerContents contents = stack.get(net.minecraft.core.component.DataComponents.CONTAINER);
        if (contents != null && depth < 3) {
            for (ItemStack child : contents.nonEmptyItemCopyStream().toList()) {
                if (child.is(item)) count += child.getCount();
                count += countContainerItem(child, item, depth + 1);
            }
        }
        return count;
    }

    private static void captureRegion(Minecraft client) {
        if (client.level == null) return;
        int minX = Math.min(firstCorner.getX(), secondCorner.getX());
        int minY = Math.min(firstCorner.getY(), secondCorner.getY());
        int minZ = Math.min(firstCorner.getZ(), secondCorner.getZ());
        int maxX = Math.max(firstCorner.getX(), secondCorner.getX());
        int maxY = Math.max(firstCorner.getY(), secondCorner.getY());
        int maxZ = Math.max(firstCorner.getZ(), secondCorner.getZ());
        long volume = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (volume > MAX_CELLS) {
            status = "영역이 너무 큽니다. 최대 " + MAX_CELLS + "칸까지 저장할 수 있습니다.";
            return;
        }

        BlueprintData data = new BlueprintData();
        data.dimension = client.level.dimension().identifier().toString();
        data.width = maxX - minX + 1;
        data.height = maxY - minY + 1;
        data.depth = maxZ - minZ + 1;
        data.cells = new ArrayList<>((int) volume);

        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    BlockPos worldPos = new BlockPos(x, y, z);
                    BlockState state = client.level.getBlockState(worldPos);
                    BlockEntity blockEntity = client.level.getBlockEntity(worldPos);
                    String blockEntityData = blockEntity == null ? null
                            : blockEntity.saveWithFullMetadata(client.level.registryAccess()).toString();
                    data.cells.add(new Cell(x - minX, y - minY, z - minZ,
                            BlockStateParser.serialize(state), blockEntityData));
                }
            }
        }
        blueprint = data;
        rebuildGhostCache(client);
        originX = client.player.blockPosition().getX() + (int) Math.round(client.player.getLookAngle().x * 4.0);
        originY = client.player.blockPosition().getY();
        originZ = client.player.blockPosition().getZ() + (int) Math.round(client.player.getLookAngle().z * 4.0);
        rotation = 0;
        selectionMode = false;
        saveBlueprint(client);
        firstCorner = null;
        secondCorner = null;
        status = "영역 저장 완료: " + data.width + "×" + data.height + "×" + data.depth + " (공기 포함)";
    }

    private static void anchorInFrontOfPlayer() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        Vec3 look = client.player.getLookAngle();
        originX = client.player.blockPosition().getX() + (int) Math.round(look.x * 4.0);
        originY = client.player.blockPosition().getY();
        originZ = client.player.blockPosition().getZ() + (int) Math.round(look.z * 4.0);
        rotation = 0;
    }

    private static BlockPos transformedPos(GhostCell cell) {
        int x = cell.x();
        int z = cell.z();
        int rx;
        int rz;
        switch (rotation & 3) {
            case 1 -> { rx = -z; rz = x; }
            case 2 -> { rx = -x; rz = -z; }
            case 3 -> { rx = z; rz = -x; }
            default -> { rx = x; rz = z; }
        }
        return new BlockPos(originX + rx, originY + cell.y(), originZ + rz);
    }

    private static BlockState transformedState(GhostCell cell) {
        return switch (rotation & 3) {
            case 1 -> cell.state().rotate(Rotation.CLOCKWISE_90);
            case 2 -> cell.state().rotate(Rotation.CLOCKWISE_180);
            case 3 -> cell.state().rotate(Rotation.COUNTERCLOCKWISE_90);
            default -> cell.state();
        };
    }

    private static GhostHit rayTraceGhost(LocalPlayer player) {
        if (!hologramEnabled || ghostCells.isEmpty()) return null;
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().scale(8.0));
        GhostHit nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (GhostCell cell : ghostCells) {
            if (cell.state().isAir()) continue;
            BlockPos pos = transformedPos(cell);
            Optional<Vec3> hit = new AABB(pos.getX(), pos.getY(), pos.getZ(),
                    pos.getX() + 1.0, pos.getY() + 1.0, pos.getZ() + 1.0).clip(start, end);
            if (hit.isPresent()) {
                double distance = hit.get().distanceToSqr(start);
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = new GhostHit(cell, pos, hit.get());
                }
            }
        }
        return nearest;
    }

    private static InteractionResult scheduleGhostPlacement(LocalPlayer player, GhostHit hit) {
        Item required = hit.cell().state().getBlock().asItem();
        if (required == Items.AIR) return InteractionResult.PASS;
        if (pendingHotbarSlot >= 0) return InteractionResult.CONSUME;

        int hotbarSlot = -1;
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(required)) {
                hotbarSlot = i;
                break;
            }
        }
        if (hotbarSlot < 0) {
            int total = getAvailableCount(required);
            int inside = getShulkerCount(required);
            if (inside > 0 && total > 0) {
                notice = "필요한 블록이 셜커 상자 안에 있습니다.";
                noticeColor = 0xFFFF5555;
                noticeTicks = 100;
                status = "셜커 상자 안의 블록은 직접 꺼내야 합니다.";
            } else if (total > 0) {
                notice = "필요한 블록을 핫바에 놓아 주세요.";
                noticeColor = 0xFFFF5555;
                noticeTicks = 100;
                status = "블록이 인벤토리에 있지만 핫바에는 없습니다.";
            } else {
                notice = "필요한 블록이 인벤토리에 없습니다.";
                noticeColor = 0xFFFF5555;
                noticeTicks = 100;
                status = notice;
            }
            return InteractionResult.CONSUME;
        }

        // Defer inventory mutation and useItemOn until END_CLIENT_TICK.
        // This avoids calling the interaction manager recursively from Fabric's click callback.
        pendingHotbarSlot = hotbarSlot;
        pendingPlacementTarget = hit.target();
        pendingBlockEntityData = hit.cell().blockEntityData();
        notice = "필요한 블록 선택 및 설치를 시도합니다.";
        noticeColor = 0xFFFFDD55;
        noticeTicks = 80;
        status = "핫바 선택과 설치는 다음 게임 틱에서 처리합니다.";
        return InteractionResult.CONSUME;
    }

    private static void rebuildGhostCache(Minecraft client) {
        ghostCells.clear();
        if (blueprint == null || blueprint.cells == null || client.level == null) return;
        for (Cell cell : blueprint.cells) {
            try {
                BlockState state = BlockStateParser.parseForBlock(
                        client.level.registryAccess().lookupOrThrow(Registries.BLOCK), cell.state, false).blockState();
                ghostCells.add(new GhostCell(cell.x, cell.y, cell.z, state, cell.blockEntityData));
            } catch (Exception ignored) {
            }
        }
    }

    private static Path blueprintPath(Minecraft client) {
        return client.gameDirectory.toPath().resolve("config").resolve("hologram-mod").resolve("blueprint.json");
    }

    private static void saveBlueprint(Minecraft client) {
        if (blueprint == null) return;
        try {
            Path path = blueprintPath(client);
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(blueprint));
        } catch (IOException exception) {
            status = "설계도 저장 실패: " + exception.getMessage();
        }
    }

    private static void loadBlueprint(Minecraft client) {
        Path path = blueprintPath(client);
        if (!Files.exists(path)) return;
        try {
            blueprint = GSON.fromJson(Files.readString(path), BlueprintData.class);
            if (blueprint != null && client.level != null) rebuildGhostCache(client);
            status = hasBlueprint() ? "저장된 설계도 불러옴" : "저장된 설계도가 비어 있습니다.";
        } catch (Exception exception) {
            blueprint = null;
            status = "설계도 불러오기 실패";
        }
    }

    private static String pos(BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    public record BlockCount(String id, BlockState state, int count) {
        public String displayName() {
            return state.getBlock().getName().getString();
        }
        public Item item() {
            return state.getBlock().asItem();
        }
    }

    private record GhostCell(int x, int y, int z, BlockState state, String blockEntityData) {}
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
        String blockEntityData;
        Cell(int x, int y, int z, String state, String blockEntityData) {
            this.x = x; this.y = y; this.z = z; this.state = state;
            this.blockEntityData = blockEntityData;
        }
    }
}
