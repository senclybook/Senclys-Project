package plan.sencly;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;

/** A menu only sends small numbers. Both sides derive the preview from the synchronized recipe table. */
final class WorksMenu extends AbstractContainerMenu {
    static final int WIDTH=226, HEIGHT=222, INPUT_X=11, INPUT_Y=69, RESULT_X=193, RESULT_Y=78;
    private static final int FIELDS=22;
    private final Container stock;
    private final ContainerData data;
    private final Inventory owner;
    private int loaded=-1;
    private List<RecipeHolder<FabricationRecipe>> jobs=List.of();

    WorksMenu(int id,Inventory inv) {
        this(id,inv,new SimpleContainer(Fabricator.SIZE),new SimpleContainerData(FIELDS));
    }
    WorksMenu(int id,Inventory inv,Fabricator machine) {
        this(id,inv,machine,new ContainerData() {
            @Override public int get(int i) {
                return switch (i) {
                    case 0 -> machine.station;
                    case 1 -> machine.status.ordinal();
                    case 2 -> machine.energy&32767;
                    case 3 -> machine.progress;
                    case 4 -> machine.purity;
                    case 5 -> machine.phase?1:0;
                    case 6 -> machine.lanes;
                    case 7 -> machine.paired?1:0;
                    case 8 -> machine.batch;
                    case 9 -> machine.missing;
                    case 10 -> machine.shown;
                    case 11 -> machine.auto()?1:0;
                    case 12 -> machine.energy>>>15;
                    case 13 -> machine.actual&32767;
                    case 14 -> machine.actual>>>15;
                    case 15 -> machine.limit&32767;
                    case 16 -> machine.limit>>>15;
                    case 17 -> machine.sections;
                    case 18 -> machine.maxPort/1000;
                    case 19 -> (machine.operatorHold?1:0)|(machine.paid()?2:0);
                    case 20 -> machine.displayedDemand()&32767;
                    case 21 -> machine.displayedDemand()>>>15;
                    default -> 0;
                };
            }
            @Override public void set(int i,int n) {}
            @Override public int getCount() { return FIELDS; }
        });
    }
    private WorksMenu(int id,Inventory inv,Container stock,ContainerData data) {
        super(IndustrialWorks.MENU.get(),id);
        this.data=data;
        this.stock=stock;
        this.owner=inv;
        for (int i=0;i<Fabricator.OUTPUT;i++) {
            addSlot(new Slot(stock,i,INPUT_X+i%4*18,INPUT_Y+i/4*18) {
                @Override public boolean mayPlace(ItemStack stack) { return container.canPlaceItem(getContainerSlot(),stack); }
            });
        }
        addSlot(new Slot(stock,Fabricator.OUTPUT,RESULT_X,RESULT_Y) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        for (int y=0;y<3;y++) for (int x=0;x<9;x++) addSlot(new Slot(inv,9+y*9+x,33+x*18,139+y*18));
        for (int x=0;x<9;x++) addSlot(new Slot(inv,x,33+x*18,197));
        addDataSlots(data);
    }
    @Override public boolean stillValid(Player player) { return player==owner.player && stock.stillValid(player); }
    boolean pin(ServerPlayer player,ResourceLocation id){
        return stock instanceof Fabricator machine&&stillValid(player)&&machine.pin(player,id);
    }
    ResourceLocation key(FabricationRecipe recipe){
        for(var holder:Fabricator.recipes(owner.player.level(),station()))if(holder.value()==recipe)return holder.id();
        return null;
    }
    @Override public boolean clickMenuButton(Player player,int id) {
        return player instanceof ServerPlayer server && stock instanceof Fabricator f && stillValid(player) && f.control(server,id);
    }
    @Override public ItemStack quickMoveStack(Player player,int index) {
        if (index<0 || index>=slots.size()) return ItemStack.EMPTY;
        Slot slot=slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack=slot.getItem(), before=stack.copy();
        if (index<Fabricator.SIZE ? !moveItemStackTo(stack,Fabricator.SIZE,slots.size(),true)
                : !stock.canPlaceItem(0,stack) || !moveItemStackTo(stack,0,Fabricator.OUTPUT,false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player,stack);
        return before;
    }
    int station() { return data.get(0); }
    Fabricator.Status state() { return Fabricator.Status.values()[data.get(1)]; }
    int energy() { return (data.get(2)&32767) | (data.get(12)<<15); }
    int actual(){return (data.get(13)&32767)|(data.get(14)<<15);}
    int capacity(){return (data.get(15)&32767)|(data.get(16)<<15);}
    int sections(){return data.get(17);}
    int maxPort(){return data.get(18)*1000;}
    boolean held(){return (data.get(19)&1)!=0;}
    boolean paid(){return (data.get(19)&2)!=0;}
    int demand(){return (data.get(20)&32767)|(data.get(21)<<15);}
    int progress() { return data.get(3); }
    int purity() { return data.get(4); }
    boolean phase() { return data.get(5)>0; }
    int lanes() { return data.get(6); }
    boolean paired() { return data.get(7)>0; }
    int batch() { return Math.max(1,data.get(8)); }
    int missing() { return data.get(9); }
    int shown() { return data.get(10); }
    boolean auto() { return data.get(11)>0; }
    int stocked(ItemStack cost) {
        int count=0;
        for (int i=0;i<Fabricator.OUTPUT;i++) if (Fabricator.accepts(cost,stock.getItem(i))) count+=stock.getItem(i).getCount();
        return count;
    }
    FabricationRecipe preview() {
        if (station()!=loaded) {
            loaded=station();
            jobs=Fabricator.recipes(owner.player.level(),loaded);
        }
        return shown()>=0 && shown()<jobs.size() ? jobs.get(shown()).value() : null;
    }
    int count() { return jobs.size(); }
}
