package plan.sencly.stellaris;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import plan.sencly.OrbitView;
import plan.sencly.OrbitalPreferences;
import plan.sencly.SectorAtlas;
import plan.sencly.WorldAtlas;
import plan.sencly.stellaris.StarspaceMath.Body;

/** Camera-relative sky, drawn before any physical ships, stations or chunks. */
final class StellarRenderer {
    private StellarRenderer() {}
    private static final Grid NEAR=new Grid(32,48), FAR=new Grid(20,32);
    private static PlanetRelief relief;

    static void clearRelief() { relief=null; }

    /** Sky draws are ordered explicitly, including the two hemispheres of each Dyson shell.
     * They must never write a fictitious planet depth over real space blocks. */
    private static final class Pass implements AutoCloseable {
        final PoseStack stack;
        final float fogStart=RenderSystem.getShaderFogStart(), fogEnd=RenderSystem.getShaderFogEnd();
        final float[] color=RenderSystem.getShaderColor().clone();
        final int texture=RenderSystem.getShaderTexture(0);
        final net.minecraft.client.renderer.ShaderInstance shader=RenderSystem.getShader();
        final boolean blend=GL11.glIsEnabled(GL11.GL_BLEND), cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        final boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST), write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        final int src=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dst=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        final int srcA=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstA=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);

        Pass(RenderLevelStageEvent event) {
            stack=event.getPoseStack();
            stack.pushPose();
            if (event.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY) {
                stack.mulPose(event.getModelViewMatrix());
            } else {
                // The particle pass already has a world view. Draw camera-space light trails once,
                // cancelling the current view (including third-person rotation) on our pushed pose.
                stack.last().pose().set(RenderSystem.getModelViewMatrix()).invert();
            }
            RenderSystem.setShaderFogStart(1_000_000f);
            RenderSystem.setShaderFogEnd(2_000_000f);
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
        }
        @Override public void close() {
            try {
                RenderSystem.setShaderFogStart(fogStart);
                RenderSystem.setShaderFogEnd(fogEnd);
                RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);
                RenderSystem.setShaderTexture(0,texture);
                RenderSystem.setShader(()->shader);
                RenderSystem.depthMask(write);
                if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
                if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
                RenderSystem.blendFuncSeparate(src,dst,srcA,dstA);
                if (!blend) RenderSystem.disableBlend();
            } finally { stack.popPose(); }
        }
    }

    static BufferBuilder quads(DynamicTexture texture) {
        if (texture==null) {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        }
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0,texture.getId());
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
    }
    static void flush(BufferBuilder builder) {
        var mesh=builder.build();
        if (mesh!=null) BufferUploader.drawWithShader(mesh);
    }

    private static Vec3 position(Body b) { return new Vec3(b.x(),b.y(),b.z()); }
    static void renderStarSystem(RenderLevelStageEvent event, Minecraft mc) {
        var camera=event.getCamera();
        var eye=camera.getPosition();
        int system=StarspaceMath.systemOf(eye.x);
        var atlas=WorldAtlas.client();
        var bodies=StarspaceMath.visible(StarshipNet.clientBodies,system);
        double time=mc.level.getGameTime()+event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (atlas!=null && !bodies.isEmpty()) PlanetTextures.prepare(atlas,bodies,system,null);
        try (var pass=new Pass(event)) {
            var pose=pass.stack.last();
            SpaceSky.stars(pose,PlanetTextures.milkyWay());
            if (atlas==null || bodies.isEmpty()) return;
            Body sun=bodies.stream().filter(Body::star).findFirst().orElseThrow();
            var sorted=bodies.stream().sorted(Comparator.comparingDouble(
                (Body b)->b.distanceTo(eye.x,eye.y,eye.z)).reversed()).toList();
            SpaceSky.orbits(pose,sun,bodies,eye);
            // Compress only depth to fit the game's far plane. The same continuous scale multiplies
            // centre and radius, preserving angular size at every range and any render distance.
            double range=Math.min(220,mc.gameRenderer.getDepthFar()*.24);
            for (var b:sorted) {
                Vec3 offset=position(b).subtract(eye);
                double distance=offset.length();
                if (distance<1) continue;
                double scale=range/Math.hypot(range,distance);
                double radius=Math.max(.38,b.radius()*scale);
                Vec3 light=b.star()?Vec3.ZERO:position(sun).subtract(position(b)).normalize();
                renderBody(pose,atlas,b,offset.scale(scale),radius,light,time,true);
            }
        }
    }

    static void surface(RenderLevelStageEvent event,Minecraft mc) {
        var atlas=WorldAtlas.client();
        if (atlas==null || mc.level==null ||
            event.getCamera().getFluidInCamera()!=net.minecraft.world.level.material.FogType.NONE) return;
        var planet=atlas.find(mc.level.dimension().location().toString()).orElse(null);
        if (planet==null) return;
        int sys=planet.system();
        boolean dyson=OrbitalPreferences.detail()>0 && !OrbitView.rings(sys).isEmpty();
        if (planet.home() && !dyson) return;
        var bodies=StarspaceMath.visible(StarshipNet.clientBodies,sys);
        if (bodies.isEmpty()) return;
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double time=mc.level.getGameTime()+partial;
        double angle=mc.level.getSunAngle(partial), y=Math.cos(angle), x=-Math.sin(angle);
        var sun=bodies.getFirst();
        if (!planet.home()) PlanetTextures.prepare(atlas,bodies,sys,null);
        try (var pass=new Pass(event)) {
            var pose=pass.stack.last();
            if (!planet.home()) {
                var origin=new Vec3(planet.x(),planet.y(),planet.z());
                var radial=origin.subtract(position(sun)).normalize();
                var across=new Vec3(-radial.z,0,radial.x).normalize();
                var normal=across.cross(radial);
                for (var b:bodies) {
                    if (b.star() || b.dimensionId().equals(planet.dimension())) continue;
                    Vec3 relative=position(b).subtract(origin);
                    Vec3 view=relative.normalize();
                    double along=-view.dot(radial), side=view.dot(across);
                    Vec3 dir=new Vec3(along*x+side*y,along*y-side*x,view.dot(normal));
                    if (dir.y<-.08) continue;
                    renderBody(pose,atlas,b,dir.scale(86),Math.max(.38,b.radius()*86/relative.length()),
                        new Vec3(x,y,0),time,true);
                }
            }
            if (y<-.19 || planet.home() && mc.level.getRainLevel(partial)>.85f) return;
            double d=PlanetSky.SUN_DISTANCE;
            double size=planet.home()?8.2:PlanetSky.sunRadius(planet);
            renderBody(pose,atlas,sun,new Vec3(d*x,d*y,0),size,Vec3.ZERO,time,!planet.home());
        }
    }

    private static void dyson(PoseStack.Pose pose,int system,Vec3 centre,double radius,Vec3 eye,double time,boolean front) {
        if (OrbitalPreferences.detail()==0 || OrbitView.rings(system).isEmpty()) return;
        var out=quads(null);
        // OrbitPainter uses the existing first 118-unit Dyson shell, not the new stellar radius.
        OrbitPainter.draw(out,pose,system,(float)centre.x,(float)centre.y,(float)centre.z,(float)(radius/94.4),
            (float)eye.x,(float)eye.y,(float)eye.z,time,front);
        flush(out);
    }

    private static void renderBody(PoseStack.Pose pose,SectorAtlas atlas,Body b,Vec3 centre,double radius,
                                   Vec3 light,double time,boolean drawBody) {
        int system=StarspaceMath.systemOf(b.x());
        Vec3 eye=centre.normalize().reverse();
        if (b.star()) dyson(pose,system,centre,radius,eye,time,false);
        if (drawBody) {
            var maps=PlanetTextures.maps(b);
            boolean neutron=b.star() && atlas.stars().get(system).starClass()==SectorAtlas.StarClass.NEUTRON_STAR;
            boolean air=!b.star() && (b.gasGiant() || atlas.slot(SectorAtlas.slot(b.dimensionId())).atmosphere()>250);
            var frame=new SpaceSky.Frame(pose,centre,radius,eye,light,time);
            if (b.star() || b.gasGiant()) SpaceSky.rings(frame,b,neutron,false);
            double angular=radius/centre.length();
            var mesh=angular>.027?NEAR:FAR;
            boolean close=maps!=null && !b.blackHole() && angular>.079;
            double spin=time*(b.star()?.00112:b.gasGiant()?.00074:.00031);
            RenderSystem.enableCull();
            try {
                if (close) {
                    Blocks.draw(frame,b,maps.day(),spin,Layer.SURFACE);
                    Blocks.draw(frame,b,maps.night(),spin,Layer.NIGHT);
                    Blocks.draw(frame,b,maps.clouds(),spin*1.31,Layer.CLOUD);
                } else {
                    mesh.draw(frame,b,maps==null?null:maps.day(),spin,Layer.SURFACE);
                    if (maps!=null && maps.night()!=null) mesh.draw(frame,b,maps.night(),spin,Layer.NIGHT);
                    if (maps!=null && maps.clouds()!=null) mesh.draw(frame,b,maps.clouds(),spin*1.31,Layer.CLOUD);
                }
            } finally { RenderSystem.disableCull(); }
            if (air) SpaceSky.limb(frame,b);
            if (b.star() || b.gasGiant()) SpaceSky.rings(frame,b,neutron,true);
        }
        if (b.star()) dyson(pose,system,centre,radius,eye,time,true);
    }

    private enum Layer { SURFACE, CLOUD, NIGHT }
    /** Match the stepped silhouettes and the top/side shading of blocks in the actual world. */
    private static final class Blocks {
        // Sky draws leave the world's depth buffer intact. Sort visible block faces by depth so
        // the far side of a stair cannot overwrite the near surface as the globe rotates.
        private static final long[] ORDER=new long[BlockGlobe.SHELL.size()];

        private static int visible(org.joml.Vector3f camera,boolean overlay) {
            float inv=1/camera.length();
            int count=0;
            for (int i=0;i<BlockGlobe.SHELL.size();i++) {
                var face=BlockGlobe.SHELL.get(i);
                if (!face.inView(camera.x,camera.y,camera.z)) continue;
                if ((dot(face,camera)-1)*inv<(overlay?-.014f:-.35f)) continue;
                var a=face.a();
                var c=face.c();
                float x=camera.x-.5f*(a.x()+c.x());
                float y=camera.y-.5f*(a.y()+c.y());
                float z=camera.z-.5f*(a.z()+c.z());
                ORDER[count++]=((long)Float.floatToIntBits(x*x+y*y+z*z)<<32)|i;
            }
            java.util.Arrays.sort(ORDER,0,count);
            return count;
        }

        private static org.joml.Vector3f local(Vec3 world,float tilt,float spin) {
            return new org.joml.Vector3f((float)world.x,(float)world.y,(float)world.z)
                .rotateX(tilt).rotateY(spin);
        }

        private static float dot(BlockGlobe.Face face,org.joml.Vector3f vector) {
            return face.nx()*vector.x+face.ny()*vector.y+face.nz()*vector.z;
        }

        private static void corner(BufferBuilder out,org.joml.Matrix4f m,BlockGlobe.Point p,
                                   BlockGlobe.Face face,boolean cloud,int color) {
            // A cloud occupies a complete block, the material under it retains the finer UV detail.
            float u=cloud?face.u():Mth.lerp(.57f,face.u(),p.u());
            float v=cloud?face.v():Mth.lerp(.57f,face.v(),p.v());
            out.addVertex(m,p.x(),p.y(),p.z()).setUv(u,v).setColor(color);
        }

        private static int light(BlockGlobe.Face face,Body body,float incidence,Layer layer) {
            if (layer==Layer.NIGHT)
                return ((int)(255*Math.clamp(-incidence*6+.14f,0f,1f))<<24)|0xffffff;
            float side=switch(face.axis()) {
                case 0 -> .78f;
                case 1 -> face.side()>0 ? 1f : .71f;
                default -> .91f;
            };
            if (body.star()) return 0xff000000|(int)(255*(.49f+.51f*side))*0x10101;
            float t=Math.clamp((incidence+.076f)/.18f,0f,1f);
            float daylight=t*t*(3-2*t);
            float brightness=.06f+daylight*(.46f+.54f*Mth.sqrt(Math.max(0,incidence)));
            float dusk=Math.max(0,1-Math.abs(incidence-.028f)*6.6f);
            float value=side*Math.round(brightness*24)/24;
            int r=Math.min(255,(int)(255*(value+.49f*dusk)));
            int g=Math.min(255,(int)(255*(value+.14f*dusk)));
            int b=Math.min(255,(int)(255*value));
            return 0xff000000|r<<16|g<<8|b;
        }

        private static void draw(SpaceSky.Frame f,Body b,DynamicTexture map,double spin,Layer layer) {
            if (map==null) return;
            float tilt=b.gasGiant()?.4f:0;
            boolean cloud=layer==Layer.CLOUD;
            float radius=(float)(f.r()*(cloud?1.016:1));
            var m=new org.joml.Matrix4f(f.pose().pose())
                .translate((float)f.c().x,(float)f.c().y,(float)f.c().z)
                .scale(radius).rotateX(-tilt).rotateY((float)-spin);
            var eye=local(f.c().reverse(),tilt,(float)spin).div(radius);
            var sun=local(f.sun(),tilt,(float)spin);
            var out=quads(map);
            for(int i=visible(eye,layer!=Layer.SURFACE)-1;i>=0;i--) {
                var face=BlockGlobe.SHELL.get((int)ORDER[i]);
                float incidence=dot(face,sun);
                if (layer==Layer.NIGHT && incidence>.024f) continue;
                int tint=light(face,b,incidence,layer);
                corner(out,m,face.a(),face,cloud,tint);
                corner(out,m,face.b(),face,cloud,tint);
                corner(out,m,face.c(),face,cloud,tint);
                corner(out,m,face.d(),face,cloud,tint);
            }
            flush(out);
        }
    }

    /** A shared indexed latitude/longitude grid avoids trig, allocation and face colours per quad. */
    private static final class Grid {
        private final int[] indices;
        private final float[] x,y,z,u,v,px,py,pz;
        private final int[] tint;
        Grid(int latitudes,int longitudes) {
            int count=(latitudes+1)*(longitudes+1);
            x=new float[count];y=new float[count];z=new float[count];u=new float[count];v=new float[count];
            px=new float[count];py=new float[count];pz=new float[count];tint=new int[count];
            indices=new int[4*latitudes*longitudes];
            for (int j=0,k=0;j<=latitudes;j++) {
                double lat=Math.PI*(j/(double)latitudes-.5);
                for (int i=0;i<=longitudes;i++) {
                    double lon=Math.TAU*i/longitudes;
                    int a=j*(longitudes+1)+i;
                    x[a]=(float)(Math.cos(lat)*Math.cos(lon));
                    y[a]=(float)Math.sin(lat);
                    z[a]=(float)(Math.cos(lat)*Math.sin(lon));
                    u[a]=i/(float)longitudes;
                    v[a]=1-j/(float)latitudes;
                    if (i==longitudes || j==latitudes) continue;
                    int b=a+longitudes+1;
                    indices[k++]=a; indices[k++]=b; indices[k++]=b+1; indices[k++]=a+1;
                }
            }
        }
        void draw(SpaceSky.Frame f,Body b,DynamicTexture map,double spin,Layer layer) {
            float c=(float)Math.cos(spin),s=(float)Math.sin(spin);
            double r=f.r()*(layer==Layer.CLOUD?1.016:1);
            // Gas giants and their ring planes share the same axial tilt.
            float ct=b.gasGiant()?SpaceSky.COS_TILT:1,st=b.gasGiant()?SpaceSky.SIN_TILT:0;
            boolean textured=map!=null;
            int base=textured?0xffffff:b.blackHole()?0x020106:b.coreRgb();
            for(int i=0;i<x.length;i++) {
                float nx=c*x[i]-s*z[i],equator=s*x[i]+c*z[i];
                float ny=ct*y[i]+st*equator,nz=ct*equator-st*y[i];
                px[i]=(float)(f.c().x+nx*r);
                py[i]=(float)(f.c().y+ny*r);
                pz[i]=(float)(f.c().z+nz*r);
                float sun=(float)(nx*f.sun().x+ny*f.sun().y+nz*f.sun().z);
                if (b.star()) tint[i]=0xff000000|base;
                else if (layer==Layer.NIGHT) {
                    float night=Math.clamp(-sun*6+.14f,0f,1f);
                    tint[i]=((int)(255*night)<<24)|0xffffff;
                } else {
                    float t=Math.clamp((sun+.076f)/.18f,0f,1f);
                    float daylight=t*t*(3-2*t);
                    float brightness=.06f+daylight*(.42f+.52f*Mth.sqrt(Math.max(0,sun)));
                    float dusk=Math.max(0,1-Math.abs(sun-.028f)*6.6f);
                    int red=Math.min(255,(int)((base>>16&255)*(brightness+.51f*dusk)));
                    int green=Math.min(255,(int)((base>>8&255)*(brightness+.143f*dusk)));
                    int blue=(int)((base&255)*brightness);
                    tint[i]=0xff000000|red<<16|green<<8|blue;
                }
            }
            var out=quads(map);
            for(int i:indices) {
                var vertex=out.addVertex(f.pose(),px[i],py[i],pz[i]);
                if (textured) vertex.setUv(u[i],v[i]);
                vertex.setColor(tint[i]);
            }
            flush(out);
        }
    }

    /** Below a descending pilot the terrain can be hundreds of blocks outside the
     * client's fog range. Blend the natural relief into that fog, without drawing
     * over stations, player builds or the cockpit. No sampling of the overworld. */
    static void renderRelief(RenderLevelStageEvent event,Minecraft mc) {
        var camera=event.getCamera();
        var eye=camera.getPosition();
        if (eye.y<117 || camera.getXRot()<-55 || camera.getFluidInCamera()!=net.minecraft.world.level.material.FogType.NONE
                || mc.player.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                || mc.player.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS)) return;
        var atlas=WorldAtlas.client();
        if (atlas==null) return;
        var planet=atlas.find(mc.level.dimension().location().toString()).orElse(null);
        if (planet==null || planet.home()) return;
        float range=mc.options.getEffectiveRenderDistance()*16f;
        if (range>560 || range<24) return;
        if (relief==null || !relief.covers(planet,eye.x,eye.z)) relief=new PlanetRelief(planet,eye.x,eye.z);
        relief.project(eye.x,eye.y,eye.z,range,RenderSystem.getShaderFogShape()==com.mojang.blaze3d.shaders.FogShape.CYLINDER);
        float day=mc.level.getSunAngle(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        float sun=.16f+.84f*Math.clamp(Mth.cos(day)+.15f,0,1);
        try (var pass=new Pass(event)) {
            // At AFTER_PARTICLES the model-view is already active. Restore world space on
            // this private pose and keep the scene's depth test, without writing new depth.
            var matrix=pass.stack.last().pose().mul(event.getModelViewMatrix());
            RenderSystem.enableDepthTest();
            var out=quads(null);
            int n=PlanetRelief.SIDE;
            for (int row=0;row<n;row++) for(int col=0;col<n;col++) {
                // Work inward so the front walls of a ledge cover the valley floor.
                int u=(col&1)==0 ? col/2 : n-1-col/2;
                int v=(row&1)==0 ? row/2 : n-1-row/2;
                int i=v*n+u, k=i*4;
                if ((relief.alpha[k]|relief.alpha[k+1]|relief.alpha[k+2]|relief.alpha[k+3])==0) continue;
                int rgb=PlanetRelief.shade(relief.colors[i],sun);
                face(out,matrix,rgb,k,k+1,k+2,k+3);
                // Neighbour columns share the x/z edge but can have a different height.
                // The view point lies inside the patch, so the nearer neighbour always exists.
                int h=relief.heights[i];
                if (relief.x[k]>0 && relief.heights[i-1]<h)
                    face(out,matrix,PlanetRelief.shade(rgb,.67f),k,k+1,k-2,k-1);
                if (relief.x[k+2]<0 && relief.heights[i+1]<h)
                    face(out,matrix,PlanetRelief.shade(rgb,.72f),k+3,k+2,k+5,k+4);
                if (relief.z[k]>0 && relief.heights[i-n]<h)
                    face(out,matrix,PlanetRelief.shade(rgb,.79f),k,k+3,k-4*n+2,k-4*n+1);
                if (relief.z[k+2]<0 && relief.heights[i+n]<h)
                    face(out,matrix,PlanetRelief.shade(rgb,.82f),k+1,k+2,k+4*n+3,k+4*n);
            }
            flush(out);
        }
    }

    private static void face(BufferBuilder out,org.joml.Matrix4f m,int rgb,int a,int b,int c,int d) {
        corner(out,m,a,rgb);
        corner(out,m,b,rgb);
        corner(out,m,c,rgb);
        corner(out,m,d,rgb);
    }

    private static void corner(BufferBuilder out,org.joml.Matrix4f m,int i,int rgb) {
        out.addVertex(m,relief.x[i],relief.y[i],relief.z[i]).setColor(relief.alpha[i]<<24|rgb);
    }

    static void renderPulseStreaks(RenderLevelStageEvent event,Minecraft mc,StarshipEntity ship,
                                   float red,float green,float blue) {
        double time=mc.level.getGameTime()+event.getPartialTick().getGameTimeDeltaPartialTick(false);
        int warp=StarshipClient.GameEvents.visualWarp(ship);
        double tunnel=warp>0 ? warp/(double)StarspaceMath.WARP_TICKS : -warp/(double)StarspaceMath.WAKE_TICKS;
        double strength=tunnel>0?.45+.55*tunnel:ship.entryHeat()>0?ship.entryHeat():
            ship.isPulseActive()?Math.clamp(ship.getDisplaySpeed()/240,.05,1):.25;
        int color=(int)(255*red)<<16 | (int)(255*green)<<8 | (int)(255*blue);
        try (var pass=new Pass(event)) {
            var pose=pass.stack.last();
            var out=quads(null);
            for(int i=0;i<(warp!=0?204:86);i++){
                double angle=i*2.3999632+time*.009*tunnel;
                double tx=Math.cos(angle),ty=Math.sin(angle);
                double phase=i*.75487766-time*(.018+.014*strength+.021*tunnel);
                double along=phase-Math.floor(phase);
                double depth=1.4+19*along;
                double offset=4.1+(i%19)*.43;
                double span=(2+20*tunnel+4*strength)*(1+.12*(i%3));
                var head=new Vec3(tx*offset,ty*offset,-depth);
                var tail=head.add(0,0,-span);
                var width=new Vec3(-ty,tx,0).scale((.007+.008*tunnel)*(1+.22*(i%4)));
                int rgb=warp==0 ? color : i%3==0?0xa57aff:0x63eaff;
                double fade=Math.min(1,(1-along)*5)*Math.min(1,along*16);
                int peak=(int)((145+76*tunnel)*strength*fade)<<24|rgb;
                SpaceSky.quad(out,pose,head.subtract(width),head.add(width),tail,tail,peak,rgb);
                if (warp!=0 || i%4==0) {
                    var haze=width.scale(3.4);
                    SpaceSky.quad(out,pose,head.subtract(haze),head.add(haze),tail,tail,
                        (int)(42*strength*fade)<<24|rgb,rgb);
                }
            }
            flush(out);
        }
    }
}
