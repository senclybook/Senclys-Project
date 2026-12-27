package plan.sencly.stellaris;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import plan.sencly.*;
import plan.sencly.SectorAtlas.Planet;

/** Top-down orbital plot. Only the server can approve and record a flight plan. */
final class ChartScreen extends Screen {
    private static final int W=312,H=222,CX=87,CY=106,BLUE=0xff73caf1,ICE=0xffe0eff6,
        FAINT=0xff81a0bd,AMBER=0xffffbb65,GREEN=0xff68e0c2;
    private static final int TAB_X=128;
    // Fit the outermost orbit and its hover target inside the 159 px chart.
    private double mapScale(){
        var star=planet.star();
        double extent=atlas.gasGiant(star.index()).map(g->g.orbit(star)).orElse(0.0);
        for(var p:atlas.planets())if(p.system()==star.index())extent=Math.max(extent,p.orbit());
        return 68.0/Math.max(1,extent);
    }
    private int tabStride(){return Math.max(32,(W-TAB_X-4)/Math.max(1,atlas.stars().size()));}
    private int gx(SectorAtlas.GasGiant gg,SectorAtlas.Star s){return CX+(int)Math.round((gg.x()-s.x())*mapScale());}
    private int gy(SectorAtlas.GasGiant gg,SectorAtlas.Star s){return CY+(int)Math.round((gg.z()-s.z())*mapScale());}
    private final FlightChart.View view;
    private final SectorAtlas atlas;
    private Planet planet;
    private int left,top;
    private static Component tr(String label,Object... args){return Component.translatable("chart.sencly."+label,args);}
    private ChartScreen(FlightChart.View view){
        super(tr("title"));this.view=view;atlas=new SectorAtlas(view.seed());
        planet=atlas.slot(atlas.active(view.pick())?view.pick():1);
    }
    static void open(FlightChart.View view){
        WorldAtlas.syncClient(view.seed());Minecraft.getInstance().setScreen(new ChartScreen(view));
    }
    @Override protected void init(){left=(width-W)/2;top=(height-H)/2;}
    @Override public boolean isPauseScreen(){return false;}
    private int px(Planet p){return CX+(int)Math.round((p.x()-p.star().x())*mapScale());}
    private int py(Planet p){return CY+(int)Math.round((p.z()-p.star().z())*mapScale());}
    private static void disc(GuiGraphics g,int x,int y,int radius,int c){
        for(int dy=-radius;dy<=radius;dy++){
            int w=(int)Math.sqrt(radius*radius-dy*dy);g.fill(x-w,y+dy,x+w+1,y+dy+1,c);
        }
    }
    private Planet detect(int x,int y){
        Planet match=null;
        double best=8;
        for(var p:atlas.planets())if(p.system()==planet.system()){
            double distance=Math.hypot(px(p)-x,py(p)-y);
            if(distance<best){best=distance;match=p;}
        }
        return match;
    }
    private static void ring(GuiGraphics g,int radius,int color){
        for(int point=0;point<radius*3;point++){
            double a=Math.PI*2*point/(radius*3.0);
            int x=CX+(int)Math.round(radius*Math.cos(a)),y=CY+(int)Math.round(radius*Math.sin(a));
            g.fill(x,y,x+1,y+1,color);
        }
    }
    private void label(GuiGraphics g,Component text,int x,int y,int width,int color){
        String s=text.getString();int length=font.width(s);
        float zoom=Math.min(1f,width/(float)Math.max(1,length));
        g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(zoom,zoom,1);g.drawString(font,s,0,0,color,false);g.pose().popPose();
    }
    private boolean enabled(){
        return (view.available()&(1<<planet.slot()))!=0&&(view.warp()||planet.system()==0);
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float dt){
        int mx=mouseX-left,my=mouseY-top;
        g.pose().pushPose();g.pose().translate(left,top,0);
        g.fill(0,0,W,H,0xff081724);g.renderOutline(0,0,W,H,0xff406784);
        g.fill(6,6,9,18,GREEN);label(g,title,14,8,110,ICE);
        int ts=tabStride();
        for(int i=0;i<atlas.stars().size();i++){
            int x=TAB_X+i*ts;
            var st=atlas.stars().get(i);
            boolean sel=i==planet.system();
            int bg=sel?(switch(st.starClass()){
                case BLACK_HOLE -> 0xff3b1d52;
                case NEUTRON_STAR -> 0xff2b386b;
                case BLUE_GIANT -> 0xff164875;
                case RED_DWARF -> 0xff5a2626;
                default -> 0xff1d5269;
            }):0xff152b3c;
            g.fill(x,5,x+ts-2,20,bg);
            label(g,Component.literal(st.code()),x+2,9,ts-6,sel?ICE:FAINT);
        }
        g.fill(7,26,166,186,0xff05101b);
        for(int j=0;j<8;j++){
            g.fill(16+20*j,26,17+20*j,186,0xff122334);g.fill(7,36+20*j,166,37+20*j,0xff122334);
        }
        var hover=detect(mx,my);
        var star=planet.star();
        for(var p:atlas.planets())if(p.system()==planet.system())
            ring(g,(int)Math.round(p.orbit()*mapScale()),p==planet?0xff437590:0xff273e51);
        if(star.starClass()==SectorAtlas.StarClass.BLACK_HOLE){
            disc(g,CX,CY,8,0xff9b5cff);disc(g,CX,CY,6,0xffff9444);disc(g,CX,CY,4,0xff080510);
        }else{
            disc(g,CX,CY,8,0x454d4031);disc(g,CX,CY,5,0xff000000|star.color());
        }
        var giant=atlas.gasGiant(planet.system()).orElse(null);
        boolean hoverGiant=false;
        if(giant!=null){
            ring(g,(int)Math.round(giant.orbit(star)*mapScale()),0xff1e3344);
            int gx=gx(giant,star),gy=gy(giant,star);
            if(gx>=10&&gx<=162&&gy>=30&&gy<=182){
                g.fill(gx-8,gy,gx+9,gy+1,0xff000000|giant.kind().ring);
                disc(g,gx,gy,4,0xff000000|giant.kind().core);
                disc(g,gx-1,gy-1,2,0xff000000|giant.kind().band);
                hoverGiant=Math.hypot(gx-mx,gy-my)<9;
                if(hoverGiant)g.renderOutline(gx-7,gy-7,15,15,AMBER);
            }
        }
        var from=atlas.slot(view.origin());
        if(from.system()==planet.system()){
            for(int n=0;n<32;n++){
                int x=px(from)+(px(planet)-px(from))*n/32,y=py(from)+(py(planet)-py(from))*n/32;
                g.fill(x,y,x+1,y+1,n%2==0?GREEN:0xff398096);
            }
        }
        for(var p:atlas.planets()){
            if(p.system()!=planet.system())continue;
            int x=px(p),y=py(p);
            disc(g,x,y,4,0xff000000|p.landscape().ground);
            disc(g,x-1,y-1,2,0xff000000|p.landscape().sky);
            int frame=p==planet?GREEN:p==hover?ICE:0;
            if(frame!=0)g.renderOutline(x-6,y-6,13,13,frame);
            g.drawString(font,p.code().substring(p.code().length()-1),x+6,y-8,p==from?AMBER:ICE,false);
        }
        label(g,Component.literal(planet.code()),174,28,70,ICE);
        var survey=view.survey();
        label(g,NavText.landed(survey,planet),248,28,55,survey.landed(planet.slot())?GREEN:FAINT);
        label(g,Component.translatable(planet.landscape().key()),174,41,72,0xff000000|planet.landscape().sky);
        label(g,NavText.titanium(planet),248,41,55,planet.titanium()?AMBER:FAINT);
        label(g,Component.literal(planet.kelvin()+" K    "+planet.gravity()/1000.0+" g"),174,54,128,ICE);
        label(g,tr("atmo",planet.atmosphere()/10,planet.wind()/10),174,66,128,FAINT);
        label(g,NavText.operations(survey,planet,atlas),174,78,128,GREEN);
        g.fill(173,90,304,91,0xff263f53);
        label(g,tr(planet.home()?"home":"minerals"),174,96,127,BLUE);
        int row=0;
        for(var vein:planet.minerals()){
            if(row>=6)break;
            int y=107+row*10;
            label(g,Component.translatable(vein.key()),174,y,planet.home()?128:75,
                vein.exotic()||vein==SectorAtlas.Vein.PRISM?AMBER:ICE);
            if(!planet.home()){
                var site=PlanetSurface.near(planet,row);
                label(g,Component.literal(site.x()+" / "+site.z()),252,y,52,FAINT);
            }
            row++;
        }
        var cost=SectorAtlas.cruiseCost(from,planet)*2;
        label(g,NavText.rare(planet),174,168,130,AMBER);
        label(g,tr("reserve",cost,view.fuel()<0?"—":Integer.toString(view.fuel())),174,180,130,
            view.fuel()<cost&&view.fuel()>=0?AMBER:GREEN);
        label(g,tr("origin",from.code()),10,191,149,AMBER);
        label(g,tr("hint",FlightChart.key("chart")),10,205,149,FAINT);
        boolean over=mx>=173&&mx<305&&my>=191&&my<214;
        g.fill(173,191,305,214,enabled()?(over?0xff286975:0xff184658):0xff192a3b);
        label(g,tr(enabled()?"choose":planet.system()!=0&&!view.warp()?"locked":"offline"),181,198,116,enabled()?ICE:AMBER);
        g.pose().popPose();
        if(hover!=null)g.renderComponentTooltip(font,java.util.List.of(
            Component.literal(hover.code()+" · ").append(Component.translatable(hover.landscape().key())),
            Component.empty().append(NavText.landed(survey,hover)).append(" · ").append(NavText.titanium(hover)),
            NavText.rare(hover),NavText.operations(survey,hover,atlas),tr("light",hover.surfaceLight()/10)),mouseX,mouseY);
        else if(hoverGiant&&giant!=null){
            g.renderComponentTooltip(font,java.util.List.of(
                Component.literal(giant.code()+" · ").append(Component.translatable(giant.kind().key())),
                NavText.collectors(survey,giant.system()),NavText.text("gas_only")),mouseX,mouseY);
        }
        else if(my>=5&&my<21&&mx>=TAB_X&&mx<TAB_X+atlas.stars().size()*ts){
            int si=Math.min(atlas.stars().size()-1,(mx-TAB_X)/ts);
            var st=atlas.stars().get(si);
            g.renderTooltip(font,Component.literal(st.code()+" · ")
                .append(Component.translatable(st.starClass().key()))
                .append(Component.literal(" ("+(st.luminosity()/10)+"%)")),mouseX,mouseY);
        }
        else if(my>=178&&my<=190&&mx>=170)g.renderTooltip(font,tr("estimate"),mouseX,mouseY);
        else if(my>=165&&my<178&&mx>=170)g.renderTooltip(font,NavText.rare(planet),mouseX,mouseY);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button!=0)return super.mouseClicked(x,y,button);
        int mx=(int)x-left,my=(int)y-top;
        int ts=tabStride();
        if(my>=5&&my<21&&mx>=TAB_X&&mx<TAB_X+atlas.stars().size()*ts){
            int i=Math.min(atlas.stars().size()-1,(mx-TAB_X)/ts);
            for(var p:atlas.planets())if(p.system()==i){planet=p;break;}
            return true;
        }
        var hit=detect(mx,my);
        if(hit!=null){planet=hit;return true;}
        if(mx>=173&&mx<305&&my>=191&&my<214&&enabled()){
            PacketDistributor.sendToServer(new FlightChart.Select(planet.slot()));onClose();return true;
        }
        return super.mouseClicked(x,y,button);
    }
}
