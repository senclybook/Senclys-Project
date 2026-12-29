package plan.sencly;

import java.util.List;
import java.util.Objects;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import static plan.sencly.ControlDeck.*;

/** Layer selection is read-only. Binding a machine and committing a design are separate edits. */
final class OrbitScreen extends Screen {
    private final ControlDeck ui = new ControlDeck();
    private final BlockPos machine = FxSounds.Client.target(OrbitalUnit.class);
    private CompoundTag data;
    private OrbitView.Track track;
    private OrbitDial dial;
    private int tab, chosen, support=-1, confirm=-1, confirmUntil, ticks, expire;
    private int requested=-1, requestUntil;
    private int radius, tilt, phase, target;
    private boolean extend, auto;
    private String message="";
    private static Component tr(String key,Object... args){return Component.translatable("orbit.sencly."+key,args);}
    static void receive(CompoundTag data){
        var mc=Minecraft.getInstance();
        if(data.getBoolean("Open"))mc.setScreen(new OrbitScreen(data));
        else if(mc.screen instanceof OrbitScreen view&&view.data.getUUID("Session").equals(data.getUUID("Session")))
            view.apply(data);
    }
    private OrbitScreen(CompoundTag packet){
        super(tr("title"));tab=packet.getInt("Kind");apply(packet);
    }
    private void apply(CompoundTag t){
        // A poll for the old layer can be in flight while the player clicks through several layers.
        if(requested>=0 && requested!=t.getInt("Ring"))return;
        requested=-1;
        var next=OrbitView.Track.read(t);
        boolean change=track==null||track.id()!=next.id();
        boolean grid=change||track.count()!=next.count();
        // Each group of fields is submitted independently. Polls and unrelated acknowledgements
        // must not erase a local quota while an inclination or team project is being edited.
        if(grid||radius==track.radius()&&tilt==track.tilt()&&phase==track.longitude()){
            radius=next.radius();tilt=next.tilt();phase=next.longitude();
        }
        if(change||auto==data.getBoolean("Auto")&&target==data.getInt("Target")){
            auto=t.getBoolean("Auto");target=t.getInt("Target");
        }
        target=Math.min(target,next.capacity());
        if(change||extend==data.getBoolean("Extend"))extend=t.getBoolean("Extend");
        if(grid){
            chosen=Math.clamp(t.getInt("Work"),0,next.count()-1);
            support=t.getInt("Work")<0?-1:t.getInt("Support");
            confirm=-1;expire=0;
            if(dial!=null)dial=new OrbitDial(width,height,next.count());
        }else if(confirm==7&&!Objects.equals(track.vertices().get(chosen),next.vertices().get(chosen))
                ||confirm==8&&track.sails()!=next.sails()){
            confirm=-1;
        }
        var root=next.vertices().get(support);
        if(root==null||!root.complete()||next.vertices().containsKey(chosen))support=-1;
        track=next;data=t;
        var status=t.getString("Notice");
        if(!status.isBlank()){message=status;expire=ticks+64;confirm=-1;}
    }
    @Override protected void init(){dial=new OrbitDial(width,height,track.count());}
    @Override public boolean isPauseScreen(){return false;}
    private void send(int code,int ring,int a,int b,int c){
        PacketDistributor.sendToServer(new OrbitNet.Edit(data.getUUID("Session"),data.getLong("Revision"),code,ring,a,b,c));
    }
    private void command(int code,int a,int b,int c){send(code,track.id(),a,b,c);}
    @Override public void tick(){
        if(++ticks>=requestUntil)requested=-1;
        if(ticks>=confirmUntil)confirm=-1;
        if(ticks%20==0)send(0,requested<0?track.id():requested,0,0,0);
        if(ticks>11980)onClose();
    }
    int buttonAt(double x,double y){return ui.hit(x-dial.left,y-dial.top);}
    int socketX(int index){return dial.left+dial.x(index);}
    int socketY(int index){return dial.top+dial.y(index);}
    private int anchor(int socket){
        var node=track.vertices().get(socket);
        if(node!=null)return node.anchor();
        if(socket==chosen&&support>=0)return support;
        int best=-1,d=track.count();
        for(var other:track.vertices().values()){
            int gap=DysonMath.span(other.socket(),socket,track.count());
            if(gap<d&&other.complete()){d=gap;best=other.socket();}
        }
        return best;
    }
    private int span(int socket,int base){return base<0?0:DysonMath.span(socket,base,track.count());}
    private int cost(int socket,int base){
        var node=track.vertices().get(socket);
        return node==null?DysonMath.structureCost(track.radius(),span(socket,base),track.built()):node.cost();
    }
    private int reach(){return Math.max(4,track.count()/8);}
    private boolean linked(){return data.getInt("Linked")==track.id();}
    private int layer(int id){
        if(id>=30)return id-30;
        return Math.floorMod((requested<0?track.id():requested)+(id==13?-1:1),data.getInt("Choices"));
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==GLFW.GLFW_KEY_ESCAPE&&confirm>=0){
            confirm=-1;ControlDeck.click(machine);return true;
        }
        if(key==GLFW.GLFW_KEY_TAB){
            int step=(mods&GLFW.GLFW_MOD_SHIFT)==0?1:-1;
            return activate(10+Math.floorMod(tab+step,OrbitDial.TAB_COUNT),0);
        }
        if(key==GLFW.GLFW_KEY_PAGE_UP||key==GLFW.GLFW_KEY_PAGE_DOWN)
            return activate(key==GLFW.GLFW_KEY_PAGE_UP?13:14,0);
        if(tab==1&&(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_RIGHT))
            return activate(key==GLFW.GLFW_KEY_LEFT?18:19,0);
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(dy!=0&&inside(x-dial.left,y-dial.top,8,22,dial.formX-22,17))return activate(dy>0?13:14,0);
        return super.mouseScrolled(x,y,dx,dy);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        int id=buttonAt(x,y);
        if(id>=0)return activate(id,button);
        int socket=dial.socket(x-dial.left,y-dial.top);
        if(socket<0)return super.mouseClicked(x,y,button);
        if(button==1){
            var v=track.vertices().get(socket);
            support=v!=null&&v.complete()&&socket!=chosen?socket:-1;
        }else{chosen=socket;support=-1;tab=1;}
        confirm=-1;ControlDeck.click(machine);return true;
    }
    private boolean activate(int id,int button){
        ControlDeck.click(machine);
        if(id==13||id==14||id>=30){
            requested=layer(id);requestUntil=ticks+60;confirm=-1;
            send(0,requested,0,0,0);return true;
        }
        // Never apply an action to a different layer while waiting for its snapshot.
        if(requested>=0&&(id<10||id==29))return true;
        if((id==7||id==8)&&confirm!=id){confirm=id;confirmUntil=ticks+100;return true;}
        confirm=-1;
        switch(id){
            case 0,1,2,3,5,6,7,8,9->{
                if(id==0)tab=0;
                else if(id==2)command(2,radius,tilt,phase);
                else if(id==3)command(3,chosen,support,extend?1:0);
                else command(id,chosen,0,0);
            }
            case 4->command(4,target,auto?1:0,0);
            case 29->command(10,data.getCompound("Machine").getBoolean("Photons")?0:1,0,0);
            case 28->OrbitalPreferences.cycle();
            case 10,11,12->tab=id-10;
            case 15->auto=!auto;
            case 16->extend=!extend;
            case 17->support=-1;
            case 18,19->{chosen=Math.floorMod(chosen+(id==18?-1:1),track.count());support=-1;}
            case 20,21,22,23,24,25,26,27->{
                int step=(id%2==0?-1:1)*(hasShiftDown()?8:1);
                int center=DysonMath.nominalRadius(track.id());
                switch((id-20)/2){
                    case 0->radius=Math.clamp(radius+step,center-16,center+16);
                    case 1->tilt=Math.clamp(tilt+step*3,-90,90);
                    case 2->phase=Math.floorMod(phase+step*5,360);
                    case 3->target=Math.clamp(target+step*(button==1?1:8),0,track.capacity());
                }
            }
        }
        return true;
    }

    private void key(int id,int x,int compactY,int w,Component label,int color){
        ui.key(id,x,dial.row(compactY),w,dial.buttonHeight(),
                confirm==id?tr("confirm"):label,confirm==id?ROSE:color,null);
    }
    private void pair(int id,int y,String text,int color,boolean right){
        int half=(dial.formWidth-3)/2;
        key(id,dial.formX+(right?half+3:0),y,right?dial.formWidth-half-3:half,tr(text),color);
    }
    private void setting(int field,int y,String text,int value,String suffix){
        int x=dial.formX, minus=x+dial.formWidth*61/147, b=dial.buttonHeight()+1;
        int plus=x+dial.formWidth-b, base=dial.row(y)+(b-10)/2;
        ui.text(tr(text),x,base,minus-x-3,FAINT);
        key(20+field*2,minus,y,b,num("−"),BLUE);
        ui.text(num(value+suffix),minus+b+5,base,plus-minus-b-6,ICE);
        key(21+field*2,plus,y,b,num("+"),BLUE);
    }
    private void tabs(GuiGraphics g){
        int count=data.getInt("Choices");
        for(int i=0;i<OrbitDial.TAB_COUNT;i++){
            int w=(dial.formWidth+3)/3;
            int x=dial.formX+i*w;
            ui.key(10+i,x,3,w-3,tr("tab_"+i),i==tab?TEAL:FAINT);
            if(i==tab)g.fill(x+3,18,x+w-6,20,TEAL);
        }
        ui.key(13,8,23,16,num("◀"),BLUE);
        ui.key(14,dial.formX-30,23,16,num("▶"),BLUE);
        ui.text(tr("tab_0"),28,26,22,FAINT);
        for(int i=0;i<count;i++){
            int x=dial.layerX(i,count);
            int color=i==requested?AMBER:i==track.id()?TEAL:i==data.getInt("Linked")?BLUE:FAINT;
            int end=dial.layerX(i+1,count)-2;
            ui.key(30+i,x,23,end-x,num(i+1),color);
            if(i==track.id())g.fill(x+2,38,end-2,40,TEAL);
        }
        int half=(dial.formWidth-3)/2;
        ui.key(1,dial.formX,23,half,tr(linked()?"bound":"link"),linked()?TEAL:AMBER);
        ui.key(5,dial.formX+half+3,23,dial.formWidth-half-3,tr(track.online()?"stop":"start"),track.online()?FAINT:TEAL);
        ui.line(dial.formX,42,dial.formWidth);
    }
    private void orbit(){
        int x=dial.formX,w=dial.formWidth;
        setting(0,48,"radius",radius,"");setting(1,64,"tilt",tilt,"°");setting(2,80,"phase",phase,"°");
        key(2,x,96,w,tr("draw"),BLUE);
        ui.line(x,dial.row(114),w);
        setting(3,119,"quota",target,"");
        pair(15,136,auto?"auto":"manual",auto?TEAL:FAINT,false);
        pair(4,136,"order",AMBER,true);
        long expiry=data.getLong("Expiry");
        int forecast=DysonMath.raw(track.radius(),data.getInt("Light"),Math.max(0,target-track.sails()),0,0);
        ui.text(tr("life",data.getLong("Lifetime")/1200,
                expiry==Long.MAX_VALUE?"–":Math.max(0,(expiry-minecraft.level.getGameTime())/1200),forecast),x,dial.row(155),w,FAINT);
        key(8,x,170,w,tr("recover"),ROSE);
    }
    private void structure(GuiGraphics g){
        int x=dial.formX,w=dial.formWidth,b=dial.buttonHeight()+1;
        key(18,x,49,b,num("◀"),BLUE);
        center(g,tr("node",chosen+1,track.count()),x+b+3,dial.row(49)+(b-10)/2,w-b*2-6,ICE);
        key(19,x+w-b,49,b,num("▶"),BLUE);
        var vertex=track.vertices().get(chosen);
        int base=anchor(chosen), span=span(chosen,base), bill=cost(chosen,base);
        boolean blocked=vertex==null&&!track.vertices().isEmpty()&&(base<0||span>reach());
        ui.text(tr("support",base<0?"–":base+1,span),x,dial.row(69),w,blocked?ROSE:BLUE);
        int made=vertex==null?0:vertex.paid();
        int delta=made==bill?0:DysonMath.raw(track.radius(),data.getInt("Light"),0,1,base<0?0:1);
        ui.text(blocked?tr("reach",reach()):tr("cost",made,bill,delta),x,dial.row(82),w,blocked?ROSE:AMBER);
        int current=data.getInt("Work");
        flow(g,x,dial.row(94),w,made,bill,TEAL,current==chosen&&track.online());
        pair(16,102,extend?"extend":"single",extend?TEAL:FAINT,false);
        pair(3,102,"assign",AMBER,true);
        ui.text(tr("work",current<0?"–":current+1,vertex==null||!vertex.complete()?"–":vertex.health()/10+"%"),
                x,dial.row(121),w,ICE);
        pair(9,135,"cancel",FAINT,false);
        pair(6,135,"repair",TEAL,true);
        key(7,x,152,w,tr("refund",vertex==null?0:vertex.refund()),ROSE);
        ui.text(tr("hint"),x,dial.row(173),w,BLUE);
    }
    /** The travelling highlight stays within the measured portion, even for tiny values. */
    private void flow(GuiGraphics g,int x,int y,int width,int value,int capacity,int color,boolean active){
        ui.bar(x,y,width,value,capacity,color);
        int end=x+pixels(width,value,capacity);
        if(!active||end-x<3)return;
        int head=(int)((Util.getMillis()/22+y)%(end-x+18))+x-4;
        for(int i=0;i<4;i++){
            int from=Math.max(x,head-i*3),to=Math.min(end,head-i*3+3);
            if(from<to)g.fill(from,y,to,y+3,((148-i*37)<<24)|0xffffff);
        }
    }
    private void optics(GuiGraphics g,int mx,int my){
        int x=dial.formX,w=dial.formWidth;
        var path=data.getIntArray("Path");
        var unit=data.getCompound("Machine");
        for(int i=0;i<path.length;i++){
            int y=dial.row(51+14*i);
            ui.text(tr("factor_"+i),x,y,62,FAINT);
            flow(g,x+63,y+3,w-104,path[i],1000,i==6?TEAL:BLUE,unit.getInt("Input")>0);
            ui.text(num(path[i]/10.0+"%"),x+w-38,y,38,ICE);
            if(inside(mx,my,x,y-2,w,13))ui.hover=tr("optics_"+i);
        }
        ui.text(tr("split",unit.getInt("Peers"),unit.getInt("Input")),x,dial.row(151),w,AMBER);
        ui.text(tr("output",unit.getInt("Output"),unit.getInt("Lens")/20),x,dial.row(164),w,TEAL);
        if(data.getInt("Kind")==2){
            boolean focused=unit.getBoolean("Photons");
            key(29,x,175,w,tr(focused?"mode_beam":"mode_power",unit.getInt("Progress")),focused?BLUE:TEAL);
        }else ui.text(tr(data.getBoolean("Relay")?"relay":"no_relay"),x,dial.row(177),w,BLUE);
    }
    private void footer(GuiGraphics g){
        int w=dial.width,h=dial.height;
        ui.text(tr("totals",track.sails(),track.capacity(),track.built()),8,h-45,dial.formX-20,BLUE);
        var unit=data.getCompound("Machine");
        flow(g,8,h-34,w-16,unit.getInt("FE"),unit.getInt("Cap"),TEAL,unit.getInt("Input")>0||unit.getInt("Output")>0);
        ui.text(tr("stock",unit.getInt("Fuel"),unit.getInt("FE"),unit.getInt("Progress")),8,h-28,w-85,ICE);
        ui.key(28,w-75,h-30,67,tr("detail_"+OrbitalPreferences.detail()),BLUE);
        var status=confirm>=0?tr("confirm_hint"):requested>=0?tr("waiting",requested+1):
            expire>ticks?tr(message):data.getBoolean("Old")?tr("legacy"):
            !unit.getBoolean("Sky")?tr("blocked"):!linked()?tr("bind_first"):unit.getBoolean("Photons")?
            tr(unit.getBoolean("Full")?"beam_full":unit.getInt("Lens")==0&&unit.getInt("Fuel")==0?"beam_lens":"beam_collect"):
            tr("cargo");
        ui.text(status,8,h-15,w-16,confirm>=0?ROSE:requested>=0||expire>ticks?AMBER:FAINT);
    }

    private List<Component> socketHint(int index){
        var v=track.vertices().get(index);
        int base=anchor(index);
        int paid=v==null?0:v.paid();
        var info=tr("socket",index+1,paid,cost(index,base));
        var state=tr(index==data.getInt("Work")?"building":v==null?"empty":v.complete()?"built":"started",
                     index+1,v==null?0:v.health()/10).copy().withColor((v!=null&&v.complete()?TEAL:AMBER)&0xffffff);
        if(v!=null&&v.complete()){
            if(index!=chosen&&!track.vertices().containsKey(chosen)){
                int distance=span(chosen,index);
                return List.of(state,info,tr(distance<=reach()?"pick_anchor":"far",chosen+1,distance,reach()));
            }
            return List.of(state,info,tr("can_refund",v.refund()));
        }
        if(v==null&&!track.vertices().isEmpty()&&(base<0||span(index,base)>reach()))
            return List.of(state,tr("reach",reach()));
        return List.of(state,info,tr("remaining",cost(index,base)-paid));
    }
    private List<Component> hint(int id,int cursor){
        if(cursor>=0)return socketHint(cursor);
        if(id==13||id==14||id>=30){
            int ring=layer(id);
            var summary=tr("ring",ring+1,data.getInt("Choices")).copy().withColor(TEAL&0xffffff);
            var bound=tr("station",data.getInt("Linked")+1);
            var here=ring==track.id()?track:OrbitView.rings(OrbitView.system()).stream()
                    .filter(t->t.id()==ring).findFirst().orElse(null);
            if(here!=null)return List.of(summary,bound,tr("totals",here.sails(),here.capacity(),here.built()),tr("layer_hint"));
            return List.of(summary,bound,tr("layer_hint"));
        }
        if(id>=10&&id<=12)return List.of(tr("page_"+(id-10)),tr("tab_hint"));
        if(id>=20&&id<=27)return List.of(tr(id>=26?"target_hint":"step_hint"));
        if((id>=2&&id<=9||id==29)&&!linked())return List.of(tr("bind_first"));
        var vertex=track.vertices().get(chosen);
        Component tip=switch(id){
            case 1->linked()?tr("station",track.id()+1):tr("bind_hint",track.id()+1);
            case 2->track.sails()==0&&track.vertices().isEmpty()?tr("shape_hint",DysonMath.sockets(radius)):tr("fixed");
            case 3->vertex!=null&&vertex.complete()?tr("already_built"):
                    !track.vertices().isEmpty()&&vertex==null&&(anchor(chosen)<0||span(chosen,anchor(chosen))>reach())?
                    tr("reach",reach()):tr("assign_hint",chosen+1);
            case 4->auto&&!data.getBoolean("AllowAuto")?tr("need_auto"):tr("sail_hint",target);
            case 5->tr(track.online()?"off_hint":"on_hint");
            case 6->tr(vertex==null||!vertex.complete()||vertex.health()==1000?"healthy":"repair_hint");
            case 7->vertex==null?tr("no_node"):track.vertices().values().stream().anyMatch(n->n.anchor()==chosen)?
                    tr("supports"):tr("refund",vertex.refund());
            case 8->tr("recovery_hint",track.sails(),track.sails()/3);
            case 9->tr("pause_hint");
            case 15->tr(data.getBoolean("AllowAuto")?"auto_hint":"need_auto");
            case 16->tr("extend_hint");
            case 18,19->tr("arrow_hint");
            case 28->tr("detail_hint");
            case 29->tr("mode_hint",DysonMath.PHOTON_FE);
            default->ui.hover;
        };
        return tip==null?List.of():confirm>=0&&confirm==id?List.of(tip,tr("confirm_hint")):List.of(tip);
    }
    @Override public void render(GuiGraphics g,int x,int y,float delta){
        renderTransparentBackground(g);
        int mx=x-dial.left,my=y-dial.top,cursor=dial.socket(mx,my);
        try(var panel=ui.start(g,dial.left,dial.top,dial.width,dial.height,x,y)){
            ui.text(title,13,6,dial.formX-18,ICE);
            tabs(g);
            g.fill(dial.formX-7,22,dial.formX-6,dial.height-36,EDGE);
            new OrbitDiagram(dial,track,data,chosen,anchor(chosen),cursor)
                    .draw(g,tab==0,radius,tilt,phase,Util.getMillis()*.001);
            if(tab==0)orbit();else if(tab==1)structure(g);else optics(g,mx,my);
            footer(g);
        }
        int button=buttonAt(x,y);
        var tips=hint(button,cursor);
        boolean layer=button==13||button==14||button>=30;
        if(!tips.isEmpty())ConsoleTip.show(g,font,tips,x,y,TEAL,false,
            cursor<0&&!layer?null:(l,t,r,b)->{
                int cost=Math.max(0,r-dial.left-dial.formX+7);
                if(t<dial.top+40&&b>dial.top+22)cost+=layer?300:80;
                if(inside(dial.cx+dial.left,dial.cy+dial.top,l-14,t-14,r-l+28,b-t+28))cost+=125;
                if(inside(socketX(chosen),socketY(chosen),l-4,t-4,r-l+8,b-t+8))cost+=100;
                return cost;
            });
    }
}
