package plan.sencly;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import java.lang.ref.WeakReference;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Short-lived view of the nearby legs. Never adds entities, particles or chunk tickets. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class FreightArcRenderer {
    private FreightArcRenderer() {}

    private static final int MAX_VISIBLE = FreightNet.Nearest.LIMIT;
    private static final float SQRT_HALF = 0.70710677f;

    // Reusable per-frame staging arrays for zero-allocation single-pass VFX flushing
    private static final double[] RX = new double[MAX_VISIBLE];
    private static final double[] RY = new double[MAX_VISIBLE];
    private static final double[] RZ = new double[MAX_VISIBLE];
    private static final double[] DIST_SQ = new double[MAX_VISIBLE];
    private static final float[] YAW = new float[MAX_VISIBLE];
    private static final float[] PITCH = new float[MAX_VISIBLE];
    private static final float[] CLOCK = new float[MAX_VISIBLE];
    private static final float[] FRAC = new float[MAX_VISIBLE];
    private static final int[] STAGE = new int[MAX_VISIBLE];
    private static final boolean[] VESSEL = new boolean[MAX_VISIBLE];
    private static final boolean[] SHUTTLE = new boolean[MAX_VISIBLE];

    private static WeakReference<ClientLevel> owner = new WeakReference<>(null);
    private static List<FreightNet.Flight> flights = List.of();
    private static long received;

    private static final class PlumePass extends RenderType {
        private PlumePass() {
            super("", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
        }

        static final RenderType TYPE = create(
            "sencly_freight_ion_plumes",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            1 << 16,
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
        owner = new WeakReference<>(null);
        flights = List.of();
        received = 0;
    }

    static void receive(FreightNet.FlightVisuals message) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(message.dimension())) return;
        owner = new WeakReference<>(level);
        flights = message.flights();
        received = level.getGameTime();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || flights.isEmpty()) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        // Dimensions without nearby flights send nothing. Retire the last snapshot locally.
        if (level == null || owner.get() != level || level.getGameTime() < received || level.getGameTime() - received > 15) {
            flights = List.of();
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        // Preserve sub-ticks even on long-lived worlds whose clock no longer fits in a float.
        double now = level.getGameTime() + (double) partial;
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var out = mc.renderBuffers().bufferSource();

        int visibleCount = 0;
        for (int i = 0, n = flights.size(); i < n && visibleCount < MAX_VISIBLE; i++) {
            var f = flights.get(i);
            if (!f.live(now)) continue;
            var point = f.point(now);
            double x = point.x(), y = point.y(), z = point.z();
            double distance = camera.distanceToSqr(x, y, z);
            boolean vessel = f.vehicleOrdinal() >= LogisticsMath.Vehicle.VESSEL.ordinal();
            boolean shuttle = f.vehicleOrdinal() == LogisticsMath.Vehicle.SHUTTLE.ordinal();
            int span = vessel ? 6 : 2;
            if (distance > FreightNet.Nearest.RADIUS * FreightNet.Nearest.RADIUS
                    || !event.getFrustum().isVisible(new AABB(x - span, y - span, z - span, x + span, y + span, z + span))) {
                continue;
            }
            var before = f.point(now - 0.25);
            var after = f.point(now + 0.25);
            double dx = after.x() - before.x(), dy = after.y() - before.y(), dz = after.z() - before.z();
            float yaw = (float) Math.atan2(f.destPos().getX() - f.originPos().getX(), f.destPos().getZ() - f.originPos().getZ());
            float pitch = (float) -Math.atan2(dy, Math.hypot(dx, dz));
            float clock = (level.getGameTime() % 1200) + partial + (f.id() & 15);
            long dur = Math.max(1L, f.finishTick() - f.startTick());
            float frac = (float) Math.clamp((now - f.startTick()) / (double) dur, 0.0, 1.0);

            var pos = BlockPos.containing(x, y, z);
            int light = level.isLoaded(pos) ? LevelRenderer.getLightColor(level, pos) : LightTexture.FULL_BRIGHT;

            // Keep solid/cutout hull geometry on MultiBufferSource while world ModelViewMatrix is active.
            pose.pushPose();
            try {
                pose.translate(x - camera.x, y - camera.y, z - camera.z);
                pose.mulPose(Axis.YP.rotation(yaw));
                pose.mulPose(Axis.XP.rotation(vessel ? pitch : pitch * 0.18f));
                CourierRenderer.hull(pose, out, light, distance, vessel, shuttle, clock);
            } finally {
                pose.popPose();
            }

            RX[visibleCount] = x - camera.x;
            RY[visibleCount] = y - camera.y;
            RZ[visibleCount] = z - camera.z;
            DIST_SQ[visibleCount] = distance;
            YAW[visibleCount] = yaw;
            PITCH[visibleCount] = vessel ? pitch : pitch * 0.18f;
            CLOCK[visibleCount] = clock;
            FRAC[visibleCount] = frac;
            STAGE[visibleCount] = f.stage();
            VESSEL[visibleCount] = vessel;
            SHUTTLE[visibleCount] = shuttle;
            visibleCount++;
        }

        if (visibleCount == 0) return;

        // Flush all volumetric ion contrails, navigation strobes, and atmospheric glow pulses in one Iris-safe batch!
        BufferBuilder buf = Tesselator.getInstance().begin(PlumePass.TYPE.mode(), PlumePass.TYPE.format());
        MeshData mesh = null;
        boolean built = false;
        try {
            for (int i = 0; i < visibleCount; i++) {
                pose.pushPose();
                try {
                    pose.translate(RX[i], RY[i], RZ[i]);
                    pose.mulPose(Axis.YP.rotation(YAW[i]));
                    pose.mulPose(Axis.XP.rotation(PITCH[i]));
                    emitFlightVfx(buf, pose.last(), DIST_SQ[i], VESSEL[i], SHUTTLE[i], STAGE[i], FRAC[i], CLOCK[i]);
                } finally {
                    pose.popPose();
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
            PlumePass.TYPE.draw(mesh);
        }
    }

    private static void emitFlightVfx(VertexConsumer out, PoseStack.Pose pose, double distSq,
                                      boolean vessel, boolean shuttle, int stage, float frac, float clock) {
        float wave = 1.0f + 0.11f * (float) Math.sin(clock * 0.55f) + 0.05f * (float) Math.sin(clock * 1.18f);
        float overdrive = stage == 3 ? 1.52f : (stage == 1 ? 1.24f : 1.0f);
        float strobe = doubleStrobe(clock);

        if (vessel) {
            boolean detailed = distSq <= 10000.0;
            boolean close = distSq <= 4096.0;
            // TransportHull (scaled 0.53, translated y -2.14) places main nozzles at (+-1.325, -0.207, -2.73)
            if (detailed) {
                float mainLen = 3.45f * wave * overdrive;
                volumetricPlume(out, pose, -1.325f, -0.207f, -2.73f, 0.25f, mainLen, clock, close);
                volumetricPlume(out, pose, 1.325f, -0.207f, -2.73f, 0.25f, mainLen, clock + 1.7f, close);
                if (close) {
                    float auxLen = 1.85f * wave * overdrive;
                    volumetricPlume(out, pose, -0.58f, -0.289f, -2.07f, 0.13f, auxLen, clock + 0.9f, false);
                    volumetricPlume(out, pose, 0.58f, -0.289f, -2.07f, 0.13f, auxLen, clock + 2.6f, false);
                }
            } else {
                // Far-distance consolidated bright plasma streak so orbital freighters stay legible across the sky
                volumetricPlume(out, pose, 0.0f, -0.22f, -2.25f, 0.36f, 4.4f * wave * overdrive, clock, false);
            }

            // Blinking Aerospace Safety-Orange (port) / Ice-Cyan (starboard) wingtip navigation strobes
            // Exact wingtip lamps in CourierRenderer vessel space: (+-1.81, -0.405, -0.46)
            float tipScale = detailed ? (0.20f + 0.26f * strobe) : (0.34f + 0.30f * strobe);
            emitStrobe(out, pose, -1.81f, -0.405f, -0.46f, tipScale, 0xF28524, 0xFFF2D6, 0.55f + 0.45f * strobe);
            emitStrobe(out, pose, 1.81f, -0.405f, -0.46f, tipScale, 0x3CE6F2, 0xF2FFFF, 0.55f + 0.45f * strobe);
            // Dorsal anti-collision pulse beacon
            float dorsalStrobe = doubleStrobe(clock + 14.0f);
            if (dorsalStrobe > 0.08f) {
                emitStrobe(out, pose, 0.0f, 0.56f, -0.55f, 0.16f + 0.22f * dorsalStrobe,
                    0xFFB122, 0xFFFFFF, 0.35f + 0.65f * dorsalStrobe);
            }

            // Atmospheric launch thrust pulse (stage 1 or early hop liftoff)
            if (stage == 1 || (stage == 0 && frac < 0.16f)) {
                float launchGain = stage == 1 ? (1.0f - 0.35f * frac) : (1.0f - frac / 0.16f);
                float flareR = (0.72f + 0.18f * (float) Math.sin(clock * 0.9f)) * launchGain;
                emitStrobe(out, pose, -1.325f, -0.207f, -2.85f, flareR, 0x3CE6F2, 0xFFF4D6, 0.65f * launchGain);
                emitStrobe(out, pose, 1.325f, -0.207f, -2.85f, flareR, 0x3CE6F2, 0xFFF4D6, 0.65f * launchGain);
            }

            // Atmospheric re-entry thermal bow-shock plasma glow (stage 2 descent)
            if (stage == 2 && frac < 0.95f) {
                float heat = (1.0f - frac / 0.95f) * (0.85f + 0.15f * (float) Math.sin(clock * 0.82f));
                emitReentryGlow(out, pose, 2.75f, -0.20f, 1.35f, 2.4f, heat);
            }
        } else {
            // Planetary drone & shuttle volumetric plasma-cyan contrail + navigation wingtip strobes
            float s = shuttle ? 0.76f : 1.0f;
            float bobY = (float) Math.sin(clock * 0.16f) * 0.035f;
            float plumeLen = (shuttle ? 1.15f : 1.45f) * wave * overdrive;
            volumetricPlume(out, pose, 0.0f, 0.08f * s + bobY, -0.46f * s, 0.11f * s, plumeLen, clock, distSq <= 2500.0);

            if (distSq <= 4900.0) {
                float tipScale = (0.11f + 0.13f * strobe) * s;
                // Port Safety-Orange / Starboard Ice-Cyan pod wingtip strobes
                emitStrobe(out, pose, -0.66f * s, 0.16f * s + bobY, 0.0f, tipScale,
                    0xF28524, 0xFFF2D6, 0.50f + 0.50f * strobe);
                emitStrobe(out, pose, 0.66f * s, 0.16f * s + bobY, 0.0f, tipScale,
                    0x3CE6F2, 0xF2FFFF, 0.50f + 0.50f * strobe);
            }

            // Subtle takeoff / approach thruster pulse on local planetary hops
            if (stage == 0 && (frac < 0.12f || frac > 0.88f)) {
                float glowAmt = frac < 0.12f ? (1.0f - frac / 0.12f) : ((frac - 0.88f) / 0.12f);
                emitStrobe(out, pose, 0.0f, -0.18f * s + bobY, -0.25f * s, 0.24f * s * (0.7f + 0.3f * glowAmt),
                    0x3CE6F2, 0xE7FAFF, 0.55f * glowAmt);
            }
        }
    }

    /**
     * Multi-layered volumetric ion contrail:
     * - Outer electric-blue plasma sheath (crossed H + V + optional diagonal ribbons)
     * - Mid vibrant plasma-cyan ion column
     * - Inner white-hot magnetic core spike
     * - Pulsing Mach shock diamond nodes along the centerline
     */
    private static void volumetricPlume(VertexConsumer out, PoseStack.Pose pose,
                                        float x, float y, float z, float r, float length,
                                        float clock, boolean highDetail) {
        // Layer 1: Outer atmospheric cyan-blue plasma sheath
        crossedRibbon(out, pose, x, y, z, r * 1.48f, length * 1.12f, 0x6216A2FF, 0x00083899, highDetail);
        // Layer 2: Mid luminous plasma-cyan ion stream
        crossedRibbon(out, pose, x, y, z, r, length, 0xC83CE6F2, 0x00148AD6, highDetail);
        // Layer 3: White-hot magnetic core
        crossedRibbon(out, pose, x, y, z, r * 0.48f, length * 0.56f, 0xF4F6FFFF, 0x006CEEFF, false);

        // Mach shock diamonds travelling slightly back along the nozzle exhaust
        int shocks = highDetail ? 3 : 2;
        for (int s = 0; s < shocks; s++) {
            float t = 0.16f + s * 0.22f + 0.03f * (float) Math.sin(clock * 0.85f + s * 2.1f);
            float sz = z - length * t;
            float sr = r * (0.72f - s * 0.16f);
            float fade = 1.0f - s * 0.26f;
            emitStrobe(out, pose, x, y, sz, sr, 0x3CE6F2, 0xFFFFFF, 0.72f * fade);
        }
    }

    private static void crossedRibbon(VertexConsumer out, PoseStack.Pose pose,
                                      float x, float y, float z, float r, float length,
                                      int rootCol, int tipCol, boolean addDiagonals) {
        float tipR = r * 0.10f;
        float zEnd = z - length;

        // Horizontal ribbon (XZ)
        out.addVertex(pose, x - r, y, z).setColor(rootCol);
        out.addVertex(pose, x + r, y, z).setColor(rootCol);
        out.addVertex(pose, x + tipR, y, zEnd).setColor(tipCol);
        out.addVertex(pose, x - tipR, y, zEnd).setColor(tipCol);

        // Vertical ribbon (YZ)
        out.addVertex(pose, x, y + r, z).setColor(rootCol);
        out.addVertex(pose, x, y - r, z).setColor(rootCol);
        out.addVertex(pose, x, y - tipR, zEnd).setColor(tipCol);
        out.addVertex(pose, x, y + tipR, zEnd).setColor(tipCol);

        if (addDiagonals) {
            float d = r * SQRT_HALF;
            float td = tipR * SQRT_HALF;
            // +45 deg diagonal ribbon
            out.addVertex(pose, x - d, y - d, z).setColor(rootCol);
            out.addVertex(pose, x + d, y + d, z).setColor(rootCol);
            out.addVertex(pose, x + td, y + td, zEnd).setColor(tipCol);
            out.addVertex(pose, x - td, y - td, zEnd).setColor(tipCol);

            // -45 deg diagonal ribbon
            out.addVertex(pose, x - d, y + d, z).setColor(rootCol);
            out.addVertex(pose, x + d, y - d, z).setColor(rootCol);
            out.addVertex(pose, x + td, y - td, zEnd).setColor(tipCol);
            out.addVertex(pose, x - td, y + td, zEnd).setColor(tipCol);
        }
    }

    /** Volumetric 3-axis crossed diamond star strobe visible cleanly from every camera orientation. */
    private static void emitStrobe(VertexConsumer out, PoseStack.Pose pose,
                                   float cx, float cy, float cz, float r,
                                   int outerRgb, int coreRgb, float intensity) {
        if (intensity <= 0.01f || r <= 0.005f) return;
        int outerMid = argb(outerRgb, Math.round(175 * intensity));
        int outerEdge = argb(outerRgb, 0);
        int coreMid = argb(coreRgb, Math.round(240 * intensity));
        int coreEdge = argb(outerRgb, 0);

        emitStarPlanes(out, pose, cx, cy, cz, r, outerMid, outerEdge);
        emitStarPlanes(out, pose, cx, cy, cz, r * 0.42f, coreMid, coreEdge);
    }

    private static void emitStarPlanes(VertexConsumer out, PoseStack.Pose pose,
                                       float cx, float cy, float cz, float r, int midCol, int edgeCol) {
        // XY radial diamond (bright center -> zero on all 4 perimeter tips)
        out.addVertex(pose, cx, cy, cz).setColor(midCol);
        out.addVertex(pose, cx, cy + r, cz).setColor(edgeCol);
        out.addVertex(pose, cx - r, cy, cz).setColor(edgeCol);
        out.addVertex(pose, cx, cy - r, cz).setColor(edgeCol);

        out.addVertex(pose, cx, cy, cz).setColor(midCol);
        out.addVertex(pose, cx, cy - r, cz).setColor(edgeCol);
        out.addVertex(pose, cx + r, cy, cz).setColor(edgeCol);
        out.addVertex(pose, cx, cy + r, cz).setColor(edgeCol);

        // YZ radial diamond
        out.addVertex(pose, cx, cy, cz).setColor(midCol);
        out.addVertex(pose, cx, cy + r, cz).setColor(edgeCol);
        out.addVertex(pose, cx, cy, cz - r).setColor(edgeCol);
        out.addVertex(pose, cx, cy - r, cz).setColor(edgeCol);

        out.addVertex(pose, cx, cy, cz).setColor(midCol);
        out.addVertex(pose, cx, cy - r, cz).setColor(edgeCol);
        out.addVertex(pose, cx, cy, cz + r).setColor(edgeCol);
        out.addVertex(pose, cx, cy + r, cz).setColor(edgeCol);

        // XZ radial diamond
        out.addVertex(pose, cx, cy, cz).setColor(midCol);
        out.addVertex(pose, cx + r, cy, cz).setColor(edgeCol);
        out.addVertex(pose, cx, cy, cz - r).setColor(edgeCol);
        out.addVertex(pose, cx - r, cy, cz).setColor(edgeCol);

        out.addVertex(pose, cx, cy, cz).setColor(midCol);
        out.addVertex(pose, cx - r, cy, cz).setColor(edgeCol);
        out.addVertex(pose, cx, cy, cz + r).setColor(edgeCol);
        out.addVertex(pose, cx + r, cy, cz).setColor(edgeCol);
    }

    /** Warm aerospace-orange / solar-amber atmospheric re-entry bow shock sheath sweeping past the nose. */
    private static void emitReentryGlow(VertexConsumer out, PoseStack.Pose pose,
                                        float noseZ, float centerY, float spreadR, float sweepLen, float heat) {
        if (heat <= 0.02f) return;
        int noseCol = argb(0xFFF0C8, Math.round(168 * heat));
        int midCol = argb(0xF28524, Math.round(118 * heat));
        int tailCol = argb(0xD9481A, 0);

        // Bow stagnation flash right ahead of the nose cone
        emitStrobe(out, pose, 0.0f, centerY, noseZ + 0.12f, 0.58f * heat, 0xF28524, 0xFFF4D2, 0.85f * heat);

        // Crossed conical thermal plasma ribbons streaming aft along port/starboard and dorsal/ventral edges
        float zMid = noseZ - sweepLen * 0.35f;
        float zEnd = noseZ - sweepLen;
        float rMid = spreadR * 0.72f;

        // Horizontal bow shock sheet
        out.addVertex(pose, 0.0f, centerY, noseZ + 0.15f).setColor(noseCol);
        out.addVertex(pose, rMid, centerY, zMid).setColor(midCol);
        out.addVertex(pose, spreadR, centerY, zEnd).setColor(tailCol);
        out.addVertex(pose, 0.0f, centerY, zEnd).setColor(tailCol);

        out.addVertex(pose, 0.0f, centerY, noseZ + 0.15f).setColor(noseCol);
        out.addVertex(pose, -rMid, centerY, zMid).setColor(midCol);
        out.addVertex(pose, -spreadR, centerY, zEnd).setColor(tailCol);
        out.addVertex(pose, 0.0f, centerY, zEnd).setColor(tailCol);

        // Vertical bow shock sheet
        float vMid = rMid * 0.62f;
        float vEnd = spreadR * 0.65f;
        out.addVertex(pose, 0.0f, centerY, noseZ + 0.15f).setColor(noseCol);
        out.addVertex(pose, 0.0f, centerY + vMid, zMid).setColor(midCol);
        out.addVertex(pose, 0.0f, centerY + vEnd, zEnd).setColor(tailCol);
        out.addVertex(pose, 0.0f, centerY, zEnd).setColor(tailCol);

        out.addVertex(pose, 0.0f, centerY, noseZ + 0.15f).setColor(noseCol);
        out.addVertex(pose, 0.0f, centerY - vMid, zMid).setColor(midCol);
        out.addVertex(pose, 0.0f, centerY - vEnd, zEnd).setColor(tailCol);
        out.addVertex(pose, 0.0f, centerY, zEnd).setColor(tailCol);
    }

    /** Crisp aerospace twin-flash strobe waveform (2 sharp pulses every 30 ticks). */
    private static float doubleStrobe(float clock) {
        float phase = clock % 30.0f;
        if (phase < 0.0f) phase += 30.0f;
        float p1 = phase < 3.0f ? (1.0f - Math.abs(phase - 1.5f) / 1.5f) : 0.0f;
        float p2 = (phase >= 5.2f && phase < 8.2f) ? (1.0f - Math.abs(phase - 6.7f) / 1.5f) : 0.0f;
        float peak = Math.max(p1, p2);
        return peak * peak;
    }

    private static int argb(int rgb, int alpha) {
        return (Math.clamp(alpha, 0, 255) << 24) | (rgb & 0x00FFFFFF);
    }
}
