package plan.sencly;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import static plan.sencly.ControlDeck.*;
import static plan.sencly.GridPhysics.History.LENGTH;

/** Live measurements are the last sixty complete ticks. The lower plots are labelled projections. */
final class GridScreen extends Screen{
    private static final int W=314,H=219;
    private CompoundTag data;
    private final ControlDeck ui=new ControlDeck();
    private int age;
    private static Component tr(String key,Object...args){return Component.translatable("grid.sencly."+key,args);}
    private GridScreen(CompoundTag data){super(tr("scope"));this.data=data;}
    static void receive(CompoundTag t){
        if(t==null||!t.hasUUID("Id")||t.getIntArray("Flow").length!=3*LENGTH+2)return;
        var mc=Minecraft.getInstance();
        if(t.getBoolean("Open"))mc.setScreen(new GridScreen(t));
        else if(mc.screen instanceof GridScreen s&&t.getUUID("Id").equals(s.data.getUUID("Id"))){s.data=t;s.age=0;}
    }
    @Override public boolean isPauseScreen(){return false;}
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
    @Override public void render(GuiGraphics g,int x,int y,float delta){
        int left=(width-W)/2,top=(height-H)/2;
        ui.start(g,left,top,W,H,x,y);
        int band=data.getInt("Band"),cap=GridPhysics.rating(band);
        String state=data.getString("State");
        int[] flow=data.getIntArray("Flow");
        int load=0,loss=0,discharge=0;
        ui.text(title,13,6,151,ICE);
        ui.text(tr(state),167,6,142,state.equals("normal")?TEAL:ROSE);
        ui.text(tr("line",GridPhysics.voltage(band),cap,data.getInt("Length")),7,24,163,BLUE);
        ui.text(tr("peers",data.getInt("Sources"),data.getInt("Loads")),172,24,135,FAINT);
        panel(g,7,53,180,40);
        for(int i=0;i<LENGTH;i++){
            int sx=7+i*3;
            if(i>=LENGTH-20){load+=flow[i];loss+=flow[i+LENGTH];discharge+=flow[i+LENGTH*2];}
            int h=scale(flow[i],cap,40);
            g.fill(sx,93-h,sx+2,93,TEAL);
            g.fill(sx,93-h,sx+2,93-h+scale(flow[i+LENGTH],cap,40),AMBER);
            g.fill(sx,93-scale(flow[i+LENGTH*2],cap,40),sx+2,93,VIOLET);
            if(x-left>=sx&&x-left<sx+3&&y-top>=53&&y-top<=93)
                ui.hover=tr("point",LENGTH-i,flow[i],flow[i+LENGTH],flow[i+2*LENGTH]);
        }
        load/=20;loss/=20;discharge/=20;
        ui.text(tr("trace",GridPhysics.current(load,band)),7,40,180,ICE);
        ui.text(tr("mean"),194,40,114,FAINT);
        ui.text(tr("sent",load),194,54,114,TEAL);
        ui.text(tr("lost",loss),194,68,114,AMBER);
        ui.text(tr("reserve",discharge),194,82,114,VIOLET);
        ui.line(7,99,300);
        int length=Math.max(128,data.getInt("Length"));
        int net=GridPhysics.deliver(cap,GridPhysics.efficiency(length,band,data.getBoolean("Insulated")));
        int target=flow[LENGTH*3]/LENGTH;
        int base=flow[LENGTH*3+1]/LENGTH,solar=data.getInt("Daylight");
        int day=Math.min(cap,base+solar);
        int range=Math.max(1,Math.max(day,target));
        for(int i=0;i<3;i++){
            int dx=7+102*i;
            panel(g,dx,119,96,35);
            ui.text(tr("plot"+i),dx,106,96,ICE);
            for(int j=0;j<32;j++){
                int v=switch(i){
                    case 0->(int)((long)cap*(j+1)/32);
                    case 1->GridPhysics.deliver(cap,GridPhysics.efficiency((int)(1+(long)(length-1)*j/31),band,data.getBoolean("Insulated")));
                    default->j>=8&&j<24?day:base;
                };
                int px=dx+j*3;
                g.fill(px,154-scale(v,i==2?range:cap,35),px+2,154,i==0?BLUE:i==1?TEAL:v>=target?TEAL:ROSE);
            }
            if(i==2){
                int mark=154-scale(target,range,35);
                g.fill(dx,mark,dx+96,mark+1,AMBER);
            }
            ui.text(i==0?tr("local",cap):i==1?tr("distant",length,net):tr("deficit",Math.max(0,target-base)),dx,158,96,i<2?BLUE:AMBER);
            if(x-left>=dx&&x-left<dx+96&&y-top>=109&&y-top<170)ui.hover=tr("help"+i,solar,target);
        }
        ui.line(7,171,300);
        ui.text(tr("stored",data.getLong("Bank"),data.getLong("Storage")),7,176,183,VIOLET);
        ui.text(tr(data.getBoolean("Severe")?"fuse_mode":"trip_mode",data.getInt("Heat")),193,176,114,AMBER);
        ui.text(tr("equip"+band),7,190,300,ICE);
        String tip=state.equals("normal")?(data.getInt("Sources")==0&&load==0?"empty":data.getInt("Loads")==0?"no_load":
            discharge>0?"backup":target>base?"dusk":"ok"):state;
        ui.text(tr("tip_"+tip,data.getInt("Wait")),7,203,300,tip.equals("ok")?TEAL:AMBER);
        ui.finish();
        if(ui.hover!=null)g.renderTooltip(font,ui.hover,x,y);
    }
}
