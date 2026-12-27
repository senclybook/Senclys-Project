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
    private static final int W=314,H=230;
    private CompoundTag data;
    private final ControlDeck ui=new ControlDeck();
    private int age;
    private boolean estimates;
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
            if(hit==1||hit==2){estimates=hit==2;return true;}
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public void tick(){
        if(++age>60){onClose();return;}
        if(age%10==0)PacketDistributor.sendToServer(new GridConsole.Renew(data.getUUID("Id")));
    }
    private void panel(GuiGraphics g,int x,int y,int width,int height){
        g.fill(x,y,x+width,y+height,0xff102535);
        for(int i=1;i<=3;i++)g.fill(x,y+height*i/4,x+width,y+height*i/4+1,EDGE);
        g.fill(x,y+height,x+width,y+height+1,FAINT);
    }
    private static int scale(int n,int cap,int h){return Math.clamp((int)Math.round(h*(double)n/Math.max(1,cap)),n>0?1:0,h);}
    private String point(String tag){
        var p=BlockPos.of(data.getLong(tag));
        return p.getX()+", "+p.getY()+", "+p.getZ();
    }
    private void summary(GuiGraphics g,int x,int y,int amps){
        int fuses=data.getInt("FuseCount");
        long peak=data.getLong("PeakPct"),gap=data.getLong("Gap");
        int wire=peak>100?ROSE:peak>=90?AMBER:TEAL;
        g.fill(6,39,308,96,0xff102535);
        g.fill(6,39,8,96,fuses>0||peak>100?ROSE:gap>0?AMBER:TEAL);
        ui.text(tr("diag.peak",peak,GridPhysics.voltage(data.getInt("PeakBand")),point("PeakAt")),12,43,292,wire);
        ui.text(fuses>0?tr("diag.fuse",fuses,point("FuseAt")):tr("diag.clear"),12,56,292,fuses>0?ROSE:TEAL);
        ui.text(tr("diag.gap",gap),12,69,184,gap>0?AMBER:TEAL);
        ui.text(tr("diag.branches",data.getInt("Branches")),198,69,106,FAINT);
        int boost=data.getInt("Protocol");
        String pct=(boost*100)%GridPhysics.AMPS==0?Integer.toString(boost*100/GridPhysics.AMPS):Double.toString(boost*100.0/GridPhysics.AMPS);
        ui.text(boost==0?tr("diag.basic"):tr("diag.boost",boost,amps,pct),12,82,292,boost>0?BLUE:FAINT);
        if(x>=6&&x<308&&y>=39&&y<96&&ui.hover==null){
            ui.hover=y<54?tr("diag.peak_help"):y<67?tr("diag.fuse_help"):
                y<80?tr("diag.gap_help",data.getLong("Demand"),data.getLong("Primary")):tr("diag.boost_help");
        }
    }
    @Override public void render(GuiGraphics g,int x,int y,float delta){
        int left=(width-W)/2,top=(height-H)/2;
        ui.start(g,left,top,W,H,x,y);
        int band=data.getInt("Band"),cap=Math.max(GridPhysics.rating(band),data.getInt("Limit"));
        int amps=GridPhysics.current(cap,band);
        String state=data.getString("State");
        boolean cooling=state.equals("hot")&&data.getLong("PeakPct")<=100;
        int[] flow=data.getIntArray("Flow");
        int load=0,loss=0,discharge=0;
        ui.text(title,13,6,151,ICE);
        ui.text(tr(cooling?"diag.cooling":state),167,6,142,cooling?AMBER:state.equals("normal")?TEAL:ROSE);
        ui.text(tr("diag.line",GridPhysics.voltage(band),amps,cap,data.getInt("Length")),7,24,163,BLUE);
        ui.text(tr("peers",data.getInt("Sources"),data.getInt("Loads")),172,24,135,FAINT);
        summary(g,x-left,y-top,amps);
        ui.key(1,7,100,76,tr("diag.live"),estimates?FAINT:TEAL);
        ui.key(2,85,100,76,tr("diag.plots"),estimates?TEAL:FAINT);
        ui.text(tr(data.getBoolean("Severe")?"fuse_mode":"trip_mode",data.getInt("Heat")),191,103,116,AMBER);
        if(!estimates)panel(g,7,132,180,40);
        for(int i=0;i<LENGTH;i++){
            int sx=7+i*3;
            if(i>=LENGTH-20){load+=flow[i];loss+=flow[i+LENGTH];discharge+=flow[i+LENGTH*2];}
            if(estimates)continue;
            int h=scale(flow[i],cap,40);
            g.fill(sx,172-h,sx+2,172,TEAL);
            g.fill(sx,172-h,sx+2,172-h+scale(flow[i+LENGTH],cap,40),AMBER);
            g.fill(sx,172-scale(flow[i+LENGTH*2],cap,40),sx+2,172,VIOLET);
            if(x-left>=sx&&x-left<sx+3&&y-top>=132&&y-top<=172)
                ui.hover=tr("point",LENGTH-i,flow[i],flow[i+LENGTH],flow[i+2*LENGTH]);
        }
        load/=20;loss/=20;discharge/=20;
        if(!estimates){
            ui.text(tr("diag.trace",GridPhysics.current(load,band),amps),7,119,180,ICE);
            ui.text(tr("mean"),194,119,114,FAINT);
            ui.text(tr("sent",load),194,133,114,TEAL);
            ui.text(tr("lost",loss),194,147,114,AMBER);
            ui.text(tr("reserve",discharge),194,161,114,VIOLET);
        }
        int length=Math.max(128,data.getInt("Length"));
        int net=GridPhysics.deliver(cap,GridPhysics.efficiency(length,band,data.getBoolean("Insulated")));
        int target=flow[LENGTH*3]/LENGTH;
        int base=flow[LENGTH*3+1]/LENGTH,solar=data.getInt("Daylight");
        int day=Math.min(cap,base+solar);
        int range=Math.max(1,Math.max(day,target));
        if(estimates)for(int i=0;i<3;i++){
            int dx=7+102*i;
            panel(g,dx,131,96,32);
            ui.text(tr("plot"+i),dx,119,96,ICE);
            for(int j=0;j<32;j++){
                int v=switch(i){
                    case 0->(int)((long)cap*(j+1)/32);
                    case 1->GridPhysics.deliver(cap,GridPhysics.efficiency((int)(1+(long)(length-1)*j/31),band,data.getBoolean("Insulated")));
                    default->j>=8&&j<24?day:base;
                };
                int px=dx+j*3;
                g.fill(px,163-scale(v,i==2?range:cap,32),px+2,163,i==0?BLUE:i==1?TEAL:v>=target?TEAL:ROSE);
            }
            if(i==2){
                int mark=163-scale(target,range,32);
                g.fill(dx,mark,dx+96,mark+1,AMBER);
            }
            ui.text(i==0?tr("local",cap):i==1?tr("distant",length,net):tr("deficit",Math.max(0,target-base)),dx,166,96,i<2?BLUE:AMBER);
            if(x-left>=dx&&x-left<dx+96&&y-top>=119&&y-top<177)ui.hover=tr("help"+i,solar,target);
        }
        ui.line(7,180,300);
        ui.text(tr("stored",data.getLong("Bank"),data.getLong("Storage")),7,186,300,VIOLET);
        ui.text(tr("equip"+band),7,200,300,ICE);
        String tip=state.equals("normal")?(data.getInt("Sources")==0&&load==0?"empty":data.getInt("Loads")==0?"no_load":
            discharge>0?"backup":target>base?"dusk":"ok"):state;
        if(data.getInt("FuseCount")>0)tip="blown";
        else if(cooling)tip="cooling";
        ui.text(tr(tip.equals("cooling")?"diag.cooling_help":"tip_"+tip,data.getInt("Wait")),
            7,214,300,tip.equals("ok")?TEAL:AMBER);
        ui.finish();
        if(ui.hover!=null)g.renderTooltip(font,ui.hover,x,y);
    }
}
