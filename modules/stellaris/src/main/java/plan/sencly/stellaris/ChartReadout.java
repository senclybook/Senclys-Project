package plan.sencly.stellaris;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import plan.sencly.ConsoleInk;
import plan.sencly.ConsoleTip;
import plan.sencly.ControlDeck;
import plan.sencly.OrbitalCollector;
import plan.sencly.PlanetSurface;
import plan.sencly.SectorAtlas;
import plan.sencly.TeamTechScreen;
import plan.sencly.stellaris.ChartViewport.Trip;
import static plan.sencly.ControlDeck.*;
import static plan.sencly.stellaris.ChartScreen.tr;

/** A survey snapshot rendered inside the right-side holographic glass inspector card and hover popup. */
final class ChartReadout {
    private static final int AERO_CYAN=TeamTechScreen.AERO_CYAN;
    private static final int AERO_ORANGE=TeamTechScreen.AERO_ORANGE;
    private static final int HOLO_BORDER=0xFF27455E;

    private record Line(Component text,int ink,int pip){}
    private record Row(Line left,Component right) {}
    private final List<Component> preview=new ArrayList<>();
    private final List<Row> rows=new ArrayList<>();
    final Trip trip;
    final Component code,place,rare,budget;
    private final Component status,ore,conditions,weather,operations,heading;
    private final int statusInk,oreInk,fuelInk,emblemCore,emblemAccent;
    private final int amount,cap;
    private final Component light;
    private final boolean gas,hasRare,hasTitanium;

    ChartReadout(FlightChart.View view,SectorAtlas atlas,SectorAtlas.Planet from,SectorAtlas.Planet planet){
        gas=false;
        trip=Trip.to(from,planet);
        var survey=view.survey();
        code=Component.literal(planet.code());
        place=Component.translatable(planet.landscape().key());
        status=NavText.landed(survey,planet);
        statusInk=survey.landed(planet.slot())?AERO_CYAN:FAINT;
        hasTitanium=planet.titanium();
        ore=NavText.titanium(planet);oreInk=hasTitanium?AERO_ORANGE:FAINT;
        emblemCore=planet.landscape().ground;
        emblemAccent=planet.landscape().sky;
        conditions=Component.literal(planet.kelvin()+" K · "+planet.gravity()/1000.0+" g");
        weather=tr("atmo",planet.atmosphere()/10,planet.wind()/10);
        operations=NavText.operations(survey,planet,atlas);
        heading=tr(planet.home()?"home":"belts");
        light=tr("light",planet.surfaceLight()/10);
        boolean exoticFound=false;
        for(var v:planet.minerals()){
            if(rows.size()==6)break;
            boolean exotic=v.exotic()||v==SectorAtlas.Vein.PRISM;
            boolean ti=v==SectorAtlas.Vein.TITANIUM||v==SectorAtlas.Vein.IRONSAND;
            if(exotic)exoticFound=true;
            int pip=exotic?AMBER:ti?AERO_ORANGE:AERO_CYAN;
            int ink=exotic?AMBER:ti?0xFFFFD8A8:ICE;
            var site=PlanetSurface.near(planet,rows.size());
            rows.add(new Row(new Line(Component.translatable(v.key()),ink,pip),
                planet.home()?null:Component.literal(site.x()+" / "+site.z())));
        }
        hasRare=exoticFound;
        rare=NavText.rare(planet);
        int roundTrip=trip.fuel()*2;
        amount=view.fuel();cap=roundTrip;
        budget=tr("reserve",roundTrip,view.fuel()<0?"—":view.fuel());
        fuelInk=budgetColor(view,roundTrip);
        tip(code.copy().append("   ").append(place),ICE);
        tip(status.copy().append("  ·  ").append(ore).append("  ·  ").append(light),hasTitanium?AMBER:BLUE);
        tip(rare,AMBER);
        tip(operations,BLUE);
        tip(tr("oneway",trip.distance(),trip.fuel()),budgetColor(view,trip.fuel()));
    }

    ChartReadout(FlightChart.View view,SectorAtlas.Planet from,SectorAtlas.GasGiant giant){
        gas=true;
        hasRare=true;
        hasTitanium=false;
        trip=Trip.to(from,giant);
        boolean ice=giant.kind()==SectorAtlas.GasKind.ICE_GIANT;
        code=Component.literal(giant.code());
        place=tr(ice?"ice":"hydro");
        status=tr("orbital");statusInk=AERO_ORANGE;
        ore=tr("no_surface");oreInk=FAINT;
        emblemCore=giant.kind().core;
        emblemAccent=giant.kind().ring;
        conditions=tr("deploy",giant.deployRadius());
        weather=tr("body_radius",giant.radius());
        operations=NavText.collectors(view.survey(),giant.system());
        heading=tr("yield");
        light=null;
        amount=view.survey().collectors(giant.system());cap=OrbitalCollector.MAX_PER_GIANT;
        int hydrogen=ice?OrbitalCollector.H2_RATE_ICE:OrbitalCollector.H2_RATE_HYDRO;
        rows.add(new Row(new Line(tr("hydrogen"),ICE,AERO_CYAN),tr("liquid",hydrogen)));
        rows.add(new Row(new Line(tr(ice?"fire_ice":"deuterium"),ice?AMBER:ICE,ice?AMBER:BLUE),
            ice?tr("solid",OrbitalCollector.FIRE_ICE_RATE):tr("liquid",OrbitalCollector.D2_RATE_HYDRO)));
        rare=tr("deploy_hint");
        budget=tr("approach",trip.distance(),trip.fuel());
        fuelInk=budgetColor(view,trip.fuel());
        tip(code.copy().append("   ").append(place),ICE);
        tip(tr(ice?"ice_goods":"hydro_goods"),ice?AMBER:BLUE);
        tip(operations,AERO_CYAN);
        tip(NavText.text("gas_only"),FAINT);
        tip(budget,fuelInk);
    }

    private void tip(Component label,int color){preview.add(label.copy().withColor(color&0xffffff));}
    private static int budgetColor(FlightChart.View view,int need){
        return view.fuel()<0?FAINT:view.fuel()<need?AMBER:AERO_CYAN;
    }

    private static void miniPill(GuiGraphics g,int x,int y,int w,int h,Component text,int accent,int textCol){
        if(w<12)return;
        g.fill(x,y,x+w,y+h,0xCC06111F);
        g.renderOutline(x,y,w,h,(accent&0xFFFFFF)|0x88000000);
        g.fill(x+1,y+1,x+3,y+h-1,accent);
        fit(g,text,x+5,y+(h-8)/2,w-7,textCol);
    }

    void panel(GuiGraphics g,int x,int y,int width,int height,boolean wide,float ease){
        int pad=wide?7:5;
        int innerW=width-pad*2;
        int accent=gas?AERO_ORANGE:AERO_CYAN;

        g.pose().pushPose();
        g.pose().translate(x+pad,y+Math.round(3*(1-ease)),0);
        try{
            // 1. Target Identity Header with live mini planet/gas-giant emblem & atmosphere/ore pills
            int headerH=wide?32:26;
            g.fill(0,0,innerW,headerH,0xCC071322);
            g.renderOutline(0,0,innerW,headerH,(accent&0xFFFFFF)|0x90000000);
            g.fill(0,0,innerW,2,(accent&0xFFFFFF)|0xC0000000);

            int iconBox=wide?22:18;
            int iconY=(headerH-iconBox)/2;
            g.fill(4,iconY,4+iconBox,iconY+iconBox,0xE8040B15);
            g.renderOutline(4,iconY,iconBox,iconBox,(emblemAccent&0xFFFFFF)|0xB8000000);
            var ink=new ConsoleInk(g,4,iconY,4+iconBox,iconY+iconBox);
            double ex=4+iconBox*.5,ey=iconY+iconBox*.5;
            double er=wide?6.2:4.8;
            if(gas){
                ink.line(ex-er*1.5,ey+er*.4,ex+er*1.5,ey-er*.4,1.3,emblemAccent|0xFF000000);
                ink.disc(ex,ey,er,emblemCore|0xFF000000);
                ink.line(ex-er*1.5,ey+er*.4,ex+er*1.5,ey-er*.4,0.85,emblemAccent|0xDD000000);
            }else{
                ink.halo(ex,ey,er+2.2,(emblemAccent&0xFFFFFF)|0x50000000);
                ink.disc(ex,ey,er,emblemCore|0xFF000000);
                ink.disc(ex-er*.28,ey-er*.28,er*.56,(emblemAccent&0xFFFFFF)|0xBB000000);
            }

            int tx=iconBox+9,tw=innerW-tx-4;
            int badgeW=Math.min(tw/2,Minecraft.getInstance().font.width(status)+10);
            fit(g,code,tx,wide?4:2,Math.max(24,tw-badgeW-4),ICE);
            miniPill(g,tx+tw-badgeW,wide?3:2,badgeW,11,status,statusInk,statusInk);

            int pillY=wide?17:14;
            int halfPill=(tw-3)/2;
            miniPill(g,tx,pillY,halfPill,11,place,emblemAccent|0xFF000000,ICE);
            miniPill(g,tx+halfPill+3,pillY,tw-halfPill-3,11,ore,hasTitanium?AERO_ORANGE:HOLO_BORDER,oreInk);

            int cy=headerH+(wide?5:3);

            // 2. Planetary Conditions & Operations Telemetry
            if(wide){
                int boxW=(innerW-4)/2;
                g.fill(0,cy,boxW,cy+15,0xA806101D);
                g.renderOutline(0,cy,boxW,15,0x8824425B);
                fit(g,conditions,4,cy+4,boxW-8,ICE);
                g.fill(boxW+4,cy,innerW,cy+15,0xA806101D);
                g.renderOutline(boxW+4,cy,innerW-boxW-4,15,0x8824425B);
                fit(g,weather,boxW+8,cy+4,innerW-boxW-12,BLUE);
                cy+=18;

                if(light!=null){
                    fit(g,light,2,cy,boxW-2,FAINT);
                }else{
                    meter(g,2,cy+1,boxW-8,6,amount,cap,AERO_ORANGE);
                }
                fit(g,operations,boxW+4,cy,innerW-boxW-4,AERO_CYAN);
                cy+=13;
            }else{
                fit(g,conditions.copy().append(" · ").append(weather),1,cy,innerW-2,ICE);
                cy+=10;
                fit(g,operations,1,cy,innerW-2,AERO_CYAN);
                cy+=11;
            }

            // 3. Reserve bottom space cleanly for Rare Minerals pill + Fuel/Distance telemetry block
            int rareH=wide?14:12;
            int fuelH=wide?26:14;
            int footerTop=height-rareH-fuelH-(wide?6:4);

            // 4. Mineral Veins / Orbital Yield Table
            int valueWidth=gas?(wide?74:54):(wide?72:46);
            boolean coordinates=!gas&&!rows.isEmpty()&&rows.getFirst().right()!=null;
            g.fill(0,cy+1,2,cy+8,AERO_ORANGE);
            fit(g,heading,6,cy,coordinates?innerW-valueWidth-8:innerW-6,FAINT);
            if(coordinates)fit(g,Component.literal("X / Z"),innerW-valueWidth,cy,valueWidth,BLUE);
            cy+=wide?11:10;

            int listAvail=Math.max(12,footerTop-cy-3);
            int rowCount=rows.size();
            int step=Math.clamp(listAvail/Math.max(1,rowCount),9,wide?13:10);
            int maxRows=Math.min(rowCount,Math.max(1,listAvail/step));
            for(int i=0;i<maxRows;i++){
                var row=rows.get(i);
                int rowY=cy+i*step;
                if((i&1)==0)g.fill(0,rowY-1,innerW,rowY+step-1,0x143CE6F2);
                // Jeweled mineral pip
                g.fill(2,rowY+2,6,rowY+6,0xCC040A12);
                g.fill(3,rowY+3,5,rowY+5,row.left.pip);
                fit(g,row.left.text,9,rowY,row.right==null?innerW-10:innerW-valueWidth-11,row.left.ink);
                if(row.right!=null)fit(g,row.right,innerW-valueWidth,rowY,valueWidth,FAINT);
            }

            // 5. Rare Minerals Badge
            int rareY=footerTop;
            int rareAccent=hasRare?AMBER:HOLO_BORDER;
            g.fill(0,rareY,innerW,rareY+rareH,hasRare?0xC8161C24:0x9807111E);
            g.renderOutline(0,rareY,innerW,rareH,(rareAccent&0xFFFFFF)|0x98000000);
            g.fill(1,rareY+1,3,rareY+rareH-1,rareAccent);
            fit(g,rare,6,rareY+(rareH-8)/2,innerW-9,hasRare?AMBER:FAINT);

            // 6. Fuel & Distance Telemetry Block
            int fuelY=rareY+rareH+(wide?4:2);
            g.fill(0,fuelY,innerW,fuelY+fuelH,0xCC06101D);
            g.renderOutline(0,fuelY,innerW,fuelH,(fuelInk&0xFFFFFF)|0x88000000);
            g.fill(1,fuelY+1,3,fuelY+fuelH-1,fuelInk);
            if(wide){
                Component distLine=gas?tr("orbit_distance"):tr("distance",trip.distance(),trip.fuel());
                fit(g,distLine,6,fuelY+3,innerW-10,BLUE);
                boolean gauge=!gas&&amount>=0&&cap>0&&Minecraft.getInstance().font.width(budget)<=innerW-58;
                fit(g,budget,6,fuelY+14,gauge?innerW-56:innerW-10,fuelInk);
                if(gauge)meter(g,innerW-48,fuelY+15,44,6,amount,cap,fuelInk);
            }else{
                fit(g,budget,6,fuelY+3,innerW-10,fuelInk);
            }
        }finally{g.pose().popPose();}

        if(ease<1){
            g.fillGradient(x,y,x+width,y+height,Math.round(115*(1-ease))<<24|0x10263A,
                Math.round(160*(1-ease))<<24|0x071220);
        }
    }

    void popup(GuiGraphics g,Font font,int mx,int my,ConsoleTip.Occlusion avoid){
        ConsoleTip.show(g,font,preview,mx,my,gas?AERO_ORANGE:AERO_CYAN,true,avoid);
    }
}
