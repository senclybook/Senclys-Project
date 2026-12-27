package plan.sencly.outpost;

import java.util.ArrayList;
import java.util.List;

/** A clockwise bearing starts at north (-Z). Distances use the actual rounded landing offsets. */
final class RaidForecast {
    static final int[] WAVES={2,3,4}, SURGE={3,4,5,6,8};
    static final int FIRST=40, BETWEEN=36, PATROL=0, RUNNER=1, GUARD=2, LEADER=3, BREAKER=4, OVERLORD=5;
    record Contact(int site,int model) {}
    static int seconds(int steps) { return (steps+3)/4; }
    static int dx(int index) { return (int)Math.round(Math.cos(index*Math.PI/8)*14); }
    static int dz(int index) { return (int)Math.round(Math.sin(index*Math.PI/8)*14); }
    static int bearing(int dx,int dz) { return Math.floorMod((int)Math.round(Math.toDegrees(Math.atan2(dx,-dz))),360); }
    static int compass(int angle) { return ((angle+22)/45)%8; }
    static int distance(int dx,int dz) { return (int)Math.round(Math.hypot(dx,dz)); }

    static int model(boolean surge,boolean away,int wave,int i) {
        if (surge && wave==SURGE.length && i==0) return away?OVERLORD:LEADER;
        if (away && wave>=2 && i%3==1) return BREAKER;
        if ((surge||away) && wave>=3 && i%3==0) return GUARD;
        if ((surge||away) && wave>=2 && (i&1)==1) return RUNNER;
        return PATROL;
    }

    /** Fill distinct reachable pads before sharing one. The same plan drives preview and spawn. */
    static List<Contact> wave(boolean surge,boolean away,int wave,int mask) {
        int[] counts=surge?SURGE:WAVES;
        if (wave<1 || wave>counts.length || (mask&65535)==0) return List.of();
        int used=0, n=counts[wave-1];
        var result=new ArrayList<Contact>(n);
        for(int i=0;i<n;i++) {
            int first=-1;
            for(int j=0;j<16;j++) {
                int pad=(wave*3+16*i/n+j)%16;
                if ((mask&(1<<pad))==0) continue;
                if (first<0) first=pad;
                if ((used&(1<<pad))==0) { first=pad; break; }
            }
            used|=1<<first;
            result.add(new Contact(first,model(surge,away,wave,i)));
        }
        return List.copyOf(result);
    }
}
