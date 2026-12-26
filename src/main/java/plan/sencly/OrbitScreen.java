package plan.sencly;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import static plan.sencly.ControlDeck.*;

/** A plan view unwraps the selected orbital plane. Click a socket, then right-click an existing anchor. */
final class OrbitScreen extends Screen{
    private static final int W=314,H=226,CX=81,CY=111,R=62;
    private final ControlDeck ui=new ControlDeck();
    private CompoundTag data;
    private OrbitView.Track track;
    private int left,top,tab,chosen,support=-1,confirm=-1,ticks,expire;
    private int radius,tilt,phase,target;
    private boolean extend,auto,dirty;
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
        var before=track;track=OrbitView.Track.read(t);data=t;
        var status=t.getString("Notice");
        if(!status.isBlank()){message=status;expire=ticks+64;confirm=-1;}
        boolean change=before==null||before.id()!=track.id()||before.count()!=track.count();
        if(change){chosen=Math.max(0,data.getInt("Work"));support=-1;confirm=-1;}
        if(change||!dirty||status.equals("saved")){
            radius=track.radius();tilt=track.tilt();phase=track.longitude();auto=t.getBoolean("Auto");
            extend=t.getBoolean("Extend");target=t.getInt("Target");dirty=false;
        }
    }
    @Override protected void init(){left=(width-W)/2;top=(height-H)/2;}
    @Override public boolean isPauseScreen(){return false;}
    private void send(int code,int ring,int a,int b,int c){
        PacketDistributor.sendToServer(new OrbitNet.Edit(data.getUUID("Session"),data.getLong("Revision"),code,ring,a,b,c));
    }
    private void command(int code,int a,int b,int c){send(code,track.id(),a,b,c);}
    @Override public void tick(){
        if(++ticks%20==0)command(0,0,0,0);
        if(ticks>11980)onClose();
    }
    private int socket(double x,double y){
        double distance=Math.hypot(x-CX,y-CY);
        if(Math.abs(distance-R)>11)return -1;
        double angle=Math.atan2(y-CY,x-CX)+Math.PI/2;
        return Math.floorMod((int)Math.round(angle*track.count()/(2*Math.PI)),track.count());
    }
    private static int px(int i,int n){return CX+(int)Math.round(R*Math.sin(2*Math.PI*i/n));}
    private static int py(int i,int n){return CY-(int)Math.round(R*Math.cos(2*Math.PI*i/n));}
    private int anchor(){
        var node=track.vertices().get(chosen);
        if(node!=null)return node.anchor();
        if(track.vertices().isEmpty())return -1;
        if(support>=0)return support;
        int best=-1,d=track.count();
        for(var other:track.vertices().values()){
            int gap=DysonMath.span(other.socket(),chosen,track.count());
            if(gap<d&&other.complete()){d=gap;best=other.socket();}
        }
        return best;
    }
    private int span(){int id=anchor();return id<0?0:DysonMath.span(chosen,id,track.count());}
    private int cost(){
        var node=track.vertices().get(chosen);
        return node==null?DysonMath.structureCost(track.radius(),span(),track.built()):node.cost();
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        int id=ui.hit(x-left,y-top);
        int socket=socket(x-left,y-top);
        if(id<0&&socket>=0){
            if(button==1){
                var v=track.vertices().get(socket);
                support=v!=null&&v.complete()&&socket!=chosen?socket:-1;
            }else{chosen=socket;support=-1;tab=1;}
            confirm=-1;return true;
        }
        if(id<0)return super.mouseClicked(x,y,button);
        if((id==7||id==8)&&confirm!=id){confirm=id;return true;}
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
            case 13,14->send(0,Math.floorMod(track.id()+(id==13?-1:1),data.getInt("Choices")),0,0,0);
            case 15->{auto=!auto;dirty=true;}
            case 16->{extend=!extend;dirty=true;}
            case 17->{support=-1;}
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
                dirty=true;
            }
        }
        return true;
    }
    private static void line(GuiGraphics g,int x,int y,int u,int v,int color){
        int length=Math.max(Math.abs(x-u),Math.abs(y-v));
        if(length==0)return;
        for(int k=0;k<=length;k++){
            int a=x+(u-x)*k/length,b=y+(v-y)*k/length;
            g.fill(a,b,a+1,b+1,color);
        }
    }
    private void map(GuiGraphics g,int mx,int my,float delta){
        int n=track.count();
        int cursor=socket(mx,my);
        int selected=anchor();
        for(int i=0;i<n;i++){
            int x=px(i,n),y=py(i,n);
            line(g,x,y,px(i+1,n),py(i+1,n),EDGE);
            var v=track.vertices().get(i);
            if(v!=null&&v.anchor()>=0)line(g,x,y,px(v.anchor(),n),py(v.anchor(),n),v.complete()?TEAL:AMBER);
        }
        int trace=Math.min(96,track.sails());
        double time=minecraft.level.getGameTime()+delta;
        for(int i=0;i<trace;i++){
            double a=time*.006+i*2*Math.PI/trace;
            int x=CX+(int)(Math.cos(a)*53),y=CY+(int)(Math.sin(a)*53);
            g.fill(x,y,x+2,y+2,track.online()?AMBER:EDGE);
        }
        if(selected>=0)line(g,px(chosen,n),py(chosen,n),px(selected,n),py(selected,n),VIOLET);
        for(int i=0;i<n;i++){
            int x=px(i,n),y=py(i,n);
            var v=track.vertices().get(i);
            int color=v==null?0xff4e7082:!v.complete()?AMBER:v.health()<800?ROSE:TEAL;
            if(i==cursor||i==chosen)color=ICE;
            int size=i==chosen||v!=null?2:1;
            g.fill(x-size,y-size,x+size,y+size,color);
            if(i==chosen||i==data.getInt("Work")||i==selected)
                g.renderOutline(x-4,y-4,8,8,i==chosen?ICE:i==selected?VIOLET:AMBER);
            if(i==cursor)ui.hover=tr("socket",i+1,v==null?0:v.paid(),v==null?"–":v.cost());
        }
        int centerColor=track.online()?AMBER:FAINT;
        for(int i=-11;i<=11;i++){
            int d=(int)Math.sqrt(123-i*i);
            g.fill(CX-d,CY+i,CX+d+1,CY+i+1,centerColor);
        }
        g.renderOutline(CX-15,CY-15,31,31,EDGE);
        ui.text(num(data.getString("Name")),49,81,69,ICE);
        ui.text(num(data.getInt("Light")/10.0+"%"),65,107,36,BASE);
        ui.text(num(data.getInt("Power")+" FE/t"),48,135,73,TEAL);
        if(tab==0){
            // Preview the proposed inclination and longitude as an inset perpendicular to the plan.
            double phi=Math.toRadians(phase);
            int s=0,t=0;
            for(int i=0;i<=48;i++){
                double a=i*Math.PI/24,u=radius*Math.cos(a)*.17,v=radius*Math.sin(a)*Math.cos(Math.toRadians(tilt))*.17;
                int x=CX+(int)(u*Math.cos(phi)-v*Math.sin(phi)),y=CY+(int)(u*Math.sin(phi)+v*Math.cos(phi));
                if(i>0)line(g,s,t,x,y,0x997cd0ff);s=x;t=y;
            }
        }
    }
    private void btn(int id,int x,int y,int w,String text,int c){
        ui.key(id,x,y,w,tr(confirm==id?"confirm":text),confirm==id?ROSE:c);
    }
    private void setting(int field,int y,String text,int value,String suffix){
        ui.text(tr(text),159,y+3,59,FAINT);
        ui.key(20+field*2,220,y,15,num("−"),BLUE);
        ui.text(num(value+suffix),239,y+3,45,ICE);
        ui.key(21+field*2,291,y,15,num("+"),BLUE);
    }
    private void orbit(){
        setting(0,48,"radius",radius,"");setting(1,64,"tilt",tilt,"°");setting(2,80,"phase",phase,"°");
        btn(2,159,96,147,"draw",BLUE);
        ui.line(159,114,147);
        setting(3,119,"quota",target,"");
        btn(15,159,136,73,auto?"auto":"manual",auto?TEAL:FAINT);
        btn(4,235,136,71,"order",AMBER);
        long expiry=data.getLong("Expiry");
        int forecast=DysonMath.raw(track.radius(),data.getInt("Light"),Math.max(0,target-track.sails()),0,0);
        ui.text(tr("life",data.getLong("Lifetime")/1200,
                expiry==Long.MAX_VALUE?"–":Math.max(0,(expiry-minecraft.level.getGameTime())/1200),forecast),159,155,146,FAINT);
        btn(8,159,170,147,"recover",ROSE);
    }
    private void structure(){
        ui.key(18,159,49,15,num("◀"),BLUE);
        ui.text(tr("node",chosen+1,track.count()),178,52,110,ICE);
        ui.key(19,291,49,15,num("▶"),BLUE);
        var vertex=track.vertices().get(chosen);
        ui.text(tr("support",anchor()<0?"–":anchor()+1,span()),159,69,145,VIOLET);
        int made=vertex==null?0:vertex.paid();
        int delta=made==cost()?0:DysonMath.raw(track.radius(),data.getInt("Light"),0,1,anchor()<0?0:1);
        ui.text(tr("cost",made,cost(),delta),159,82,145,AMBER);
        ui.bar(159,94,146,made,cost(),TEAL);
        btn(16,159,102,72,extend?"extend":"single",extend?TEAL:FAINT);
        btn(3,234,102,72,"assign",AMBER);
        int current=data.getInt("Work");
        ui.text(tr("work",current<0?"–":current+1,vertex==null||!vertex.complete()?"–":vertex.health()/10+"%"),
                159,121,146,ICE);
        btn(9,159,135,72,"cancel",FAINT);
        btn(6,234,135,72,"repair",TEAL);
        ui.key(7,159,152,147,confirm==7?tr("confirm"):tr("refund",vertex==null?0:vertex.refund()),ROSE);
        ui.text(tr("hint"),159,173,146,BLUE);
    }
    private void optics(){
        var path=data.getIntArray("Path");
        for(int i=0;i<path.length;i++){
            int y=51+14*i;
            ui.text(tr("factor_"+i),159,y,62,FAINT);
            ui.bar(222,y+3,43,path[i],1000,i==6?TEAL:BLUE);
            ui.text(num(path[i]/10.0+"%"),268,y,38,ICE);
        }
        var unit=data.getCompound("Machine");
        ui.text(tr("split",unit.getInt("Peers"),unit.getInt("Input")),159,151,146,AMBER);
        ui.text(tr("output",unit.getInt("Output"),unit.getInt("Lens")/20),159,164,146,TEAL);
        if(data.getInt("Kind")==2){
            boolean focused=unit.getBoolean("Photons");
            ui.key(29,159,175,146,13,tr(focused?"mode_beam":"mode_power",unit.getInt("Progress")),
                    focused?VIOLET:TEAL,tr("mode_hint",DysonMath.PHOTON_FE));
        }else ui.text(tr(data.getBoolean("Relay")?"relay":"no_relay"),159,177,146,BLUE);
    }
    @Override public void render(GuiGraphics g,int x,int y,float delta){
        renderTransparentBackground(g);
        ui.start(g,left,top,W,H,x,y);
        ui.text(title,13,6,119,ICE);
        for(int i=0;i<3;i++)btn(10+i,142+55*i,3,53,"tab_"+i,i==tab?TEAL:FAINT);
        ui.key(13,8,23,16,num("◀"),BLUE);ui.key(14,129,23,16,num("▶"),BLUE);
        ui.text(tr("ring",track.id()+1,data.getInt("Choices")),33,26,93,ICE);
        boolean linked=data.getInt("Linked")==track.id();
        btn(1,159,23,73,linked?"bound":"link",linked?TEAL:AMBER);
        btn(5,235,23,71,track.online()?"stop":"start",track.online()?FAINT:TEAL);
        g.fill(152,20,153,187,EDGE);map(g,x-left,y-top,delta);
        if(tab==0)orbit();else if(tab==1)structure();else optics();
        ui.text(tr("totals",track.sails(),track.capacity(),track.built()),8,181,139,BLUE);
        ui.line(8,193,298);
        var unit=data.getCompound("Machine");
        ui.text(tr("stock",unit.getInt("Fuel"),unit.getInt("FE"),unit.getInt("Progress")),8,198,229,ICE);
        ui.key(28,239,196,67,tr("detail_"+OrbitalPreferences.detail()),BLUE);
        var status=expire>ticks?tr(message):data.getBoolean("Old")?tr("legacy"):
            !unit.getBoolean("Sky")?tr("blocked"):!linked?tr("bind_first"):unit.getBoolean("Photons")?
            tr(unit.getBoolean("Full")?"beam_full":unit.getInt("Lens")==0&&unit.getInt("Fuel")==0?"beam_lens":"beam_collect"):
            tr("cargo");
        ui.text(status,8,211,298,expire>ticks?AMBER:FAINT);
        ui.finish();if(ui.hover!=null)g.renderTooltip(font,ui.hover,x,y);
    }
}
