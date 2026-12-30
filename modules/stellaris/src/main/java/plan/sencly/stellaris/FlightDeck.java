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
        int warp=StarshipClient.GameEvents.visualWarp(ship);
        float speedFrac=Mth.clamp(ship.getDisplaySpeed()/(float)(20*max),0f,1f);
        float pitch=Mth.lerp(partial,ship.xRotO,ship.getXRot());
        float roll=ship.getRollDegrees();
        float aspect=Mth.clamp(width/height,.6f,3.2f);
        renderCanopyHud(pitch,roll,fuel,speedFrac,pulse,warp,heat,time,aspect);
        for(int s:SIDES){
            int edge=heat>0?0xffff812e:warp!=0?0xffa8b8ff:pulse?0xffccfff8:0xff63e4f7;
            post(FLAT,edge,s,.927f,.86f,.006f,.68f,.90f);
            if(heat>0){
                int alpha=(int)(heat*(125+26*Mth.sin(time*.385f)));
                post(FLAT,alpha<<24|0xff511c,s,.897f,.831f,.095f,.674f,.89f);
                panel(HALO,alpha<<24|0xff5e16,.637f*s,1.24f*s,-1.15f,.92f,.445f,.586f);
            }
        }
        if(heat>0)renderReentryPlasma(heat,time,aspect);
        mesh=null;pose=null;
    }

    /** Pure canopy projection & state math (kept independent of MC/GL statics for offline unit tests). */
    static final class Projection {
        private Projection(){}
        static final int COLOR_CRUISE=0x3CE6F2;
        static final int COLOR_PULSE=0xCCFFF8;
        static final int COLOR_WARP=0xA8B8FF;
        static final int COLOR_HEAT=0xFF7A28;
        static final int COLOR_ORANGE=0xF28524;
        static final int[] PITCH_RUNGS={-30,-15,0,15,30};

        static int modeRgb(boolean pulse,int warpTicks,float heat){
            if(heat>0.01f)return COLOR_HEAT;
            if(warpTicks!=0)return COLOR_WARP;
            if(pulse)return COLOR_PULSE;
            return COLOR_CRUISE;
        }
        static float pitchOffsetY(float rungDeg,float shipPitchDeg,float degScale){
            return Math.clamp((rungDeg+shipPitchDeg)*degScale,-1.2f,1.2f);
        }
        static float rungAlpha(float ndcY,float minY,float maxY,float fadeBand){
            if(ndcY<=minY||ndcY>=maxY)return 0f;
            float band=Math.max(1e-4f,fadeBand);
            float bottom=Math.clamp((ndcY-minY)/band,0f,1f);
            float top=Math.clamp((maxY-ndcY)/band,0f,1f);
            float t=Math.min(bottom,top);
            return t*t*(3f-2f*t);
        }
        static float rotateX(float hx,float hy,float rollRad){
            return hx*(float)Math.cos(rollRad)-hy*(float)Math.sin(rollRad);
        }
        static float rotateY(float hx,float hy,float rollRad){
            return hx*(float)Math.sin(rollRad)+hy*(float)Math.cos(rollRad);
        }
        static float centerKeepout(float hx,float hy,float innerRadius,float outerRadius){
            float d=(float)Math.hypot(hx,hy);
            if(d<=innerRadius)return 0f;
            if(d>=outerRadius)return 1f;
            float t=(d-innerRadius)/Math.max(1e-4f,outerRadius-innerRadius);
            return t*t*(3f-2f*t);
        }
    }

    private static int argb(int rgb,float alpha){
        int a=Math.clamp(Math.round(alpha*255f),0,255);
        return (a<<24)|(rgb&0x00FFFFFF);
    }

    private void renderCanopyHud(float pitch,float roll,float fuel,float speedFrac,boolean pulse,
                                 int warp,float heat,float time,float aspect){
        int modeRgb=Projection.modeRgb(pulse,warp,heat);
        float z=.785f;
        float hudPulse=.92f+.08f*Mth.sin(time*(warp!=0?.42f:pulse?.26f:.14f));

        // 1. Subtle holographic combiner emitter glow & precision edge brackets right above central coaming.
        panel(HALO,argb(modeRgb,.14f*hudPulse),-.19f,.19f,-.745f,-.535f,.765f,.79f);
        int bracketCol=argb(modeRgb,.24f*hudPulse);
        int orangeTick=argb(Projection.COLOR_ORANGE,.58f);
        for(int s:SIDES){
            float bx=(.435f*s)/aspect;
            float inward=(.392f*s)/aspect;
            holoStroke(bracketCol,bx,-.54f,bx,.19f,.0028f,z,aspect);
            holoStroke(bracketCol,bx,-.54f,inward,-.54f,.0028f,z,aspect);
            holoStroke(bracketCol,bx,.19f,inward,.19f,.0028f,z,aspect);
            // Tiny aerospace orange index tick at horizon level on the combiner rim
            holoStroke(orangeTick,bx,-.04f,(.410f*s)/aspect,-.04f,.0034f,z,aspect);
        }

        // 2. Curved roll-bank scale anchored right above the central coaming (-35°..+35°).
        float rollCy=-.325f,rollR=.305f;
        holoArc(argb(modeRgb,.24f),0f,rollCy,rollR,-125f,-55f,.0024f,20,z,aspect);
        for(int deg=-30;deg<=30;deg+=15){
            float a=(-90f+deg)*Mth.DEG_TO_RAD;
            float c=Mth.cos(a),sn=Mth.sin(a);
            float len=deg==0?.024f:.015f;
            holoStroke(argb(deg==0?Projection.COLOR_ORANGE:modeRgb,deg==0?.58f:.36f),
                (rollR*c)/aspect,rollCy+rollR*sn,((rollR-len)*c)/aspect,rollCy+(rollR-len)*sn,.0024f,z,aspect);
        }
        float clampedRoll=Mth.clamp(roll,-35f,35f);
        float ptrA=(-90f+clampedRoll)*Mth.DEG_TO_RAD;
        float tipX=((rollR-.006f)*Mth.cos(ptrA))/aspect,tipY=rollCy+(rollR-.006f)*Mth.sin(ptrA);
        float baseL=(-90f+clampedRoll-3.2f)*Mth.DEG_TO_RAD,baseR=(-90f+clampedRoll+3.2f)*Mth.DEG_TO_RAD;
        float baseRDist=rollR-.030f;
        int ptrCol=argb(heat>0?Projection.COLOR_HEAT:Projection.COLOR_ORANGE,.78f);
        holoStroke(ptrCol,tipX,tipY,(baseRDist*Mth.cos(baseL))/aspect,rollCy+baseRDist*Mth.sin(baseL),.0030f,z,aspect);
        holoStroke(ptrCol,tipX,tipY,(baseRDist*Mth.cos(baseR))/aspect,rollCy+baseRDist*Mth.sin(baseR),.0030f,z,aspect);

        // 3. Dynamic holographic pitch ladder & horizon line (-30° / -15° / 0° / +15° / +30°).
        float centerY=-.04f,degScale=.0135f,rollRad=roll*Mth.DEG_TO_RAD;
        for(int rungDeg:Projection.PITCH_RUNGS){
            float hy=Projection.pitchOffsetY(rungDeg,pitch,degScale);
            boolean horizon=rungDeg==0;
            boolean dive=rungDeg<0;
            float baseAlpha=(horizon?.46f:dive?.33f:.37f)*hudPulse;
            float stroke=horizon?.0034f:.0026f;
            float hookDir=horizon?-.018f:(dive?.022f:-.022f);
            for(int s:SIDES){
                if(horizon){
                    pitchSegment(modeRgb,baseAlpha,.172f*s,hy,.365f*s,hy,stroke,rollRad,centerY,z,aspect);
                    pitchSegment(modeRgb,baseAlpha*.88f,.365f*s,hy,.365f*s,hy+hookDir,stroke*.88f,rollRad,centerY,z,aspect);
                    // Subtle inner horizon bracket chevron
                    pitchSegment(Projection.COLOR_ORANGE,baseAlpha*.85f,.172f*s,hy,.172f*s,hy-.014f,stroke*.9f,rollRad,centerY,z,aspect);
                }else if(dive){
                    // Dashed dive bars with upward hooks pointing back to horizon
                    pitchSegment(modeRgb,baseAlpha,.158f*s,hy,.206f*s,hy,stroke,rollRad,centerY,z,aspect);
                    pitchSegment(modeRgb,baseAlpha,.228f*s,hy,.276f*s,hy,stroke,rollRad,centerY,z,aspect);
                    pitchSegment(modeRgb,baseAlpha*.85f,.276f*s,hy,.276f*s,hy+hookDir,stroke*.85f,rollRad,centerY,z,aspect);
                }else{
                    // Solid climb bars with downward hooks pointing back to horizon
                    pitchSegment(modeRgb,baseAlpha,.158f*s,hy,.276f*s,hy,stroke,rollRad,centerY,z,aspect);
                    pitchSegment(modeRgb,baseAlpha*.85f,.276f*s,hy,.276f*s,hy+hookDir,stroke*.85f,rollRad,centerY,z,aspect);
                }
            }
        }

        // 4. Glowing Thruster-Status Ring framing the center crosshair (leaves center crosshair 100% clear!).
        float ringR=.132f;
        float trackAlpha=.18f*hudPulse;
        // Left arc: Fuel reserve (bottom 222° -> top 138°)
        holoArc(argb(modeRgb,trackAlpha),0f,0f,ringR,138f,222f,.0034f,14,z,aspect);
        float fuelClamped=Mth.clamp(fuel,0f,1f);
        if(fuelClamped>.01f){
            int fuelRgb=fuelClamped<.15f?(Mth.sin(time*.44f)>.05f?0xFF4235:0xA8262B):modeRgb;
            float fuelEnd=222f-84f*fuelClamped;
            holoArc(argb(fuelRgb,.56f*hudPulse),0f,0f,ringR,fuelEnd,222f,.0042f,14,z,aspect);
        }
        // Right arc: Thruster output / drive charge (bottom -42° -> top +42°)
        holoArc(argb(modeRgb,trackAlpha),0f,0f,ringR,-42f,42f,.0034f,14,z,aspect);
        float warpFrac=warp>0?warp/(float)StarspaceMath.WARP_TICKS:(warp<0?-warp/(float)StarspaceMath.WAKE_TICKS:0f);
        float thrustFill=warp!=0?Mth.clamp(warpFrac,.12f,1f):heat>0?Mth.clamp(heat,.25f,1f)
            :pulse?Math.max(.72f,speedFrac):speedFrac;
        if(thrustFill>.01f){
            float thrustEnd=-42f+84f*thrustFill;
            holoArc(argb(modeRgb,.60f*hudPulse),0f,0f,ringR,-42f,thrustEnd,.0044f,14,z,aspect);
            if(pulse||warp!=0||heat>0){
                holoArc(argb(modeRgb,.24f*hudPulse),0f,0f,ringR+.006f,-42f,thrustEnd,.0072f,14,z,aspect);
            }
        }
        // Tiny aerospace orange notch pips at the 4 open cardinal endpoints of the thrust ring
        for(float deg:new float[]{-44f,44f,136f,224f}){
            float a=deg*Mth.DEG_TO_RAD;
            float c=Mth.cos(a),sn=Mth.sin(a);
            holoStroke(argb(Projection.COLOR_ORANGE,.52f),
                ((ringR-.008f)*c)/aspect,(ringR-.008f)*sn,
                ((ringR+.009f)*c)/aspect,(ringR+.009f)*sn,.0024f,z,aspect);
        }
        // Contracting violet-cyan harmonic ring during Warp Charge / expanding wake ring on exit
        if(warp!=0){
            float wRingR=warp>0?(.162f+.072f*(1f-warpFrac)):(.165f+.095f*(1f-warpFrac));
            float wSpin=time*(warp>0?3.6f:-4.8f);
            float wAlpha=(.30f+.38f*warpFrac)*hudPulse;
            for(int q=0;q<4;q++){
                float start=wSpin+q*90f;
                holoArc(argb(Projection.COLOR_WARP,wAlpha),0f,0f,wRingR,start,start+52f,.0038f,10,z,aspect);
            }
        }

        // 5. Miniature winged Flight-Path Velocity Marker (tracks inertial slip & climb cleanly below crosshair).
        float fpmHx=Mth.clamp(-motion.roll*.010f+motion.x*1.2f,-.085f,.085f);
        float fpmY=-.255f+Mth.clamp(-motion.lean*.013f+motion.y*1.0f,-.065f,.065f);
        float fpmX=fpmHx/aspect;
        float fpmAlpha=(.42f+.34f*Math.max(speedFrac,Math.max(heat,warpFrac)))*hudPulse;
        int fpmCol=argb(modeRgb,fpmAlpha);
        float r=.016f;
        holoArc(fpmCol,fpmX,fpmY,r,0f,360f,.0027f,12,z,aspect);
        // Left & right velocity wings + top vertical fin
        holoStroke(fpmCol,fpmX-r/aspect,fpmY,fpmX-(r+.032f)/aspect,fpmY,.0028f,z,aspect);
        holoStroke(fpmCol,fpmX+r/aspect,fpmY,fpmX+(r+.032f)/aspect,fpmY,.0028f,z,aspect);
        holoStroke(fpmCol,fpmX,fpmY+r,fpmX,fpmY+r+.020f,.0028f,z,aspect);
        // Subtle glowing velocity vector core
        float hs=.032f;
        panel(HALO,argb(modeRgb,fpmAlpha*.42f),fpmX-hs/aspect,fpmX+hs/aspect,fpmY-hs,fpmY+hs,z,z);
    }

    private void pitchSegment(int rgb,float baseAlpha,float hx0,float hy0,float hx1,float hy1,
                              float halfWidth,float rollRad,float centerY,float z,float aspect){
        float rx0=Projection.rotateX(hx0,hy0,rollRad),ry0=centerY+Projection.rotateY(hx0,hy0,rollRad);
        float rx1=Projection.rotateX(hx1,hy1,rollRad),ry1=centerY+Projection.rotateY(hx1,hy1,rollRad);
        float midX=(rx0+rx1)*.5f,midY=(ry0+ry1)*.5f;
        float env=Projection.rungAlpha(midY,-.585f,.275f,.13f)*Projection.centerKeepout(midX,midY,.122f,.162f);
        if(env<=.02f)return;
        holoStroke(argb(rgb,baseAlpha*env),rx0/aspect,ry0,rx1/aspect,ry1,halfWidth,z,aspect);
    }

    private void renderReentryPlasma(float heat,float time,float aspect){
        float z=.56f;
        int segs=22;
        // 3 layered glowing orange-amber thermal plasma bow-wave arcs hugging the upper canopy brow.
        float[] archBase={.94f,.88f,.82f};
        float[] archDrop={.34f,.31f,.28f};
        float[] archWidth={.036f,.020f,.009f};
        int[] archRgb={0xFF4B14,0xFF7A28,0xFFE296};
        float[] archOpacity={.42f,.56f,.52f};
        for(int layer=0;layer<3;layer++){
            for(int i=0;i<segs;i++){
                float t0=i/(float)segs,t1=(i+1)/(float)segs;
                float u0=t0*2f-1f,u1=t1*2f-1f;
                float shimmer0=.014f*heat*Mth.sin(time*1.45f+i*.9f+layer*2.1f);
                float shimmer1=.014f*heat*Mth.sin(time*1.45f+(i+1)*.9f+layer*2.1f);
                float x0=u0*.93f,x1=u1*.93f;
                float y0=archBase[layer]-archDrop[layer]*u0*u0+shimmer0;
                float y1=archBase[layer]-archDrop[layer]*u1*u1+shimmer1;
                float flick=.72f+.18f*Mth.sin(time*1.28f+i*.75f+layer)+.10f*Mth.sin(time*2.65f-i*1.3f);
                float edgeFade=1f-.22f*Math.abs((u0+u1)*.5f);
                int col=argb(archRgb[layer],heat*archOpacity[layer]*flick*edgeFade);
                holoStroke(col,x0,y0,x1,y1,archWidth[layer]*(.75f+.35f*heat),z-.02f*layer,aspect);
            }
        }
        // Soft thermal bloom hugging the top canopy brow (keeps center sightline clear)
        float browFlick=.78f+.22f*Mth.sin(time*1.12f);
        panel(HALO,argb(0xFF6B1E,heat*.34f*browFlick),-.98f,.98f,.66f,1.16f,.51f,.55f);
        // Animated plasma shimmer ribbons licking upward along left & right canopy pillars
        for(int s:SIDES){
            for(int i=0;i<10;i++){
                float t0=i/10f,t1=(i+1)/10f;
                float y0=-.62f+1.46f*t0,y1=-.62f+1.46f*t1;
                float x0=s*(.895f-.068f*t0+.024f*Mth.sin(time*1.9f-i*1.1f+s));
                float x1=s*(.895f-.068f*t1+.024f*Mth.sin(time*1.9f-(i+1)*1.1f+s));
                float wave=.55f+.45f*Mth.sin(time*1.6f-i*.95f);
                int outerCol=argb(0xFF681E,heat*.44f*wave);
                int coreCol=argb(0xFFC86A,heat*.36f*wave);
                holoStroke(outerCol,x0,y0,x1,y1,.020f,z,aspect);
                holoStroke(coreCol,x0,y0,x1,y1,.0065f,z-.01f,aspect);
            }
        }
    }

    private void holoStroke(int color,float ax,float ay,float bx,float by,float halfWidth,float z,float aspect){
        if((color>>>24)==0)return;
        float dx=(bx-ax)*aspect,dy=by-ay;
        float len=Mth.sqrt(dx*dx+dy*dy);
        if(len<1e-5f)return;
        float nx=(-dy/len)*halfWidth/aspect;
        float ny=(dx/len)*halfWidth;
        holoQuad(FLAT,color,ax-nx,ay-ny,bx-nx,by-ny,bx+nx,by+ny,ax+nx,ay+ny,z);
    }

    private void holoArc(int color,float cx,float cy,float radius,float startDeg,float endDeg,
                         float halfWidth,int segs,float z,float aspect){
        if((color>>>24)==0||segs<=0)return;
        float prevA=startDeg*Mth.DEG_TO_RAD;
        float px=cx+(radius*Mth.cos(prevA))/aspect;
        float py=cy+radius*Mth.sin(prevA);
        for(int i=1;i<=segs;i++){
            float a=Mth.lerp(i/(float)segs,startDeg,endDeg)*Mth.DEG_TO_RAD;
            float nx=cx+(radius*Mth.cos(a))/aspect;
            float ny=cy+radius*Mth.sin(a);
            holoStroke(color,px,py,nx,ny,halfWidth,z,aspect);
            px=nx;py=ny;
        }
    }

    private void holoQuad(int tile,int tint,float x0,float y0,float x1,float y1,
                          float x2,float y2,float x3,float y3,float z){
        vertex(tile,tint,x0,y0,z,0,1);
        vertex(tile,tint,x1,y1,z,1,1);
        vertex(tile,tint,x2,y2,z,1,0);
        vertex(tile,tint,x3,y3,z,0,0);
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
