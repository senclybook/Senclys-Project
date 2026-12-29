package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import plan.sencly.multiblock.CoreDetail;
import static plan.sencly.MegastructureDetail.*;
import static plan.sencly.multiblock.CoreDetail.*;

/**
 * Pure client-side, zero-Mixin textured & world-lightmapped 3D architecture for the
 * Sencly Orbital Space Elevator (y = 35.5 .. 360).
 *
 * Uses the exact same TextureAtlas.LOCATION_BLOCKS industrial sprites and world sky-light
 * shading as the physical ground terminal (y = 0 .. 37) so the entire 360-block megastructure
 * reads as one seamless, high-detail Minecraft White-Orange Aerospace engineering build.
 */
final class ElevatorArchitecture {
    private ElevatorArchitecture() {}

    static final float HALO_Y = 84f;
    static final float GATE_Y = 156f;
    static final float CABLE_TOP = 360f;

    // Exact LandmarkFinish material palette tints (applied cleanly onto block-atlas sprites)
    private static final int TINT_WHITE   = 0xFFFFFF;
    private static final int TINT_IVORY   = 0xF4F4EB;
    private static final int TINT_TITAN   = 0xD8E2EC;
    private static final int TINT_DARK    = 0xA8B6C6;
    private static final int TINT_ORANGE  = 0xFE892D;
    private static final int TINT_BURNT   = 0xDC6D1E;
    private static final int TINT_GLASS   = 0xD8F8FF;

    private static final ResourceLocation TEX_CAP         = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/cap");
    private static final ResourceLocation TEX_TREAD       = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/tread");
    private static final ResourceLocation TEX_RIB         = ResourceLocation.fromNamespaceAndPath("sencly", "block/workshop/rib");
    private static final ResourceLocation TEX_LOUVER      = ResourceLocation.fromNamespaceAndPath("sencly", "block/workshop/louver");
    private static final ResourceLocation TEX_GUIDE       = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/guide");
    private static final ResourceLocation TEX_GLASS       = ResourceLocation.fromNamespaceAndPath("sencly", "block/research_glass");
    private static final ResourceLocation TEX_SOLAR       = ResourceLocation.fromNamespaceAndPath("sencly", "block/solar_panel_top");
    private static final ResourceLocation TEX_PANEL_CLEAN = ResourceLocation.fromNamespaceAndPath("sencly", "block/workshop/panel_clean");
    private static final ResourceLocation TEX_PANEL_DYSON = ResourceLocation.fromNamespaceAndPath("sencly", "block/workshop/panel_dyson");
    private static final ResourceLocation TEX_CERAMIC     = ResourceLocation.withDefaultNamespace("block/quartz_block_bottom");

    private static final class Sprites {
        final TextureAtlasSprite cap, tread, rib, louver, guide, glass, solar, panelClean, panelDyson, ceramic;

        Sprites() {
            var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
            cap        = atlas.apply(TEX_CAP);
            tread      = atlas.apply(TEX_TREAD);
            rib        = atlas.apply(TEX_RIB);
            louver     = atlas.apply(TEX_LOUVER);
            guide      = atlas.apply(TEX_GUIDE);
            glass      = atlas.apply(TEX_GLASS);
            solar      = atlas.apply(TEX_SOLAR);
            panelClean = atlas.apply(TEX_PANEL_CLEAN);
            panelDyson = atlas.apply(TEX_PANEL_DYSON);
            ceramic    = atlas.apply(TEX_CERAMIC);
        }
    }

    private static final Circle C16_RING = new Circle(16);

    static void renderSuperstructure(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float t, boolean active) {
        var sp = new Sprites();
        // World sky-light 15 tracks real Day / Sunset / Midnight ambient shading, while block-light 6
        // matches the ground terminal's guidance_beacon-lit ceramic armor luminance to the pixel!
        int worldLight = LightTexture.pack(6, 15);
        int emissive = LightTexture.FULL_BRIGHT;

        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
        float tile = lod == NEAR ? 2.2f : (lod == MEDIUM ? 3.2f : 5.0f);

        // 1) Textured world-lightmapped heavy industrial architecture (zones 1-6)
        renderBaseTransition(pose, solid, sp, lod, worldLight, emissive, tile, active);
        renderSuperTower(pose, solid, sp, lod, worldLight, emissive, tile, active);
        renderTransferStation(pose, solid, sp, lod, t, worldLight, emissive, tile, active);
        if (lod != DISTANT) {
            renderClimbers(pose, solid, sp, lod, t, worldLight, emissive, active);
        }
        renderMassDriverCitadel(pose, solid, sp, lod, t, worldLight, emissive, tile, active);
        renderUpperTetherSolid(pose, solid, sp, lod, t, worldLight, emissive, active);

        // 2) Additive atmospheric glow pass (active energy conduits, thruster plumes, runway strobes, landing curtains)
        if (!active) return;
        VertexConsumer glow = buffers.getBuffer(LIGHT);
        renderTowerAndStationGlow(pose, glow, lod, t);
        if (lod != DISTANT) {
            renderClimberPlumes(pose, glow, t);
            renderEscapePodPlume(pose, glow, t);
        }
    }

    // =========================================================================
    // ZONE 1: SEAMLESS LAUNCH TRANSITION CORE (y = 35 .. 54)
    // =========================================================================

    private static void renderBaseTransition(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                             int light, int emit, float tile, boolean active) {
        // Stepped heavy armored transition piers rising squarely off the physical y=35 octagonal deck
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                // Lower wide anchor shoe sitting directly on physical y=35 deck (r = 6.2..8.6)
                texBox(v, pose, sx * 6.4f, 37.8f, sz * 6.4f, 1.45f, 2.8f, 1.45f, sp.tread, TINT_WHITE, light, 2.0f);
                texBox(v, pose, sx * 6.55f, 38.0f, sz * 6.55f, 1.32f, 2.2f, 1.32f, sp.cap, TINT_WHITE, light, 2.0f);
                texBox(v, pose, sx * 6.45f, 40.7f, sz * 6.45f, 1.52f, 0.35f, 1.52f, sp.ceramic, TINT_ORANGE, light, 2.0f);

                // Stepped inward mid buttress tier (y = 40.5 .. 47.0, r = 5.1)
                texBox(v, pose, sx * 5.15f, 43.8f, sz * 5.15f, 1.38f, 3.2f, 1.38f, sp.tread, TINT_WHITE, light, 2.0f);
                texBox(v, pose, sx * 5.35f, 43.8f, sz * 5.35f, 1.18f, 2.6f, 1.18f, sp.cap, TINT_WHITE, light, 2.0f);
                texBox(v, pose, sx * 5.20f, 47.1f, sz * 5.20f, 1.45f, 0.32f, 1.45f, sp.ceramic, TINT_ORANGE, light, 2.0f);

                // Heavy angled armored haunch girder locking lower pier smoothly into the y=52 tower core
                texStrut(v, pose, sx * 6.2f, 38.2f, sz * 6.2f, sx * 3.7f, 52.8f, sz * 3.7f, 0.88f, sp.rib, TINT_TITAN, light, 2.2f);
                texStrut(v, pose, sx * 6.85f, 37.6f, sz * 6.85f, sx * 4.35f, 52.4f, sz * 4.35f, 0.44f, sp.cap, TINT_WHITE, light, 2.2f);
            }
        }
        // Cardinal recessed louver exhaust bays & glazed inspection shaft rising cleanly out of y=36..52
        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                // Heavy horizontal collar tie-beams at y=41.5 and y=47.5
                texBox(v, pose, 5.2f, 41.5f, 0f, 0.72f, 0.75f, 4.4f, sp.tread, TINT_WHITE, light, 2.0f);
                texBox(v, pose, 5.6f, 41.5f, 0f, 0.36f, 0.52f, 3.6f, sp.louver, TINT_WHITE, light, 1.5f);
                texBox(v, pose, 4.3f, 47.5f, 0f, 0.68f, 0.72f, 3.8f, sp.cap, TINT_WHITE, light, 2.0f);
                texBox(v, pose, 4.65f, 47.5f, 0f, 0.35f, 0.32f, 3.2f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                // Pressurized shaft glass continuing upward cleanly from the physical 3x3 glass shaft
                texBox(v, pose, 2.35f, 44.0f, 0f, 0.22f, 8.0f, 1.55f, sp.glass, TINT_GLASS, active ? emit : light, 2.0f);
                // Vertical industrial coolant riser pipes hugging each cardinal face
                if (lod == NEAR) {
                    for (int s = -1; s <= 1; s += 2) {
                        texBox(v, pose, 4.95f, 44.5f, s * 2.15f, 0.30f, 8.5f, 0.30f, sp.rib, TINT_TITAN, light, 2.0f);
                        texBox(v, pose, 5.05f, 44.5f, s * 2.15f, 0.36f, 0.36f, 0.36f, sp.ceramic, TINT_ORANGE, light, 1.0f);
                    }
                }
            } finally { pose.popPose(); }
        }
    }

    // =========================================================================
    // ZONE 2: DENSE HEAVY MULTI-BAY ORBITAL MAGLEV SUPER-TOWER (y = 52 .. 156)
    // =========================================================================

    private static void renderSuperTower(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                         int light, int emit, float tile, boolean active) {
        final float c = 3.75f; // 4 massive armored corner super-pylons at (+-3.75, +-3.75) => 10.2-block thick tower!

        // 1) Four muscular textured corner super-pylons with ceramic outer plating & ribbed steel inner cores
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                texBox(v, pose, sx * c, 104.0f, sz * c, 1.05f, 52.0f, 1.05f, sp.rib, TINT_TITAN, light, tile);
                // Stepped ceramic outer armor cladding wrapping each corner pylon
                texBox(v, pose, sx * (c + 0.56f), 104.0f, sz * c, 0.58f, 52.0f, 0.88f, sp.cap, TINT_WHITE, light, tile);
                texBox(v, pose, sx * c, 104.0f, sz * (c + 0.56f), 0.88f, 52.0f, 0.58f, sp.cap, TINT_WHITE, light, tile);
                // Recessed dark structural spine groove along the inner corner
                texBox(v, pose, sx * (c - 0.55f), 104.0f, sz * (c - 0.55f), 0.45f, 52.0f, 0.45f, sp.tread, TINT_WHITE, light, tile);
            }
        }

        // 2) Four cardinal recessed maglev guide tracks, shaft observation glazing & dense structural cross-frames
        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                // Heavy steel maglev rail backing + glowing cyan guide track strip
                texBox(v, pose, 2.75f, 104.0f, 0f, 0.36f, 52.0f, 0.86f, sp.tread, TINT_WHITE, light, tile);
                texBox(v, pose, 2.38f, 104.0f, 0f, 0.14f, 52.0f, 0.52f, sp.guide, TINT_WHITE, active ? emit : light, 2.0f);
                // Recessed vertical armored equipment spine flanking the maglev channel
                for (int s = -1; s <= 1; s += 2) {
                    texBox(v, pose, 3.10f, 104.0f, s * 1.65f, 0.32f, 52.0f, 0.48f, sp.rib, TINT_TITAN, light, tile);
                }
                // Dense horizontal cross-frame girders every 8 blocks (ZERO spindly empty shaft!)
                for (float y = 56f; y <= 148f; y += 8f) {
                    if (Math.abs(y - HALO_Y) < 4.5f) continue;
                    texBox(v, pose, 3.75f, y, 0f, 0.52f, 0.55f, 2.85f, sp.tread, TINT_WHITE, light, 2.0f);
                    texBox(v, pose, 4.18f, y, 0f, 0.22f, 0.42f, 2.45f, sp.louver, TINT_WHITE, light, 1.5f);
                    // Crisp orange clamp collars around all 4 corner pylons every 8 blocks
                    for (int s = -1; s <= 1; s += 2) {
                        texBox(v, pose, 3.92f, y, s * 3.92f, 1.24f, 0.34f, 1.24f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                    }
                    // Tight diagonal steel K-truss bracing in every bay (NEAR & MEDIUM LOD)
                    if (lod != DISTANT && y + 8f <= 148f && Math.abs(y + 4f - HALO_Y) > 4.5f) {
                        texStrut(v, pose, 3.65f, y + 0.5f, -2.75f, 3.65f, y + 7.5f, 2.75f, 0.24f, sp.rib, TINT_DARK, light, 2.4f);
                        texStrut(v, pose, 3.65f, y + 0.5f,  2.75f, 3.65f, y + 7.5f, -2.75f, 0.24f, sp.rib, TINT_DARK, light, 2.4f);
                    }
                }
            } finally { pose.popPose(); }
        }

        // 3) Six Heavy Cantilevered Mechanical Relay, Propellant Tank & Radiator Equipment Decks
        float[] equipDecks = { 52f, 66f, 102f, 118f, 134f, 146f };
        for (int di = 0; di < equipDecks.length; di++) {
            float y = equipDecks[di];
            // Octagonal cantilevered dark-titanium structural collar deck + ceramic armored parapet
            texRing16(v, pose, 5.85f, y, 1.35f, 0.65f, sp.tread, TINT_WHITE, light, 2.0f);
            texRing16(v, pose, 6.45f, y + 0.62f, 0.65f, 0.42f, sp.cap, TINT_WHITE, light, 2.0f);
            texRing16(v, pose, 6.72f, y + 0.25f, 0.22f, 0.22f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            if (lod == DISTANT) continue;
            // 4 Cardinal recessed industrial control & louver modules + 4 diagonal pressurized coolant tanks!
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                    // Control/telemetry housing box on cardinal balcony
                    texBox(v, pose, 6.15f, y + 1.15f, 0f, 0.95f, 0.95f, 1.65f, sp.tread, TINT_WHITE, light, 1.8f);
                    texBox(v, pose, 7.12f, y + 1.15f, 0f, 0.08f, 0.82f, 0.82f,
                        di % 2 == 0 ? sp.panelClean : sp.panelDyson, TINT_WHITE, active ? emit : light, 1.65f);
                    texBox(v, pose, 6.15f, y + 2.18f, 0f, 1.02f, 0.18f, 1.72f, sp.cap, TINT_WHITE, light, 1.8f);
                    // Underside support gusset bracket
                    texStrut(v, pose, 4.1f, y - 3.2f, 0f, 6.4f, y - 0.5f, 0f, 0.34f, sp.rib, TINT_TITAN, light, 2.0f);
                } finally { pose.popPose(); }

                // Diagonal pressurized propellant/coolant storage tank pods
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(arm * 90f + 45f));
                    texBox(v, pose, 6.35f, y + 1.55f, 0f, 0.78f, 1.65f, 0.78f, sp.cap, TINT_WHITE, light, 1.6f);
                    texBox(v, pose, 6.35f, y + 3.28f, 0f, 0.62f, 0.28f, 0.62f, sp.ceramic, TINT_ORANGE, light, 1.2f);
                    texBox(v, pose, 6.35f, y + 0.15f, 0f, 0.86f, 0.32f, 0.86f, sp.tread, TINT_WHITE, light, 1.5f);
                } finally { pose.popPose(); }
            }
        }
    }

    // =========================================================================
    // ZONE 3: HEAVY ARMORED MID-SKY ORBITAL TRANSFER STATION (y = 84, 62-block span)
    // =========================================================================

    private static void renderTransferStation(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                              float t, int light, int emit, float tile, boolean active) {
        pose.pushPose();
        try {
            pose.translate(0.0, HALO_Y, 0.0);

            // 1) Massive 3-stratum 5-block-tall armored 16-gon orbital ring hull (r = 22.0, width = 4.8 blocks!)
            //    - Lower heavy dark-titanium armored keel + ceramic underside framing ribs
            texRing16(v, pose, 22.0f, -1.75f, 2.25f, 1.05f, sp.tread, TINT_WHITE, light, tile);
            texRing16(v, pose, 22.2f, -2.85f, 1.75f, 0.32f, sp.cap, TINT_WHITE, light, tile);
            //    - Mid panoramic observation concourse (flush-recessed glowing research_glass visible 360 deg!)
            texRing16(v, pose, 22.05f, 0.35f, 2.22f, 1.15f, sp.glass, TINT_GLASS, active ? emit : light, 2.2f);
            //    - Upper ceramic-white armored equipment roof + crisp safety-orange beltway trim
            texRing16(v, pose, 22.1f, 2.15f, 2.45f, 0.82f, sp.cap, TINT_WHITE, light, tile);
            texRing16(v, pose, 24.42f, -0.88f, 0.28f, 0.34f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            texRing16(v, pose, 24.48f, 1.48f, 0.26f, 0.26f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            //    - Inner ring corridor trim wall
            texRing16(v, pose, 19.65f, 0.35f, 0.35f, 1.45f, sp.tread, TINT_WHITE, light, tile);

            // 2) 16 Heavy Radial Armored Bulkhead Piers + 8 Two-Story Modular Hangar Superstructures on Roof!
            for (int k = 0; k < 16; k++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-k * 22.5f));
                    // Heavy armored bulkhead pier framing the recessed panoramic glass bays
                    texBox(v, pose, 22.1f, 0.25f, 0f, 2.68f, 2.55f, 1.18f, sp.tread, TINT_WHITE, light, 2.2f);
                    texBox(v, pose, 22.35f, 0.45f, 0f, 2.55f, 1.95f, 0.92f, sp.cap, TINT_WHITE, light, 2.2f);
                    texBox(v, pose, 24.75f, 0.35f, 0f, 0.24f, 0.95f, 0.85f, sp.louver, TINT_WHITE, light, 1.4f);
                    texBox(v, pose, 22.3f, 2.95f, 0f, 2.45f, 0.35f, 0.96f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                    texBox(v, pose, 22.3f, -2.95f, 0f, 2.25f, 0.32f, 0.96f, sp.ceramic, TINT_ORANGE, light, 2.0f);

                    // Every alternate pier (8 total): bulky 2-story Pressurized Orbital Hangar & Radar Deckhouse!
                    if (k % 2 == 1 && lod != DISTANT) {
                        texBox(v, pose, 22.1f, 4.35f, 0f, 2.15f, 1.45f, 2.95f, sp.cap, TINT_WHITE, light, 2.0f);
                        texBox(v, pose, 22.1f, 5.95f, 0f, 1.75f, 0.42f, 2.45f, sp.tread, TINT_WHITE, light, 2.0f);
                        texBox(v, pose, 24.28f, 4.45f, 0f, 0.12f, 0.72f, 1.95f, sp.glass, TINT_GLASS, active ? emit : light, 1.6f);
                        texBox(v, pose, 22.1f, 4.45f, 2.98f, 1.15f, 0.95f, 0.12f, sp.louver, TINT_WHITE, light, 1.5f);
                        texBox(v, pose, 22.1f, 4.45f, -2.98f, 1.15f, 0.95f, 0.12f, sp.louver, TINT_WHITE, light, 1.5f);
                        // Telemetry / comms mast tower + radar cross-bar atop each roof hangar
                        texBox(v, pose, 22.0f, 7.65f, 0f, 0.24f, 1.65f, 0.24f, sp.rib, TINT_TITAN, light, 1.5f);
                        texBox(v, pose, 22.0f, 8.65f, 0f, 0.22f, 0.22f, 1.45f, sp.ceramic, TINT_ORANGE, light, 1.5f);
                    }
                } finally { pose.popPose(); }
            }

            // 3) Four Monumental Enclosed Box-Girder Viaduct Bridges + Heavy Stepped Haunch Buttresses + 62-Block Docking Piers!
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-arm * 90f));

                    // Enclosed 3.6-block-tall pressurized transit viaduct (r = 4.6 .. 20.0)
                    texBox(v, pose, 12.3f, -1.25f, 0f, 7.8f, 0.85f, 1.95f, sp.tread, TINT_WHITE, light, tile);
                    texBox(v, pose, 12.3f,  0.35f, 0f, 7.6f, 0.88f, 1.88f, sp.glass, TINT_GLASS, active ? emit : light, 2.0f);
                    texBox(v, pose, 12.3f,  1.65f, 0f, 7.8f, 0.65f, 2.05f, sp.cap, TINT_WHITE, light, tile);
                    texBox(v, pose, 12.3f,  2.38f, 1.82f, 7.4f, 0.26f, 0.26f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                    texBox(v, pose, 12.3f,  2.38f, -1.82f, 7.4f, 0.26f, 0.26f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                    // Vertical structural bridge rib collars every 3.5 blocks along each viaduct
                    for (float rx = 7.2f; rx <= 17.8f; rx += 3.5f) {
                        texBox(v, pose, rx, 0.25f, 0f, 0.42f, 2.15f, 2.15f, sp.cap, TINT_WHITE, light, 2.0f);
                        texBox(v, pose, rx, -2.25f, 0f, 0.48f, 0.32f, 1.75f, sp.louver, TINT_WHITE, light, 1.5f);
                    }
                    // Heavy double-chord stepped underside haunch girders (r=4.2, y=-18 -> r=19.8, y=-2.1) + upper stay trusses
                    for (int s = -1; s <= 1; s += 2) {
                        float z = s * 1.48f;
                        texStrut(v, pose, 4.2f, -17.8f, z * 1.35f, 19.8f, -2.2f, z, 0.72f, sp.tread, TINT_WHITE, light, tile);
                        texStrut(v, pose, 4.2f, -16.0f, z * 1.35f, 19.5f, -1.1f, z, 0.46f, sp.cap, TINT_WHITE, light, tile);
                        texStrut(v, pose, 4.2f,  17.2f, z * 1.30f, 19.2f,  2.2f, z, 0.36f, sp.rib, TINT_TITAN, light, tile);
                        if (lod != DISTANT) {
                            texStrut(v, pose, 4.4f, -8.8f, z * 1.1f, 12.2f, -2.0f, z, 0.38f, sp.rib, TINT_DARK, light, 2.2f);
                        }
                    }

                    // Heavy External Orbital Freighter Docking Pier (r = 24.4 .. 31.2 => 62.4-block wingspan!)
                    texBox(v, pose, 27.6f, -1.25f, 0f, 3.4f, 0.78f, 2.45f, sp.tread, TINT_WHITE, light, 2.0f);
                    texBox(v, pose, 27.6f, -0.35f, 0f, 3.2f, 0.22f, 2.15f, sp.cap, TINT_WHITE, light, 2.0f);
                    for (int s = -1; s <= 1; s += 2) {
                        float z = s * 2.25f;
                        texBox(v, pose, 27.8f, 0.45f, z, 3.2f, 0.72f, 0.48f, sp.cap, TINT_WHITE, light, 2.0f);
                        texBox(v, pose, 27.8f, 1.25f, z, 3.0f, 0.24f, 0.36f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                        // Heavy Mooring Bollard & Docking Jaw Tower at pier tip
                        texBox(v, pose, 31.1f, 0.65f, z, 0.62f, 1.65f, 0.62f, sp.tread, TINT_WHITE, light, 1.6f);
                        texBox(v, pose, 31.5f, 0.85f, z, 0.28f, 1.05f, 0.48f, sp.ceramic, TINT_ORANGE, light, 1.5f);
                        if (lod != DISTANT) {
                            texStrut(v, pose, 23.6f, -4.6f, z * 0.85f, 29.8f, -1.75f, z, 0.38f, sp.rib, TINT_TITAN, light, 2.0f);
                        }
                    }
                    // Overhead Safety-Orange Orbital Cargo Gantry Crane Arch spanning each docking pier!
                    if (lod != DISTANT) {
                        for (int s = -1; s <= 1; s += 2) {
                            texBox(v, pose, 28.4f, 2.65f, s * 2.25f, 0.42f, 1.55f, 0.42f, sp.rib, TINT_TITAN, light, 1.8f);
                        }
                        texBox(v, pose, 28.4f, 4.15f, 0f, 0.56f, 0.48f, 2.75f, sp.ceramic, TINT_ORANGE, light, 1.8f);
                        texBox(v, pose, 28.4f, 4.65f, 0f, 0.42f, 0.22f, 2.55f, sp.cap, TINT_WHITE, light, 1.8f);
                    }
                } finally { pose.popPose(); }
            }

            // 4) Inner Counter-Rotating Electromagnetic Stabilization Ring (r = 13.8)
            pose.mulPose(Axis.YP.rotationDegrees(-t * 0.42f));
            texRing16(v, pose, 13.8f, 0.1f, 0.85f, 0.68f, sp.rib, TINT_TITAN, light, 2.0f);
            if (lod != DISTANT) {
                for (int k = 0; k < 12; k++) {
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(-k * 30f));
                        texBox(v, pose, 13.8f, 0.18f, 0f, 1.05f, 0.82f, 0.96f, sp.cap, TINT_WHITE, light, 1.6f);
                        texBox(v, pose, 13.9f, 0.85f, 0f, 0.96f, 0.26f, 0.66f, sp.ceramic, TINT_ORANGE, light, 1.6f);
                    } finally { pose.popPose(); }
                }
            }
        } finally { pose.popPose(); }
    }

    // =========================================================================
    // ZONE 4: DUAL TEXTURED HEAVY ORBITAL CARGO CLIMBERS (y = 56..72 & 98..140)
    // =========================================================================

    private static float lowerClimberY(float t) { return 63.5f - 7.5f * Mth.cos(t * (Mth.TWO_PI / 220f)); }
    private static float upperClimberY(float t) { return 118.0f + 22.0f * Mth.cos(t * (Mth.TWO_PI / 280f)); }

    private static void renderClimbers(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                       float t, int light, int emit, boolean active) {
        renderOneClimber(pose, v, sp, lod, lowerClimberY(t), light, emit, active);
        renderOneClimber(pose, v, sp, lod, upperClimberY(t), light, emit, active);
    }

    private static void renderOneClimber(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                         float y, int light, int emit, boolean active) {
        pose.pushPose();
        try {
            pose.translate(0.0, y, 0.0);
            // Heavy armored octagonal maglev carriage ring wrapping outside the 10.2-block tower (r = 6.2)
            texRing16(v, pose, 6.25f, 0f, 0.95f, 1.45f, sp.tread, TINT_WHITE, light, 2.0f);
            texRing16(v, pose, 6.85f, 0.68f, 0.55f, 0.62f, sp.cap, TINT_WHITE, light, 1.8f);
            texRing16(v, pose, 6.85f, -0.78f, 0.55f, 0.52f, sp.cap, TINT_WHITE, light, 1.8f);
            // 4 Heavy Diagonal Maglev Clamp Bogies gripping the 4 corner super-pylons
            for (int sx = -1; sx <= 1; sx += 2) {
                for (int sz = -1; sz <= 1; sz += 2) {
                    float cx = sx * 4.65f, cz = sz * 4.65f;
                    texBox(v, pose, cx, 0f, cz, 1.05f, 2.45f, 1.05f, sp.rib, TINT_TITAN, light, 1.8f);
                    texBox(v, pose, cx + sx * 0.35f, 1.65f, cz + sz * 0.35f, 0.78f, 0.42f, 0.78f, sp.ceramic, TINT_ORANGE, light, 1.5f);
                    texBox(v, pose, cx + sx * 0.35f, -1.65f, cz + sz * 0.35f, 0.78f, 0.42f, 0.78f, sp.ceramic, TINT_ORANGE, light, 1.5f);
                }
            }
            // 4 Bulky Armored Orbital Freight Containers mounted radially around the carriage (18-block span!)
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                    texBox(v, pose, 7.65f, 0.15f, 0f, 1.35f, 2.15f, 1.85f, sp.cap, TINT_WHITE, light, 2.0f);
                    texBox(v, pose, 7.65f, 2.55f, 0f, 0.95f, 0.55f, 1.35f, sp.tread, TINT_WHITE, light, 1.8f);
                    texBox(v, pose, 7.65f, -2.25f, 0f, 1.05f, 0.55f, 1.48f, sp.tread, TINT_WHITE, light, 1.8f);
                    texBox(v, pose, 7.75f, 1.58f, 0f, 1.42f, 0.28f, 1.92f, sp.ceramic, TINT_ORANGE, light, 1.8f);
                    texBox(v, pose, 7.75f, -1.32f, 0f, 1.42f, 0.26f, 1.92f, sp.ceramic, TINT_BURNT, light, 1.8f);
                    // Glowing observation/telemetry window bay + louver side vents on each freight container
                    texBox(v, pose, 9.04f, 0.35f, 0f, 0.08f, 0.78f, 1.35f, sp.glass, TINT_GLASS, active ? emit : light, 1.6f);
                    texBox(v, pose, 7.65f, 0.25f, 1.88f, 0.85f, 0.95f, 0.08f, sp.louver, TINT_WHITE, light, 1.5f);
                    texBox(v, pose, 7.65f, 0.25f, -1.88f, 0.85f, 0.95f, 0.08f, sp.louver, TINT_WHITE, light, 1.5f);
                    // Twin heavy thruster bell cowlings underneath each cargo module
                    for (int nz = -1; nz <= 1; nz += 2) {
                        texBox(v, pose, 7.65f, -3.05f, nz * 0.62f, 0.45f, 0.42f, 0.45f, sp.tread, TINT_WHITE, light, 1.2f);
                    }
                } finally { pose.popPose(); }
            }
        } finally { pose.popPose(); }
    }

    // =========================================================================
    // ZONE 5: UPPER ORBITAL MASS-DRIVER CITADEL & 97-BLOCK SOLAR CROWN (y = 156)
    // =========================================================================

    private static void renderMassDriverCitadel(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                                float t, int light, int emit, float tile, boolean active) {
        pose.pushPose();
        try {
            pose.translate(0.0, GATE_Y, 0.0);

            // 1) Central Heavy Armored Mass-Driver Launch Citadel Spire (y = -12 .. +40 relative to GATE_Y => 144..196)
            texBox(v, pose, 0f, 2.0f, 0f, 5.6f, 7.5f, 5.6f, sp.tread, TINT_WHITE, light, tile);
            texBox(v, pose, 0f, 2.0f, 0f, 5.95f, 5.4f, 5.95f, sp.cap, TINT_WHITE, light, tile);
            texBox(v, pose, 0f, 8.2f, 0f, 6.2f, 0.85f, 6.2f, sp.ceramic, TINT_ORANGE, light, 2.2f);
            // Upper stepped launch barrel (y = +9 .. +39) ringed by 4 heavy Accelerator Coil Collars!
            texBox(v, pose, 0f, 16.5f, 0f, 4.4f, 8.0f, 4.4f, sp.tread, TINT_WHITE, light, tile);
            texBox(v, pose, 0f, 28.5f, 0f, 3.2f, 9.0f, 3.2f, sp.cap, TINT_WHITE, light, tile);
            float[] coilYs = { 12.5f, 21.0f, 29.5f, 37.5f };
            float[] coilRs = { 5.4f, 4.7f, 3.9f, 3.2f };
            for (int i = 0; i < coilYs.length; i++) {
                texRing16(v, pose, coilRs[i], coilYs[i], 0.85f, 0.72f, sp.tread, TINT_WHITE, light, 2.0f);
                texRing16(v, pose, coilRs[i] + 0.55f, coilYs[i] + 0.15f, 0.42f, 0.42f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            }
            // 4 Armored vertical thermal radiator fins hugging the Launch Citadel Spire
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(arm * 90f + 45f));
                    texBox(v, pose, 5.2f, 18.0f, 0f, 1.35f, 14.0f, 0.58f, sp.louver, TINT_WHITE, light, 2.2f);
                    texBox(v, pose, 6.6f, 18.0f, 0f, 0.36f, 14.5f, 0.72f, sp.cap, TINT_WHITE, light, 2.2f);
                } finally { pose.popPose(); }
            }

            // 2) Colossal 64-Block-Wide 3-Stratum Armored Mass-Driver Ring (r = 31.0, 6.4 blocks tall × 5.6 blocks wide!)
            texRing16(v, pose, 31.0f, -2.15f, 2.75f, 1.25f, sp.tread, TINT_WHITE, light, tile);
            texRing16(v, pose, 31.2f, -3.55f, 2.15f, 0.42f, sp.cap, TINT_WHITE, light, tile);
            texRing16(v, pose, 31.05f, 0.35f, 2.72f, 1.38f, sp.glass, TINT_GLASS, active ? emit : light, 2.4f);
            texRing16(v, pose, 31.1f,  2.55f, 2.95f, 1.05f, sp.cap, TINT_WHITE, light, tile);
            texRing16(v, pose, 34.05f, -1.05f, 0.34f, 0.42f, sp.ceramic, TINT_ORANGE, light, 2.2f);
            texRing16(v, pose, 34.12f,  1.85f, 0.34f, 0.34f, sp.ceramic, TINT_ORANGE, light, 2.2f);
            texRing16(v, pose, 28.2f,   0.35f, 0.42f, 1.85f, sp.tread, TINT_WHITE, light, tile);

            // 3) 12 Bulky Radial Electromagnetic Mass-Driver Accelerator Modules mounted around the 64-block Citadel Ring!
            for (int k = 0; k < 12; k++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-k * 30f));
                    texBox(v, pose, 31.1f, 0.35f, 0f, 3.45f, 3.25f, 1.85f, sp.tread, TINT_WHITE, light, 2.4f);
                    texBox(v, pose, 31.3f, 0.65f, 0f, 3.25f, 2.45f, 1.48f, sp.cap, TINT_WHITE, light, 2.4f);
                    texBox(v, pose, 31.3f, 3.68f, 0f, 2.85f, 0.55f, 1.45f, sp.ceramic, TINT_ORANGE, light, 2.2f);
                    texBox(v, pose, 31.3f, -3.15f, 0f, 2.85f, 0.48f, 1.45f, sp.ceramic, TINT_ORANGE, light, 2.2f);
                    // Glowing Dyson reactor core control plate facing outward & louver exhausts on flanks
                    texBox(v, pose, 34.62f, 0.45f, 0f, 0.12f, 1.45f, 1.35f, sp.panelDyson, TINT_WHITE, active ? emit : light, 2.8f);
                    if (lod != DISTANT) {
                        texBox(v, pose, 31.1f, 0.45f, 1.90f, 2.15f, 1.65f, 0.12f, sp.louver, TINT_WHITE, light, 1.8f);
                        texBox(v, pose, 31.1f, 0.45f, -1.90f, 2.15f, 1.65f, 0.12f, sp.louver, TINT_WHITE, light, 1.8f);
                    }
                } finally { pose.popPose(); }
            }

            // 4) Four Monumental Enclosed Viaduct Bridges + Heavy Haunch Buttresses + 97-Block Textured Solar Collector Wings!
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-arm * 90f));
                    // Enclosed heavy transit & power viaduct (r = 5.6 .. 28.4)
                    texBox(v, pose, 17.0f, -1.55f, 0f, 11.5f, 1.05f, 2.45f, sp.tread, TINT_WHITE, light, tile);
                    texBox(v, pose, 17.0f,  0.35f, 0f, 11.2f, 1.08f, 2.34f, sp.glass, TINT_GLASS, active ? emit : light, 2.4f);
                    texBox(v, pose, 17.0f,  1.95f, 0f, 11.5f, 0.78f, 2.55f, sp.cap, TINT_WHITE, light, tile);
                    texBox(v, pose, 17.0f,  2.85f, 2.25f, 11.0f, 0.32f, 0.32f, sp.ceramic, TINT_ORANGE, light, 2.2f);
                    texBox(v, pose, 17.0f,  2.85f, -2.25f, 11.0f, 0.32f, 0.32f, sp.ceramic, TINT_ORANGE, light, 2.2f);
                    for (float rx = 9.0f; rx <= 25.0f; rx += 4.0f) {
                        texBox(v, pose, rx, 0.25f, 0f, 0.55f, 2.65f, 2.68f, sp.cap, TINT_WHITE, light, 2.2f);
                    }
                    // Heavy twin stepped underside haunch girders + upper stay trusses anchored to the Launch Citadel Spire
                    for (int s = -1; s <= 1; s += 2) {
                        float z = s * 1.85f;
                        texStrut(v, pose, 4.4f, -22.5f, z * 1.4f, 28.6f, -2.6f, z, 0.92f, sp.tread, TINT_WHITE, light, tile);
                        texStrut(v, pose, 4.4f, -20.2f, z * 1.4f, 28.2f, -1.3f, z, 0.56f, sp.cap, TINT_WHITE, light, tile);
                        texStrut(v, pose, 3.2f,  34.0f, z * 0.95f, 28.5f, 2.6f, z, 0.48f, sp.rib, TINT_TITAN, light, tile);
                        if (lod != DISTANT) {
                            texStrut(v, pose, 4.8f, -11.5f, z * 1.15f, 16.5f, -2.4f, z, 0.48f, sp.rib, TINT_DARK, light, 2.4f);
                        }
                    }

                    // Colossal Textured Orbital Solar Collector & Radiator Wing Array (r = 34.0 .. 49.0 => 98-block wingspan!)
                    texBox(v, pose, 41.2f, 0.25f, 0f, 7.6f, 0.85f, 1.15f, sp.cap, TINT_WHITE, light, 2.2f);
                    texBox(v, pose, 41.2f, -0.75f, 0f, 7.4f, 0.45f, 0.88f, sp.tread, TINT_WHITE, light, 2.2f);
                    texBox(v, pose, 49.0f, 0.25f, 0f, 0.82f, 1.25f, 1.65f, sp.ceramic, TINT_ORANGE, light, 1.8f);
                    // Three stepped banks of REAL textured solar_panel_top photovoltaic collector wings on each flank!
                    for (int s = -1; s <= 1; s += 2) {
                        // Outer white ceramic structural wing fence + orange leading tip
                        texBox(v, pose, 41.0f, 0.25f, s * 7.25f, 7.4f, 0.42f, 0.34f, sp.cap, TINT_WHITE, light, 2.2f);
                        texBox(v, pose, 48.2f, 0.25f, s * 4.20f, 0.34f, 0.38f, 3.15f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                        // 3 distinct stepped photovoltaic panel modules (r=34.5..38.5, 39.0..43.0, 43.5..47.5)
                        for (int bi = 0; bi < 3; bi++) {
                            float bx = 36.6f + bi * 4.45f;
                            texBox(v, pose, bx, 0.22f, s * 4.15f, 1.98f, 0.22f, 2.85f, sp.solar, TINT_WHITE, light, 1.5f);
                            // Structural cross-spar between panel banks
                            texBox(v, pose, bx + 2.22f, 0.24f, s * 4.15f, 0.26f, 0.34f, 3.05f, sp.rib, TINT_TITAN, light, 1.8f);
                        }
                    }
                } finally { pose.popPose(); }
            }

            // 5) Counter-rotating inner Electromagnetic Accelerator Ring (r = 20.5)
            pose.mulPose(Axis.YP.rotationDegrees(t * 0.34f));
            texRing16(v, pose, 20.5f, 0.25f, 1.05f, 0.85f, sp.rib, TINT_TITAN, light, 2.2f);
            if (lod != DISTANT) {
                for (int k = 0; k < 16; k++) {
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(-k * 22.5f));
                        texBox(v, pose, 20.5f, 0.32f, 0f, 1.35f, 1.05f, 1.15f, sp.cap, TINT_WHITE, light, 1.8f);
                        texBox(v, pose, 20.6f, 1.18f, 0f, 1.25f, 0.32f, 0.78f, sp.ceramic, TINT_ORANGE, light, 1.8f);
                    } finally { pose.popPose(); }
                }
            }
        } finally { pose.popPose(); }
    }

    // =========================================================================
    // ZONE 6: DEEP-SPACE TETHER RAILS, 5 ORBITAL RELAY STATIONS & ESCAPE SHUTTLE
    // =========================================================================

    private static void renderUpperTetherSolid(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                               float t, int light, int emit, boolean active) {
        // 4 Textured braided high-altitude guide tension columns rising from Citadel Spire (y=194) to y=332
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                float x = sx * 1.65f, z = sz * 1.65f;
                texBox(v, pose, x, 263.0f, z, 0.34f, 69.0f, 0.34f, sp.rib, TINT_TITAN, light, 3.0f);
                texBox(v, pose, x + sx * 0.20f, 263.0f, z + sz * 0.20f, 0.18f, 69.0f, 0.18f, sp.cap, TINT_WHITE, light, 3.0f);
            }
        }
        // 5 Detailed Textured Miniature Orbital Relay Buoy Stations punctuating the ascent into orbit!
        float[] buoys = { 212f, 240f, 268f, 296f, 324f };
        for (int i = 0; i < buoys.length; i++) {
            float y = buoys[i];
            float r = 5.6f - i * 0.45f;
            texRing16(v, pose, r, y, 0.68f, 0.56f, sp.tread, TINT_WHITE, light, 2.0f);
            texRing16(v, pose, r + 0.25f, y + 0.48f, 0.52f, 0.32f, sp.cap, TINT_WHITE, light, 2.0f);
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(arm * 90f + 45f));
                    texBox(v, pose, r + 0.15f, y + 0.2f, 0f, 0.72f, 0.78f, 0.72f, sp.ceramic, TINT_ORANGE, light, 1.5f);
                    if (lod != DISTANT) {
                        // Mini photovoltaic stabilizer vanes on each orbital relay station
                        texBox(v, pose, r + 2.15f, y + 0.2f, 0f, 1.35f, 0.14f, 0.85f, sp.solar, TINT_WHITE, light, 1.4f);
                    }
                } finally { pose.popPose(); }
            }
        }
        // Textured aerodynamic Orbital Escape Shuttle blasting continuously upward from y=198 to y=322!
        if (active && lod != DISTANT) {
            float u = (t % 240f) / 240f;
            float py = 198.0f + u * 124.0f;
            pose.pushPose();
            try {
                pose.translate(0.0, py, 0.0);
                pose.mulPose(Axis.YP.rotationDegrees(t * 0.5f));
                texBox(v, pose, 0f, 0f, 0f, 2.45f, 1.85f, 2.45f, sp.tread, TINT_WHITE, light, 1.8f);
                texBox(v, pose, 0f, 2.45f, 0f, 1.85f, 1.15f, 1.85f, sp.cap, TINT_WHITE, light, 1.8f);
                texBox(v, pose, 0f, 3.85f, 0f, 1.05f, 0.75f, 1.05f, sp.cap, TINT_WHITE, light, 1.5f);
                texBox(v, pose, 0f, 1.25f, 0f, 2.62f, 0.34f, 2.62f, sp.ceramic, TINT_ORANGE, light, 1.8f);
                texBox(v, pose, 0f, 0.25f, 0f, 2.55f, 0.58f, 1.35f, sp.glass, TINT_GLASS, emit, 1.6f);
                texBox(v, pose, 0f, 0.25f, 0f, 1.35f, 0.58f, 2.55f, sp.glass, TINT_GLASS, emit, 1.6f);
            } finally { pose.popPose(); }
        }
    }

    // =========================================================================
    // ADDITIVE GLOW EFFECTS (BEACONS, RUNWAY CURTAINS, PLUMES, CONDUIT)
    // =========================================================================

    private static void renderTowerAndStationGlow(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        var c = lod == NEAR ? C48 : (lod == MEDIUM ? C24 : C12);
        var m = pose.last().pose();
        float strobe = 0.55f + 0.45f * Mth.sin(t * 0.24f);

        // 1) Equipment deck corner aviation & telemetry beacons along the super-tower
        float[] decks = { 52f, 66f, 102f, 118f, 134f, 146f };
        for (int i = 0; i < decks.length; i++) {
            float y = decks[i];
            int col = i % 2 == 0 ? ORANGE_BRIGHT : CYAN;
            int a = (int) (145 + 100 * (0.5f + 0.5f * Mth.sin(t * 0.18f - i * 0.9f)));
            for (int sx = -1; sx <= 1; sx += 2) {
                for (int sz = -1; sz <= 1; sz += 2) {
                    flatBox(v, m, sx * 5.25f, y + 0.25f, sz * 5.25f, 0.24f, 0.24f, 0.24f, col, a);
                }
            }
        }

        // 2) Transfer Station (y = 84) under-hull bay floodlights, holographic docking curtains & runway strobes
        pose.pushPose();
        try {
            pose.translate(0.0, HALO_Y, 0.0);
            var hm = pose.last().pose();
            strip(v, hm, c, 24.55f, 25.65f, 0.35f, 0.35f, ICE, 96, DEEP_BLUE, 0);
            strip(v, hm, c, 21.05f, 23.15f, -3.22f, -3.22f, CYAN, 162, ICE, 185);
            // 16 crisp glowing underside docking bay floodlight fixtures & 8 roof hangar mast beacons
            for (int k = 0; k < 16; k++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-k * 22.5f));
                    var pm = pose.last().pose();
                    flatBox(v, pm, 22.15f, -3.28f, 0f, 0.75f, 0.08f, 0.55f, k % 2 == 0 ? ICE_WHITE : AMBER, 215);
                    if (k % 2 == 1) {
                        flatBox(v, pm, 22.0f, 9.45f, 0f, 0.28f, 0.28f, 0.28f, ORANGE_BRIGHT, (int) (220 * strobe));
                    }
                } finally { pose.popPose(); }
            }
            for (int k = 0; k < 8; k++) {
                int start = k * c.count / 8;
                int segs = Math.max(1, c.count / 24);
                for (int i = 0; i < segs; i++) {
                    segment(v, hm, c, (start + i) % c.count, 21.5f, 20.4f, -3.25f, -11.5f, ICE, 78, DEEP_BLUE, 0);
                }
            }
            float wave = 3.0f - ((t * 0.14f) % 4.0f);
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-arm * 90f));
                    var am = pose.last().pose();
                    flatBox(v, am, 12.3f, -2.18f, 0f, 7.2f, 0.06f, 0.32f, CYAN, 165);
                    for (int idx = 0; idx < 4; idx++) {
                        float bx = 25.0f + idx * 1.65f;
                        float dist = Math.abs(idx - wave);
                        float hit = Mth.clamp(1.0f - Math.min(dist, 4.0f - dist) * 0.85f, 0f, 1f);
                        int col = hit > 0.35f ? (idx == 3 ? SNOW : CYAN) : AMBER;
                        int a = (int) (110 + 135 * hit);
                        for (int s = -1; s <= 1; s += 2) {
                            flatBox(v, am, bx, 1.52f, s * 2.25f, 0.32f, 0.14f, 0.16f, col, a);
                        }
                    }
                    for (int s = -1; s <= 1; s += 2) {
                        flatBox(v, am, 31.85f, 0.85f, s * 2.25f, 0.18f, 0.45f, 0.22f,
                            arm % 2 == 0 ? ICE : ORANGE_BRIGHT, (int) (220 * strobe));
                    }
                } finally { pose.popPose(); }
            }
            pose.mulPose(Axis.YP.rotationDegrees(-t * 0.42f));
            var im = pose.last().pose();
            strip(v, im, c, 12.92f, 12.92f, -0.22f, 0.22f, GOLD, 178, SOLAR_WHITE, 198);
            strip(v, im, c, 14.68f, 14.68f, -0.18f, 0.18f, CYAN, 142, ICE, 168);
        } finally { pose.popPose(); }

        // 3) Upper Mass-Driver Citadel (y = 156) accelerator flux rails, underside bay lights & wingtip strobes
        pose.pushPose();
        try {
            pose.translate(0.0, GATE_Y, 0.0);
            var gm = pose.last().pose();
            strip(v, gm, c, 34.25f, 36.25f, 0.35f, 0.35f, ICE, 112, DEEP_BLUE, 0);
            strip(v, gm, c, 29.85f, 32.55f, -4.02f, -4.02f, CYAN, 168, ICE, 195);
            for (int k = 0; k < 12; k++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-k * 30f));
                    var km = pose.last().pose();
                    flatBox(v, km, 31.1f, -3.72f, 0f, 1.05f, 0.10f, 0.72f, k % 2 == 0 ? ICE_WHITE : AMBER, 225);
                    flatBox(v, km, 31.3f, 4.32f, 0f, 0.55f, 0.16f, 0.45f, CYAN, 205);
                } finally { pose.popPose(); }
            }
            strip(v, gm, c, 6.8f, 6.8f, -6.5f, 16.0f, DEEP_BLUE, 0, CYAN, 68);
            strip(v, gm, c, 6.8f, 6.8f, 16.0f, 32.0f, CYAN, 68, DEEP_BLUE, 0);
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-arm * 90f));
                    var am = pose.last().pose();
                    flatBox(v, am, 17.0f, -2.68f, 0f, 10.6f, 0.08f, 0.45f, CYAN, 172);
                    for (int s = -1; s <= 1; s += 2) {
                        flatBox(v, am, 41.0f, 0.50f, s * 4.15f, 6.4f, 0.04f, 0.16f, CYAN, 145);
                        flatBox(v, am, 41.0f, -0.06f, s * 4.15f, 6.4f, 0.04f, 0.22f, ICE, 155);
                    }
                    flatBox(v, am, 49.95f, 0.25f, 0f, 0.42f, 0.68f, 0.68f,
                        arm % 2 == 0 ? ORANGE_BRIGHT : SNOW, (int) (235 * strobe));
                } finally { pose.popPose(); }
            }
            pose.mulPose(Axis.YP.rotationDegrees(t * 0.34f));
            var im = pose.last().pose();
            strip(v, im, c, 19.42f, 19.42f, -0.32f, 0.32f, GOLD, 195, SOLAR_WHITE, 215);
            strip(v, im, c, 21.58f, 21.58f, -0.26f, 0.26f, CYAN, 158, ICE, 188);
        } finally { pose.popPose(); }
    }

    private static void renderClimberPlumes(PoseStack pose, VertexConsumer light, float t) {
        drawClimberPlume(pose, light, lowerClimberY(t), Mth.sin(t * (Mth.TWO_PI / 220f)));
        drawClimberPlume(pose, light, upperClimberY(t), -Mth.sin(t * (Mth.TWO_PI / 280f)));
    }

    private static void drawClimberPlume(PoseStack pose, VertexConsumer light, float y, float asc) {
        float boost = Math.max(0.32f, asc);
        float plumeLen = 3.2f + 7.5f * boost;
        pose.pushPose();
        try {
            pose.translate(0.0, y, 0.0);
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                    for (int nz = -1; nz <= 1; nz += 2) {
                        pose.pushPose();
                        try {
                            pose.translate(7.65f, -3.45f, nz * 0.62f);
                            var pm = pose.last().pose();
                            strip(light, pm, C12, 0.44f, 0.12f, 0f, -plumeLen, DEEP_BLUE, 88, DEEP_BLUE, 0);
                            strip(light, pm, C12, 0.32f, 0.08f, 0f, -0.78f * plumeLen, CYAN, 182, DEEP_BLUE, 0);
                            strip(light, pm, C12, 0.19f, 0.04f, 0f, -0.50f * plumeLen, SNOW, 242, ICE, 0);
                        } finally { pose.popPose(); }
                    }
                } finally { pose.popPose(); }
            }
        } finally { pose.popPose(); }
    }

    private static void renderEscapePodPlume(PoseStack pose, VertexConsumer light, float t) {
        float u = (t % 240f) / 240f;
        float y = 198.0f + u * 124.0f;
        float f = Mth.clamp((CABLE_TOP - y) / 64f, 0f, 1f);
        float fadeTop = f * f * (3f - 2f * f);
        if (fadeTop <= 0.04f) return;
        pose.pushPose();
        try {
            pose.translate(0.0, y, 0.0);
            var m = pose.last().pose();
            strip(light, m, C12, 1.45f, 0.28f, -1.9f, -15.5f, DEEP_BLUE, (int) (108 * fadeTop), DEEP_BLUE, 0);
            strip(light, m, C12, 0.92f, 0.16f, -1.9f, -11.5f, CYAN, (int) (192 * fadeTop), DEEP_BLUE, 0);
            strip(light, m, C12, 0.48f, 0.08f, -1.9f, -7.2f, SNOW, (int) (242 * fadeTop), ICE, 0);
        } finally { pose.popPose(); }
    }

    // =========================================================================
    // ZERO-ALLOCATION WORLD-SCALE TILED ATLAS PRIMITIVES (NO STRETCH, NO BLEED!)
    // =========================================================================

    private static void texBox(VertexConsumer v, PoseStack pose, float cx, float cy, float cz,
                               float hx, float hy, float hz, TextureAtlasSprite sp, int rgb, int light, float tile) {
        var last = pose.last();
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        float x0 = cx - hx, x1 = cx + hx, y0 = cy - hy, y1 = cy + hy, z0 = cz - hz, z1 = cz + hz;
        float w = hx * 2f, h = hy * 2f, d = hz * 2f;
        // +Z (South)
        tiledQuad(v, last, x0, y0, z1,  w, 0, 0,  0, h, 0,  0, 0, 1,  w, h, sp, r, g, b, light, tile);
        // -Z (North)
        tiledQuad(v, last, x1, y0, z0, -w, 0, 0,  0, h, 0,  0, 0, -1, w, h, sp, r, g, b, light, tile);
        // +X (East)
        tiledQuad(v, last, x1, y0, z1,  0, 0, -d, 0, h, 0,  1, 0, 0,  d, h, sp, r, g, b, light, tile);
        // -X (West)
        tiledQuad(v, last, x0, y0, z0,  0, 0, d,  0, h, 0, -1, 0, 0,  d, h, sp, r, g, b, light, tile);
        // +Y (Top)
        tiledQuad(v, last, x0, y1, z1,  w, 0, 0,  0, 0, -d, 0, 1, 0,  w, d, sp, r, g, b, light, tile);
        // -Y (Bottom)
        tiledQuad(v, last, x0, y0, z0,  w, 0, 0,  0, 0, d,  0, -1, 0, w, d, sp, r, g, b, light, tile);
    }

    /** Subdivides a rectangular face cleanly so each tile maps strictly within [u0..u1] x [v0..v1] of the atlas sprite. */
    private static void tiledQuad(VertexConsumer v, PoseStack.Pose pose,
                                  float ox, float oy, float oz,
                                  float ux, float uy, float uz,
                                  float vx, float vy, float vz,
                                  float nx, float ny, float nz,
                                  float uLen, float vLen,
                                  TextureAtlasSprite sp, int r, int g, int b, int light, float tile) {
        int nu = Math.max(1, Math.min(24, (int) Math.ceil(uLen / tile)));
        int nv = Math.max(1, Math.min(36, (int) Math.ceil(vLen / tile)));
        float u0 = sp.getU0(), u1 = sp.getU1();
        float v0 = sp.getV0(), v1 = sp.getV1();
        float du = u1 - u0, dv = v1 - v0;

        for (int iu = 0; iu < nu; iu++) {
            float su0 = (float) iu / nu, su1 = (float) (iu + 1) / nu;
            float tu1 = u0 + du * Math.min(1f, (uLen / tile) - iu * (uLen / (tile * nu)));
            if (nu > 1) tu1 = u1;
            for (int iv = 0; iv < nv; iv++) {
                float sv0 = (float) iv / nv, sv1 = (float) (iv + 1) / nv;
                float tv1 = v0 + dv * Math.min(1f, (vLen / tile) - iv * (vLen / (tile * nv)));
                if (nv > 1) tv1 = v1;

                float ax = ox + ux * su0 + vx * sv0, ay = oy + uy * su0 + vy * sv0, az = oz + uz * su0 + vz * sv0;
                float bx = ox + ux * su1 + vx * sv0, by = oy + uy * su1 + vy * sv0, bz = oz + uz * su1 + vz * sv0;
                float cx = ox + ux * su1 + vx * sv1, cy = oy + uy * su1 + vy * sv1, cz = oz + uz * su1 + vz * sv1;
                float dx = ox + ux * su0 + vx * sv1, dy = oy + uy * su0 + vy * sv1, dz = oz + uz * su0 + vz * sv1;

                emit(v, pose, ax, ay, az, r, g, b, u0,  tv1, light, nx, ny, nz);
                emit(v, pose, bx, by, bz, r, g, b, tu1, tv1, light, nx, ny, nz);
                emit(v, pose, cx, cy, cz, r, g, b, tu1, v0,  light, nx, ny, nz);
                emit(v, pose, dx, dy, dz, r, g, b, u0,  v0,  light, nx, ny, nz);
            }
        }
    }

    /** Crisp 16-sided architectural ring built from world-tiled textured quad segments. */
    private static void texRing16(VertexConsumer v, PoseStack pose, float radius, float yCenter,
                                  float halfW, float halfH, TextureAtlasSprite sp, int rgb, int light, float tile) {
        var last = pose.last();
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        float rIn = radius - halfW, rOut = radius + halfW;
        float y0 = yCenter - halfH, y1 = yCenter + halfH;
        float h = halfH * 2f, w = halfW * 2f;
        float segOutLen = radius * Mth.TWO_PI / C16_RING.count;

        for (int i = 0; i < C16_RING.count; i++) {
            float c0 = C16_RING.x[i], s0 = C16_RING.z[i];
            float c1 = C16_RING.x[i + 1], s1 = C16_RING.z[i + 1];
            float mx = (c0 + c1) * 0.5f, mz = (s0 + s1) * 0.5f;
            float mLen = Mth.sqrt(mx * mx + mz * mz);
            float onx = mx / mLen, onz = mz / mLen;

            float ox0 = c0 * rOut, oz0 = s0 * rOut, ox1 = c1 * rOut, oz1 = s1 * rOut;
            float ix0 = c0 * rIn,  iz0 = s0 * rIn,  ix1 = c1 * rIn,  iz1 = s1 * rIn;

            // Outer wall
            tiledQuad(v, last, ox0, y0, oz0, ox1 - ox0, 0, oz1 - oz0, 0, h, 0, onx, 0, onz, segOutLen, h, sp, r, g, b, light, tile);
            // Inner wall
            tiledQuad(v, last, ix1, y0, iz1, ix0 - ix1, 0, iz0 - iz1, 0, h, 0, -onx, 0, -onz, segOutLen, h, sp, r, g, b, light, tile);
            // Top face
            tiledQuad(v, last, ix0, y1, iz0, ix1 - ix0, 0, iz1 - iz0, ox0 - ix0, 0, oz0 - iz0, 0, 1, 0, segOutLen, w, sp, r, g, b, light, tile);
            // Bottom face
            tiledQuad(v, last, ox0, y0, oz0, ox1 - ox0, 0, oz1 - oz0, ix0 - ox0, 0, iz0 - oz0, 0, -1, 0, segOutLen, w, sp, r, g, b, light, tile);
        }
    }

    /** World-tiled 3D textured steel girder / diagonal haunch strut connecting A to B. */
    private static void texStrut(VertexConsumer v, PoseStack pose,
                                 float ax, float ay, float az, float bx, float by, float bz,
                                 float halfR, TextureAtlasSprite sp, int rgb, int light, float tile) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4f) return;
        float dnx = dx / len, dny = dy / len, dnz = dz / len;
        float refX = Math.abs(dny) > 0.92f ? 1f : 0f;
        float refY = Math.abs(dny) > 0.92f ? 0f : 1f;
        float ux = -dnz * refY, uy = dnz * refX, uz = dnx * refY;
        float uLen = Mth.sqrt(ux * ux + uy * uy + uz * uz);
        if (uLen < 1e-5f) return;
        ux /= uLen; uy /= uLen; uz /= uLen;
        float wx = dny * uz - dnz * uy;
        float wy = dnz * ux - dnx * uz;
        float wz = dnx * uy - dny * ux;

        float urx = ux * halfR, ury = uy * halfR, urz = uz * halfR;
        float wrx = wx * halfR, wry = wy * halfR, wrz = wz * halfR;
        var last = pose.last();
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        float w = halfR * 2f;

        tiledQuad(v, last, ax - urx + wrx, ay - ury + wry, az - urz + wrz, 2*urx, 2*ury, 2*urz, dx, dy, dz,  wx,  wy,  wz, w, len, sp, r, g, b, light, tile);
        tiledQuad(v, last, ax + urx - wrx, ay + ury - wry, az + urz - wrz, -2*urx, -2*ury, -2*urz, dx, dy, dz, -wx, -wy, -wz, w, len, sp, r, g, b, light, tile);
        tiledQuad(v, last, ax + urx - wrx, ay + ury - wry, az + urz - wrz, 2*wrx, 2*wry, 2*wrz, dx, dy, dz,  ux,  uy,  uz, w, len, sp, r, g, b, light, tile);
        tiledQuad(v, last, ax - urx + wrx, ay - ury + wry, az - urz + wrz, -2*wrx, -2*wry, -2*wrz, dx, dy, dz, -ux, -uy, -uz, w, len, sp, r, g, b, light, tile);
    }

    private static void emit(VertexConsumer v, PoseStack.Pose pose,
                             float x, float y, float z, int r, int g, int b,
                             float u, float vCoord, int light, float nx, float ny, float nz) {
        v.addVertex(pose, x, y, z)
            .setColor(r, g, b, 255)
            .setUv(u, vCoord)
            .setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light)
            .setNormal(pose, nx, ny, nz);
    }
}
