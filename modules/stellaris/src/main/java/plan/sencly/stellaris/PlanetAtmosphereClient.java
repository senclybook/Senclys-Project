package plan.sencly.stellaris;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.joml.Matrix4f;
import plan.sencly.OrbitalPreferences;
import plan.sencly.SectorAtlas.Landscape;
import plan.sencly.SectorAtlas.Planet;
import plan.sencly.WorldAtlas;

/** Local weather only. Never advances the world's random stream or sends weather packets. */
@EventBusSubscriber(modid="sencly_stellaris", value=Dist.CLIENT)
public final class PlanetAtmosphereClient {
    private PlanetAtmosphereClient() {}
    private static final Random RANDOM = new Random();
    private static int slot;
    private static Vec3 observer=Vec3.ZERO;
    private static boolean outdoors, grounded;
    private static float emission, heat, frost, lastHeat, lastFrost;
    private static int airTicks;

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }
    private static void reset() {
        slot=airTicks=0;
        observer=Vec3.ZERO;
        lastHeat=lastFrost=heat=frost=emission=0;
        outdoors=grounded=false;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        var player=mc.player;
        var planet=PlanetSky.profile();
        if (player==null || planet==null || mc.level==null) {
            if (slot!=0) reset();
            return;
        }
        if (mc.isPaused()) return;
        if (slot!=planet.slot()) {
            reset();
            slot=planet.slot();
            grounded=player.onGround();
        }
        // Uncharted legacy dimensions have a climate, but no server-side exposure penalty.
        boolean exposed=WorldAtlas.client().active(slot) && PlanetWeather.terrestrial(player,planet);
        lastHeat=heat;
        lastFrost=frost;
        heat=fade(heat,exposed && PlanetWeather.heat(player,planet));
        frost=fade(frost,exposed && PlanetWeather.thinAir(player,planet));

        int quality=OrbitalPreferences.detail();
        var setting=mc.options.particles().get();
        var level=mc.level;
        Vec3 eye=player.getEyePosition();
        outdoors=quality>0 && setting!=ParticleStatus.MINIMAL && !player.isUnderWater()
            && eye.y<StarspaceMath.ATMO_FADE_START && level.canSeeSky(BlockPos.containing(eye));
        if (!outdoors) {
            grounded=player.onGround();
            airTicks=0;
            emission=0;
            return;
        }
        observer=mc.gameRenderer.getMainCamera().getPosition();
        boolean footfall=planet.gravity()<750 && !player.isPassenger() && !player.getAbilities().flying
            && !player.isFallFlying() && !player.isInWaterOrBubble();
        if (footfall && grounded && !player.onGround() && player.getDeltaMovement().y>.04)
            dustRing(level,player.position(),quality,false,planet);
        if (footfall && player.onGround() && !grounded && airTicks>3)
            dustRing(level,player.position(),quality,true,planet);
        grounded=player.onGround();
        airTicks=grounded || !footfall ? 0 : airTicks+1;

        float wind=Math.clamp(planet.wind()/1500f,.1f,1.25f);
        float phase=(level.getGameTime()%2400)*Mth.TWO_PI/2400f + (planet.terrain()&63);
        float gust=.5f+.5f*Mth.sin(phase*7+Mth.sin(phase*3));
        boolean sun=Mth.cos(level.getSunAngle(0))>0;
        float rate=switch (planet.landscape()) {
            case GLACIER -> 3.5f+wind+gust;
            case RIFT -> 2.15f;
            case BASALT -> 1.85f;
            case MESA -> 1.1f+wind*(1.9f+gust*2.15f);
            case SALT -> sun ? 2.3f : .36f;
            case TUNDRA -> .48f+wind*2.3f*AtmosphereLight.smooth(.67f,.96f,gust);
            default -> 0;
        };
        float bearing=(planet.terrain()&0xffff)*Mth.TWO_PI/65536f + .18f*Mth.sin(phase);
        float speed=(.03f+.13f*wind)*(.72f+.50f*gust);
        emission+=rate*(quality==1?.46f:1)*(setting==ParticleStatus.DECREASED?.48f:1);
        while (emission>=1) {
            emission-=1;
            emit(level,planet.landscape(),eye,speed*Mth.cos(bearing),speed*Mth.sin(bearing),gust);
        }
    }

    static float fade(float current, boolean active) {
        float next=current+(active?1-current:-current)*.16f;
        return next<.005f?0:next>.995f?1:next;
    }

    private enum Grain {
        ICE("generic_5"), ASH("generic_7"), CINDER("glitter_7"), SAND("generic_6"),
        MIST("big_smoke_4"), GLINT("glitter_6"), DUST("generic_5");
        private final ResourceLocation sprite;
        Grain(String id) { sprite=ResourceLocation.withDefaultNamespace(id); }
    }

    private static void emit(ClientLevel level,Landscape land,Vec3 eye,float windX,float windZ,float gust) {
        double angle=RANDOM.nextDouble()*Math.TAU, radius=2+17*RANDOM.nextDouble();
        double x=eye.x+Math.cos(angle)*radius, z=eye.z+Math.sin(angle)*radius;
        if (!level.hasChunk(Mth.floor(x)>>4,Mth.floor(z)>>4)) return;
        float t=RANDOM.nextFloat();
        double y=eye.y-1+RANDOM.nextDouble()*5;
        float wind=.65f+.5f*t;
        double vy;
        int color;
        Grain grain;
        switch (land) {
            case GLACIER -> {
                grain=Grain.ICE;
                y+=2+RANDOM.nextDouble()*4;
                vy=-.072-.085*t;
                color=t>.37f ? 0xdaffff : 0x98d9ff;
            }
            case RIFT, BASALT -> {
                boolean ember=RANDOM.nextFloat()<(land==Landscape.RIFT?.27f:.10f);
                grain=ember ? Grain.CINDER : Grain.ASH;
                if (ember) y=eye.y-1.35+RANDOM.nextDouble()*2.1;
                vy=(ember?.055:.008)+.038*t;
                color=ember ? (t<.5f?0xff721e:0xffba4c) : (land==Landscape.RIFT?0x685052:0x4e515e);
                wind*=.55f;
            }
            case MESA, TUNDRA -> {
                int floor=level.getHeight(Heightmap.Types.MOTION_BLOCKING,Mth.floor(x),Mth.floor(z));
                if (Math.abs(floor-eye.y)>9) return;
                y=floor+.15+RANDOM.nextDouble()*(land==Landscape.MESA?1.32:2.3);
                if (land==Landscape.MESA) {
                    grain=Grain.SAND;
                    color=t>.48f ? 0xffbb78 : 0x913c23;
                    vy=.005+.012*t;
                    wind*=1.8f;
                } else if (gust>.7f && t<.7f) {
                    grain=Grain.ICE;
                    color=0xc4ecf9;
                    vy=-.057;
                    y+=2.2;
                } else {
                    grain=Grain.MIST;
                    color=0x99c6ce;
                    vy=.003;
                    wind*=.43f;
                }
            }
            case SALT -> {
                grain=Grain.GLINT;
                color=t>.45f ? 0xffe6a0 : 0xacfffb;
                wind*=.23f;
                vy=.009+.02*t;
            }
            default -> {return;}
        }
        BlockPos pos=BlockPos.containing(x,y,z);
        if (level.canSeeSky(pos) && level.isEmptyBlock(pos))
            mote(level,grain,color,x,y,z,windX*wind,vy,windZ*wind);
    }

    private static void dustRing(ClientLevel level,Vec3 foot,int quality,boolean landing,Planet planet) {
        int count=(landing?10:6)*quality;
        double speed=landing?.104:.069;
        int tint=AtmosphereLight.mix(planet.landscape().strata,0xfff3dd,.36f);
        for (int i=0;i<count;i++) {
            double angle=(i+RANDOM.nextFloat()*.35)*Math.TAU/count;
            double x=Math.cos(angle), z=Math.sin(angle);
            mote(level,Grain.DUST,tint,foot.x+.29*x,foot.y+.04,foot.z+.29*z,
                speed*x,.022+RANDOM.nextDouble()*.037,speed*z);
        }
    }

    private static void mote(ClientLevel level,Grain grain,int color,double x,double y,double z,
                             double vx,double vy,double vz) {
        var mc=Minecraft.getInstance();
        var texture=mc.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES);
        if (texture instanceof TextureAtlas atlas)
            mc.particleEngine.add(new Mote(level,atlas,grain,color,x,y,z,vx,vy,vz));
    }

    private static final class Mote extends TextureSheetParticle {
        private final Grain grain;
        private final float opacity, spin;
        private final double drift;
        Mote(ClientLevel level,TextureAtlas atlas,Grain grain,int color,double x,double y,double z,
             double vx,double vy,double vz) {
            super(level,x,y,z);
            this.grain=grain;
            setSprite(atlas.getSprite(grain.sprite));
            setColor((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f);
            setParticleSpeed(vx,vy,vz);
            setSize(.035f,.035f);
            friction=grain==Grain.DUST?.95f:.997f;
            gravity=grain==Grain.DUST?.043f:0;
            lifetime=switch (grain) {
                case ICE -> 68+random.nextInt(30);
                case MIST -> 80;
                case SAND, CINDER -> 38;
                case DUST -> 24;
                default -> 55;
            };
            quadSize=(.62f+.7f*random.nextFloat())*switch (grain) {
                case ICE -> .049f;
                case SAND -> .078f;
                case ASH -> .054f;
                case CINDER -> .058f;
                case MIST -> .57f;
                case GLINT -> .061f;
                case DUST -> .065f;
            };
            opacity=grain==Grain.MIST?.13f:grain==Grain.SAND?.75f:.9f;
            roll=oRoll=random.nextFloat()*Mth.TWO_PI;
            spin=(random.nextFloat()-.5f)*.09f;
            drift=vx;
            alpha=0;
        }
        @Override public void tick() {
            double distance=observer.distanceToSqr(x,y,z);
            if (!outdoors || onGround || distance>24*24) {remove();return;}
            oRoll=roll;
            roll+=spin;
            if (grain==Grain.ICE || grain==Grain.ASH)
                xd=drift+.018*Mth.sin(age*.17f+roll);
            super.tick();
            if (!isAlive()) return;
            float t=age/(float)lifetime;
            // Let nearby flakes and fog dissolve before they can fill the camera.
            float near=grain==Grain.MIST ? 3.5f : 1.25f;
            float visibility=AtmosphereLight.smooth(near*near*.2f,near*near,(float)distance);
            alpha=opacity*visibility*Math.min(1,Math.min(t*6,(1-t)*3));
            if (grain==Grain.GLINT) alpha*=.62f+.38f*Mth.sin(roll+age*.28f);
            if (grain==Grain.MIST) quadSize+=.005f;
        }
        @Override public ParticleRenderType getRenderType() {return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;}
        @Override protected int getLightColor(float partial) {
            return grain==Grain.CINDER||grain==Grain.GLINT ? LightTexture.FULL_BRIGHT : super.getLightColor(partial);
        }
    }

    @SubscribeEvent public static void visor(RenderGuiEvent.Post event) {
        if (heat+frost+lastHeat+lastFrost==0) return;
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.level==null || mc.options.hideGui || mc.screen!=null
                || !mc.options.getCameraType().isFirstPerson() || PlanetSky.profile()==null
                || mc.gameRenderer.getMainCamera().getFluidInCamera()!=FogType.NONE) return;
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time=mc.player.tickCount+partial;
        float amber=Mth.lerp(partial,lastHeat,heat)*(.81f+.19f*Mth.sin(time*.14f));
        float ice=Mth.lerp(partial,lastFrost,frost)*(.70f+.30f*Mth.sin(time*.075f));
        var gui=event.getGuiGraphics();
        int width=gui.guiWidth(),height=gui.guiHeight();
        Matrix4f m=gui.pose().last().pose();
        var vertices=gui.bufferSource().getBuffer(RenderType.gui());
        // No geometry in the central half of the display, including Jade and the hotbar.
        for (int side=0;side<2;side++) {
            float x=side*width, span=(side==0?1:-1)*width;
            if (ice>0) {
                int edge=Math.round(ice*39)<<24|0x89cfff;
                patch(vertices,m,x,0,x+span*.044f,height,edge,0x89cfff,0x89cfff,edge);
                // Crystalline glints stay within the outermost one percent of the visor.
                for (int k=0;k<26;k++) {
                    float y=height*(k+.43f+.15f*Mth.sin(17*k+side))/26;
                    float length=.0065f+.004f*Mth.sin(2*k+side*5);
                    int rim=Math.round(ice*33)<<24|0xccfff8;
                    patch(vertices,m,x,y,x+length*span,y+height*.019f,rim,0xccfff8,0xccfff8,0xccfff8);
                }
            }
            if (amber>0) for (int end=0;end<2;end++) {
                float y=end*height, reach=(end==0?1:-1)*height;
                // A gentle radial falloff, independent of the GUI quad's triangle diagonal.
                float dx=span*.028f, dy=reach*.046f;
                for (int i=0;i<6;i++) for (int j=0;j<6;j++) {
                    if (i*i+j*j>=36) continue;
                    patch(vertices,m,x+dx*i,y+dy*j,x+dx*(i+1),y+dy*(j+1),
                        warmth(amber,i,j),warmth(amber,i+1,j),warmth(amber,i+1,j+1),warmth(amber,i,j+1));
                }
            }
        }
        gui.flush();
    }

    private static int warmth(float strength,int x,int y) {
        float weight=Math.max(0,1-(x*x+y*y)/36f);
        return Math.round(strength*57*weight*weight)<<24|0xf27d21;
    }

    private static void patch(VertexConsumer v,Matrix4f m,float x,float y,float u,float w,int tl,int tr,int br,int bl) {
        if ((u-x)*(w-y)<0) {
            float swap=x; x=u; u=swap;
            int color=tl; tl=tr; tr=color;
            color=bl; bl=br; br=color;
        }
        v.addVertex(m,x,y,0).setColor(tl);
        v.addVertex(m,x,w,0).setColor(bl);
        v.addVertex(m,u,w,0).setColor(br);
        v.addVertex(m,u,y,0).setColor(tr);
    }
}
