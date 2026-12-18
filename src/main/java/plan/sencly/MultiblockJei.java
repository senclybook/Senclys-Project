package plan.sencly;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import java.util.*;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.inputs.IJeiInputHandler;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockBlueprint.Role;
import plan.sencly.multiblock.MultiblockBlueprint.Slot;

/**
 * GTNH-style interactive Multiblock Structure Preview JEI Category:
 *  - Left 3D isometric viewport (mouse-drag rotation, scroll zoom, full assembled preview + layer-by-layer slicing
 *    with simultaneous 2D top-down layer grid map & translucent glass sorting);
 *  - Right control & spec panel (Full/Layer toggle, Up/Down layer buttons, Stack Tier 1..4 toggle, Rotate/Reset);
 *  - Bottom interactive JEI Bill-of-Materials (BOM) slots showing exact block totals + optional Energy/Item Hatches.
 */
final class MultiblockJei {
    private MultiblockJei() {}

    static final RecipeType<Entry> TYPE = RecipeType.create("sencly", "multiblock_structure", Entry.class);

    static final int WIDTH = 176;
    static final int HEIGHT = 152;
    private static final int VP_X = 2, VP_Y = 14, VP_W = 104, VP_H = 94;
    private static final int CTRL_X = 109, CTRL_W = 65;

    record Entry(MultiblockBlueprint blueprint, String title, String summary, String techHint) {
        ItemStack controllerStack() {
            return new ItemStack(blockOf(blueprint.controllerId()));
        }
    }

    static List<Entry> entries() {
        return List.of(
            new Entry(MultiblockBlueprint.MATRIX_TOWER, "矩阵研究塔",
                "制造 5 色矩阵 · 20 FE/t", "可叠 1~4 层（最高 2.5× 提速）"),
            new Entry(MultiblockBlueprint.CHEMICAL_TOWER, "化工反应塔",
                "钛前化工与钛酸浸 · 60 FE/t", "可叠 1~4 层（最高 2.5× 提速）"),
            new Entry(MultiblockBlueprint.INDUCTION_FURNACE, "电磁感应炉",
                "八个线圈统一等级", "相位线圈解锁星钢，常规批次提速"),
            new Entry(MultiblockBlueprint.LITHOGRAPHY_ARRAY, "洁净光刻间",
                "净化后光刻与封装", "供电并留出无尘工作腔"),
            new Entry(MultiblockBlueprint.ORBITAL_LINE, "轨道精装线",
                "长线装配无人机、运输船与火箭", "第二个能源仓可双批并行"),
            new Entry(MultiblockBlueprint.PLANETARY_TOWER, "行星物流塔 (PLS)",
                "同星无人机高速自动调货", "解锁「行星内物流系统」后建造"),
            new Entry(MultiblockBlueprint.INTERSTELLAR_TOWER, "星际物流塔 (ILS)",
                "跨星球运矿与满电蓄电池", "解锁「星际物流系统」后建造"),
            new Entry(MultiblockBlueprint.RAIL_EJECTOR, "电磁轨道弹射器",
                "顶部露天 · 发射太阳帆入轨", "中期「戴森云工程」核心发射塔"),
            new Entry(MultiblockBlueprint.VERTICAL_SILO, "垂直发射井",
                "顶部露天 · 发射运载火箭建戴森球", "组装 3D 戴森球立体骨架与壳板"),
            new Entry(MultiblockBlueprint.RAY_RECEIVER, "射线接收站",
                "顶部露天 · 接收 176~38400 FE/t", "装入引力透镜增幅 1.5 倍")
        );
    }

    static Block blockOf(String id) {
        if (id == null || id.isEmpty()) return Blocks.AIR;
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElse(Blocks.AIR);
    }

    /** Computes ordered block-id -> exact count BOM for a given blueprint & tier (excluding AIR & controller). */
    static Map<String, Integer> materialCounts(MultiblockBlueprint bp, int tiers, boolean includeController) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Slot s : bp.slotsForTiers(tiers)) {
            if (s.role() == Role.AIR) continue;
            if (!includeController && s.role() == Role.CONTROLLER) continue;
            counts.merge(s.preferredBlockId(), 1, Integer::sum);
        }
        return counts;
    }

    /** Splits counts > 64 into legal Minecraft ItemStacks (<= 64 each) while preserving exact total. */
    static List<ItemStack> bomStacks(MultiblockBlueprint bp, int tiers) {
        List<ItemStack> out = new ArrayList<>();
        for (var e : materialCounts(bp, tiers, false).entrySet()) {
            Block b = blockOf(e.getKey());
            if (b == Blocks.AIR) continue;
            int rem = e.getValue();
            int max = Math.max(1, b.asItem().getDefaultMaxStackSize());
            while (rem > 0) {
                int take = Math.min(rem, max);
                out.add(new ItemStack(b, take));
                rem -= take;
            }
        }
        return out;
    }

    private static final class ViewState {
        float yaw = 145f;
        float pitch = 26f;
        float zoom = 1.0f;
        boolean autoRotate = true;
        int layer = -1; // -1 = full assembled preview; 0..layers-1 = single horizontal slice
        int tiers = 1;
        long lastFrameMs = 0L;

        void tickRotate() {
            long now = System.currentTimeMillis();
            if (lastFrameMs != 0L && autoRotate) {
                float dt = Math.min(0.1f, (now - lastFrameMs) / 1000f);
                yaw = (yaw + dt * 24f) % 360f;
            }
            lastFrameMs = now;
        }

        void reset() {
            yaw = 145f;
            pitch = 26f;
            zoom = 1.0f;
            autoRotate = true;
        }
    }

    private static final Map<String, ViewState> STATES = new HashMap<>();

    private static ViewState stateFor(Entry entry) {
        return STATES.computeIfAbsent(entry.blueprint().id(), k -> new ViewState());
    }

    private static List<Integer> distinctYs(List<Slot> slots) {
        TreeSet<Integer> ys = new TreeSet<>();
        for (Slot s : slots) ys.add(s.ly());
        return new ArrayList<>(ys);
    }

    private static String layerName(Entry entry, int layerIdx, int totalLayers, int ly) {
        if (layerIdx < 0) return "成品总览 (" + totalLayers + "层)";
        if (layerIdx == 0) return "第 1/" + totalLayers + " 层 · 底座";
        if (ly == 0) return "第 " + (layerIdx + 1) + "/" + totalLayers + " 层 · 主控";
        if (layerIdx == totalLayers - 1) return "第 " + totalLayers + "/" + totalLayers + " 层 · 顶盖";
        return "第 " + (layerIdx + 1) + "/" + totalLayers + " 层 · 塔身";
    }

    private static String shortBlockName(String id) {
        return switch (id) {
            case "sencly:machine_casing" -> "机械方块";
            case "sencly:chem_casing" -> "耐腐方块";
            case "sencly:logistics_casing" -> "物流结构";
            case "sencly:dyson_casing" -> "戴森结构";
            case "sencly:research_glass" -> "观察玻璃";
            default -> {
                Block b = blockOf(id);
                String s = b.getName().getString();
                yield s.length() > 5 ? s.substring(0, 5) : s;
            }
        };
    }

    private static int roleColor(Role role) {
        return switch (role) {
            case CONTROLLER -> 0xFF38BDF8;
            case GLASS -> 0xFF67E8F9;
            case BASE_CASING, CASING -> 0xFF94A3B8;
            case CHEM_CASING -> 0xFF4ADE80;
            case LOGISTICS_BASE, LOGISTICS_CASING -> 0xFFC084FC;
            case DYSON_BASE, DYSON_CASING -> 0xFFFBBF24;
            case POWER_PORT, HEAT_COIL, ACCELERATOR -> 0xFFFF9555;
            case ITEM_PORT, LINE_RAIL, ARM -> 0xFF4BD3AC;
            case CLEAN_CASING, CLEAN_BASE, FILTER, OPTICS -> 0xFF60BEFF;
            case MIRROR, BRACE -> 0xFFBEA5FF;
            case AIR -> 0xFF1E293B;
        };
    }

    private record Btn(int x, int y, int w, int h, String label, String tip, Runnable action) {
        boolean hit(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static List<Btn> buttonsFor(Entry entry, ViewState st, int totalLayers) {
        List<Btn> list = new ArrayList<>();
        // 1. Full / Layer toggle
        list.add(new Btn(CTRL_X, 15, CTRL_W, 12,
            st.layer < 0 ? "切换: 分层图" : "切换: 成品图",
            "在「完整 3D 成品」与「逐层搭建切片」间切换",
            () -> st.layer = (st.layer < 0 ? 0 : -1)));
        // 2. Down / Up layer buttons
        list.add(new Btn(CTRL_X, 28, 31, 12, "▼下层", "切换到下一层（底层起）", () -> {
            if (st.layer < 0) st.layer = 0;
            else st.layer = (st.layer - 1 + totalLayers) % totalLayers;
        }));
        list.add(new Btn(CTRL_X + 34, 28, 31, 12, "▲上层", "切换到上一层", () -> {
            if (st.layer < 0) st.layer = totalLayers - 1;
            else st.layer = (st.layer + 1) % totalLayers;
        }));
        // 3. Rotate / Reset buttons
        list.add(new Btn(CTRL_X, 41, 31, 12, st.autoRotate ? "‖停转" : "↻旋转",
            "暂停或恢复 3D 自动旋转（也可左键直接拖拽）",
            () -> st.autoRotate = !st.autoRotate));
        list.add(new Btn(CTRL_X + 34, 41, 31, 12, "重置", "重置 3D 视角与缩放", st::reset));
        // 4. Stack Tier button (only for stackable Matrix/Chemical Towers)
        int maxT = entry.blueprint().maxTiers();
        if (maxT > 1) {
            String speed = (MultiblockBlueprint.speedNumerator(st.tiers) / 2.0) + "×";
            list.add(new Btn(CTRL_X, 54, CTRL_W, 12,
                "叠层: " + st.tiers + "/" + maxT + " (" + speed + ")",
                "点击预览向上叠加 1~" + maxT + " 层环的搭建结构与提速倍率",
                () -> {
                    st.tiers = (st.tiers % maxT) + 1;
                    List<Integer> ys = distinctYs(entry.blueprint().slotsForTiers(st.tiers));
                    if (st.layer >= ys.size()) st.layer = ys.size() - 1;
                }));
        }
        return list;
    }

    static final class Category implements IRecipeCategory<Entry> {
        private final IDrawable icon;

        Category(IGuiHelper gui) {
            this.icon = gui.createDrawableItemLike(MultiblockBlocks.PROJECTOR.get());
        }

        @Override public RecipeType<Entry> getRecipeType() { return TYPE; }
        @Override public Component getTitle() { return Component.translatable("jei.sencly.multiblock.title"); }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return WIDTH; }
        @Override public int getHeight() { return HEIGHT; }

        @Override public void setRecipe(IRecipeLayoutBuilder builder, Entry entry, IFocusGroup focus) {
            // Output slot: Controller (pressing R on controller opens this multiblock blueprint!)
            builder.addSlot(RecipeIngredientRole.OUTPUT, 4, 127)
                .setOutputSlotBackground()
                .addItemStack(entry.controllerStack());

            // Input BOM slots: exact total block counts for Tier 1 (pressing U on casings/glass opens this too!)
            List<ItemStack> bom = bomStacks(entry.blueprint(), 1);
            int x = 30;
            for (int i = 0; i < Math.min(bom.size(), 4); i++) {
                builder.addSlot(RecipeIngredientRole.INPUT, x, 127)
                    .setStandardSlotBackground()
                    .addItemStack(bom.get(i));
                x += 20;
            }

            // Optional Base Hatch replacement slots (CATALYST so pressing U on Energy/Item Hatch also lists all multiblocks!)
            builder.addSlot(RecipeIngredientRole.CATALYST, 136, 127)
                .setStandardSlotBackground()
                .addItemStack(new ItemStack(MultiblockBlocks.ENERGY_HATCH_ITEM.get()));
            builder.addSlot(RecipeIngredientRole.CATALYST, 156, 127)
                .setStandardSlotBackground()
                .addItemStack(new ItemStack(MultiblockBlocks.ITEM_HATCH_ITEM.get()));
        }

        @Override public void createRecipeExtras(IRecipeExtrasBuilder extras, Entry entry, IFocusGroup focus) {
            extras.addInputHandler(new IJeiInputHandler() {
                @Override public ScreenRectangle getArea() {
                    return new ScreenRectangle(0, 0, WIDTH, HEIGHT);
                }

                @Override public boolean handleInput(double mouseX, double mouseY, IJeiUserInput input) {
                    if (input.getKey().getType() != InputConstants.Type.MOUSE || input.getKey().getValue() != 0) {
                        return false;
                    }
                    ViewState st = stateFor(entry);
                    List<Integer> ys = distinctYs(entry.blueprint().slotsForTiers(st.tiers));
                    for (Btn b : buttonsFor(entry, st, ys.size())) {
                        if (b.hit(mouseX, mouseY)) {
                            if (!input.isSimulate()) b.action().run();
                            return true;
                        }
                    }
                    return mouseX >= VP_X && mouseX < VP_X + VP_W && mouseY >= VP_Y && mouseY < VP_Y + VP_H;
                }

                @Override public boolean handleMouseDragged(double mouseX, double mouseY, InputConstants.Key key,
                                                            double dragX, double dragY) {
                    if (key.getValue() != 0) return false;
                    if (mouseX < VP_X - 8 || mouseX > VP_X + VP_W + 8 || mouseY < VP_Y - 8 || mouseY > VP_Y + VP_H + 8) {
                        return false;
                    }
                    ViewState st = stateFor(entry);
                    st.autoRotate = false;
                    st.yaw = (st.yaw + (float) dragX * 1.4f) % 360f;
                    st.pitch = Mth.clamp(st.pitch + (float) dragY * 1.1f, -65f, 80f);
                    return true;
                }

                @Override public boolean handleMouseScrolled(double mouseX, double mouseY,
                                                             double scrollDeltaX, double scrollDeltaY) {
                    if (mouseX < VP_X || mouseX >= VP_X + VP_W || mouseY < VP_Y || mouseY >= VP_Y + VP_H) {
                        return false;
                    }
                    ViewState st = stateFor(entry);
                    st.zoom = Mth.clamp(st.zoom + (float) scrollDeltaY * 0.12f, 0.65f, 1.65f);
                    return true;
                }
            });
        }

        @Override public void draw(Entry entry, IRecipeSlotsView slotsView, GuiGraphics g, double mouseX, double mouseY) {
            Font font = Minecraft.getInstance().font;
            ViewState st = stateFor(entry);
            st.tickRotate();

            MultiblockBlueprint bp = entry.blueprint();
            List<Slot> allSlots = bp.slotsForTiers(st.tiers);
            List<Integer> ys = distinctYs(allSlots);
            if (st.layer >= ys.size()) st.layer = ys.size() - 1;
            int activeLy = st.layer >= 0 ? ys.get(st.layer) : Integer.MIN_VALUE;

            // 1. Header bar
            int hCount = ys.size();
            String dims = bp.dimensionsLabel();
            if (bp.maxTiers() > 1 && st.tiers > 1) {
                dims = "3×3×" + hCount;
            }
            g.drawString(font, entry.title() + " [" + dims + "]", 2, 2, 0xFF1E293B, false);
            String badge = st.layer < 0 ? "成品总览" : ("第 " + (st.layer + 1) + "/" + hCount + " 层");
            int badgeW = font.width(badge);
            g.fill(WIDTH - badgeW - 6, 1, WIDTH - 1, 11, st.layer < 0 ? 0xFF0369A1 : 0xFFB45309);
            g.drawString(font, badge, WIDTH - badgeW - 3, 2, 0xFFFFFFFF, false);

            // 2. Left 3D Blueprint Viewport frame
            g.fill(VP_X, VP_Y, VP_X + VP_W, VP_Y + VP_H, 0xFF0F172A);
            drawBorder(g, VP_X, VP_Y, VP_W, VP_H, 0xFF334155);
            // Subtle blueprint corner markers
            g.fill(VP_X + 2, VP_Y + 2, VP_X + 7, VP_Y + 3, 0xFF38BDF8);
            g.fill(VP_X + 2, VP_Y + 2, VP_X + 3, VP_Y + 7, 0xFF38BDF8);
            g.fill(VP_X + VP_W - 7, VP_Y + VP_H - 3, VP_X + VP_W - 2, VP_Y + VP_H - 2, 0xFF38BDF8);
            g.fill(VP_X + VP_W - 3, VP_Y + VP_H - 7, VP_X + VP_W - 2, VP_Y + VP_H - 2, 0xFF38BDF8);

            // Render live 3D multiblock inside viewport
            render3DStructure(g, allSlots, st, activeLy);

            // If in Layer Slice Mode, overlay a crisp 2D top-down grid map in the top-left of the viewport!
            if (st.layer >= 0) {
                drawTopDownMiniGrid(g, allSlots, activeLy, mouseX, mouseY);
            }

            // Viewport micro hint footer
            g.pose().pushPose();
            g.pose().translate(VP_X + 4, VP_Y + VP_H - 8, 250);
            g.pose().scale(0.72f, 0.72f, 1f);
            g.drawString(font, "左键拖拽旋转 · 滚轮缩放", 0, 0, 0xFF94A3B8, false);
            g.pose().popPose();

            // 3. Right GTNH Control Buttons
            for (Btn b : buttonsFor(entry, st, hCount)) {
                boolean hover = b.hit(mouseX, mouseY);
                g.fill(b.x, b.y, b.x + b.w, b.y + b.h, hover ? 0xFF1E3A5F : 0xFF1E293B);
                drawBorder(g, b.x, b.y, b.w, b.h, hover ? 0xFF38BDF8 : 0xFF475569);
                int tw = font.width(b.label);
                float sc = tw > b.w - 4 ? (b.w - 4f) / tw : 1f;
                g.pose().pushPose();
                g.pose().translate(b.x + (b.w - tw * sc) / 2f, b.y + (b.h - 8 * sc) / 2f + 0.5f, 0);
                g.pose().scale(sc, sc, 1f);
                g.drawString(font, b.label, 0, 0, hover ? 0xFFF8FAFC : 0xFFE2E8F0, false);
                g.pose().popPose();
            }

            // 4. Right Info Readout (current layer breakdown or structure tips, strictly auto-fit inside box!)
            int infoY = bp.maxTiers() > 1 ? 68 : 55;
            int infoH = (VP_Y + VP_H) - infoY;
            g.fill(CTRL_X, infoY, CTRL_X + CTRL_W, VP_Y + VP_H, 0xFFE2E8F0);
            drawBorder(g, CTRL_X, infoY, CTRL_W, infoH, 0xFF94A3B8);

            int maxLineW = CTRL_W - 6;
            List<String> infoTexts = new ArrayList<>();
            List<Integer> infoColors = new ArrayList<>();
            if (st.layer >= 0) {
                infoTexts.add(layerName(entry, st.layer, hCount, activeLy));
                infoColors.add(0xFF0F172A);
                Map<String, Integer> layerBom = new LinkedHashMap<>();
                int airCount = 0;
                for (Slot s : allSlots) {
                    if (s.ly() != activeLy) continue;
                    if (s.role() == Role.AIR) airCount++;
                    else layerBom.merge(s.preferredBlockId(), 1, Integer::sum);
                }
                for (var e : layerBom.entrySet()) {
                    infoTexts.add(shortBlockName(e.getKey()) + " ×" + e.getValue());
                    infoColors.add(0xFF1E3A8A);
                }
                if (airCount > 0) {
                    infoTexts.add("中心留空 ×" + airCount);
                    infoColors.add(0xFF64748B);
                }
            } else {
                infoTexts.add(entry.summary());
                infoColors.add(0xFF0F172A);
                infoTexts.add(entry.techHint());
                infoColors.add(0xFF0369A1);
                if (st.tiers > 1) {
                    Map<String, Integer> tBom = materialCounts(bp, st.tiers, false);
                    StringBuilder sb = new StringBuilder(st.tiers + "层:");
                    for (var e : tBom.entrySet()) sb.append(" ").append(shortBlockName(e.getKey())).append("×").append(e.getValue());
                    infoTexts.add(sb.toString());
                    infoColors.add(0xFFB45309);
                } else {
                    infoTexts.add("底层可换能源/物料仓");
                    infoColors.add(0xFF475569);
                }
                infoTexts.add("投影仪右键看虚影");
                infoColors.add(0xFF0F766E);
                infoTexts.add(bp.maxTiers() > 1 ? "潜行右键搭建/加高" : "潜行右键一键搭建");
                infoColors.add(0xFF0F766E);
            }
            int availH = Math.max(8, infoH - 4);
            float lineStep = Math.min(8.0f, availH / (float) Math.max(1, infoTexts.size()));
            float baseScale = Math.min(0.72f, Math.max(0.54f, (lineStep - 0.8f) / 8.0f));
            for (int i = 0; i < infoTexts.size(); i++) {
                int lyPos = infoY + 2 + Math.round(i * lineStep);
                drawFitLine(g, font, infoTexts.get(i), CTRL_X + 3, lyPos, maxLineW, baseScale, infoColors.get(i));
            }

            // 5. Bottom BOM Section Header
            g.fill(0, 112, WIDTH, 113, 0xFFCBD5E1);
            g.drawString(font, "主控", 3, 116, 0xFF334155, false);
            String bomLabel = st.tiers > 1 ? ("总材料(1层基准):") : "搭建所需总材料:";
            g.drawString(font, bomLabel, 30, 116, 0xFF0F172A, false);
            g.drawString(font, "可换仓:", 134, 116, 0xFF475569, false);
            g.fill(130, 116, 131, 147, 0xFFCBD5E1);
        }

        @Override public void getTooltip(ITooltipBuilder tooltip, Entry entry, IRecipeSlotsView slotsView,
                                         double mouseX, double mouseY) {
            ViewState st = stateFor(entry);
            List<Integer> ys = distinctYs(entry.blueprint().slotsForTiers(st.tiers));
            for (Btn b : buttonsFor(entry, st, ys.size())) {
                if (b.hit(mouseX, mouseY)) {
                    tooltip.add(Component.literal(b.tip()));
                    return;
                }
            }
            if (st.layer >= 0) {
                List<Slot> allSlots = entry.blueprint().slotsForTiers(st.tiers);
                int activeLy = ys.get(Math.min(st.layer, ys.size() - 1));
                Slot cell = hitMiniGrid(allSlots, activeLy, mouseX, mouseY);
                if (cell != null) {
                    tooltip.add(Component.literal("§b俯视图格 (" + cell.lx() + ", " + cell.lz() + ") · "
                        + layerName(entry, st.layer, ys.size(), activeLy)));
                    if (cell.role() == Role.AIR) {
                        tooltip.add(Component.literal("§7此格须保持中空（空气）"));
                    } else if (cell.role() == Role.CONTROLLER) {
                        tooltip.add(Component.literal("§e主控方块：" + entry.title() + "（朝外）"));
                    } else {
                        tooltip.add(Component.literal("§f需要方块：" + cell.role().label));
                        if (cell.role() == Role.BASE_CASING || cell.role() == Role.LOGISTICS_BASE || cell.role() == Role.DYSON_BASE) {
                            tooltip.add(Component.literal("§a底层可替换为：能源输入仓 或 物料输入/输出仓"));
                        }
                    }
                    return;
                }
            }
            if (mouseX >= VP_X && mouseX < VP_X + VP_W && mouseY >= VP_Y && mouseY < VP_Y + VP_H) {
                tooltip.add(Component.literal("§b" + entry.title() + " (" + entry.blueprint().dimensionsLabel() + ")"));
                tooltip.add(Component.literal("§7左键拖拽旋转 · 滚轮缩放 · 右侧按钮切换分层视图"));
                tooltip.add(Component.literal("§e提示：放下主控后，用「全息结构投影仪」右键看 3D 虚影，潜行右键一键搭建或逐层加高！"));
            }
        }
    }

    private static void render3DStructure(GuiGraphics g, List<Slot> allSlots, ViewState st, int activeLy) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        List<Slot> visible = new ArrayList<>();
        for (Slot s : allSlots) {
            minX = Math.min(minX, s.lx()); maxX = Math.max(maxX, s.lx());
            minY = Math.min(minY, s.ly()); maxY = Math.max(maxY, s.ly());
            minZ = Math.min(minZ, s.lz()); maxZ = Math.max(maxZ, s.lz());
            if (s.role() == Role.AIR) continue;
            if (st.layer >= 0 && s.ly() != activeLy) continue;
            visible.add(s);
        }
        if (visible.isEmpty()) return;

        float cx = (minX + maxX + 1) * 0.5f;
        float cy = st.layer >= 0 ? (activeLy + 0.5f) : (minY + maxY + 1) * 0.5f;
        float cz = (minZ + maxZ + 1) * 0.5f;
        float spanX = maxX - minX + 1;
        float spanY = st.layer >= 0 ? 1.5f : (maxY - minY + 1);
        float spanZ = maxZ - minZ + 1;
        float diag = (float) Math.sqrt(spanX * spanX + spanY * spanY + spanZ * spanZ);
        float blockPx = (Math.min(VP_W, VP_H) * 0.72f / Math.max(2.6f, diag)) * st.zoom;

        // Sort opaque blocks first, then translucent glass back-to-front by camera Z!
        Matrix4f rotMat = new Matrix4f()
            .rotate(Axis.XP.rotationDegrees(st.pitch))
            .rotate(Axis.YP.rotationDegrees(st.yaw));
        List<Slot> opaque = new ArrayList<>();
        List<Slot> glass = new ArrayList<>();
        for (Slot s : visible) {
            if (s.role() == Role.GLASS) glass.add(s);
            else opaque.add(s);
        }
        Comparator<Slot> backToFront = Comparator.comparingDouble(s -> {
            Vector3f v = new Vector3f(s.lx() + 0.5f - cx, s.ly() + 0.5f - cy, s.lz() + 0.5f - cz);
            rotMat.transformPosition(v);
            return v.z;
        });
        opaque.sort(backToFront);
        glass.sort(backToFront);

        var mc = Minecraft.getInstance();
        var dispatcher = mc.getBlockRenderer();
        var pose = g.pose();
        Matrix4f baseMat = pose.last().pose();
        int ox = Math.round(baseMat.m30());
        int oy = Math.round(baseMat.m31());

        g.flush();
        g.enableScissor(ox + VP_X + 1, oy + VP_Y + 1, ox + VP_X + VP_W - 1, oy + VP_Y + VP_H - 1);
        Lighting.setupFor3DItems();
        RenderSystem.enableDepthTest();
        pose.pushPose();
        pose.translate(VP_X + VP_W * 0.5f, VP_Y + VP_H * 0.5f - 2f, 150f);
        pose.scale(blockPx, -blockPx, blockPx);
        pose.mulPose(Axis.XP.rotationDegrees(st.pitch));
        pose.mulPose(Axis.YP.rotationDegrees(st.yaw));
        pose.translate(-cx, -cy, -cz);

        for (Slot s : opaque) {
            BlockState state = blockOf(s.preferredBlockId()).defaultBlockState();
            pose.pushPose();
            pose.translate(s.lx(), s.ly(), s.lz());
            dispatcher.renderSingleBlock(state, pose, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        g.flush();
        for (Slot s : glass) {
            BlockState state = blockOf(s.preferredBlockId()).defaultBlockState();
            pose.pushPose();
            pose.translate(s.lx(), s.ly(), s.lz());
            dispatcher.renderSingleBlock(state, pose, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        g.flush();
        pose.popPose();
        g.disableScissor();
        Lighting.setupFor3DItems();
    }

    static void setPreviewLayer(String bpId, int layer) {
        for (Entry e : entries()) {
            if (e.blueprint().id().equals(bpId)) {
                stateFor(e).layer = layer;
            }
        }
    }

    private static Slot hitMiniGrid(List<Slot> allSlots, int activeLy, double mouseX, double mouseY) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        List<Slot> slice = new ArrayList<>();
        for (Slot s : allSlots) {
            if (s.ly() != activeLy) continue;
            slice.add(s);
            minX = Math.min(minX, s.lx()); maxX = Math.max(maxX, s.lx());
            minZ = Math.min(minZ, s.lz()); maxZ = Math.max(maxZ, s.lz());
        }
        if (slice.isEmpty()) return null;
        int cell = (maxX - minX + 1) > 3 ? 6 : 8;
        int gx = VP_X + 4, gy = VP_Y + 4;
        for (Slot s : slice) {
            int px = gx + 1 + (s.lx() - minX) * cell;
            int pz = gy + 1 + (s.lz() - minZ) * cell;
            if (mouseX >= px && mouseX < px + cell && mouseY >= pz && mouseY < pz + cell) {
                return s;
            }
        }
        return null;
    }

    private static void drawTopDownMiniGrid(GuiGraphics g, List<Slot> allSlots, int activeLy, double mouseX, double mouseY) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        List<Slot> slice = new ArrayList<>();
        for (Slot s : allSlots) {
            if (s.ly() != activeLy) continue;
            slice.add(s);
            minX = Math.min(minX, s.lx()); maxX = Math.max(maxX, s.lx());
            minZ = Math.min(minZ, s.lz()); maxZ = Math.max(maxZ, s.lz());
        }
        if (slice.isEmpty()) return;
        int cell = (maxX - minX + 1) > 3 ? 6 : 8;
        int gw = (maxX - minX + 1) * cell + 2;
        int gh = (maxZ - minZ + 1) * cell + 2;
        int gx = VP_X + 4, gy = VP_Y + 4;
        g.pose().pushPose();
        g.pose().translate(0, 0, 260);
        g.fill(gx, gy, gx + gw, gy + gh, 0xCC020617);
        drawBorder(g, gx, gy, gw, gh, 0xFF475569);
        for (Slot s : slice) {
            int px = gx + 1 + (s.lx() - minX) * cell;
            int pz = gy + 1 + (s.lz() - minZ) * cell;
            g.fill(px + 1, pz + 1, px + cell - 1, pz + cell - 1, roleColor(s.role()));
            if (mouseX >= px && mouseX < px + cell && mouseY >= pz && mouseY < pz + cell) {
                drawBorder(g, px, pz, cell, cell, 0xFFFFFFFF);
            }
        }
        g.pose().popPose();
    }

    private static void drawFitLine(GuiGraphics g, Font font, String text, int x, int y, int maxW, float baseScale, int color) {
        int tw = Math.max(1, font.width(text));
        float sc = Math.min(baseScale, maxW / (float) tw);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(sc, sc, 1f);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    private static void drawBorder(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }
}
