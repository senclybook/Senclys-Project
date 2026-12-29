package plan.sencly.stellaris;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import plan.sencly.TransportHull;

/** The wraparound coaming is drawn inside the world pass. Projection bounds follow FOV and aspect. */
final class FlightDeck {
    private static final int STEEL=1, CARBON=2, ORANGE=3, FINS=4, CHROME=7, HALO=11, DISPLAY=12, FLAT=15;
    private static final int WHITE=0xffffffff;
    private static final RenderType MATERIAL=RenderType.entityCutoutNoCull(TransportHull.TEXTURE);
    private static final RenderType LIGHT=RenderType.entityTranslucentEmissive(TransportHull.TEXTURE,false);
    private CockpitMotion motion=new CockpitMotion();
    private int seat=-1;
    private PoseStack.Pose pose;
    private VertexConsumer mesh;
    private static final int[] SIDES={-1,1};

    void render(StarshipEntity ship,float partial,PoseStack poses,MultiBufferSource buffers){
        if(seat!=ship.getId()){
            seat=ship.getId();
            motion=new CockpitMotion();
        }
        var projection=RenderSystem.getProjectionMatrix();
        float width=1/Math.abs(projection.m00()),height=1/Math.abs(projection.m11());
        if(!(width>0 && height>0 && width<10 && height<10))return;
        float time=ship.tickCount%2400+partial;
        boolean pulse=ship.isPulseActive();
        float fuel=(float)ship.getFuel()/ship.clientMaxFuel();
        int tint=pulse?0xffccfff8:0xff24e4ee;
        if(fuel<.15f)tint=Mth.sin(time*.44f)>.05f?0xffff4235:0xff871f24;
        motion.update(ship.tickCount+(double)partial,ship.getXRot(),ship.getDisplaySpeed(),ship.getRollDegrees(),pulse);
        poses.translate(motion.x*width,motion.y*height,0);
        poses.mulPose(Axis.ZP.rotationDegrees(motion.roll));
        poses.mulPose(Axis.XP.rotationDegrees(motion.lean));
        poses.scale(width,height,1);
        pose=poses.last();
        mesh=buffers.getBuffer(MATERIAL);
        // Recessed bridge. Two actual depth planes and a raised bevel, clear above the lower fifth.
        panel(CARBON,WHITE,-.54f,.54f,-1.22f,-.755f,.63f,.94f);
        panel(STEEL,WHITE,-.52f,.52f,-.803f,-.752f,.89f,.958f);
        panel(CARBON,WHITE,-.49f,.49f,-.832f,-.797f,.87f,.898f);
        panel(FINS,WHITE,-.16f,.16f,-1.07f,-.885f,.71f,.84f);
        for(int s:SIDES){
            rail(CARBON,WHITE,.406f*s,-.825f,1.18f*s,-.525f,.665f,.90f,.65f);
            rail(STEEL,WHITE,.41f*s,-.799f,1.13f*s,-.512f,.046f,.891f,.64f);
            rail(ORANGE,WHITE,.615f*s,-.754f,.886f*s,-.646f,.029f,.785f,.675f);
            rail(FINS,WHITE,.557f*s,-.835f,.865f*s,-.710f,.087f,.76f,.641f);
            // Side pillars are inclined both into the screen and towards the roof.
            post(CARBON,WHITE,s,.909f,.84f,.112f,.703f,.944f);
            post(STEEL,WHITE,s,.915f,.846f,.027f,.696f,.932f);
            post(CHROME,WHITE,s,.991f,.922f,.012f,.687f,.928f);
            panel(STEEL,WHITE,.283f*s,.517f*s,-1.012f,-.81f,.656f,.862f);
            panel(CARBON,WHITE,.288f*s,.512f*s,-1.009f,-.815f,.652f,.855f);
            // Opaque mineral glass must write depth before the glowing segments.
            // Otherwise distance-sorted translucent panels hide the top row of the digits.
            panel(DISPLAY,WHITE,.298f*s,.502f*s,-.989f,-.825f,.648f,.823f);
        }
        mesh=buffers.getBuffer(LIGHT);
        for(int s:SIDES){
            rail(FLAT,tint,.435f*s,-.782f,.594f*s,-.715f,.009f,.867f,.773f);
        }
        fuelGauge(fuel,tint);
        attitude(Mth.lerp(partial,ship.xRotO,ship.getXRot()),ship.getRollDegrees());
        double max = !ship.isInStarSpace() ? StarspaceMath.PLANET_MAX_SPEED
                : pulse ? StarspaceMath.PULSE_MAX_SPEED : StarspaceMath.CRUISE_MAX_SPEED;
        if (pulse && ship.hasWarpStabilizer()) max *= 1.35;
        int fuelLit=Math.round(12*fuel),speedLit=Math.round(Math.min(1,ship.getDisplaySpeed()/(float)(20*max))*12);
        for(int i=0;i<12;i++){
            float start=.034f+i*.029f;
            panel(FLAT,i<fuelLit?tint:0xff304b59,-start-.021f,-start,-.792f,-.772f,.88f,.891f);
            panel(FLAT,i<speedLit?tint:0xff304b59,start,start+.021f,-.792f,-.772f,.88f,.891f);
        }
        panel(FLAT,tint,-.126f,.126f,-.868f,-.847f,.819f,.839f);
        panel(HALO,(tint&0xffffff)|0x65000000,-.215f,.215f,-.945f,-.759f,.701f,.796f);
        float heat=Math.max(ship.entryHeat(),Math.min(1f,ship.getReentryTicks()/12f));
        for(int s:SIDES){
            int edge=heat>0?0xffff812e:pulse?0xffccfff8:0xff63e4f7;
            post(FLAT,edge,s,.927f,.86f,.006f,.68f,.90f);
            if(heat>0){
                int alpha=(int)(heat*(125+26*Mth.sin(time*.385f)));
                post(FLAT,alpha<<24|0xff511c,s,.897f,.831f,.095f,.674f,.89f);
                panel(HALO,alpha<<24|0xff5e16,.637f*s,1.24f*s,-1.15f,.92f,.445f,.586f);
            }
        }
        mesh=null;pose=null;
    }
    // Short strokes follow the rake of the instrument glass and move with the cockpit, not the HUD.
    private void line(int color,float x,float y,float toX,float toY,float thickness){
        float z=.62f+(y+.989f)*1.06f, toZ=.62f+(toY+.989f)*1.06f;
        if(x==toX) panel(FLAT,color,x-thickness*.34f,x+thickness*.34f,y,toY,z,toZ);
        else rail(FLAT,color,x,y,toX,toY,thickness,z,toZ);
    }
    private static final int[] SEGMENTS={0x3f,6,0x5b,0x4f,0x66,0x6d,0x7d,7,0x7f,0x6f};
    private void digit(float x,int value,int color){
        int bits=SEGMENTS[value];
        float r=x+.023f, top=-.865f, mid=-.898f, bottom=-.931f;
        if((bits&1)!=0)line(color,x,top,r,top,.006f);
        if((bits&2)!=0)line(color,r,top,r,mid,.006f);
        if((bits&4)!=0)line(color,r,mid,r,bottom,.006f);
        if((bits&8)!=0)line(color,x,bottom,r,bottom,.006f);
        if((bits&16)!=0)line(color,x,mid,x,bottom,.006f);
        if((bits&32)!=0)line(color,x,top,x,mid,.006f);
        if((bits&64)!=0)line(color,x,mid,r,mid,.006f);
    }
    private void fuelGauge(float fraction,int color){
        int pct=Mth.clamp(Math.round(100*fraction),0,100);
        if(pct==100)digit(-.477f,1,color);
        digit(-.444f,pct/10%10,color);
        digit(-.411f,pct%10,color);
        line(color,-.369f,-.922f,-.341f,-.874f,.006f);
        line(color,-.368f,-.878f,-.361f,-.878f,.010f);
        line(color,-.348f,-.915f,-.341f,-.915f,.010f);
        if(pct<100)line(0xff1a485b,-.48f+.16f*fraction,-.951f,-.32f,-.951f,.012f);
        if(pct>0)line(color,-.48f,-.951f,-.48f+.16f*fraction,-.951f,.012f);
    }
    private void attitude(float pitch,float roll){
        float y=-.906f+.032f*Mth.clamp(pitch/45,-1,1);
        float tilt=.074f*Mth.sin(roll*Mth.DEG_TO_RAD);
        line(0xfff27d21,.399f,-.939f,.399f,-.923f,.005f);
        for(int side:SIDES){
            float outer=.4f+.079f*side, inner=.4f+.014f*side;
            line(0xff63e4f7,inner,y+tilt*.177f*side,outer,y+tilt*side,.006f);
            line(WHITE,.4f,-.901f,.4f+.015f*side,-.912f,.006f);
            line(0xff75b3c5,outer,-.944f,outer,-.933f,.004f);
            line(0xff75b3c5,outer,-.877f,outer,-.866f,.004f);
        }
    }
    private void post(int tile,int tint,int sign,float low,float high,float w,float za,float zb){
        vertex(tile,tint,sign*low,-.785f,za,0,1);
        vertex(tile,tint,sign*(low+w),-.785f,za,1,1);
        vertex(tile,tint,sign*(high+w),1.17f,zb,1,0);
        vertex(tile,tint,sign*high,1.17f,zb,0,0);
    }
    private void panel(int tile,int tint,float x1,float x2,float low,float high,float za,float zb){
        vertex(tile,tint,x1,low,za,0,1);
        vertex(tile,tint,x2,low,za,1,1);
        vertex(tile,tint,x2,high,zb,1,0);
        vertex(tile,tint,x1,high,zb,0,0);
    }
    private void rail(int tile,int tint,float ax,float ay,float bx,float by,float h,float za,float zb){
        vertex(tile,tint,ax,ay-h,za,0,1);
        vertex(tile,tint,bx,by-h,zb,1,1);
        vertex(tile,tint,bx,by,zb,1,0);
        vertex(tile,tint,ax,ay,za,0,0);
    }
    private void vertex(int tile,int tint,float x,float y,float depth,float u,float v){
        mesh.addVertex(pose,x*depth,y*depth,-depth).setColor(tint)
            .setUv(TransportHull.u(tile,u),TransportHull.v(tile,v))
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose,0,0,1);
    }
}
