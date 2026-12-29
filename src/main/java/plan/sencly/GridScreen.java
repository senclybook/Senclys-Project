package plan.sencly;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import static plan.sencly.ControlDeck.*;
import static plan.sencly.GridPhysics.History.LENGTH;

/** Live measurements are the last sixty complete ticks. The lower plots are labelled projections. */
final class GridScreen extends Screen{
    private static final int W=400,H=230;
    private CompoundTag data;
    private final ControlDeck ui=new ControlDeck();
    private int age;
    private boolean estimates;
    private java.util.List<Component> hoverLines;
    private static Component tr(String key,Object...args){return Component.translatable("grid.sencly."+key,args);}
    private GridScreen(CompoundTag data){super(tr("scope"));this.data=data;}
    static void receive(CompoundTag t){
        if(t==null||!t.hasUUID("Id")||t.getIntArray("Flow").length!=3*LENGTH+2)return;
        var mc=Minecraft.getInstance();
        if(t.getBoolean("Open"))mc.setScreen(new GridScreen(t));
        else if(mc.screen instanceof GridScreen s&&t.getUUID("Id").equals(s.data.getUUID("Id"))){s.data=t;s.age=0;}
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==0){
            int hit=ui.hit(x-(width-W)/2,y-(height-H)/2);
            if(hit==1||hit==2){estimates=hit==2;ControlDeck.click();return true;}
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public void tick(){
        if(++age>60){onClose();return;}
        if(age%10==0)PacketDistributor.sendToServer(new GridConsole.Renew(data.getUUID("Id")));
    }
    private void panel(GuiGraphics g,int x,int y,int width,int height){
        g.fill(x,y,x+width,y+height,WELL);
        for(int i=1;i<4;i++){
            int row=y+height*i/4,col=x+width*i/4;
            g.fill(x,row,x+width,row+1,EDGE);
            g.fill(col,y,col+1,y+height,EDGE);
        }
        g.fill(x,y+height,x+width,y+height+1,FAINT);
    }
    private static int scale(int n,int cap,int h){return Math.clamp((int)Math.round(h*(double)n/Math.max(1,cap)),n>0?1:0,h);}
    private String point(String tag){
        var p=BlockPos.of(data.getLong(tag));
        return p.getX()+", "+p.getY()+", "+p.getZ();
    }
    private void reading(GuiGraphics g,int column,Component heading,Component value,Component caption,int color){
        int x=8+column*129;
        card(g,x,36,125,44,color);
        ui.text(heading,x+7,40,112,FAINT);
        ui.text(value,x+7,53,112,color);
        ui.text(caption,x+7,66,112,ICE);
    }
    private void summary(GuiGraphics g,int x,int y,int amps){
        int fuses=data.getInt("FuseCount"),voltage=GridPhysics.voltage(data.getInt("PeakBand"));
        long peak=data.getLong("PeakPct"),gap=data.getLong("Gap");
        long demand=data.getLong("Demand"),generation=data.getLong("Primary");
        int wire=peak>100?ROSE:peak>=90?AMBER:TEAL;
        reading(g,0,tr("diag.load_title"),tr("diag.load_value",peak,voltage),num(point("PeakAt")),wire);
        reading(g,1,tr("diag.fuse_title"),tr("diag.fuse_count",fuses),
            fuses>0?num(point("FuseAt")):tr("diag.safe"),fuses>0?ROSE:TEAL);
        Component balance=gap>0?tr("diag.gap",gap):generation>demand?tr("diag.spare",generation-demand):tr("diag.balanced");
        reading(g,2,tr("diag.power_title"),balance,tr("diag.actual",generation),gap>0?ROSE:TEAL);
        int boost=data.getInt("Protocol");
        String pct=(boost*100)%GridPhysics.AMPS==0?Integer.toString(boost*100/GridPhysics.AMPS):Double.toString(boost*100.0/GridPhysics.AMPS);
        badge(g,8,83,96,boost==0?tr("diag.solo"):tr("diag.link",boost),boost>0?TEAL:FAINT);
        ui.text(boost==0?tr("diag.basic"):tr("diag.buffer",amps,pct),110,85,183,FAINT);
        ui.text(tr("diag.branches",data.getInt("Branches")),301,85,91,FAINT);
        if(inside(x,y,8,36,125,44))
            hoverLines=java.util.List.of(tr("diag.peak",peak,voltage,point("PeakAt")),tr("diag.peak_help"));
        else if(inside(x,y,137,36,125,44))
            hoverLines=java.util.List.of(fuses>0?tr("diag.fuse",fuses,point("FuseAt")):tr("diag.clear"),tr("diag.fuse_help"));
        else if(inside(x,y,266,36,125,44))ui.hover=tr("diag.gap_help",demand,generation);
        else if(inside(x,y,8,83,285,13))
            hoverLines=boost>0?java.util.List.of(tr("diag.boost",boost,amps,pct),tr("diag.boost_help")):java.util.List.of(tr("diag.boost_help"));
    }
    @Override public void render(GuiGraphics g,int x,int y,float delta){
        hoverLines=null;
        int left=(width-W)/2,top=(height-H)/2;
        String state=data.getString("State");
        boolean cooling=state.equals("hot")&&data.getLong("PeakPct")<=100;
        int status=cooling?AMBER:state.equals("normal")?TEAL:ROSE;
        g.fill(0,0,width,height,VEIL);
        try(var panel=ui.start(g,left,top,W,H,x,y,status)){
            drawDeck(g,x-left,y-top,state,cooling,status);
        }
        if(hoverLines!=null)g.renderComponentTooltip(font,hoverLines,x,y);
        else if(ui.hover!=null)g.renderComponentTooltip(font,java.util.List.of(ui.hover),x,y);
    }
    private void drawDeck(GuiGraphics g,int mx,int my,String state,boolean cooling,int status){
        int band=data.getInt("Band"),cap=Math.max(GridPhysics.rating(band),data.getInt("Limit"));
        int amps=GridPhysics.current(cap,band);
        int[] flow=data.getIntArray("Flow");
        int load=0,loss=0,discharge=0;
        ui.text(title,15,6,204,ICE);
        Component headline=tr(cooling?"diag.cooling":state);
        int label=Math.clamp(font.width(headline)+14,52,164);
        badge(g,W-label-8,4,label,headline,status);
        ui.text(tr("diag.line",GridPhysics.voltage(band),amps,cap,data.getInt("Length")),8,23,220,BLUE);
        ui.text(tr("peers",data.getInt("Sources"),data.getInt("Loads")),238,23,154,FAINT);
        summary(g,mx,my,amps);
        ui.key(1,8,100,76,tr("diag.live"),estimates?FAINT:BLUE);
        ui.key(2,86,100,76,tr("diag.plots"),estimates?BLUE:FAINT);
        int heat=data.getInt("Heat");
        ui.text(tr(data.getBoolean("Severe")?"fuse_mode":"trip_mode",heat),183,103,117,heat>0?AMBER:FAINT);
        meter(g,303,104,89,6,heat,60,heat>=48?ROSE:AMBER);
        if(!estimates)panel(g,8,132,240,40);
        for(int i=0;i<LENGTH;i++){
            int sx=8+i*4;
            if(i>=LENGTH-20){load+=flow[i];loss+=flow[i+LENGTH];discharge+=flow[i+LENGTH*2];}
            if(estimates)continue;
            int h=scale(flow[i],cap,40);
            g.fill(sx,172-h,sx+3,172,TEAL);
            g.fill(sx,172-h,sx+3,172-h+scale(flow[i+LENGTH],cap,40),AMBER);
            g.fill(sx,172-scale(flow[i+LENGTH*2],cap,40),sx+3,172,BLUE);
            if(mx>=sx&&mx<sx+4&&my>=132&&my<=172)
                ui.hover=tr("point",LENGTH-i,flow[i],flow[i+LENGTH],flow[i+2*LENGTH]);
        }
        load/=20;loss/=20;discharge/=20;
        if(!estimates){
            ui.text(tr("diag.trace",GridPhysics.current(load,band),amps),8,119,170,ICE);
            ui.text(tr("diag.units"),187,119,61,FAINT);
            card(g,255,117,137,60,BLUE);
            ui.text(tr("mean"),262,119,124,FAINT);
            ui.text(tr("sent",load),262,133,124,TEAL);
            ui.text(tr("lost",loss),262,147,124,AMBER);
            ui.text(tr("reserve",discharge),262,161,124,BLUE);
        }
        int length=Math.max(128,data.getInt("Length"));
        int net=GridPhysics.deliver(cap,GridPhysics.efficiency(length,band,data.getBoolean("Insulated")));
        int target=flow[LENGTH*3]/LENGTH;
        int base=flow[LENGTH*3+1]/LENGTH,solar=data.getInt("Daylight");
        int day=Math.min(cap,base+solar);
        int range=Math.max(1,Math.max(day,target));
        if(estimates)for(int i=0;i<3;i++){
            int dx=8+129*i;
            panel(g,dx,131,124,32);
            ui.text(tr("plot"+i),dx,119,124,ICE);
            for(int j=0;j<32;j++){
                int v=switch(i){
                    case 0->(int)((long)cap*(j+1)/32);
                    case 1->GridPhysics.deliver(cap,GridPhysics.efficiency((int)(1+(long)(length-1)*j/31),band,data.getBoolean("Insulated")));
                    default->j>=8&&j<24?day:base;
                };
                int px=dx+j*124/32;
                g.fill(px,163-scale(v,i==2?range:cap,32),px+3,163,i==0?BLUE:i==1?TEAL:v>=target?TEAL:ROSE);
            }
            if(i==2){
                int mark=163-scale(target,range,32);
                g.fill(dx,mark,dx+124,mark+1,AMBER);
            }
            ui.text(i==0?tr("local",cap):i==1?tr("distant",length,net):tr("deficit",Math.max(0,target-base)),dx,166,124,i<2?BLUE:AMBER);
            if(mx>=dx&&mx<dx+124&&my>=119&&my<177)ui.hover=i==2?tr("help2",solar,target):tr("help"+i);
        }
        ui.line(8,180,384);
        long bank=data.getLong("Bank"),storage=data.getLong("Storage");
        ui.text(tr("stored",bank,storage),8,185,222,ICE);
        meter(g,236,186,156,7,bank,storage,TEAL);
        ui.text(tr("equip"+band),8,199,384,FAINT);
        String tip=state.equals("normal")?(data.getInt("Sources")==0&&load==0?"empty":data.getInt("Loads")==0?"no_load":
            discharge>0?"backup":target>base?"dusk":"ok"):state;
        if(data.getInt("FuseCount")>0)tip="blown";
        else if(cooling)tip="cooling";
        Component advice=tip.equals("trip")?tr("tip_trip",data.getInt("Wait")):tr(tip.equals("cooling")?"diag.cooling_help":"tip_"+tip);
        ui.text(advice,8,213,384,tip.equals("ok")?TEAL:tip.equals("blown")||tip.equals("trip")||tip.equals("mismatch")?ROSE:AMBER);
    }
}
