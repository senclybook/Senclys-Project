package plan.sencly.stellaris;

import java.io.*;
import java.util.*;
public class GalaxyTest {
    static void ok(boolean v) {if(!v) throw new AssertionError();}
    static void reject(Runnable r) {try {r.run(); throw new AssertionError();}catch(IllegalArgumentException expected){}}
    static class BadTerrain implements StarterGalaxy.Terrain {
        final Set<StarterGalaxy.Site> placed=new HashSet<>();
        public int accessible(StarterGalaxy.Planet p, StarterGalaxy.Site s){return placed.contains(s)?s.units():0;}
        public void reservePadDeposit(StarterGalaxy.Planet p,StarterGalaxy.Site s){placed.add(s);}
    }
    public static void main(String[] args) throws Exception {
        var layouts=new HashSet<StarterGalaxy.SystemPlan>();
        var salts=new HashSet<UUID>();
        for(int i=0;i<2048;i++) {
            long seed=i<1024?42:i==1024?Long.MIN_VALUE:i==1025?Long.MAX_VALUE:i;
            var id=StarterGalaxy.Identity.fresh(seed); ok(salts.add(id.salt()));
            var plan=StarterGalaxy.generate(id); ok(layouts.add(plan));
            var b=new ByteArrayOutputStream();
            id.write(new DataOutputStream(b));
            var saved=StarterGalaxy.Identity.load(new DataInputStream(new ByteArrayInputStream(b.toByteArray())),seed);
            ok(saved.equals(id) && StarterGalaxy.generate(saved).equals(plan));
            var h=plan.bodies().get(0); var f=plan.bodies().get(1);
            for(String key:"WOOD STONE COAL COPPER IRON ANDESITE REDSTONE GOLD DIAMOND WATER SAND CLAY CANE".split(" "))
                ok(h.has(StarterGalaxy.Resource.valueOf(key)));
            ok(!h.has(StarterGalaxy.Resource.TITANIUM) && f.has(StarterGalaxy.Resource.TITANIUM));
            ok(f.orbit()<=100 && plan.canFlyBeforeWarp("home","first") && plan.canFlyBeforeWarp("first","home"));
            ok(!plan.canFlyBeforeWarp("home","outer2"));
            var t=new BadTerrain();
            StarterGalaxy.verifyBeforeOpening(plan,t); ok(t.placed.size()>=14);
            StarterGalaxy.verifyBeforeOpening(plan,t);
            reject(()->StarterGalaxy.verifyBeforeOpening(plan,new BadTerrain(){
                public void reservePadDeposit(StarterGalaxy.Planet p, StarterGalaxy.Site s){}
            }));
            reject(()->new StarterGalaxy.SystemPlan(List.of(h,h,f)));
        }
        reject(()->new StarterGalaxy.Site(StarterGalaxy.Resource.IRON,Integer.MIN_VALUE,0,128));
        reject(()->new StarterGalaxy.Site(StarterGalaxy.Resource.IRON,16,0,-1));
        System.out.println("PASS 2048 distinct layouts incl. 1024 same-seed saves; reload, route, quotas, fallback, fail-closed, bounds");
    }
}
