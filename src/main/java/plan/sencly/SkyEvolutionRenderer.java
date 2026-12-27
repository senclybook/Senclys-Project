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
 * Pure client-side, zero-Mixin, zero-TPS "Sky Evolution" (天穹演进) renderer driven 1-to-1 by REAL player
 * achievements and live world counts from {@link OrbitView#sky()}:
 * - Exact satellite count from real built Research Tower / Chart Survey / Shipyard Test
 * - Orbital ring growing strictly in 1/3 -> 2/3 -> 3/3 construction arcs as real logistics come online
 * - Exact live in-flight freight streaks (0 in-flight = 0 streaks) & exact deployed Orbital Collector trails
 * - Star-lanes ONLY for genuinely visited exoplanets & star systems (0 visited = 0 lanes)
 * - Solar sail band ONLY when real unexpired sails > 0, scaling dynamically with live sail count
 * - Dyson structural arc ONLY when real completed nodes > 0, closing segment-by-segment by real completion %
 * - Endgame Stellar Aurora ONLY after actually building & running the 9x9x9 Artificial Star Reactor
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
        if (!sky.anyVisible()) return;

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

            if (sky.ringArcs() > 0) {
                drawOrbitRingAndDrydock(out, mat, time, sunX, sunY, night, rainFade, fine, sky.ringArcs());
            }
            if (sky.satellites() > 0) {
                drawSurveySatellites(out, mat, time, night, rainFade, fine, sky.satellites());
            }
            if (sky.activeFlights() > 0 || sky.collectors() > 0) {
                drawLiveFreightAndCollectors(out, mat, time, night, rainFade, fine, sky.activeFlights(), sky.collectors());
            }
            if (sky.sails() > 0) {
                drawLiveSolarSailBand(out, mat, time, night, rainFade, fine, sky.sails());
            }
            if (sky.visitedLanes() > 0) {
                drawVisitedStarLanes(out, mat, time, night, rainFade, fine, sky.visitedLanes(), sky.activeFlights() > 0);
            }
            if (sky.builtNodes() > 0) {
                drawRealDysonArc(out, mat, time, night, rainFade, fine, sky.builtNodes(), sky.dysonCompletion());
            }
            if (sky.starReactor()) {
                drawStellarAurora(out, mat, time, night, rainFade, fine);
            }
        } finally {
            buffers.endBatch(RenderType.debugQuads());
            pose.popPose();
        }
    }

    // ---- 1. Exact count of real orbital survey satellites (1..3) ----
    private static void drawSurveySatellites(VertexConsumer out, PoseStack.Pose mat, double time,
                                             float night, float rainFade, boolean fine, int count) {
        int n = Math.clamp(count, 1, 3);
        float alphaBase = (0.28f + 0.68f * night) * rainFade;
        for (int i = 0; i < n; i++) {
            double inc = Math.toRadians(30 + i * 24);
            double lon = Math.toRadians(i * 118 + 15);
            double speed = 0.00055 + i * 0.00016;
            double theta = i * 2.1 + time * speed;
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

    // ---- 2. Orbital Drydock & real 1/3 -> 2/3 -> 3/3 ring closure with dusk shadow port lights ----
    private static void drawOrbitRingAndDrydock(VertexConsumer out, PoseStack.Pose mat, double time,
                                                double sunX, double sunY, float night, float rainFade,
                                                boolean fine, int ringArcs) {
        double inc = Math.toRadians(22.0);
        double lon = Math.toRadians(18.0);
        double radius = 104.0;
        double dockTheta = Math.PI * 0.36 + time * 0.00018;

        // Ring grows outward symmetrically from the real Orbital Drydock: 1/3 -> 2/3 -> full 360 deg
        double span = ringArcs >= 3 ? Math.PI * 2.0 : (ringArcs == 2 ? Math.PI * 1.33 : Math.PI * 0.66);
        double startTheta = dockTheta - span * 0.5;
        int segs = Math.max(12, (int) Math.round((fine ? 84 : 44) * (span / (Math.PI * 2.0))));

        Vec3 prev = orbitPoint(startTheta, inc, lon, radius);
        for (int i = 1; i <= segs; i++) {
            double theta = startTheta + span * i / segs;
            Vec3 cur = orbitPoint(theta, inc, lon, radius);
            Vec3 mid = prev.lerp(cur, 0.5);
            if (mid.y > -4.0) {
                double dotSun = (mid.x * sunX + mid.y * sunY) / radius;
                float glow = SkyEpoch.duskRingGlow(sunY, dotSun);
                float horizonFade = (float) Math.clamp((mid.y + 4.0) / 14.0, 0.0, 1.0);
                float alpha = (0.16f + 0.52f * glow) * horizonFade * rainFade;
                int tint = blendRgb(STEEL, CYAN, glow);
                drawRibbon(out, mat, prev, cur, fine ? 0.62 : 0.48, tint, alpha);

                if (fine && (i % 3 == 0) && glow > 0.35f) {
                    int lamp = (i % 6 == 0) ? GOLD : CYAN;
                    drawStarDot(out, mat, mid, 0.72, lamp, alpha * 0.95f);
                }
            }
            prev = cur;
        }

        // Construction endpoint beacons when ring is still under assembly (arc 1 or 2)
        if (ringArcs < 3) {
            float tipAlpha = (0.45f + 0.50f * night) * rainFade;
            for (double endT : new double[] { startTheta, startTheta + span }) {
                Vec3 tip = orbitPoint(endT, inc, lon, radius);
                if (tip.y > 0.0) drawStarDot(out, mat, tip, fine ? 1.25 : 0.95, AMBER, tipAlpha);
            }
        }

        // Orbital Drydock silhouette
        Vec3 dock = orbitPoint(dockTheta, inc, lon, radius - 1.5);
        if (dock.y > 4.0) {
            Vec3 ahead = orbitPoint(dockTheta + 0.045, inc, lon, radius - 1.5);
            Vec3 behind = orbitPoint(dockTheta - 0.045, inc, lon, radius - 1.5);
            float stationAlpha = (0.36f + 0.60f * night) * rainFade;
            drawRibbon(out, mat, behind, ahead, fine ? 1.55 : 1.15, STEEL, stationAlpha);
            drawRibbon(out, mat, behind.lerp(dock, 0.25), ahead.lerp(dock, 0.25), fine ? 0.65 : 0.5, CYAN, stationAlpha * 0.9f);
            drawStarDot(out, mat, dock, fine ? 1.6 : 1.2, GOLD, stationAlpha);
        }
    }

    // ---- 3. 1-to-1 live in-flight freight streaks & deployed Orbital Collector trails ----
    private static void drawLiveFreightAndCollectors(VertexConsumer out, PoseStack.Pose mat, double time,
                                                     float night, float rainFade, boolean fine,
                                                     int activeFlights, int collectors) {
        double inc = Math.toRadians(22.0);
        double lon = Math.toRadians(18.0);
        float alpha = (0.32f + 0.64f * night) * rainFade;

        int ships = Math.min(activeFlights, fine ? 16 : 8);
        for (int i = 0; i < ships; i++) {
            boolean outbound = (i % 2 == 0);
            double dir = outbound ? 1.0 : -1.0;
            double band = outbound ? 102.5 : 105.5;
            double speed = 0.00085 + (i % 3) * 0.00022;
            double theta = i * (Math.PI * 2.0 / Math.max(1, ships)) + dir * time * speed;
            Vec3 p = orbitPoint(theta, inc, lon, band);
            if (p.y < 3.0) continue;
            Vec3 tail = orbitPoint(theta - dir * (fine ? 0.065 : 0.045), inc, lon, band);
            int color = outbound ? CYAN : AMBER;
            drawRibbon(out, mat, tail, p, fine ? 0.36 : 0.28, color, alpha * 0.72f);
            drawStarDot(out, mat, p, fine ? 0.82 : 0.65, ICE, alpha);
        }

        int colCount = Math.min(collectors, fine ? 12 : 6);
        for (int i = 0; i < colCount; i++) {
            double theta = i * (Math.PI * 2.0 / Math.max(1, colCount)) - time * 0.00042;
            Vec3 p = orbitPoint(theta, Math.toRadians(48.0), Math.toRadians(105.0), 112.0);
            if (p.y < 8.0) continue;
            Vec3 tail = orbitPoint(theta + 0.08, Math.toRadians(48.0), Math.toRadians(105.0), 112.0);
            drawRibbon(out, mat, tail, p, 0.34, EMERALD, alpha * 0.68f);
            drawStarDot(out, mat, p, 0.9, GOLD, alpha * 0.95f);
        }
    }

    // ---- 4A. Real unexpired Solar Sail shimmer band (scales directly with live sails) ----
    private static void drawLiveSolarSailBand(VertexConsumer out, PoseStack.Pose mat, double time,
                                              float night, float rainFade, boolean fine, int sails) {
        int marks = Math.min(fine ? 64 : 28, Math.max(2, sails / 4));
        float densityBoost = Math.clamp(0.45f + sails / 300.0f, 0.45f, 1.0f);
        float sailAlpha = (0.25f + 0.65f * night) * rainFade * densityBoost;
        for (int i = 0; i < marks; i++) {
            double theta = i * (Math.PI * 2.0 / marks) + time * 0.00048;
            double inc = Math.toRadians(12.0 + (i % 3) * 4.5);
            Vec3 p = orbitPoint(theta, inc, Math.toRadians(40.0), 110.0);
            if (p.y < 5.0) continue;
            Vec3 ahead = orbitPoint(theta + 0.032, inc, Math.toRadians(40.0), 110.0);
            int tint = (i % 4 == 0) ? CYAN : GOLD;
            drawRibbon(out, mat, p, ahead, fine ? 0.42 : 0.30, tint, sailAlpha * 0.80f);
        }
    }

    // ---- 4B. Interstellar Star-Lanes strictly for genuinely visited star systems (1..3) ----
    private static void drawVisitedStarLanes(VertexConsumer out, PoseStack.Pose mat, double time,
                                             float night, float rainFade, boolean fine,
                                             int visitedLanes, boolean hasLiveTraffic) {
        int lanes = Math.clamp(visitedLanes, 1, 3);
        float laneVis = (0.14f + 0.82f * night) * rainFade;
        double[][] laneParams = {
            { 62.0, -35.0,  0.00028 }, // System 0 exoplanets (cyan)
            { 74.0,  58.0, -0.00024 }, // 2nd star system (gold)
            { 52.0, 138.0,  0.00032 }  // Exotic neutron / black-hole system (violet)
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

            if (hasLiveTraffic) {
                int pulses = fine ? 2 : 1;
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
    }

    // ---- 5. Real Dyson structural arc closing segment-by-segment by actual builtNodes / totalSlots ----
    private static void drawRealDysonArc(VertexConsumer out, PoseStack.Pose mat, double time,
                                         float night, float rainFade, boolean fine,
                                         int builtNodes, float completion) {
        float vis = (0.24f + 0.68f * night) * rainFade;
        int rings = (fine && completion >= 0.4f) ? 2 : 1;
        double span = Math.PI * 2.0 * completion;
        double[] incs = { Math.toRadians(40.0), Math.toRadians(-36.0) };
        double[] lons = { Math.toRadians(65.0), Math.toRadians(145.0) };

        for (int r = 0; r < rings; r++) {
            double rad = 109.0 + r * 2.5;
            double spin = time * (r == 0 ? 0.00012 : -0.00010);
            int segs = Math.max(4, (int) Math.round((fine ? 64 : 32) * completion));
            int nodeStride = Math.max(1, segs / Math.max(1, Math.min(builtNodes, fine ? 16 : 8)));
            Vec3 prev = orbitPoint(spin, incs[r], lons[r], rad);
            for (int i = 1; i <= segs; i++) {
                double theta = spin + span * i / segs;
                Vec3 cur = orbitPoint(theta, incs[r], lons[r], rad);
                Vec3 mid = prev.lerp(cur, 0.5);
                if (mid.y > 2.0) {
                    float hFade = (float) Math.clamp((mid.y - 2.0) / 14.0, 0.0, 1.0);
                    drawRibbon(out, mat, prev, cur, fine ? 0.50 : 0.38, GOLD, vis * 0.46f * hFade);
                    if (i % nodeStride == 0) {
                        float pulse = 0.78f + 0.22f * (float) Math.sin(time * 0.08 + i + r * 2.0);
                        drawStarDot(out, mat, mid, (fine ? 1.55 : 1.15) * pulse, CYAN, vis * 0.88f * hFade);
                        if (fine) drawStarDot(out, mat, mid, 2.9 * pulse, GOLD, vis * 0.22f * hFade);
                    }
                }
                prev = cur;
            }
        }
    }

    // ---- 6. Endgame Stellar Singularity Aurora (ONLY after operating Artificial Star Reactor) ----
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
                    emitGradientQuad(out, mat, prevBot, bot, top, prevTop, colBot, vis * 0.24f * shimmer, colTop, vis * 0.04f * shimmer);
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
