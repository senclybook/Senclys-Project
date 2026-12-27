package plan.sencly.multiblock;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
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
    private int partsToAdd;
    private List<Slot> shown=List.of();
    private List<Bill> additions=List.of();
    private List<Bill> bills(){return view.mode==DELTA?additions:data.bills();}
    private Ghost problem;
    private String dimensions;
    private final Map<String,Slot> interchangeable=new LinkedHashMap<>();
    private final Set<String> pinned=new HashSet<>();
    private final List<Component> hoverLines=new ArrayList<>();
    private long sent,dismantleArmed;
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
        boolean switched=data==null||data.tiers()!=next.tiers()||data.baseTier()!=next.baseTier()
            ||!data.origin().equals(next.origin())||!data.blueprint().equals(next.blueprint());
        if(switched){page=0;view.focus="";dismantleArmed=0;}
        data=next;view.layer=data.layer();sent=0;
        var bp=data.design();
        dimensions=bp.dimensions(data.tiers());
        var at=MultiblockHost.toPos(data.origin());
        var drawn=new ArrayList<Slot>();
        var order=new HashMap<BlockPos,Ghost>();
        problem=null;
        for(var row:data.ghosts()){
            order.put(row.pos(),row);
            if(row.state()!=BuildPlanner.State.PRESENT&&(problem==null||
                    PreviewRules.priority(row.state())<PreviewRules.priority(problem.state())))problem=row;
        }
        var missing=new HashSet<Pos>();
        var delta=new HashSet<Pos>();
        var materials=new HashSet<String>();
        partsToAdd=0;
        view.fault=null;
        interchangeable.clear();pinned.clear();
        for(var slot:bp.slotsForTiers(data.tiers())){
            Ghost ghost=order.get(MultiblockHost.toBlockPos(slot.place(at,data.facing())));
            if(ghost!=null&&ghost.state()!=BuildPlanner.State.PRESENT){
                missing.add(slot.local());
                if(PreviewRules.delta(bp,data.baseTier(),data.tiers(),slot,ghost.state())){
                    delta.add(slot.local());
                    if(slot.material()){materials.add(ghost.expected());partsToAdd++;}
                }
                if(ghost==problem)view.fault=slot.local();
            }
            String exact=data.choices().pinned(slot);
            String wanted=ghost!=null?ghost.expected():exact!=null?exact:slot.preferredBlockId();
            drawn.add(SitePalette.variant(slot,wanted));
            if(next.version()==MultiblockBlueprint.VERSION&&slot.material()&&slot.options().size()>1){
                interchangeable.putIfAbsent(wanted,slot);
                if(exact!=null)pinned.add(wanted);
            }
        }
        shown=List.copyOf(drawn);
        view.survey(missing,delta);
        additions=data.bills().stream().filter(b->materials.contains(b.id())).toList();
        if(!data.whole())view.mode=SLICE;
        else if(data.delta()&&switched)view.mode=DELTA;
        else if(!data.delta()&&view.mode==DELTA)view.mode=WHOLE;
        if(!view.focus.isEmpty()&&bills().stream().noneMatch(b->b.id().equals(view.focus)))view.focus="";
        if(page*7>=bills().size())page=0;
        MultiblockPreviewRenderer.select(data,view.mode,view.focus);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){left=(width-W)/2;top=(height-H)/2;}
    private void change(int version,int tier,Facing face,int ly,boolean all,boolean confirm){
        change(version,tier,face,ly,all,confirm,version==data.version()?data.choices():SitePalette.AUTO);
    }
    private void change(int version,int tier,Facing face,int ly,boolean all,boolean confirm,SitePalette choices){
        long now=net.minecraft.Util.getMillis();
        if(sent!=0&&now-sent<800)return;
        sent=now;
        PacketDistributor.sendToServer(new Request(data.session(),version,tier,face,ly,all,confirm,choices));
        if(confirm)onClose();
    }
    private void useDrawing(){
        var d=saved(data.design());
        if(d==null)return;
        view.mode=d.mode();view.zoom=d.zoom();view.yaw=d.yaw();view.pitch=d.pitch();view.focus=d.focus();
        change(MultiblockBlueprint.VERSION,d.tiers(),data.facing(),d.layer(),true,false,d.choices());
    }
    private void swap(String id){
        var slot=interchangeable.get(id);
        if(slot==null)return;
        var choices=data.choices();
        // When the generic hatch serves both directions, rotate both rows together.
        for(var base:data.design().slotsForTiers(data.tiers())){
            if(!base.material()||base.options().size()<2)continue;
            String pin=data.choices().pinned(base);
            if(!base.options().contains(id)||pin!=null&&!pin.equals(id))continue;
            if(!id.equals("sencly:item_hatch")&&base.role()!=slot.role())continue;
            choices=hasShiftDown()?choices.choose(base,null):choices.cycle(base,id);
        }
        view.focus="";
        change(data.version(),data.tiers(),data.facing(),data.layer(),data.whole(),false,choices);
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
        if(key==1&&mx-left>=169&&mx-left<305&&my-top>=39&&my-top<165){
            int i=page*7+((int)my-top-39)/18;
            if(i<bills().size()){swap(bills().get(i).id());return true;}
        }
        if(key==0)for(Hit area:hit)if(area.holds(mx-left,my-top)){area.action.run();return true;}
        return super.mouseClicked(mx,my,key);
    }
    @Override public boolean mouseDragged(double mx,double my,int key,double dx,double dy){
        if(key==0&&mx-left<169){view.rotate(dx,dy);return true;}
        return false;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(mx-left<169)view.zoom(dy);
        else page=Math.floorMod(page+(dy<0?1:-1),Math.max(1,Math.ceilDiv(bills().size(),7)));
        return true;
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float dt){
        int mx=mouseX-left,my=mouseY-top;hit.clear();hoverLines.clear();
        var bp=data.design();int tiers=data.tiers(),version=data.version(),ly=data.layer();
        boolean whole=data.whole();Facing face=data.facing();
        g.fill(0,0,width,height,0x95071420);
        g.pose().pushPose();g.pose().translate(left,top,0);
        g.fill(0,0,W,H,0xff0c1b29);g.renderOutline(0,0,W,H,0xff51798c);
        g.fill(6,6,9,17,AMBER);
        text(g,name(bp.controllerId()),13,7,115,INK);
        text(g,data.delta()?translatable("multiblock.sencly.tier.delta_spec",data.baseTier(),tiers,dimensions):
            translatable("build.sencly.spec",version,dimensions,tiers,bp.maxTiers()),132,7,172,BLUE);
        g.fill(7,24,163,143,0xff122d3d);
        for(int i=11;i<163;i+=12)g.fill(i,24,i+1,143,0xff183747);
        for(int i=27;i<143;i+=12)g.fill(7,i,163,i+1,0xff183747);
        view.draw(g,shown,7,25,156,117,mx,my);
        var hovered=view.hovered;
        text(g,hovered==null?translatable("build.sencly.drag"):name(hovered.preferredBlockId()),7,146,156,hovered==null?BLUE:color(hovered.role()));
        button(g,7,158,40,translatable(view.mode==DELTA?"multiblock.sencly.tier.delta":"build.sencly.view_"+view.mode),view.mode==DELTA?GREEN:BLUE,mx,my,()->{
            view.mode=(view.mode+1)%(data.delta()?5:4);
            if(data.delta()){page=0;view.focus="";}
            MultiblockPreviewRenderer.select(data,view.mode,view.focus);
        });
        if(data.delta()&&mx>=7&&mx<47&&my>=158&&my<173)hoverLines.add(translatable("multiblock.sencly.tier.delta_help"));
        button(g,49,158,16,Component.literal("◀"),BLUE,mx,my,()->layer(-1));
        button(g,67,158,34,translatable("build.sencly.level",ly+2),INK,mx,my,()->layer(1));
        button(g,103,158,16,Component.literal("▶"),BLUE,mx,my,()->layer(1));
        button(g,121,158,42,translatable("direction.sencly."+face.name().toLowerCase(Locale.ROOT)),AMBER,mx,my,()->{
            Facing next=switch(face){case NORTH->Facing.EAST;case EAST->Facing.SOUTH;case SOUTH->Facing.WEST;case WEST->Facing.NORTH;};
            change(version,tiers,next,ly,whole,false);
        });
        button(g,7,176,51,bp==MultiblockBlueprint.ARTIFICIAL_STAR?translatable("megastructure.sencly.sockets"):translatable("build.sencly.tier",tiers),BLUE,mx,my,
            ()->change(version,tiers%bp.maxTiers()+1,face,ly,true,false));
        if(mx>=7&&mx<58&&my>=176&&my<191||mx>=7&&mx<305&&my>=5&&my<20)tierHelp(bp,tiers);
        if(data.delta()){
            button(g,60,176,51,translatable(view.mode==DELTA?"multiblock.sencly.tier.full":"multiblock.sencly.tier.only"),GREEN,mx,my,()->{
                view.mode=view.mode==DELTA?WHOLE:DELTA;view.focus="";page=0;
                MultiblockPreviewRenderer.select(data,view.mode,view.focus);
            });
        }else button(g,60,176,51,translatable(whole?"build.sencly.all":"build.sencly.single"),GREEN,mx,my,
            ()->change(version,tiers,face,ly,!whole,false));
        var drawing=saved(bp);
        if(data.history()){
            button(g,113,176,50,translatable(version==1?"build.sencly.rebuild":"build.sencly.history"),BLUE,mx,my,
                ()->change(version==1?2:1,1,face,-1,true,false));
        }else if(drawing!=null){
            button(g,113,176,50,translatable("build.sencly.apply"),AMBER,mx,my,this::useDrawing);
            if(mx>=113&&mx<163&&my>=176&&my<191)hoverLines.add(translatable("build.sencly.drawing",drawing.tiers()));
        }else{
            button(g,113,176,50,translatable("build.sencly.auto"),BLUE,mx,my,
                ()->change(version,tiers,face,ly,whole,false,SitePalette.AUTO));
            if(mx>=113&&mx<163&&my>=176&&my<191)hoverLines.add(translatable("build.sencly.pin_help"));
        }
        var bill=bills();
        int pages=Math.max(1,Math.ceilDiv(bill.size(),7));
        text(g,translatable("build.sencly.stock",data.crates()),170,25,97,BLUE);
        button(g,269,21,36,Component.literal((page+1)+" / "+pages),INK,mx,my,()->page=(page+1)%pages);
        for(int i=0;i<7;i++){
            int index=page*7+i;if(index>=bill.size())break;
            var b=bill.get(index);int y=39+i*18;
            Hit row=new Hit(169,y,136,17,()->{
                view.focus=b.id().equals(view.focus)?"":b.id();
                MultiblockPreviewRenderer.select(data,view.mode,view.focus);
            });hit.add(row);
            g.fill(169,y,305,y+17,view.focus.equals(b.id())||row.holds(mx,my)?0xff264659:0xff112839);
            g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(b.id()))),170,y);
            boolean flexible=interchangeable.containsKey(b.id());
            text(g,name(b.id()),188,y+4,flexible?56:64,INK);
            if(flexible)text(g,Component.literal(pinned.contains(b.id())?"◆":"↔"),245,y+4,8,pinned.contains(b.id())?AMBER:BLUE);
            if(row.holds(mx,my)){
                hoverLines.add(name(b.id()));
                hoverLines.add(translatable("build.sencly.bill",b.need(),b.available(),Math.max(0,b.need()-b.available())));
                if(b.giveBack()>0)hoverLines.add(translatable("build.sencly.refund",b.giveBack()));
                if(flexible){
                    hoverLines.add(translatable(pinned.contains(b.id())?"build.sencly.fixed":"build.sencly.not_fixed"));
                    hoverLines.add(translatable("build.sencly.swap"));
                }
            }
            String number=b.giveBack()>0?"+"+b.giveBack():b.need()+" / "+b.available();
            text(g,Component.literal(number),254,y+4,49,b.need()>b.available()?AMBER:GREEN);
        }
        String fault=data.fault();
        Component message=fault.isEmpty()?translatable(data.canBuild()?"build.sencly.ready":"build.sencly.done"):
            translatable("build.sencly."+fault,translatable("research.sencly."+data.gate()));
        text(g,message,169,169,135,fault.isEmpty()?GREEN:AMBER);
        if(data.delta()&&data.canBuild())text(g,translatable("multiblock.sencly.tier.kept",partsToAdd),169,182,136,BLUE);
        else if(problem!=null)text(g,translatable("build.sencly.point",
            translatable(PreviewRules.hint(problem.role(),problem.state())),problem.pos().toShortString()),169,182,136,AMBER);
        else text(g,translatable("build.sencly.keys"),169,182,136,BLUE);
        if(problem!=null&&mx>=169&&mx<305&&my>=168&&my<194){
            hoverLines.add(translatable("build.sencly.point",translatable(PreviewRules.hint(problem.role(),problem.state())),problem.pos().toShortString()));
            hoverLines.add(translatable("build.sencly.hint",translatable("build.sencly."+problem.state().name().toLowerCase(Locale.ROOT)),
                name(problem.role()==Role.AIR?problem.old():problem.expected())));
        }
        button(g,7,198,54,translatable("build.sencly.preview"),BLUE,mx,my,this::onClose);
        button(g,63,198,46,translatable("build.sencly.off"),BLUE,mx,my,()->{MultiblockNet.clearPreview();onClose();});
        button(g,111,198,48,translatable("build.sencly.refresh"),INK,mx,my,()->change(version,tiers,face,ly,whole,false));
        boolean armed=dismantleArmed!=0&&net.minecraft.Util.getMillis()-dismantleArmed<3000;
        if(data.delta()){
            button(g,161,198,58,translatable("multiblock.sencly.tier.back"),INK,mx,my,
                ()->change(version,data.baseTier(),face,ly,true,false,SitePalette.AUTO));
        }else if(data.canDismantle()){
            button(g,161,198,58,translatable(armed?"build.sencly.dismantle_yes":"build.sencly.dismantle"),
                armed?0xffff7d68:AMBER,mx,my,()->{
                    long now=net.minecraft.Util.getMillis();
                    if(dismantleArmed!=0&&now-dismantleArmed<3000){
                        dismantleArmed=0;
                        PacketDistributor.sendToServer(new Request(data.session(),version,tiers,face,ly,whole,false,data.choices(),true));
                        onClose();
                    }else{
                        dismantleArmed=now;
                    }
                });
        }
        button(g,221,198,84,translatable(!data.canBuild()?"build.sencly.hold":data.delta()?"multiblock.sencly.tier.confirm":"build.sencly.confirm"),
            data.canBuild()?GREEN:0xff91aab4,mx,my,()->{if(data.canBuild())change(version,tiers,face,ly,whole,true);});
        g.pose().popPose();
        if(!hoverLines.isEmpty())g.renderComponentTooltip(font,hoverLines,mouseX,mouseY);
    }

    private void tierHelp(MultiblockBlueprint bp,int tier){
        if(bp.version()!=MultiblockBlueprint.VERSION)return;
        String key="multiblock.sencly.tier.";
        switch(bp.path()){
            case "chemical_tower","induction_furnace","lithography_array","orbital_line" -> {
                hoverLines.add(translatable(key+bp.path()));
                hoverLines.add(translatable(key+"work",TierBenefits.lanes(tier),TierBenefits.saving(tier)));
            }
            case "interstellar_tower" -> {
                hoverLines.add(translatable(key+"interstellar_tower"));
                hoverLines.add(translatable("megastructure.sencly.freight",tier,TierBenefits.saving(tier)));
                hoverLines.add(translatable("megastructure.sencly.freight_slots"));
                sockets(TierBenefits.FREIGHT_SOCKETS,Role.WORK_CELL);
            }
            case "artificial_star" -> {
                hoverLines.add(translatable("megastructure.sencly.star_slots"));
                hoverLines.add(translatable("megastructure.sencly.star_gain"));
                sockets(StarCooling.SOCKETS,Role.CHILLER);
            }
        }
    }

    private void sockets(List<Pos> slots,Role module){
        var world=Minecraft.getInstance().level;
        if(world==null)return;
        var origin=MultiblockHost.toPos(data.origin());
        for(var slot:slots){
            var p=MultiblockHost.toBlockPos(data.facing().toWorld(origin,slot.x(),slot.y(),slot.z()));
            String state=!world.hasChunkAt(p)?"unloaded":world.getBlockState(p).is(
                BuiltInRegistries.BLOCK.get(ResourceLocation.parse(module.material)))?"fitted":"empty";
            hoverLines.add(translatable("megastructure.sencly.socket_"+state,p.toShortString()));
        }
    }
}
