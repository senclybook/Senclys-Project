package plan.sencly.multiblock;

import java.util.*;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import plan.sencly.multiblock.MultiblockBlueprint.*;

/** Orthographic model viewer shared by the survey console and recipe browser. */
public final class AssemblyView {
    public static final int WHOLE=0, SLICE=1, CUT=2, MISSING=3, DELTA=4;
    private Set<Pos> absent=Set.of(), additions=Set.of();
    void survey(Set<Pos> missing,Set<Pos> delta){
        absent=Set.copyOf(missing);additions=Set.copyOf(delta);previous=null;
    }
    public record Drawing(int tiers,int layer,int mode,SitePalette choices,float yaw,float pitch,float zoom,String focus) {}
    private static final Map<String,Drawing> BOOKMARKS=new HashMap<>();
    static void forget(){BOOKMARKS.clear();}
    public static Drawing saved(MultiblockBlueprint bp){return BOOKMARKS.get(bp.id());}
    public void save(MultiblockBlueprint bp,int tiers,Map<Role,String> choices){
        BOOKMARKS.put(bp.id(),new Drawing(tiers,layer,mode,SitePalette.pin(bp,tiers,choices),yaw,pitch,zoom,focus));
    }
    public int mode,layer;
    public float yaw=147,pitch=27,zoom=1;
    public String focus="";
    public Slot hovered;
    Pos fault;
    private List<Slot> previous;
    private String previousFocus;
    private int previousMode,previousLayer;
    private final List<Cell> cells=new ArrayList<>();
    private float cx,cy,cz,spanX,spanY,spanZ;
    private record Cell(Slot slot,BlockState state){}
    public void rotate(double dx,double dy){
        yaw=(yaw+(float)dx*1.25f)%360;
        pitch=Math.clamp(pitch+(float)dy,-86,86);
    }
    public void zoom(double delta){zoom=Math.clamp(zoom+(float)delta*.12f,.45f,3.5f);}
    public void reset(){mode=WHOLE;layer=-1;focus="";yaw=147;pitch=27;zoom=1;}
    public static Component name(String id){
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).getName();
    }
    public static void text(GuiGraphics g,Component message,int x,int y,int width,int color){
        if(width<=0)return;
        var font=Minecraft.getInstance().font;
        String s=message.getString();int w=font.width(s);
        float k=Math.min(1f,width/(float)Math.max(1,w));
        if(k<.65f){k=.65f;s=font.plainSubstrByWidth(s,(int)(width/k)-7)+"…";}
        g.pose().pushPose();g.pose().translate(x,y+4*(1-k),0);g.pose().scale(k,k,1);
        g.drawString(font,s,0,0,color,false);g.pose().popPose();
    }
    public static int color(Role role){
        return switch(role){
            case CONTROLLER,GUIDE -> 0xfffbc65d;
            case POWER_PORT,GENERATOR,HEAT_COIL,BUS -> 0xffff894a;
            case ITEM_PORT,INLET,CONVEYOR -> 0xff49dca2;
            case OUTLET,ARM -> 0xffd6de76;
            case LIQUID_IN,LIQUID_OUT,CHILLER -> 0xff46bff8;
            case GAS_IN,GAS_OUT,DUCT -> 0xffd29cfe;
            case SERVICE,OPTICS -> 0xffff88ba;
            default -> 0xff98c9d9;
        };
    }
    private void prepare(List<Slot> slots){
        if(previous==slots&&previousMode==mode&&previousLayer==layer&&focus.equals(previousFocus))return;
        previous=slots;previousMode=mode;previousLayer=layer;previousFocus=focus;
        cells.clear();
        int x0=128,y0=128,z0=128,x1=-128,y1=-128,z1=-128;
        var present=new HashMap<Pos,Role>();
        for(Slot s:slots)if(s.solid()&&(mode==WHOLE||mode==MISSING||mode==DELTA||mode==SLICE&&s.ly()==layer||mode==CUT&&s.ly()<=layer)){
            x0=Math.min(x0,s.lx());y0=Math.min(y0,s.ly());z0=Math.min(z0,s.lz());
            x1=Math.max(x1,s.lx());y1=Math.max(y1,s.ly());z1=Math.max(z1,s.lz());
            // Fit to the entire outline, even if the last missing block is a single corner.
            if(mode==DELTA&&!additions.contains(s.local())||mode==MISSING&&!absent.contains(s.local()))continue;
            if(focus.isEmpty()||focus.equals(s.preferredBlockId())||s.role()==Role.CONTROLLER)present.put(s.local(),s.role());
        }
        cx=(x0+x1+1)*.5f;cy=(y0+y1+1)*.5f;cz=(z0+z1+1)*.5f;
        spanX=x1-x0+1;spanY=y1-y0+1;spanZ=z1-z0+1;
        for(Slot s:slots){
            if(!present.containsKey(s.local()))continue;
            boolean exposed=false;
            for(Direction d:Direction.values()){
                Role near=present.get(new Pos(s.lx()+d.getStepX(),s.ly()+d.getStepY(),s.lz()+d.getStepZ()));
                if(near==null||near==Role.GLASS){exposed=true;break;}
            }
            if(exposed)cells.add(new Cell(s,BuiltInRegistries.BLOCK.get(ResourceLocation.parse(s.preferredBlockId())).defaultBlockState()));
        }
        cells.sort(Comparator.comparingInt(c->c.slot.role()==Role.GLASS?1:0));
    }
    public void draw(GuiGraphics g,List<Slot> slots,int x,int y,int width,int height,double mx,double my){
        prepare(slots);
        hovered=null;
        if(cells.isEmpty()&&fault==null)return;
        var rot=new Matrix4f().rotate(Axis.XP.rotationDegrees(pitch)).rotate(Axis.YP.rotationDegrees(yaw));
        float extentX=Math.abs(rot.m00())*spanX+Math.abs(rot.m10())*spanY+Math.abs(rot.m20())*spanZ;
        float extentY=Math.abs(rot.m01())*spanX+Math.abs(rot.m11())*spanY+Math.abs(rot.m21())*spanZ;
        float size=zoom*Math.min((width-9)/Math.max(1f,extentX),(height-11)/Math.max(1f,extentY));
        float midX=x+width*.5f,midY=y+height*.5f;
        var pose=g.pose();
        var screen=pose.last().pose();
        g.flush();
        g.enableScissor(Math.round(screen.m30()+x*screen.m00()),Math.round(screen.m31()+y*screen.m11()),
            Math.round(screen.m30()+(x+width)*screen.m00()),Math.round(screen.m31()+(y+height)*screen.m11()));
        var blocks=Minecraft.getInstance().getBlockRenderer();
        Lighting.setupFor3DItems();
        var delta=new Vector3f();
        boolean inside=mx>=x&&mx<x+width&&my>=y&&my<y+height;
        float nearest=-Float.MAX_VALUE;
        pose.pushPose();
        try{
            pose.translate(midX,midY,110);
            pose.scale(size,-size,size);
            pose.mulPose(Axis.XP.rotationDegrees(pitch));pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.translate(-cx,-cy,-cz);
            for(Cell cell:cells){
                Slot slot=cell.slot;
                rot.transformPosition(delta.set(slot.lx()+.5f-cx,slot.ly()+.5f-cy,slot.lz()+.5f-cz));
                float px=midX+delta.x*size,py=midY-delta.y*size;
                if(Math.abs(px-midX)>width*.5f+size||Math.abs(py-midY)>height*.5f+size)continue;
                if(inside&&Math.abs(mx-px)<size&&Math.abs(my-py)<size){
                    float ax=(float)(mx-px)/size,ay=(float)(py-my)/size;
                    float front=ray(rot,ax,ay)+delta.z;
                    if(front>nearest){nearest=front;hovered=slot;}
                }
                pose.pushPose();
                pose.translate(slot.lx(),slot.ly(),slot.lz());
                blocks.renderSingleBlock(cell.state,pose,g.bufferSource(),LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
            g.flush();
        }finally{
            pose.popPose();g.disableScissor();Lighting.setupFor3DItems();
        }
        if(fault!=null&&focus.isEmpty()&&(mode!=SLICE||fault.y()==layer)&&(mode!=CUT||fault.y()<=layer)){
            rot.transformPosition(delta.set(fault.x()+.5f-cx,fault.y()+.5f-cy,fault.z()+.5f-cz));
            int px=Math.round(midX+delta.x*size),py=Math.round(midY-delta.y*size);
            int r=Math.clamp(Math.round(.65f*size),3,10);
            if(px-r>=x&&px+r<x+width&&py-r>=y&&py+r<y+height){
                pose.pushPose();pose.translate(0,0,340);
                g.renderOutline(px-r,py-r,2*r+1,2*r+1,0xffffb447);pose.popPose();
            }
        }
        if(hovered!=null){
            pose.pushPose();pose.translate(0,0,350);
            g.renderOutline((int)mx-4,(int)my-4,9,9,color(hovered.role()));pose.popPose();
        }
    }
    /** Mouse ray in block coordinates. Return the face nearest the camera. */
    private static float ray(Matrix4f r,float x,float y){
        float lo=-100,hi=100;
        for(int a=0;a<3;a++){
            float origin=x*r.get(a,0)+y*r.get(a,1),d=r.get(a,2);
            if(Math.abs(d)<1e-5f){if(Math.abs(origin)>.5f)return Float.NEGATIVE_INFINITY;continue;}
            float first=(-.5f-origin)/d,last=(.5f-origin)/d;
            lo=Math.max(lo,Math.min(first,last));hi=Math.min(hi,Math.max(first,last));
        }
        return hi>=lo?hi:Float.NEGATIVE_INFINITY;
    }
}
