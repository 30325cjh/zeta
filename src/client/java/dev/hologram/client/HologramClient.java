package dev.hologram.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents;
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
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class HologramClient implements ClientModInitializer {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int MAX_GHOSTS_RENDERED = 10000;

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
    // -1 shows every floor; 0..8 show one floor from the blueprint's lowest Y upward.
    private static int selectedLayer = -1;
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
    private static BlockPos pendingBlockEntityTarget;
    private static BlockHitResult pendingPlacementHit;
    private static Item pendingPickupItem;
    private static int pendingPickupTicks;
    private static int pendingPickupAttempts;
    private static String pendingPlacementNbt;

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
        ClientHotbarScrollEvents.ALLOW.register((inventory, currentSlot, newSlot, xOffset, yOffset) -> {
            Minecraft client = Minecraft.getInstance();
            if (hologramEnabled && client.player != null && (GLFW.glfwGetKey(client.getWindow().handle(), GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS
                    || GLFW.glfwGetKey(client.getWindow().handle(), GLFW.GLFW_KEY_RIGHT_ALT) == GLFW.GLFW_PRESS)
                    && yOffset != 0.0) {
                int steps = Math.max(1, Math.min(10, (int) Math.ceil(Math.abs(yOffset))));
                scrollFloor(yOffset > 0.0 ? 1 : -1, steps);
                return false;
            }
            return true;
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenu.consumeClick()) {
                if (client.player != null) client.setScreenAndShow(new HologramScreen());
            }
            if (noticeTicks > 0) noticeTicks--;
            if (client.player == null || client.level == null) return;

            if (pendingPickupItem != null) {
                pendingPickupTicks--;
                int pickedSlot = findHotbarSlot(client.player, pendingPickupItem);
                if (pickedSlot >= 0) {
                    client.player.getInventory().setSelectedSlot(pickedSlot);
                    pendingPickupItem = null;
                    pendingPickupTicks = 0;
                    pendingPickupAttempts = 0;
                    if (pendingPlacementHit != null && client.gameMode != null) {
                        performScheduledPlacement(client, pendingPlacementHit, pendingPlacementNbt);
                        pendingPlacementHit = null;
                        pendingPlacementNbt = null;
                    }
                } else if (pendingPickupTicks <= 0) {
                    pendingPickupItem = null;
                    pendingPlacementHit = null;
                    pendingPlacementNbt = null;
                    if (pendingPickupAttempts > 0) {
                        notice = "서버에서 필요한 블록을 핫바로 가져오지 못했습니다.";
                        noticeColor = 0xFFFF5555;
                        noticeTicks = 100;
                        status = notice;
                        pendingPickupAttempts = 0;
                    }
                }
            }

            if (pendingBlockEntityTicks > 0 && --pendingBlockEntityTicks == 0) {
                String savedData = pendingBlockEntityData;
                BlockPos target = pendingBlockEntityTarget;
                pendingBlockEntityData = null;
                pendingBlockEntityTarget = null;
                if (savedData != null && target != null && client.getConnection() != null) {
                    String command = "data merge block " + target.getX() + " " + target.getY() + " "
                            + target.getZ() + " " + savedData;
                    client.getConnection().sendCommand(command);
                    status = "블록 데이터 복원 명령을 전송했습니다. 서버 권한이 없으면 거부됩니다.";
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
                    if (hologramEnabled) {
                        int totalLayers = blueprint == null ? 0 : blueprint.height;
                        String floorText = selectedLayer < 0
                                ? "층 보기: 전체 (" + totalLayers + "층) · Alt+휠: 층 전환"
                                : "층 보기: " + (selectedLayer + 1) + " / " + totalLayers + "층 · Alt+휠";
                        graphics.centeredText(client.font, Component.literal(floorText),
                                centerX, bottomY - 122, 0xFF80D8FF);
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
            Map<BlockPos, BlockState> expectedStates = expectedGhostStates();
            int rendered = 0;
            for (GhostCell cell : ghostCells) {
                if (!isVisibleLayer(cell)) continue;
                BlockPos target = transformedPos(cell);
                BlockState expected = transformedState(cell);
                if (expected.isAir() || expected.getRenderShape() != RenderShape.MODEL) continue;
                List<BlockStateModelPart> rawParts = new ArrayList<>();
                client.getModelManager().getBlockStateModelSet().get(expected)
                        .collectParts(RandomSource.create(expected.getSeed(target)), rawParts);
                if (!rawParts.isEmpty()) {
                    List<BlockStateModelPart> parts = makeTranslucentAndCullInternalFaces(
                            rawParts, expected, target, expectedStates, client);
                    poseStack.pushPose();
                    poseStack.translate(target.getX() - camera.x, target.getY() - camera.y,
                            target.getZ() - camera.z);
                    collector.submitBlockModel(poseStack,
                            ChunkSectionLayerHelper::getMovingBlockRenderType,
                            true, parts, null, new int[]{0x99FFFFFF}, 0x00F000F0, 0, 0x00000000);
                    poseStack.popPose();
                }
                if (++rendered >= MAX_GHOSTS_RENDERED) break;
            }
        });

        // Draw only exposed faces and merged outer edges. Air placeholders are deliberately omitted.
        LevelRenderEvents.BEFORE_GIZMOS.register(context -> {
            Minecraft client = Minecraft.getInstance();
            if (client.level == null) return;
            if (selectionMode && firstCorner != null) {
                Gizmos.cuboid(new AABB(firstCorner.getX(), firstCorner.getY(), firstCorner.getZ(),
                        firstCorner.getX() + 1.0, firstCorner.getY() + 1.0, firstCorner.getZ() + 1.0),
                        new GizmoStyle(0xFF38FF70, 1.5F, 0x1838FF70)).setAlwaysOnTop();
            }
            if (selectionMode && secondCorner != null) {
                Gizmos.cuboid(new AABB(secondCorner.getX(), secondCorner.getY(), secondCorner.getZ(),
                        secondCorner.getX() + 1.0, secondCorner.getY() + 1.0, secondCorner.getZ() + 1.0),
                        new GizmoStyle(0xFF153FBD, 1.5F, 0x182F5ACB)).setAlwaysOnTop();
            }
            if (!hologramEnabled || ghostCells.isEmpty()) return;
            drawExposedHologramFacesAndEdges(client, expectedGhostStates());
        });

        loadBlueprint(Minecraft.getInstance());
    }

    private static Map<BlockPos, BlockState> expectedGhostStates() {
        Map<BlockPos, BlockState> states = new HashMap<>();
        for (GhostCell cell : ghostCells) {
            if (!isVisibleLayer(cell)) continue;
            BlockState state = transformedState(cell);
            if (!state.isAir()) states.put(transformedPos(cell), state);
        }
        return states;
    }

    private static boolean isVisibleLayer(GhostCell cell) {
        return selectedLayer < 0 || cell.y() == selectedLayer;
    }

    private static void scrollFloor(int direction, int steps) {
        if (blueprint == null || blueprint.height <= 0) return;
        int highestLayer = blueprint.height - 1;
        for (int i = 0; i < steps; i++) {
            if (selectedLayer < 0) {
                selectedLayer = direction > 0 ? 0 : highestLayer;
            } else if (direction > 0) {
                selectedLayer = selectedLayer >= highestLayer ? -1 : selectedLayer + 1;
            } else {
                selectedLayer = selectedLayer <= 0 ? -1 : selectedLayer - 1;
            }
        }
        notice = selectedLayer < 0 ? "홀로그램 전체 층 표시 중"
                : "홀로그램 " + (selectedLayer + 1) + "층 표시 중";
        noticeColor = 0xFF80D8FF;
        noticeTicks = 70;
        status = notice;
    }

    private static boolean isSharedFullFace(Minecraft client, BlockPos pos, BlockState state,
                                            Direction face, Map<BlockPos, BlockState> expectedStates) {
        BlockPos neighborPos = pos.relative(face);
        BlockState neighbor = expectedStates.get(neighborPos);
        return neighbor != null
                && state.isFaceSturdy(client.level, pos, face)
                && neighbor.isFaceSturdy(client.level, neighborPos, face.getOpposite());
    }

    private static List<BlockStateModelPart> makeTranslucentAndCullInternalFaces(
            List<BlockStateModelPart> sourceParts, BlockState state, BlockPos pos,
            Map<BlockPos, BlockState> expectedStates, Minecraft client) {
        List<BlockStateModelPart> result = new ArrayList<>(sourceParts.size());
        for (BlockStateModelPart source : sourceParts) {
            result.add(new BlockStateModelPart() {
                @Override
                public List<BakedQuad> getQuads(Direction face) {
                    if (face != null && isSharedFullFace(client, pos, state, face, expectedStates)) {
                        return List.of();
                    }
                    List<BakedQuad> sourceQuads = source.getQuads(face);
                    if (sourceQuads.isEmpty()) return sourceQuads;
                    List<BakedQuad> translucentQuads = new ArrayList<>(sourceQuads.size());
                    for (BakedQuad quad : sourceQuads) {
                        BakedQuad.MaterialInfo info = quad.materialInfo();
                        BakedQuad.MaterialInfo translucentInfo = new BakedQuad.MaterialInfo(
                                info.sprite(), ChunkSectionLayer.TRANSLUCENT, info.itemRenderType(),
                                info.itemGlintRenderType(), info.itemGlintSpecialRenderType(),
                                0, info.shadeDirectionOverride(), info.lightEmission());
                        translucentQuads.add(new BakedQuad(
                                quad.position0(), quad.position1(), quad.position2(), quad.position3(),
                                quad.packedUV0(), quad.packedUV1(), quad.packedUV2(), quad.packedUV3(),
                                quad.direction(), translucentInfo));
                    }
                    return translucentQuads;
                }

                @Override
                public boolean useAmbientOcclusion() {
                    return false;
                }

                @Override
                public Material.Baked particleMaterial() {
                    return source.particleMaterial();
                }

                @Override
                public int materialFlags() {
                    return source.materialFlags() | BakedQuad.FLAG_TRANSLUCENT;
                }
            });
        }
        return result;
    }

    private record HologramEdge(BlockPos start, int axis) {}

    private static HologramEdge edgeKey(Vec3 a, Vec3 b) {
        int ax = (int) Math.round(a.x);
        int ay = (int) Math.round(a.y);
        int az = (int) Math.round(a.z);
        int bx = (int) Math.round(b.x);
        int by = (int) Math.round(b.y);
        int bz = (int) Math.round(b.z);
        int axis = ax != bx ? 0 : ay != by ? 1 : 2;
        return new HologramEdge(new BlockPos(Math.min(ax, bx), Math.min(ay, by), Math.min(az, bz)), axis);
    }

    private static Vec3 edgeStart(HologramEdge edge) {
        return new Vec3(edge.start().getX(), edge.start().getY(), edge.start().getZ());
    }

    private static Vec3 edgeEnd(HologramEdge edge) {
        Vec3 start = edgeStart(edge);
        return switch (edge.axis()) {
            case 0 -> start.add(1.0, 0.0, 0.0);
            case 1 -> start.add(0.0, 1.0, 0.0);
            default -> start.add(0.0, 0.0, 1.0);
        };
    }

    private static void addFaceEdges(Map<HologramEdge, EnumSet<Direction>> edgeFaces,
                                     Map<HologramEdge, Integer> edgeColors,
                                     Vec3[] corners, Direction face, int color) {
        for (int i = 0; i < 4; i++) {
            Vec3 a = corners[i];
            Vec3 b = corners[(i + 1) & 3];
            HologramEdge edge = edgeKey(a, b);
            edgeFaces.computeIfAbsent(edge, ignored -> EnumSet.noneOf(Direction.class)).add(face);
            if (color == 0xFFFF5555) edgeColors.put(edge, color);
            else edgeColors.putIfAbsent(edge, color);
        }
    }

    private static Vec3[] faceCorners(BlockPos pos, Direction face) {
        double x = pos.getX();
        double y = pos.getY();
        double z = pos.getZ();
        return switch (face) {
            case DOWN -> new Vec3[]{new Vec3(x,y,z), new Vec3(x+1,y,z),
                    new Vec3(x+1,y,z+1), new Vec3(x,y,z+1)};
            case UP -> new Vec3[]{new Vec3(x,y+1,z), new Vec3(x+1,y+1,z),
                    new Vec3(x+1,y+1,z+1), new Vec3(x,y+1,z+1)};
            case NORTH -> new Vec3[]{new Vec3(x,y,z), new Vec3(x+1,y,z),
                    new Vec3(x+1,y+1,z), new Vec3(x,y+1,z)};
            case SOUTH -> new Vec3[]{new Vec3(x,y,z+1), new Vec3(x+1,y,z+1),
                    new Vec3(x+1,y+1,z+1), new Vec3(x,y+1,z+1)};
            case WEST -> new Vec3[]{new Vec3(x,y,z), new Vec3(x,y,z+1),
                    new Vec3(x,y+1,z+1), new Vec3(x,y+1,z)};
            case EAST -> new Vec3[]{new Vec3(x+1,y,z), new Vec3(x+1,y,z+1),
                    new Vec3(x+1,y+1,z+1), new Vec3(x+1,y+1,z)};
        };
    }

    private static void drawExposedHologramFacesAndEdges(Minecraft client,
                                                          Map<BlockPos, BlockState> expectedStates) {
        Map<HologramEdge, EnumSet<Direction>> edgeFaces = new HashMap<>();
        Map<HologramEdge, Integer> edgeColors = new HashMap<>();
        for (Map.Entry<BlockPos, BlockState> entry : expectedStates.entrySet()) {
            BlockPos pos = entry.getKey();
            BlockState state = entry.getValue();
            boolean matches = client.level.getBlockState(pos).equals(state);
            int lineColor = matches ? 0xBB26C6FF : 0xFFFF5555;
            int fillColor = matches ? 0x3026C6FF : 0x38FF4545;
            for (Direction face : Direction.values()) {
                if (isSharedFullFace(client, pos, state, face, expectedStates)) continue;
                Vec3[] corners = faceCorners(pos, face);
                if (state.getRenderShape() != RenderShape.MODEL) {
                    Gizmos.rect(new Vec3(pos.getX(), pos.getY(), pos.getZ()),
                            new Vec3(pos.getX() + 1.0, pos.getY() + 1.0, pos.getZ() + 1.0),
                            face, new GizmoStyle(0x00000000, 0.0F, fillColor)).setAlwaysOnTop();
                }
                addFaceEdges(edgeFaces, edgeColors, corners, face, lineColor);
            }
        }
        for (Map.Entry<HologramEdge, EnumSet<Direction>> entry : edgeFaces.entrySet()) {
            // Two coplanar face patches share a seam, not a real outside corner.
            if (entry.getValue().size() < 2) continue;
            HologramEdge edge = entry.getKey();
            Gizmos.line(edgeStart(edge), edgeEnd(edge),
                    edgeColors.getOrDefault(edge, 0xBB26C6FF), 1.25F).setAlwaysOnTop();
        }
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
        selectedLayer = -1;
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

    /**
     * Estimates base materials for common vanilla building recipes.
     * Minecraft 26.4 exposes recipe display data rather than the old ingredient API,
     * so this deliberately handles common deterministic recipes and leaves unknown
     * recipes as-is instead of guessing.
     */
    public static List<RawMaterialCount> getRawMaterialCounts() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return List.of();
        Map<Item, Long> totals = new HashMap<>();
        for (BlockCount block : getBlockCounts()) {
            expandRawMaterial(block.item(), block.count(), totals, new HashSet<>(), 0, client);
        }
        List<RawMaterialCount> result = new ArrayList<>();
        totals.forEach((item, count) -> result.add(new RawMaterialCount(item, count)));
        result.sort(Comparator.comparing(RawMaterialCount::displayName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    private static void expandRawMaterial(Item item, long amount, Map<Item, Long> totals,
            Set<Item> recursion, int depth, Minecraft client) {
        if (amount <= 0) return;
        if (depth >= 12 || !recursion.add(item)) {
            totals.merge(item, amount, Long::sum);
            return;
        }
        String id = item.builtInRegistryHolder().key().identifier().toString();
        String namespace = id.substring(0, id.indexOf(':') + 1);
        String path = id.substring(id.indexOf(':') + 1);
        String plankId = null;
        int inputPerCraft = 0;
        int outputPerCraft = 1;
        List<RawIngredient> ingredients = new ArrayList<>();

        if (path.endsWith("_planks")) {
            String wood = path.substring(0, path.length() - "_planks".length());
            String source = wood.equals("crimson") || wood.equals("warped") ? wood + "_stem" : wood + "_log";
            Item raw = resolveBlockItem(namespace + source, client);
            if (raw != null && raw != Items.AIR) {
                ingredients.add(new RawIngredient(raw, 1));
                inputPerCraft = 1;
                outputPerCraft = 4;
            }
        } else if (item == Items.STICK) {
            ingredients.add(new RawIngredient(Items.OAK_PLANKS, 2));
            inputPerCraft = 2;
            outputPerCraft = 4;
        } else {
            String suffix = null;
            if (path.endsWith("_stairs")) suffix = "_stairs";
            else if (path.endsWith("_slab")) suffix = "_slab";
            else if (path.endsWith("_door")) suffix = "_door";
            else if (path.endsWith("_trapdoor")) suffix = "_trapdoor";
            else if (path.endsWith("_button")) suffix = "_button";
            else if (path.endsWith("_pressure_plate")) suffix = "_pressure_plate";
            else if (path.endsWith("_fence_gate")) suffix = "_fence_gate";
            else if (path.endsWith("_fence")) suffix = "_fence";
            else if (path.endsWith("_sign")) suffix = "_sign";
            if (suffix != null && (path.contains("oak_") || path.contains("spruce_")
                    || path.contains("birch_") || path.contains("jungle_")
                    || path.contains("acacia_") || path.contains("dark_oak_")
                    || path.contains("mangrove_") || path.contains("cherry_")
                    || path.contains("bamboo_") || path.contains("crimson_")
                    || path.contains("warped_"))) {
                plankId = namespace + path.substring(0, path.length() - suffix.length()) + "_planks";
                Item planks = resolveBlockItem(plankId, client);
                if (planks != null && planks != Items.AIR) {
                    int plankCount = switch (suffix) {
                        case "_stairs" -> 6;
                        case "_slab" -> 3;
                        case "_door" -> 6;
                        case "_trapdoor" -> 6;
                        case "_button" -> 1;
                        case "_pressure_plate" -> 2;
                        case "_fence_gate" -> 2;
                        case "_fence" -> 4;
                        case "_sign" -> 6;
                        default -> 0;
                    };
                    int stickCount = switch (suffix) {
                        case "_fence" -> 2;
                        case "_fence_gate" -> 4;
                        case "_sign" -> 1;
                        default -> 0;
                    };
                    int output = switch (suffix) {
                        case "_stairs" -> 4;
                        case "_slab" -> 6;
                        case "_door" -> 3;
                        case "_trapdoor" -> 2;
                        case "_fence" -> 3;
                        default -> 1;
                    };
                    if (plankCount > 0) ingredients.add(new RawIngredient(planks, plankCount));
                    if (stickCount > 0) ingredients.add(new RawIngredient(Items.STICK, stickCount));
                    inputPerCraft = 1;
                    outputPerCraft = output;
                }
            }
        }

        if (ingredients.isEmpty() || inputPerCraft <= 0) {
            totals.merge(item, amount, Long::sum);
        } else {
            long crafts = (amount + outputPerCraft - 1L) / outputPerCraft;
            for (RawIngredient ingredient : ingredients) {
                expandRawMaterial(ingredient.item(), crafts * ingredient.count(), totals,
                        recursion, depth + 1, client);
            }
        }
        recursion.remove(item);
    }

    private static Item resolveBlockItem(String id, Minecraft client) {
        try {
            BlockState state = BlockStateParser.parseForBlock(
                    client.level.registryAccess().lookupOrThrow(Registries.BLOCK), id, false).blockState();
            return state.getBlock().asItem();
        } catch (Exception ignored) {
            return null;
        }
    }

    private record RawIngredient(Item item, int count) {}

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
        BlueprintData data = new BlueprintData();
        data.dimension = client.level.dimension().identifier().toString();
        data.sourceX = minX;
        data.sourceY = minY;
        data.sourceZ = minZ;
        data.width = maxX - minX + 1;
        data.height = maxY - minY + 1;
        data.depth = maxZ - minZ + 1;
        data.cells = new ArrayList<>();

        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    BlockPos worldPos = new BlockPos(x, y, z);
                    BlockState state = client.level.getBlockState(worldPos);
                    // Air is implicit in a blueprint. Omitting it keeps large sparse builds compact.
                    if (state.isAir()) continue;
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
        status = "영역 저장 완료: " + data.width + "×" + data.height + "×" + data.depth + " · 실제 블록 " + data.cells.size() + "개";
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
            if (!isVisibleLayer(cell) || cell.state().isAir()) continue;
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
        Minecraft client = Minecraft.getInstance();
        Item required = hit.cell().state().getBlock().asItem();
        if (required == Items.AIR) return InteractionResult.PASS;
        if (pendingPickupItem != null || pendingPlacementHit != null) return InteractionResult.CONSUME;

        BlockHitResult placementHit = findPlacementHit(client, player, hit.target());
        if (placementHit == null) {
            notice = "받침 블록이 없거나 실제 설치 사거리 밖입니다.";
            noticeColor = 0xFFFF5555;
            noticeTicks = 100;
            status = notice;
            return InteractionResult.CONSUME;
        }

        int hotbarSlot = findHotbarSlot(player, required);
        pendingPlacementHit = placementHit;
        pendingPlacementNbt = hit.cell().blockEntityData();
        pendingPickupItem = required;
        pendingPickupTicks = 12;

        if (hotbarSlot >= 0) {
            player.getInventory().setSelectedSlot(hotbarSlot);
            pendingPickupAttempts = 0;
            return InteractionResult.CONSUME;
        }

        if (getLooseInventoryCount(player, required) <= 0) {
            pendingPickupItem = null;
            pendingPlacementHit = null;
            pendingPlacementNbt = null;
            notice = getShulkerCount(required) > 0
                    ? "필요한 블록이 셜커 상자 안에 있습니다."
                    : "필요한 블록이 인벤토리에 없습니다.";
            noticeColor = 0xFFFF5555;
            noticeTicks = 100;
            status = notice;
            return InteractionResult.CONSUME;
        }

        BlockPos source = findSourceForItem(client, required);
        if (source == null || client.gameMode == null) {
            pendingPickupItem = null;
            pendingPlacementHit = null;
            pendingPlacementNbt = null;
            notice = "필요한 아이템을 자동 선택할 원본 블록을 찾지 못했습니다.";
            noticeColor = 0xFFFF5555;
            noticeTicks = 100;
            status = notice;
            return InteractionResult.CONSUME;
        }

        pendingPickupAttempts = 1;
        client.gameMode.handlePickItemFromBlock(source, false);
        notice = "필요한 블록을 인벤토리에서 자동으로 선택하는 중";
        noticeColor = 0xFFFFDD55;
        noticeTicks = 80;
        status = notice;
        return InteractionResult.CONSUME;
    }

    private static int findHotbarSlot(LocalPlayer player, Item item) {
        for (int slot = 0; slot < 9; slot++) {
            if (player.getInventory().getItem(slot).is(item)) return slot;
        }
        return -1;
    }

    private static int getLooseInventoryCount(LocalPlayer player, Item item) {
        int total = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private static BlockPos findSourceForItem(Minecraft client, Item item) {
        if (client.level == null || client.player == null) return null;
        if (blueprint != null && blueprint.cells != null) {
            for (Cell cell : blueprint.cells) {
                BlockPos source = new BlockPos(blueprint.sourceX + cell.x,
                        blueprint.sourceY + cell.y, blueprint.sourceZ + cell.z);
                if (client.level.getBlockState(source).getBlock().asItem() == item) return source;
            }
        }

        BlockPos center = client.player.blockPosition();
        for (int radius = 1; radius <= 16; radius++) {
            for (int dy = -4; dy <= 4; dy++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                        BlockPos candidate = center.offset(dx, dy, dz);
                        if (client.level.getBlockState(candidate).getBlock().asItem() == item) return candidate;
                    }
                }
            }
        }
        return null;
    }

    private static Vec3 faceCenter(BlockPos pos, Direction face) {
        return new Vec3(pos.getX() + 0.5 + face.getStepX() * 0.5,
                pos.getY() + 0.5 + face.getStepY() * 0.5,
                pos.getZ() + 0.5 + face.getStepZ() * 0.5);
    }

    private static BlockHitResult findPlacementHit(Minecraft client, LocalPlayer player, BlockPos target) {
        if (client.level == null) return null;
        Direction[] faces = {Direction.UP, Direction.NORTH, Direction.SOUTH,
                Direction.WEST, Direction.EAST, Direction.DOWN};
        Vec3 eye = player.getEyePosition();
        for (Direction face : faces) {
            BlockPos support = target.relative(face.getOpposite());
            BlockState supportState = client.level.getBlockState(support);
            if (supportState.isAir() || !supportState.isFaceSturdy(client.level, support, face)) continue;
            Vec3 hitLocation = faceCenter(support, face);
            if (eye.distanceTo(hitLocation) > 4.5) continue;
            return new BlockHitResult(hitLocation, face, support, false);
        }
        return null;
    }

    private static void performScheduledPlacement(Minecraft client, BlockHitResult hit, String savedNbt) {
        if (client.player == null || client.gameMode == null) return;
        BlockPos target = hit.getBlockPos().relative(hit.getDirection());
        internalPlacement = true;
        try {
            client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit);
            if (savedNbt != null && !savedNbt.isBlank()) {
                pendingBlockEntityData = savedNbt;
                pendingBlockEntityTarget = target;
                pendingBlockEntityTicks = 8;
            }
        } catch (RuntimeException exception) {
            notice = "블록 설치 중 오류: " + exception.getClass().getSimpleName();
            noticeColor = 0xFFFF5555;
            noticeTicks = 100;
            status = notice;
        } finally {
            internalPlacement = false;
        }
    }

    private static void rebuildGhostCache(Minecraft client) {
        ghostCells.clear();
        if (blueprint == null || blueprint.cells == null || client.level == null) return;
        for (Cell cell : blueprint.cells) {
            try {
                BlockState state = BlockStateParser.parseForBlock(
                        client.level.registryAccess().lookupOrThrow(Registries.BLOCK), cell.state, false).blockState();
                if (!state.isAir()) {
                    ghostCells.add(new GhostCell(cell.x, cell.y, cell.z, state, cell.blockEntityData));
                }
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
            try (var writer = Files.newBufferedWriter(path)) {
                GSON.toJson(blueprint, writer);
            }
        } catch (IOException exception) {
            status = "설계도 저장 실패: " + exception.getMessage();
        }
    }

    private static void loadBlueprint(Minecraft client) {
        Path path = blueprintPath(client);
        if (!Files.exists(path)) return;
        try {
            try (var reader = Files.newBufferedReader(path)) {
                blueprint = GSON.fromJson(reader, BlueprintData.class);
            }
            if (blueprint != null && client.level != null) rebuildGhostCache(client);
            status = hasBlueprint() ? "저장된 설계도 불러옴" : "저장된 설계도가 비어 있습니다.";
        } catch (Exception exception) {
            blueprint = null;
            status = "설계도 불러오기 실패";
        }
    }

    private static Path namedBlueprintsDirectory(Minecraft client) {
        return client.gameDirectory.toPath().resolve("config").resolve("hologram-mod")
                .resolve("blueprints");
    }

    private static String cleanBlueprintName(String rawName) {
        if (rawName == null) return "";
        String cleaned = rawName.trim()
                .replaceAll("[\\\\/:*?\\\"<>|]", "_")
                .replaceAll("[^\\p{L}\\p{N} _().-]", "_")
                .replaceAll("\\s+", "_");
        if (cleaned.length() > 48) cleaned = cleaned.substring(0, 48);
        return cleaned.replaceAll("^[. ]+|[. ]+$", "");
    }

    private static Path namedBlueprintPath(Minecraft client, String rawName) {
        String safeName = cleanBlueprintName(rawName);
        if (safeName.isEmpty()) return null;
        return namedBlueprintsDirectory(client).resolve(safeName + ".json");
    }

    public static List<String> getSavedBlueprintNames() {
        Minecraft client = Minecraft.getInstance();
        Path directory = namedBlueprintsDirectory(client);
        if (!Files.isDirectory(directory)) return List.of();
        try (var files = Files.list(directory)) {
            return files.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(file -> file.toLowerCase(java.util.Locale.ROOT).endsWith(".json"))
                    .map(file -> file.substring(0, file.length() - 5))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
        } catch (IOException exception) {
            status = "저장 목록을 읽지 못했습니다: " + exception.getMessage();
            return List.of();
        }
    }

    public static void saveNamedBlueprint(String rawName) {
        Minecraft client = Minecraft.getInstance();
        if (!hasBlueprint()) {
            status = "먼저 영역을 지정해 홀로그램을 만들어 주세요.";
            return;
        }
        String name = cleanBlueprintName(rawName);
        if (name.isEmpty()) {
            status = "저장 이름을 입력해 주세요.";
            return;
        }
        try {
            Path path = namedBlueprintPath(client, name);
            Files.createDirectories(path.getParent());
            blueprint.name = name;
            try (var writer = Files.newBufferedWriter(path)) {
                GSON.toJson(blueprint, writer);
            }
            status = "'" + name + "' 홀로그램을 저장했습니다.";
            notice = status;
            noticeColor = 0xFF80D8FF;
            noticeTicks = 90;
        } catch (IOException exception) {
            status = "홀로그램 저장 실패: " + exception.getMessage();
        }
    }

    public static boolean loadNamedBlueprint(String rawName) {
        Minecraft client = Minecraft.getInstance();
        Path path = namedBlueprintPath(client, rawName);
        if (path == null || !Files.isRegularFile(path)) {
            status = "저장된 홀로그램 파일을 찾을 수 없습니다.";
            return false;
        }
        try {
            BlueprintData loaded;
            try (var reader = Files.newBufferedReader(path)) {
                loaded = GSON.fromJson(reader, BlueprintData.class);
            }
            if (loaded == null || loaded.cells == null || loaded.cells.isEmpty()) {
                status = "홀로그램 파일이 비어 있습니다.";
                return false;
            }
            // A named load replaces the active blueprint instead of stacking with it.
            blueprint = loaded;
            blueprint.name = cleanBlueprintName(rawName);
            selectedLayer = -1;
            previewMode = false;
            hologramEnabled = true;
            if (client.level != null) rebuildGhostCache(client);
            if (client.player != null) anchorInFrontOfPlayer();
            status = "'" + blueprint.name + "' 홀로그램을 불러왔습니다.";
            notice = status;
            noticeColor = 0xFF80D8FF;
            noticeTicks = 100;
            return true;
        } catch (Exception exception) {
            status = "홀로그램 불러오기 실패: " + exception.getMessage();
            return false;
        }
    }

    public static void deleteNamedBlueprint(String rawName) {
        Minecraft client = Minecraft.getInstance();
        Path path = namedBlueprintPath(client, rawName);
        if (path == null) return;
        try {
            Files.deleteIfExists(path);
            status = "'" + cleanBlueprintName(rawName) + "' 홀로그램을 삭제했습니다.";
        } catch (IOException exception) {
            status = "홀로그램 삭제 실패: " + exception.getMessage();
        }
    }

    private static String pos(BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    public record RawMaterialCount(Item item, long count) {
        public String displayName() { return item.getDefaultInstance().getHoverName().getString(); }
        public int maxStackSize() { return Math.max(1, item.getDefaultInstance().getMaxStackSize()); }
        public long stackCount() { return (count + maxStackSize() - 1L) / maxStackSize(); }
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
        String name;
        String dimension;
        int sourceX;
        int sourceY;
        int sourceZ;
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
