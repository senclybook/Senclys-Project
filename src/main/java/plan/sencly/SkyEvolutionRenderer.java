package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Pure client-side, zero-Mixin, zero-TPS "Sky Evolution" (天穹演进) celestial dome renderer.
 * Dynamically evolves the surface sky across 6 civilization epochs synchronized via {@link OrbitView}:
 * 1. Survey satellites  2. Low-orbit ring & drydock with dusk terminator port lights
 * 3. Planetary freight streams  4. Solar sail band & interstellar star-lanes
 * 5. Dual-inclination Dyson lattice  6. Endgame stellar aurora & singularity halo
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class SkyEvolutionRenderer {
    private static final int CYAN = 0x5CEEE6, ICE = 0xB8F4FF, GOLD = 0xFFCA6B,
        AMBER = 0xFF9E44, STEEL = 0x506D85, VIOLET = 0xB88CFF, EMERALD = 0x56F2B8;

    private SkyEvolutionRenderer() {}

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        OrbitView.clear();
    }

    @SubscribeEvent
    public static void renderSky(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        int detail = OrbitalPreferences.detail();
        if (detail <= 0) return;

        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (event.getCamera().getFluidInCamera() != FogType.NONE) return;
        if (!mc.level.dimensionType().hasSkyLight()) return;
        if (SectorAtlas.SPACE.equals(mc.level.dimension().location().toString())) return;

        SkyEpoch.State sky = OrbitView.sky();
        if (sky.flags() == 0) return;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float rainFade = Math.clamp(1.0f - mc.level.getRainLevel(partial) * 0.85f, 0.0f, 1.0f);
        if (rainFade < 0.05f) return;

        double time = mc.level.getGameTime() + partial;
        double sunAngle = mc.level.getSunAngle(partial);
        double sunX = -Math.sin(sunAngle);
        double sunY = Math.cos(sunAngle);
        float night = SkyEpoch.nightFactor(sunY);
        boolean fine = detail >= 2;

        PoseStack pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.mulPose(event.getModelViewMatrix());
        try {
            PoseStack.Pose mat = pose.last();
            VertexConsumer out = buffers.getBuffer(RenderType.debugQuads());

            if (sky.has(SkyEpoch.FLAG_ORBIT_RING)) {
                drawOrbitRingAndDrydock(out, mat, time, sunX, sunY, night, rainFade, fine);
            }
            if (sky.has(SkyEpoch.FLAG_BEACONS)) {
                drawSurveySatellites(out, mat, time, night, rainFade, fine);
            }
            if (sky.has(SkyEpoch.FLAG_FREIGHT)) {
                drawFreightStreams(out, mat, time, night, rainFade, fine, sky.collectors());
            }
            if (sky.has(SkyEpoch.FLAG_STAR_LANES)) {
                drawSailBandAndStarLanes(out, mat, time, sunX, sunY, night, rainFade, fine, sky.systems(), sky.sails());
            }
            if (sky.has(SkyEpoch.FLAG_DYSON_LATTICE)) {
                drawDysonLattice(out, mat, time, sunX, sunY, night, rainFade, fine, sky.nodes());
            }
            if (sky.has(SkyEpoch.FLAG_STELLAR_AURORA)) {
                drawStellarAurora(out, mat, time, night, rainFade, fine);
            }
        } finally {
            buffers.endBatch(RenderType.debugQuads());
            pose.popPose();
        }
    }

    // ---- Stage 1: High-altitude orbital survey beacons ----
    private static void drawSurveySatellites(VertexConsumer out, PoseStack.Pose mat, double time,
                                             float night, float rainFade, boolean fine) {
        int count = fine ? 5 : 3;
        float alphaBase = (0.28f + 0.68f * night) * rainFade;
        for (int i = 0; i < count; i++) {
            double inc = Math.toRadians(28 + i * 19);
            double lon = Math.toRadians(i * 72 + 15);
            double speed = 0.00055 + i * 0.00014;
            double theta = i * 1.45 + time * speed;
            Vec3 p = orbitPoint(theta, inc, lon, 108.0);
            if (p.y < 6.0) continue;
            Vec3 tail = orbitPoint(theta - (fine ? 0.075 : 0.05), inc, lon, 108.0);
            int color = (i % 2 == 0) ? CYAN : GOLD;
            drawRibbon(out, mat, tail, p, fine ? 0.34 : 0.28, color, alphaBase * 0.55f);
            drawStarDot(out, mat, p, fine ? 0.95 : 0.75, ICE, alphaBase);
            if (fine) {
                float pulse = 0.72f + 0.28f * (float) Math.sin(time * 0.12 + i * 2.1);
                drawStarDot(out, mat, p, 2.05 * pulse, color, alphaBase * 0.24f);
            }
        }
    }

    // ---- Stage 2: Low-orbit ring & orbital shipyard with planetary shadow terminator lights ----
    private static void drawOrbitRingAndDrydock(VertexConsumer out, PoseStack.Pose mat, double time,
                                                double sunX, double sunY, float night, float rainFade, boolean fine) {
        double inc = Math.toRadians(22.0);
        double lon = Math.toRadians(18.0);
        double radius = 104.0;
        int segs = fine ? 84 : 44;

        Vec3 prev = orbitPoint(0.0, inc, lon, radius);
        for (int i = 1; i <= segs; i++) {
            double theta = (Math.PI * 2.0 * i) / segs;
            Vec3 cur = orbitPoint(theta, inc, lon, radius);
            Vec3 mid = prev.lerp(cur, 0.5);
            if (mid.y > -4.0) {
                double dotSun = (mid.x * sunX + mid.y * sunY) / radius;
                float glow = SkyEpoch.duskRingGlow(sunY, dotSun);
                float horizonFade = (float) Math.clamp((mid.y + 4.0) / 14.0, 0.0, 1.0);
                float alpha = (0.16f + 0.52f * glow) * horizonFade * rainFade;
                int tint = blendRgb(STEEL, CYAN, glow);
                drawRibbon(out, mat, prev, cur, fine ? 0.62 : 0.48, tint, alpha);

                // Terminator port beacon lights ignite smoothly on the dark/dusk half of the orbital ring
                if (fine && (i % 3 == 0) && glow > 0.35f) {
                    int lamp = (i % 6 == 0) ? GOLD : CYAN;
                    drawStarDot(out, mat, mid, 0.72, lamp, alpha * 0.95f);
                }
            }
            prev = cur;
        }

        // Orbital Drydock station silhouette drifting slowly along the ring
        double dockTheta = Math.PI * 0.36 + time * 0.00018;
        Vec3 dock = orbitPoint(dockTheta, inc, lon, radius - 1.5);
        if (dock.y > 4.0) {
            Vec3 ahead = orbitPoint(dockTheta + 0.045, inc, lon, radius - 1.5);
            Vec3 behind = orbitPoint(dockTheta - 0.045, inc, lon, radius - 1.5);
            float stationAlpha = (0.36f + 0.60f * night) * rainFade;
            drawRibbon(out, mat, behind, ahead, fine ? 1.55 : 1.15, STEEL, stationAlpha);
            drawRibbon(out, mat, behind.lerp(dock, 0.25), ahead.lerp(dock, 0.25), fine ? 0.65 : 0.5, CYAN, stationAlpha * 0.9f);
            drawStarDot(out, mat, dock, fine ? 1.6 : 1.2, GOLD, stationAlpha);
            if (fine) {
                drawStarDot(out, mat, ahead, 0.95, CYAN, stationAlpha * 0.85f);
                drawStarDot(out, mat, behind, 0.95, CYAN, stationAlpha * 0.85f);
            }
        }
    }

    // ---- Stage 3: Bidirectional planetary & orbital collector freight streams ----
    private static void drawFreightStreams(VertexConsumer out, PoseStack.Pose mat, double time,
                                           float night, float rainFade, boolean fine, int collectors) {
        double inc = Math.toRadians(22.0);
        double lon = Math.toRadians(18.0);
        int ships = fine ? 14 : 7;
        float alpha = (0.30f + 0.66f * night) * rainFade;

        for (int i = 0; i < ships; i++) {
            boolean outbound = (i % 2 == 0);
            double dir = outbound ? 1.0 : -1.0;
            double band = outbound ? 102.5 : 105.5;
            double speed = 0.00085 + (i % 3) * 0.00022;
            double theta = i * (Math.PI * 2.0 / ships) + dir * time * speed;
            Vec3 p = orbitPoint(theta, inc, lon, band);
            if (p.y < 3.0) continue;
            Vec3 tail = orbitPoint(theta - dir * (fine ? 0.065 : 0.045), inc, lon, band);
            int color = outbound ? CYAN : AMBER;
            drawRibbon(out, mat, tail, p, fine ? 0.36 : 0.28, color, alpha * 0.72f);
            drawStarDot(out, mat, p, fine ? 0.82 : 0.65, ICE, alpha);
        }

        // Extra high-altitude golden-cyan collector trails if gas-giant orbital collectors are deployed
        if (collectors > 0) {
            int extra = Math.min(collectors, fine ? 6 : 3);
            for (int i = 0; i < extra; i++) {
                double theta = i * 1.12 - time * 0.00042;
                Vec3 p = orbitPoint(theta, Math.toRadians(48.0), Math.toRadians(105.0), 112.0);
                if (p.y < 8.0) continue;
                Vec3 tail = orbitPoint(theta + 0.08, Math.toRadians(48.0), Math.toRadians(105.0), 112.0);
                drawRibbon(out, mat, tail, p, 0.34, EMERALD, alpha * 0.65f);
                drawStarDot(out, mat, p, 0.9, GOLD, alpha * 0.95f);
            }
        }
    }

    // ---- Stage 4: Ecliptic solar sail halo + interstellar star-lanes ----
    private static void drawSailBandAndStarLanes(VertexConsumer out, PoseStack.Pose mat, double time,
                                                 double sunX, double sunY, float night, float rainFade,
                                                 boolean fine, int systems, int sails) {
        // 4A. Golden ecliptic solar sail shimmer band (scales smoothly with launched sail count)
        if (sails > 0) {
            int marks = Math.min(fine ? 54 : 24, 12 + sails / 12);
            float sailAlpha = (0.28f + 0.62f * night) * rainFade;
            for (int i = 0; i < marks; i++) {
                double theta = i * (Math.PI * 2.0 / marks) + time * 0.00048;
                double inc = Math.toRadians(12.0 + (i % 3) * 4.5);
                Vec3 p = orbitPoint(theta, inc, Math.toRadians(40.0), 110.0);
                if (p.y < 5.0) continue;
                Vec3 ahead = orbitPoint(theta + 0.032, inc, Math.toRadians(40.0), 110.0);
                int tint = (i % 4 == 0) ? CYAN : GOLD;
                drawRibbon(out, mat, p, ahead, fine ? 0.42 : 0.30, tint, sailAlpha * 0.78f);
            }
        }

        // 4B. Interstellar Star-Lane luminous highways across the night sky (1..3 lanes by discovered systems)
        int lanes = Math.clamp(systems - 1, 1, 3);
        float laneVis = (0.14f + 0.82f * night) * rainFade;
        double[][] laneParams = {
            { 62.0, -35.0, 0.00028 },
            { 74.0,  58.0, -0.00024 },
            { 52.0, 138.0, 0.00032 }
        };
        int segs = fine ? 36 : 20;
        for (int l = 0; l < lanes; l++) {
            double inc = Math.toRadians(laneParams[l][0]);
            double lon = Math.toRadians(laneParams[l][1]);
            double speed = laneParams[l][2];
            int primary = (l == 2) ? VIOLET : (l == 1 ? GOLD : CYAN);

            Vec3 prev = orbitPoint(0.15, inc, lon, 114.0);
            for (int i = 1; i <= segs; i++) {
                double theta = 0.15 + (Math.PI - 0.30) * i / segs;
                Vec3 cur = orbitPoint(theta, inc, lon, 114.0);
                Vec3 mid = prev.lerp(cur, 0.5);
                if (mid.y > 6.0) {
                    float arcFade = (float) Math.sin(Math.PI * i / segs);
                    drawRibbon(out, mat, prev, cur, fine ? 0.55 : 0.40, primary, laneVis * 0.42f * arcFade);
                    if (fine) {
                        drawRibbon(out, mat, prev, cur, 1.45, VIOLET, laneVis * 0.11f * arcFade);
                    }
                }
                prev = cur;
            }

            // Warp pulses racing along the star-lane
            int pulses = fine ? 3 : 1;
            for (int pIdx = 0; pIdx < pulses; pIdx++) {
                double frac = ((time * Math.abs(speed) * 4.5 + pIdx * (1.0 / pulses)) % 1.0);
                if (speed < 0) frac = 1.0 - frac;
                double theta = 0.18 + (Math.PI - 0.36) * frac;
                Vec3 pt = orbitPoint(theta, inc, lon, 113.2);
                Vec3 tail = orbitPoint(theta - Math.signum(speed) * 0.08, inc, lon, 113.2);
                if (pt.y > 6.0) {
                    drawRibbon(out, mat, tail, pt, fine ? 0.48 : 0.35, ICE, laneVis * 0.85f);
                    drawStarDot(out, mat, pt, fine ? 1.35 : 1.0, primary, laneVis * 0.95f);
                }
            }
        }
    }

    // ---- Stage 5: Dual-inclination Dyson structural lattice & pulsing energy nodes ----
    private static void drawDysonLattice(VertexConsumer out, PoseStack.Pose mat, double time,
                                         double sunX, double sunY, float night, float rainFade,
                                         boolean fine, int builtNodes) {
        float vis = (0.24f + 0.68f * night) * rainFade;
        int rings = fine ? 2 : 1;
        int segs = fine ? 64 : 32;
        double[] incs = { Math.toRadians(40.0), Math.toRadians(-36.0) };
        double[] lons = { Math.toRadians(65.0), Math.toRadians(145.0) };

        for (int r = 0; r < rings; r++) {
            double rad = 109.0 + r * 2.5;
            double spin = time * (r == 0 ? 0.00012 : -0.00010);
            Vec3 prev = orbitPoint(spin, incs[r], lons[r], rad);
            for (int i = 1; i <= segs; i++) {
                double theta = spin + (Math.PI * 2.0 * i) / segs;
                Vec3 cur = orbitPoint(theta, incs[r], lons[r], rad);
                Vec3 mid = prev.lerp(cur, 0.5);
                if (mid.y > 2.0) {
                    float hFade = (float) Math.clamp((mid.y - 2.0) / 14.0, 0.0, 1.0);
                    drawRibbon(out, mat, prev, cur, fine ? 0.48 : 0.36, GOLD, vis * 0.42f * hFade);
                    if (i % (fine ? 8 : 6) == 0) {
                        float pulse = 0.78f + 0.22f * (float) Math.sin(time * 0.08 + i + r * 2.0);
                        int nodeCol = (builtNodes > 0) ? CYAN : AMBER;
                        drawStarDot(out, mat, mid, (fine ? 1.55 : 1.15) * pulse, nodeCol, vis * 0.85f * hFade);
                        if (fine) {
                            drawStarDot(out, mat, mid, 2.9 * pulse, GOLD, vis * 0.20f * hFade);
                        }
                    }
                }
                prev = cur;
            }
        }
    }

    // ---- Stage 6: Endgame Stellar Singularity Aurora curtain across the high sky ----
    private static void drawStellarAurora(VertexConsumer out, PoseStack.Pose mat, double time,
                                          float night, float rainFade, boolean fine) {
        float vis = (0.12f + 0.88f * night) * rainFade;
        if (vis < 0.08f) return;

        int ribbons = fine ? 2 : 1;
        int steps = fine ? 40 : 22;
        for (int r = 0; r < ribbons; r++) {
            double baseElev = Math.toRadians(44.0 + r * 14.0);
            double rad = 116.0 - r * 2.0;
            Vec3 prevTop = null, prevBot = null;
            for (int i = 0; i <= steps; i++) {
                double az = (Math.PI * 2.0 * i) / steps;
                double wave = Math.sin(az * 3.0 + time * 0.015 + r * 1.7) * 0.11
                    + Math.cos(az * 5.0 - time * 0.011) * 0.06;
                double elev = baseElev + wave;
                double bandHeight = 0.08 + 0.035 * Math.sin(az * 4.0 + time * 0.02);

                Vec3 bot = domePoint(az, elev, rad);
                Vec3 top = domePoint(az, elev + bandHeight, rad);
                if (prevTop != null) {
                    float shimmer = 0.65f + 0.35f * (float) Math.sin(az * 2.0 + time * 0.025 + r);
                    int colBot = (r == 0) ? EMERALD : CYAN;
                    int colTop = (r == 0) ? VIOLET : GOLD;
                    float aBot = vis * 0.24f * shimmer;
                    float aTop = vis * 0.04f * shimmer;
                    // Double-sided translucent aurora ribbon segment
                    emitGradientQuad(out, mat, prevBot, bot, top, prevTop, colBot, aBot, colTop, aTop);
                }
                prevBot = bot;
                prevTop = top;
            }
        }
    }

    private static Vec3 orbitPoint(double angle, double incRad, double lonRad, double radius) {
        DysonMath.Point p = DysonMath.point(angle, incRad, lonRad);
        return new Vec3(p.x() * radius, p.y() * radius, p.z() * radius);
    }

    private static Vec3 domePoint(double azimuth, double elevation, double radius) {
        double cosE = Math.cos(elevation);
        return new Vec3(Math.cos(azimuth) * cosE * radius, Math.sin(elevation) * radius, Math.sin(azimuth) * cosE * radius);
    }

    private static void drawRibbon(VertexConsumer out, PoseStack.Pose mat, Vec3 a, Vec3 b,
                                   double halfWidth, int rgb, float alpha) {
        if (alpha <= 0.005f) return;
        Vec3 dir = b.subtract(a);
        if (dir.lengthSqr() < 1e-6) return;
        Vec3 toOrigin = a.lerp(b, 0.5).scale(-1.0).normalize();
        Vec3 side = dir.cross(toOrigin);
        if (side.lengthSqr() < 1e-6) return;
        side = side.normalize().scale(halfWidth);
        emitDoubleQuad(out, mat, a.subtract(side), b.subtract(side), b.add(side), a.add(side), rgb, alpha);
    }

    private static void drawStarDot(VertexConsumer out, PoseStack.Pose mat, Vec3 center,
                                    double halfSize, int rgb, float alpha) {
        if (alpha <= 0.005f) return;
        Vec3 toOrigin = center.scale(-1.0).normalize();
        Vec3 ref = Math.abs(toOrigin.y) > 0.96 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
        Vec3 right = toOrigin.cross(ref).normalize().scale(halfSize);
        Vec3 up = right.cross(toOrigin).normalize().scale(halfSize);
        emitDoubleQuad(out, mat,
            center.subtract(right).subtract(up),
            center.add(right).subtract(up),
            center.add(right).add(up),
            center.subtract(right).add(up),
            rgb, alpha);
    }

    private static void emitDoubleQuad(VertexConsumer out, PoseStack.Pose mat,
                                       Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, int rgb, float alpha) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int a = Math.clamp((int) (alpha * 255f), 0, 255);
        out.addVertex(mat, (float) p0.x, (float) p0.y, (float) p0.z).setColor(r, g, b, a);
        out.addVertex(mat, (float) p1.x, (float) p1.y, (float) p1.z).setColor(r, g, b, a);
        out.addVertex(mat, (float) p2.x, (float) p2.y, (float) p2.z).setColor(r, g, b, a);
        out.addVertex(mat, (float) p3.x, (float) p3.y, (float) p3.z).setColor(r, g, b, a);
        out.addVertex(mat, (float) p3.x, (float) p3.y, (float) p3.z).setColor(r, g, b, a);
        out.addVertex(mat, (float) p2.x, (float) p2.y, (float) p2.z).setColor(r, g, b, a);
        out.addVertex(mat, (float) p1.x, (float) p1.y, (float) p1.z).setColor(r, g, b, a);
        out.addVertex(mat, (float) p0.x, (float) p0.y, (float) p0.z).setColor(r, g, b, a);
    }

    private static void emitGradientQuad(VertexConsumer out, PoseStack.Pose mat,
                                         Vec3 b0, Vec3 b1, Vec3 t1, Vec3 t0,
                                         int rgbBot, float alphaBot, int rgbTop, float alphaTop) {
        int rb = (rgbBot >> 16) & 255, gb = (rgbBot >> 8) & 255, bb = rgbBot & 255;
        int ab = Math.clamp((int) (alphaBot * 255f), 0, 255);
        int rt = (rgbTop >> 16) & 255, gt = (rgbTop >> 8) & 255, bt = rgbTop & 255;
        int at = Math.clamp((int) (alphaTop * 255f), 0, 255);
        out.addVertex(mat, (float) b0.x, (float) b0.y, (float) b0.z).setColor(rb, gb, bb, ab);
        out.addVertex(mat, (float) b1.x, (float) b1.y, (float) b1.z).setColor(rb, gb, bb, ab);
        out.addVertex(mat, (float) t1.x, (float) t1.y, (float) t1.z).setColor(rt, gt, bt, at);
        out.addVertex(mat, (float) t0.x, (float) t0.y, (float) t0.z).setColor(rt, gt, bt, at);
        out.addVertex(mat, (float) t0.x, (float) t0.y, (float) t0.z).setColor(rt, gt, bt, at);
        out.addVertex(mat, (float) t1.x, (float) t1.y, (float) t1.z).setColor(rt, gt, bt, at);
        out.addVertex(mat, (float) b1.x, (float) b1.y, (float) b1.z).setColor(rb, gb, bb, ab);
        out.addVertex(mat, (float) b0.x, (float) b0.y, (float) b0.z).setColor(rb, gb, bb, ab);
    }

    private static int blendRgb(int a, int b, float t) {
        float c = Math.clamp(t, 0.0f, 1.0f);
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        int r = (int) (ar + (br - ar) * c);
        int g = (int) (ag + (bg - ag) * c);
        int bl = (int) (ab + (bb - ab) * c);
        return (r << 16) | (g << 8) | bl;
    }
}
