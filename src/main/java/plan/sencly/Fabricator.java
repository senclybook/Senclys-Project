package plan.sencly;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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
import plan.sencly.research.Research;
import plan.sencly.research.ResearchTree;

/** Holds the work order and its inventory. Only linked hatches are automation ports. */
final class Fabricator extends BaseContainerBlockEntity implements MultiblockHost, WorldlyContainer {
    static final int OUTPUT=8, SIZE=9, CAPACITY=64_000, PURGE_TICKS=200, PURGE_RATE=4;
    static final List<String> STATIONS=List.of("induction_furnace","lithography_array","orbital_line");
    enum Status { STRUCTURE, PORT, TEAM, PAUSED, PURGING, POWER, READY, RESEARCH, HEAT, INPUT, OUTPUT, RUNNING, SECOND_PORT, REMOVED }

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
    boolean paired=true, phase;

    Fabricator(BlockPos pos,BlockState state) {
        super(IndustrialWorks.TYPE.get(),pos,state);
        pattern=((IndustrialWorks.Controller)state.getBlock()).blueprint;
        station=STATIONS.indexOf(pattern.id().substring(pattern.id().indexOf(':')+1));
    }

    static List<RecipeHolder<FabricationRecipe>> recipes(Level world,int station) {
        if (station<0 || station>=STATIONS.size()) return List.of();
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
        if (key==null || key.equals(team)) return false;
        team=key;
        setChanged();
        return true;
    }

    @Override public UUID factoryTeam() { return team; }
    @Override public MultiblockBlueprint blueprint() { return pattern; }
    @Override public Facing preferredFacing() { return front; }

    @Override public CheckResult checkAndUpdate(ServerLevel world) {
        CheckResult result=MultiblockHost.validateAndBind(world,worldPosition,pattern,front);
        formed=result.formed();
        missing=result.mismatches().size();
        lanes=formed && !result.itemHatches().isEmpty() ? Math.min(2,result.energyHatches().size()) : 0;
        if (formed && front!=result.facing()) {
            front=result.facing();
            setChanged();
        }
        if (!formed && purity!=0) { purity=0; setChanged(); }
        phase=formed && station==0 && world.getBlockState(MultiblockHost.toBlockPos(
            front.toWorld(MultiblockHost.toPos(worldPosition),-1,1,0))).is(IndustrialWorks.PHASE_COIL.get());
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
        int gain=Math.min(Math.min(1000,amount),CAPACITY-energy);
        if (!simulate && gain>0) { energy+=gain; super.setChanged(); }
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

    private boolean eligible(ServerLevel level,FabricationRecipe r) {
        return (!r.hot() || phase) && plan.sencly.research.ProcessAccess.allowed(level,team,r.result(),r.requires());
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
                if (eligible(world,r)) score+=10;
                if (fits(r,1)) score+=5;
            }
            if (score>best) { best=score; shown=i; order=h; }
        }
        // With no stock, show a preview of the first recipe but do not start an order.
        if (best==0 && target.isEmpty()) order=null;
        dirty=false;
    }

    private Status operate(ServerLevel world) {
        if (--checkIn<=0) {
            checkAndUpdate(world);
            dirty=true;
        }
        if (dirty) select(world);
        if (!formed) return Status.STRUCTURE;
        if (lanes==0) return Status.PORT;
        if (team==null) return Status.TEAM;
        if (world.hasNeighborSignal(worldPosition)) return Status.PAUSED;
        if (station==1 && purity<PURGE_TICKS) {
            if (energy<PURGE_RATE) return Status.POWER;
            purity++;
            energy-=PURGE_RATE;
            super.setChanged();
            return Status.PURGING;
        }
        if (order==null) return locked.isEmpty() && running.isEmpty() ? Status.READY : Status.REMOVED;
        var recipe=order.value();
        if (!plan.sencly.research.ProcessAccess.allowed(world,team,recipe.result(),recipe.requires())) return Status.RESEARCH;
        if (recipe.hot() && !phase) return Status.HEAT;
        if (running.isEmpty()) {
            batch=paired && lanes>=2 && supplied(recipe,2) && fits(recipe,2) ? 2 : 1;
        }
        if (lanes<batch) return Status.SECOND_PORT;
        if (!supplied(recipe,batch)) return Status.INPUT;
        if (!fits(recipe,batch)) return Status.OUTPUT;
        int draw=recipe.rate()*batch;
        if (energy<draw) return Status.POWER;
        int speed=phase && !recipe.hot() ? 2 : 1;
        boolean finish=progress+speed>=recipe.ticks();
        if (finish || progress==0) {
            // Re-read structure and recipe before the first powered tick and at the commit boundary.
            var before=order;
            if (!checkAndUpdate(world).formed()) return Status.STRUCTURE;
            if (order!=before) return Status.READY;
            if (lanes<batch) return lanes==0 ? Status.PORT : Status.SECOND_PORT;
            if (recipe.hot() && !phase) return Status.HEAT;
            speed=phase && !recipe.hot() ? 2 : 1;
        }
        energy-=draw;
        progress+=speed;
        running=order.id().toString();
        if (progress>=recipe.ticks()) {
            // Inputs are never removed while the machine is stalled, unloaded or dismantled.
            for (var cost:recipe.inputs()) {
                int need=cost.getCount()*batch;
                for (int slot=0;slot<OUTPUT && need>0;slot++) {
                    ItemStack stack=items.get(slot);
                    if (!accepts(cost,stack)) continue;
                    int take=Math.min(need,stack.getCount());
                    stack.shrink(take);
                    need-=take;
                }
            }
            var out=items.get(OUTPUT);
            int count=recipe.result().getCount()*batch;
            if (out.isEmpty()) items.set(OUTPUT,recipe.result().copyWithCount(count));
            else out.grow(count);
            Research.produced(world,team,items.get(OUTPUT));
            clearOrder();
        }
        super.setChanged();
        return Status.RUNNING;
    }
    void tick(ServerLevel world) {
        status=operate(world);
        boolean lamp=status==Status.RUNNING || status==Status.PURGING;
        if (getBlockState().getValue(WorkshopVisual.WORKING)!=lamp) WorkshopVisual.set(world,worldPosition,lamp);
    }
    private void clearOrder() {
        running="";
        progress=0;
        batch=1;
        dirty=true;
    }

    boolean auto() { return locked.isEmpty(); }
    boolean control(ServerPlayer player,int code) {
        if (!stillValid(player) || player.isSpectator() || !player.mayBuild()
                || !player.hasPermissions(2) && !Objects.equals(team,Research.teamId(player))) return false;
        if (code==3) paired=!paired;
        else if (code==4) clearOrder();
        else {
            if (progress!=0 && status!=Status.REMOVED) return false;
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
                if (occupied>=(stack.getMaxStackSize()==1 && paired && lanes==2 ? 2 : 1)) return stack;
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
        tag.putInt("Energy",energy);
        tag.putInt("Batch",batch);
        tag.putInt("Purity",purity);
        tag.putInt("Progress",progress);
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
        energy=Math.clamp(tag.getInt("Energy"),0,CAPACITY);
        batch=Math.clamp(tag.getInt("Batch"),1,2);
        purity=Math.clamp(tag.getInt("Purity"),0,PURGE_TICKS);
        progress=running.isEmpty()?0:Math.clamp(tag.getInt("Progress"),0,2399);
        checkIn=0;
        dirty=true;
        formed=false;
        order=null;
    }
}
