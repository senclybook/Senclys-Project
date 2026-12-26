package plan.sencly.stellaris;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.*;
import plan.sencly.CargoVolume;

/** Click-to-transfer display. The cursor never temporarily owns a second copy of a load. */
final class ManifestMenu extends AbstractContainerMenu {
    static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,"sencly_stellaris");
    static final java.util.function.Supplier<MenuType<ManifestMenu>> TYPE=MENUS.register("manifest",
        ()->new MenuType<>(ManifestMenu::new,FeatureFlags.DEFAULT_FLAGS));
    private final Container stock;
    private final Inventory inv;
    final ContainerData data;
    ManifestMenu(int id,Inventory inventory){this(id,inventory,new SimpleContainer(9),new SimpleContainerData(4));}
    ManifestMenu(int id,Inventory inv,ShipHold hold){
        this(id,inv,hold,new ContainerData(){
            @Override public int get(int k){return switch(k){
                case 0->hold.capacity;case 1->Math.min(32767,hold.load());case 2->hold.integrity;default->hold.auto?1:0;
            };}
            @Override public void set(int k,int v){}
            @Override public int getCount(){return 4;}
        });
    }
    private ManifestMenu(int id,Inventory inventory,Container container,ContainerData state){
        super(TYPE.get(),id);stock=container;inv=inventory;data=state;
        for(int i=0;i<9;i++)line(container,i,11+18*i,34);
        for(int i=0;i<27;i++)line(inventory,i+9,11+18*(i%9),97+18*(i/9));
        for(int i=0;i<9;i++)line(inventory,i,11+18*i,155);
        addDataSlots(data);
    }
    private void line(Container inventory,int i,int x,int y){
        addSlot(new Slot(inventory,i,x,y){
            @Override public boolean mayPlace(ItemStack stack){return false;}
            @Override public boolean mayPickup(Player p){return false;}
        });
    }
    @Override public boolean stillValid(Player p){
        return p==inv.player&&(!(stock instanceof ShipHold hold)||p instanceof ServerPlayer server&&hold.mayHandle(server));
    }
    @Override public void clicked(int index,int button,ClickType kind,Player p){
        if(!(stock instanceof ShipHold cargo)||!stillValid(p)||index<0||index>=slots.size()
                ||kind!=ClickType.PICKUP&&kind!=ClickType.QUICK_MOVE||!getCarried().isEmpty())return;
        int limit=button==1?1:64,slot=getSlot(index).getContainerSlot();
        if(index<9)CargoVolume.move(stock,slot,inv,limit);
        else if(cargo.loadFrom(inv,slot,limit)==0&&!inv.getItem(slot).isEmpty()&&p instanceof ServerPlayer sp)
            FlightChart.tell(sp,"no_room");
        broadcastChanges();
    }
    @Override public boolean clickMenuButton(Player p,int n){
        if(!(stock instanceof ShipHold cargo)||!stillValid(p))return false;
        if(n==0)cargo.auto=!cargo.auto;
        else if(n==1)for(int i=0;i<9;i++)CargoVolume.move(stock,i,inv,64);
        else return false;
        broadcastChanges();return true;
    }
    @Override public ItemStack quickMoveStack(Player p,int slot){return ItemStack.EMPTY;}
}
