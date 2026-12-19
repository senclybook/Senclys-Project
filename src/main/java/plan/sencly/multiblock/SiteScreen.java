package plan.sencly.multiblock;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.multiblock.MultiblockNet.*;
import static plan.sencly.multiblock.AssemblyView.*;
import static net.minecraft.network.chat.Component.translatable;

/** No client-side inventory reservations. Every option refreshes the server quote. */
final class SiteScreen extends Screen {
    private static final int W=312,H=221,INK=0xffe1f1f6,BLUE=0xff8bd9ef,GREEN=0xff71e3b6,AMBER=0xffffc16a;
    private Hologram data;
    private final AssemblyView view=new AssemblyView();
    private int left,top,page;
    private record Hit(int x,int y,int w,int h,Runnable action){
        boolean holds(double u,double v){return x<=u&&u<x+w&&y<=v&&v<y+h;}
    }
    private final List<Hit> hit=new ArrayList<>();
    private SiteScreen(Hologram survey){
        super(translatable("build.sencly.console"));set(survey);
    }
    static void open(Hologram survey){
        var client=Minecraft.getInstance();
        if(client.screen instanceof SiteScreen s)s.set(survey);
        else client.setScreen(new SiteScreen(survey));
    }
    private void set(Hologram next){
        data=next;view.layer=data.layer();
        if(!data.whole())view.mode=SLICE;
        if(page*7>=data.bills().size())page=0;
        MultiblockPreviewRenderer.select(data,view.mode,view.focus);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){left=(width-W)/2;top=(height-H)/2;}
    private void change(int version,int tier,Facing face,int ly,boolean all,boolean confirm){
        PacketDistributor.sendToServer(new Request(data.session(),version,tier,face,ly,all,confirm));
        if(confirm)onClose();
    }
    private void layer(int delta){
        var levels=data.design().layers(data.tiers());
        int target=levels.get(Math.floorMod(levels.indexOf(data.layer())+delta,levels.size()));
        change(data.version(),data.tiers(),data.facing(),target,data.whole(),false);
    }
    private void button(GuiGraphics g,int x,int y,int w,Component title,int color,int mx,int my,Runnable command){
        Hit region=new Hit(x,y,w,15,command);
        g.fill(x,y,x+w,y+15,region.holds(mx,my)?0xff29546a:0xff1a394c);
        g.fill(x,y+14,x+w,y+15,color);
        text(g,title,x+3,y+3,w-6,color);
        hit.add(region);
    }
    @Override public boolean mouseClicked(double mx,double my,int key){
        if(key==0)for(Hit area:hit)if(area.holds(mx-left,my-top)){area.action.run();return true;}
        return super.mouseClicked(mx,my,key);
    }
    @Override public boolean mouseDragged(double mx,double my,int key,double dx,double dy){
        if(key==0&&mx-left<169){view.rotate(dx,dy);return true;}
        return false;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(mx-left<169)view.zoom(dy);
        else page=Math.floorMod(page+(dy<0?1:-1),Math.max(1,Math.ceilDiv(data.bills().size(),7)));
        return true;
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float dt){
        int mx=mouseX-left,my=mouseY-top;hit.clear();
        var bp=data.design();int tiers=data.tiers(),version=data.version(),ly=data.layer();
        boolean whole=data.whole();Facing face=data.facing();
        g.fill(0,0,width,height,0x95071420);
        g.pose().pushPose();g.pose().translate(left,top,0);
        g.fill(0,0,W,H,0xff0c1b29);g.renderOutline(0,0,W,H,0xff51798c);
        g.fill(6,6,9,17,AMBER);
        text(g,name(bp.controllerId()),13,7,115,INK);
        text(g,translatable("build.sencly.spec",version,bp.dimensions(tiers),tiers,bp.maxTiers()),132,7,172,BLUE);
        g.fill(7,24,163,143,0xff122d3d);
        for(int i=11;i<163;i+=12)g.fill(i,24,i+1,143,0xff183747);
        for(int i=27;i<143;i+=12)g.fill(7,i,163,i+1,0xff183747);
        view.draw(g,bp.slotsForTiers(tiers),7,25,156,117,mx,my);
        var hovered=view.hovered;
        text(g,hovered==null?translatable("build.sencly.drag"):name(hovered.preferredBlockId()),7,146,156,hovered==null?BLUE:color(hovered.role()));
        button(g,7,158,40,translatable("build.sencly.view_"+view.mode),BLUE,mx,my,()->{
            view.mode=(view.mode+1)%4;MultiblockPreviewRenderer.select(data,view.mode,view.focus);
        });
        button(g,49,158,16,Component.literal("◀"),BLUE,mx,my,()->layer(-1));
        button(g,67,158,34,translatable("build.sencly.level",ly+2),INK,mx,my,()->layer(1));
        button(g,103,158,16,Component.literal("▶"),BLUE,mx,my,()->layer(1));
        button(g,121,158,42,translatable("direction.sencly."+face.name().toLowerCase(Locale.ROOT)),AMBER,mx,my,()->{
            Facing next=switch(face){case NORTH->Facing.EAST;case EAST->Facing.SOUTH;case SOUTH->Facing.WEST;case WEST->Facing.NORTH;};
            change(version,tiers,next,ly,whole,false);
        });
        button(g,7,176,51,translatable("build.sencly.tier",tiers),BLUE,mx,my,
            ()->change(version,tiers%bp.maxTiers()+1,face,ly,true,false));
        button(g,60,176,51,translatable(whole?"build.sencly.all":"build.sencly.single"),GREEN,mx,my,
            ()->change(version,tiers,face,ly,!whole,false));
        button(g,113,176,50,translatable(version==1?"build.sencly.rebuild":"build.sencly.history"),BLUE,mx,my,
            ()->change(version==1?2:1,1,face,-1,true,false));
        int pages=Math.max(1,Math.ceilDiv(data.bills().size(),7));
        text(g,translatable("build.sencly.stock",data.crates()),170,25,97,BLUE);
        button(g,269,21,36,Component.literal((page+1)+" / "+pages),INK,mx,my,()->page=(page+1)%pages);
        for(int i=0;i<7;i++){
            int index=page*7+i;if(index>=data.bills().size())break;
            var b=data.bills().get(index);int y=39+i*18;
            Hit row=new Hit(169,y,136,17,()->{
                view.focus=b.id().equals(view.focus)?"":b.id();
                MultiblockPreviewRenderer.select(data,view.mode,view.focus);
            });hit.add(row);
            g.fill(169,y,305,y+17,view.focus.equals(b.id())||row.holds(mx,my)?0xff264659:0xff112839);
            g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(b.id()))),170,y);
            text(g,name(b.id()),188,y+4,64,INK);
            String number=b.giveBack()>0?"+"+b.giveBack():b.need()+" / "+b.available();
            text(g,Component.literal(number),254,y+4,49,b.need()>b.available()?AMBER:GREEN);
        }
        String fault=data.fault();
        Component message=fault.isEmpty()?translatable(data.canBuild()?"build.sencly.ready":"build.sencly.done"):
            translatable("build.sencly."+fault,translatable("research.sencly."+data.gate()));
        text(g,message,169,169,135,fault.isEmpty()?GREEN:AMBER);
        var problem=data.ghosts().stream().filter(gh->gh.state().blocked()).findFirst().orElse(null);
        if(problem!=null)text(g,translatable("build.sencly.point",
            translatable("build.sencly."+problem.state().name().toLowerCase(Locale.ROOT)),problem.pos().toShortString()),169,182,136,AMBER);
        else text(g,translatable("build.sencly.keys"),169,182,136,BLUE);
        button(g,7,198,70,translatable("build.sencly.preview"),BLUE,mx,my,this::onClose);
        button(g,79,198,63,translatable("build.sencly.off"),BLUE,mx,my,()->{MultiblockNet.clearPreview();onClose();});
        button(g,144,198,68,translatable("build.sencly.refresh"),INK,mx,my,()->change(version,tiers,face,ly,whole,false));
        button(g,214,198,91,translatable(data.canBuild()?"build.sencly.confirm":"build.sencly.hold"),
            data.canBuild()?GREEN:0xff91aab4,mx,my,()->{if(data.canBuild())change(version,tiers,face,ly,whole,true);});
        g.pose().popPose();
    }
}
