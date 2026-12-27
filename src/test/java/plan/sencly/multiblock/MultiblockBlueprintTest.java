package plan.sencly.multiblock;

import java.util.*;
import static plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.BuildPlanner.*;

/** Check real drawings, including cumulative bills, not a second idealized shape. */
public final class MultiblockBlueprintTest {
    static final Pos ORIGIN=new Pos(-35,73,109);
    static final String AIR="minecraft:air";
    static String label;
    static void check(boolean ok,Object what){if(!ok)throw new AssertionError(label+" "+what);}
    static int total(Map<String,Integer> m){return m.values().stream().mapToInt(Integer::intValue).sum();}
    static Pos[] sides(Pos p){
        int x=p.x(),y=p.y(),z=p.z();
        return new Pos[]{new Pos(x+1,y,z),new Pos(x-1,y,z),new Pos(x,y-1,z),new Pos(x,y+1,z),
                new Pos(x,y,z+1),new Pos(x,y,z-1)};
    }
    static void drawing(Site site){
        var bp=site.blueprint();
        var slots=site.slots();
        check(slots.size()==bp.slotsForTiers(site.tiers()).size(),"two parts at same position");
        check(slots.get(ORIGIN).role()==Role.CONTROLLER,"controller");
        var world=new HashMap<Pos,String>();
        slots.forEach((pos,s)->{if(s.solid())world.put(pos,s.preferredBlockId());});
        var todo=new HashSet<>(world.keySet());
        var queue=new ArrayDeque<>(List.of(ORIGIN));todo.remove(ORIGIN);
        while(!queue.isEmpty())for(var p:sides(queue.removeFirst()))if(todo.remove(p))queue.add(p);
        check(todo.isEmpty(),"detached "+todo.stream().limit(3).toList());
        slots.forEach((pos,s)->{
            if(s.role().port())check(Arrays.stream(sides(pos)).anyMatch(k->!world.containsKey(k)),"sealed "+s);
        });
        var bill=bp.materials(site.tiers(),null,false);
        check(total(bill)+1==world.size(),"controller counted twice");
        var built=bp.validate(ORIGIN,site.facing(),p->world.getOrDefault(p,AIR));
        check(built.formed()&&built.facing()==site.facing()&&built.tiers()==site.tiers(),built.mismatches().stream().limit(2).toList());
        check(!bp.checkOrientation(ORIGIN,site.facing(),site.tiers(),
              p->p.equals(ORIGIN)?AIR:world.getOrDefault(p,AIR)).formed(),"missing controller");
        var empty=(Survey)(p->p.equals(ORIGIN)?bp.controllerId():AIR);
        var full=quote(site,null,null,empty,bill,false);
        check(full.ready() && full.required().equals(bill) && full.changes().size()==total(bill),"bill");
        var done=quote(site,null,null,p->world.getOrDefault(p,AIR),Map.of(),false);
        check(done.ready()&&done.changes().isEmpty()&&done.required().isEmpty(),"repair consumed stock");
        if(site.facing()!=Facing.NORTH)return;
        var byLayer=new HashMap<String,Integer>();
        for(int y:bp.layers(site.tiers())) {
            var layer=quote(site,null,y,empty,bill,false);
            check(layer.ready()&&layer.required().equals(bp.materials(site.tiers(),y,false)),"layer "+y);
            layer.required().forEach((k,v)->byLayer.merge(k,v,Integer::sum));
        }
        check(byLayer.equals(bill),"layer sum");
        var last=full.changes().getLast();
        var oneShort=new HashMap<>(bill);
        oneShort.merge(last.chosen(),-1,Integer::sum);
        var missing=quote(site,null,null,empty,oneShort,false);
        check(!missing.ready() && total(missing.shortage())==1,"last item");
        Survey protectedLast=new Survey(){
            public String blockAt(Pos pos){return empty.blockAt(pos);}
            public boolean allowed(Pos pos){return !pos.equals(last.pos());}
        };
        check(!quote(site,null,null,protectedLast,bill,true).ready(),"protected");
        check(!quote(site,null,null,p->p.equals(last.pos())?"minecraft:chest":empty.blockAt(p),bill,true).ready(),"obstruction");
        var pins=new EnumMap<Role,String>(Role.class);
        for(var s:slots.values())if(s.options().size()>1)pins.put(s.role(),s.options().getLast());
        var choice=SitePalette.pin(bp,site.tiers(),pins);
        check(choice.valid(bp,site.tiers()),"invalid alternative");
        var replacement=quote(site,null,null,empty,Map.of(),true,choice);
        check(replacement.ready(),"creative bill");
        var alt=new HashMap<String,Integer>();
        for(Line l:replacement.changes()){
            if(pins.containsKey(l.role()))check(l.chosen().equals(pins.get(l.role())),"pin "+l);
            alt.merge(l.chosen(),1,Integer::sum);
        }
        check(quote(site,null,null,empty,alt,false,choice).ready(),"alternate stock");
        check(quote(site,null,null,empty,alt,false).ready(),"automatic substitution");
        if(bp==INTERSTELLAR_TOWER) {
            check(world.size()==2827+78*(site.tiers()-1) && bp.dimensions(site.tiers()).equals("35×15×23"),"interstellar port size");
            for(int pad:new int[]{-11,11})for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++)
                for(int y=13;y<=19;y++)check(!slots.get(site.facing().toWorld(ORIGIN,pad+x,y,7+z)).solid(),"blocked berth");
        }
        if(bp==PLANETARY_TOWER)check(world.size()==489 && bp.dimensions(1).equals("9×9×13"),"planetary port size");
    }
    static void upgrade(MultiblockBlueprint bp){
        var before=new Site(bp.historic(),ORIGIN,Facing.WEST,1);
        var after=new Site(bp,ORIGIN,Facing.WEST,1);
        var world=new HashMap<Pos,String>();
        before.slots().forEach((p,s)->{if(s.solid())world.put(p,s.preferredBlockId());});
        var survey=(Survey)(p->world.getOrDefault(p,AIR));
        check(before.blueprint().validate(ORIGIN,Facing.WEST,survey).formed(),"old design");
        var quote=quote(after,before,null,survey,bp.materials(1,null,false),false);
        check(quote.ready(),quote.lines().stream().filter(l->l.state().blocked()).limit(3).toList());
        var accounting=new HashMap<String,Integer>();
        world.values().forEach(id->accounting.merge(id,1,Integer::sum));
        quote.required().forEach((id,n)->accounting.merge(id,n,Integer::sum));
        quote.excess().forEach((id,n)->accounting.merge(id,-n,Integer::sum));
        for(var step:quote.changes())if(isAir(step.chosen()))world.remove(step.pos());else world.put(step.pos(),step.chosen());
        world.values().forEach(id->accounting.merge(id,-1,Integer::sum));
        check(accounting.values().stream().allMatch(n->n==0),"migration stock "+accounting);
        check(bp.validate(ORIGIN,Facing.WEST,survey).formed(),"unusable conversion");
        var again=quote(after,null,null,survey,Map.of(),false);
        check(again.ready() && again.changes().isEmpty() && again.excess().isEmpty(),"repeat conversion");
    }
    public static void main(String[] args) {
        int stages=0,previous=0;
        for(var bp:ALL){
            label=bp.path();
            if(bp.historic()!=null){upgrade(bp);previous++;}
            check(byId(bp.id())==bp&&byId(bp.controllerId())==bp,"lookup");
            int pieces=0;
            for(int t=1;t<=bp.maxTiers();t++){
                int next=total(bp.materials(t,null,false));
                check(next>pieces,"growth");pieces=next;stages++;
                for(var f:Facing.values()){
                    label=bp.path()+"/"+t+"/"+f;
                    drawing(new Site(bp,ORIGIN,f,t));
                }
            }
        }
        check(ALL.size()>=18 && stages>=33 && previous>=10,"inventory "+ALL.size()+"/"+stages+"/"+previous);
    }
}
