package plan.sencly;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Cosmetic overlay only; never consumes a click or alters the target. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class WrenchGridHud {
    // White-Orange Aerospace Glass reticle palette
    private static final int INK = 0xE60B1420;
    private static final int WHITE = 0xF0F4F4EB;
    private static final int CURRENT = 0xFF3CE6F2;
    private static final int NEXT = 0xFFF28524;
    private static final int INVALID = 0xC8718599;
    private static final int CELL_CURRENT_TINT = 0x263CE6F2;
    private static final int CELL_NEXT_TINT = 0x34F28524;
    private static final int CELL_INVALID_TINT = 0x1E718599;
    private static final double[] CUT = { 0, WrenchGrid.EDGE, 1 - WrenchGrid.EDGE, 1 };

    private static final class GridPass extends RenderType {
        private GridPass() {
            super("", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
        }

        static final RenderType TYPE = create(
            "sencly_wrench_grid_reticle",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            1 << 14,
            false,
            false,
            CompositeState.builder()
                .setShaderState(POSITION_COLOR_SHADER)
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setDepthTestState(LEQUAL_DEPTH_TEST)
                .setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL)
                .createCompositeState(false));
    }

    private record Look(BlockHitResult hit, BlockState state, double height, WrenchGrid.Cell cell) {
        Direction current() { return state.getValue(MachineBlock.FACING); }
    }

    private static Look look(Minecraft mc) {
        var p = mc.player;
        var world = mc.level;
        if (p == null || world == null || mc.screen != null || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()
                || mc.getCameraEntity() != p || !p.isAlive() || p.isSpectator() || !p.mayBuild() || p.isUsingItem()) return null;
        if (!p.getMainHandItem().is(FieldKit.WRENCH.get())) return null;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK || hit.isInside()) return null;
        var pos = hit.getBlockPos();
        if (!world.isLoaded(pos) || !world.mayInteract(p, pos)) return null;
        var state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof MachineBlock)) return null;
        if (p.getEyePosition().subtract(hit.getLocation()).dot(Vec3.atLowerCornerOf(hit.getDirection().getNormal())) <= .01)
            return null;
        double height = WrenchGrid.height(state);
        return new Look(hit, state, height, WrenchGrid.cell(hit.getDirection(), pos, hit.getLocation(), height));
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        var pick = look(mc);
        if (pick == null) return;

        var pos = pick.hit().getBlockPos();
        var face = pick.hit().getDirection();
        var camera = event.getCamera().getPosition();
        var current = pick.current();
        double height = pick.height();
        var selected = pick.cell();

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = (mc.level.getGameTime() % 24000L) + partial;
        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 0.24f);

        boolean isBelt = pick.state().getBlock() instanceof MachineBlock mb && mb.belt;
        boolean extractOn = isBelt && mc.level != null && mc.level.getBlockEntity(pos) instanceof Machine m && m.extract;

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        try {
            // Iris-safe immediate flush via Tesselator + GridPass.TYPE.draw(mesh)
            BufferBuilder buf = Tesselator.getInstance().begin(GridPass.TYPE.mode(), GridPass.TYPE.format());
            MeshData mesh = null;
            boolean built = false;
            try {
                var g = new Grid(buf, poseStack.last(), pos, face, camera, height);

                // Subtle translucent highlight washes beneath grid icons for active/hovered cells
                for (int y = 0; y < 3; y++) {
                    for (int x = 0; x < 3; x++) {
                        var cell = new WrenchGrid.Cell(x, y);
                        var target = WrenchGrid.target(face, cell);
                        boolean beltTopCenter = isBelt && face == Direction.UP && x == 1 && y == 1;
                        boolean active = cell.equals(selected);
                        boolean isCurrent = (target != null && target == current) || (beltTopCenter && extractOn);
                        double u0 = Math.max(0.018, CUT[x] + 0.008);
                        double u1 = Math.min(0.982, CUT[x + 1] - 0.008);
                        double v0 = Math.max(0.018, CUT[y] + 0.008);
                        double v1 = Math.min(0.982, CUT[y + 1] - 0.008);
                        if (active) {
                            int tint = (target == null && !beltTopCenter) ? CELL_INVALID_TINT : CELL_NEXT_TINT;
                            g.quad(u0, v0, u1, v1, tint, 0.0028);
                        } else if (isCurrent) {
                            g.quad(u0, v0, u1, v1, CELL_CURRENT_TINT, 0.0028);
                        }
                    }
                }

                // Exact 3x3 grid lines in Aerospace Ceramic White over deep Titanium Slate backing
                for (int i = 0; i < 4; i++) {
                    double q = Math.clamp(CUT[i], .014, .986);
                    g.stroke(.014, q, .986, q, WHITE, .0085);
                    g.stroke(q, .014, q, .986, WHITE, .0085);
                }

                // Subtle outer aerospace framing corner L-brackets (Plasma-Cyan) & mid-edge vernier ticks
                double arm = 0.068;
                g.stroke(.009, .009, .009 + arm, .009, CURRENT, .011);
                g.stroke(.009, .009, .009, .009 + arm, CURRENT, .011);
                g.stroke(.991, .009, .991 - arm, .009, CURRENT, .011);
                g.stroke(.991, .009, .991, .009 + arm, CURRENT, .011);
                g.stroke(.009, .991, .009 + arm, .991, CURRENT, .011);
                g.stroke(.009, .991, .009, .991 - arm, CURRENT, .011);
                g.stroke(.991, .991, .991 - arm, .991, CURRENT, .011);
                g.stroke(.991, .991, .991, .991 - arm, CURRENT, .011);

                g.stroke(.500, .006, .500, .034, CURRENT, .009);
                g.stroke(.500, .966, .500, .994, CURRENT, .009);
                g.stroke(.006, .500, .034, .500, CURRENT, .009);
                g.stroke(.966, .500, .994, .500, CURRENT, .009);

                for (int y = 0; y < 3; y++) {
                    for (int x = 0; x < 3; x++) {
                        var cell = new WrenchGrid.Cell(x, y);
                        var target = WrenchGrid.target(face, cell);
                        boolean beltTopCenter = isBelt && face == Direction.UP && x == 1 && y == 1;
                        double u = (CUT[x] + CUT[x + 1]) * .5, v = (CUT[y] + CUT[y + 1]) * .5;
                        if (target == null) {
                            if (beltTopCenter) {
                                boolean active = cell.equals(selected);
                                int icon = active ? NEXT : extractOn ? CURRENT : WHITE;
                                int ring = extractOn ? CURRENT : icon;
                                for (int j = 0; j < 12; j++) {
                                    double a = j * Math.PI / 6, b = (j + 1) * Math.PI / 6;
                                    g.stroke(u + Math.cos(a) * .072, v + Math.sin(a) * .072,
                                        u + Math.cos(b) * .072, v + Math.sin(b) * .072, ring, .009);
                                }
                                g.stroke(u - .040, v, u, v + .040, icon, .010);
                                g.stroke(u, v + .040, u + .040, v, icon, .010);
                                g.stroke(u + .040, v, u, v - .040, icon, .010);
                                g.stroke(u, v - .040, u - .040, v, icon, .010);
                                g.stroke(u - .014, v, u + .014, v, icon, .024);
                            } else {
                                g.stroke(u - .037, v - .037, u + .037, v + .037, INVALID, .011);
                                g.stroke(u - .037, v + .037, u + .037, v - .037, INVALID, .011);
                            }
                        } else {
                            boolean active = cell.equals(selected);
                            int icon = active ? NEXT : target == current ? CURRENT : WHITE;
                            if (target == current) {
                                for (int j = 0; j < 12; j++) {
                                    double a = j * Math.PI / 6, b = (j + 1) * Math.PI / 6;
                                    g.stroke(u + Math.cos(a) * .071, v + Math.sin(a) * .071,
                                        u + Math.cos(b) * .071, v + Math.sin(b) * .071, CURRENT, .0095);
                                }
                            }
                            if (target == face) {
                                // Pointing out of this face: dot in a small diamond.
                                g.stroke(u - .012, v, u + .012, v, icon, .020);
                                g.stroke(u - .032, v, u, v + .032, icon, .008);
                                g.stroke(u, v + .032, u + .032, v, icon, .008);
                                g.stroke(u + .032, v, u, v - .032, icon, .008);
                                g.stroke(u, v - .032, u - .032, v, icon, .008);
                            } else if (target == face.getOpposite()) {
                                // Corners select the back face: a hooked return arrow, not an unavailable X.
                                g.stroke(u - .038, v - .025, u - .038, v + .024, icon, .011);
                                g.stroke(u - .038, v + .024, u + .034, v + .024, icon, .011);
                                g.arrow(u + .034, v + .024, u + .034, v - .028, icon, .011);
                            } else {
                                double dx = (x - 1) * .048, dy = (y - 1) * .048;
                                g.arrow(u - dx, v - dy, u + dx, v + dy, icon, active ? .017 : .011);
                            }
                        }
                        if (cell.equals(selected)) {
                            double inset = .034 - .005 * pulse;
                            double x0 = CUT[x] + inset, x1 = CUT[x + 1] - inset;
                            double y0 = CUT[y] + inset, y1 = CUT[y + 1] - inset;
                            int color = (target == null && !beltTopCenter) ? INVALID : NEXT;
                            double tick = .046 + .006 * pulse;
                            for (double a : new double[] { x0, x1 }) {
                                for (double b : new double[] { y0, y1 }) {
                                    g.stroke(a, b, a + (a == x0 ? tick : -tick), b, color, .016);
                                    g.stroke(a, b, a, b + (b == y0 ? tick : -tick), color, .016);
                                }
                            }
                        }
                    }
                }

                mesh = buf.build();
                built = true;
            } finally {
                if (!built) {
                    try {
                        MeshData discard = buf.build();
                        if (discard != null) discard.close();
                    } catch (Throwable ignored) {}
                }
            }
            if (mesh != null) {
                GridPass.TYPE.draw(mesh);
            }
        } finally {
            poseStack.popPose();
        }
    }

    private record Grid(VertexConsumer out, PoseStack.Pose pose, BlockPos pos, Direction face, Vec3 camera, double height) {
        void arrow(double ax, double ay, double bx, double by, int color, double width) {
            double len = Math.hypot(bx - ax, by - ay);
            double dx = (bx - ax) / len, dy = (by - ay) / len;
            stroke(ax, ay, bx, by, color, width);
            double x = bx - dx * .024, y = by - dy * .024;
            stroke(bx, by, x + dy * .020, y - dx * .020, color, width);
            stroke(bx, by, x - dy * .020, y + dx * .020, color, width);
        }

        void stroke(double ax, double ay, double bx, double by, int color, double width) {
            band(ax, ay, bx, by, width + .012, INK, .004);
            band(ax, ay, bx, by, width, color, .005);
        }

        void quad(double u0, double v0, double u1, double v1, int color, double lift) {
            var a = point(u0, v0, lift);
            var b = point(u1, v0, lift);
            var c = point(u1, v1, lift);
            var d = point(u0, v1, lift);
            vertex(a, color);
            vertex(b, color);
            vertex(c, color);
            vertex(d, color);
        }

        void band(double ax, double ay, double bx, double by, double width, int color, double lift) {
            double len = Math.hypot(bx - ax, by - ay);
            if (len < 1e-6) return;
            double dx = (ay - by) * width / (2 * len), dy = (bx - ax) * width / (2 * len);
            var a = point(ax + dx, ay + dy, lift);
            var b = point(ax - dx, ay - dy, lift);
            var c = point(bx - dx, by - dy, lift);
            var d = point(bx + dx, by + dy, lift);
            vertex(a, color);
            vertex(b, color);
            vertex(c, color);
            vertex(d, color);
        }

        Vec3 point(double u, double v, double lift) {
            return WrenchGrid.point(face, pos, u, v, lift, height).subtract(camera);
        }

        void vertex(Vec3 v, int color) {
            out.addVertex(pose, (float) v.x, (float) v.y, (float) v.z).setColor(color);
        }
    }
}
