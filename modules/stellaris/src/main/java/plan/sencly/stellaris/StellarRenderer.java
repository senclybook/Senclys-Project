package plan.sencly.stellaris;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import plan.sencly.SectorAtlas;
import plan.sencly.WorldAtlas;
import plan.sencly.OrbitView;


final class StellarRenderer{
    private StellarRenderer(){}
    private static final float[][] STAR_DIRS = buildStarDirs();
    private static final int[] STAR_COLORS = buildStarColors();
    private static final float[] STREAK_OFFSETS = buildStreakOffsets();

    private static float[][] buildStarDirs() {
        Random rng = new Random(0x5E4C7A2B11L);
        float[][] dirs = new float[260][3];
        for (int i = 0; i < dirs.length; i++) {
            double u = rng.nextDouble() * 2.0 - 1.0;
            double phi = rng.nextDouble() * Math.PI * 2.0;
            double s = Math.sqrt(Math.max(0.0, 1.0 - u * u));
            dirs[i][0] = (float) (s * Math.cos(phi));
            dirs[i][1] = (float) u;
            dirs[i][2] = (float) (s * Math.sin(phi));
        }
        return dirs;
    }

    private static int[] buildStarColors() {
        Random rng = new Random(0x91FA3302L);
        int[] pal = {0xFFFFFF, 0xD8ECFF, 0xFFE8C8, 0xA8D8FF, 0xDFC8FF};
        int[] out = new int[260];
        for (int i = 0; i < out.length; i++) out[i] = pal[rng.nextInt(pal.length)];
        return out;
    }

    private static float[] buildStreakOffsets() {
        Random rng = new Random(0x44BEEF11L);
        float[] out = new float[72 * 3];
        for (int i = 0; i < 72; i++) {
            double ang = rng.nextDouble() * Math.PI * 2.0;
            double rad = 3.2 + rng.nextDouble() * 14.0;
            out[i * 3] = (float) (Math.cos(ang) * rad);
            out[i * 3 + 1] = (float) (Math.sin(ang) * rad);
            out[i * 3 + 2] = (float) (rng.nextDouble() * 48.0);
        }
        return out;
    }
    static void surface(RenderLevelStageEvent event,Minecraft mc){
        var atlas=WorldAtlas.client();
        if(atlas==null||mc.level==null||event.getCamera().getFluidInCamera()!=net.minecraft.world.level.material.FogType.NONE)return;
        var body=atlas.find(mc.level.dimension().location().toString()).orElse(null);
        if(body==null)return;
        boolean home=body.home();
        boolean visible=plan.sencly.OrbitalPreferences.detail()>0&&!OrbitView.rings(body.system()).isEmpty();
        if(home&&!visible)return;
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double time=mc.level.getGameTime()+partial;
        double angle=mc.level.getSunAngle(partial);
        float y=(float)Math.cos(angle),x=(float)-Math.sin(angle);
        var poses=event.getPoseStack();
        var buffers=mc.renderBuffers().bufferSource();
        poses.pushPose();poses.mulPose(event.getModelViewMatrix());
        try{
            var pose=poses.last();var out=buffers.getBuffer(RenderType.debugQuads());
            if(!home){
                // The other bodies of this actual system share a local horizon and apparent solar day.
                var radial=new Vec3(body.x()-body.star().x(),body.y()-135,body.z()).normalize();
                var across=new Vec3(-radial.z,0,radial.x).normalize();
                for(var other:atlas.planets())if(other.system()==body.system()&&other.slot()!=body.slot()){
                    var relative=new Vec3(other.x()-body.x(),other.y()-body.y(),other.z()-body.z());
                    var view=relative.normalize();
                    double along=-view.dot(radial),side=view.dot(across);
                    var dir=new Vec3(along*x+side*y,along*y-side*x,view.y).normalize();
                    if(dir.y<-.08)continue;
                    float size=(float)Math.clamp(other.radius()*86/relative.length(),1.8,8.0);
                    drawShadedSphere(out,pose,(float)dir.x*86,(float)dir.y*86,(float)dir.z*86,size,
                        other.landscape().ground,other.landscape().strata,false,x,y,.14f,(float)(time*.0001));
                }
            }
            if(y<-.19||home&&mc.level.getRainLevel(partial)>.85f)return;
            float d=84,r=home?8.2f:(float)Math.clamp(10000/body.orbit(),4.25,11);
            float sc=r/94.4f;
            if(visible)OrbitPainter.draw(out,pose,body.system(),d*x,d*y,0,sc,-x,-y,0,time,false);
            if(!home){
                if(body.star().starClass()==SectorAtlas.StarClass.BLACK_HOLE){
                    drawBlackHoleAura(out,pose,d*x,d*y,0,r,-x,-y,0);
                    drawShadedSphere(out,pose,d*x,d*y,0,r,0x05030a,0x0c0718,false,0,1,0,0);
                }else{
                    drawSolarCoronaDisc(out,pose,d*x,d*y,0,r,body.star().color(),body.star().corona(),-x,-y,0);
                    drawShadedSphere(out,pose,d*x,d*y,0,r,body.star().color(),body.star().corona(),true,
                        0,1,0,(float)((time%120000)*.0015));
                }
            }
            if(visible)OrbitPainter.draw(out,pose,body.system(),d*x,d*y,0,sc,-x,-y,0,time,true);
        }finally{buffers.endBatch(RenderType.debugQuads());poses.popPose();}
    }

    static void renderStarSystem(RenderLevelStageEvent event, Minecraft mc) {
        Camera cam = event.getCamera();
        Vec3 camPos = cam.getPosition();
        var source = mc.renderBuffers().bufferSource();
        PoseStack pose = event.getPoseStack();
        // Stage.AFTER_SKY runs before LevelRenderer pushes frustumMatrix onto RenderSystem.getModelViewStack(),
        // so we MUST apply event.getModelViewMatrix() here to rotate the 3D star system into camera view space!
        pose.pushPose();
        pose.mulPose(event.getModelViewMatrix());
        try {
            renderStarSystemInternal(pose, camPos, source);
        } finally {
            pose.popPose();
        }
    }

    private static void renderStarSystemInternal(PoseStack pose, Vec3 camPos, MultiBufferSource.BufferSource source) {
        // 1. Deep 360-degree starfield anchored far behind the Sun & Dyson Sphere (never clips through megastructure)
        var quads = source.getBuffer(RenderType.debugQuads());
        PoseStack.Pose p = pose.last();
        for (int i = 0; i < STAR_DIRS.length; i++) {
            float dx = STAR_DIRS[i][0], dy = STAR_DIRS[i][1], dz = STAR_DIRS[i][2];
            float d = 205.0f;
            float cx = dx * d, cy = dy * d, cz = dz * d;
            float sz = (i % 9 == 0) ? 1.05f : 0.56f;
            // Orthonormal billboard basis
            float ux = -dz, uy = 0.0f, uz = dx;
            float ul = (float) Math.hypot(ux, uz);
            if (ul < 0.01f) { ux = 1; uz = 0; } else { ux /= ul; uz /= ul; }
            float vx = -dy * uz, vy = dx * uz - dz * ux, vz = dy * ux;
            int col = STAR_COLORS[i];
            float r = ((col >> 16) & 255) / 255f, g = ((col >> 8) & 255) / 255f, b = (col & 255) / 255f;
            quad(quads, p,
                cx - ux * sz - vx * sz, cy - uy * sz - vy * sz, cz - uz * sz - vz * sz,
                cx + ux * sz - vx * sz, cy + uy * sz - vy * sz, cz + uz * sz - vz * sz,
                cx + ux * sz + vx * sz, cy + uy * sz + vy * sz, cz + uz * sz + vz * sz,
                cx - ux * sz + vx * sz, cy - uy * sz + vy * sz, cz - uz * sz + vz * sz,
                r, g, b, 0.92f);
        }

        // A server with an unreadable orbit chart still has the static starfield, but no invented planets.
        List<StarspaceMath.Body> bodies = StarspaceMath.visible(StarshipNet.clientBodies, StarspaceMath.systemOf(camPos.x));
        if (bodies.isEmpty()) {
            source.endBatch(RenderType.debugQuads());
            return;
        }
        double game=Minecraft.getInstance().level.getGameTime();
        float timeSpin=(float)((game%120000)/20);
        // Sort back-to-front by distance so far planets never overdraw closer ones
        List<StarspaceMath.Body> ordered = bodies.stream()
            .sorted((a, b) -> Double.compare(
                b.distanceTo(camPos.x, camPos.y, camPos.z),
                a.distanceTo(camPos.x, camPos.y, camPos.z)))
            .toList();

        for (StarspaceMath.Body body : ordered) {
            double dx = body.x() - camPos.x;
            double dy = body.y() - camPos.y;
            double dz = body.z() - camPos.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist < 1.0) continue;

            // Perspective-preserving far projection (115m shell keeps the full 3.1x Dyson Sphere safely inside [55m, 175m])
            double scale = dist > 115.0 ? (115.0 / dist) : 1.0;
            float rx = (float) (dx * scale);
            float ry = (float) (dy * scale);
            float rz = (float) (dz * scale);
            float visR = (float) Math.max(1.8, body.radius() * scale);

            // Unit vector from body toward camera for true back-to-front Dyson Sphere painter splitting
            float camDirX = (float) (-dx / dist);
            float camDirY = (float) (-dy / dist);
            float camDirZ = (float) (-dz / dist);

            int system=StarspaceMath.systemOf(body.x());
            var sun=bodies.stream().filter(star->star.star()&&StarspaceMath.systemOf(star.x())==system)
                    .findFirst().orElse(bodies.getFirst());
            if(body.star())OrbitPainter.draw(quads,p,system,rx,ry,rz,visR/118f,camDirX,camDirY,camDirZ,game,false);
            // Direction from planet to Sun for authentic day/night terminator lighting
            double sx = sun.x() - body.x(), sy = sun.y() - body.y(), sz = sun.z() - body.z();
            double sl = Math.max(1.0, Math.sqrt(sx * sx + sy * sy + sz * sz));
            float ldx = (float) (sx / sl), ldy = (float) (sy / sl), ldz = (float) (sz / sl);

            float sphereR = body.star() ? (visR * 0.80f) : visR;
            if (body.blackHole()) {
                drawBlackHoleAura(quads, p, rx, ry, rz, sphereR, camDirX, camDirY, camDirZ);
                drawShadedSphere(quads, p, rx, ry, rz, sphereR * 0.88f, 0x040208, 0x0a0514,
                    false, ldx, ldy, ldz, 0);
            } else {
                if (body.star()) {
                    drawSolarCoronaDisc(quads, p, rx, ry, rz, sphereR, body.coreRgb(), body.bandRgb(), camDirX, camDirY, camDirZ);
                }
                drawShadedSphere(quads, p, rx, ry, rz, sphereR, body.coreRgb(), body.bandRgb(),
                    body.star(), ldx, ldy, ldz, timeSpin * 0.08f);
                if (body.gasGiant()) {
                    drawPlanetaryRing(quads, p, rx, ry, rz, sphereR * 1.32f, sphereR * 2.05f, body.atmoRgb(), 0.42f);
                }
            }

            if(body.star())OrbitPainter.draw(quads,p,system,rx,ry,rz,visR/118f,camDirX,camDirY,camDirZ,game,true);
        }
        source.endBatch(RenderType.debugQuads());

        // 3. Fog-free Luminous Pass (RenderType.debugQuads uses POSITION_COLOR_SHADER -> zero render-distance fog fade!)
        var lum = source.getBuffer(RenderType.debugQuads());
        for (StarspaceMath.Body body : ordered) {
            double dx = body.x() - camPos.x;
            double dy = body.y() - camPos.y;
            double dz = body.z() - camPos.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist < 1.0) continue;
            double scale = dist > 115.0 ? (115.0 / dist) : 1.0;
            float rx = (float) (dx * scale);
            float ry = (float) (dy * scale);
            float rz = (float) (dz * scale);
            float visR = (float) Math.max(1.8, body.radius() * scale);
            float camDirX = (float) (-dx / dist);
            float camDirY = (float) (-dy / dist);
            float camDirZ = (float) (-dz / dist);

            if(!body.star()){
                float haloR = (float) Math.max(2.4, body.atmoRadius() * scale * 0.68);
                int col = body.atmoRgb();
                float r = ((col >> 16) & 255) / 255f, g = ((col >> 8) & 255) / 255f, b = (col & 255) / 255f;
                drawPlanetAuraDisc(lum, p, rx, ry, rz, haloR, r, g, b, 0.14f, camDirX, camDirY, camDirZ);
            }
        }
        source.endBatch(RenderType.debugQuads());
    }

    /** Renders a glowing relativistic gravitational lensing ring + tilted accretion disk around a Black Hole. */
    private static void drawBlackHoleAura(VertexConsumer out, PoseStack.Pose pose,
                                          float cx, float cy, float cz, float r,
                                          float camDirX, float camDirY, float camDirZ) {
        // Photon sphere halo facing camera
        float bx = cx - camDirX * (r * 0.12f), by = cy - camDirY * (r * 0.12f), bz = cz - camDirZ * (r * 0.12f);
        float ux = -camDirZ, uz = camDirX;
        float ul = (float) Math.hypot(ux, uz);
        if (ul < 0.01f) { ux = 1.0f; uz = 0.0f; } else { ux /= ul; uz /= ul; }
        float vx = -camDirY * uz, vy = camDirX * uz - camDirZ * ux, vz = camDirY * ux;
        float[][] halos = {
            {r * 0.90f, r * 1.08f, 1.00f, 0.84f, 0.52f, 0.82f},
            {r * 1.06f, r * 1.34f, 0.96f, 0.48f, 0.18f, 0.36f},
            {r * 1.30f, r * 1.78f, 0.56f, 0.28f, 0.92f, 0.16f}
        };
        int segs = 32;
        for (int k = halos.length - 1; k >= 0; k--) {
            float rIn = halos[k][0], rOut = halos[k][1];
            for (int i = 0; i < segs; i++) {
                float a0 = (float) (2.0 * Math.PI * i / segs), a1 = (float) (2.0 * Math.PI * (i + 1) / segs);
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                float dx0 = ux * c0 + vx * s0, dy0 = vy * s0, dz0 = uz * c0 + vz * s0;
                float dx1 = ux * c1 + vx * s1, dy1 = vy * s1, dz1 = uz * c1 + vz * s1;
                quad(out, pose,
                    bx + dx0 * rIn, by + dy0 * rIn, bz + dz0 * rIn,
                    bx + dx0 * rOut, by + dy0 * rOut, bz + dz0 * rOut,
                    bx + dx1 * rOut, by + dy1 * rOut, bz + dz1 * rOut,
                    bx + dx1 * rIn, by + dy1 * rIn, bz + dz1 * rIn,
                    halos[k][2], halos[k][3], halos[k][4], halos[k][5]);
            }
        }
        // Tilted bright accretion disk
        drawPlanetaryRing(out, pose, cx, cy, cz, r * 1.15f, r * 2.35f, 0xffaa44, 0.62f);
        drawPlanetaryRing(out, pose, cx, cy, cz, r * 2.20f, r * 2.95f, 0x9b5cff, 0.26f);
    }

    /** Renders a tilted 3D equatorial ring around a Gas Giant or Black Hole accretion plane. */
    private static void drawPlanetaryRing(VertexConsumer out, PoseStack.Pose pose,
                                          float cx, float cy, float cz, float rIn, float rOut,
                                          int rgb, float alpha) {
        float cr = ((rgb >> 16) & 255) / 255f, cg = ((rgb >> 8) & 255) / 255f, cb = (rgb & 255) / 255f;
        float tilt = 0.34f; // ~20 degree inclination
        float ct = (float) Math.cos(tilt), st = (float) Math.sin(tilt);
        int segs = 36;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (2.0 * Math.PI * i / segs), a1 = (float) (2.0 * Math.PI * (i + 1) / segs);
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float x0i = cx + c0 * rIn, y0i = cy + s0 * st * rIn, z0i = cz + s0 * ct * rIn;
            float x0o = cx + c0 * rOut, y0o = cy + s0 * st * rOut, z0o = cz + s0 * ct * rOut;
            float x1o = cx + c1 * rOut, y1o = cy + s1 * st * rOut, z1o = cz + s1 * ct * rOut;
            float x1i = cx + c1 * rIn, y1i = cy + s1 * st * rIn, z1i = cz + s1 * ct * rIn;
            quad(out, pose, x0i, y0i, z0i, x0o, y0o, z0o, x1o, y1o, z1o, x1i, y1i, z1i, cr, cg, cb, alpha);
            quad(out, pose, x1i, y1i, z1i, x1o, y1o, z1o, x0o, y0o, z0o, x0i, y0i, z0i, cr, cg, cb, alpha);
        }
    }

    /** Fog-free smooth concentric radial glow disc behind the Sun tinted by the star's spectral colors! */
    private static void drawSolarCoronaDisc(VertexConsumer out, PoseStack.Pose pose,
                                            float cx, float cy, float cz, float sunR,
                                            int coreRgb, int coronaRgb,
                                            float camDirX, float camDirY, float camDirZ) {
        // Position slightly behind Sun center so it wraps around the Sun limb without occluding front faces
        float bx = cx - camDirX * (sunR * 0.18f);
        float by = cy - camDirY * (sunR * 0.18f);
        float bz = cz - camDirZ * (sunR * 0.18f);
        float ux = -camDirZ, uz = camDirX;
        float ul = (float) Math.hypot(ux, uz);
        if (ul < 0.01f) { ux = 1.0f; uz = 0.0f; } else { ux /= ul; uz /= ul; }
        float vx = -camDirY * uz, vy = camDirX * uz - camDirZ * ux, vz = camDirY * ux;

        float cr = ((coreRgb >> 16) & 255) / 255f, cg = ((coreRgb >> 8) & 255) / 255f, cb = (coreRgb & 255) / 255f;
        float or = ((coronaRgb >> 16) & 255) / 255f, og = ((coronaRgb >> 8) & 255) / 255f, ob = (coronaRgb & 255) / 255f;
        float[] radii = {sunR * 1.12f, sunR * 1.32f, sunR * 1.62f, sunR * 2.05f};
        float[][] cols = {
            {Mth.lerp(0.35f, cr, 1.0f), Mth.lerp(0.35f, cg, 1.0f), Mth.lerp(0.35f, cb, 1.0f), 0.48f},
            {Mth.lerp(0.45f, cr, or), Mth.lerp(0.45f, cg, og), Mth.lerp(0.45f, cb, ob), 0.26f},
            {or, og, ob, 0.14f},
            {or * 0.80f, og * 0.80f, ob * 0.80f, 0.06f}
        };
        int segs = 32;
        for (int ring = radii.length - 1; ring >= 0; ring--) {
            float rOuter = radii[ring];
            float rInner = ring == 0 ? sunR * 0.85f : radii[ring - 1] * 0.94f;
            float r = cols[ring][0], g = cols[ring][1], b = cols[ring][2], a = cols[ring][3];
            for (int i = 0; i < segs; i++) {
                float a0 = (float) (2.0 * Math.PI * i / segs);
                float a1 = (float) (2.0 * Math.PI * (i + 1) / segs);
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
                float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                float dx0 = ux * c0 + vx * s0, dy0 = vy * s0, dz0 = uz * c0 + vz * s0;
                float dx1 = ux * c1 + vx * s1, dy1 = vy * s1, dz1 = uz * c1 + vz * s1;
                quad(out, pose,
                    bx + dx0 * rInner, by + dy0 * rInner, bz + dz0 * rInner,
                    bx + dx0 * rOuter, by + dy0 * rOuter, bz + dz0 * rOuter,
                    bx + dx1 * rOuter, by + dy1 * rOuter, bz + dz1 * rOuter,
                    bx + dx1 * rInner, by + dy1 * rInner, bz + dz1 * rInner,
                    r, g, b, a);
            }
        }
    }

    private static void drawPlanetAuraDisc(VertexConsumer out, PoseStack.Pose pose,
                                           float cx, float cy, float cz, float haloR,
                                           float r, float g, float b, float alpha,
                                           float camDirX, float camDirY, float camDirZ) {
        float bx = cx - camDirX * (haloR * 0.15f);
        float by = cy - camDirY * (haloR * 0.15f);
        float bz = cz - camDirZ * (haloR * 0.15f);
        float ux = -camDirZ, uz = camDirX;
        float ul = (float) Math.hypot(ux, uz);
        if (ul < 0.01f) { ux = 1.0f; uz = 0.0f; } else { ux /= ul; uz /= ul; }
        float vx = -camDirY * uz, vy = camDirX * uz - camDirZ * ux, vz = camDirY * ux;
        int segs = 20;
        float rIn = haloR * 0.65f;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (2.0 * Math.PI * i / segs);
            float a1 = (float) (2.0 * Math.PI * (i + 1) / segs);
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float dx0 = ux * c0 + vx * s0, dy0 = vy * s0, dz0 = uz * c0 + vz * s0;
            float dx1 = ux * c1 + vx * s1, dy1 = vy * s1, dz1 = uz * c1 + vz * s1;
            quad(out, pose,
                bx + dx0 * rIn, by + dy0 * rIn, bz + dz0 * rIn,
                bx + dx0 * haloR, by + dy0 * haloR, bz + dz0 * haloR,
                bx + dx1 * haloR, by + dy1 * haloR, bz + dz1 * haloR,
                bx + dx1 * rIn, by + dy1 * rIn, bz + dz1 * rIn,
                r, g, b, alpha);
        }
    }
    private static void drawShadedSphere(VertexConsumer out, PoseStack.Pose pose,
                                         float cx, float cy, float cz, float radius,
                                         int coreRgb, int bandRgb, boolean emissive,
                                         float ldx, float ldy, float ldz, float spin) {
        int stacks = emissive ? 28 : 12;
        int slices = emissive ? 48 : 18;
        float cr = ((coreRgb >> 16) & 255) / 255f, cg = ((coreRgb >> 8) & 255) / 255f, cb = (coreRgb & 255) / 255f;
        float br = ((bandRgb >> 16) & 255) / 255f, bg = ((bandRgb >> 8) & 255) / 255f, bb = (bandRgb & 255) / 255f;

        for (int i = 0; i < stacks; i++) {
            float lat0 = (float) (-Math.PI / 2.0 + Math.PI * i / stacks);
            float lat1 = (float) (-Math.PI / 2.0 + Math.PI * (i + 1) / stacks);
            float y0 = (float) Math.sin(lat0), r0 = (float) Math.cos(lat0);
            float y1 = (float) Math.sin(lat1), r1 = (float) Math.cos(lat1);
            boolean band = (i == 3 || i == 5 || i == 6 || i == 7);
            boolean polar = (i == 0 || i == stacks - 1);

            for (int j = 0; j < slices; j++) {
                float lon0 = (float) (2.0 * Math.PI * j / slices) + spin;
                float lon1 = (float) (2.0 * Math.PI * (j + 1) / slices) + spin;
                float x00 = (float) Math.cos(lon0) * r0, z00 = (float) Math.sin(lon0) * r0;
                float x10 = (float) Math.cos(lon1) * r0, z10 = (float) Math.sin(lon1) * r0;
                float x11 = (float) Math.cos(lon1) * r1, z11 = (float) Math.sin(lon1) * r1;
                float x01 = (float) Math.cos(lon0) * r1, z01 = (float) Math.sin(lon0) * r1;

                float nx = (x00 + x10 + x11 + x01) * 0.25f;
                float ny = (y0 + y1) * 0.5f;
                float nz = (z00 + z10 + z11 + z01) * 0.25f;

                float rr, gg, bb2;
                if (emissive) {
                    // Fine-grained boiling incandescent photosphere tinted by the star's spectral core & corona colors
                    float mLat = (lat0 + lat1) * 0.5f;
                    float mLon = (lon0 + lon1) * 0.5f;
                    float cell = 0.54f
                        + 0.20f * (float) Math.sin(mLon * 9.0f + mLat * 7.0f + spin * 2.2f)
                        + 0.14f * (float) Math.cos(mLon * 17.0f - mLat * 11.0f - spin * 1.6f)
                        + 0.10f * (float) Math.sin(mLat * 19.0f + mLon * 6.0f + spin * 2.9f)
                        + 0.06f * (float) Math.cos(mLon * 29.0f + mLat * 23.0f);
                    float hot = Mth.clamp(cell, 0.0f, 1.0f);
                    float peak = hot * hot * 0.42f;
                    rr = Mth.clamp(Mth.lerp(hot, br, cr) + peak * (1.0f - cr), 0.0f, 1.0f);
                    gg = Mth.clamp(Mth.lerp(hot, bg, cg) + peak * (1.0f - cg), 0.0f, 1.0f);
                    bb2 = Mth.clamp(Mth.lerp(hot, bb, cb) + peak * (1.0f - cb), 0.0f, 1.0f);
                } else {
                    float shade = Mth.clamp(0.24f + 0.78f * Math.max(0.0f, nx * ldx + ny * ldy + nz * ldz), 0.20f, 1.0f);
                    rr = (polar ? Mth.lerp(0.45f, cr, 0.94f) : (band ? br : cr)) * shade;
                    gg = (polar ? Mth.lerp(0.45f, cg, 0.96f) : (band ? bg : cg)) * shade;
                    bb2 = (polar ? Mth.lerp(0.45f, cb, 1.00f) : (band ? bb : cb)) * shade;
                }

                // Outward counter-clockwise winding (p00 -> p01 -> p11 -> p10) so front faces are never culled
                quad(out, pose,
                    cx + x00 * radius, cy + y0 * radius, cz + z00 * radius,
                    cx + x01 * radius, cy + y1 * radius, cz + z01 * radius,
                    cx + x11 * radius, cy + y1 * radius, cz + z11 * radius,
                    cx + x10 * radius, cy + y0 * radius, cz + z10 * radius,
                    rr, gg, bb2, 1.0f);
            }
        }
    }

    static void renderPulseStreaks(RenderLevelStageEvent event, Minecraft mc, StarshipEntity ship,
                                           float r, float g, float b) {
        Vec3 look = Vec3.directionFromRotation(ship.getXRot(), ship.getYRot()).normalize();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        else right = right.normalize();
        Vec3 up = right.cross(look).normalize();

        float phase = (System.currentTimeMillis() % 1000L) / 1000.0f;
        var source = mc.renderBuffers().bufferSource();
        var lines = source.getBuffer(RenderType.lines());
        PoseStack.Pose pose = event.getPoseStack().last();

        for (int i = 0; i < 72; i++) {
            float ox = STREAK_OFFSETS[i * 3];
            float oy = STREAK_OFFSETS[i * 3 + 1];
            float zBase = ((STREAK_OFFSETS[i * 3 + 2] - phase * 48.0f) % 48.0f + 48.0f) % 48.0f - 8.0f;
            float len = ship.isPulseActive() ? 9.5f : 5.5f;
            Vec3 a = right.scale(ox).add(up.scale(oy)).add(look.scale(zBase));
            Vec3 c = right.scale(ox).add(up.scale(oy)).add(look.scale(zBase + len));
            lines.addVertex(pose, (float) a.x, (float) a.y, (float) a.z)
                .setColor(r, g, b, 0.85f).setNormal(pose, (float) look.x, (float) look.y, (float) look.z);
            lines.addVertex(pose, (float) c.x, (float) c.y, (float) c.z)
                .setColor(1.0f, 1.0f, 1.0f, 0.15f).setNormal(pose, (float) look.x, (float) look.y, (float) look.z);
        }
        source.endBatch(RenderType.lines());
    }

    private static void quad(VertexConsumer out, PoseStack.Pose pose,
                             float x0, float y0, float z0,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float r, float g, float b, float a) {
        out.addVertex(pose, x0, y0, z0).setColor(r, g, b, a);
        out.addVertex(pose, x1, y1, z1).setColor(r, g, b, a);
        out.addVertex(pose, x2, y2, z2).setColor(r, g, b, a);
        out.addVertex(pose, x3, y3, z3).setColor(r, g, b, a);
    }
}
