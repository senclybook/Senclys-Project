package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** One set of dimensions shared by the production jig, cargo flights and the pilot's actual ship. */
public final class TransportHull {
    private TransportHull(){}
    private static final int ACCENT_LIGHT=LightTexture.FULL_BRIGHT;
    private static final Block HULL = Blocks.WHITE_CONCRETE;
    private static final Block ARMOR = Blocks.LIGHT_GRAY_CONCRETE;
    private static final Block DARK = Blocks.BLACK_CONCRETE;
    private static final Block TRIM = Blocks.ORANGE_CONCRETE;
    private static final Block ACCENT = Blocks.CYAN_CONCRETE;
    private static final Block CANOPY = Blocks.LIGHT_BLUE_STAINED_GLASS;
    private static final Block ENGINE = Blocks.SEA_LANTERN;
    private static final Block PULSE_GLOW = Blocks.LIGHT_BLUE_CONCRETE;
    private static final Block NAV_RED = Blocks.RED_CONCRETE;
    private static final Block NAV_GREEN = Blocks.LIME_CONCRETE;
    private static final float SCALE = 1.15f;

    public static void render(PoseStack pose,MultiBufferSource buf,int light,int stage,boolean pulse,float flare){
        if(stage<0)return;
        var mc=Minecraft.getInstance();
        pose.pushPose();
        pose.scale(SCALE,SCALE,SCALE);
        for(int s:new int[]{-1,1}){
            part(mc,pose,buf,DARK,s*.37f,-.24f,.10f,.14f,.25f,4.7f,light);
            for(int k=-2;k<=2;k++)part(mc,pose,buf,ARMOR,s*.32f,-.16f,k*.8f,.72f,.14f,.12f,light);
        }
        if(stage>=1)for(int s:new int[]{-1,1}){
            part(mc,pose,buf,ARMOR,s*.71f,-.21f,.10f,.48f,.55f,1.85f,light);
            part(mc,pose,buf,TRIM,s*.71f,-.21f,.89f,.49f,.56f,.16f,light);
            part(mc,pose,buf,DARK,s*.71f,-.21f,1.06f,.32f,.36f,.19f,light);
        }
        if(stage>=2){
            // Central fuselage: layered white/grey hull with a dark spine and orange nose trim.
            part(mc, pose, buf, HULL, 0.0f, 0.0f, 0.15f, 1.28f, 0.62f, 3.45f, light);
            part(mc, pose, buf, ARMOR, 0.0f, 0.30f, -0.25f, 0.94f, 0.26f, 2.55f, light);
            part(mc, pose, buf, DARK, 0.0f, 0.44f, -0.75f, 0.52f, 0.22f, 1.85f, light);
            part(mc, pose, buf, ACCENT, 0.0f, 0.56f, -0.10f, 0.07f, 0.045f, 1.85f, ACCENT_LIGHT);
            // Tapered nose + orange/cyan tip
            partRot(mc, pose, buf, ARMOR, 0.0f, -0.02f, 2.25f, 0.94f, 0.46f, 1.45f, light, 0, 0, 0);
            partRot(mc, pose, buf, HULL, 0.0f, 0.01f, 3.05f, 0.62f, 0.32f, 0.95f, light, 0, 0, 0);
            partRot(mc, pose, buf, TRIM, 0.0f, 0.0f, 3.62f, 0.30f, 0.20f, 0.46f, light, 0, 0, 0);
            // Open cockpit: dark tub, side rails, orange-trimmed backrest and a swept windshield.
            part(mc, pose, buf, DARK, 0.0f, 0.38f, 0.36f, 0.92f, 0.24f, 1.55f, light);
            part(mc, pose, buf, DARK, 0.0f, 0.66f, -0.05f, 0.78f, 0.52f, 0.16f, light);
            part(mc, pose, buf, TRIM, 0.0f, 0.95f, -0.05f, 0.40f, 0.12f, 0.14f, light);
            for (int s : new int[]{-1, 1}) part(mc, pose, buf, ARMOR, s * 0.51f, 0.49f, 0.55f, 0.09f, 0.24f, 1.35f, light);
            partRot(mc, pose, buf, CANOPY, 0.0f, 0.70f, 1.38f, 0.94f, 0.42f, 0.10f, LightTexture.FULL_BRIGHT, -24f, 0, 0);
            partRot(mc, pose, buf, DARK, 0.0f, 0.50f, 1.24f, 0.98f, 0.12f, 0.22f, light, 0, 0, 0);
        }
        if(stage>=3)for(int s:new int[]{-1,1}){
            // Twin rear engine nacelles + cyan thrust nozzles / afterburner flare
            part(mc, pose, buf, DARK, s * 0.86f, 0.02f, -1.78f, 0.62f, 0.58f, 1.70f, light);
            part(mc, pose, buf, ARMOR, s * 0.86f, 0.02f, -0.98f, 0.70f, 0.48f, 0.30f, light);
            part(mc, pose, buf, ACCENT, s * 0.86f, 0.02f, -0.80f, 0.46f, 0.30f, 0.12f, ACCENT_LIGHT);
            Block flame = pulse ? PULSE_GLOW : ENGINE;
            part(mc, pose, buf, stage>=6 ? ENGINE : DARK, s * 0.86f, 0.02f, -2.72f, 0.46f, 0.46f, 0.24f, stage>=6?ACCENT_LIGHT:light);
            if(flare>0)part(mc, pose, buf, flame, s * 0.86f, 0.02f, -2.90f - flare * 0.42f,
                0.34f, 0.34f, flare, LightTexture.FULL_BRIGHT);
        }
        if(stage>=4){
            // Swept layered delta wings with cyan leading-edge accents and vertical winglets.
            for (int s : new int[]{-1, 1}) {
                partRot(mc, pose, buf, ARMOR, s * 1.38f, -0.09f, -0.10f, 1.45f, 0.16f, 2.05f, light, s * 14f, 0, 0);
                partRot(mc, pose, buf, HULL, s * 2.52f, -0.05f, -0.62f, 1.50f, 0.15f, 1.50f, light, s * 18f, 0, s * 3f);
                partRot(mc, pose, buf, TRIM, s * 3.42f, 0.00f, -1.12f, 0.86f, 0.14f, 0.92f, light, s * 22f, 0, 0);
                partRot(mc, pose, buf, ACCENT, s * 3.86f, 0.00f, -1.38f, 0.48f, 0.10f, 0.42f, ACCENT_LIGHT, s * 22f, 0, 0);
                partRot(mc, pose, buf, HULL, s * 3.86f, 0.38f, -1.30f, 0.10f, 0.68f, 0.78f, light, s * 22f, 0, s * 10f);
                part(mc, pose, buf, s < 0 ? NAV_RED : NAV_GREEN, s * 3.88f, 0.13f, -1.42f, 0.13f, 0.12f, 0.13f, LightTexture.FULL_BRIGHT);
                // Canted tail stabilisers
                partRot(mc, pose, buf, ARMOR, s * 1.28f, 0.54f, -1.85f, 0.12f, 0.74f, 0.95f, light, s * 8f, 0, s * 22f);
                partRot(mc, pose, buf, TRIM, s * 1.38f, 0.94f, -1.93f, 0.10f, 0.28f, 0.62f, light, s * 8f, 0, s * 22f);
            }
            // Central vertical tail fin + amber beacon
            partRot(mc, pose, buf, ARMOR, 0.0f, 0.72f, -1.62f, 0.15f, 0.95f, 1.30f, light, 0, 0, 0);
            partRot(mc, pose, buf, TRIM, 0.0f, 1.18f, -1.78f, 0.11f, 0.35f, 0.86f, light, 0, 0, 0);
            part(mc, pose, buf, NAV_RED, 0.0f, 1.43f, -1.55f, 0.12f, 0.12f, 0.12f, LightTexture.FULL_BRIGHT);
        }
        if(stage>=5){
            part(mc,pose,buf,DARK,0,-.36f,.75f,1.35f,.18f,3.05f,light);
            for(int s:new int[]{-1,1}){
                partRot(mc,pose,buf,DARK,s*1.54f,-.19f,-.12f,1.26f,.11f,1.86f,light,s*14,0,0);
                partRot(mc,pose,buf,TRIM,s*2.5f,-.14f,-.85f,1.3f,.1f,.13f,light,s*18,0,0);
                part(mc,pose,buf,ACCENT,s*.47f,-.10f,2.48f,.03f,.07f,.81f,ACCENT_LIGHT);
            }
        }
        pose.popPose();
    }
    public static void part(Minecraft mc, PoseStack pose, MultiBufferSource buf, Block block,
                             float x, float y, float z, float sx, float sy, float sz, int light) {
        partRot(mc, pose, buf, block, x, y, z, sx, sy, sz, light, 0, 0, 0);
    }

    public static void partRot(Minecraft mc, PoseStack pose, MultiBufferSource buf, Block block,
                                float x, float y, float z, float sx, float sy, float sz, int light,
                                float yawDeg, float pitchDeg, float rollDeg) {
        pose.pushPose();
        pose.translate(x, y, z);
        if (yawDeg != 0) pose.mulPose(Axis.YP.rotationDegrees(yawDeg));
        if (pitchDeg != 0) pose.mulPose(Axis.XP.rotationDegrees(pitchDeg));
        if (rollDeg != 0) pose.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        pose.scale(sx, sy, sz);
        pose.translate(-0.5f, -0.5f, -0.5f);
        mc.getBlockRenderer().renderSingleBlock(block.defaultBlockState(), pose, buf, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
