package plan.sencly.stellaris;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import plan.sencly.ControlDeck;
import plan.sencly.ConsoleTip;
import plan.sencly.SectorAtlas;
import plan.sencly.WorldAtlas;
import static plan.sencly.ControlDeck.*;
import static plan.sencly.stellaris.ChartViewport.*;

/** The client can inspect any visible orbit. Only the server can accept a planet as a destination. */
final class ChartScreen extends Screen {
    private final FlightChart.View view;
    private final SectorAtlas atlas;
    private final SectorAtlas.Planet from;
    private final Map<Integer,ChartReadout> cards=new HashMap<>();
    private Layout layout;
    private ChartViewport camera;
    private ChartPlot plot;
    private int left,top,selected;
    private long pickedAt;
    private int pressed=EMPTY;

    static Component tr(String key,Object... args){return Component.translatable("chart.sencly."+key,args);}
    private ChartScreen(FlightChart.View view){
        super(tr("title"));this.view=view;atlas=new SectorAtlas(view.seed());
        from=atlas.slot(atlas.active(view.origin())?view.origin():0);
        selected=atlas.active(view.pick())?view.pick():1;
    }
    static void open(FlightChart.View view){
        WorldAtlas.syncClient(view.seed());Minecraft.getInstance().setScreen(new ChartScreen(view));
    }
    @Override protected void init(){
        int system=camera==null?atlas.slot(selected).system():camera.system;
        layout=Layout.fit(width,height);left=(width-layout.width())/2;top=(height-layout.height())/2;
        focus(system,selected);
    }
    @Override public boolean isPauseScreen(){return false;}

    private void focus(int system,int id){
        camera=new ChartViewport(atlas,system,layout.field());
        plot=new ChartPlot(atlas,from,camera);
        cards.clear();
        for(var body:camera.bodies){
            int slot=body.id();
            cards.put(slot,slot==GAS?new ChartReadout(view,from,atlas.gasGiant(system).orElseThrow()):
                new ChartReadout(view,atlas,from,atlas.slot(slot)));
        }
        pressed=EMPTY;
        select(cards.containsKey(id)?id:camera.bodies.getFirst().id());
    }
    private void select(int id){selected=id;pickedAt=Util.getMillis();}
    private boolean enabled(){
        return selected>=0&&(view.available()&(1<<selected))!=0&&(view.warp()||camera.system==0);
    }
    private int tabAt(double x,double y){
        int count=atlas.stars().size();
        for(int i=0;i<count;i++)if(layout.tab(i,count).contains(x,y))return i;
        return -1;
    }
    private int detailY(){return layout.wide()?48:26;}
    private int detailH(){return layout.action().y()-detailY()-3;}

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float dt){
        long now=Util.getMillis();camera.advance(now);
        int mx=mouseX-left,my=mouseY-top;
        int hover=camera.held()||camera.moving()?EMPTY:plot.pick(mx,my);
        int tab=tabAt(mx,my);
        g.fill(0,0,width,height,VEIL);
        try(var panel=ControlDeck.enter(g,mouseX,mouseY)){
            g.pose().pushPose();g.pose().translate(left,top,0);
            try{
                frame(g,0,0,layout.width(),layout.height(),AMBER);
                heading(g,tab);
                plot.render(g,selected,hover,now);
                cards.get(selected).panel(g,layout.side(),detailY(),layout.width()-layout.side()-7,
                    detailH(),layout.wide(),enterProgress(pickedAt));
                footer(g,mx,my);
            }finally{g.pose().popPose();}
        }
        if(camera.held())return;
        if(hover!=EMPTY)cards.get(hover).popup(g,font,mouseX,mouseY,
            (x,y,r,b)->plot.occlusion(x-left,y-top,r-left,b-top));
        else if(tab>=0)hint(g,starInfo(atlas.stars().get(tab)),mouseX,mouseY);
        else if(inside(mx,my,layout.side(),detailY()+detailH()-12,layout.width()-layout.side()-7,12))
            hint(g,tr(selected==GAS?"estimate_gas":"estimate"),mouseX,mouseY);
        else if(inside(mx,my,layout.side(),detailY()+detailH()-24,layout.width()-layout.side()-7,12))
            hint(g,cards.get(selected).rare,mouseX,mouseY);
        else if(inside(mx,my,7,layout.height()-20,layout.field().w(),15))
            hint(g,tr("gesture_help",FlightChart.key("chart")),mouseX,mouseY);
    }
    private void hint(GuiGraphics g,Component value,int mx,int my){
        ConsoleTip.show(g,font,java.util.List.of(value),mx,my,BLUE,false,null);
    }
    private static Component starInfo(SectorAtlas.Star star){
        return Component.literal(star.code()+"  ·  ").append(Component.translatable(star.starClass().key()))
            .append(tr("luminosity",star.luminosity()/10));
    }
    private void heading(GuiGraphics g,int tab){
        fit(g,title,15,6,110,ICE);
        if(layout.wide()){
            fit(g,starInfo(atlas.stars().get(camera.system)),128,6,layout.width()-140,AMBER);
        }
        int count=atlas.stars().size();
        for(int i=0;i<count;i++){
            var box=layout.tab(i,count);
            boolean on=i==camera.system;
            button(g,box.x(),box.y(),box.w(),box.h(),Component.literal(atlas.stars().get(i).code()),
                on?TEAL:FAINT,tab==i,true);
            if(on)g.fill(box.x()+2,box.bottom()-2,box.right()-2,box.bottom(),TEAL);
        }
    }
    private void footer(GuiGraphics g,int mx,int my){
        int x=layout.field().x(),w=layout.field().w(),y=layout.field().bottom()+5;
        var readout=cards.get(selected);
        int hundredths=(int)Math.round(camera.zoom()*100);
        String zoom=hundredths/100+"."+(hundredths/10%10)+(hundredths%10)+"×";
        fit(g,Component.literal(zoom),x+1,y,36,TEAL);
        if(layout.wide()){
            // A scale bar whose length and value change together, in ship navigation metres.
            int unit=1;
            while(unit*camera.scale()<19)unit*=10;
            if(unit*camera.scale()>116)unit/=5;
            else if(unit*camera.scale()>52)unit/=2;
            int bar=(int)Math.round(unit*camera.scale()),start=x+40;
            g.fill(start,y+5,start+bar,y+6,BLUE);
            g.fill(start,y+2,start+1,y+7,BLUE);g.fill(start+bar-1,y+2,start+bar,y+7,BLUE);
            fit(g,Component.literal(unit+" m"),start+bar+4,y,w-45-bar,FAINT);
            fit(g,tr("origin",from.code()),layout.side()+2,y,layout.action().w()-3,AMBER);
            fit(g,selected==GAS?tr("orbit_distance"):tr("distance",readout.trip.distance(),readout.trip.fuel()),
                layout.side()+2,y+12,layout.action().w()-3,BLUE);
        }else fit(g,tr("origin",from.code()),x+39,y,w-39,AMBER);
        fit(g,tr("gestures"),x+1,y+12,w-1,FAINT);
        var a=layout.action();
        boolean ok=enabled();
        String key=selected==GAS?"orbit_only":ok?"choose":camera.system!=0&&!view.warp()?"locked":"offline";
        button(g,a.x(),a.y(),a.w(),a.h(),tr(key),ok?TEAL:AMBER,a.contains(mx,my),ok);
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        return camera.scroll(x-left,y-top,vertical,Util.getMillis())||super.mouseScrolled(x,y,horizontal,vertical);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        double mx=x-left,my=y-top;
        if(button==1&&layout.field().contains(mx,my)){
            camera.reset();pressed=EMPTY;ControlDeck.click();return true;
        }
        if(button!=0)return super.mouseClicked(x,y,button);
        int tab=tabAt(mx,my);
        if(tab>=0){
            focus(tab,EMPTY);ControlDeck.click();return true;
        }
        if(camera.begin(mx,my,Util.getMillis())){
            pressed=plot.pick(mx,my);return true;
        }
        if(layout.action().contains(mx,my)&&enabled()){
            ControlDeck.click();
            PacketDistributor.sendToServer(new FlightChart.Select(selected));onClose();return true;
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(button!=0||!camera.held())return super.mouseDragged(x,y,button,dx,dy);
        camera.drag(x-left,y-top,Util.getMillis());return true;
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        if(button!=0||!camera.held())return super.mouseReleased(x,y,button);
        double mx=x-left,my=y-top;
        long now=Util.getMillis();
        if(camera.end(mx,my,now)){
            int hit=plot.pick(mx,my);
            boolean blank=hit==EMPTY&&pressed==EMPTY&&Math.hypot(mx-camera.cx(),my-camera.cy())>9;
            if(camera.doubleTap(mx,my,blank,now))ControlDeck.click();
            else if(hit!=EMPTY&&hit==pressed){select(hit);ControlDeck.click();}
        }
        pressed=EMPTY;
        return true;
    }
}
