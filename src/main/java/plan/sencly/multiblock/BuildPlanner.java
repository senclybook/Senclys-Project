package plan.sencly.multiblock;

import java.util.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.MultiblockBlueprint.isAir;

/** Immutable bill of changes. Supply, preview and execution all use this allocation. */
public final class BuildPlanner {
    private BuildPlanner(){}
    public enum State {
        PRESENT, MISSING, SHORT, OCCUPIED, DENIED, UNLOADED, RECOVER, REPLACE, ORIENTATION;
        public boolean blocked(){
            return this==OCCUPIED||this==DENIED||this==UNLOADED||this==ORIENTATION||this==SHORT;
        }
        public boolean change(){return this==MISSING||this==REPLACE||this==RECOVER;}
    }
    public record Site(MultiblockBlueprint blueprint,Pos origin,Facing facing,int tiers){
        public Site{
            if(tiers<1||tiers>blueprint.maxTiers())throw new IllegalArgumentException("Invalid tier");
        }
        public Map<Pos,Slot> slots(){
            var map=new LinkedHashMap<Pos,Slot>();
            for(Slot s:blueprint.slotsForTiers(tiers))map.put(s.place(origin,facing),s);
            return map;
        }
    }
    public record Line(Pos pos,Role role,String old,String chosen,State state){
        public Line with(String id,State s){return new Line(pos,role,old,id,s);}
    }
    public record Plan(List<Line> lines,Map<String,Integer> required,Map<String,Integer> excess,Map<String,Integer> shortage) {
        public boolean ready(){return lines.stream().noneMatch(l->l.state.blocked());}
        public List<Line> changes(){return lines.stream().filter(l->l.state.change()).toList();}
    }
    public interface Survey extends BlockProbe {
        default boolean allowed(Pos p){return true;}
        default boolean fits(Pos p,String material){return true;}
        default boolean orientable(Pos p,Set<Pos> body){return true;}
        default boolean reusable(Pos p){return true;}
        default boolean canUse(String id){return true;}
    }

    /** A previous site is supplied only after the controller has verified every one of its parts. */
    public static Plan quote(Site target,Site previous,Integer layer,Survey survey,Map<String,Integer> available,boolean free){
        return quote(target,previous,layer,survey,available,free,SitePalette.AUTO);
    }
    public static Plan quote(Site target,Site previous,Integer layer,Survey survey,Map<String,Integer> available,boolean free,
            SitePalette palette){
        if(!palette.valid(target.blueprint,target.tiers))throw new IllegalArgumentException("Selection does not fit this design");
        var slots=target.slots();
        var old=previous==null?Map.<Pos,Slot>of():previous.slots();
        var grid=new LinkedHashMap<Pos,Slot>(slots);
        if(layer==null)for(var e:old.entrySet())if(e.getValue().material())
            grid.putIfAbsent(e.getKey(),new Slot(0,0,0,Role.AIR));
        var body=new HashSet<Pos>();
        slots.forEach((p,s)->{if(s.solid())body.add(p);});
        Map<String,Integer> recovered=new LinkedHashMap<>();
        Map<String,Integer> needed=new LinkedHashMap<>();
        Map<String,Integer> remaining=new HashMap<>(available);
        Map<String,Integer> shortfall=new LinkedHashMap<>();
        var rows=new ArrayList<Line>();
        List<Integer> take=new ArrayList<>();
        String coil=null;
        int coilDemand=0;
        for(var e:grid.entrySet()){
            Slot s=e.getValue();Pos p=e.getKey();
            if(layer!=null&&s.ly()!=layer)continue;
            String actual=survey.blockAt(p),pin=palette.pinned(s);
            String want=pin==null?s.preferredBlockId():pin;
            State state;
            if(actual.equals("minecraft:barrier")&&!survey.allowed(p))state=State.UNLOADED;
            else if(target.blueprint.accepts(s,actual)&&(pin==null||pin.equals(actual))){
                if(s.material()&&!survey.canUse(actual)){
                    state=State.DENIED;want=actual;
                }else if(s.role()==Role.HEAT_COIL&&coil!=null&&!actual.equals(coil)){
                    state=State.OCCUPIED;want=coil;
                }else if(s.role().port()&&!survey.orientable(p,body))state=State.ORIENTATION;
                else {
                    if(s.role()==Role.HEAT_COIL)coil=actual;
                    state=State.PRESENT;want=actual;
                }
            }else if(!survey.allowed(p))state=State.DENIED;
            else if(s.role()==Role.CONTROLLER)state=State.OCCUPIED;
            else {
                boolean remove=!isAir(actual);
                Slot before=old.get(p);
                boolean reusable=before!=null&&before.material()&&previous.blueprint.accepts(before,actual)
                    &&survey.reusable(p);
                if(remove&&!reusable||s.solid()&&!survey.fits(p,want))state=State.OCCUPIED;
                else {
                    if(remove)recovered.merge(actual,1,Integer::sum);
                    if(s.solid()){
                        if(s.role()==Role.HEAT_COIL)coilDemand++;
                        take.add(rows.size());
                        state=remove?State.REPLACE:State.MISSING;
                    }else state=State.RECOVER;
                }
            }
            rows.add(new Line(p,s.role(),actual,want,state));
        }
        var pool=new HashMap<>(recovered);
        recovered.forEach((id,n)->remaining.merge(id,n,Integer::sum));
        // Use the smallest sets first. One physical hatch must not satisfy two flexible sockets.
        take.sort(Comparator.comparingInt(i->slots.get(rows.get(i).pos).options().size()));
        for(int index:take){
            var line=rows.get(index);Slot s=slots.get(line.pos);
            String selected=null;
            var pin=palette.pinned(s);
            for(String option:pin==null?s.options():List.of(pin)){
                if(coil!=null&&s.role()==Role.HEAT_COIL&&!coil.equals(option))continue;
                if(!survey.canUse(option))continue;
                if(selected==null)selected=option;
                if(free||remaining.getOrDefault(option,0)>=(s.role()==Role.HEAT_COIL?coilDemand:1)){
                    selected=option;break;
                }
            }
            if(selected==null){
                rows.set(index,line.with(line.chosen,State.DENIED));continue;
            }
            if(s.role()==Role.HEAT_COIL){coil=selected;coilDemand--;}
            State state=line.state;
            if(pool.getOrDefault(selected,0)>0)pool.merge(selected,-1,Integer::sum);
            else if(!free)needed.merge(selected,1,Integer::sum);
            if(!free&&remaining.merge(selected,-1,Integer::sum)<0){
                shortfall.merge(selected,1,Integer::sum);state=State.SHORT;
            }
            rows.set(index,line.with(selected,state));
        }
        pool.values().removeIf(n->n<=0);
        return new Plan(List.copyOf(rows),Collections.unmodifiableMap(needed),
            free?Map.of():Map.copyOf(pool),Collections.unmodifiableMap(shortfall));
    }
}
