package plan.sencly.stellaris;

import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import plan.sencly.ConsoleTrial;
import plan.sencly.SectorAtlas;
import plan.sencly.WorldAtlas;
import static plan.sencly.stellaris.ChartViewport.*;

/** Drive the real client, including one chart opened and selected through the integrated server. */
public final class ChartTrial {
    private ChartTrial(){}
    private static int phase,delay;
    private static double u,v;
    private static int anchorX,anchorY,plotted;
    private static long originalSeed;
    private static CompletableFuture<Integer> approved;
    private static ChartScreen screen;
    private static Object read(String name)throws Exception{
        var field=ChartScreen.class.getDeclaredField(name);
        field.setAccessible(true);return field.get(screen);
    }
    private static int picked()throws Exception{return (int)read("selected");}
    private static ChartViewport chart()throws Exception{return (ChartViewport)read("camera");}
    private static void check(boolean value,String label){if(!value)throw new AssertionError("Chart "+phase+" "+label);}
    private static Body body(int id)throws Exception{
        return chart().bodies.stream().filter(b->b.id()==id).findFirst().orElseThrow();
    }
    private static void tap(int x,int y){
        check(screen.mouseClicked(x,y,0),"mouse down");
        check(screen.mouseReleased(x,y,0),"mouse up");
    }
    private static void probe(Minecraft mc,long seed,int slot,boolean warp){
        ChartScreen.open(new FlightChart.View(seed,0,slot,4210,32767,new FlightChart.Survey(1,0,0,slot),warp));
        screen=(ChartScreen)mc.screen;
        delay=7;
    }
    private static void resize(Minecraft mc,int width,int height){
        mc.getWindow().setWidth(width);mc.getWindow().setHeight(height);mc.resizeDisplay();
    }
    public static boolean tick(Minecraft mc)throws Exception{
        if(delay-->0)return false;
        if(phase==0){
            check(mc.hasSingleplayerServer()&&mc.screen==null,"expected isolated client");
            var server=mc.getSingleplayerServer();
            originalSeed=WorldAtlas.get(server).seed();
            var id=mc.player.getUUID();
            server.execute(()->FlightChart.open(server.getPlayerList().getPlayer(id)));
            phase++;return false;
        }
        if(phase==1){
            if(!(mc.screen instanceof ChartScreen s))return false;
            screen=s;phase++;delay=7;return false;
        }
        if(phase==10){
            if(mc.screen==screen)throw new AssertionError("Select did not close chart");
            if(approved==null){
                var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
                approved=server.submit(()->FlightChart.survey(server.getPlayerList().getPlayer(id),WorldAtlas.get(server)).course());
                return false;
            }
            if(!approved.isDone())return false;
            if(approved.join()!=plotted){approved=null;return false;}
            ConsoleTrial.passStep("Chart selection reached server through existing flight_chart / plot_course exchange");
            probe(mc,172835L,1,true);
            phase++;return false;
        }
        check(mc.screen==screen,"unexpected screen");
        var c=chart();int left=(int)read("left"),top=(int)read("top");
        var layout=(Layout)read("layout");
        int cx=left+c.field.midX(),cy=top+c.field.midY();
        switch(phase){
            case 2 -> {
                check(c.zoom()==1&&picked()==1,"initial selection");
                check(!screen.mouseScrolled(left+layout.action().midX(),top+layout.action().midY(),0,1),"wheel leaked");
                anchorX=cx+30;anchorY=cy-24;
                u=(anchorX-left-c.cx())/c.scale();v=(anchorY-top-c.cy())/c.scale();
                check(screen.mouseScrolled(anchorX,anchorY,0,20),"zoom");
                delay=13;
            }
            case 3 -> {
                check(c.zoom()==3&&Math.abs((anchorX-left-c.cx())/c.scale()-u)<1e-5
                    &&Math.abs((anchorY-top-c.cy())/c.scale()-v)<1e-5,"focal point moved");
                ConsoleTrial.preview("chart-zoom",2,2);
            }
            case 4 -> {
                check(screen.mouseClicked(cx,cy,0)&&screen.mouseDragged(cx+28,cy+22,0,28,22)
                    &&screen.mouseReleased(cx+28,cy+22,0),"pan");
                check(picked()==1&&Math.abs(c.cx()-c.field.midX()+60-28)<.01,"drag selected target");
                delay=4;
            }
            case 5 -> {
                check(c.cx()>c.field.midX()-32,"inertia absent");
                check(screen.mouseClicked(cx,cy,1)&&c.zoom()==1&&c.cx()==c.field.midX(),"right click reset");
                check(screen.mouseScrolled(cx,cy,0,-14),"zoom out");
                delay=12;
            }
            case 6 -> {
                check(c.zoom()==.6,"minimum zoom");
                tap(left+c.field.x()+4,top+c.field.y()+4);tap(left+c.field.x()+4,top+c.field.y()+4);
                check(c.zoom()==1,"blank double click reset");
                var b=body(2);
                int x=left+(int)Math.round(c.x(b)),y=top+(int)Math.round(c.y(b));
                check(screen.mouseClicked(x,y,0)&&screen.mouseDragged(x+15,y+8,0,15,8)
                    &&screen.mouseReleased(x+15,y+8,0)&&picked()==1,"starting a pan on another body must not select it");
                screen.mouseClicked(cx,cy,1);
                check(((ChartPlot)read("plot")).pick(x-left,y-top)==2,"planet hover");
                ConsoleTrial.preview("chart-hover",x,y);
            }
            case 7 -> {
                var b=body(2);
                tap(left+(int)Math.round(c.x(b)),top+(int)Math.round(c.y(b)));
                check(picked()==2,"pin body");delay=6;
            }
            case 8 -> {
                var rect=layout.tab(1,4);
                check(screen.mouseClicked(left+rect.midX(),top+rect.midY(),0)&&chart().system==1,"change system");
                check(chart().zoom()==1&&picked()==5,"first planet in new system");
                delay=5;
            }
            case 9 -> {
                plotted=picked();
                check(screen.mouseClicked(left+layout.action().midX(),top+layout.action().midY(),0),"send course");
                delay=6;
            }
            case 11 -> ConsoleTrial.preview("chart-home",2,2);
            case 12 -> {
                var b=body(GAS);
                int x=left+(int)Math.round(c.x(b)),y=top+(int)Math.round(c.y(b));
                check(((ChartPlot)read("plot")).pick(x-left,y-top)==GAS,"gas hover");
                ConsoleTrial.preview("chart-gas-hover",x,y);
            }
            case 13 -> {
                var b=body(GAS);tap(left+(int)Math.round(c.x(b)),top+(int)Math.round(c.y(b)));
                check(picked()==GAS,"giant selection");
                check(!screen.mouseClicked(left+layout.action().midX(),top+layout.action().midY(),0)
                    &&mc.screen==screen,"gas giant must not generate a landing packet");
                ConsoleTrial.preview("chart-gas",2,2);
            }
            case 14 -> {
                for(int seed=0;seed<500;seed++){
                    var atlas=new SectorAtlas(seed);
                    var hole=atlas.planets().stream().filter(b->b.star().starClass()==SectorAtlas.StarClass.BLACK_HOLE
                        &&b.minerals().stream().anyMatch(SectorAtlas.Vein::exotic)).findFirst().orElse(null);
                    if(hole!=null){probe(mc,seed,hole.slot(),false);break;}
                }
                check(screen!=null&&picked()>=5,"black hole fixture");
            }
            case 15 -> {
                check(!screen.mouseClicked(left+layout.action().midX(),top+layout.action().midY(),0)
                    &&mc.screen==screen,"warp lock bypass");
                ConsoleTrial.preview("chart-black-hole",2,2);
            }
            case 16 -> {resize(mc,640,480);delay=8;}
            case 17 -> {
                check(!layout.wide()&&screen.width>=312&&screen.height>=222,"compact layout");
                ConsoleTrial.preview("chart-small",2,2);
            }
            case 18 -> {
                var r=layout.tab(0,4);
                check(screen.mouseClicked(left+r.midX(),top+r.midY(),0)&&chart().system==0,"compact tab");
                screen.keyPressed(GLFW.GLFW_KEY_ESCAPE,0,0);
                check(mc.screen==null,"close chart");
                WorldAtlas.syncClient(originalSeed);
                resize(mc,1120,684);
                ConsoleTrial.passStep("Chart: cursor zoom 0.6-3, pan and glide, both resets, click vs drag, two hovers, gas and warp guards, black hole, compact layout");
                return true;
            }
            default -> throw new AssertionError("phase "+phase);
        }
        phase++;return false;
    }
}
