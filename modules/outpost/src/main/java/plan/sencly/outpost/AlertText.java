package plan.sencly.outpost;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

final class AlertText {
    private static final String[] COMPASS={"N","NE","E","SE","S","SW","W","NW"};
    static MutableComponent text(String id,Object... args) {
        return Component.translatable("outpost.sencly.alert."+id,args);
    }
    static MutableComponent bearing(int x,int z) {
        int degrees=RaidForecast.bearing(x,z);
        String label=COMPASS[RaidForecast.compass(degrees)];
        return text("bearing",text("dir."+label),degrees,RaidForecast.distance(x,z));
    }
    static MutableComponent unit(int model,int count) {
        return text("unit."+model).append(" ×"+count);
    }
    static MutableComponent notice(Raid raid,List<BlockPos> sites) {
        if(sites.isEmpty())return text("lost");
        var report=text("wave",raid.wave+1,RaidForecast.seconds(raid.delay));
        int[] counts=new int[RaidForecast.OVERLORD+1];
        var unique=new java.util.LinkedHashSet<BlockPos>();
        for(int i=0;i<sites.size();i++) {
            counts[RaidForecast.model(raid.surge,raid.offworld,raid.wave+1,i)]++;
            unique.add(sites.get(i));
        }
        for(int i=0;i<counts.length;i++)if(counts[i]>0)report.append("  ").append(unit(i,counts[i]));
        boolean first=true;
        for(var pos:unique) {
            report.append(first?"\n":"  /  ").append(bearing(pos.getX()-raid.front.getX(),pos.getZ()-raid.front.getZ()));
            first=false;
        }
        return report;
    }
}
