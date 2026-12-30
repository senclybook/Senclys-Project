package plan.sencly;

import static plan.sencly.Words.tr;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class PowerWireHud {
    private static final int MAX_LINKS = 128;
    private static final double RANGE = 24.0;
    private static final double PULSE_RANGE = 48.0;
    private static final double PULSE_RANGE_SQ = PULSE_RANGE * PULSE_RANGE;

    private static final int COLOR_CYAN = 0x3CE6F2;
    private static final int COLOR_ORANGE = 0xF28524;
    private static final int COLOR_AMBER = 0xFFB122;
    private static final int COLOR_ROSE = 0xFF4D62;
    private static final int COLOR_CERAMIC = 0xF4F4EB;
    private static final int COLOR_CABLE = 0x263445;

    private static final class PulsePass extends RenderType {
        private PulsePass() {
            super("", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
        }

        static final RenderType TYPE = create(
            "sencly_power_wire_pulses",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            1 << 15,
            false,
            false,
            CompositeState.builder()
                .setShaderState(POSITION_COLOR_SHADER)
                .setTransparencyState(LIGHTNING_TRANSPARENCY)
                .setDepthTestState(LEQUAL_DEPTH_TEST)
                .setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL)
                .createCompositeState(false));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        PowerLinks.latest = null;
    }

    private static double anchorY(ClientLevel level, BlockPos p) {
        return p.getY() + (level.getBlockState(p).is(PowerLinks.POLE.get()) ? 0.85 : 1.02);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var player = mc.player;
        var snapshot = PowerLinks.latest;
        if (level == null || player == null || snapshot == null
                || !level.dimension().location().equals(snapshot.dimension())) return;

        BlockPos first = snapshot.selected().orElse(null);
        boolean preview = first != null && mc.screen == null && !mc.options.hideGui && player.isAlive()
                && !player.isSpectator() && player.isHolding(PowerLinks.SPOOL.get()) && level.isLoaded(first);
        List<PowerLinks.Wire> wires = snapshot.wires();
        if (!preview && wires.isEmpty()) return;

        Vec3 camera = event.getCamera().getPosition();
        double camX = camera.x, camY = camera.y, camZ = camera.z;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double time = (level.getGameTime() % 24000L) + partial;

        double previewAx = 0, previewAy = 0, previewAz = 0;
        double previewBx = 0, previewBy = 0, previewBz = 0;
        boolean previewTooFar = false;
        boolean previewSnapped = false;
        if (preview) {
            previewAx = first.getX() + 0.5 - camX;
            previewAy = anchorY(level, first) - camY;
            previewAz = first.getZ() + 0.5 - camZ;
            if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                BlockPos target = hit.getBlockPos();
                previewBx = target.getX() + 0.5 - camX;
                previewBy = anchorY(level, target) - camY;
                previewBz = target.getZ() + 0.5 - camZ;
                previewTooFar = first.distSqr(target) > RANGE * RANGE || first.equals(target);
                previewSnapped = !first.equals(target);
            } else {
                Vec3 eye = player.getEyePosition();
                Vec3 look = player.getLookAngle();
                double wx = eye.x + look.x * 1.5;
                double wy = eye.y + look.y * 1.5 - 0.24;
                double wz = eye.z + look.z * 1.5;
                double fdx = wx - (first.getX() + 0.5);
                double fdy = wy - (first.getY() + 0.5);
                double fdz = wz - (first.getZ() + 0.5);
                previewTooFar = fdx * fdx + fdy * fdy + fdz * fdz > RANGE * RANGE;
                previewBx = wx - camX;
                previewBy = wy - camY;
                previewBz = wz - camZ;
            }
        }

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        try {
            PoseStack.Pose pose = poseStack.last();

            // Pass 1: Immediate-flush cables & terminal wireframes (Iris 1.8.12 safe)
            RenderType lines = RenderType.lines();
            BufferBuilder lineBuf = Tesselator.getInstance().begin(lines.mode(), lines.format());
            MeshData lineMesh = null;
            boolean lineBuilt = false;
            boolean anyPulses = preview;
            try {
                int count = 0;
                for (int idx = 0, n = wires.size(); idx < n; idx++) {
                    if (++count > MAX_LINKS) break;
                    PowerLinks.Wire wire = wires.get(idx);
                    BlockPos a = wire.a();
                    BlockPos b = wire.b();
                    if (!level.isLoaded(a) || !level.isLoaded(b)) continue;
                    boolean aPole = level.getBlockState(a).is(PowerLinks.POLE.get());
                    boolean bPole = level.getBlockState(b).is(PowerLinks.POLE.get());
                    double ax = a.getX() + 0.5 - camX;
                    double ay = a.getY() + (aPole ? 0.85 : 1.02) - camY;
                    double az = a.getZ() + 0.5 - camZ;
                    double bx = b.getX() + 0.5 - camX;
                    double by = b.getY() + (bPole ? 0.85 : 1.02) - camY;
                    double bz = b.getZ() + 0.5 - camZ;
                    cable(lineBuf, pose, ax, ay, az, bx, by, bz, 0);

                    double mx = (ax + bx) * 0.5;
                    double my = (ay + by) * 0.5;
                    double mz = (az + bz) * 0.5;
                    if (mx * mx + my * my + mz * mz <= PULSE_RANGE_SQ) {
                        anyPulses = true;
                    }
                }
                if (preview) {
                    float spin = (float) (time * 0.06);
                    float pulse = 0.5f + 0.5f * (float) Math.sin(time * 0.22);
                    diamond(lineBuf, pose, (float) previewAx, (float) previewAy, (float) previewAz,
                        0.21f + 0.03f * pulse, spin, COLOR_CYAN, 240);
                    diamond(lineBuf, pose, (float) previewAx, (float) previewAy, (float) previewAz,
                        0.12f, -spin * 1.4f, COLOR_CERAMIC, 210);
                    // Amber/orange indicates tentative routing, rose-red warns out-of-range.
                    cable(lineBuf, pose, previewAx, previewAy, previewAz, previewBx, previewBy, previewBz,
                        previewTooFar ? COLOR_ROSE : COLOR_ORANGE);
                    if (previewSnapped) {
                        diamond(lineBuf, pose, (float) previewBx, (float) previewBy, (float) previewBz,
                            0.16f + 0.02f * pulse, -spin, previewTooFar ? COLOR_ROSE : COLOR_ORANGE, 225);
                    }
                }
                lineMesh = lineBuf.build();
                lineBuilt = true;
            } finally {
                if (!lineBuilt) {
                    discard(lineBuf);
                }
            }
            if (lineMesh != null) {
                lines.draw(lineMesh);
            }

            // Pass 2: Immediate-flush luminous plasma-cyan / golden-amber electrical pulses along live cables
            if (anyPulses) {
                BufferBuilder quadBuf = Tesselator.getInstance().begin(PulsePass.TYPE.mode(), PulsePass.TYPE.format());
                MeshData quadMesh = null;
                boolean quadBuilt = false;
                try {
                    int count = 0;
                    for (int idx = 0, n = wires.size(); idx < n; idx++) {
                        if (++count > MAX_LINKS) break;
                        PowerLinks.Wire wire = wires.get(idx);
                        BlockPos a = wire.a();
                        BlockPos b = wire.b();
                        if (!level.isLoaded(a) || !level.isLoaded(b)) continue;
                        boolean aPole = level.getBlockState(a).is(PowerLinks.POLE.get());
                        boolean bPole = level.getBlockState(b).is(PowerLinks.POLE.get());
                        double ax = a.getX() + 0.5 - camX;
                        double ay = a.getY() + (aPole ? 0.85 : 1.02) - camY;
                        double az = a.getZ() + 0.5 - camZ;
                        double bx = b.getX() + 0.5 - camX;
                        double by = b.getY() + (bPole ? 0.85 : 1.02) - camY;
                        double bz = b.getZ() + 0.5 - camZ;

                        double mx = (ax + bx) * 0.5;
                        double my = (ay + by) * 0.5;
                        double mz = (az + bz) * 0.5;
                        double midDistSq = mx * mx + my * my + mz * mz;
                        if (midDistSq > PULSE_RANGE_SQ) continue;

                        float dist = (float) Math.sqrt(midDistSq);
                        float distFade = dist <= 34.0f ? 1.0f : smoothstep(48.0f, 34.0f, dist);
                        if (distFade <= 0.02f) continue;

                        // Pole-to-pole trunk links carry warm golden-amber pulses; machine feeders carry plasma-cyan.
                        boolean trunk = aPole && bPole;
                        int hash = hashWire(a, b);
                        boolean reverse = (!aPole && bPole) || (aPole == bPole && (hash & 1) != 0);
                        if (reverse) {
                            emitCablePulses(quadBuf, pose, bx, by, bz, ax, ay, az, trunk, hash, time, distFade);
                        } else {
                            emitCablePulses(quadBuf, pose, ax, ay, az, bx, by, bz, trunk, hash, time, distFade);
                        }
                    }
                    if (preview) {
                        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 0.22);
                        emitTerminalGlow(quadBuf, pose, (float) previewAx, (float) previewAy, (float) previewAz,
                            0.14f + 0.03f * pulse, COLOR_CYAN, 170);
                        if (previewSnapped) {
                            emitTerminalGlow(quadBuf, pose, (float) previewBx, (float) previewBy, (float) previewBz,
                                0.12f + 0.025f * pulse, previewTooFar ? COLOR_ROSE : COLOR_ORANGE, 165);
                        }
                    }
                    quadMesh = quadBuf.build();
                    quadBuilt = true;
                } finally {
                    if (!quadBuilt) {
                        discard(quadBuf);
                    }
                }
                if (quadMesh != null) {
                    PulsePass.TYPE.draw(quadMesh);
                }
            }
        } finally {
            poseStack.popPose();
        }
    }

    /** Compact White-Orange Aerospace Glass HUD badge below the crosshair showing live span & copper wire cost. */
    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var player = mc.player;
        var snapshot = PowerLinks.latest;
        if (level == null || player == null || snapshot == null || mc.screen != null || mc.options.hideGui
                || !player.isAlive() || player.isSpectator() || !player.isHolding(PowerLinks.SPOOL.get())
                || !level.dimension().location().equals(snapshot.dimension())) return;
        BlockPos first = snapshot.selected().orElse(null);
        if (first == null || !level.isLoaded(first)) return;

        double dist;
        boolean same = false;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos target = hit.getBlockPos();
            same = first.equals(target);
            dist = Math.sqrt(first.distSqr(target));
        } else {
            Vec3 to = player.getEyePosition().add(player.getLookAngle().scale(1.5)).add(0, -0.24, 0);
            dist = first.getCenter().distanceTo(to);
        }
        boolean tooFar = dist > RANGE;
        int cost = Math.max(1, (int) Math.ceil(dist / 8.0));
        boolean creative = player.getAbilities().instabuild;
        int owned = creative ? Integer.MAX_VALUE : player.getInventory().countItem(Sencly.WIRE.get());

        String meters = String.format(java.util.Locale.ROOT, "%.1f", dist);
        String text;
        int accent;
        if (same) {
            text = tr("wire.start").getString();
            accent = ControlDeck.AERO_ORANGE;
        } else if (tooFar) {
            text = tr("wire.far", meters).getString();
            accent = 0xFF000000 | COLOR_ROSE;
        } else if (!creative && owned < cost) {
            text = tr("wire.short", meters, cost, owned).getString();
            accent = 0xFFFF9E44;
        } else {
            text = tr("wire.pay", meters, cost, creative ? tr("wire.creative") : tr("wire.count", owned)).getString();
            accent = ControlDeck.AERO_CYAN;
        }

        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int tw = font.width(text);
        int bw = Math.min(sw - 16, tw + 26);
        int bh = same ? 17 : 20;
        int x = Math.clamp((sw - bw) / 2, 8, Math.max(8, sw - bw - 8));
        int y = sh / 2 + 18;
        int right = x + bw;
        int bottom = y + bh;

        float warnPulse = tooFar ? 0.5f + 0.5f * (float) Math.sin(Util.getMillis() * 0.010) : 0.4f;
        int rgb = accent & 0x00FFFFFF;

        // Soft outer atmospheric halo
        g.renderOutline(x - 1, y - 1, bw + 2, bh + 2, argb(rgb, tooFar ? Math.round(58 + 68 * warnPulse) : 44));
        // Deep aerospace slate glass (#0B1523 -> #070E18, subtle crimson tint when over-span)
        int topBg = tooFar ? argb(blendRgb(0x0B1523, 0x2B0E18, 0.45f * warnPulse), 232) : 0xE60B1523;
        g.fillGradient(x, y, right, bottom, topBg, 0xF0070E18);
        // Ceramic top glass highlight sheen
        g.fill(x + 2, y + 1, right - 2, y + 2, 0x2CF4F4EB);
        // Crisp titanium/accent hairline border
        g.renderOutline(x, y, bw, bh, argb(blendRgb(0x2B455F, rgb, tooFar ? 0.45f + 0.45f * warnPulse : 0.42f), 220));
        // 4 precision corner L-brackets with ceramic vertex pixel
        int tip = argb(blendRgb(rgb, COLOR_CERAMIC, 0.45f), 255);
        g.fill(x, y, x + 4, y + 1, accent);
        g.fill(x, y, x + 1, y + 4, accent);
        g.fill(x, y, x + 1, y + 1, tip);
        g.fill(right - 4, y, right, y + 1, accent);
        g.fill(right - 1, y, right, y + 4, accent);
        g.fill(right - 1, y, right, y + 1, tip);
        g.fill(x, bottom - 1, x + 4, bottom, accent);
        g.fill(x, bottom - 4, x + 1, bottom, accent);
        g.fill(x, bottom - 1, x + 1, bottom, tip);
        g.fill(right - 4, bottom - 1, right, bottom, accent);
        g.fill(right - 1, bottom - 4, right, bottom, accent);
        g.fill(right - 1, bottom - 1, right, bottom, tip);

        // Pulsing status LED + vertical hairline divider
        ControlDeck.statusLed(g, x + 6, y + (same ? 6 : 5), accent, tooFar || !same);
        g.fill(x + 14, y + 4, x + 15, bottom - (same ? 4 : 6), argb(rgb, 96));

        int textColor = tooFar ? 0xFFFF8E98 : ControlDeck.blend(accent, ControlDeck.ICE, 0.48f);
        ControlDeck.fit(g, net.minecraft.network.chat.Component.literal(text), x + 18, y + 4, bw - 24, textColor);

        // Compact live reach bar along the bottom rim while measuring span
        if (!same) {
            int barX = x + 6;
            int barW = bw - 12;
            int barY = bottom - 4;
            g.fill(barX, barY, barX + barW, barY + 2, 0xCC060D16);
            float ratio = (float) Math.clamp(dist / RANGE, 0.0, 1.0);
            int fillW = Math.max(1, Math.round(barW * ratio));
            int fillCol = tooFar ? (0xFF000000 | COLOR_ROSE)
                : ratio > 0.80f ? ControlDeck.AERO_ORANGE : ControlDeck.AERO_CYAN;
            g.fill(barX, barY, barX + fillW, barY + 2, fillCol);
            if (fillW > 2) {
                g.fill(barX, barY, barX + fillW, barY + 1, argb(COLOR_CERAMIC, 96));
            }
        }
    }

    private static void emitCablePulses(VertexConsumer out, PoseStack.Pose pose,
                                        double ax, double ay, double az,
                                        double bx, double by, double bz,
                                        boolean trunk, int hash, double time, float distFade) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double lengthSq = dx * dx + dy * dy + dz * dz;
        if (lengthSq < 0.09) return;
        double length = Math.sqrt(lengthSq);
        double horiz = Math.hypot(dx, dz);
        double sag = Math.min(0.62, horiz * 0.033);

        int packets = length < 8.0 ? 1 : (length < 16.5 ? 2 : 3);
        double phaseOffset = ((hash >>> 4) & 1023) / 1024.0;
        // Uniform physical speed (~5.4 blocks/sec) along every span length
        double cyclesPerTick = 0.27 / Math.max(3.0, length);
        double basePhase = (time * cyclesPerTick + phaseOffset) % 1.0;

        int outerRgb = trunk ? COLOR_AMBER : COLOR_CYAN;
        int coreRgb = trunk ? 0xFFF3CF : 0xE7FAFF;
        float halfLen = (float) Math.clamp(0.28 + length * 0.012, 0.26, 0.52);
        float radius = trunk ? 0.056f : 0.048f;

        for (int p = 0; p < packets; p++) {
            double t = basePhase + (double) p / packets;
            if (t >= 1.0) t -= 1.0;

            float endFade = smoothstep(0.0f, 0.08f, (float) t) * smoothstep(1.0f, 0.92f, (float) t);
            float alpha = distFade * endFade;
            if (alpha <= 0.02f) continue;

            // Exact point on catenary sag curve
            float cx = (float) (ax + t * dx);
            float cy = (float) (ay + t * dy - 4.0 * sag * t * (1.0 - t));
            float cz = (float) (az + t * dz);

            // Analytical tangent d/dt of catenary
            double tx = dx;
            double ty = dy - 4.0 * sag * (1.0 - 2.0 * t);
            double tz = dz;
            double tLen = Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tLen < 1e-4) continue;
            float fx = (float) (tx / tLen);
            float fy = (float) (ty / tLen);
            float fz = (float) (tz / tLen);

            // Build orthonormal basis (U, V) perpendicular to tangent F
            float ux, uy, uz;
            if (Math.abs(fy) < 0.92f) {
                ux = fz;
                uy = 0.0f;
                uz = -fx;
            } else {
                ux = 0.0f;
                uy = -fz;
                uz = fy;
            }
            float uLen = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
            if (uLen < 1e-4f) continue;
            ux /= uLen;
            uy /= uLen;
            uz /= uLen;

            float vx = fy * uz - fz * uy;
            float vy = fz * ux - fx * uz;
            float vz = fx * uy - fy * ux;

            // Crossed-ribbon diamond + trailing plasma comet tail
            emitPacketRibbon(out, pose, cx, cy, cz, fx, fy, fz, ux, uy, uz,
                halfLen, radius, outerRgb, coreRgb, alpha);
            emitPacketRibbon(out, pose, cx, cy, cz, fx, fy, fz, vx, vy, vz,
                halfLen, radius, outerRgb, coreRgb, alpha);
        }
    }

    private static void emitPacketRibbon(VertexConsumer out, PoseStack.Pose pose,
                                         float cx, float cy, float cz,
                                         float fx, float fy, float fz,
                                         float sideX, float sideY, float sideZ,
                                         float halfLen, float r, int outerRgb, int coreRgb, float alpha) {
        int haloMid = argb(outerRgb, Math.round(185 * alpha));
        int haloTip = argb(outerRgb, 0);
        int coreCol = argb(coreRgb, Math.round(235 * alpha));
        int coreTip = argb(outerRgb, 0);

        // Outer tapered luminous diamond sheath (2 half-quads: bright center -> zero on all 4 edges)
        float hx = cx + fx * (halfLen * 0.65f), hy = cy + fy * (halfLen * 0.65f), hz = cz + fz * (halfLen * 0.65f);
        float tx = cx - fx * (halfLen * 1.45f), ty = cy - fy * (halfLen * 1.45f), tz = cz - fz * (halfLen * 1.45f);
        float px = sideX * r, py = sideY * r, pz = sideZ * r;

        out.addVertex(pose, cx, cy, cz).setColor(haloMid);
        out.addVertex(pose, hx, hy, hz).setColor(haloTip);
        out.addVertex(pose, cx + px, cy + py, cz + pz).setColor(haloTip);
        out.addVertex(pose, tx, ty, tz).setColor(haloTip);

        out.addVertex(pose, cx, cy, cz).setColor(haloMid);
        out.addVertex(pose, tx, ty, tz).setColor(haloTip);
        out.addVertex(pose, cx - px, cy - py, cz - pz).setColor(haloTip);
        out.addVertex(pose, hx, hy, hz).setColor(haloTip);

        // White-hot inner pulse core
        float cr = r * 0.52f;
        float chx = cx + fx * (halfLen * 0.42f), chy = cy + fy * (halfLen * 0.42f), chz = cz + fz * (halfLen * 0.42f);
        float ctx = cx - fx * (halfLen * 0.72f), cty = cy - fy * (halfLen * 0.72f), ctz = cz - fz * (halfLen * 0.72f);
        float cpx = sideX * cr, cpy = sideY * cr, cpz = sideZ * cr;

        out.addVertex(pose, cx, cy, cz).setColor(coreCol);
        out.addVertex(pose, chx, chy, chz).setColor(coreTip);
        out.addVertex(pose, cx + cpx, cy + cpy, cz + cpz).setColor(coreTip);
        out.addVertex(pose, ctx, cty, ctz).setColor(coreTip);

        out.addVertex(pose, cx, cy, cz).setColor(coreCol);
        out.addVertex(pose, ctx, cty, ctz).setColor(coreTip);
        out.addVertex(pose, cx - cpx, cy - cpy, cz - cpz).setColor(coreTip);
        out.addVertex(pose, chx, chy, chz).setColor(coreTip);
    }

    private static void emitTerminalGlow(VertexConsumer out, PoseStack.Pose pose,
                                         float cx, float cy, float cz, float r, int rgb, int alpha) {
        int mid = argb(rgb, alpha);
        int edge = argb(rgb, 0);
        // 3 orthogonal radial diamond planes (bright center fading smoothly to zero on all edges)
        // XY plane
        out.addVertex(pose, cx, cy, cz).setColor(mid);
        out.addVertex(pose, cx, cy + r, cz).setColor(edge);
        out.addVertex(pose, cx - r, cy, cz).setColor(edge);
        out.addVertex(pose, cx, cy - r, cz).setColor(edge);

        out.addVertex(pose, cx, cy, cz).setColor(mid);
        out.addVertex(pose, cx, cy - r, cz).setColor(edge);
        out.addVertex(pose, cx + r, cy, cz).setColor(edge);
        out.addVertex(pose, cx, cy + r, cz).setColor(edge);

        // YZ plane
        out.addVertex(pose, cx, cy, cz).setColor(mid);
        out.addVertex(pose, cx, cy + r, cz).setColor(edge);
        out.addVertex(pose, cx, cy, cz - r).setColor(edge);
        out.addVertex(pose, cx, cy - r, cz).setColor(edge);

        out.addVertex(pose, cx, cy, cz).setColor(mid);
        out.addVertex(pose, cx, cy - r, cz).setColor(edge);
        out.addVertex(pose, cx, cy, cz + r).setColor(edge);
        out.addVertex(pose, cx, cy + r, cz).setColor(edge);

        // XZ plane
        out.addVertex(pose, cx, cy, cz).setColor(mid);
        out.addVertex(pose, cx + r, cy, cz).setColor(edge);
        out.addVertex(pose, cx, cy, cz - r).setColor(edge);
        out.addVertex(pose, cx - r, cy, cz).setColor(edge);

        out.addVertex(pose, cx, cy, cz).setColor(mid);
        out.addVertex(pose, cx - r, cy, cz).setColor(edge);
        out.addVertex(pose, cx, cy, cz + r).setColor(edge);
        out.addVertex(pose, cx + r, cy, cz).setColor(edge);
    }

    private static void diamond(VertexConsumer out, PoseStack.Pose pose,
                                float cx, float cy, float cz, float r, float spin, int color, int alpha) {
        int red = (color >> 16) & 255, gr = (color >> 8) & 255, blue = color & 255;
        float c = (float) Math.cos(spin) * r;
        float s = (float) Math.sin(spin) * r;
        float x0 = cx + c, z0 = cz + s;
        float x1 = cx - s, z1 = cz + c;
        float x2 = cx - c, z2 = cz - s;
        float x3 = cx + s, z3 = cz - c;

        seg(out, pose, cx, cy + r, cz, x0, cy, z0, red, gr, blue, alpha);
        seg(out, pose, cx, cy + r, cz, x1, cy, z1, red, gr, blue, alpha);
        seg(out, pose, cx, cy + r, cz, x2, cy, z2, red, gr, blue, alpha);
        seg(out, pose, cx, cy + r, cz, x3, cy, z3, red, gr, blue, alpha);
        seg(out, pose, cx, cy - r, cz, x0, cy, z0, red, gr, blue, alpha);
        seg(out, pose, cx, cy - r, cz, x1, cy, z1, red, gr, blue, alpha);
        seg(out, pose, cx, cy - r, cz, x2, cy, z2, red, gr, blue, alpha);
        seg(out, pose, cx, cy - r, cz, x3, cy, z3, red, gr, blue, alpha);
        seg(out, pose, x0, cy, z0, x1, cy, z1, red, gr, blue, alpha);
        seg(out, pose, x1, cy, z1, x2, cy, z2, red, gr, blue, alpha);
        seg(out, pose, x2, cy, z2, x3, cy, z3, red, gr, blue, alpha);
        seg(out, pose, x3, cy, z3, x0, cy, z0, red, gr, blue, alpha);
    }

    private static void seg(VertexConsumer out, PoseStack.Pose pose, float x0, float y0, float z0,
                            float x1, float y1, float z1, int r, int g, int b, int a) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < 0.00001f) return;
        float nx = dx / d, ny = dy / d, nz = dz / d;
        out.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
        out.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
    }

    private static void cable(VertexConsumer out, PoseStack.Pose pose,
                              double ax, double ay, double az,
                              double bx, double by, double bz, int preview) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 0.001) return;
        int n = preview == 0
            ? Math.clamp((int) Math.ceil(length), 4, 24)
            : 2 * Math.clamp((int) Math.ceil(length * 1.6), 2, 48);
        double sag = Math.min(0.62, Math.hypot(dx, dz) * 0.033);
        int color = preview == 0 ? COLOR_CABLE : preview;
        int r = (color >> 16) & 255, g = (color >> 8) & 255, blue = color & 255;
        float x = (float) ax, y = (float) ay, z = (float) az;
        for (int i = 1; i <= n; i++) {
            double t = (double) i / n;
            float xx = (float) (ax + t * dx);
            float yy = (float) (ay + t * dy - 4.0 * sag * t * (1.0 - t));
            float zz = (float) (az + t * dz);
            if (preview == 0 || (i & 1) != 0) {
                seg(out, pose, x, y, z, xx, yy, zz, r, g, blue, 255);
            }
            x = xx;
            y = yy;
            z = zz;
        }
    }

    private static int hashWire(BlockPos a, BlockPos b) {
        int h = (a.getX() * 73856093) ^ (a.getY() * 19349663) ^ (a.getZ() * 83492791);
        h ^= (b.getX() * 297121507) ^ (b.getY() * 486187739) ^ (b.getZ() * 15485863);
        return h;
    }

    private static void discard(BufferBuilder buf) {
        try {
            MeshData d = buf.build();
            if (d != null) d.close();
        } catch (Throwable ignored) {}
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Math.clamp((x - edge0) / (edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private static int argb(int rgb, int alpha) {
        return (Math.clamp(alpha, 0, 255) << 24) | (rgb & 0x00FFFFFF);
    }

    private static int blendRgb(int a, int b, float t) {
        t = Math.clamp(t, 0.0f, 1.0f);
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (ar + (br - ar) * t) << 16)
            | ((int) (ag + (bg - ag) * t) << 8)
            | (int) (ab + (bb - ab) * t);
    }
}
