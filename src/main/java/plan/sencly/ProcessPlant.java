package plan.sencly;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.*;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import plan.sencly.multiblock.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.research.*;

/** Persistent factory inventory. A running job never owns a second copy of its ingredients. */
class ProcessPlant extends BaseContainerBlockEntity implements IEnergyStorage,WorldlyContainer {
    static final int CAP=1_536_000;
    private static final int[] SLOTS=java.util.stream.IntStream.range(0,PlantStock.SIZE).toArray();
    final PlantStock itemsPort=new PlantStock(this);
    final ProcessTanks fluids=new ProcessTanks(this);
    final PlantWork work=new PlantWork(this);
    final String station;
    final MultiblockBlueprint design;
    UUID team;
    Facing front;
    boolean formed,access,quiet,cooling;
    int tiers=1,energy,missing,checkTimer,channels=1,gridLimit;
    private long inputTick=Long.MIN_VALUE;
    private int received;
    private long outputTick=Long.MIN_VALUE;
    private int dispatched;
    private boolean exporting;
    int yardSignal;
    // Construction and load are independent. A two-bay line still has two shells at rest.
    int builtBays;
    boolean rearDrive;
    boolean productionHall(){
        var model=ProcessSeries.get(station);
        return model!=null&&model.hall();
    }
    private void publishDrive(ServerLevel world){
        if(!productionHall())return;
        // Completing a batch clears the paid state one tick before the next admission.
        boolean next=formed&&tiers>=2&&work.active()&&(work.paid()?work.batch>2:rearDrive);
        if(next!=rearDrive){
            rearDrive=next;
            world.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
        }
    }
    private void publishYard(ServerLevel world){
        if(!station.equals("shipyard")||world.getGameTime()%5!=0)return;
        int next=0;
        if(formed){
            var order=primary();
            if(order!=null){
                int missing=0;
                for(int i=0;i<order.inputs().size();i++){
                    var need=order.inputs().get(i);
                    var have=itemsPort.stacks.get(i);
                    if(!have.is(need.getItem())||have.getCount()<need.getCount())missing|=1<<(i/4);
                }
                int step=work.progress<=0?0:Math.clamp(work.progress*120L/(order.ticks()*1000L),1,119);
                for(int i=PlantStock.OUTPUT;i<PlantStock.SIZE;i++){
                    if(!itemsPort.stacks.get(i).isEmpty()){step=120;break;}
                }
                next=step|missing<<8|(fluids.supplied(order,1)?0:1<<14)|(work.active()?1<<15:0)|1<<16;
            }
        }
        if(next!=yardSignal){
            yardSignal=next;
            world.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
        }
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider lookup){
        CompoundTag tag=new CompoundTag();
        if(station.equals("shipyard"))tag.putInt("Yard",yardSignal);
        if(productionHall()){
            tag.putByte("Bays",(byte)builtBays);
            tag.putBoolean("RearDrive",rearDrive);
        }
        return tag;
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){
        return station.equals("shipyard")||productionHall()?net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this):null;
    }
    @Override public void handleUpdateTag(CompoundTag tag,HolderLookup.Provider lookup){
        yardSignal=tag.getInt("Yard");
        builtBays=Math.clamp(tag.getByte("Bays"),0,2);
        rearDrive=builtBays==2&&tag.getBoolean("RearDrive");
    }
    @Override public void onDataPacket(net.minecraft.network.Connection connection,
            net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket packet,HolderLookup.Provider lookup){
        handleUpdateTag(packet.getTag(),lookup);
    }
    private static final Map<RecipeManager,Map<String,List<RecipeHolder<ProcessRecipe>>>> INDEX=
        Collections.synchronizedMap(new WeakHashMap<>());

    ProcessPlant(BlockPos pos,BlockState state){
        super(ProcessMachines.TYPE.get(),pos,state);
        var type=(ProcessMachines.Controller)state.getBlock();
        station=type.name;design=type.design;
        front=Facing.valueOf(state.getValue(ProcessMachines.Controller.FACING).name());
        formed=design==null;gridLimit=design==null?4000:0;
        var model=ProcessSeries.get(station);
        if(model!=null&&design==null){
            // The combined cabinet accepts the largest supply. Access is still checked per order.
            gridLimit=0;
            for(var tool:ProcessSeries.tools(station)){
                tiers=Math.max(tiers,tool.stages());
                gridLimit=Math.max(gridLimit,tool.inlet());
            }
        }
    }
    static void invalidateRecipes(){INDEX.clear();}
    static List<RecipeHolder<ProcessRecipe>> recipes(Level level,String machine){
        if(level==null)return List.of();
        return INDEX.computeIfAbsent(level.getRecipeManager(),manager->{
            Map<String,List<RecipeHolder<ProcessRecipe>>> map=new HashMap<>();
            for(var holder:manager.getAllRecipesFor(ProcessRecipe.TYPE))
                map.computeIfAbsent(holder.value().station(),k->new ArrayList<>()).add(holder);
            WorkcellOrders.index(level,map);
            // Keep the basic menu first when an advanced operation adds many entries.
            map.replaceAll((id,l)->l.stream().sorted(Comparator
                .comparing((RecipeHolder<ProcessRecipe> h)->h.value().profile()!=null&&h.value().profile().additional())
                .thenComparing(h->h.id().toString())).toList());
            return Map.copyOf(map);
        }).getOrDefault(machine,List.of());
    }
    List<RecipeHolder<ProcessRecipe>> jobs(){return recipes(level,station);}
    boolean shipOrder(){
        if(ProcessSeries.dock(station))return true;
        if(!station.equals("orbital_bench")||work.selected.isEmpty())return false;
        var current=primary();
        return current!=null&&current.dock();
    }
    int workSlots(){return shipOrder()?24:8;}
    ProcessRecipe primary(){
        for(var h:jobs())if(listed(h))return h.value();
        return null;
    }
    final boolean direct(){
        return design==null||this instanceof Structure s&&MultiblockHost.version(s)==1;
    }
    boolean generating(){return work.burn>0;}
    boolean readyForIO(){return formed&&access&&!isRemoved();}
    boolean rebind(UUID newTeam){
        if(newTeam==null||newTeam.equals(team)||work.paid()||generating())return false;
        team=newTeam;access=false;checkTimer=0;setChanged();return true;
    }
    boolean claim(ServerPlayer player){
        if(player.isSpectator()||!player.mayBuild()||!player.serverLevel().mayInteract(player,worldPosition))return false;
        UUID key=Research.teamId(player);
        if(key==null)return false;
        if(team==null)rebind(key);
        return player.isCreative()||Objects.equals(team,key);
    }
    enum Gate { OPEN, MACHINE, RESEARCH, SOURCE, OPERATION, PROOF, PRODUCT }
    boolean allowed(ServerLevel world,ProcessRecipe r){return gate(world,r)==Gate.OPEN;}
    Gate gate(ServerLevel world,ProcessRecipe r){
        if(!access||!station.equals(r.station()))return Gate.MACHINE;
        if(!ProcessAccess.allowed(world,team,station,r.requires()))return Gate.RESEARCH;
        var model=r.profile();
        if(model!=null&&!ProcessAccess.allowed(world,team,model.source(),model.gate()))
            return ProcessAccess.allowed(world,team,model.source(),"")?Gate.OPERATION:Gate.SOURCE;
        if(r.needsProof()){
            String product=r.products().isEmpty()?"":BuiltInRegistries.ITEM.getKey(r.products().getFirst().getItem()).toString();
            if(!Research.hasEvent(world,team,model.proof(product)))return Gate.PROOF;
        }
        for(ItemStack out:r.products())if(!ProcessAccess.allowed(world,team,out,""))return Gate.PRODUCT;
        for(var fluid:r.discharges()){
            var medium=BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString();
            if(!ProcessAccess.allowed(world,team,medium,""))return Gate.PRODUCT;
        }
        return Gate.OPEN;
    }
    // Use the same selection rule for automated intake and for starting work.
    boolean listed(RecipeHolder<ProcessRecipe> entry){
        return work.selected.isEmpty()?!entry.value().requiresSelection():work.selected.equals(entry.id().toString());
    }
    boolean accepts(ItemStack stack){
        String target=level instanceof ServerLevel world?FreightOrders.requested(world,team,stack):"";
        for(var h:jobs())if(listed(h)&&h.value().accepts(stack)&&(target.isEmpty()||h.id().toString().equals(target)))return true;
        return false;
    }
    boolean catalyst(ItemStack stack){
        for(var h:jobs())if(listed(h)&&!h.value().catalyst().isEmpty()&&stack.is(h.value().catalyst().getItem()))return true;
        return false;
    }
    boolean catalystOnly(ItemStack stack){
        if(!catalyst(stack))return false;
        for(var h:jobs())if(listed(h))for(var item:h.value().inputs())if(stack.is(item.getItem()))return false;
        return true;
    }
    boolean accepts(FluidStack stack){
        if(cooling&&BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString().equals("sencly:coolant"))return true;
        for(var h:jobs())if(listed(h)&&h.value().accepts(stack))return true;
        return false;
    }
    IFluidHandler port(Direction side){
        if(side==null)return null;
        Direction f=Direction.valueOf(front.name());
        if(side==Direction.UP||side==f.getOpposite())return fluids.face(Role.LIQUID_IN);
        if(side==Direction.DOWN||side==f)return fluids.face(Role.LIQUID_OUT);
        return fluids.face(side==f.getClockWise()?Role.GAS_OUT:Role.GAS_IN);
    }
    void transfer(ServerPlayer p,InteractionHand hand,ItemStack stack){
        var fluid=FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY);
        boolean filled=false;
        if(!fluid.isEmpty()&&readyForIO())filled=FluidUtil.interactWithFluidHandler(p,hand,fluids.intake);
        if(!filled)filled=FluidUtil.interactWithFluidHandler(p,hand,fluids.export);
        if(!filled&&!work.paid()&&!generating())filled=FluidUtil.interactWithFluidHandler(p,hand,fluids.recover);
        if(!filled)p.displayClientMessage(Component.translatable("plant.sencly.port_refused"),true);
    }
    @Override public int getContainerSize(){return PlantStock.SIZE;}
    @Override protected NonNullList<ItemStack> getItems(){return itemsPort.stacks;}
    @Override protected void setItems(NonNullList<ItemStack> items){itemsPort.stacks=items;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){return itemsPort.isItemValid(slot,s);}
    @Override public int[] getSlotsForFace(Direction side){return direct()?SLOTS:new int[0];}
    @Override public boolean canPlaceItemThroughFace(int i,ItemStack s,Direction side){
        return direct()&&readyForIO()&&itemsPort.insertItem(i,s,true).getCount()<s.getCount();
    }
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction side){
        return direct()&&readyForIO()&&slot>=PlantStock.OUTPUT;
    }
    @Override protected Component getDefaultName(){return getBlockState().getBlock().getName();}
    @Override protected AbstractContainerMenu createMenu(int id,Inventory inv){
        return new PlantMenu(id,inv,this);
    }
    @Override public int receiveEnergy(int amount,boolean simulate){
        if(!canReceive()||amount<=0||level==null)return 0;
        long now=level.getGameTime();int remaining=gridLimit-(inputTick==now?received:0);
        int take=Math.clamp(Math.min(remaining,amount),0,CAP-energy);
        if(!simulate&&take>0){
            if(inputTick!=now){inputTick=now;received=0;}
            received+=take;energy+=take;setChanged();
        }
        return take;
    }
    @Override public boolean canReceive(){return readyForIO()&&!ProcessSeries.generator(station);}
    @Override public boolean canExtract(){return !exporting&&readyForIO()&&ProcessSeries.generator(station);}
    @Override public int extractEnergy(int n,boolean simulate){
        if(!canExtract()||level==null)return 0;
        long now=level.getGameTime();
        // The field cassette's cable and external capability share one output budget.
        int limit=energy;
        if(design==null)limit=Math.min(limit,gridLimit-(outputTick==now?dispatched:0));
        int amount=Math.clamp(n,0,limit);
        if(!simulate&&amount>0){
            if(design==null){
                if(outputTick!=now){outputTick=now;dispatched=0;}
                dispatched+=amount;
            }
            energy-=amount;setChanged();
            // Both automated grid delivery and third-party pulls pass through this debit.
            if(level instanceof ServerLevel world)FactoryTelemetry.power(world,team,0,amount);
        }
        return amount;
    }
    @Override public int getEnergyStored(){return energy;}
    @Override public int getMaxEnergyStored(){return CAP;}
    boolean verify(ServerLevel world){
        access=ProcessAccess.allowed(world,team,station,"");
        if(this instanceof Structure multi)return access&&multi.checkAndUpdate(world).formed();
        return access;
    }
    void tick(ServerLevel world){
        if(checkTimer--<=0){
            verify(world);checkTimer=19;
        }
        PlantWork.Status old=work.state;
        work.state=work.advance(world);
        publishYard(world);
        publishDrive(world);
        if(old!=work.state || checkTimer==19){
            int signal=switch(work.state){
                case INPUT,PRODUCT,FEED,DRAIN,CATALYST,COOLANT,BUFFER -> 1;
                case LOCKED,POWER,UNDERVOLTAGE,STAGE,DEPOSIT,SERVICE,OFFLINE -> 2;
                default -> 0;
            };
            WorkshopVisual.indicate(world,worldPosition,work.active(),signal);
        }
        if(old!=work.state){
            if(work.active()&&!quiet&&old!=PlantWork.Status.WORKING&&old!=PlantWork.Status.BROWNOUT)FactoryMute.sound(world,worldPosition,net.minecraft.sounds.SoundEvents.COPPER_BULB_TURN_ON,.23F,.6F);
        }
        if(this instanceof Structure multi&&multi.isEnergyProducer()&&canExtract()&&energy>0)
            for(var p:MultiblockHost.boundEnergyHatches(multi)){
                if(!world.hasChunkAt(p)||!(world.getBlockEntity(p) instanceof MultiblockBlocks.EnergyHatchBE e))continue;
                int budget=e.extractEnergy(Math.min(64000,energy),true);
                if(budget<=0)continue;
                int used;
                exporting=true;
                try{used=Math.clamp(PowerGrid.distribute(world,p,budget),0,budget);}
                finally{exporting=false;}
                if(used>0)e.extractEnergy(used,false);
            }
        if(design==null&&canExtract()&&energy>0){
            int offer=extractEnergy(gridLimit,true);
            if(offer>0){
                int sent;
                exporting=true;
                try{sent=Math.clamp(PowerGrid.distribute(world,worldPosition,offer),0,offer);}
                finally{exporting=false;}
                if(sent>0)extractEnergy(sent,false);
            }
        }
        int genTick=work.state==PlantWork.Status.GENERATING?work.generation:0;
        if(genTick>0)FactoryTelemetry.power(world,team,genTick,0);
    }
    void writeJade(CompoundTag tag){
        tag.putString("Mode",work.state.key());tag.putInt("FE",energy);tag.putInt("Heat",work.kelvin);
        tag.putInt("Pressure",work.bar);tag.putInt("Channels",channels);
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.loadAdditional(tag,lookup);
        team=tag.hasUUID("ResearchTeam")?tag.getUUID("ResearchTeam"):null;
        energy=Math.clamp(tag.getInt("Energy"),0,CAP);
        itemsPort.stacks=NonNullList.withSize(PlantStock.SIZE,ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag,itemsPort.stacks,lookup);
        boolean old=!tag.contains("ProcessVersion")&&station.equals("chemical_reactor");
        if(old){
            int returned=WorkshopUpgrade.chemistry(tag.getString("Running"),tag.getInt("Progress"),tag.getInt("ProgressCarry"));
            energy=Math.min(CAP,energy+returned);
            for(int i=0;i<2;i++){
                itemsPort.stacks.set(PlantStock.OUTPUT+i,itemsPort.stacks.get(7+i));
                itemsPort.stacks.set(7+i,ItemStack.EMPTY);
            }
        }
        try{front=Facing.valueOf(tag.getString("Front"));}catch(IllegalArgumentException ignored){}
        fluids.load(tag,lookup);work.load(old?new CompoundTag():tag);
        access=false;checkTimer=0;
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.saveAdditional(tag,lookup);tag.putInt("ProcessVersion",2);
        if(team!=null)tag.putUUID("ResearchTeam",team);tag.putString("Front",front.name());
        tag.putInt("Energy",energy);
        ContainerHelper.saveAllItems(tag,itemsPort.stacks,lookup);
        fluids.save(tag,lookup);work.save(tag);
    }

    static final class Structure extends ProcessPlant implements MultiblockHost {
        Structure(BlockPos p,BlockState s){super(p,s);}
        @Override public UUID factoryTeam(){return team;}
        @Override public MultiblockBlueprint blueprint(){return design;}
        @Override public Facing preferredFacing(){return front;}
        @Override public IItemHandler multiblockItems(){return readyForIO()?itemsPort:null;}
        @Override public IItemHandler serviceIntake(){return readyForIO()?work.serviceIntake:null;}
        @Override public IFluidHandler multiblockFluids(Role role){return readyForIO()?fluids.face(role):null;}
        @Override public boolean canDismantle(){return fluids.empty()&&!generating();}
        @Override public int receiveMultiblockEnergy(int amount,boolean simulate){return receiveEnergy(amount,simulate);}
        @Override public boolean isEnergyProducer(){return design==MultiblockBlueprint.FUSION_STATION;}
        @Override public int extractMultiblockEnergy(int amount,boolean simulate){return extractEnergy(amount,simulate);}
        @Override public void service(ServerPlayer p){
            if(!claim(p))return;
            if(p.isShiftKeyDown())work.control(p,3);
            else p.openMenu(this);
        }
        @Override public CheckResult checkAndUpdate(ServerLevel world){
            var result=MultiblockHost.validateAndBind(world,worldPosition,design,front);
            boolean before=formed;
            formed=result.formed();missing=result.mismatches().size();
            tiers=formed?result.tiers():0;channels=1;quiet=false;cooling=false;gridLimit=0;
            if(formed){
                front=result.facing();
                var current=MultiblockHost.activeDesign(this);
                for(var slot:current.slotsForTiers(tiers)){
                    switch(slot.role()){
                        case CHILLER -> cooling=true;
                        case DUCT -> {
                            var pos=MultiblockHost.toBlockPos(slot.place(MultiblockHost.toPos(worldPosition),front));
                            if(world.getBlockState(pos).is(MultiblockBlocks.KIT.get(Role.MUFFLER).get()))quiet=true;
                        }
                        default -> {}
                    }
                }
                for(var pos:result.energyHatches())
                    if(world.getBlockEntity(MultiblockHost.toBlockPos(pos)) instanceof MultiblockBlocks.EnergyHatchBE e)
                        gridLimit+=GridPhysics.rating(e.powerTier());
                if(current.version()==1)gridLimit=Math.max(1000,gridLimit);
                channels=switch(station){
                    case "processing_array" -> 2*tiers;
                    case "chemical_reactor" -> ChemicalTower.channels(current.version(),tiers);
                    case "reaction_plant","wash_plant" -> 2;
                    case "mining_field" -> 3;
                    default -> ProcessSeries.get(station)!=null?2*tiers:1;
                };
            }
            if(before!=formed){invalidateCapabilities();setChanged();}
            boolean resize=productionHall()&&builtBays!=tiers;
            if(resize){
                builtBays=tiers;
                if(tiers<2)rearDrive=false;
            }
            MultiblockVisual.setFormed(world,worldPosition,formed,front);
            // Extending a bay can leave the formed flag unchanged, as can loading a saved controller.
            if(resize)world.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
            return result;
        }
    }
}
