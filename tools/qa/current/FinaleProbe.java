package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.energy.IEnergyStorage;
import plan.sencly.LogisticsTower.TowerBE;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.research.Research;
import plan.sencly.research.TeamSeed;
import static plan.sencly.Fixture.*;
import static plan.sencly.LogisticsTower.*;
import static plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.MultiblockHost.*;

/** Quest 1404 in a disposable world. Unlock research, but earn all three receipts through gameplay. */
final class FinaleProbe {
    private static final DispatchProof GOAL=DispatchProof.read("star_reactor+orbital_grid+stellar_delivery");
    private static final BlockPos HOME=new BlockPos(8,151,3),REMOTE=new BlockPos(40,248,3);
    private static final String ORE="sencly:titanium_concentrate";
    private final ServerLevel home,remote;
    private final String origin;
    private final boolean forced;

    FinaleProbe(ServerLevel world,OrbitalUnit receiver){
        home=world;
        TeamSeed.prepare(home,PILOT);
        var port=(IEnergyStorage)entity(home,receiver.getBlockPos().below());
        require(port.extractEnergy(40,true)==40&&!Research.hasEvent(home,PILOT,"orbital_grid"),
            "simulation certified orbital power");
        require(port.extractEnergy(40,false)==40&&Research.hasEvent(home,PILOT,"orbital_grid"),
            "receiver export did not reach the grid");
        reactor();
        require(!Research.proves(home,PILOT,GOAL),"finale before warp delivery");
        var server=home.getServer();
        var planet=WorldAtlas.get(server).planets().stream()
            .filter(p->p.system()>0&&p.titanium()).findFirst().orElseThrow();
        origin=planet.code();
        remote=server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(planet.dimension())));
        require(remote!=null,"missing titanium destination");
        forced=remote.setChunkForced(REMOTE.getX()>>4,REMOTE.getZ()>>4,true);
        remote.getChunkAt(REMOTE);
    }

    private void clear(ServerLevel world,BlockPos pos,MultiblockBlueprint design){
        for(var slot:design.slotsForTiers(1))if(slot.solid())
            world.removeBlock(toBlockPos(TrialSite.world(pos,slot)),false);
    }

    private int delivered(){
        return FactoryTelemetry.snapshot(PILOT,"",true,home.getGameTime()/20).power().stream()
            .filter(row->row.dimension().equals(home.dimension().location().toString()))
            .mapToInt(FactoryTelemetry.PowerRow::deliveredPerTick).sum();
    }

    private void reactor(){
        var at=HOME.above(35);
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)home.getChunk(x,z);
        var star=(Substation.StarUnit)place(home,at,ARTIFICIAL_STAR.controllerId());
        star.team=PILOT;
        stamp(star,VERSION);
        require(star.fuel.insertItem(0,stack("antimatter_fuel_rod",1),false).isEmpty(),"reactor fuel");
        star.tick(home);
        require(!star.formed&&star.energy==48000,"unexpected standalone output");
        for(var slot:ARTIFICIAL_STAR.slotsForTiers(1))if(slot.material()){
            var p=toBlockPos(TrialSite.world(at,slot));
            require(home.isEmptyBlock(p),"reactor collision "+p);
            place(home,p,slot.preferredBlockId());
        }
        // Fixture.place does not fire player block events. Use the controller's explicit resurvey.
        var check=star.refreshNow(home);
        require(check.formed(),"star did not form "+check.mismatches().stream().limit(3).toList());
        int before=delivered();
        require(star.extractEnergy(4000,false)==4000&&Research.hasEvent(home,PILOT,"star_power")
            &&!Research.hasEvent(home,PILOT,"star_reactor"),"standalone buffer certified reactor");
        star.tick(home);
        var tag=saved(home,at);
        require(star.getUpdateTag(home.registryAccess()).getBoolean("Active")&&tag.getInt("ReactorFE")==192000,
            "missing reactor generation");
        restore(home,at,tag);
        require(star.checkAndUpdate(home).formed()&&!star.getUpdateTag(home.registryAccess()).getBoolean("Active"),
            "reload inferred generation from stored power");
        var port=(IEnergyStorage)entity(home,at.below());
        require(port.extractEnergy(8000,true)==8000&&!Research.hasEvent(home,PILOT,"star_reactor"),
            "simulated draw granted reactor credit");
        require(port.extractEnergy(8000,false)==8000&&Research.hasEvent(home,PILOT,"star_reactor")
            &&saved(home,at).getInt("ReactorFE")==184000,"unaccounted reactor draw");
        require(delivered()-before==12000/20,"lost or duplicated external extraction telemetry");
        clear(home,at,ARTIFICIAL_STAR);
        pass("Orbital and reactor exports: simulation and 48000 standalone FE excluded, persisted reactor FE and external pulls accounted");
    }

    private TowerBE tower(ServerLevel world,BlockPos pos,LogisticsMath.Mode mode){
        var tower=(TowerBE)TrialSite.draw(world,pos,INTERSTELLAR_TOWER,1,PILOT);
        require(tower.online(),"inactive interstellar port "+pos);
        tower.bays.rules[0].set(0,mode.ordinal(),2,8,0,1,"sample",ORE,false);
        tower.energy=tower.maxEnergy();
        return tower;
    }

    private void send(FreightNetwork db,TowerBE from,TowerBE to,int size,long now){
        var lot=stack(ORE,size);
        CustomData.update(DataComponents.CUSTOM_DATA,lot,t->t.putString(SampleOrigin.SOURCE,origin));
        from.setItem(0,lot);
        var market=new FreightMarket(db);
        market.advertise(to);
        market.advertise(from);
        long id=db.nextId();
        market.tick(now);
        var policy=to.bays.rules[0];
        require(db.pending(to.address(),0)==size&&db.approaching(to.address(),0,policy)==0,
            "staged reservation counted as cargo");
        market.tick(now+10);
        var ticket=db.ticket(id);
        require(ticket!=null&&ticket.vehicle==LogisticsMath.Vehicle.WARP&&ticket.sample(home)
            &&db.approaching(to.address(),0,policy)==size,"incorrect in-flight count");
        FreightLanding.land(home.getServer(),db,market,ticket,ticket.finish);
        require(ticket.leg==FreightTicket.Leg.HOME&&db.approaching(to.address(),0,policy)==0
            &&db.pending(to.address(),0)==0,"shipment failed to settle");
    }

    boolean complete(int tick){
        require(tick<200,"remote sample port not ticking");
        if(!remote.shouldTickBlocksAt(ChunkPos.asLong(REMOTE)))return false;
        try{
            var from=tower(remote,REMOTE,LogisticsMath.Mode.SUPPLY);
            var to=tower(home,HOME,LogisticsMath.Mode.DEMAND);
            from.setItem(SLOT_VESSELS,stack("logistics_vessel",2));
            from.setItem(SLOT_WARP,stack("space_warper",4));
            // Keep synthetic flight times out of the live restart fixture.
            var book=new FreightNetwork();
            long now=home.getGameTime();
            send(book,from,to,3,now);
            var first=to.bays.cargo(0);
            require(first.amount()==3&&Research.proves(home,PILOT,GOAL)&&!Research.proves(home,OTHER,GOAL),
                "joint receipt missing or shared across teams");
            var reloaded=FreightNetwork.read(book.save(new CompoundTag(),home.registryAccess()),home.registryAccess());
            send(reloaded,from,to,5,now+2000);
            require(first.same(to.bays.cargo(0))&&to.bays.balance(0,to.bays.cargo(0),0).equals(new SupplyBalance(8,8,0,0)),
                "second lot lost its compatible receipt");
            to.removeItem(0,1);
            require(to.bays.balance(0,to.bays.cargo(0),0).equals(new SupplyBalance(8,7,0,1)),
                "withdrawal retained delivered credit");
            to.clearContent();
            clear(remote,REMOTE,INTERSTELLAR_TOWER);
            clear(home,HOME,INTERSTELLAR_TOWER);
            pass("Quest 1404: actual orbital grid, reactor export and warp delivery on one team, 3 + 5 signed titanium after reload, 7 retained");
            return true;
        }finally{
            if(forced)remote.setChunkForced(REMOTE.getX()>>4,REMOTE.getZ()>>4,false);
        }
    }
}
