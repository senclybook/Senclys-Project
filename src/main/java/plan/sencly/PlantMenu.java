package plan.sencly;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.fluids.FluidStack;

/** The server sends only quantities and indexes. Names and icons use the client's local resources. */
final class PlantMenu extends AbstractContainerMenu {
    static final int W=294,H=218,TANK=24,FLAGS=40,FIELDS=FLAGS+5;
    final Container stock;
    final ContainerData data;
    private final Inventory owner;
    PlantMenu(int n,Inventory inv){this(n,inv,new SimpleContainer(PlantStock.SIZE),new SimpleContainerData(FIELDS));}
    PlantMenu(int n,Inventory inv,ProcessPlant plant){
        this(n,inv,plant,new ContainerData(){
            @Override public int get(int i){
                var w=plant.work;
                if(i==FLAGS){
                    int flags=(w.held?1:0)|(w.paid()?2:0);
                    if(w.state==PlantWork.Status.LOCKED&&plant.getLevel() instanceof net.minecraft.server.level.ServerLevel world){
                        int index=w.displayedIndex();
                        var jobs=plant.jobs();
                        if(index>=0&&index<jobs.size())flags|=plant.gate(world,jobs.get(index).value()).ordinal()<<2;
                    }
                    return flags;
                }
                if(i>FLAGS){
                    int demand=w.displayedDemand(i<=FLAGS+2?1:w.batch);
                    return (i-FLAGS)%2==1?demand&32767:demand>>>15;
                }
                if(i>=TANK){
                    var medium=plant.fluids.value((i-TANK)/2);
                    if(medium.isEmpty())return 0;
                    return i%2==0?BuiltInRegistries.FLUID.getId(medium.getFluid()):medium.getAmount();
                }
                return switch(i){
                    case 0->ProcessMachines.DEVICES.indexOf(plant.station);
                    case 1->w.state.ordinal();case 2->w.displayedIndex();
                    case 3->plant.energy&32767;case 4->plant.energy>>>15;
                    case 5->w.progress&32767;case 6->w.progress>>>15;
                    case 7->w.kelvin;case 8->w.bar;case 9->w.mode;case 10->w.targetK();case 11->w.targetBar();
                    case 12->w.parallel?1:0;case 13->w.batch;case 14->plant.channels;
                    case 15->w.selected.isEmpty()?1:0;case 16->plant.tiers;case 17->w.draw&32767;case 18->w.draw>>>15;
                    case 19->w.displayedWear();case 20->w.serviceTicks/360;case 21->w.burn;
                    case 22->plant.gridLimit&32767;case 23->plant.gridLimit>>>15;
                    default->0;
                };
            }
            @Override public void set(int k,int v){}
            @Override public int getCount(){return FIELDS;}
        });
    }
    static int ix(int index){return 10+18*(index%8)+(index%8>=4?5:0);}
    static int iy(int index){return 42+18*(index/8);}
    private PlantMenu(int n,Inventory inv,Container machine,ContainerData fields){
        super(ProcessMachines.MENU.get(),n);
        this.stock=machine;this.data=fields;owner=inv;
        checkContainerSize(machine,PlantStock.SIZE);
        for(int i=0;i<PlantStock.BUILD;i++){
            final int slot=i;
            addSlot(new Slot(stock,i,ix(i),iy(i)){
                @Override public boolean isActive(){return slot<8||wideDeck();}
                @Override public boolean mayPlace(ItemStack stack){return isActive()&&stock.canPlaceItem(slot,stack);}
            });
        }
        addSlot(new Slot(stock,PlantStock.CATALYST,169,58){
            @Override public boolean mayPlace(ItemStack s){return stock.canPlaceItem(PlantStock.CATALYST,s);}
        });
        for(int i=0;i<4;i++)addSlot(new Slot(stock,PlantStock.OUTPUT+i,210+i*19,58){
            @Override public boolean isActive(){return !station().equals("shipyard")||hasItem();}
            @Override public boolean mayPlace(ItemStack s){return false;}
        });
        for(int i=0;i<27;i++)addSlot(new Slot(inv,i+9,10+18*(i%9),136+18*(i/9)));
        for(int i=0;i<9;i++)addSlot(new Slot(inv,i,10+18*i,194));
        addDataSlots(fields);
    }
    int val(int i){return data.get(i);}
    ProcessPlant.Gate orderGate(){
        var values=ProcessPlant.Gate.values();
        return values[Math.clamp(val(FLAGS)>>>2,0,values.length-1)];
    }
    boolean held(){return (val(FLAGS)&1)!=0;}
    boolean paid(){return (val(FLAGS)&2)!=0;}
    int singleDemand(){return large(FLAGS+1);}
    int demand(){return large(FLAGS+3);}
    int large(int low){return (val(low)&32767)|(val(low+1)<<15);}
    String station(){return ProcessMachines.DEVICES.get(Math.clamp(val(0),0,ProcessMachines.DEVICES.size()-1));}
    PlantWork.Status state(){return PlantWork.Status.values()[Math.clamp(val(1),0,PlantWork.Status.values().length-1)];}
    RecipeHolder<ProcessRecipe> shown(){
        var jobs=ProcessPlant.recipes(owner.player.level(),station());
        return val(2)>=0&&val(2)<jobs.size()?jobs.get(val(2)):null;
    }
    boolean wideDeck(){
        if(ProcessSeries.dock(station()))return true;
        if(!station().equals("orbital_bench"))return false;
        var h=shown();
        if(h!=null&&h.value().dock())return true;
        // Leave every occupied slot accessible when the player switches back to a parts job.
        for(int i=8;i<PlantStock.BUILD;i++)if(!stock.getItem(i).isEmpty())return true;
        return false;
    }
    boolean hasFluid(FluidStack fluid){
        for(int i=0;i<4;i++)if(FluidStack.isSameFluidSameComponents(tank(i),fluid))return true;
        return false;
    }
    boolean hasInput(ItemStack item){
        var job=shown();
        for(int i=0;i<8;i++)if(job==null?getSlot(i).getItem().is(item.getItem()):
            job.value().matchesInput(item,getSlot(i).getItem()))return true;
        return false;
    }
    FluidStack tank(int index){
        int n=TANK+index*2;
        if(val(n+1)<=0)return FluidStack.EMPTY;
        var type=BuiltInRegistries.FLUID.byId(val(n)&65535);
        return type==null?FluidStack.EMPTY:new FluidStack(type,val(n+1));
    }
    @Override public boolean clickMenuButton(Player p,int id){
        return stock instanceof ProcessPlant plant&&p instanceof ServerPlayer player&&stillValid(p)&&plant.work.control(player,id);
    }
    @Override public boolean stillValid(Player p){
        return stock.stillValid(p)&&(!(stock instanceof ProcessPlant plant)||!(p instanceof ServerPlayer s)||plant.claim(s));
    }
    @Override public ItemStack quickMoveStack(Player p,int i){
        if(i<0||i>=slots.size()||!stillValid(p))return ItemStack.EMPTY;
        Slot slot=slots.get(i);
        if(!slot.hasItem()||!slot.mayPickup(p))return ItemStack.EMPTY;
        ItemStack moving=slot.getItem(),original=moving.copy();
        if(i<PlantStock.SIZE){
            if(!moveItemStackTo(moving,PlantStock.SIZE,slots.size(),true))return ItemStack.EMPTY;
        }else if(!moveItemStackTo(moving,PlantStock.CATALYST,PlantStock.OUTPUT,false)
                &&!moveItemStackTo(moving,0,PlantStock.CATALYST,false))return ItemStack.EMPTY;
        if(moving.isEmpty())slot.setByPlayer(ItemStack.EMPTY);else slot.setChanged();
        slot.onTake(p,moving);return original;
    }
}
