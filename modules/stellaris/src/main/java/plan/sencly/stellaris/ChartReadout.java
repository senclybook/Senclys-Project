package plan.sencly.stellaris;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import plan.sencly.ControlDeck;
import plan.sencly.ConsoleTip;
import plan.sencly.OrbitalCollector;
import plan.sencly.PlanetSurface;
import plan.sencly.SectorAtlas;
import plan.sencly.stellaris.ChartViewport.Trip;
import static plan.sencly.ControlDeck.*;
import static plan.sencly.stellaris.ChartScreen.tr;

/** A survey snapshot, shared by the transient pointer readout and the pinned inspector. */
final class ChartReadout {
    private record Line(Component text,int ink){}
    private record Row(Line left,Component right) {}
    private final List<Component> preview=new ArrayList<>();
    private final List<Row> rows=new ArrayList<>();
    final Trip trip;
    final Component code,place,rare,budget;
    private final Component status,ore,conditions,weather,operations,heading;
    private final int statusInk,oreInk,fuelInk;
    private final int amount,cap;
    private final Component light;
    private final boolean gas;

    ChartReadout(FlightChart.View view,SectorAtlas atlas,SectorAtlas.Planet from,SectorAtlas.Planet planet){
        gas=false;
        trip=Trip.to(from,planet);
        var survey=view.survey();
        code=Component.literal(planet.code());
        place=Component.translatable(planet.landscape().key());
        status=NavText.landed(survey,planet);
        statusInk=survey.landed(planet.slot())?TEAL:FAINT;
        ore=NavText.titanium(planet);oreInk=planet.titanium()?AMBER:FAINT;
        conditions=Component.literal(planet.kelvin()+" K   "+planet.gravity()/1000.0+" g");
        weather=tr("atmo",planet.atmosphere()/10,planet.wind()/10);
        operations=NavText.operations(survey,planet,atlas);
        heading=tr(planet.home()?"home":"belts");
        light=tr("light",planet.surfaceLight()/10);
        for(var v:planet.minerals()){
            if(rows.size()==6)break;
            var site=PlanetSurface.near(planet,rows.size());
            rows.add(new Row(new Line(Component.translatable(v.key()),v.exotic()||v==SectorAtlas.Vein.PRISM?AMBER:ICE),
                planet.home()?null:Component.literal(site.x()+" / "+site.z())));
        }
        rare=NavText.rare(planet);
        int roundTrip=trip.fuel()*2;
        amount=view.fuel();cap=roundTrip;
        budget=tr("reserve",roundTrip,view.fuel()<0?"—":view.fuel());
        fuelInk=budgetColor(view,roundTrip);
        tip(code.copy().append("   ").append(place),ICE);
        tip(status.copy().append("  ·  ").append(ore).append("  ·  ").append(light),planet.titanium()?AMBER:BLUE);
        tip(rare,AMBER);
        tip(operations,BLUE);
        tip(tr("oneway",trip.distance(),trip.fuel()),budgetColor(view,trip.fuel()));
    }

    ChartReadout(FlightChart.View view,SectorAtlas.Planet from,SectorAtlas.GasGiant giant){
        gas=true;
        trip=Trip.to(from,giant);
        boolean ice=giant.kind()==SectorAtlas.GasKind.ICE_GIANT;
        code=Component.literal(giant.code());
        place=tr(ice?"ice":"hydro");
        status=tr("orbital");statusInk=AMBER;
        ore=tr("no_surface");oreInk=FAINT;
        conditions=tr("deploy",giant.deployRadius());
        weather=tr("body_radius",giant.radius());
        operations=NavText.collectors(view.survey(),giant.system());
        heading=tr("yield");
        light=null;
        amount=view.survey().collectors(giant.system());cap=OrbitalCollector.MAX_PER_GIANT;
        int hydrogen=ice?OrbitalCollector.H2_RATE_ICE:OrbitalCollector.H2_RATE_HYDRO;
        rows.add(new Row(new Line(tr("hydrogen"),ICE),tr("liquid",hydrogen)));
        rows.add(new Row(new Line(tr(ice?"fire_ice":"deuterium"),ice?AMBER:ICE),
            ice?tr("solid",OrbitalCollector.FIRE_ICE_RATE):tr("liquid",OrbitalCollector.D2_RATE_HYDRO)));
        rare=tr("deploy_hint");
        budget=tr("approach",trip.distance(),trip.fuel());
        fuelInk=budgetColor(view,trip.fuel());
        tip(code.copy().append("   ").append(place),ICE);
        tip(tr(ice?"ice_goods":"hydro_goods"),ice?AMBER:BLUE);
        tip(operations,TEAL);
        tip(NavText.text("gas_only"),FAINT);
        tip(budget,fuelInk);
    }
    private void tip(Component label,int color){preview.add(label.copy().withColor(color&0xffffff));}
    private static int budgetColor(FlightChart.View view,int need){
        return view.fuel()<0?FAINT:view.fuel()<need?AMBER:TEAL;
    }
    void panel(GuiGraphics g,int x,int y,int width,int height,boolean wide,float ease){
        int side=width-10;
        ControlDeck.card(g,x,y,width,28,gas?AMBER:TEAL);
        g.pose().pushPose();
        g.pose().translate(x+6,y+3*(1-ease),0);
        int cut=side/2;
        fit(g,code,0,4,cut,ICE);
        fit(g,status,cut+3,4,side-cut-4,statusInk);
        fit(g,place,0,16,cut,BLUE);
        fit(g,ore,cut+3,16,side-cut-4,oreInk);
        if(wide){
            fit(g,conditions,0,33,cut,ICE);
            fit(g,weather,cut+3,33,side-cut-3,ICE);
            if(light!=null)fit(g,light,0,48,cut,FAINT);
            else meter(g,0,49,cut-10,6,amount,cap,AMBER);
            fit(g,operations,cut+3,48,side-cut-3,TEAL);
        }else{
            fit(g,conditions,0,31,side,ICE);
            fit(g,weather,0,41,side,FAINT);
            fit(g,operations,0,51,side,TEAL);
        }
        int step=Math.clamp((height-100)/Math.max(1,rows.size()),9,12);
        int valueWidth=gas?(wide?86:61):(wide?82:48);
        boolean coordinates=!gas&&rows.getFirst().right()!=null;
        section(g,0,63,coordinates?side-valueWidth-7:side,heading);
        if(coordinates)fit(g,Component.literal("X / Z"),side-valueWidth,63,valueWidth,BLUE);
        for(int i=0;i<rows.size();i++){
            var row=rows.get(i);
            int rowY=75+i*step;
            if(wide&&i%2==0)g.fill(-1,rowY-1,side,rowY+step-1,0x0f72c0ec);
            fit(g,row.left.text,0,rowY,row.right==null?side:side-valueWidth-2,row.left.ink);
            if(row.right!=null)fit(g,row.right,side-valueWidth,rowY,valueWidth,FAINT);
        }
        fit(g,rare,0,height-22,side,AMBER);
        boolean gauge=wide&&!gas&&amount>=0&&cap>0&&net.minecraft.client.Minecraft.getInstance().font.width(budget)<=side-52;
        fit(g,budget,0,height-11,gauge?side-51:side,fuelInk);
        if(gauge)meter(g,side-47,height-10,46,6,amount,cap,fuelInk);
        g.pose().popPose();
        if(ease<1)g.fillGradient(x,y,x+width,y+height,Math.round(119*(1-ease))<<24|0x10263a,
            Math.round(168*(1-ease))<<24|0x091625);
    }

    void popup(GuiGraphics g,Font font,int mx,int my,ConsoleTip.Occlusion avoid){
        ConsoleTip.show(g,font,preview,mx,my,gas?AMBER:TEAL,true,avoid);
    }
}
