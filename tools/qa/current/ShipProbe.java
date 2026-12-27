package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import plan.sencly.stellaris.*;
import plan.sencly.research.Research;
import static plan.sencly.Fixture.*;

/** Only move the player onto the test pad. All ascent, pulse flight and landing use client controls. */
final class ShipProbe {
    static final int PAD_HEIGHT=225;
    private final int actor,slot;
    private final BlockPos pad;
    private final StarshipEntity firstShip;
    private final SectorAtlas.Planet body;
    private int leg,wait;
    private final java.util.UUID team;

    ShipProbe(ServerPlayer pilot,int actor,BlockPos pad,ItemStack hull){
        this.actor=actor;slot=actor+1;this.pad=pad;
        team=Research.teamId(pilot);
        var world=pilot.serverLevel();
        require(world.dimension()==Level.OVERWORLD&&!pilot.isCreative()&&Stellaris.canDepart(pilot)
                &&!Research.isUnlocked(pilot,"gravity_matrix"),"first flight prerequisites");
        for(var at:BlockPos.betweenClosed(pad.offset(-7,0,-7),pad.offset(7,0,7)))
            world.setBlock(at,Blocks.SMOOTH_STONE.defaultBlockState(),18);
        pilot.teleportTo(world,pad.getX()+.5,pad.getY()+1,pad.getZ()-4.5,0,8);
        firstShip=FlightBridge.deploy(pilot,pad,hull);
        body=WorldAtlas.get(pilot.server).slot(slot);
        require(body.system()==0&&body.titanium(),"near world resource");
    }
    boolean step(ServerPlayer p){
        if(leg==10||leg==6&&actor==1)return true;
        require(++wait<3500,"flight timeout pilot "+actor+" leg "+leg+" "+p.level().dimension()+" "+p.position());
        if(leg==0){
            if(wait<60||!Batch.ready("ramp."+actor))return false;
            FlightBridge.board(p,firstShip,slot);next();
            return false;
        }
        if(leg==6){
            if(wait<40)return false;
            plan.sencly.research.TeamSeed.prepare(p.serverLevel(),team,"gravity_matrix");
            p.getInventory().add(new ItemStack(Sencly.WARPER.get(),2));
            p.teleportTo(p.serverLevel(),pad.getX()+.5,pad.getY()+1,pad.getZ()-4.5,0,8);
            var refit=FlightBridge.deploy(p,pad,FlightBridge.packed(p));
            FlightBridge.board(p,refit,5);
            next();
            return false;
        }
        var w=p.serverLevel();
        require(p.getVehicle() instanceof StarshipEntity,"pilot lost seat "+actor+" on leg "+leg+" in "+w.dimension());
        var ship=(StarshipEntity)p.getVehicle();
        if(wait%200==0)System.out.println("QA flight "+actor+" leg "+leg+" "+w.dimension()+" "+ship.position()+" "+ship.getFuel());
        if(leg==1&&ship.isInStarSpace()){
            require(Research.hasEvent(w,team,"survey")&&Research.hasEvent(w,team,"orbit_departure"),"no surveyed departure");
            require(ship.getFuel()<=StarshipEntity.DEFAULT_START_FUEL-200,"no departure debit");
            require(!ship.hyperdriveWarp(p),"unresearched warp");
            next();
        }else if(leg==2&&!ship.isInStarSpace()){
            require(w.dimension().location().toString().equals(body.dimension()),"wrong landing "+w.dimension());
            next();
        }else if(leg==3&&Research.hasEvent(w,team,"touchdown_"+slot)&&Batch.ready("surface."+actor)){
            require(!Research.hasEvent(w,team,"sample_return"),"premature sample");
            var sample=collect(w,body,team);
            require(FlightBridge.load(p,ship,sample),"loading sampled material");
            Batch.signal("loaded."+actor);
            next();
        }else if(leg==4&&ship.isInStarSpace()){
            require(FlightBridge.carried(ship,body),"lost cargo in transit");
            next();
        }else if(leg==5&&w.dimension()==Level.OVERWORLD&&Research.hasEvent(w,team,"sample_return")&&Batch.ready("home."+actor)){
            require(FlightBridge.carried(ship,body)&&ship.distanceToSqr(pad.getCenter())<=16,"wrong origin or missing cargo");
            int fuel=ship.getFuel();
            require(fuel>0&&fuel<StarshipEntity.DEFAULT_START_FUEL-200,"fuel "+fuel);
            FlightBridge.unpack(p,ship);
            pass("Pilot "+actor+" completed "+body.code()+" and returned its signed field sample, "+fuel+" fuel left");
            next();return actor==1;
        }else if(leg==7&&ship.isInStarSpace()&&WorldAtlas.system(w,ship.getX())==1&&Batch.ready("outpost."+actor)){
            require(p.getInventory().countItem(Sencly.WARPER.get())==1,"outward warp inventory");
            FlightBridge.chart(p);next();
        }else if(leg==8&&ship.isInStarSpace()&&WorldAtlas.system(w,ship.getX())==0){
            require(Batch.ready("home-course."+actor)&&FlightBridge.targetsHome(p),
                "return chart did not select the origin system's home planet");
            require(p.getInventory().countItem(Sencly.WARPER.get())==0,"inward warp inventory");
            next();
        }else if(leg==8&&wait>=160&&Batch.ready("home-course."+actor)){
            require(FlightBridge.targetsHome(p),"return chart selected a different system");
        }else if(leg==9&&w.dimension()==Level.OVERWORLD&&Batch.ready("jump-home."+actor)){
            require(ship.distanceToSqr(pad.getCenter())<=16,"lost old pad after redeploy");
            FlightBridge.unpack(p,ship);
            pass("Commissioned vessel relaunched, two player-initiated jumps and two warp charges");
            next();return true;
        }
        return false;
    }
    private void next(){leg++;wait=0;}
    static ItemStack collect(ServerLevel world,SectorAtlas.Planet body,java.util.UUID team){
        int i=body.minerals().indexOf(SectorAtlas.Vein.TITANIUM);
        if(i<0)i=body.minerals().indexOf(SectorAtlas.Vein.IRONSAND);
        var deposit=PlanetSurface.near(body,i);
        var cell=new BlockPos(deposit.x(),PlanetSurface.height(body,deposit.x(),deposit.z())+1,deposit.z());
        require(world.getBlockEntity(cell) instanceof OreCell,"generated deposit missing "+cell+" on "+body.code());
        var drill=(Machine)place(world,cell.above(),"sencly:miner");
        drill.operator=team;
        require(drill.mine(Production.get(world),world.getGameTime()),"remote drill did not extract");
        var sample=drill.cargo.copy();drill.cargo=ItemStack.EMPTY;
        world.removeBlock(cell.above(),false);
        require(SampleOrigin.from(sample,body)&&!SampleOrigin.from(new ItemStack(sample.getItem()),body),"stamp missing or forgeable");
        return sample;
    }
}
