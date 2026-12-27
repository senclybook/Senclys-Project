package plan.sencly.multiblock;

import java.util.*;
import static plan.sencly.multiblock.BuildPlanner.*;
import static plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.PreviewRules.Fault.*;

/** No game, registries or saves. Survey the exact cells that will change, including four rotations. */
public final class TierExpansionTest {
    private static final Pos AT=new Pos(-71,87,201);
    private static final String AIR="minecraft:air";
    private static int expansions;
    private static void check(boolean ok,Object detail){if(!ok)throw new AssertionError(detail);}
    private static Map<Pos,String> draw(Site site){
        var world=new HashMap<Pos,String>();
        site.slots().forEach((p,s)->{if(s.solid())world.put(p,s.preferredBlockId());});
        return world;
    }

    private static void upgrade(MultiblockBlueprint bp,Facing face,int base,int tier){
        var from=new Site(bp,AT,face,base);
        var to=new Site(bp,AT,face,tier);
        var old=from.slots();var next=to.slots();
        String name=bp.path()+" anchor "+bp.anchor()+" "+base+"→"+tier+" "+face;
        check(expandsInPlace(from,to),name);
        check(!expandsInPlace(to,from)&&!expandsInPlace(null,to),name);
        check(!expandsInPlace(from,new Site(bp,AT,Facing.values()[(face.ordinal()+1)%4],tier)),name);
        check(!expandsInPlace(from,new Site(bp,new Pos(0,0,0),face,tier)),name);
        var world=draw(from);
        var installed=Map.copyOf(world);
        Survey survey=p->world.getOrDefault(p,AIR);
        var probe=bp.validate(AT,null,survey);
        check(probe.formed()&&probe.tiers()==base&&probe.facing()==face,name+" base");
        var stock=new HashMap<>(bp.materials(tier,null,false));
        bp.materials(base,null,false).forEach((id,n)->stock.merge(id,-n,Integer::sum));
        stock.values().removeIf(n->n==0);
        check(stock.values().stream().allMatch(n->n>0),name+" reused materials");
        if(tier==base+1)check(deltaMaterials(bp,tier,SitePalette.AUTO).equals(stock),name+" JEI");
        var q=quote(to,from,null,survey,stock,false);
        check(q.ready()&&q.excess().isEmpty()&&q.required().equals(stock),name+" bill "+q.shortage());
        var changes=q.changes();
        check(!changes.isEmpty(),name+" empty");
        for(var row:q.lines()){
            Slot slot=next.get(row.pos());
            boolean added=slot.material()&&!old.containsKey(row.pos());
            check((row.state()==State.MISSING)==added,name+" replacement "+row);
            check(PreviewRules.delta(bp,base,tier,slot,row.state())==added,name+" projection "+row);
            check(!PreviewRules.delta(bp,base,tier,slot,State.PRESENT),name+" satisfied "+row);
            if(base+1==tier)check(isAddition(bp,tier,slot)==!old.containsKey(row.pos()),name+" slot "+slot);
        }
        var last=changes.getLast();
        for(var row:changes)if(row!=last)world.put(row.pos(),row.chosen());
        check(bp.validate(AT,face,survey).tiers()<tier,name+" premature promotion");
        world.put(last.pos(),"minecraft:chest");
        var blocked=quote(to,from,null,survey,stock,false);
        check(!blocked.ready()&&blocked.lines().stream().anyMatch(l->l.state()==State.OCCUPIED&&l.pos().equals(last.pos())),name);
        world.put(last.pos(),last.chosen());
        var result=bp.validate(AT,face,survey);
        check(result.formed()&&result.tiers()==tier&&result.facing()==face,name+" promotion");
        check(world.entrySet().containsAll(installed.entrySet()),name+" old part lost");
        check(quote(to,from,null,survey,Map.of(),false).changes().isEmpty(),name+" repeat charged");
        expansions++;
    }
    private static void legacy(MultiblockBlueprint bp,Facing face,int anchor){
        var original=bp.anchored(anchor);
        var world=draw(new Site(original,AT,face,anchor));
        BlockProbe probe=p->world.getOrDefault(p,AIR);
        check(!bp.validate(AT,face,probe).formed(),"old roof misread");
        var actual=bp.compatible(AT,probe);
        check(actual==original&&actual.anchor()==anchor&&actual.anchored(1)==bp,"old anchor "+bp.path());
        var checked=actual.validate(AT,null,probe);
        check(checked.formed()&&checked.tiers()==anchor&&checked.facing()==face,"old stack");
        if(anchor<bp.maxTiers())upgrade(actual,face,anchor,anchor+1);
        world.remove(AT);
        check(bp.compatible(AT,probe)==bp,"unverified legacy match");
    }
    private static void upgradedPort(){
        var from=new Site(INDUCTION_FURNACE,AT,Facing.NORTH,1);
        var to=new Site(INDUCTION_FURNACE,AT,Facing.NORTH,2);
        var world=draw(from);
        var port=new Pos(AT.x(),AT.y()-1,AT.z());
        world.put(port,POWER.getLast());
        var pinned=SitePalette.pin(INDUCTION_FURNACE,2,Map.of());
        var bill=deltaMaterials(INDUCTION_FURNACE,2,pinned);
        var q=quote(to,from,null,p->world.getOrDefault(p,AIR),bill,false,pinned);
        check(q.ready()&&q.required().equals(bill)&&q.excess().isEmpty(),"pinned replacement");
        check(q.lines().stream().anyMatch(l->l.pos().equals(port)&&l.state()==State.PRESENT&&l.chosen().equals(POWER.getLast())),"lost inlet");
        world.replaceAll((p,id)->id.equals(Role.HEAT_COIL.material)?"sencly:phase_coil":id);
        var phaseBill=new HashMap<>(bill);
        phaseBill.put("sencly:phase_coil",phaseBill.remove(Role.HEAT_COIL.material));
        var extension=quote(to,from,null,p->world.getOrDefault(p,AIR),phaseBill,false,pinned);
        check(extension.ready()&&extension.required().equals(phaseBill),"inherit installed winding");
        var newCoil=extension.changes().stream().filter(l->l.role()==Role.HEAT_COIL).findFirst().orElseThrow();
        world.put(newCoil.pos(),Role.HEAT_COIL.material);
        var mixed=quote(to,from,null,p->world.getOrDefault(p,AIR),phaseBill,false,SitePalette.AUTO);
        check(mixed.lines().stream().filter(l->l.state()==State.OCCUPIED).map(Line::pos).toList().equals(List.of(newCoil.pos())),"wrong coil highlighted");
        check(!PreviewRules.delta(INDUCTION_FURNACE,0,2,to.slots().get(newCoil.pos()),State.MISSING),"delta without base");
        check(!expandsInPlace(new Site(MATRIX_TOWER,AT,Facing.NORTH,1),new Site(MATRIX_TOWER,AT,Facing.NORTH,2)),"moving cap");
    }
    private static void freight(Facing face){
        var world=draw(new Site(INTERSTELLAR_TOWER,AT,face,3));
        var slots=new Site(INTERSTELLAR_TOWER,AT,face,3).slots();
        BlockProbe probe=p->world.getOrDefault(p,AIR);
        int n=0;
        for(var socket:TierBenefits.FREIGHT_SOCKETS){
            var p=face.toWorld(AT,socket.x(),socket.y(),socket.z());
            check(!slots.containsKey(p),"occupied freight slot");
            world.put(p,"minecraft:barrier");
            check(TierBenefits.freightCells(AT,face,probe)==n,"unloaded slot");
            world.put(p,Role.WORK_CELL.material);
            check(TierBenefits.freightCells(AT,face,probe)==++n,"cell count");
            check(INTERSTELLAR_TOWER.validate(AT,face,probe).tiers()==3,"optional socket");
        }
        check(TierBenefits.freightInput(16000,1,0)==16000&&TierBenefits.freightInput(16000,3,n)==56000,"transfer caps");
    }
    public static void main(String[] args){
        for(var face:Facing.values()){
            for(var bp:List.of(CHEMICAL_TOWER,INTERSTELLAR_TOWER,INDUCTION_FURNACE,LITHOGRAPHY_ARRAY,ORBITAL_LINE)){
                for(int tier=2;tier<=bp.maxTiers();tier++)upgrade(bp,face,tier-1,tier);
                upgrade(bp,face,1,3);
            }
            for(var bp:List.of(CHEMICAL_TOWER,ORBITAL_LINE))for(int i=2;i<=4;i++)legacy(bp,face,i);
            freight(face);
        }
        upgradedPort();
        check(PreviewRules.classify(Role.GLASS,false)==SHELL,"missing shell");
        check(PreviewRules.classify(Role.POWER_PORT,false)==PORT,"missing port");
        check(PreviewRules.classify(Role.AIR,true)==CLEARANCE,"clearance");
        check(PreviewRules.classify(Role.LIQUID_IN,true)==CONFLICT,"occupied port");
        check(PreviewRules.priority(State.OCCUPIED)<PreviewRules.priority(State.SHORT),"blocked priority");
        check(TierBenefits.cost(100,1)==100&&TierBenefits.cost(100,2)==92&&TierBenefits.cost(100,3)==84,"cost");
        check(TierBenefits.cost(1,3)==1&&TierBenefits.cost(0,3)==0,"rounding");
        check(TierBenefits.workCost(100,3,92)==92&&TierBenefits.workCost(100,3,0)==84,"running order");
        check(TierBenefits.workCost(100,3,1)==84,"invalid quoted price");
        for(int tier=1;tier<=3;tier++)check(TierBenefits.lanes(tier)==tier,"lanes");
        System.out.println("SENCLY_TIER_EXPANSION_PASS upgrades="+expansions+" legacy=24");
    }
}
