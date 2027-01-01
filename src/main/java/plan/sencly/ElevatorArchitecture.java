package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import plan.sencly.multiblock.CoreDetail;
import static plan.sencly.MegastructureDetail.*;
import static plan.sencly.AtlasArchitecture.*;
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

    private static final float[] SERVICE_DECKS = {52f, 102f, 134f};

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
                    // One sleeve per corner. The adjacent face shares this joint.
                    texBox(v, pose, 3.92f, y, 3.92f, 1.24f, 0.34f, 1.24f, sp.tread, TINT_WHITE, light, tile);
                    // Tight diagonal steel K-truss bracing in every bay (NEAR & MEDIUM LOD)
                    if (lod != DISTANT && y + 8f <= 148f && Math.abs(y + 4f - HALO_Y) > 4.5f) {
                        texStrut(v, pose, 3.65f, y + 0.5f, -2.75f, 3.65f, y + 7.5f, 2.75f, 0.24f, sp.rib, TINT_DARK, light, 2.4f);
                        texStrut(v, pose, 3.65f, y + 0.5f,  2.75f, 3.65f, y + 7.5f, -2.75f, 0.24f, sp.rib, TINT_DARK, light, 2.4f);
                    }
                }
            } finally { pose.popPose(); }
        }

        // 3) Three Heavy Cantilevered Mechanical Relay, Propellant Tank & Radiator Equipment Decks

        for (int di = 0; di < SERVICE_DECKS.length; di++) {
            float y = SERVICE_DECKS[di];
            // Octagonal cantilevered dark-titanium structural collar deck + ceramic armored parapet
            texRing(v, pose, C16, 5.85f, y, 1.35f, 0.65f, sp.tread, TINT_WHITE, light, 2.0f);
            texRing(v, pose, C16, 6.45f, y + 0.62f, 0.65f, 0.42f, sp.cap, TINT_WHITE, light, 2.0f);
            texRing(v, pose, C16, 6.72f, y + 0.25f, 0.22f, 0.22f, sp.ceramic, TINT_ORANGE, light, 2.0f);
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

            // 1) Massive 3-stratum 5-block-tall armored 48-segment orbital ring hull (r = 22.0, width = 4.8 blocks!)
            //    - Lower heavy dark-titanium armored keel + ceramic underside framing ribs
            texRing(v, pose, C48, 22.0f, -1.75f, 2.25f, 1.05f, sp.tread, TINT_WHITE, light, tile);
            texRing(v, pose, C48, 22.2f, -2.85f, 1.75f, 0.32f, sp.cap, TINT_WHITE, light, tile);
            //    - Mid panoramic observation concourse (flush-recessed glowing research_glass visible 360 deg!)
            texRing(v, pose, C48, 22.05f, 0.35f, 2.22f, 1.15f, sp.glass, TINT_GLASS, active ? emit : light, 2.2f);
            //    - Upper ceramic-white armored equipment roof + crisp safety-orange beltway trim
            texRing(v, pose, C48, 22.1f, 2.15f, 2.45f, 0.82f, sp.cap, TINT_WHITE, light, tile);
            texRing(v, pose, C48, 24.42f, -0.88f, 0.28f, 0.34f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            texRing(v, pose, C48, 24.48f, 1.48f, 0.26f, 0.26f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            //    - Inner ring corridor trim wall
            texRing(v, pose, C48, 19.65f, 0.35f, 0.35f, 1.45f, sp.tread, TINT_WHITE, light, tile);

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
            texRing(v, pose, C48, 13.8f, 0.1f, 0.85f, 0.68f, sp.rib, TINT_TITAN, light, 2.0f);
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
            texRing(v, pose, C16, 6.25f, 0f, 0.95f, 1.45f, sp.tread, TINT_WHITE, light, 2.0f);
            texRing(v, pose, C16, 6.85f, 0.68f, 0.55f, 0.62f, sp.cap, TINT_WHITE, light, 1.8f);
            texRing(v, pose, C16, 6.85f, -0.78f, 0.55f, 0.52f, sp.cap, TINT_WHITE, light, 1.8f);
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
    // ZONE 5: UPPER ORBITAL MASS-DRIVER CITADEL & SWEPT SOLAR CROWN (y = 156)
    // =========================================================================

    // The long axis carries raked solar arrays, the short axis carries
    // downward facing telemetry horns. Navigation lights share the same hinge.
    private static void wingHinge(PoseStack pose, int arm) {
        pose.translate(33.6f, 0.25f, 0f);
        pose.mulPose(Axis.ZP.rotationDegrees(arm % 2 == 0 ? 28f : -38f));
    }

    private static void renderWing(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                   int arm, int light, int lamp, float tile) {
        wingHinge(pose, arm);
        texBox(v, pose, 7.8f, 0, 0, 8.1f, 0.84f, 1.05f, sp.tread, TINT_WHITE, light, tile);
        texBox(v, pose, 7.6f, 0.78f, 0, 7.9f, 0.36f, 1.14f, sp.cap, TINT_WHITE, light, tile);
        texBox(v, pose, 15.45f, 0, 0, 0.58f, 1.18f, 1.26f, sp.ceramic, TINT_ORANGE, light, tile);
        for (int side = -1; side <= 1; side += 2) {
            if (arm % 2 != 0) {
                texBeam(v,pose, 0,0,side*4, 13,0,side, 0.52f,0.78f,sp.cap,TINT_IVORY,light,tile);
                texBox(v,pose, 2,0,side*2, 2.2f,1.25f,1.5f,sp.louver,TINT_WHITE,light,tile);
                texBox(v,pose, 10,-0.84f,side*0.72f, 4,0.14f,0.14f,sp.guide,TINT_WHITE,lamp,tile);
                continue;
            }
            for (int bank = 0; bank < 4; bank++) {
                float x = 2.1f + 3.7f * bank;
                float span = 10.8f - 2.1f * bank;
                float z = side * (1 + span / 2);
                texBox(v,pose,x,0,z,1.72f,0.22f,span/2,sp.solar,TINT_WHITE,light,tile);
                texBox(v,pose,x,0,side*(1+span),1.82f,0.39f,0.3f,
                        sp.ceramic,bank == 0 ? TINT_ORANGE : TINT_IVORY,light,tile);
                if (lod == DISTANT) continue;
                texBox(v,pose,x-1.8f,0,z,0.16f,0.38f,span/2,sp.rib,TINT_TITAN,light,tile);
                texStrut(v,pose,x,-0.6f,side,x,-0.25f,side*span,0.15f,sp.cap,TINT_WHITE,light,tile);
            }
        }
    }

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
                texRing(v, pose, C16, coilRs[i], coilYs[i], 0.85f, 0.72f, sp.tread, TINT_WHITE, light, 2.0f);
                texRing(v, pose, C16, coilRs[i] + 0.55f, coilYs[i] + 0.15f, 0.42f, 0.42f, sp.ceramic, TINT_ORANGE, light, 2.0f);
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
            texRing(v, pose, C48, 31.0f, -2.15f, 2.75f, 1.25f, sp.tread, TINT_WHITE, light, tile);
            texRing(v, pose, C48, 31.2f, -3.55f, 2.15f, 0.42f, sp.cap, TINT_WHITE, light, tile);
            texRing(v, pose, C48, 31.05f, 0.35f, 2.72f, 1.38f, sp.glass, TINT_GLASS, active ? emit : light, 2.4f);
            texRing(v, pose, C48, 31.1f,  2.55f, 2.95f, 1.05f, sp.cap, TINT_WHITE, light, tile);
            texRing(v, pose, C48, 34.05f, -1.05f, 0.34f, 0.42f, sp.ceramic, TINT_ORANGE, light, 2.2f);
            texRing(v, pose, C48, 34.12f,  1.85f, 0.34f, 0.34f, sp.ceramic, TINT_ORANGE, light, 2.2f);
            texRing(v, pose, C48, 28.2f,   0.35f, 0.42f, 1.85f, sp.tread, TINT_WHITE, light, tile);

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

            // 4) Four Monumental Enclosed Viaduct Bridges + Heavy Haunch Buttresses + Raked Solar Arrays and Antennas!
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

                    renderWing(pose, v, sp, lod, arm, light, active ? emit : light, tile);
                } finally { pose.popPose(); }
            }

            // 5) Counter-rotating inner Electromagnetic Accelerator Ring (r = 20.5)
            pose.mulPose(Axis.YP.rotationDegrees(t * 0.34f));
            texRing(v, pose, C48, 20.5f, 0.25f, 1.05f, 0.85f, sp.rib, TINT_TITAN, light, 2.2f);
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
            texRing(v, pose, C16, r, y, 0.68f, 0.56f, sp.tread, TINT_WHITE, light, 2.0f);
            texRing(v, pose, C16, r + 0.25f, y + 0.48f, 0.52f, 0.32f, sp.cap, TINT_WHITE, light, 2.0f);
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

        for (int i = 0; i < SERVICE_DECKS.length; i++) {
            float y = SERVICE_DECKS[i];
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
                    wingHinge(pose, arm);
                    flatBox(v, pose.last().pose(), 16.1f, 0f, 0f, 0.34f, 0.42f, 0.42f,
                            arm % 2 == 0 ? ORANGE_BRIGHT : SNOW, (int)(225 * strobe));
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

}
