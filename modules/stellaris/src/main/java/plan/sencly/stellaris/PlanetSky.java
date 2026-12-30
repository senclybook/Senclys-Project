package plan.sencly.stellaris;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import plan.sencly.OrbitalPreferences;
import plan.sencly.SectorAtlas;
import plan.sencly.WorldAtlas;
import static plan.sencly.stellaris.AtmosphereLight.*;

@EventBusSubscriber(modid="sencly_stellaris", value=Dist.CLIENT)
public final class PlanetSky extends DimensionSpecialEffects {
    PlanetSky() { super(Float.NaN,false,SkyType.NONE,false,true); }

    static SectorAtlas.Planet profile() {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        var atlas = WorldAtlas.client();
        int slot = SectorAtlas.slot(level.dimension().location().toString());
        return slot > 0 && slot <= SectorAtlas.SLOTS && atlas != null ? atlas.slot(slot) : null;
    }

    @Override public Vec3 getBrightnessDependentFogColor(Vec3 source,float sunlight) {
        var p = profile();
        return p == null ? source : Vec3.fromRGB24(p.landscape().sky).scale(.055+sunlight*.69);
    }
    @Override public boolean isFoggyAt(int x,int z) { return false; }

    @SubscribeEvent public static void atmosphere(ViewportEvent.ComputeFogColor e) {
        var planet = profile();
        if (planet==null || e.getCamera().getFluidInCamera()!=FogType.NONE) return;
        var level = Minecraft.getInstance().level;
        float partial = (float)e.getPartialTick();
        var light = sample(planet,level.getSunAngle(partial),e.getCamera().getPosition().y,level.getRainLevel(partial));
        Vec3 fog = Vec3.fromRGB24(light.color(0,e.getCamera().getLookVector().x()));
        e.setRed((float)fog.x); e.setGreen((float)fog.y); e.setBlue((float)fog.z);
    }

    // A colour-only pass: the stellar bodies, orbital hardware and terrain still own their depth.
    private static final class SkyPass extends RenderType {
        private SkyPass() {
            super("sencly_horizon",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,0,false,false,()->{},()->{});
        }
        static final RenderType TYPE = create("sencly_exoplanet_sky",DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 1<<20, false, false, CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
            .setDepthTestState(NO_DEPTH_TEST).setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL)
            .createCompositeState(false));
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void sky(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_SKY || event.getCamera().getFluidInCamera()!=FogType.NONE) return;
        var planet = profile();
        if (planet == null) return;
        var mc = Minecraft.getInstance();
        var world = mc.level;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float angle = world.getSunAngle(partial);
        var light = sample(planet,angle,event.getCamera().getPosition().y,world.getRainLevel(partial));
        var stack = event.getPoseStack();
        stack.pushPose();
        try {
            stack.mulPose(event.getModelViewMatrix());
            // Flush immediately via Tesselator + RenderType.draw instead of mc.renderBuffers().bufferSource(),
            // because Iris's FullyBufferedMultiBufferSource ignores endBatch(RenderType) and defers the sky
            // until after terrain pushes ModelViewMatrix (tilting the exoplanet horizon with 2x camera rotation!).
            var out = Tesselator.getInstance().begin(SkyPass.TYPE.mode(), SkyPass.TYPE.format());
            horizon(out,stack.last().pose(),light);
            if (light.stars()>.005f) {
                float clock = (world.getGameTime()%24000L)+partial;
                float longitude = (planet.terrain() & 65535) * (Mth.TWO_PI/65536f);
                var matrix = new Matrix4f(stack.last().pose()).rotateY(longitude+angle);
                StarMap.draw(out,matrix,event.getProjectionMatrix(),light.stars(),clock);
                int detail = OrbitalPreferences.detail();
                if (detail>0 && planet.landscape()==SectorAtlas.Landscape.GLACIER && light.daylight()<.35f)
                    aurora(out,matrix,clock,longitude,light,detail);
            }
            var atlas = WorldAtlas.client();
            if (planet.star().starClass()!=SectorAtlas.StarClass.BLACK_HOLE && atlas!=null && atlas.active(planet.slot()))
                sunGlow(out,stack.last().pose(),planet,light,(float)Math.cos(angle));
            var mesh = out.build();
            if (mesh != null) SkyPass.TYPE.draw(mesh);
        } finally {
            stack.popPose();
        }
    }

    private static final float[] LEVELS = {-1,-.30f,-.04f,0,.025f,.055f,.105f,.17f,.235f,.31f,.45f,.65f,.85f,1};
    private static final int AZIMUTH = 72;
    private static final float[] COS = new float[AZIMUTH+1], SIN = new float[AZIMUTH+1];
    static {
        for (int i=0;i<=AZIMUTH;i++) {
            COS[i]=(float)Math.cos(Math.TAU*i/AZIMUTH);
            SIN[i]=(float)Math.sin(Math.TAU*i/AZIMUTH);
        }
    }

    private static void horizon(VertexConsumer out, Matrix4f m, AtmosphereLight light) {
        for (int row=1;row<LEVELS.length;row++) {
            float y=LEVELS[row-1], h=LEVELS[row];
            float r=Mth.sqrt(1-y*y), s=Mth.sqrt(1-h*h);
            boolean directional=light.dusk()>0 && y<.27f;
            int bottom=0xff000000|light.color(y,r), top=0xff000000|light.color(h,s);
            for (int i=0;i<AZIMUTH;i++) {
                int nextBottom=directional?0xff000000|light.color(y,COS[i+1]*r):bottom;
                int nextTop=directional?0xff000000|light.color(h,COS[i+1]*s):top;
                out.addVertex(m,COS[i]*r,y,SIN[i]*r).setColor(bottom);
                out.addVertex(m,COS[i+1]*r,y,SIN[i+1]*r).setColor(nextBottom);
                out.addVertex(m,COS[i+1]*s,h,SIN[i+1]*s).setColor(nextTop);
                out.addVertex(m,COS[i]*s,h,SIN[i]*s).setColor(top);
                bottom=nextBottom; top=nextTop;
            }
        }
    }

    // Keep the apparent stellar limb aligned with the body and orbit renderer.
    static final float SUN_DISTANCE=84;
    static float sunRadius(SectorAtlas.Planet planet) {
        return (float)Math.clamp((double)SUN_DISTANCE*planet.star().starClass().radius/planet.orbit(),1.5,11);
    }

    /** One continuous scattering profile, behind the star and never writing depth over terrain or orbit trails. */
    private static void sunGlow(VertexConsumer out,Matrix4f m,SectorAtlas.Planet planet,AtmosphereLight light,float y) {
        if (y<=-.19f) return;
        float x=light.sunsetX();
        float radius=sunRadius(planet)/SUN_DISTANCE;
        float extent=1.82f+light.density()*1.4f;
        if (m.m02()*x+m.m12()*y+m.m32()>radius*(.96f+extent)) return;
        float brightness=smooth(-.19f,-.035f,y)*(.78f+.22f*light.density());
        int white=mix(planet.star().color(),0xfff9e8,.65f);
        int halo=mix(planet.star().corona(),light.twilight(),.48f*light.dusk());
        float inner=.96f*radius;
        int from=rgba(white,brightness*.87f);
        // Polar coordinates in the plane normal to the actual direction (x,y,0).
        for (int j=1;j<=12;j++) {
            float f=j/12f;
            float outer=radius*(.96f+f*f*extent);
            float falloff=.78f/(1+f*f*32)+.09f*(1-f);
            int to=rgba(mix(white,halo,smooth(.02f,.56f,f)),brightness*falloff*(1-smooth(.52f,1,f)));
            for (int i=0;i<AZIMUTH;i++) {
                float c=COS[i],s=SIN[i],a=COS[i+1],b=SIN[i+1];
                out.addVertex(m,x-y*c*inner,y+x*c*inner,s*inner).setColor(from);
                out.addVertex(m,x-y*a*inner,y+x*a*inner,b*inner).setColor(from);
                out.addVertex(m,x-y*a*outer,y+x*a*outer,b*outer).setColor(to);
                out.addVertex(m,x-y*c*outer,y+x*c*outer,s*outer).setColor(to);
            }
            inner=outer;
            from=to;
        }
    }

    private static int rgba(int rgb,float opacity) {
        return (Math.clamp(Math.round(255*opacity),0,255)<<24) | rgb;
    }

    /** Stars and the inclined cosmic dust lane are built once, in sky coordinates. No texture or per-star allocations. */
    private static final class StarMap {
        private static final int FIELD=2400, DUST=2450, LENGTH=240, WIDTH=34;
        private static final Star[] STARS=new Star[FIELD+DUST];
        private static final Cloud[] MIST=new Cloud[(LENGTH+1)*(WIDTH+1)];
        private static final int[] TYPES={0x98caff,0xdcf2ff,0xfff8ec,0xffd28e,0xb8a4ff,0xe6c8ff,0x7ce6ff};
        private static final float TILT=.86f, SIDE=(float)Math.sqrt(1-TILT*TILT);
        private static final float BAND_SPAN=.78f;
        private static final float CELL_RADIUS=(float)Math.hypot(1.18*Math.PI/LENGTH,BAND_SPAN/WIDTH)+.001f;
        private record Star(float x,float y,float z,float radius,int color,float alpha) {}
        private record Cloud(float x,float y,float z,int color,float alpha) {
            void emit(VertexConsumer out,Matrix4f m,float strength) {
                out.addVertex(m,x,y,z).setColor(rgba(color,strength*alpha));
            }
        }
        private static float lane(float a) {
            return .034f*Mth.sin(5*a)+.015f*Mth.cos(13*a)+.008f*Mth.sin(27*a);
        }
        static {
            Random rand = new Random(0x3f78bc3b61L);
            for (int i=0;i<STARS.length;i++) {
                boolean dust=i>=FIELD;
                float a=rand.nextFloat()*Mth.PI;
                float y=rand.nextFloat(), r=Mth.sqrt(1-y*y);
                float x=Mth.cos(2*a)*r, z=Mth.sin(2*a)*r;
                if (dust) {
                    float b=lane(a)+(float)rand.nextGaussian()*.095f;
                    float c=Mth.cos(b), s=Mth.sin(b);
                    x=Mth.cos(a)*c;
                    y=Mth.sin(a)*c*TILT+s*SIDE;
                    z=Mth.sin(a)*c*SIDE-s*TILT;
                }
                float mag=rand.nextFloat();
                float radius=dust?.00048f+mag*.00046f:mag>.978f?.00255f:mag>.82f?.00145f:.00060f+mag*.00044f;
                float bright=dust?.19f+mag*.34f:.34f+mag*.66f;
                STARS[i]=new Star(x,y,z,radius,TYPES[rand.nextInt(TYPES.length)],bright*smooth(.015f,.26f,y));
            }
            for (int i=0;i<=LENGTH;i++) {
                float a=(i/(float)LENGTH*1.18f-.09f)*Mth.PI;
                float center=lane(a);
                float riftWave=.018f*Mth.sin(9*a+1.1f)+.010f*Mth.cos(17*a);
                for (int j=0;j<=WIDTH;j++) {
                    float b=(j/(float)WIDTH-.5f)*BAND_SPAN;
                    float c=Mth.cos(b), s=Mth.sin(b);
                    float x=Mth.cos(a)*c,y=Mth.sin(a)*c*TILT+s*SIDE,z=Mth.sin(a)*c*SIDE-s*TILT;
                    float v=Math.abs(b-center);
                    float riftDist=Math.abs(b-(center+riftWave));
                    float outer=1-smooth(.03f,.38f,v);
                    float core=1-smooth(0,.175f,v);
                    float filaments=.46f+.22f*Mth.cos(a*19-b*16)+.15f*Mth.sin(43*a+72*b)
                        +.09f*Mth.cos(79*a-54*b)+rand.nextFloat()*.20f;
                    // Sinuous dark Great Rift slicing through the core + glowing ionization rim along its flank
                    float rift=.14f+.86f*smooth(.008f,.056f,riftDist);
                    float rim=smooth(.015f,.050f,riftDist)*(1-smooth(.050f,.105f,riftDist))*core;

                    // Rich saturated cosmic palette: deep royal sapphire, electric violet, orchid-magenta,
                    // luminous teal-cyan wisps & warm dusty-amber galactic core knots (zero pale washout!)
                    float blueViolet=.50f+.44f*Mth.cos(6*a+15*b);
                    int base=mix(0x1e38a8,0x6e26c8,blueViolet);
                    float magenta=smooth(.34f,.86f,.50f+.38f*Mth.sin(9*a-14*b+.5f)+.18f*Mth.cos(27*a+33*b));
                    int color=mix(base,0xc4369a,magenta*(.35f+.55f*core));
                    float cyan=smooth(.44f,.90f,.50f+.34f*Mth.cos(13*a-25*b)+.22f*Mth.sin(37*a+49*b));
                    color=mix(color,0x28ccf0,(cyan*.48f+rim*.42f)*smooth(.35f,.95f,filaments));
                    float goldKnot=core*smooth(.46f,.94f,.50f+.45f*Mth.sin(3*a-.35f)+.22f*Mth.cos(15*a+19*b))
                        *smooth(.50f,.95f,filaments)*rift;
                    color=mix(color,0xf6b25e,goldKnot*.78f);

                    float alpha=(.135f*outer+.44f*core+rim*.16f)*filaments*rift;
                    alpha=Math.clamp(alpha,0,.64f);
                    MIST[i*(WIDTH+1)+j]=new Cloud(x,y,z,color,alpha*smooth(.02f,.34f,y));
                }
            }
        }

        static void draw(VertexConsumer out,Matrix4f matrix,Matrix4f projection,float strength,float clock) {
            var view=new FrustumIntersection(new Matrix4f(projection).mul(matrix));
            // Bound a whole cell by its angular diagonal, even when the camera grazes the band.
            for (int i=0;i<LENGTH;i++) for (int j=0;j<WIDTH;j++) {
                int k=i*(WIDTH+1)+j;
                Cloud corner=MIST[k];
                if (!view.testSphere(corner.x,corner.y,corner.z,CELL_RADIUS)) continue;
                corner.emit(out,matrix,strength);
                MIST[k+1].emit(out,matrix,strength);
                MIST[k+WIDTH+2].emit(out,matrix,strength);
                MIST[k+WIDTH+1].emit(out,matrix,strength);
            }
            Vector3f v=new Vector3f();
            for (Star s:STARS) {
                if (s.alpha<=0 || !view.testSphere(s.x,s.y,s.z,5*s.radius)) continue;
                matrix.transformPosition(s.x,s.y,s.z,v);
                float light=s.alpha*strength;
                float r=s.radius;
                if (r>.00185f) {
                    light*=.88f+.12f*Mth.sin(clock*(Mth.TWO_PI/80)+s.x*91);
                    point(out,v,4.4f*r,r*.28f,s.color,light*.48f);
                    point(out,v,r*.28f,4.4f*r,s.color,light*.48f);
                    point(out,v,r*2.5f,r*2.5f,s.color,light*.14f);
                }
                point(out,v,r,r,s.color,light);
            }
        }
        private static void point(VertexConsumer out, Vector3f p,float w,float h,int rgb,float opacity) {
            int color=rgba(rgb,opacity);
            out.addVertex(p.x-w,p.y-h,p.z).setColor(color);
            out.addVertex(p.x-w,p.y+h,p.z).setColor(color);
            out.addVertex(p.x+w,p.y+h,p.z).setColor(color);
            out.addVertex(p.x+w,p.y-h,p.z).setColor(color);
        }
    }

    /** A moving curtain with a sharp green lower hem and diffuse violet upper rays. */
    private static void aurora(VertexConsumer out,Matrix4f m,float clock,float longitude,AtmosphereLight light,int detail) {
        float phase=clock*Mth.TWO_PI/2400f;
        float active=smooth(-.45f,.6f,Mth.sin(phase+longitude));
        float strength=active*light.stars()*(1-smooth(.02f,.35f,light.daylight()));
        if (strength<.005f) return;
        int segments=detail==2?384:192;
        for (int arc=0;arc<detail;arc++) {
            float previous=0,height=0,alpha=0;
            boolean inner=arc==0;
            int hem=inner?0x6dffdb:0x81caff, tip=inner?0x9773ff:0xd28afb;
            float drift=inner?phase:1.7f-phase*.5f;
            for (int i=0;i<=segments;i++) {
                float a=Mth.TWO_PI*i/segments;
                float fold=(inner?3:4)*a+.58f*Mth.sin((inner?7:5)*a+drift*2)+drift;
                float low=(inner?.17f:.33f)+(inner?.055f:.088f)*Mth.sin(fold)
                    +.033f*Mth.sin((inner?13:9)*a-drift*3+fold);
                float high=low+(inner?.25f:.17f)+.083f*Mth.sin(5*a+drift*2)+.018f*Mth.cos(57*a);
                float faint=strength*(.45f+.32f*Mth.cos(fold)+.13f*Mth.sin(56*a+drift*4))*(inner?.51f:.30f);
                if (i>0) {
                    float before=Mth.TWO_PI*(i-1)/segments;
                    curtain(out,m,before,a,previous-.038f,low-.038f,previous,low,hem,hem,
                        0,0,alpha,faint);
                    curtain(out,m,before,a,previous,low,height,high,hem,tip,
                        alpha,faint,alpha*.32f,faint*.32f);
                    curtain(out,m,before,a,height,high,height+.19f,high+.19f,tip,0x846ac7,
                        alpha*.32f,faint*.32f,0,0);
                }
                previous=low; height=high; alpha=faint;
            }
        }
    }
    private static void curtain(VertexConsumer v,Matrix4f m,float a,float b,float h0,float h1,float h2,float h3,
                                int bottom,int top,float a0,float a1,float a2,float a3) {
        float x=Mth.cos(a),z=Mth.sin(a),u=Mth.cos(b),w=Mth.sin(b);
        v.addVertex(m,x,h0,z).setColor(rgba(bottom,a0));
        v.addVertex(m,u,h1,w).setColor(rgba(bottom,a1));
        v.addVertex(m,u,h3,w).setColor(rgba(top,a3));
        v.addVertex(m,x,h2,z).setColor(rgba(top,a2));
    }
}
