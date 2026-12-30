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
import plan.sencly.ControlDeck;
import plan.sencly.TeamTechScreen;
import static plan.sencly.ControlDeck.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.multiblock.MultiblockNet.*;
import static plan.sencly.multiblock.AssemblyView.*;
import static net.minecraft.network.chat.Component.translatable;

/** No client-side inventory reservations. Every option refreshes the server quote. */
final class SiteScreen extends Screen {
    private static final int W=312,H=221;
    private Hologram data;
    private final AssemblyView view=new AssemblyView();
    private final long openedAt=net.minecraft.Util.getMillis();
    private int left,top,page;
    private int partsToAdd,totalParts,builtParts;
    private boolean showTowers;
    private long surveyTick = Long.MIN_VALUE;
    private List<LandmarkModules.Survey> socketStates = List.of();
    private List<Slot> shown=List.of();
    private List<Bill> additions=List.of();
    private List<Bill> bills(){return view.mode==DELTA?additions:data.bills();}
    private Ghost problem;
    private String dimensions;
    private final Map<String,Slot> interchangeable=new LinkedHashMap<>();
    private final Set<String> pinned=new HashSet<>();
    private final List<Component> hoverLines=new ArrayList<>();
    private long sent,dismantleArmed;
    private record Hit(int x,int y,int w,int h,boolean enabled,Runnable action){
        boolean holds(double u,double v){return inside(u,v,x,y,w,h);}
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
        surveyTick = Long.MIN_VALUE;
        if(switched){showTowers=false;page=0;view.focus="";dismantleArmed=0;}
        data=next;view.layer=data.layer();sent=0;
        var bp=data.design();
        dimensions=bp.dimensions(data.tiers());
        var at=MultiblockHost.toPos(data.origin());
        var drawn=new ArrayList<Slot>();
        var order=new HashMap<BlockPos,Ghost>();
        problem=null;
        totalParts=0;builtParts=0;
        for(var row:data.ghosts()){
            order.put(row.pos(),row);
            if(row.role()!=Role.CONTROLLER&&row.role()!=Role.AIR){
                totalParts++;
                if(row.state()==BuildPlanner.State.PRESENT)builtParts++;
            }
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
        ControlDeck.click(data.origin());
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
        showTowers=false;
        var levels=data.design().layers(data.tiers());
        int target=levels.get(Math.floorMod(levels.indexOf(data.layer())+delta,levels.size()));
        change(data.version(),data.tiers(),data.facing(),target,data.whole(),false);
    }
    private void button(GuiGraphics g,int x,int y,int w,Component title,int color,int mx,int my,Runnable command){
        Hit region=new Hit(x,y,w,15,color!=FAINT,command);
        ControlDeck.button(g,x,y,w,15,title,color,region.holds(mx,my),region.enabled());
        hit.add(region);
    }
    @Override public boolean mouseClicked(double mx,double my,int key){
        if(key==1&&mx-left>=169&&mx-left<305&&my-top>=39&&my-top<165){
            int i=page*7+((int)my-top-39)/18;
            if(i<bills().size()){swap(bills().get(i).id());return true;}
        }
        if(key==0)for(Hit area:hit)if(area.holds(mx-left,my-top)){
            if(area.enabled())ControlDeck.click(data.origin());
            area.action.run();
            return true;
        }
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
        hit.clear();hoverLines.clear();
        g.fill(0,0,width,height,VEIL);
        try(var panel=enterHolo(g,mouseX,mouseY,openedAt,300)){
            g.pose().translate(left,top,0);
            drawDeck(g,mouseX-left,mouseY-top);
        }
        if(!hoverLines.isEmpty())g.renderComponentTooltip(font,hoverLines,mouseX,mouseY);
    }
    private void drawDeck(GuiGraphics g,int mx,int my){
        var bp=data.design();int tiers=data.tiers(),version=data.version(),ly=data.layer();
        boolean whole=data.whole();Facing face=data.facing();
        int headerAccent=data.delta()?AERO_ORANGE:AERO_CYAN;
        int pct=totalParts==0?100:(int)Math.clamp(builtParts*100L/totalParts,0,100);
        holoFrame(g,0,0,W,H,headerAccent);
        text(g,name(bp.controllerId()),15,6,113,ICE);
        var spec=data.delta()?translatable("multiblock.sencly.tier.delta_spec",data.baseTier(),tiers,dimensions):
            translatable("build.sencly.spec",version,dimensions,tiers,bp.maxTiers());
        badge(g,132,4,134,spec,headerAccent);
        rateBadge(g,268,4,37,pct+"%",pct>=100?TEAL:headerAccent);
        if(inside(mx,my,268,4,37,13))hoverLines.add(Component.literal(builtParts+" / "+totalParts+" ("+pct+"%)"));
        // Dark-titanium 3D hologram projection chamber with blueprint grid & precision aerospace corner reticles
        TeamTechScreen.aeroSurface(g,6,23,158,120,false);
        g.fillGradient(7,24,163,142,0xf4070e18,0xf40c1929);
        // Subtle orthographic blueprint grid behind the 3D isometric preview
        for(int gx=22;gx<162;gx+=16)g.fill(gx,25,gx+1,135,0x163ce6f2);
        for(int gy=36;gy<135;gy+=16)g.fill(8,gy,162,gy+1,0x163ce6f2);
        for(int gx=14;gx<162;gx+=16)for(int gy=28;gy<135;gy+=16)g.fill(gx,gy,gx+1,gy+1,0x2e3ce6f2);
        // Center alignment crosshair & gentle holographic scan sweep
        g.fill(85,26,86,134,0x1a3ce6f2);
        g.fill(9,80,161,81,0x1af28524);
        int scanY=26+(int)((net.minecraft.Util.getMillis()/38L)%108);
        g.fill(8,scanY,162,scanY+1,0x143ce6f2);
        // 4 corner reticles
        g.fill(7,24,14,25,AERO_ORANGE);g.fill(7,24,8,31,AERO_ORANGE);
        g.fill(156,24,163,25,AERO_CYAN);g.fill(162,24,163,31,AERO_CYAN);
        g.fill(7,141,14,142,AERO_CYAN);g.fill(7,135,8,142,AERO_CYAN);
        g.fill(156,141,163,142,AERO_ORANGE);g.fill(162,135,163,142,AERO_ORANGE);
        var towers=LandmarkModules.sockets(bp);
        if(!towers.isEmpty())surveyTowers(towers);
        if(showTowers && !towers.isEmpty()){
            view.hovered=null;
            drawTowers(g,towers,mx,my);
        }else{
            view.draw(g,shown,7,25,156,110,mx,my);
            float openT=holoProgress(openedAt,300);
            if(openT<0.992f){
                int shutter=Math.max(0,Math.round(55f*(1f-openT)));
                if(shutter>0){
                    g.fill(7,25,163,25+shutter,0xee070f1a);
                    g.fill(7,135-shutter,163,135,0xee070f1a);
                    g.fill(7,25+shutter,163,26+shutter,AERO_CYAN);
                    g.fill(7,134-shutter,163,135-shutter,AERO_CYAN);
                }
            }
        }
        // Animated progress flowBar for structure completion %
        flowBar(g,8,136,154,5,builtParts,Math.max(1,totalParts),pct>=100?TEAL:data.canBuild()?AERO_CYAN:AERO_ORANGE,pct<100||data.canBuild());
        if(inside(mx,my,8,135,154,7))hoverLines.add(Component.literal(builtParts+" / "+totalParts+" ("+pct+"%)"));
        var hovered=view.hovered;
        boolean star=bp.path().equals("artificial_star"),hub=bp.path().equals("interstellar_tower");
        if(hovered!=null)text(g,name(hovered.preferredBlockId()),7,146,156,ICE);
        else if(!towers.isEmpty()){
            long count=socketStates.stream().filter(LandmarkModules.Survey::complete).count();
            int ink=count==towers.size()?TEAL:BLUE;
            card(g,7,144,156,13,ink);
            statusLed(g,11,148,ink,count==towers.size());
            text(g,translatable("megahub.sencly.summary",count,towers.size()),19,146,141,ink);
            hit.add(new Hit(7,144,156,13,true,()->showTowers=!showTowers));
            if(inside(mx,my,7,144,156,13))tierHelp(bp,tiers);
        }else if((star||hub)&&version==MultiblockBlueprint.VERSION){
            var slots=star?StarCooling.SOCKETS:TierBenefits.FREIGHT_SOCKETS;
            int count=sockets(slots,star?Role.CHILLER:Role.WORK_CELL,false);
            int ink=count<0?FAINT:count==slots.size()?TEAL:BLUE;
            card(g,7,144,156,13,ink);
            statusLed(g,11,148,ink,count==slots.size());
            text(g,translatable(star?"megastructure.sencly.cooling":"megastructure.sencly.parallel",
                count<0?"?":count,slots.size()),19,146,140,ink);
            if(inside(mx,my,7,144,156,13)){
                tierHelp(bp,tiers);
                hoverLines.add(translatable("build.sencly.drag"));
            }
        }else text(g,translatable("build.sencly.drag"),7,146,156,FAINT);
        button(g,7,158,40,translatable(view.mode==DELTA?"multiblock.sencly.tier.delta":"build.sencly.view_"+view.mode),view.mode==DELTA?TEAL:BLUE,mx,my,()->{
            showTowers=false;
            view.mode=(view.mode+1)%(data.delta()?5:4);
            if(data.delta()){page=0;view.focus="";}
            MultiblockPreviewRenderer.select(data,view.mode,view.focus);
        });
        if(data.delta()&&mx>=7&&mx<47&&my>=158&&my<173)hoverLines.add(translatable("multiblock.sencly.tier.delta_help"));
        button(g,49,158,16,Component.literal("◀"),BLUE,mx,my,()->layer(-1));
        button(g,67,158,34,translatable("build.sencly.level",ly+2),ICE,mx,my,()->layer(1));
        button(g,103,158,16,Component.literal("▶"),BLUE,mx,my,()->layer(1));
        button(g,121,158,42,translatable("direction.sencly."+face.name().toLowerCase(Locale.ROOT)),AMBER,mx,my,()->{
            Facing next=switch(face){case NORTH->Facing.EAST;case EAST->Facing.SOUTH;case SOUTH->Facing.WEST;case WEST->Facing.NORTH;};
            change(version,tiers,next,ly,whole,false);
        });
        if(!towers.isEmpty())button(g,7,176,51,translatable("megahub.sencly."+(showTowers?"body":"modules")),
            showTowers?TEAL:BLUE,mx,my,()->showTowers=!showTowers);
        else button(g,7,176,51,bp==MultiblockBlueprint.ARTIFICIAL_STAR?translatable("megastructure.sencly.sockets"):translatable("build.sencly.tier",tiers),BLUE,mx,my,
            ()->change(version,tiers%bp.maxTiers()+1,face,ly,true,false));
        if(mx>=7&&mx<58&&my>=176&&my<191||mx>=7&&mx<305&&my>=5&&my<20)tierHelp(bp,tiers);
        if(data.delta()){
            button(g,60,176,51,translatable(view.mode==DELTA?"multiblock.sencly.tier.full":"multiblock.sencly.tier.only"),TEAL,mx,my,()->{
                view.mode=view.mode==DELTA?WHOLE:DELTA;view.focus="";page=0;
                MultiblockPreviewRenderer.select(data,view.mode,view.focus);
            });
        }else button(g,60,176,51,translatable(whole?"build.sencly.all":"build.sencly.single"),TEAL,mx,my,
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
        section(g,169,25,98,translatable("build.sencly.stock",data.crates()));
        button(g,269,21,36,Component.literal((page+1)+" / "+pages),ICE,mx,my,()->page=(page+1)%pages);
        boolean shortOnParts=bill.stream().anyMatch(b->b.need()>b.available());
        TeamTechScreen.aeroSurface(g,167,38,139,127,false);
        g.fill(168,39,305,40,shortOnParts?TeamTechScreen.AERO_ORANGE:TeamTechScreen.AERO_CYAN);
        if(bill.isEmpty())center(g,translatable("build.sencly.done"),173,94,126,TeamTechScreen.AERO_CYAN);
        for(int i=0;i<7;i++){
            int index=page*7+i;if(index>=bill.size())break;
            var b=bill.get(index);int y=39+i*18;
            Hit row=new Hit(169,y,136,17,true,()->{
                showTowers=false;
                view.focus=b.id().equals(view.focus)?"":b.id();
                MultiblockPreviewRenderer.select(data,view.mode,view.focus);
            });hit.add(row);
            boolean selected=view.focus.equals(b.id());
            boolean hoveredRow=row.holds(mx,my);
            float rowGlow=glow(g,169,y,136,17,hoveredRow);
            int baseBg=(i&1)==0?TeamTechScreen.AERO_PANEL:TeamTechScreen.AERO_SLATE;
            int rowBg=selected?0xf41a2d42:net.minecraft.util.FastColor.ARGB32.lerp(rowGlow,baseBg,0xf41d3147);
            g.fill(169,y,305,y+17,rowBg);
            if(selected||rowGlow>0.04f){
                int outline=selected?AERO_CYAN:net.minecraft.util.FastColor.ARGB32.lerp(rowGlow,AERO_STEEL,AERO_CYAN);
                g.renderOutline(169,y,136,17,outline);
            }
            if(selected)g.fill(169,y,171,y+17,AERO_CYAN);
            else if(b.need()>b.available())g.fill(169,y+1,171,y+16,AERO_ORANGE);
            else if(rowGlow>0.05f)g.fill(169,y+2,171,y+15,TEAL);
            g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(b.id()))),170,y);
            boolean flexible=interchangeable.containsKey(b.id());
            text(g,name(b.id()),188,y+4,flexible?54:63,ICE);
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
            text(g,Component.literal(number),254,y+4,49,b.need()>b.available()?AMBER:TEAL);
        }
        String fault=data.fault();
        Component message=fault.isEmpty()?translatable(data.canBuild()?"build.sencly.ready":"build.sencly.done"):
            fault.equals("locked")?translatable("build.sencly.locked",translatable("research.sencly."+data.gate())):
            translatable("build.sencly."+fault);
        int status=fault.isEmpty()?AERO_CYAN:fault.equals("blocked")?AERO_ORANGE:ROSE;
        boolean pulsingStatus=!fault.isEmpty()||data.canBuild();
        TeamTechScreen.aeroPill(g,167,167,139,28,status);
        statusLed(g,172,172,status,pulsingStatus);
        text(g,message,181,170,121,status);
        if(data.delta()&&data.canBuild())text(g,translatable("multiblock.sencly.tier.kept",partsToAdd),173,182,129,BLUE);
        else if(problem!=null)text(g,translatable("build.sencly.point",
            translatable(PreviewRules.hint(problem.role(),problem.state())),problem.pos().toShortString()),173,182,129,AMBER);
        else if(fault.equals("blocked"))text(g,translatable(shortOnParts?"megastructure.sencly.restock":"megastructure.sencly.recheck"),173,182,129,FAINT);
        else text(g,translatable("build.sencly.keys"),173,182,129,FAINT);
        if(inside(mx,my,169,168,136,26)&&font.width(message)>129)hoverLines.add(message);
        if(problem!=null&&mx>=169&&mx<305&&my>=168&&my<194){
            hoverLines.add(translatable("build.sencly.point",translatable(PreviewRules.hint(problem.role(),problem.state())),problem.pos().toShortString()));
            hoverLines.add(translatable("build.sencly.hint",translatable("build.sencly."+problem.state().name().toLowerCase(Locale.ROOT)),
                name(problem.role()==Role.AIR?problem.old():problem.expected())));
        }
        g.fill(6,196,W-6,197,TeamTechScreen.AERO_STEEL);
        g.fill(6,196,68,197,TeamTechScreen.AERO_ORANGE);
        button(g,7,198,54,translatable("build.sencly.preview"),BLUE,mx,my,this::onClose);
        button(g,63,198,46,translatable("build.sencly.off"),BLUE,mx,my,()->{MultiblockNet.clearPreview();onClose();});
        button(g,111,198,48,translatable("build.sencly.refresh"),ICE,mx,my,()->change(version,tiers,face,ly,whole,false));
        boolean armed=dismantleArmed!=0&&net.minecraft.Util.getMillis()-dismantleArmed<3000;
        if(data.delta()){
            button(g,161,198,58,translatable("multiblock.sencly.tier.back"),ICE,mx,my,
                ()->change(version,data.baseTier(),face,ly,true,false,SitePalette.AUTO));
        }else if(data.canDismantle()){
            button(g,161,198,58,translatable(armed?"build.sencly.dismantle_yes":"build.sencly.dismantle"),
                armed?ROSE:AMBER,mx,my,()->{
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
            data.canBuild()?BLUE:FAINT,mx,my,()->{if(data.canBuild())change(version,tiers,face,ly,whole,true);});
    }

    // Local block checks only. A missing client chunk must not look like an empty socket.
    private void surveyTowers(List<LandmarkModules.Socket> towers){
        var world=Minecraft.getInstance().level;
        long now=world==null?0:world.getGameTime();
        if(surveyTick!=Long.MIN_VALUE && now>=surveyTick && now-surveyTick<10)return;
        surveyTick=now;
        var at=MultiblockHost.toPos(data.origin());
        socketStates=towers.stream().map(slot->slot.inspect(at,data.facing(),p->{
            var pos=MultiblockHost.toBlockPos(p);
            if(world==null||!world.dimension().location().equals(data.dimension())||!world.hasChunkAt(pos))return null;
            return BuiltInRegistries.BLOCK.getKey(world.getBlockState(pos).getBlock()).toString();
        })).toList();
    }

    private void drawTowers(GuiGraphics g,List<LandmarkModules.Socket> towers,int mx,int my){
        var origin=MultiblockHost.toPos(data.origin());
        String key="megahub.sencly.";
        section(g,9,26,151,translatable(key+"foot"));
        for(int i=0;i<towers.size();i++){
            var socket=towers.get(i);
            var check=socketStates.get(i);
            int y=39+26*i,ink=check.unloaded()?FAINT:check.complete()?TEAL:AMBER;
            var anchor=MultiblockHost.toBlockPos(socket.location(origin,data.facing()));
            var title=translatable(socket.kind().key());
            card(g,9,y,152,24,ink);
            statusLed(g,13,y+4,ink,check.complete());
            text(g,title,22,y+2,88,ICE);
            text(g,translatable(key+check.state()),111,y+2,49,ink);
            text(g,Component.literal(anchor.toShortString()),14,y+13,144,FAINT);
            if(inside(mx,my,9,y,152,24)){
                hoverLines.add(title);
                hoverLines.add(translatable(socket.kind().key()+".gain"));
                towerInstructions();
                hoverLines.add(translatable(key+"column",name(socket.kind().column)));
                if(check.missing()!=null){
                    var pos=socket.position(origin,data.facing(),check.missing());
                    hoverLines.add(translatable(key+"missing",name(check.missing().id()),MultiblockHost.toBlockPos(pos).toShortString()));
                }
            }
        }
        if(towers.size()==2){
            var fitted=(int)socketStates.stream().filter(LandmarkModules.Survey::complete).count();
            text(g,translatable(key+"calibrated",LandmarkModules.lanes(fitted),LandmarkModules.discount(fitted)),12,95,147,TEAL);
            text(g,translatable(key+"reaction"),12,109,147,ICE);
            text(g,translatable(key+"resonance"),12,123,147,FAINT);
        }
    }
    private void towerInstructions(){
        for(int i=1;i<=3;i++)hoverLines.add(translatable("megahub.sencly.tower."+i));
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
                sockets(TierBenefits.FREIGHT_SOCKETS,Role.WORK_CELL,true);
            }
            case "space_elevator","singularity_ring" -> {
                hoverLines.add(translatable("megahub.sencly."+bp.path()+".tip"));
                hoverLines.add(translatable("megahub.sencly."+bp.path()+".use"));
                towerInstructions();
                hoverLines.add(translatable("megahub.sencly.hover"));
            }
            case "artificial_star" -> {
                hoverLines.add(translatable("megastructure.sencly.star_slots"));
                hoverLines.add(translatable("megastructure.sencly.star_gain"));
                sockets(StarCooling.SOCKETS,Role.CHILLER,true);
            }
        }
    }

    private int sockets(List<Pos> slots,Role module,boolean details){
        var world=Minecraft.getInstance().level;
        if(world==null)return -1;
        int fitted=0;
        boolean unloaded=false;
        var origin=MultiblockHost.toPos(data.origin());
        for(var slot:slots){
            var p=MultiblockHost.toBlockPos(data.facing().toWorld(origin,slot.x(),slot.y(),slot.z()));
            String state=!world.hasChunkAt(p)?"unloaded":world.getBlockState(p).is(
                BuiltInRegistries.BLOCK.get(ResourceLocation.parse(module.material)))?"fitted":"empty";
            if(state.equals("fitted"))fitted++;
            else if(state.equals("unloaded"))unloaded=true;
            if(details)hoverLines.add(translatable("megastructure.sencly.socket_"+state,p.toShortString()));
        }
        return unloaded?-1:fitted;
    }
}
