package plan.sencly.multiblock;

import plan.sencly.multiblock.FactoryShapes.Plan;
import static plan.sencly.multiblock.FactoryShapes.make;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;

/**
 * Two connected production bays. The second bay extends away from the operator and
 * leaves every original block and the service side in place. y=1 is controller height.
 */
final class WorkshopShapes {
    private WorkshopShapes() {}

    private static void sill(Plan p, int radius, int end, int band) {
        p.box(-1,0,0,1,1,0,CASING);
        p.box(1-radius,0,1,radius-1,0,end,BEAM);
        for(int s:new int[]{-1,1})p.box(s*radius,0,2,s*radius,0,end-1,CASING);
        p.face(band);
    }

    // The raised crucibles feed a central row of travelling moulds between the cooling jackets.
    static MultiblockBlueprint casting(){
        return make("casting_line",2,(p,n)->{
            sill(p,3,4*n+1,1);
            for(int bay=0;bay<n;bay++){
                int z=2+4*bay;
                p.box(0,1,z-1,0,1,z+2,CONVEYOR);
                p.box(0,2,z-1,0,2,z+2,AIR);
                for(int s:new int[]{-1,1}){
                    p.box(s,1,z-1,s,1,z+2,LINING);
                    p.box(s,2,z-1,s,2,z+2,CHILLER);
                    p.box(2*s,1,z-1,2*s,2,z+1,BEAM);
                    p.box(3*s,1,z,3*s,2,z+1,PIPE_RACK);
                    p.post(2*s,z,3,4,HEAT_COIL);
                    p.at(2*s,3,z-1,GLASS);
                    p.at(2*s,3,z+1,LINING);
                    p.at(s,3,z,LINING);
                    p.at(2*s,5,z,DUCT);
                    p.at(s,2,z+2,GLASS);
                }
                p.at(0,3,z,LINING);
            }
        });
    }

    static MultiblockBlueprint roller() {
        return make("roller_mill",2,(p,n)->{
            sill(p,2,4*n+1,0);
            for(int bay=0;bay<n;bay++){
                int z=2+4*bay;
                p.box(0,1,z-1,0,1,z+2,CASING);
                for(int s:new int[]{-1,1}){
                    p.box(s,1,z-1,s,2,z+2,CASING);
                    p.box(s,3,z-1,s,3,z+2,LIFT);
                    p.box(2*s,1,z,2*s,3,z+1,BEAM);
                    p.at(s,2,z-1,BUS);
                    p.at(s,4,z,BEAM);
                    p.at(s,4,z+1,GLASS);
                }
                p.box(0,3,z,0,3,z+1,AIR);
                p.at(0,2,z+2,DUCT);
            }
        });
    }

    static MultiblockBlueprint tunnel() {
        return make("tunnel_kiln",2,(p,n)->{
            sill(p,2,5*n+1,0);
            for(int z=1;z<=n*5;z++){
                boolean ribs=z%5==1||z%5==0;
                p.box(-1,1,z,1,1,z,LINING);
                for(int s:new int[]{-1,1}){
                    p.post(s,z,2,3,ribs?LINING:HEAT_COIL);
                    if(ribs)p.post(s*2,z,1,2,BEAM);
                }
                p.at(0,2,z,AIR);
                p.at(0,3,z,LINING);
                if(z%5==3)p.post(0,z,4,5,DUCT);
            }
        });
    }

    // Counter-rotating separators over two stepped collection chutes.
    static MultiblockBlueprint sorting() {
        return make("sorting_gallery",2,(p,n)->{
            sill(p,3,4*n+1,0);
            for(int bay=0;bay<n;bay++){
                int z=3+4*bay;
                p.box(0,1,z-2,0,2,z+1,BUS);
                for(int s:new int[]{-1,1}){
                    p.disc(2*s,1,z,1,1,CASING,LIFT);
                    p.disc(2*s,2,z,1,0,BEAM,LIFT);
                    p.disc(2*s,3,z,1,1,GLASS,LIFT);
                    p.at(2*s,4,z,DUCT);
                    p.at(2*s,3,z-2,AIR);
                    p.at(s,1,z-1,CASING);
                    p.at(s,2,z-1,GLASS);
                }
                p.box(-1,3,z,1,3,z,BEAM);
            }
        });
    }

    // Paired electrode combs with a dry bus overhead and two separate gas risers.
    static MultiblockBlueprint electrolysis() {
        return make("electrolysis_hall",2,(p,n)->{
            sill(p,3,4*n+1,1);
            for(int bay=0;bay<n;bay++){
                int z=2+4*bay;
                p.box(-2,1,z-1,2,1,z+2,CHEM_CASING);
                for(int s:new int[]{-1,1}){
                    for(int i=z-1;i<=z+2;i++){
                        p.at(s,2,i,COLUMN);
                        p.at(s*2,2,i,i==z||i==z+1?GLASS:CHEM_CASING);
                        p.at(s,3,i,i%2==0?BUS:CHILLER);
                    }
                    p.post(s*3,z,1,3,PIPE_RACK);
                    p.post(s*3,z+1,1,3,PIPE_RACK);
                    p.at(s*2,3,z,PIPE_RACK);
                    p.at(s*2,3,z+1,AIR);
                    p.at(s*3,4,z,DUCT);
                }
                p.box(0,2,z-1,0,3,z+2,BUS);
            }
            p.valves(3,2);
            if(n==2)p.at(0,1,9,POWER_PORT);
        });
    }

    // Step-indexed clean benches under a folded light path.
    static MultiblockBlueprint sequencing() {
        return make("sequencing_line",2,(p,n)->{
            sill(p,2,n*4+1,1);
            for(int bay=0;bay<n;bay++){
                int z=2+4*bay;
                p.box(-1,1,z-1,1,1,z+2,CLEAN_CASING);
                p.box(0,2,z-1,0,2,z+2,BUS);
                for(int s:new int[]{-1,1}){
                    p.box(2*s,1,z,2*s,1,z+1,PIPE_RACK);
                    p.box(2*s,2,z,2*s,2,z+1,GLASS);
                    p.box(s,2,z-1,s,2,z+2,GLASS);
                    p.at(s,3,z,BEAM);
                    p.at(s,3,z+1,CLEAN_CASING);
                }
                p.box(0,3,z-1,0,3,z+2,CLEAN_CASING);
                p.box(-1,4,z-1,1,4,z-1,AIR);
                p.at(0,4,z,CHILLER);
                p.at(0,4,z+1,DUCT);
            }
            p.valves(2,2);
        });
    }

    // Twin portal press. The die opening is bounded by four rams and a solid load bed.
    static MultiblockBlueprint press() {
        return make("press_train",2,(p,n)->{
            sill(p,3,n*5+1,1);
            for(int bay=0;bay<n;bay++){
                int z=3+5*bay;
                p.box(-1,1,z-2,1,1,z+2,BEAM);
                p.box(-1,2,z-1,1,2,z+1,LINING);
                for(int s:new int[]{-1,1}){
                    p.box(s*2,1,z-1,s*2,2,z+1,CASING);
                    for(int off:new int[]{-1,1})p.post(s*2,z+off,3,5,LIFT);
                    p.box(s*3,1,z-1,s*3,2,z+1,PIPE_RACK);
                    p.post(s*2,z,3,4,GLASS);
                    p.at(s*3,3,z,CHILLER);
                }
                p.box(-2,5,z-1,2,5,z+1,BEAM);
                p.box(-1,3,z,1,3,z,AIR);
                p.box(-1,4,z,1,4,z,CASING);
                p.post(0,z,5,6,LIFT);
                p.at(0,6,z+1,DUCT);
            }
            p.valves(3,2);
        });
    }

    // A horizontal vacuum tube. The bright rings are interrupted by a top exhaust manifold.
    static MultiblockBlueprint vacuum() {
        return make("vacuum_battery",2,(p,n)->{
            sill(p,3,4*n+1,1);
            for(int z=1;z<=n*4;z++){
                boolean collar=z%4==1||z%4==0;
                p.box(-1,1,z,1,4,z,LINING);
                p.box(-2,2,z,2,3,z,collar?BEAM:HEAT_COIL);
                p.box(-1,2,z,1,3,z,LINING);
                p.at(0,4,z,collar?BEAM:PIPE_RACK);
                if(!collar){
                    for(int s:new int[]{-1,1}){
                        p.post(3*s,z,1,2,CHEM_CASING);
                        p.at(2*s,4,z,AIR);
                    }
                    p.at(0,5,z,z%4==2?DUCT:CHILLER);
                }
            }
            p.at(0,2,1,GLASS);
            p.valves(3,2);
        });
    }

    // The wellhead must sit directly ON the deposit, not on top of a buried power inlet.
    static MultiblockBlueprint well() {
        return make("well_cluster",2,(p,n)->{
            p.band=0;
            p.box(-2,1,0,2,1,5*n,BEAM);
            p.at(0,1,0,CONTROLLER);
            p.at(-1,1,0,POWER_PORT);
            p.at(1,1,0,SERVICE);
            p.at(0,2,0,LIQUID_OUT);
            p.box(0,2,1,0,2,5*n,PIPE_RACK);
            for(int bay=0;bay<n;bay++){
                int z=3+bay*5;
                for(int s:new int[]{-1,1}){
                    p.disc(2*s,2,z,1,0,CHEM_CASING,COLUMN);
                    p.disc(2*s,3,z,1,1,GLASS,PIPE_RACK);
                    p.post(2*s,z,4,5,BEAM);
                    p.post(2*s,z,6,7,AIR);
                    p.at(s,5,z,BEAM);
                    p.post(s,z,6,7,LIFT);
                    p.at(s,4,z-1,CHILLER);
                    p.at(s,4,z,PIPE_RACK);
                    p.at(3*s,2,z,LIQUID_OUT);
                }
                p.post(0,z,3,7,PIPE_RACK);
                p.box(-1,8,z,1,8,z,BEAM);
                p.at(0,9,z,GUIDE);
                p.at(0,7,z+1,DUCT);
            }
        });
    }

    // A suit cradle under an open-front lifting arch, flanked by the two tool magazines.
    static MultiblockBlueprint hangar() {
        return make("service_hangar",2,(p,n)->{
            sill(p,3,n*5+1,1);
            for(int bay=0;bay<n;bay++){
                int z=3+5*bay;
                p.box(-1,1,z-2,1,1,z+2,DECK);
                p.at(0,1,z,WORK_CELL);
                for(int s:new int[]{-1,1}){
                    p.box(2*s,1,z-1,2*s,4,z+1,CLEAN_CASING);
                    p.post(2*s,z-1,2,4,GLASS);
                    p.post(3*s,z,1,3,PIPE_RACK);
                    p.post(3*s,z+1,1,2,PIPE_RACK);
                    p.at(s,3,z,ARM);
                    p.at(2*s,5,z,BEAM);
                    p.at(s,5,z,CHILLER);
                    p.at(2*s,5,z+1,DUCT);
                }
                p.box(0,5,z-1,0,5,z+1,LINE_RAIL);
                p.post(0,z,2,3,AIR);
                p.at(0,4,z,CLAMP);
                p.at(0,6,z,GUIDE);
            }
            p.valves(3,3);
        });
    }

    // Two assembly lanes feed a common spine. Alternate the arm side between adjacent cells.
    static MultiblockBlueprint assembly() {
        return make("assembly_hall",2,(p,n)->{
            sill(p,3,n*4+1,1);
            p.box(0,1,1,0,1,4*n+1,CONVEYOR);
            for(int bay=0;bay<n;bay++){
                int z=2+4*bay;
                for(int s:new int[]{-1,1}){
                    p.box(2*s,1,z-1,2*s,1,z+2,LOGISTICS_CASING);
                    p.box(s,1,z-1,s,1,z+2,LINE_RAIL);
                    p.at(2*s,2,z,WORK_CELL);
                    p.at(2*s,2,z+1,GLASS);
                    p.post(3*s,z+1,1,3,BEAM);
                    p.at(3*s,1,z,BUS);
                    p.at(2*s,3,z,DUCT);
                    p.at(s,2,s<0?z+1:z,ARM);
                }
                p.box(0,2,z-1,0,2,z+2,AIR);
                p.box(-2,3,z+1,2,3,z+1,LINE_RAIL);
                p.at(0,4,z+1,GUIDE);
            }
        });
    }
}
