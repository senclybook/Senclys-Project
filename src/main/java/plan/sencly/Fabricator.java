package plan.sencly;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.research.ProcessAccess;
import plan.sencly.research.Research;
import plan.sencly.research.ResearchTree;

/** Holds the work order and its inventory. Only linked hatches are automation ports. */
final class Fabricator extends BaseContainerBlockEntity implements MultiblockHost, WorldlyContainer {
    static final int OUTPUT=8, SIZE=9, CAPACITY=1_280_000, PURGE_TICKS=200, PURGE_RATE=4;
    static final List<String> STATIONS=List.of("induction_furnace","lithography_array","orbital_line");
    enum Status { STRUCTURE, PORT, TEAM, PAUSED, PURGING, POWER, READY, RESEARCH, HEAT, INPUT, OUTPUT, RUNNING, SECOND_PORT, REMOVED, UNDERVOLTAGE, SECTIONS, BROWNOUT }

    private final MultiblockBlueprint pattern;
    final int station;
    private NonNullList<ItemStack> items=NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private UUID team;
    private Facing front=Facing.NORTH;
    private boolean formed, dirty=true;
    private int checkIn;
    private String locked="", running="";
    private List<RecipeHolder<FabricationRecipe>> jobs=List.of();
    private RecipeHolder<FabricationRecipe> order;

    Status status=Status.STRUCTURE;
    int energy, progress, batch=1, purity, lanes, missing, shown=-1;
    boolean paired=true, phase, operatorHold;
    int limit,maxPort,sections,actual;
    private long receivedTick=Long.MIN_VALUE;
    private int received,credit,unit;
    private static final Map<net.minecraft.world.item.crafting.RecipeManager,Map<Integer,List<RecipeHolder<FabricationRecipe>>>> CACHE=new WeakHashMap<>();
    static void invalidateRecipes(){synchronized(CACHE){CACHE.clear();}}

    Fabricator(BlockPos pos,BlockState state) {
        super(IndustrialWorks.TYPE.get(),pos,state);
        front=MultiblockVisual.front(state);
        pattern=((IndustrialWorks.Controller)state.getBlock()).blueprint;
        station=STATIONS.indexOf(pattern.id().substring(pattern.id().indexOf(':')+1));
    }

    static List<RecipeHolder<FabricationRecipe>> recipes(Level world,int station) {
        if (station<0 || station>=STATIONS.size()) return List.of();
        synchronized(CACHE){
            return CACHE.computeIfAbsent(world.getRecipeManager(),m->new HashMap<>())
                .computeIfAbsent(station,key->index(world,key));
        }
    }
    private static List<RecipeHolder<FabricationRecipe>> index(Level world,int station){
        var sequence=List.copyOf(ResearchTree.NODES.keySet());
        return world.getRecipeManager().getAllRecipesFor(FabricationRecipe.TYPE).stream()
            .filter(h -> h.value().station().equals(STATIONS.get(station)))
            .sorted(Comparator.<RecipeHolder<FabricationRecipe>>comparingInt(h -> sequence.indexOf(h.value().requires()))
                .thenComparing(h -> h.id().toString())).toList();
    }

    void placed(ServerPlayer p) {
        front=Facing.valueOf(p.getDirection().getOpposite().name());
        bindIfNeeded(p);
    }

    void bindIfNeeded(ServerPlayer p) {
        if (team==null) rebindResearchTeam(Research.teamId(p));
    }

    boolean rebindResearchTeam(UUID key) {
        if (key==null || key.equals(team) || team!=null&&(!running.isEmpty()||progress>0||credit>0)) return false;
        team=key;checkIn=0;
        setChanged();
        return true;
    }

    @Override public boolean stillValid(net.minecraft.world.entity.player.Player p){
        return super.stillValid(p)&&(!(p instanceof ServerPlayer sp)||!sp.isSpectator()&&sp.mayBuild()
            &&sp.serverLevel().mayInteract(sp,worldPosition)&&(sp.isCreative()||Objects.equals(team,Research.teamId(sp))));
    }
    @Override public UUID factoryTeam() { return team; }
    @Override public MultiblockBlueprint blueprint() { return pattern; }
    @Override public Facing preferredFacing() { return front; }

    @Override public CheckResult checkAndUpdate(ServerLevel world) {
        CheckResult result=MultiblockHost.validateAndBind(world,worldPosition,pattern,front);
        dirty=true; // A changed inlet, coil or section can make another order runnable.
        formed=result.formed();
        missing=result.mismatches().size();
        limit=maxPort=lanes=sections=0;
        if(formed){
            sections=result.tiers();
            for(var hatch:result.energyHatches()){
                if(world.getBlockEntity(MultiblockHost.toBlockPos(hatch)) instanceof MultiblockBlocks.EnergyHatchBE inlet){
                    int rate=GridPhysics.rating(inlet.powerTier());limit+=rate;maxPort=Math.max(rate,maxPort);
                }
            }
            limit=Math.min(64000,limit);
            if(!result.itemHatches().isEmpty()&&limit>0)lanes=IndustrialWorks.lanes(this,result.energyHatches().size());
        }
        if (formed && front!=result.facing()) {
            front=result.facing();
            setChanged();
        }
        if (!formed && purity!=0) { purity=0; setChanged(); }
        phase=false;
        if(formed&&station==0){
            for(var spot:MultiblockHost.activeDesign(this).slotsForTiers(sections)){
                if(spot.role()!=Role.HEAT_COIL)continue;
                var at=MultiblockHost.toBlockPos(spot.place(MultiblockHost.toPos(worldPosition),front));
                phase=world.getBlockState(at).is(IndustrialWorks.PHASE_COIL.get());
                if(!phase)break;
            }
        }
        MultiblockVisual.setFormed(world,worldPosition,formed,front);
        var fresh=recipes(world,station);
        boolean changed=fresh.size()!=jobs.size();
        for (int i=0;!changed && i<jobs.size();i++) changed=fresh.get(i).value()!=jobs.get(i).value();
        if (changed) {
            jobs=fresh;
            dirty=true;
            order=null;
        }
        checkIn=20;
        return result;
    }

    @Override public int receiveMultiblockEnergy(int amount,boolean simulate) {
        if (isRemoved() || !formed || lanes==0 || amount<=0) return 0;
        if(level==null)return 0;
        long now=level.getGameTime();
        int used=receivedTick==now?received:0;
        int gain=Math.clamp(Math.min(limit-used,amount),0,CAPACITY-energy);
        if (!simulate && gain>0) { energy+=gain; received=used+gain;receivedTick=now;super.setChanged(); }
        return gain;
    }
    @Override public IItemHandler multiblockItems() { return formed && lanes>0 && !isRemoved() ? port : null; }
    @Override public int getContainerSize() { return SIZE; }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> list) { items=list; dirty=true; }
    @Override public void setChanged() { dirty=true; super.setChanged(); }
    @Override protected Component getDefaultName() { return getBlockState().getBlock().getName(); }
    @Override protected AbstractContainerMenu createMenu(int id,Inventory inv) { return new WorksMenu(id,inv,this); }

    // Do not eat a charged accumulator or a renamed item. A discharged cell can retain a zero-valued tag.
    static boolean accepts(ItemStack cost, ItemStack actual) {
        return ItemStack.isSameItemSameComponents(cost,actual)
            || cost.is(TieredPower.ENERGY_CELL.get()) && actual.is(cost.getItem())
               && TieredPower.getCellEnergy(actual)==0 && !actual.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
    }
    private int available(ItemStack cost) {
        int count=0;
        for (int i=0;i<OUTPUT;i++) if (accepts(cost,items.get(i))) count+=items.get(i).getCount();
        return count;
    }
    private boolean supplied(FabricationRecipe recipe,int n) {
        for (ItemStack input:recipe.inputs()) if (available(input)<input.getCount()*n) return false;
        return true;
    }
    private boolean fits(FabricationRecipe recipe,int n) {
        ItemStack product=recipe.result(), out=items.get(OUTPUT);
        return (out.isEmpty() || ItemStack.isSameItemSameComponents(product,out))
            && out.getCount()+product.getCount()*n<=getMaxStackSize(product);
    }

    private boolean unlocked(ServerLevel world,FabricationRecipe recipe){
        return ProcessAccess.allowed(world,team,pattern.controllerId(),recipe.requires())
            &&ProcessAccess.allowed(world,team,recipe.result(),recipe.requires());
    }
    private void select(ServerLevel world) {
        shown=-1;
        order=null;
        int best=-1;
        String target=running.isEmpty() ? locked : running;
        for (int i=0;i<jobs.size();i++) {
            var h=jobs.get(i);
            if (!target.isEmpty() && !target.equals(h.id().toString())) continue;
            FabricationRecipe r=h.value();
            int score=0;
            for (ItemStack cost:r.inputs()) if (available(cost)>0) score++;
            if (supplied(r,1)) {
                score+=10;
                // A runnable recipe outranks every full but blocked set of up to eight inputs.
                var gate=ready(world,r,1);
                if(gate==Status.READY)score+=30;
                else if(gate==Status.OUTPUT)score+=10;
                else if(fits(r,1))score+=5;
            }
            if (score>best) { best=score; shown=i; order=h; }
        }
        // With no stock, show a preview of the first recipe but do not start an order.
        if (best==0 && target.isEmpty()) order=null;
        dirty=false;
    }

    private Status ready(ServerLevel world,FabricationRecipe recipe,int n){
        if(!formed)return Status.STRUCTURE;
        if(lanes==0)return Status.PORT;
        if(team==null)return Status.TEAM;
        if(!unlocked(world,recipe))return Status.RESEARCH;
        if(recipe.hot()&&!phase)return Status.HEAT;
        if(recipe.sections()>sections&&MultiblockHost.version(this)!=1)return Status.SECTIONS;
        if(lanes<n)return Status.SECOND_PORT;
        if(maxPort<recipe.rate()||limit<IndustrialWorks.cost(this,recipe.rate()*n,running.isEmpty()?0:unit))return Status.UNDERVOLTAGE;
        if(!supplied(recipe,n))return Status.INPUT;
        if(!fits(recipe,n))return Status.OUTPUT;
        return Status.READY;
    }
    private Status operate(ServerLevel world) {
        actual=0;
        if(--checkIn<=0)checkAndUpdate(world);
        if(dirty)select(world);
        if(!formed)return Status.STRUCTURE;
        if(lanes==0)return Status.PORT;
        if(team==null)return Status.TEAM;
        if(!ProcessAccess.allowed(world,team,pattern.controllerId(),""))return Status.RESEARCH;
        if(operatorHold||world.hasNeighborSignal(worldPosition))return Status.PAUSED;
        if(station==1&&purity<PURGE_TICKS){
            if(energy<PURGE_RATE)return Status.POWER;
            purity++;energy-=PURGE_RATE;actual=PURGE_RATE;super.setChanged();
            return Status.PURGING;
        }
        if(order==null)return locked.isEmpty()&&running.isEmpty()?Status.READY:Status.REMOVED;
        var recipe=order.value();
        if(running.isEmpty()){
            batch=1;
            if(paired)for(int n=lanes;n>1;n--)if(ready(world,recipe,n)==Status.READY){batch=n;break;}
        }
        var status=ready(world,recipe,batch);
        if(status!=Status.READY)return status;
        int rate=IndustrialWorks.cost(this,recipe.rate()*batch,running.isEmpty()?0:unit);
        if(unit!=rate){
            if(unit!=0)progress=credit=0;
            unit=rate;
        }
        int speed=phase&&!recipe.hot()?2:1;
        if(running.isEmpty()||progress+speed>=recipe.ticks()){
            var before=order;
            if(!checkAndUpdate(world).formed())return Status.STRUCTURE;
            if(order!=before)return Status.READY;
            status=ready(world,recipe,batch);
            if(status!=Status.READY)return status;
            speed=phase&&!recipe.hot()?2:1;
        }
        if(energy<=0)return Status.POWER;
        // Fractional progress survives power cuts and saves. Full speed never skips payment.
        int due=Math.min(limit,rate*speed);
        int remaining=(recipe.ticks()-progress)*rate-credit;
        if(remaining<=0){clearOrder();super.setChanged();return Status.READY;}
        actual=Math.min(remaining,Math.min(due,energy));energy-=actual;
        int paid=actual+credit;progress+=paid/rate;credit=paid%rate;
        running=order.id().toString();
        if(progress>=recipe.ticks()){
            List<ItemStack> used=new ArrayList<>();
            for(var cost:recipe.inputs()){
                int need=cost.getCount()*batch;
                for(int slot=0;slot<OUTPUT&&need>0;slot++){
                    ItemStack stack=items.get(slot);
                    if(!accepts(cost,stack))continue;
                    var take=stack.split(need);need-=take.getCount();used.add(take);
                }
            }
            var out=items.get(OUTPUT);
            int count=recipe.result().getCount()*batch;
            if(out.isEmpty())items.set(OUTPUT,recipe.result().copyWithCount(count));
            else out.grow(count);
            Research.record(world,team,"operate_"+STATIONS.get(station));
            Research.produced(world,team,items.get(OUTPUT));
            if(recipe.sections()>1)
                Research.record(world,team,ProcessSeries.prototype(net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .getKey(recipe.result().getItem()).toString()));
            FreightOrders.consumed(world,team,used);
            for(var taken:used)if(!taken.isEmpty())FactoryTelemetry.consumed(world,team,taken.getItem(),taken.getCount());
            FactoryTelemetry.produced(world,team,recipe.result().getItem(),count);
            if(batch>1)Research.record(world,team,"parallel_run");
            clearOrder();
        }
        super.setChanged();
        return actual<Math.min(due,remaining)?Status.BROWNOUT:Status.RUNNING;
    }
    void tick(ServerLevel world) {
        status=operate(world);
        publishLine(world);
        boolean lamp=status==Status.RUNNING || status==Status.BROWNOUT || status==Status.PURGING;
        int signal=switch(status){
            case INPUT,OUTPUT -> 1;
            case TEAM,PORT,POWER,RESEARCH,HEAT,SECOND_PORT,UNDERVOLTAGE,SECTIONS -> 2;
            default -> 0;
        };
        var state=getBlockState();
        if(state.getValue(WorkshopVisual.WORKING)!=lamp || state.getValue(WorkshopVisual.SIGNAL)!=signal)
            WorkshopVisual.indicate(world,worldPosition,lamp,signal);
    }
    // Publish only a small quantized workpiece position, never inventory or team NBT.
    int lineDisplay;
    private float previousStep;
    private long stepAt;
    float workPosition(float partial){
        float step=lineDisplay&255;
        if(level==null||!getBlockState().getValue(WorkshopVisual.WORKING))return step;
        float time=Math.clamp((level.getGameTime()-stepAt+partial)/5f,0,1);
        return previousStep+(step-previousStep)*time;
    }
    private void publishLine(ServerLevel world) {
        if(station!=2)return;
        int next=0;
        if(formed&&MultiblockHost.version(this)==2&&sections>0){
            next=sections<<8;
            if(!running.isEmpty()&&order!=null){
                next|=Math.clamp((long)progress*120/Math.max(1,order.value().ticks()),1,120);
                next|=Math.clamp(batch,1,4)<<12;
            }
        }
        if(lineDisplay==next)return;
        if((lineDisplay>>>8)!=(next>>>8)||world.getGameTime()%5==0) {
            lineDisplay=next;
            world.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),
                net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider lookup){
        var tag=new CompoundTag();
        if(station==2)tag.putInt("Rail",lineDisplay);
        return tag;
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){
        return station==2?net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this):null;
    }
    @Override public void handleUpdateTag(CompoundTag tag,HolderLookup.Provider lookup){
        int next=tag.getInt("Rail");
        previousStep=level==null||(next>>>8)!=(lineDisplay>>>8)||(next&255)<(lineDisplay&255)?
            next&255:workPosition(0);
        stepAt=level==null?0:level.getGameTime();
        lineDisplay=next;
    }
    @Override public void onDataPacket(net.minecraft.network.Connection connection,
            net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket packet,HolderLookup.Provider lookup){
        handleUpdateTag(packet.getTag(),lookup);
    }
    private void clearOrder() {
        running="";
        progress=0;credit=unit=0;
        batch=1;
        dirty=true;
    }

    boolean auto() { return locked.isEmpty(); }
    boolean paid() { return progress>0||credit>0; }
    int displayedDemand(){
        if(shown<0||shown>=jobs.size())return 0;
        return IndustrialWorks.cost(this,jobs.get(shown).value().rate()*batch,running.isEmpty()?0:unit);
    }
    private boolean canControl(ServerPlayer player){
        return stillValid(player)&&(player.hasPermissions(2)||Objects.equals(team,Research.teamId(player)));
    }
    boolean pin(ServerPlayer player,ResourceLocation id){
        if(!canControl(player)||paid()||team==null)return false;
        var world=player.serverLevel();
        var current=recipes(world,station);
        for(var job:current){
            if(!job.id().equals(id))continue;
            if(!unlocked(world,job.value()))return false;
            jobs=current;locked=id.toString();clearOrder();setChanged();select(world);return true;
        }
        return false;
    }
    boolean control(ServerPlayer player,int code) {
        if(!canControl(player))return false;
        if(code==5||code==6){
            operatorHold=code==5;
            super.setChanged();return true;
        }
        if(code==4){
            if(!operatorHold||!paid())return false;
            clearOrder();
        }else if(paid())return false;
        else if(code==3){paired=!paired;clearOrder();}
        else {
            if (code==0) locked="";
            else if ((code==1 || code==2) && !jobs.isEmpty()) {
                int next=auto() && shown>=0 ? shown : Math.floorMod(shown+(code==1?-1:1),jobs.size());
                locked=jobs.get(next).id().toString();
            } else return false;
            clearOrder();
        }
        setChanged();
        select(player.serverLevel());
        return true;
    }

    @Override public boolean canPlaceItem(int slot,ItemStack stack) {
        if (slot<0 || slot>=OUTPUT || stack.isEmpty() || isRemoved()) return false;
        for (var job:jobs) {
            if (!auto() && !locked.equals(job.id().toString())) continue;
            for (var cost:job.value().inputs()) if (accepts(cost,stack)) return true;
        }
        return false;
    }
    // The controller is for manual use. Vanilla hoppers must also use a hatch.
    @Override public int[] getSlotsForFace(Direction side) { return new int[0]; }
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack stack,Direction side) { return false; }
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side) { return false; }

    private final IItemHandler port=new IItemHandler() {
        private final InvWrapper wrapper=new InvWrapper(Fabricator.this);
        @Override public int getSlots() { return SIZE; }
        @Override public ItemStack getStackInSlot(int slot) { return isRemoved() ? ItemStack.EMPTY : getItem(slot); }
        @Override public int getSlotLimit(int slot) { return getMaxStackSize(); }
        @Override public boolean isItemValid(int slot,ItemStack stack) { return canPlaceItem(slot,stack); }
        @Override public ItemStack insertItem(int slot,ItemStack stack,boolean simulate) {
            if (multiblockItems()==null || !canPlaceItem(slot,stack)) return stack;
            // Reserve room for the other ingredients. Non-stackable cells need a slot per lane.
            if (items.get(slot).isEmpty()) {
                int occupied=0;
                for (int i=0;i<OUTPUT;i++) if (items.get(i).is(stack.getItem())) occupied++;
                if (occupied>=(stack.getMaxStackSize()==1 && paired ? Math.max(1,lanes) : 1)) return stack;
            }
            return wrapper.insertItem(slot,stack,simulate);
        }
        @Override public ItemStack extractItem(int slot,int amount,boolean simulate) {
            return slot==OUTPUT && amount>0 && multiblockItems()!=null
                ? wrapper.extractItem(slot,amount,simulate) : ItemStack.EMPTY;
        }
    };

    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider reg) {
        super.saveAdditional(tag,reg);
        ContainerHelper.saveAllItems(tag,items,reg);
        if (team!=null) tag.putUUID("ResearchTeam",team);
        tag.putString("Front",front.name());
        tag.putString("Recipe",locked);
        tag.putString("Running",running);
        tag.putBoolean("Single",!paired);
        tag.putBoolean("OperatorHold",operatorHold);
        tag.putInt("Energy",energy);
        tag.putInt("Batch",batch);
        tag.putInt("Purity",purity);
        tag.putInt("Progress",progress);tag.putInt("Credit",credit);tag.putInt("Cost",unit);
    }

    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider reg) {
        super.loadAdditional(tag,reg);
        items=NonNullList.withSize(SIZE,ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag,items,reg);
        team=tag.hasUUID("ResearchTeam") ? tag.getUUID("ResearchTeam") : null;
        for (Facing f:Facing.values()) if (f.name().equals(tag.getString("Front"))) front=f;
        locked=tag.getString("Recipe");
        running=tag.getString("Running");
        paired=!tag.getBoolean("Single");
        operatorHold=tag.getBoolean("OperatorHold");
        energy=Math.clamp(tag.getInt("Energy"),0,CAPACITY);
        batch=Math.clamp(tag.getInt("Batch"),1,4);
        unit=Math.clamp(tag.getInt("Cost"),0,64000);credit=Math.clamp(tag.getInt("Credit"),0,Math.max(0,unit-1));
        purity=Math.clamp(tag.getInt("Purity"),0,PURGE_TICKS);
        progress=running.isEmpty()?0:Math.clamp(tag.getInt("Progress"),0,2399);
        if(!tag.contains("Cost")&&!running.isEmpty()){
            int returned=WorkshopUpgrade.fabrication(running,progress,batch);
            energy=Math.min(CAPACITY,energy+returned);
            clearOrder();
        }
        checkIn=0;
        dirty=true;
        formed=false;
        order=null;
    }
}
