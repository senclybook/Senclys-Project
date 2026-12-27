package plan.sencly;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import plan.sencly.multiblock.*;
import plan.sencly.research.Research;
import static plan.sencly.DysonMath.*;

abstract class OrbitalUnit extends BaseContainerBlockEntity implements IEnergyStorage,WorldlyContainer,MultiblockHost{
    enum Kind{EJECTOR,SILO,RECEIVER}
    final Kind kind;
    private NonNullList<ItemStack> stock=NonNullList.withSize(9,ItemStack.EMPTY);
    private MultiblockBlueprint.Facing facing=MultiblockBlueprint.Facing.NORTH;
    private record Witness(BlockPos pos,Block type){}
    private List<Witness> witnesses=List.of();
    UUID ownerTeam;
    boolean formed,skyClear;
    boolean photons;
    private boolean unclaimed;
    int focused;
    int ring,missingCount,progress,energy,continuity,lensTicks,lastOutput,lastDraw,ports;
    DysonMath.Path path=new DysonMath.Path(0,0,0,0,0,false);
    private long nextCheck,transferTick=Long.MIN_VALUE;
    private int transferred;
    private boolean exporting;
    private BlockPos aperture;

    OrbitalUnit(BlockEntityType<?> type,BlockPos pos,BlockState state,Kind kind){
        super(type,pos,state);this.kind=kind;facing=MultiblockVisual.front(state);
    }
    @Override public UUID factoryTeam(){return ownerTeam;}
    void bindTeam(ServerPlayer sp){
        if(ownerTeam==null&&!unclaimed&&sp!=null){ownerTeam=Research.teamId(sp);setChanged();}
    }
    // 9640e10 read the receiver owner but did not save it. Never infer a team
    // from the first login or a neighbouring grid. The interaction checks claims.
    boolean awaitingClaim(){return unclaimed;}
    boolean claimReceiver(ServerLevel world,UUID team,boolean confirmed){
        if(!unclaimed||!confirmed||world!=level||isRemoved()||team==null
                ||!Research.isTeamUnlocked(world,team,"dyson_swarm"))return false;
        ownerTeam=team;
        unclaimed=false;
        setChanged();
        world.invalidateCapabilities(worldPosition);
        return true;
    }
    boolean access(ServerPlayer p){
        return !isRemoved()&&p.level()==level&&p.isAlive()&&stillValid(p)&&ownerTeam!=null
            &&ownerTeam.equals(Research.teamId(p))&&MultiblockHost.editAllowed(p,worldPosition);
    }
    @Override public MultiblockBlueprint blueprint(){
        return switch(kind){
            case EJECTOR->MultiblockBlueprint.RAIL_EJECTOR;
            case SILO->MultiblockBlueprint.VERTICAL_SILO;
            case RECEIVER->MultiblockBlueprint.RAY_RECEIVER;
        };
    }
    @Override public MultiblockBlueprint.Facing preferredFacing(){return facing;}
    @Override public IItemHandler multiblockItems(){return formed&&!unclaimed&&!isRemoved()?port:null;}
    @Override public boolean isEnergyProducer(){return kind==Kind.RECEIVER;}
    @Override public int receiveMultiblockEnergy(int n,boolean simulate){return receiveEnergy(n,simulate);}
    @Override public int extractMultiblockEnergy(int n,boolean simulate){return extractEnergy(n,simulate);}
    private boolean sky(ServerLevel world){
        if(aperture==null)return false;
        var p=aperture;
        var chunk=world.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
        return chunk!=null&&p.getY()>=chunk.getSkyLightSources().getLowestSourceY(p.getX()&15,p.getZ()&15)
            &&world.canSeeSky(p);
    }
    @Override public MultiblockBlueprint.CheckResult checkAndUpdate(ServerLevel world){
        var result=MultiblockHost.validateAndBind(world,worldPosition,blueprint(),facing);
        formed=result.formed();facing=result.facing();missingCount=result.mismatches().size();
        var layout=MultiblockHost.activeDesign(this);
        var origin=MultiblockHost.toPos(worldPosition);
        boolean old=layout.version()==1;
        int h=switch(kind){case EJECTOR->old?4:7;case SILO->old?8:13;case RECEIVER->old?4:7;};
        int depth=switch(kind){case EJECTOR->old?6:10;case SILO->old?2:3;case RECEIVER->old?3:4;};
        aperture=MultiblockHost.toBlockPos(facing.toWorld(origin,0,h,depth));
        skyClear=sky(world);
        var parts=new ArrayList<Witness>();
        if(formed)for(var piece:layout.slotsForTiers(result.tiers())){
            var at=MultiblockHost.toBlockPos(piece.place(origin,facing));
            if(!world.hasChunkAt(at)){formed=false;break;}
            parts.add(new Witness(at,world.getBlockState(at).getBlock()));
        }
        witnesses=parts;
        nextCheck=world.getGameTime()+(formed?100:20);
        MultiblockVisual.setFormed(world,worldPosition,formed,facing);
        return result;
    }
    private boolean intact(ServerLevel world){
        for(var w:witnesses){
            var p=w.pos;var chunk=world.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
            if(chunk==null||!chunk.getBlockState(p).is(w.type))return false;
        }
        return formed&&!witnesses.isEmpty();
    }
    DysonLedger.Ring project(ServerLevel world,OrbitData db,boolean create){
        return ownerTeam==null?null:db.project(ownerTeam,OrbitData.star(world,worldPosition.getX()),ring,create);
    }
    void tickServer(ServerLevel world){
        if(exporting||isRemoved())return;
        if(world.getGameTime()>=nextCheck||formed&&!intact(world))checkAndUpdate(world);
        skyClear=formed&&sky(world);
        if(unclaimed){WorkshopVisual.set(world,worldPosition,false);return;}
        if(kind==Kind.RECEIVER&&formed&&energy>0)feedGrid(world);
        var data=OrbitData.get(world.getServer());
        var project=formed?project(world,data,true):null;
        boolean powered=project!=null&&project.enabled&&skyClear;
        boolean active=false;
        if(kind==Kind.RECEIVER){
            if(powered&&receiverRoom(world)>0){
                data.dispatch.submit(world,project,this);
                active=lastOutput>0;
            }else stopped();
        }else if(powered)active=launch(world,data,project);
        WorkshopVisual.set(world,worldPosition,active);
    }
    private int rate(){return kind==Kind.SILO?SILO_RATE:EJECTOR_RATE;}
    int cycle(){return kind==Kind.SILO?SILO_CYCLE_TICKS:EJECTOR_CYCLE_TICKS;}
    private boolean launch(ServerLevel world,OrbitData data,DysonLedger.Ring project){
        if(energy<rate()||countFuel()==0)return false;
        boolean auto=project.replenish&&Research.isTeamUnlocked(world,ownerTeam,"automated_sails");
        if(kind==Kind.EJECTOR){
            if(!project.canLaunch(auto))return false;
        }else{
            var design=project.pending();
            if(design==null||design.remaining()<=0)return false;
        }
        if(progress+1>=cycle()){
            if(!intact(world)||!sky(world))return false;
            boolean sent=kind==Kind.SILO?project.rocket():project.launch(world.getGameTime(),auto);
            if(!sent)return false;
            consume();FactoryTelemetry.consumed(world,ownerTeam,fuel(),1);data.setDirty();progress=0;
            Research.record(world,ownerTeam,kind==Kind.SILO?"rocket_inserted":"sail_launched");
            if(kind==Kind.SILO&&project.built()>0)Research.record(world,ownerTeam,"node_online");
            if(kind==Kind.EJECTOR&&project.launched>project.quota&&auto)Research.record(world,ownerTeam,"sail_service");
            effects(world);
        }else progress++;
        energy-=rate();setChanged();return true;
    }
    private void effects(ServerLevel level){
        var muzzle=aperture;boolean rocket=kind==Kind.SILO;
        level.sendParticles(rocket?ParticleTypes.FLAME:ParticleTypes.ELECTRIC_SPARK,
            muzzle.getX()+.5,muzzle.getY()+.3,muzzle.getZ()+.5,18,.28,.3,.28,.06);
        for(int n=1;n<13;n++){
            var at=rocket?muzzle.above(n):MultiblockHost.toBlockPos(facing.toWorld(MultiblockHost.toPos(muzzle),0,n/2,n));
            level.sendParticles(ParticleTypes.END_ROD,at.getX()+.5,at.getY()+.4,at.getZ()+.5,1,.07,.1,.07,.02);
        }
        if(!FactoryMute.muted(level,worldPosition))
            level.playSound(null,muzzle,rocket?SoundEvents.FIREWORK_ROCKET_LAUNCH:SoundEvents.BEACON_ACTIVATE,
                    SoundSource.BLOCKS,.55f,rocket?.8f:1.4f);
    }
    boolean lens(){return lensTicks>0||countFuel()>0;}
    private static final int OUTPUT=8;
    private boolean roomForPhoton(){
        var result=stock.get(OUTPUT);
        return result.isEmpty()||result.is(ProductionParts.item("critical_photon"))&&result.getCount()<result.getMaxStackSize();
    }
    int receiverRoom(ServerLevel world){
        if(!photons)return RECEIVER_CAPACITY-energy;
        if(!lens()||!roomForPhoton()||!Research.isTeamUnlocked(world,ownerTeam,"antimatter_engineering"))return 0;
        return PHOTON_FE-focused;
    }
    private void capture(ServerLevel world,int gain){
        focused+=gain;
        if(focused<PHOTON_FE)return;
        var result=stock.get(OUTPUT);
        if(result.isEmpty())stock.set(OUTPUT,new ItemStack(ProductionParts.item("critical_photon")));
        else result.grow(1);
        focused-=PHOTON_FE;
        Research.produced(world,ownerTeam,stock.get(OUTPUT));
        FactoryTelemetry.produced(world,ownerTeam,ProductionParts.item("critical_photon"),1);
    }
    void stopped(){
        lastDraw=lastOutput=ports=0;
        if(continuity!=0){continuity=Math.max(0,continuity-4);setChanged();}
    }
    int credit(ServerLevel world,DysonLedger.Ring project,DysonMath.Path given,int watts,int peers){
        if(isRemoved()||level!=world||!formed||!sky(world)||!project.enabled||!intact(world)){stopped();return 0;}
        int rayLvl=Research.infiniteLevel(world,ownerTeam,plan.sencly.research.InfiniteTech.Track.RAY_FOCUS);
        int delivered=plan.sencly.research.InfiniteTech.Track.RAY_FOCUS.scale(given.delivered(watts),rayLvl);
        int gain=Math.min(receiverRoom(world),delivered);
        if(gain<=0){stopped();return 0;}
        if(lensTicks<=0&&countFuel()>0){consume();FactoryTelemetry.consumed(world,ownerTeam,fuel(),1);lensTicks=LENS_DURATION_TICKS;}
        if(lensTicks>0)lensTicks--;
        ports=peers;lastDraw=watts;lastOutput=gain;
        if(photons)capture(world,gain);else { energy+=gain; FactoryTelemetry.power(world,ownerTeam,gain,0); }
        continuity=Math.min(CONTINUITY,continuity+1);setChanged();
        if(continuity==1||world.getGameTime()%100==0)Research.record(world,ownerTeam,"orbital_power");
        if(world.getGameTime()%12==0)world.sendParticles(ParticleTypes.END_ROD,aperture.getX()+.5,
                aperture.getY()+.5,aperture.getZ()+.5,2,.12,.4,.12,.035);
        return gain;
    }
    private int push(ServerLevel world,BlockPos source,int offer){
        if(exporting||offer<=0)return 0;
        exporting=true;
        try{return Math.clamp(PowerGrid.distribute(world,source,offer),0,offer);}
        finally{exporting=false;}
    }
    private void feedGrid(ServerLevel world){
        if(!canExtract())return;
        int available=Math.min(energy,remaining(RECEIVER_RATE));
        if(available<=0)return;
        int sent=push(world,worldPosition,available);
        if(sent>0)extractEnergy(sent,false);
        for(BlockPos hatch:MultiblockHost.boundEnergyHatches(this)){
            if(remaining(RECEIVER_RATE)<=0||energy<=0)break;
            if(!world.hasChunkAt(hatch)||!(world.getBlockEntity(hatch) instanceof
                    plan.sencly.multiblock.MultiblockBlocks.EnergyHatchBE port))continue;
            int offer=port.extractEnergy(remaining(RECEIVER_RATE),true);
            int used=push(world,hatch,offer);
            if(used>0)port.extractEnergy(used,false);
        }
    }
    private int remaining(int rate){
        return level!=null&&transferTick==level.getGameTime()?Math.max(0,rate-transferred):rate;
    }
    private void use(int n){
        if(transferTick!=level.getGameTime()){transferred=0;transferTick=level.getGameTime();}
        transferred+=n;
    }
    @Override public UUID collectorTeam(){return isEnergyProducer()?ownerTeam:null;}
    @Override public int receiveEnergy(int amount,boolean simulate){
        if(!canReceive()||amount<=0)return 0;
        int n=Math.min(amount,Math.min(getMaxEnergyStored()-energy,remaining(rate()*4)));
        if(!simulate&&n>0){use(n);energy+=n;setChanged();}
        return n;
    }
    @Override public int extractEnergy(int amount,boolean simulate){
        if(!canExtract()||amount<=0||!(level instanceof ServerLevel world))return 0;
        int n=Math.min(amount,Math.min(energy,remaining(RECEIVER_RATE)));
        if(!simulate&&n>0){
            use(n);energy-=n;setChanged();
            FactoryTelemetry.power(world,ownerTeam,0,n);
            if(!Research.hasEvent(world,ownerTeam,"orbital_grid")&&intact(world))
                Research.record(world,ownerTeam,"orbital_grid");
        }
        return n;
    }
    @Override public boolean canReceive(){return level!=null&&!isRemoved()&&!isEnergyProducer()&&energy<getMaxEnergyStored();}
    @Override public boolean canExtract(){return level!=null&&!exporting&&!isRemoved()&&formed&&!unclaimed&&ownerTeam!=null&&isEnergyProducer();}
    @Override public int getEnergyStored(){return energy;}
    @Override public int getMaxEnergyStored(){
        return switch(kind){case EJECTOR->EJECTOR_CAPACITY;case SILO->SILO_CAPACITY;case RECEIVER->RECEIVER_CAPACITY;};
    }
    Item fuel(){
        return switch(kind){
            case EJECTOR->DysonSwarm.SOLAR_SAIL.get();case SILO->DysonSwarm.CARRIER_ROCKET.get();
            case RECEIVER->DysonSwarm.GRAVITON_LENS.get();
        };
    }
    int countFuel(){int n=0;for(var s:stock)if(s.is(fuel()))n+=s.getCount();return n;}
    private void consume(){for(var s:stock)if(s.is(fuel())){s.shrink(1);return;}}
    @Override public int getContainerSize(){return 9;}
    @Override protected NonNullList<ItemStack> getItems(){return stock;}
    @Override protected void setItems(NonNullList<ItemStack> items){stock=items;}
    @Override protected Component getDefaultName(){return getBlockState().getBlock().getName();}
    @Override public boolean canPlaceItem(int slot,ItemStack stack){return !isRemoved()&&!unclaimed&&slot>=0&&slot<(kind==Kind.RECEIVER?OUTPUT:9)&&stack.is(fuel());}
    @Override public int[] getSlotsForFace(Direction d){return new int[]{0,1,2,3,4,5,6,7,8};}
    @Override public boolean canPlaceItemThroughFace(int i,ItemStack s,Direction d){return formed&&canPlaceItem(i,s);}
    @Override public boolean canTakeItemThroughFace(int i,ItemStack s,Direction d){
        return !isRemoved()&&!unclaimed&&kind==Kind.RECEIVER&&i==OUTPUT&&s.is(ProductionParts.item("critical_photon"));
    }
    private final IItemHandler service=new IItemHandler(){
        @Override public int getSlots(){return 1;}
        @Override public int getSlotLimit(int i){return 1;}
        @Override public ItemStack getStackInSlot(int i){return ItemStack.EMPTY;}
        @Override public boolean isItemValid(int i,ItemStack s){
            return i==0&&formed&&!isRemoved()&&s.is(ProductionParts.item("service_kit"));
        }
        @Override public ItemStack insertItem(int i,ItemStack s,boolean simulate){
            if(!isItemValid(i,s)||!(level instanceof ServerLevel world))return s;
            var store=OrbitData.get(world.getServer());
            var r=project(world,store,false);if(r==null)return s;
            for(var node:r.nodes.values()){
                if(!node.built()||node.health(r.operating)>800)continue;
                if(!simulate){
                    if(!r.repair(node.socket))return s;
                    store.setDirty();Research.record(world,ownerTeam,"node_repaired");
                }
                return s.copyWithCount(s.getCount()-1);
            }
            return s;
        }
        @Override public ItemStack extractItem(int i,int n,boolean simulate){return ItemStack.EMPTY;}
    };
    @Override public IItemHandler serviceIntake(){return formed&&!isRemoved()?service:null;}
    final IItemHandler port=new InvWrapper(this){
        @Override public ItemStack insertItem(int i,ItemStack stack,boolean sim){
            return formed&&canPlaceItem(i,stack)?super.insertItem(i,stack,sim):stack;
        }
        @Override public ItemStack extractItem(int i,int n,boolean sim){
            return n>0&&i==OUTPUT&&canTakeItemThroughFace(i,stock.get(i),null)?super.extractItem(i,n,sim):ItemStack.EMPTY;
        }
    };
    @Override protected AbstractContainerMenu createMenu(int id,Inventory inv){
        return new AbstractContainerMenu(MenuType.GENERIC_9x1,id){
            @Override public boolean stillValid(Player p){return p instanceof ServerPlayer sp&&access(sp);}
            @Override public ItemStack quickMoveStack(Player p,int i){
                if(!stillValid(p)||i<0||i>=slots.size())return ItemStack.EMPTY;
                var src=slots.get(i);if(!src.hasItem())return ItemStack.EMPTY;
                var stack=src.getItem();var copy=stack.copy();
                if(i<9?!moveItemStackTo(stack,9,slots.size(),true):!canPlaceItem(0,stack)||!moveItemStackTo(stack,0,kind==Kind.RECEIVER?OUTPUT:9,false))
                    return ItemStack.EMPTY;
                if(stack.isEmpty())src.setByPlayer(ItemStack.EMPTY);else src.setChanged();
                src.onTake(p,stack);return copy;
            }
            {
                for(int i=0;i<9;i++)addSlot(new Slot(OrbitalUnit.this,i,8+i*18,18){
                    @Override public boolean mayPlace(ItemStack stack){return canPlaceItem(getContainerSlot(),stack);}
                });
                for(int i=0;i<27;i++)addSlot(new Slot(inv,9+i,8+18*(i%9),49+18*(i/9)));
                for(int i=0;i<9;i++)addSlot(new Slot(inv,i,8+18*i,107));
            }
        };
    }
    void writeJade(CompoundTag t){
        t.putInt("Kind",kind.ordinal());t.putInt("Ring",ring);t.putInt("Missing",missingCount);
        t.putBoolean("Formed",formed);t.putBoolean("Sky",skyClear);
        t.putInt("FE",energy);t.putInt("Cap",getMaxEnergyStored());t.putInt("Fuel",countFuel());
        t.putBoolean("Photons",photons);
        t.putBoolean("Full",kind==Kind.RECEIVER&&!roomForPhoton());
        t.putInt("FocusFE",focused);
        t.putInt("Progress",photons?focused*100/PHOTON_FE:progress*100/cycle());t.putInt("Input",lastDraw);t.putInt("Output",lastOutput);
        t.putInt("Lens",lensTicks);t.putInt("Peers",ports);
        if(level instanceof ServerLevel world){
            var r=project(world,OrbitData.get(world.getServer()),false);
            if(r!=null){t.putInt("Nodes",r.built());t.putInt("Sails",r.sails());t.putInt("Power",r.power());}
        }
    }
    @Override protected void loadAdditional(CompoundTag t,HolderLookup.Provider reg){
        super.loadAdditional(t,reg);
        stock=NonNullList.withSize(9,ItemStack.EMPTY);
        ContainerHelper.loadAllItems(t,stock,reg);
        energy=Math.clamp(t.getInt("Energy"),0,getMaxEnergyStored());
        photons=kind==Kind.RECEIVER&&t.getBoolean("Photons");
        focused=Math.clamp(t.getInt("FocusFE"),0,PHOTON_FE-1);
        progress=Math.clamp(t.getInt("Progress"),0,cycle()-1);
        lensTicks=Math.clamp(t.getInt("LensTicks"),0,LENS_DURATION_TICKS);
        continuity=Math.clamp(t.getInt("Continuity"),0,CONTINUITY);
        ring=Math.clamp(t.getInt("Orbit"),0,4);
        ownerTeam=t.hasUUID("OwnerTeam")?t.getUUID("OwnerTeam"):null;
        unclaimed=ownerTeam==null&&kind==Kind.RECEIVER&&(t.getBoolean("AwaitingTeam")||
            (!t.contains("Photons")&&t.contains("LensTicks")&&t.contains("Energy")));
    }
    @Override protected void saveAdditional(CompoundTag t,HolderLookup.Provider reg){
        super.saveAdditional(t,reg);
        ContainerHelper.saveAllItems(t,stock,reg);
        t.putBoolean("Photons",photons);t.putInt("FocusFE",focused);
        t.putInt("Energy",energy);t.putInt("Progress",progress);t.putInt("LensTicks",lensTicks);
        t.putInt("Continuity",continuity);t.putInt("Orbit",ring);
        if(ownerTeam!=null)t.putUUID("OwnerTeam",ownerTeam);
        else if(unclaimed)t.putBoolean("AwaitingTeam",true);
    }
}
