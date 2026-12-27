package plan.sencly.stellaris;

import net.minecraft.network.chat.Component;
import plan.sencly.OrbitalCollector;
import plan.sencly.SectorAtlas;

/** The map and the cockpit report the same team visit and local deployment facts. */
final class NavText {
    private NavText(){}
    static Component text(String key,Object... args){
        return Component.translatable("stellaris.sencly.nav."+key,args);
    }
    static Component landed(FlightChart.Survey survey,SectorAtlas.Planet p){
        return Component.translatable(survey.landed(p.slot())?"chart.sencly.visited":"chart.sencly.new");
    }
    static Component titanium(SectorAtlas.Planet p){
        return text(p.titanium()?"titanium":"no_titanium");
    }
    static Component rare(SectorAtlas.Planet p){
        var list=Component.empty();
        int n=0;
        for(var v:p.minerals())if(v.exotic()||v==SectorAtlas.Vein.PRISM){
            if(n++>0)list.append(" / ");
            list.append(Component.translatable(v.key()));
        }
        return n==0?text("ordinary"):text("rare",list);
    }
    static Component posts(FlightChart.Survey survey,SectorAtlas.Planet p){
        return text("fronts",survey.posts(p.slot()));
    }
    static Component collectors(FlightChart.Survey survey,int system){
        return text("collectors",survey.collectors(system),OrbitalCollector.MAX_PER_GIANT);
    }
    static Component operations(FlightChart.Survey survey,SectorAtlas.Planet p,SectorAtlas atlas){
        return Component.empty().append(posts(survey,p)).append(" · ").append(atlas.gasGiant(p.system()).isPresent()
            ?collectors(survey,p.system()):text("no_giant"));
    }
}
