package plan.sencly.multiblock;

import java.util.*;
import java.util.function.BiConsumer;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;

/** Floor y=0 sits one block below the controller. Positive z runs into the factory. */
final class FactoryShapes {
    private FactoryShapes(){}
    private static final class Plan {
        final Map<Pos,Role> sites=new LinkedHashMap<>();
        int band;
        void at(int x,int y,int z,Role role){sites.put(new Pos(x,y-1,z),role);}
        void box(int x,int y,int z,int X,int Y,int Z,Role role){
            for(int h=y;h<=Y;h++)for(int i=x;i<=X;i++)for(int j=z;j<=Z;j++)at(i,h,j,role);
        }
        void post(int x,int z,int first,int last,Role role){box(x,first,z,x,last,z,role);}
        void disc(int x,int y,int z,int radius,int cut,Role wall,Role core){
            for(int i=-radius;i<=radius;i++)for(int j=-radius;j<=radius;j++){
                int sum=Math.abs(i)+Math.abs(j), max=Math.max(Math.abs(i),Math.abs(j));
                if(sum>2*radius-cut)continue;
                boolean rim=max==radius||sum==2*radius-cut;
                if(rim||core!=null)at(x+i,y,z+j,rim?wall:core);
            }
        }
        void face(int band){
            this.band=band;
            at(0,1,0,CONTROLLER);
            at(-1,1,0,INLET);
            at(1,1,0,OUTLET);
            at(0,0,0,POWER_PORT);
            at(-1,0,0,SERVICE);
            at(1,0,0,BUS);
        }
        void valves(int radius,int z){
            at(-radius,1,z,LIQUID_IN);at(radius,1,z,LIQUID_OUT);
            at(-radius,1,z+1,GAS_IN);at(radius,1,z+1,GAS_OUT);
        }
        List<Slot> finish(String id) {
            List<Slot> slots=new ArrayList<>(sites.size());
            for(var e:sites.entrySet()){
                Pos p=e.getKey(); Role role=e.getValue();
                String material=switch(role){
                    case CONTROLLER -> "sencly:"+id;
                    case POWER_PORT -> MultiblockBlueprint.POWER.get(band);
                    default -> role.material;
                };
                slots.add(new Slot(p.x(),p.y(),p.z(),role,material));
            }
            slots.sort(Comparator.comparingInt(Slot::ly).thenComparingInt(Slot::lz).thenComparingInt(Slot::lx));
            return slots;
        }
    }
    private static MultiblockBlueprint make(String name,int tiers,BiConsumer<Plan,Integer> draw){
        String controller=switch(name){
            case "matrix_tower" -> "matrix_lab";
            case "chemical_tower" -> "chemical_reactor";
            case "artificial_star" -> "stellar_generator";
            default -> name;
        };
        return MultiblockBlueprint.design(name,controller,tiers,t->{
            var p=new Plan();draw.accept(p,t);return p.finish(controller);
        });
    }

    static MultiblockBlueprint tower(boolean chemical){return tower(chemical,1);}
    // Pre-extension towers had a movable cap. Freeze it at its installed height.
    static MultiblockBlueprint tower(boolean chemical,int anchor){
        return make(chemical?"chemical_tower":"matrix_tower",4,(p,t)->{
            p.disc(0,0,2,2,1,BEAM,CASING);
            if(!chemical){
                p.disc(0,1,2,2,1,CASING,CASING);
                for(int n=0;n<t;n++) {
                    int y=2+n*2;
                    p.disc(0,y,2,2,1,GLASS,CASING);
                    p.disc(0,y+1,2,2,1,BEAM,CASING);
                    p.post(0,2,y,y+1,LIFT);
                    p.post(0,4,y,y+1,BUS);
                    for(int dx:new int[]{-2,2})p.at(dx,y,2,BEAM);
                }
                p.disc(0,t*2+2,2,1,0,CASING,LIFT);
                p.at(0,t*2+3,2,GUIDE);
            }else{
                p.disc(0,1,2,2,1,CHEM_CASING,PIPE_RACK);
                p.disc(0,2,2,2,1,CHEM_CASING,COLUMN);
                for(int dx:new int[]{-2,2})p.at(dx,2,2,GLASS);
                p.disc(0,3,2,2,2,BEAM,CHEM_CASING);
                int sections=Math.min(t,anchor);
                for(int n=0;n<sections;n++) {
                    int y=4+n*2;
                    p.disc(0,y,2,1,0,CHEM_CASING,COLUMN);
                    p.at(0,y,1,GLASS);
                    p.disc(0,y+1,2,1,0,BEAM,COLUMN);
                }
                int cap=4+sections*2;
                p.disc(0,cap,2,1,0,CHILLER,DUCT);
                for(int x:new int[]{-2,2})p.post(x,2,3,cap-1,PIPE_RACK);
                p.at(0,cap+1,2,DUCT);
                p.valves(2,2);
                // A separate jacket and tray sit over the previous exhaust. No cap is moved.
                for(int n=sections;n<t;n++){
                    int y=cap+2+(n-sections)*4;
                    for(int x:new int[]{-2,2}){
                        p.post(x,2,y-2,y+1,PIPE_RACK);
                        p.at(x,y,1,x<0?LIQUID_IN:LIQUID_OUT);
                    }
                    p.disc(0,y,2,1,0,CHEM_CASING,COLUMN);
                    p.at(0,y,1,GLASS);
                    p.disc(0,y+1,2,1,0,BEAM,COLUMN);
                    p.disc(0,y+2,2,1,0,CHILLER,DUCT);
                    p.at(0,y+3,2,DUCT);
                }
            }
            p.face(0);
        });
    }

    static MultiblockBlueprint furnace(boolean blast){
        return make(blast?"blast_stack":"induction_furnace",blast?1:3,(p,t)->{
            if(!blast){
                p.disc(0,0,2,2,1,BEAM,CASING);
                p.disc(0,1,2,2,1,LINING,CASING);
                p.disc(0,2,2,1,0,HEAT_COIL,AIR);
                p.disc(0,3,2,1,0,LINING,AIR);
                p.at(0,3,1,GLASS);
                for(int s:new int[]{-2,2})p.post(s,2,2,3,BUS);
                p.disc(0,4,2,1,1,CHILLER,DUCT);
                p.at(0,1,4,DUCT);
                p.face(0);
                annexes(p,t,false);
            }else{
                p.disc(0,0,3,3,2,BEAM,LINING);
                for(int y=1;y<=3;y++)p.disc(0,y,3,3,2,y==2?BEAM:LINING,LINING);
                for(int y=4;y<=8;y++)p.disc(0,y,3,2,1,y==5?HEAT_COIL:y==7?BEAM:LINING,LINING);
                p.disc(0,9,3,1,0,LINING,DUCT);
                p.disc(0,10,3,1,1,CHILLER,DUCT);
                for(int s:new int[]{-1,1}){
                    p.post(3*s,3,1,9,PIPE_RACK);
                    p.at(2*s,9,3,DUCT);
                    p.post(2*s,1,1,4,BEAM);
                    p.at(s,3,0,GLASS);
                }
                p.valves(3,3);p.face(2);
            }
        });
    }
    static MultiblockBlueprint optics(){
        return make("lithography_array",3,(p,t)->{
            p.box(-2,0,0,2,0,4,CLEAN_CASING);
            for(int y=1;y<=2;y++){
                p.disc(0,y,2,2,1,y==1?CLEAN_CASING:GLASS,AIR);
                for(int s:new int[]{-1,1})p.at(s*2,y,2,OPTICS);
            }
            p.disc(0,3,2,2,1,CLEAN_CASING,FILTER);
            p.box(-1,4,1,1,4,3,CLEAN_CASING);
            for(int z=1;z<=3;z++){
                p.at(0,4,z,CHILLER);
                p.at(0,0,z,BUS);
            }
            p.at(0,1,4,SERVICE);
            p.face(1);
            annexes(p,t,true);
        });
    }
    // One self-contained process bay on the left, then its mirror on the right.
    private static void annexes(Plan p,int tiers,boolean clean){
        for(int n=1;n<tiers;n++){
            int x=n==1?-4:4;
            p.disc(x,0,2,1,0,clean?CLEAN_CASING:BEAM,BUS);
            p.disc(x,1,2,1,0,clean?CLEAN_CASING:LINING,clean?OPTICS:CASING);
            p.at(x,0,1,POWER_PORT);
            p.at(x,1,1,n==1?INLET:OUTLET);
            p.disc(x,2,2,1,0,clean?GLASS:HEAT_COIL,AIR);
            p.disc(x,3,2,1,0,clean?CLEAN_CASING:LINING,clean?FILTER:AIR);
            p.at(x,3,1,GLASS);
            if(clean)p.at(x,2,3,OPTICS);
            p.disc(x,4,2,1,1,CHILLER,clean?FILTER:DUCT);
        }
    }
    static MultiblockBlueprint line(){return line(1);}
    static MultiblockBlueprint line(int anchor){
        return make("orbital_line",4,(p,t)->{
            int last=4+t*3;
            p.box(-2,0,0,2,0,last,LOGISTICS_CASING);
            for(int z=1;z<=last;z++){
                p.at(0,1,z,LINE_RAIL);
                p.at(0,2,z,AIR);
                p.at(0,3,z,AIR);
                for(int s:new int[]{-1,1}){
                    p.at(s,1,z,LOGISTICS_CASING);
                    p.at(s*2,1,z,z%3==2?BUS:BEAM);
                    if(z%3==2){
                        p.post(2*s,z,2,4,BEAM);
                        p.at(s,3,z,ARM);
                        p.at(s,4,z,WORK_CELL);
                        p.at(0,4,z,CHILLER);
                    }else if(z<last)p.at(s,2,z,GLASS);
                }
            }
            p.box(-2,1,0,2,1,0,BEAM);p.face(1);
            p.at(1,1,2,LINE_RAIL);
            // Keep each old loading bay and power connection as an intermediate station.
            for(int z=4+3*Math.min(anchor,t);z<=last;z+=3){
                p.at(0,1,z,OUTLET);
                p.at(0,0,z,POWER_PORT);
            }
        });
    }
    static MultiblockBlueprint mine(){
        return make("mining_field",1,(p,t)->{
            p.disc(0,0,4,4,2,BEAM,DECK);
            p.disc(0,0,4,2,1,CONVEYOR,AIR);
            for(int s:new int[]{-1,1}) {
                for(int z:new int[]{1,7}){
                    p.post(s*3,z,1,4,BEAM);p.at(s*3,5,z,GUIDE);
                }
                p.box(s*3,4,1,s*3,4,7,LINE_RAIL);
                p.at(4*s,1,4,OUTLET);
            }
            p.box(-3,4,4,3,4,4,BEAM);
            p.box(-2,5,4,2,5,4,CONVEYOR);
            for(int x:new int[]{-2,0,2}){
                p.post(x,4,2,3,LIFT);p.at(x,1,4,WORK_CELL);
            }
            p.box(-2,1,0,2,1,0,LOGISTICS_CASING);p.face(2);
        });
    }
    static MultiblockBlueprint washer(){
        return make("wash_plant",1,(p,t)->{
            p.box(-3,0,0,3,0,4,CASING);
            p.box(-2,1,0,2,1,0,BEAM);
            for(int s:new int[]{-1,1}){
                p.disc(s*2,1,2,1,0,CHEM_CASING,COLUMN);
                p.disc(s*2,2,2,1,0,s>0?GLASS:BEAM,COLUMN);
                p.disc(s*2,3,2,1,1,s>0?BEAM:GLASS,DUCT);
            }
            p.box(0,1,1,0,2,3,PIPE_RACK);
            p.box(-2,4,2,2,4,2,PIPE_RACK);
            p.valves(3,2);p.face(0);
        });
    }
    static MultiblockBlueprint reactors(){
        return make("reaction_plant",1,(p,t)->{
            p.box(-4,0,1,4,0,6,CHEM_CASING);
            p.box(-2,0,0,2,1,0,BEAM);
            for(int s:new int[]{-1,1}) {
                int h=s>0?5:7;
                for(int y=1;y<=h;y++)
                    p.disc(s*2,y,3,2,1,y%3==0?BEAM:CHEM_CASING,COLUMN);
                p.disc(s*2,h+1,3,1,0,CHILLER,DUCT);
                p.at(s*2,2,1,GLASS);
                p.post(s*2,5,1,h,PIPE_RACK);
                p.post(s*2,6,1,3,DUCT);
                p.at(s*2,1,6,s>0?LIQUID_OUT:LIQUID_IN);
            }
            p.box(-2,6,3,2,6,3,PIPE_RACK);
            p.valves(4,3);p.face(2);
        });
    }
    static MultiblockBlueprint fractionator(){
        return make("fractionator",4,(p,t)->{
            int top=t*3+5;
            p.disc(0,0,3,3,2,BEAM,CHEM_CASING);
            for(int y=1;y<=3;y++)p.disc(0,y,3,3,2,y==3?BEAM:CHEM_CASING,COLUMN);
            for(int y=4;y<=top;y++){
                p.disc(0,y,3,2,1,y%3==1?BEAM:CHEM_CASING,COLUMN);
                if(y%3==0)p.at(0,y,1,GLASS);
            }
            p.disc(0,top+1,3,1,0,CHILLER,DUCT);
            p.post(-3,3,3,top,PIPE_RACK);
            p.post(3,3,3,top-2,DUCT);
            p.valves(3,3);p.face(2);
            for(int x:new int[]{-1,0,1})p.at(x,1,6,LIQUID_OUT);
        });
    }
    static MultiblockBlueprint array(){
        return make("processing_array",4,(p,t)->{
            int end=t*3+1;
            p.box(-3,0,0,3,0,end,BEAM);
            p.box(-3,1,0,3,1,0,LOGISTICS_CASING);
            p.box(0,1,1,0,1,end,CONVEYOR);
            for(int s:new int[]{-1,1}){
                p.box(3*s,1,1,3*s,1,end,BUS);
                for(int z=2;z<end;z+=3){
                    p.disc(2*s,1,z,1,0,LOGISTICS_CASING,WORK_CELL);
                    p.disc(2*s,2,z,1,0,GLASS,WORK_CELL);
                    p.disc(2*s,3,z,1,1,CHILLER,DUCT);
                }
            }
            p.valves(3,1);p.face(2);p.at(0,1,end,OUTLET);
            p.at(0,0,end,POWER_PORT);
        });
    }
    static MultiblockBlueprint shipyard(){
        return make("shipyard",1,(p,t)->{
            p.box(-6,0,0,6,0,14,DECK);
            p.box(-6,1,0,6,1,0,BEAM);
            for(int s:new int[]{-1,1}){
                p.box(s*6,1,1,s*6,1,14,BEAM);
                p.box(s*5,0,1,s*5,0,14,GUIDE);
                p.box(s*2,0,1,s*2,0,14,BUS);
                for(int z:new int[]{2,7,12}){
                    p.post(s*6,z,1,5,LIFT);
                    p.at(6*s,6,z,GUIDE);
                    p.at(5*s,1,z,CLAMP);
                    p.at(6*s,1,z+1,s<0?INLET:OUTLET);
                }
                p.box(s*6,5,2,s*6,5,12,BEAM);
            }
            p.box(-4,1,2,4,5,12,AIR);
            p.box(-5,2,2,5,5,12,AIR);
            p.face(1);
            p.at(-3,1,0,LIQUID_IN);p.at(3,1,0,GAS_IN);
            p.at(-4,1,0,POWER_PORT);p.at(4,1,0,LIQUID_OUT);
        });
    }
    static MultiblockBlueprint fusion(){
        return make("fusion_station",1,(p,t)->{
            p.disc(0,0,5,5,3,BEAM,DECK);
            for(int y=1;y<=5;y++){
                int r=y==1||y==5?4:5;
                p.disc(0,y,5,r,3,y%2==1?FIELD:BEAM,CHILLER);
                p.disc(0,y,5,2,1,FIELD,AIR);
                p.at(0,y,5,BUS);
            }
            for(int s:new int[]{-1,1}){
                p.box(s*3,1,2,s*3,1,8,PIPE_RACK);
                p.at(s*3,1,1,LIQUID_IN);p.at(s*3,1,9,LIQUID_OUT);
                p.at(4*s,1,5,PIPE_RACK);
                p.at(5*s,1,5,GAS_IN);
            }
            p.box(-2,1,0,2,1,0,BEAM);
            p.face(3);
            p.at(0,0,0,GENERATOR);
            p.at(0,1,9,PIPE_RACK);p.at(0,1,10,GAS_OUT);
            p.at(0,0,10,GENERATOR);
            p.disc(0,6,5,2,1,FIELD,CHILLER);
        });
    }
    static MultiblockBlueprint ejector(){
        return make("rail_ejector",1,(p,t)->{
            p.box(-2,0,0,2,0,10,BEAM);
            p.box(-2,1,0,2,1,0,DYSON_CASING);
            for(int z=1;z<=10;z++){
                int top=2+z/2;
                p.box(-1,1,z,1,top-1,z,z%2==0?BEAM:DYSON_CASING);
                for(int x:new int[]{-1,1})p.at(x,top,z,ACCELERATOR);
                p.at(0,top,z,AIR);p.at(0,top+1,z,AIR);
            }
            p.face(3);
        });
    }
    static MultiblockBlueprint silo(){
        return make("vertical_silo",1,(p,t)->{
            p.disc(0,0,3,3,1,BEAM,DYSON_CASING);
            for(int y=1;y<=12;y++){
                if(y==1||y%4==0)p.disc(0,y,3,3,1,BEAM,DYSON_CASING);
                else for(int x:new int[]{-2,2})for(int z:new int[]{1,5}) {
                    p.at(x,y,z,BRACE);
                    p.at(x,y,z+1,BUS);
                }
                p.box(-1,y,2,1,y,4,AIR);
            }
            for(int x:new int[]{-2,2})for(int z:new int[]{1,5})p.at(x,13,z,GUIDE);
            p.face(3);
        });
    }
    static MultiblockBlueprint receiver(){
        return make("ray_receiver",1,(p,t)->{
            p.disc(0,0,4,3,2,BEAM,DYSON_CASING);
            p.box(-1,0,0,1,1,0,DYSON_CASING);
            p.disc(0,1,4,3,2,DYSON_CASING,BUS);
            p.disc(0,2,4,2,1,BEAM,CHILLER);
            p.disc(0,3,4,2,1,MIRROR,MIRROR);
            p.disc(0,4,4,3,2,MIRROR,null);
            p.disc(0,5,4,4,2,MIRROR,null);
            for(int x=-3;x<=3;x++)for(int z=1;z<=7;z++){
                int b=Math.abs(z-4),a=Math.abs(x);
                if(Math.max(a,b)==2&&a+b<=3)p.at(x,4,z,BEAM);
                // Continue the ribs under the outer diagonal facets, including all four tips.
                if((Math.max(a,b)==3&&a+b<=5)||a+b==4)p.at(x,5,z,BEAM);
            }
            p.post(0,4,3,6,BUS);p.at(0,7,4,OPTICS);
            p.face(3);p.at(0,0,0,GENERATOR);
        });
    }
    static MultiblockBlueprint artificialStar(){
        return make("artificial_star",1,(p,t)->{
            // 9x9x9 magnetic containment sphere around a hollow 3x3x3 miniature star chamber centered at (0,4,4).
            p.disc(0,0,4,4,2,BEAM,DYSON_CASING);
            p.box(-1,0,0,1,0,1,BEAM);
            p.disc(0,1,4,4,2,FIELD,CHILLER);
            p.disc(0,1,4,2,1,DYSON_CASING,BUS);
            p.box(-1,1,0,1,1,0,DYSON_CASING);
            // Lower & upper magnetic transition rings (y=2, y=6)
            for(int y:new int[]{2,6}){
                p.disc(0,y,4,3,1,FIELD,AIR);
                if(y==6)p.disc(0,y,4,2,1,GLASS,AIR);
                for(int x:new int[]{-3,3})for(int z:new int[]{2,6})p.at(x,y,z,BEAM);
                p.at(0,y,1,OPTICS);p.at(0,y,7,OPTICS);
                p.at(-3,y,4,OPTICS);p.at(3,y,4,OPTICS);
            }
            // Equatorial viewing chamber (y=3..5): glass windows + outer field ring + 4 cardinal optical injectors
            for(int y=3;y<=5;y++){
                p.disc(0,y,4,3,1,GLASS,AIR);
                for(int x:new int[]{-3,3})for(int z:new int[]{2,6})p.at(x,y,z,BEAM);
                if(y!=4){
                    p.at(0,y,1,CHILLER);p.at(0,y,7,CHILLER);
                    p.at(-3,y,4,CHILLER);p.at(3,y,4,CHILLER);
                }
            }
            p.disc(0,4,4,4,2,FIELD,null);
            p.at(0,4,0,OPTICS);p.at(0,4,8,OPTICS);
            p.at(-4,4,4,OPTICS);p.at(4,4,4,OPTICS);
            // Crown cap & guidance beacon (y=7..8)
            p.disc(0,7,4,2,1,FIELD,CHILLER);
            p.disc(0,8,4,1,0,CHILLER,GUIDE);
            // Front control face + 4 high-voltage generator buses on cardinal base edges
            p.face(3);
            p.at(0,0,0,GENERATOR);
            p.at(0,0,8,GENERATOR);
            p.at(-4,0,4,GENERATOR);
            p.at(4,0,4,GENERATOR);
        });
    }
}
