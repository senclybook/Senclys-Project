package plan.sencly;

import static plan.sencly.Words.tr;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class SurveyHud {
    record Contact(BlockPos pos, String name, int color, String reserve, net.minecraft.world.level.block.Block expected) {}

    static final int HOLD = 7, WAVE = 32, LIFE = 240;
    static Contact pinned;
    static int held, radius;
    static final List<Contact> contacts = new ArrayList<>(4);
    private static final List<Contact> waiting = new ArrayList<>(4);
    private static final Matrix4f projection = new Matrix4f();
    private static net.minecraft.client.multiplayer.ClientLevel world;
    private static net.minecraft.client.player.LocalPlayer owner;
    private static BlockPos origin;
    private static int sequence, age, delay;
    private static boolean replied, fired, pinged;

    private static final int RING_SEGS = 128;
    private static final int MERIDIANS = 12;
    private static final int MERIDIAN_STEPS = 8;
    private static final float[] RING_COS = new float[RING_SEGS + 1];
    private static final float[] RING_SIN = new float[RING_SEGS + 1];
    private static final float[] MER_COS = new float[MERIDIANS];
    private static final float[] MER_SIN = new float[MERIDIANS];
    static {
        for (int i = 0; i <= RING_SEGS; i++) {
            double a = Math.TAU * i / RING_SEGS;
            RING_COS[i] = (float) Math.cos(a);
            RING_SIN[i] = (float) Math.sin(a);
        }
        for (int i = 0; i < MERIDIANS; i++) {
            double a = Math.TAU * i / MERIDIANS;
            MER_COS[i] = (float) Math.cos(a);
            MER_SIN[i] = (float) Math.sin(a);
        }
    }

    private static final int CYAN = 0x3CE6F2;
    private static final int MINT = 0x96FFFF;
    private static final int ORANGE = 0xF28524;
    private static final int CERAMIC = 0xF4F4EB;

    private static final class ScanPass extends RenderType {
        private ScanPass() {
            super("", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
        }

        static final RenderType TYPE = create(
            "sencly_survey_geodesic_scan",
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

    private static void ping(float volume, float pitch) {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (p != null && mc.screen == null && mc.isWindowActive())
            world.playLocalSound(p.getX(), p.getY(), p.getZ(), FxSounds.SCAN.get(),
                net.minecraft.sounds.SoundSource.PLAYERS, volume, pitch, false);
    }

    private static void clear() {
        held = radius = age = delay = 0;
        fired = false;
        contacts.clear();
        waiting.clear();
        pinned = null;
        origin = null;
        VisorScan.latest = null;
    }

    @SubscribeEvent
    public static void exit(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
        world = null;
        owner = null;
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent e) {
        if (held < HOLD || !fired || contacts.isEmpty() || !visible(Minecraft.getInstance()) || e.getScrollDeltaY() == 0) return;
        int current = contacts.indexOf(pinned) + 1;
        int choice = Math.floorMod(current + (e.getScrollDeltaY() < 0 ? 1 : -1), contacts.size() + 1);
        pinned = choice == 0 ? null : contacts.get(choice - 1);
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void input(ClientTickEvent.Pre event) {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (mc.level != world || p != owner) {
            clear();
            world = mc.level;
            owner = p;
        }
        var visor = p == null ? null : VisorScan.equipped(p);
        if (visor == null || world == null || !p.isAlive() || p.isSpectator() || SenclyHooks.isCutsceneActive()) {
            clear();
            return;
        }
        if (radius != 0 && radius != visor.radius) clear();
        if (delay > 0) --delay;
        if (origin != null) advance();
        // Losing focus releases the key too. Do not turn that into an offhand swap.
        if (mc.screen != null || !mc.isWindowActive()) {
            held = 0;
            return;
        }
        var key = mc.options.keySwapOffhand;
        boolean click = key.consumeClick();
        while (key.consumeClick()) click = true;
        if (held == 0 && !click) return;
        if (!key.isDown()) {
            if (held < HOLD) p.connection.send(new ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
            held = 0;
            return;
        }
        // One pulse per press. A quick repeat waits out the server cooldown.
        if (held == 0) fired = false;
        if (held < HOLD) ++held;
        if (held == HOLD && !fired && delay == 0) {
            fired = true;
            radius = visor.radius;
            origin = p.blockPosition();
            age = 0;
            delay = 22;
            contacts.clear();
            waiting.clear();
            pinned = null;
            replied = false;
            pinged = false;
            VisorScan.request(++sequence);
            ping(.22F, .92F);
        }
    }

    private static double distance(BlockPos pos) {
        return Math.hypot(pos.getX() - origin.getX(), pos.getZ() - origin.getZ());
    }

    private static boolean gone(Contact c) {
        if (!world.isLoaded(c.pos)) return false;
        // Don't rely on a client block entity for discovery: chunk data may arrive late.
        var state = world.getBlockState(c.pos);
        return state.getBlock() != c.expected
            || world.getBlockEntity(c.pos) instanceof OreCell cell && cell.left(Production.client, world.getGameTime()) == 0;
    }

    private static void advance() {
        ++age;
        var result = VisorScan.latest;
        if (!replied && result != null && result.sequence() == sequence
                && result.dimension().equals(world.dimension().location()) && result.radius() == radius) {
            replied = true;
            origin = result.origin();
            for (var hit : result.hits()) {
                if (waiting.size() >= VisorScan.MAX_HITS) break;
                if (hit.remaining() <= 0 || distance(hit.pos()) > radius) continue;
                String amount = hit.remaining() == Integer.MAX_VALUE ? tr("ore.unlimited").getString() : Production.number(hit.remaining());
                var id = net.minecraft.resources.ResourceLocation.tryBuild("sencly", hit.kind() + "_deposit");
                if (id == null || !(net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(id) instanceof Industry.Deposit deposit)) continue;
                int color = switch (hit.kind()) {
                    case "iron" -> 0xffffb25b;
                    case "copper" -> 0xff56f5de;
                    case "coal" -> 0xffc1d3e9;
                    case "redstone" -> 0xffff7184;
                    case "titanium" -> 0xffd3acff;
                    case "banded" -> 0xffe17853;
                    case "sulfide" -> 0xffb7eb70;
                    case "auriferous" -> 0xffffdc64;
                    case "oil" -> 0xff9cbaee;
                    case "ironsand" -> 0xffc9a795;
                    case "prism" -> 0xfffc8def;
                    case "fire_ice" -> 0xff6ef0ff;
                    case "optical_grating" -> 0xffffe066;
                    case "spiniform" -> 0xff66ffa8;
                    case "unipolar" -> 0xffe07aff;
                    default -> 0xffeffffe;
                };
                waiting.add(new Contact(hit.pos(), deposit.getName().getString(), color, amount, deposit));
            }
        }
        contacts.removeIf(SurveyHud::gone);
        if (pinned != null && (!contacts.contains(pinned)
                || pinned.pos.closerToCenterThan(Minecraft.getInstance().player.position(), 3))) {
            pinned = null;
        }
        for (var iter = waiting.iterator(); iter.hasNext(); ) {
            var c = iter.next();
            if (distance(c.pos) <= radius * Math.min(age, WAVE) / (double) WAVE) {
                iter.remove();
                if (gone(c)) continue;
                contacts.add(c);
                if (!pinged) {
                    pinged = true;
                    ping(.16F, 1.32F);
                }
            }
        }
        if (age >= LIFE + WAVE) {
            contacts.removeIf(c -> c != pinned);
            if (pinned == null) origin = null;
        }
    }

    private static boolean visible(Minecraft mc) {
        return origin != null && world == mc.level && owner == mc.player && !mc.options.hideGui && mc.screen == null
            && mc.player != null && mc.player.isAlive() && !mc.player.isSpectator()
            && VisorScan.equipped(mc.player) != null
            && !SenclyHooks.isCutsceneActive();
    }

    // Use the actual world projection (dynamic FOV, view bob and third person included).
    @SubscribeEvent
    public static void wave(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (!visible(mc)) return;
        projection.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        boolean showWave = age < WAVE;
        boolean showBeacons = !contacts.isEmpty();
        if (!showWave && !showBeacons) return;

        Vec3 cam = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = (world.getGameTime() % 24000L) + partial;
        float waveT = Math.clamp((age + partial) / (float) WAVE, 0.0f, 1.0f);
        float ox = (float) (origin.getX() + 0.5 - cam.x);
        float oy = (float) (origin.getY() + 0.5 - cam.y);
        float oz = (float) (origin.getZ() + 0.5 - cam.z);

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        try {
            PoseStack.Pose pose = poseStack.last();

            // Pass 1: Translucent additive holographic scan curtains & 3D vein beacon pillars (Iris-safe immediate flush)
            BufferBuilder quadBuf = Tesselator.getInstance().begin(ScanPass.TYPE.mode(), ScanPass.TYPE.format());
            MeshData quadMesh = null;
            boolean quadBuilt = false;
            try {
                if (showWave) {
                    emitGeodesicCurtains(quadBuf, pose, ox, oy, oz, radius, waveT);
                }
                if (showBeacons) {
                    for (int i = 0, n = contacts.size(); i < n; i++) {
                        Contact c = contacts.get(i);
                        float beaconFade = beaconFade(c);
                        if (beaconFade <= 0.01f) continue;
                        emitBeaconGlow(quadBuf, pose, c, c == pinned, cam, time, beaconFade);
                    }
                }
                quadMesh = quadBuf.build();
                quadBuilt = true;
            } finally {
                if (!quadBuilt) discard(quadBuf);
            }
            if (quadMesh != null) {
                ScanPass.TYPE.draw(quadMesh);
            }

            // Pass 2: Crisp geodesic dual-ring + vertical meridian wireframe + 3D diamond vein crystals (Iris-safe)
            RenderType lines = RenderType.lines();
            BufferBuilder lineBuf = Tesselator.getInstance().begin(lines.mode(), lines.format());
            MeshData lineMesh = null;
            boolean lineBuilt = false;
            try {
                if (showWave) {
                    emitGeodesicLines(lineBuf, pose, ox, oy, oz, radius, waveT);
                }
                if (showBeacons) {
                    for (int i = 0, n = contacts.size(); i < n; i++) {
                        Contact c = contacts.get(i);
                        float beaconFade = beaconFade(c);
                        if (beaconFade <= 0.01f) continue;
                        emitBeaconWireframe(lineBuf, pose, c, c == pinned, cam, time, beaconFade);
                    }
                }
                lineMesh = lineBuf.build();
                lineBuilt = true;
            } finally {
                if (!lineBuilt) discard(lineBuf);
            }
            if (lineMesh != null) {
                lines.draw(lineMesh);
            }
        } finally {
            poseStack.popPose();
        }
    }

    private static float beaconFade(Contact c) {
        if (c == pinned) return 1.0f;
        int end = LIFE + WAVE;
        if (age > end - 24) {
            return Math.clamp((end - age) / 24.0f, 0.0f, 1.0f);
        }
        return 1.0f;
    }

    private static void emitGeodesicCurtains(VertexConsumer out, PoseStack.Pose pose,
                                             float ox, float oy, float oz, int maxRadius, float t) {
        float fade = Math.min(1.0f, (1.0f - t) * 5.5f) * Math.min(1.0f, t * 8.0f);
        if (fade <= 0.01f) return;

        // Primary vertical plasma-cyan energy curtain along leading edge
        float r0 = maxRadius * t;
        if (r0 > 0.25f) {
            float bandH = 1.85f + 0.55f * (1.0f - t);
            int botCol = argb(CYAN, Math.round(108 * fade));
            int topCol = argb(MINT, 0);
            emitCylinderRibbon(out, pose, ox, oy - 0.15f, oz, r0, bandH, botCol, topCol);

            // Narrow horizontal ground sweep rim
            float rIn = Math.max(0.1f, r0 - 1.15f);
            int rimOut = argb(MINT, Math.round(132 * fade));
            int rimIn = argb(CYAN, 0);
            for (int i = 0; i < RING_SEGS; i++) {
                float c0 = RING_COS[i], s0 = RING_SIN[i];
                float c1 = RING_COS[i + 1], s1 = RING_SIN[i + 1];
                out.addVertex(pose, ox + c0 * r0, oy + 0.04f, oz + s0 * r0).setColor(rimOut);
                out.addVertex(pose, ox + c1 * r0, oy + 0.04f, oz + s1 * r0).setColor(rimOut);
                out.addVertex(pose, ox + c1 * rIn, oy + 0.04f, oz + s1 * rIn).setColor(rimIn);
                out.addVertex(pose, ox + c0 * rIn, oy + 0.04f, oz + s0 * rIn).setColor(rimIn);
            }
        }

        // Secondary trailing harmonic curtain
        float r1 = maxRadius * t - 1.55f;
        if (r1 > 0.25f) {
            int botCol = argb(0x24C4F0, Math.round(58 * fade));
            int topCol = argb(CYAN, 0);
            emitCylinderRibbon(out, pose, ox, oy + 0.20f, oz, r1, 2.6f, botCol, topCol);
        }
    }

    private static void emitCylinderRibbon(VertexConsumer out, PoseStack.Pose pose,
                                           float ox, float oy, float oz, float r, float h, int botCol, int topCol) {
        for (int i = 0; i < RING_SEGS; i++) {
            float c0 = RING_COS[i], s0 = RING_SIN[i];
            float c1 = RING_COS[i + 1], s1 = RING_SIN[i + 1];
            float x0 = ox + c0 * r, z0 = oz + s0 * r;
            float x1 = ox + c1 * r, z1 = oz + s1 * r;
            out.addVertex(pose, x0, oy, z0).setColor(botCol);
            out.addVertex(pose, x1, oy, z1).setColor(botCol);
            out.addVertex(pose, x1, oy + h, z1).setColor(topCol);
            out.addVertex(pose, x0, oy + h, z0).setColor(topCol);
        }
    }

    private static void emitGeodesicLines(VertexConsumer out, PoseStack.Pose pose,
                                          float ox, float oy, float oz, int maxRadius, float t) {
        float fade = Math.min(1.0f, (1.0f - t) * 6.5f);
        if (fade <= 0.01f) return;

        // Dual equatorial rings
        float r0 = maxRadius * t;
        if (r0 > 0.12f) {
            emitRing(out, pose, ox, oy + 0.05f, oz, r0, 108, 250, 245, Math.round(238 * fade));
        }
        float r1 = maxRadius * t - 1.45f;
        if (r1 > 0.12f) {
            emitRing(out, pose, ox, oy + 0.34f, oz, r1, 60, 224, 240, Math.round(135 * fade));
        }

        // Subtle elevated geodesic dome latitude rings & vertical meridian ribs
        if (r0 > 1.2f) {
            float domeH = Math.min(r0 * 0.34f, 18.0f);
            float elev1 = (float) (Math.PI * 0.15);
            float elev2 = (float) (Math.PI * 0.31);
            emitRing(out, pose, ox, oy + (float) Math.sin(elev1) * domeH, oz,
                r0 * (float) Math.cos(elev1), 62, 232, 242, Math.round(92 * fade));
            emitRing(out, pose, ox, oy + (float) Math.sin(elev2) * domeH, oz,
                r0 * (float) Math.cos(elev2), 62, 232, 242, Math.round(52 * fade));

            for (int m = 0; m < MERIDIANS; m++) {
                float mc = MER_COS[m], ms = MER_SIN[m];
                float px = ox + mc * r0;
                float py = oy + 0.05f;
                float pz = oz + ms * r0;
                for (int s = 1; s <= MERIDIAN_STEPS; s++) {
                    float f = (float) s / MERIDIAN_STEPS;
                    double phi = f * (Math.PI * 0.44);
                    float hr = r0 * (float) Math.cos(phi);
                    float nx = ox + mc * hr;
                    float ny = oy + 0.05f + (float) Math.sin(phi) * domeH;
                    float nz = oz + ms * hr;
                    int segAlpha = Math.round((1.0f - f * 0.82f) * 112.0f * fade);
                    if (segAlpha > 3) {
                        seg(out, pose, px, py, pz, nx, ny, nz, 78, 236, 246, segAlpha);
                    }
                    px = nx;
                    py = ny;
                    pz = nz;
                }
            }
        }
    }

    private static void emitRing(VertexConsumer out, PoseStack.Pose pose,
                                 float ox, float oy, float oz, float r, int red, int gr, int blue, int alpha) {
        if (alpha <= 2 || r < 0.08f) return;
        float x = ox + r, z = oz;
        for (int i = 1; i <= RING_SEGS; i++) {
            float nx = ox + r * RING_COS[i];
            float nz = oz + r * RING_SIN[i];
            float dx = nx - x, dz = nz - z;
            float len = (float) Math.hypot(dx, dz);
            if (len > 1e-5f) {
                float ndx = dx / len, ndz = dz / len;
                out.addVertex(pose, x, oy, z).setColor(red, gr, blue, alpha).setNormal(pose, ndx, 0, ndz);
                out.addVertex(pose, nx, oy, nz).setColor(red, gr, blue, alpha).setNormal(pose, ndx, 0, ndz);
            }
            x = nx;
            z = nz;
        }
    }

    private static void emitBeaconGlow(VertexConsumer out, PoseStack.Pose pose, Contact c, boolean isPinned,
                                       Vec3 cam, float time, float fade) {
        float bx = (float) (c.pos.getX() + 0.5 - cam.x);
        float by = (float) (c.pos.getY() + 1.0 - cam.y);
        float bz = (float) (c.pos.getZ() + 0.5 - cam.z);
        float dist = (float) Math.sqrt(bx * bx + by * by + bz * bz);
        if (dist > radius + 36.0f) return;

        int rgb = c.color & 0x00FFFFFF;
        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 0.16f + (c.pos.getX() * 0.37f + c.pos.getZ() * 0.53f));
        float pillarH = isPinned ? 14.0f : 8.5f;
        float halfW = (isPinned ? 0.16f : 0.10f) * Math.clamp(1.0f + dist * 0.010f, 1.0f, 2.2f);

        int botCol = argb(rgb, Math.round((isPinned ? 132 : 84) * fade));
        int topCol = argb(rgb, 0);
        // Crossed vertical translucent light pillar
        out.addVertex(pose, bx - halfW, by, bz).setColor(botCol);
        out.addVertex(pose, bx + halfW, by, bz).setColor(botCol);
        out.addVertex(pose, bx + halfW * 0.25f, by + pillarH, bz).setColor(topCol);
        out.addVertex(pose, bx - halfW * 0.25f, by + pillarH, bz).setColor(topCol);

        out.addVertex(pose, bx, by, bz - halfW).setColor(botCol);
        out.addVertex(pose, bx, by, bz + halfW).setColor(botCol);
        out.addVertex(pose, bx, by + pillarH, bz + halfW * 0.25f).setColor(topCol);
        out.addVertex(pose, bx, by + pillarH, bz - halfW * 0.25f).setColor(topCol);

        // Luminous floating diamond core rising gently above the mineral vein
        float bob = 0.14f * (float) Math.sin(time * 0.12f + (c.pos.getX() ^ c.pos.getZ()) * 0.17f);
        float cy = by + (isPinned ? 2.55f : 1.95f) + bob;
        float r = (isPinned ? 0.42f : 0.30f) * Math.clamp(1.0f + dist * 0.012f, 1.0f, 2.4f);
        int coreCol = argb(blendRgb(rgb, CERAMIC, 0.35f + 0.25f * pulse), Math.round(165 * fade));
        int tipCol = argb(rgb, 0);

        float ry = r * 1.45f;
        // XY radial diamond
        out.addVertex(pose, bx, cy, bz).setColor(coreCol);
        out.addVertex(pose, bx, cy + ry, bz).setColor(tipCol);
        out.addVertex(pose, bx - r, cy, bz).setColor(tipCol);
        out.addVertex(pose, bx, cy - ry, bz).setColor(tipCol);

        out.addVertex(pose, bx, cy, bz).setColor(coreCol);
        out.addVertex(pose, bx, cy - ry, bz).setColor(tipCol);
        out.addVertex(pose, bx + r, cy, bz).setColor(tipCol);
        out.addVertex(pose, bx, cy + ry, bz).setColor(tipCol);

        // YZ radial diamond
        out.addVertex(pose, bx, cy, bz).setColor(coreCol);
        out.addVertex(pose, bx, cy + ry, bz).setColor(tipCol);
        out.addVertex(pose, bx, cy, bz - r).setColor(tipCol);
        out.addVertex(pose, bx, cy - ry, bz).setColor(tipCol);

        out.addVertex(pose, bx, cy, bz).setColor(coreCol);
        out.addVertex(pose, bx, cy - ry, bz).setColor(tipCol);
        out.addVertex(pose, bx, cy, bz + r).setColor(tipCol);
        out.addVertex(pose, bx, cy + ry, bz).setColor(tipCol);
    }

    private static void emitBeaconWireframe(VertexConsumer out, PoseStack.Pose pose, Contact c, boolean isPinned,
                                            Vec3 cam, float time, float fade) {
        float bx = (float) (c.pos.getX() + 0.5 - cam.x);
        float by = (float) (c.pos.getY() + 1.0 - cam.y);
        float bz = (float) (c.pos.getZ() + 0.5 - cam.z);
        float dist = (float) Math.sqrt(bx * bx + by * by + bz * bz);
        if (dist > radius + 36.0f) return;

        int rgb = c.color & 0x00FFFFFF;
        int cr = (rgb >> 16) & 255, cg = (rgb >> 8) & 255, cb = rgb & 255;
        float bob = 0.14f * (float) Math.sin(time * 0.12f + (c.pos.getX() ^ c.pos.getZ()) * 0.17f);
        float cy = by + (isPinned ? 2.55f : 1.95f) + bob;
        float scale = Math.clamp(1.0f + dist * 0.012f, 1.0f, 2.4f);
        float r = (isPinned ? 0.36f : 0.25f) * scale;
        float spin = time * (isPinned ? 0.065f : 0.042f);

        // Crisp slender vertical beacon spine
        float spineTop = by + (isPinned ? 13.5f : 7.8f);
        seg(out, pose, bx, by + 0.05f, bz, bx, spineTop, bz, cr, cg, cb, Math.round((isPinned ? 185 : 115) * fade));

        // 3D rotating diamond octahedron over the mineral vein
        emitOctahedron(out, pose, bx, cy, bz, r, r * 1.45f, spin, cr, cg, cb, Math.round(235 * fade));
        if (isPinned) {
            emitOctahedron(out, pose, bx, cy, bz, r * 1.38f, r * 1.85f, -spin * 0.7f,
                60, 230, 242, Math.round(225 * fade));
        }
    }

    private static void emitOctahedron(VertexConsumer out, PoseStack.Pose pose,
                                       float cx, float cy, float cz, float rx, float ry, float spin,
                                       int r, int g, int b, int a) {
        if (a <= 2) return;
        float c = (float) Math.cos(spin) * rx;
        float s = (float) Math.sin(spin) * rx;
        float x0 = cx + c, z0 = cz + s;
        float x1 = cx - s, z1 = cz + c;
        float x2 = cx - c, z2 = cz - s;
        float x3 = cx + s, z3 = cz - c;

        seg(out, pose, cx, cy + ry, cz, x0, cy, z0, r, g, b, a);
        seg(out, pose, cx, cy + ry, cz, x1, cy, z1, r, g, b, a);
        seg(out, pose, cx, cy + ry, cz, x2, cy, z2, r, g, b, a);
        seg(out, pose, cx, cy + ry, cz, x3, cy, z3, r, g, b, a);
        seg(out, pose, cx, cy - ry, cz, x0, cy, z0, r, g, b, a);
        seg(out, pose, cx, cy - ry, cz, x1, cy, z1, r, g, b, a);
        seg(out, pose, cx, cy - ry, cz, x2, cy, z2, r, g, b, a);
        seg(out, pose, cx, cy - ry, cz, x3, cy, z3, r, g, b, a);
        seg(out, pose, x0, cy, z0, x1, cy, z1, r, g, b, a);
        seg(out, pose, x1, cy, z1, x2, cy, z2, r, g, b, a);
        seg(out, pose, x2, cy, z2, x3, cy, z3, r, g, b, a);
        seg(out, pose, x3, cy, z3, x0, cy, z0, r, g, b, a);
    }

    private static void seg(VertexConsumer out, PoseStack.Pose pose,
                            float x0, float y0, float z0, float x1, float y1, float z1,
                            int r, int g, int b, int a) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < 1e-5f) return;
        float nx = dx / d, ny = dy / d, nz = dz / d;
        out.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
        out.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!visible(mc)) return;
        var g = event.getGuiGraphics();
        Font font = mc.font;
        int w = g.guiWidth(), h = g.guiHeight();

        boolean statusShown = age < WAVE + 54;
        if (statusShown) {
            var status = age < WAVE ? tr("visor.scan", age * radius / WAVE, radius)
                : !replied ? tr(age < 65 ? "visor.wait" : "visor.retry")
                : contacts.isEmpty() ? tr("visor.empty") : tr("visor.count", contacts.size());
            String text = status.getString();
            int accent = age < WAVE ? ControlDeck.AERO_CYAN
                : (!replied && age >= 65) ? ControlDeck.AERO_ORANGE
                : contacts.isEmpty() ? ControlDeck.AMBER : ControlDeck.AERO_CYAN;

            int tw = font.width(text);
            int bw = Math.min(w - 20, Math.max(114, tw + 26));
            int bh = age < WAVE ? 22 : 17;
            int sx = Math.clamp((w - bw) / 2, 10, Math.max(10, w - bw - 10));
            int sy = h - 72;

            drawAeroGlassCard(g, sx, sy, bw, bh, accent, true, true);
            ControlDeck.statusLed(g, sx + 6, sy + 5, accent, age < WAVE || !replied);
            ControlDeck.fit(g, status, sx + 16, sy + 4, bw - 22, ControlDeck.blend(accent, ControlDeck.ICE, 0.52f));
            if (age < WAVE) {
                ControlDeck.flowBar(g, sx + 6, sy + 15, bw - 12, 4, age, WAVE, ControlDeck.AERO_CYAN, true);
            }
        }

        // Clean scroll-hint footer while holding F to scroll-pin mineral contacts
        if (held >= HOLD && fired && !contacts.isEmpty()) {
            int idx = pinned == null ? 0 : contacts.indexOf(pinned) + 1;
            String hint = pinned == null
                ? "滚轮切换锁定 · 总览 (" + contacts.size() + ")"
                : "滚轮切换锁定 · ◆ " + pinned.name + " (" + idx + "/" + contacts.size() + ")";
            int hw = Math.min(w - 20, font.width(hint) + 18);
            int hx = Math.clamp((w - hw) / 2, 10, Math.max(10, w - hw - 10));
            int hy = statusShown ? h - 89 : h - 66;
            int accent = pinned != null ? ControlDeck.AERO_CYAN : ControlDeck.AERO_ORANGE;
            drawAeroGlassCard(g, hx, hy, hw, 14, accent, pinned != null, false);
            g.fill(hx + 2, hy + 3, hx + 4, hy + 11, accent);
            ControlDeck.center(g, net.minecraft.network.chat.Component.literal(hint), hx + 6, hy + 3, hw - 10,
                pinned != null ? ControlDeck.ICE : ControlDeck.AMBER);
        }

        var labels = new ArrayList<int[]>(contacts.size() + 1);
        if (pinned != null) mark(mc, g, pinned, labels);
        for (var c : contacts) if (c != pinned) mark(mc, g, c, labels);
    }

    private static void mark(Minecraft mc, GuiGraphics g, Contact c, List<int[]> labels) {
        Font font = mc.font;
        int w = g.guiWidth(), h = g.guiHeight();
        var delta = c.pos.getCenter().subtract(mc.gameRenderer.getMainCamera().getPosition());
        var v = projection.transform(new Vector4f((float) delta.x, (float) delta.y, (float) delta.z, 1));
        float dx = v.x * w * 0.5f, dy = -v.y * h * 0.5f;
        float mx = w * 0.5f - 12, my = h * 0.5f - 48;
        boolean edge = v.w <= 0 || Math.abs(dx) > mx * v.w || Math.abs(dy) > my * v.w;
        String arrow = "";
        if (edge) {
            if (Math.abs(dx) + Math.abs(dy) < 0.0001f) dy = 1;
            float factor = Math.max(Math.abs(dx) / mx, Math.abs(dy) / my);
            dx /= factor;
            dy /= factor;
            arrow = Math.abs(dx / mx) > Math.abs(dy / my) ? (dx < 0 ? "← " : "→ ") : (dy < 0 ? "↑ " : "↓ ");
        } else {
            dx /= v.w;
            dy /= v.w;
        }
        int x = Math.round(w * 0.5f + dx), y = Math.round(h * 0.5f + dy);
        int meters = (int) Math.round(c.pos.getCenter().distanceTo(mc.player.position()));
        boolean isPinned = c == pinned;

        String namePart = (isPinned ? "◆ " : "") + c.name;
        String distPart = meters + " m";
        String reservePart = (radius > 64 && (held >= HOLD || isPinned))
            ? tr("visor.reserve", c.pos.toShortString(), c.reserve).getString()
            : "";

        int arrowW = arrow.isEmpty() ? 0 : font.width(arrow);
        int nameW = font.width(namePart);
        int distW = font.width(distPart);
        int reserveW = reservePart.isEmpty() ? 0 : font.width(reservePart);

        int padL = 7;
        int padR = 5;
        int gap = 5;
        boolean showReserve = !reservePart.isEmpty() && (padL + arrowW + nameW + gap + distW + gap + reserveW + padR <= w - 12);
        int cardW = padL + arrowW + nameW + gap + distW + (showReserve ? gap + reserveW : 0) + padR;
        if (cardW > w - 10) {
            showReserve = false;
            cardW = Math.min(w - 10, padL + arrowW + nameW + gap + distW + padR);
        }
        int cardH = 14;

        int left = Math.clamp(x - cardW / 2, 4, Math.max(4, w - cardW - 4));
        int top = y - 22;
        boolean placed = false;
        for (int i = 0; i < Math.min(26, Math.max(8, h / 7)); i++) {
            int test = top + (i % 2 == 0 ? -i : i + 1) * 8;
            if (test < 4 || test > h - 54) continue;
            boolean overlap = false;
            for (var r : labels) {
                if (left < r[1] + 2 && left + cardW > r[0] - 2 && Math.abs(test - r[2]) < cardH + 2) {
                    overlap = true;
                    break;
                }
            }
            if (!overlap) {
                top = test;
                placed = true;
                break;
            }
        }
        if (!placed) {
            g.fill(x - 2, y - 2, x + 3, y + 3, c.color);
            return;
        }
        labels.add(new int[] { left, left + cardW, top });

        // Crisp subtle vertical leader connector if card sits right above the reticle
        if (!edge) {
            int cardCenterX = left + cardW / 2;
            if (Math.abs(cardCenterX - x) <= cardW / 2 + 4 && top + cardH < y - 4 && y - (top + cardH) < 34) {
                g.fill(x, top + cardH, x + 1, y - 4, argb(isPinned ? CYAN : (c.color & 0x00FFFFFF), 120));
            }
        }

        // Aerospace Glass Telemetry Card
        int frameAccent = isPinned ? ControlDeck.AERO_CYAN : c.color;
        drawAeroGlassCard(g, left, top, cardW, cardH, frameAccent, isPinned, isPinned);
        // Color-coded ore swatch stripe along left edge
        g.fill(left + 2, top + 2, left + 4, top + cardH - 2, c.color);

        int tx = left + padL;
        int ty = top + 3;
        if (!arrow.isEmpty()) {
            g.drawString(font, arrow, tx, ty, ControlDeck.AERO_ORANGE, false);
            tx += arrowW;
        }
        int nameCol = isPinned ? ControlDeck.ICE : ControlDeck.blend(c.color, ControlDeck.ICE, 0.32f);
        g.drawString(font, namePart, tx, ty, nameCol, false);
        tx += nameW + gap;

        int distCol = isPinned ? ControlDeck.AERO_CYAN : ControlDeck.AMBER;
        g.drawString(font, distPart, tx, ty, distCol, false);
        tx += distW;

        if (showReserve) {
            tx += gap;
            g.drawString(font, reservePart, tx, ty, ControlDeck.FAINT, false);
        }

        // On-screen or edge bearing diamond reticle pip
        int pipBorder = isPinned ? ControlDeck.AERO_CYAN : 0xD810283C;
        g.fill(x - 3, y - 3, x + 4, y + 4, pipBorder);
        g.fill(x - 2, y - 2, x + 3, y + 3, c.color);
        g.fill(x - 1, y - 1, x + 2, y + 2, isPinned ? ControlDeck.AERO_CERAMIC : 0xFF0B1523);
        if (isPinned) {
            // Precision outer aerospace crosshair ticks on pinned marker
            g.fill(x - 6, y, x - 4, y + 1, ControlDeck.AERO_CYAN);
            g.fill(x + 5, y, x + 7, y + 1, ControlDeck.AERO_CYAN);
            g.fill(x, y - 6, x + 1, y - 4, ControlDeck.AERO_CYAN);
            g.fill(x, y + 5, x + 1, y + 7, ControlDeck.AERO_CYAN);
        }
    }

    private static void drawAeroGlassCard(GuiGraphics g, int x, int y, int w, int h,
                                          int accent, boolean highlighted, boolean cornerBrackets) {
        int right = x + w;
        int bottom = y + h;
        int rgb = accent & 0x00FFFFFF;
        if (highlighted) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(Util.getMillis() * 0.006);
            g.renderOutline(x - 1, y - 1, w + 2, h + 2, argb(rgb, Math.round(52 + 46 * pulse)));
        }
        int topBg = highlighted ? 0xEC10253A : 0xDC0B1523;
        int botBg = highlighted ? 0xF2081422 : 0xEA070E18;
        g.fillGradient(x, y, right, bottom, topBg, botBg);
        // Ceramic top glass highlight sheen
        g.fill(x + 2, y + 1, right - 2, y + 2, highlighted ? 0x36F4F4EB : 0x20F4F4EB);
        // Hairline steel/accent border
        int border = highlighted ? argb(rgb, 215) : argb(blendRgb(0x28435C, rgb, 0.32f), 192);
        g.renderOutline(x, y, w, h, border);
        if (cornerBrackets) {
            int tip = argb(blendRgb(rgb, CERAMIC, 0.45f), 255);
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
        }
    }

    private static void discard(BufferBuilder buf) {
        try {
            MeshData d = buf.build();
            if (d != null) d.close();
        } catch (Throwable ignored) {}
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
