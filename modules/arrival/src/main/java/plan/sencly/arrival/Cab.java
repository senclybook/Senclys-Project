package plan.sencly.arrival;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import plan.sencly.TransportHull;
import static java.lang.Math.*;

/**
 * Slim symmetrical white-orange aerospace drop-pod visor frame rendered with the shared
 * TransportHull atlas. Uses exact NDC-calibrated coordinates (x/z, y/z in [-1, 1]) so the
 * canopy neatly frames the outer border while leaving >86% of the viewport unobstructed.
 */
final class Cab {
    private static final int STEEL=1, CARBON=2, ORANGE=3, CHROME=7, HALO=11, FLAT=15;
    private static final int WHITE=0xffffffff;
    private static final int[] SIDES={-1,1};
    private static final RenderType MATERIAL=RenderType.entityCutoutNoCull(TransportHull.TEXTURE);
    private static final RenderType LIGHT=RenderType.entityTranslucentEmissive(TransportHull.TEXTURE,false);

    private PoseStack.Pose pose;
    private VertexConsumer mesh;

    static void render(RenderLevelStageEvent stage, float t) {
        if (t >= 6.22f) return;
        var mc = Minecraft.getInstance();
        var projection = stage.getProjectionMatrix();
        float width = 1f / Math.abs(projection.m00());
        float height = 1f / Math.abs(projection.m11());
        if (!(width > 0 && height > 0 && width < 10 && height < 10)) return;

        var buffers = mc.renderBuffers().bufferSource();
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        try {
            RenderSystem.clear(256, Minecraft.ON_OSX);
            var poses = new PoseStack();
            float burn = Opening.ramp((t - 4.10f) / .45f) * (1f - Opening.ramp((t - 5.75f) / .42f));
            float shakeX = burn * .0038f * (float)sin(t * 47.0);
            float shakeY = burn * .0046f * (float)cos(t * 53.0) - .014f * Opening.ramp((t - 5.50f) / .68f);
            float sway = (float)sin(t * 1.15) * .28f * (1f - burn);
            poses.translate(shakeX * width, shakeY * height, 0);
            poses.mulPose(Axis.ZP.rotationDegrees(sway));
            poses.scale(width, height, 1);

            var cab = new Cab();
            cab.pose = poses.last();
            cab.draw(buffers, t, burn);
            buffers.endBatch();
        } finally {
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private void draw(MultiBufferSource buffers, float t, float burn) {
        float heat = (1f - Opening.ramp((t - 2.15f) / 1.95f)) * .85f + burn * .65f;
        int accent = burn > .25f ? 0xffff9b32 : heat > .35f ? 0xffff7d28 : 0xff24e4ee;
        float z = .90f;

        mesh = buffers.getBuffer(MATERIAL);
        // Slim top brow along upper 4% edge (y_ndc: 0.945 .. 1.06).
        quad(CARBON, WHITE, -.96f, .96f, .855f, .965f, z);
        quad(STEEL, WHITE, -.68f, .68f, .845f, .860f, z - .005f);
        quad(ORANGE, WHITE, -.18f, .18f, .849f, .862f, z - .009f);

        // Slim lower sill along bottom 5% edge, leaving space for centered caption.
        quad(CARBON, WHITE, -.96f, .96f, -.965f, -.855f, z);
        quad(STEEL, WHITE, -.84f, .84f, -.860f, -.846f, z - .005f);

        for (int s : SIDES) {
            // Symmetrical outer vertical visor struts (x_ndc: +-0.935 .. +-1.05).
            pillar(CARBON, WHITE, s, .845f, .820f, .110f, z);
            pillar(STEEL, WHITE, s, .838f, .813f, .016f, z - .005f);
            pillar(CHROME, WHITE, s, .832f, .807f, .007f, z - .008f);

            // Symmetrical lower corner aerospace orange shoulder plates (left & right corners).
            float xInner = .56f, xOuter = .86f;
            float a = Math.min(s * xInner, s * xOuter), b = Math.max(s * xInner, s * xOuter);
            quad(CARBON, WHITE, a, b, -.895f, -.828f, z - .004f);
            quad(ORANGE, WHITE, Math.min(s * .60f, s * .83f), Math.max(s * .60f, s * .83f), -.852f, -.832f, z - .009f);

            // Symmetrical upper corner bevels.
            quad(CARBON, WHITE, Math.min(s * .64f, s * .86f), Math.max(s * .64f, s * .86f), .828f, .895f, z - .004f);
        }

        mesh = buffers.getBuffer(LIGHT);
        for (int s : SIDES) {
            int strip = heat > .15f ? 0xffff8833 : 0xff63e4f7;
            // Thin glowing inner visor trim along both A-pillars.
            pillar(FLAT, strip, s, .826f, .801f, .005f, z - .011f);
            // Symmetrical plasma status pips on lower shoulders.
            quad(FLAT, accent, Math.min(s * .62f, s * .74f), Math.max(s * .62f, s * .74f), -.868f, -.858f, z - .012f);
            // Soft atmospheric reentry / retro-burn edge glow along outer rim.
            if (heat > .02f) {
                int alpha = Mth.clamp((int)(heat * (74f + 14f * (float)sin(t * 9.5))), 0, 118);
                int rgb = burn > .3f ? 0xff812b : 0xff5a1c;
                pillar(HALO, alpha << 24 | rgb, s, .795f, .772f, .055f, z - .014f);
            }
        }
        mesh = null;
        pose = null;
    }

    private void pillar(int tile, int tint, int sign, float botX, float topX, float w, float z) {
        float x0b = sign * botX, x1b = sign * (botX + w);
        float x0t = sign * topX, x1t = sign * (topX + w);
        if (sign < 0) {
            vertex(tile, tint, x1b, -.86f, z, 0, 1);
            vertex(tile, tint, x0b, -.86f, z, 1, 1);
            vertex(tile, tint, x0t, .86f, z, 1, 0);
            vertex(tile, tint, x1t, .86f, z, 0, 0);
        } else {
            vertex(tile, tint, x0b, -.86f, z, 0, 1);
            vertex(tile, tint, x1b, -.86f, z, 1, 1);
            vertex(tile, tint, x1t, .86f, z, 1, 0);
            vertex(tile, tint, x0t, .86f, z, 0, 0);
        }
    }

    private void quad(int tile, int tint, float x1, float x2, float y1, float y2, float z) {
        vertex(tile, tint, x1, y1, z, 0, 1);
        vertex(tile, tint, x2, y1, z, 1, 1);
        vertex(tile, tint, x2, y2, z, 1, 0);
        vertex(tile, tint, x1, y2, z, 0, 0);
    }

    private void vertex(int tile, int tint, float x, float y, float z, float u, float v) {
        float u0 = (tile & 3) * .25f + .004f;
        float v0 = (tile >> 2) * .25f + .004f;
        float span = .242f;
        mesh.addVertex(pose, x, y, -z)
            .setColor(tint)
            .setUv(u0 + u * span, v0 + v * span)
            .setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(LightTexture.FULL_BRIGHT)
            .setNormal(pose, 0, 0, 1);
    }
}
