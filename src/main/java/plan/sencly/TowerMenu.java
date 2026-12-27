package plan.sencly;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import static plan.sencly.LogisticsTower.*;

/** Physical slots use the normal container protocol. Only the server can accept policy changes. */
final class TowerMenu extends AbstractContainerMenu{
    static final int W=314,H=228;
    final TowerBE tower;
    private final Inventory owner;
    private long next;
    private int lastHash;
    CompoundTag view=new CompoundTag();
    TowerMenu(int id,Inventory inventory){this(id,inventory,new SimpleContainer(SIZE));}
    TowerMenu(int id,Inventory inventory,Container store){
        super(MENU.get(),id);
        tower=store instanceof TowerBE t?t:null;owner=inventory;
        for(int i=0;i<SIZE;i++){
            final int slot=i;
            addSlot(new Slot(store,slot,x(i),y(i)){
                @Override public boolean isActive(){return enabled(slot);}
                @Override public boolean mayPlace(ItemStack stack){
                    if(!enabled(slot)||slot==SLOT_FILTER)return false;
                    if(tower!=null)return tower.canPlaceItem(slot,stack);
                    return slot<CARGO_SLOTS||slot==SLOT_DRONES&&stack.is(DRONE.get())
                        ||slot==SLOT_VESSELS&&stack.is(VESSEL.get())||slot==SLOT_WARP&&stack.is(Sencly.WARPER.get());
                }
                @Override public boolean mayPickup(Player p){
                    return enabled(slot)&&(slot>=CARGO_SLOTS||tower==null||tower.bays.outbound[slot]==0);
                }
                @Override public int getMaxStackSize(){
                    return slot==SLOT_DRONES?LogisticsMath.MAX_DRONES:slot==SLOT_VESSELS?LogisticsMath.MAX_VESSELS:64;
                }
            });
        }
        for(int i=0;i<27;i++)addSlot(new Slot(inventory,i+9,8+(i%9)*18,146+i/9*18));
        for(int i=0;i<9;i++)addSlot(new Slot(inventory,i,8+18*i,204));
    }
    static int x(int slot){return slot<12?10+25*(slot%6):10+40*(slot-12);}
    static int y(int slot){return slot<12?23+32*(slot/6):112;}
    boolean large(){return tower!=null?tower.isInterstellar():view.getBoolean("Large");}
    boolean enabled(int i){
        if(i==SLOT_FILTER)return getSlot(i).hasItem();
        return i>=0&&(i<8||i==SLOT_DRONES||large()&&i<=SLOT_WARP);
    }
    @Override public boolean stillValid(Player p){return tower==null||p instanceof ServerPlayer sp&&tower.access(sp);}
    @Override public ItemStack quickMoveStack(Player p,int i){
        if(!stillValid(p)||i<0||i>=slots.size())return ItemStack.EMPTY;
        Slot s=getSlot(i);
        if(!s.isActive()||!s.hasItem()||!s.mayPickup(p))return ItemStack.EMPTY;
        ItemStack stack=s.getItem(),copy=stack.copy();
        if(i<SIZE){
            if(!moveItemStackTo(stack,SIZE,slots.size(),true))return ItemStack.EMPTY;
        }else{
            int gear=stack.is(DRONE.get())?SLOT_DRONES:stack.is(VESSEL.get())?SLOT_VESSELS:
                stack.is(Sencly.WARPER.get())?SLOT_WARP:-1;
            if(gear<0||!enabled(gear)||!moveItemStackTo(stack,gear,gear+1,false)){
                for(int k=0;k<(large()?12:8)&&!stack.isEmpty();k++){
                    var dest=getSlot(k);
                    if(dest.mayPlace(stack))moveItemStackTo(stack,k,k+1,false);
                }
            }
        }
        if(stack.getCount()==copy.getCount())return ItemStack.EMPTY;
        if(stack.isEmpty())s.setByPlayer(ItemStack.EMPTY);else s.setChanged();
        s.onTake(p,stack);return copy;
    }
    @Override public void broadcastChanges(){
        super.broadcastChanges();
        if(tower==null||!(owner.player instanceof ServerPlayer p)||!stillValid(p))return;
        long now=p.level().getGameTime();
        if(now>=next){sync(p,false);next=now+10;}
    }
    void sync(ServerPlayer p,boolean force){
        var t=new CompoundTag();
        var db=FreightNetwork.get(p.server);
        t.putBoolean("Large",tower.isInterstellar());t.putInt("Energy",tower.energy);t.putInt("OrbitalFE",tower.orbital);t.putInt("Trips",tower.tripsTotal);
        var address=tower.address();
        t.putInt("Active",db.activeAt(address));
        tower.bays.observe();
        for(int i=0;i<FreightSlots.SLOTS;i++)if(tower.bays.enabled(i)){
            var policy=tower.bays.rules[i];
            var r=policy.save();
            var cargo=tower.bays.cargo(i);
            if(i<FreightSlots.GOODS&&policy.singleDemand()){
                var balance=tower.bays.balance(i,cargo,db.approaching(address,i,policy));
                r.putInt("CapacityGoal",balance.target());
                r.putInt("Retained",balance.received());
                r.putInt("Moving",balance.moving());
                r.putInt("Missing",balance.missing());
            }
            r.putInt("Pending",db.pending(address,i));r.putInt("Held",tower.bays.outbound[i]);
            r.putString("Stock",cargo.id());r.putInt("Count",cargo.amount());
            t.put("Slot"+i,r);
        }
        int hash=t.hashCode();
        if(force||lastHash!=hash){lastHash=hash;FreightNet.showTower(p,containerId,t);}
    }
    void configure(ServerPlayer p,int i,CompoundTag settings){
        if(!stillValid(p)||tower==null||!tower.bays.enabled(i))return;
        if(tower.bays.outbound[i]>0){FreightNet.notice(p,"busy");sync(p,true);return;}
        var db=FreightNetwork.get(p.server);
        if(!db.writable())return;
        var policy=tower.bays.rules[i];
        int choice=settings.getInt("Sample");
        String filter=policy.filter;
        var current=tower.bays.cargo(i);
        if(choice==1){
            if(!getCarried().isEmpty()){
                var given=i<12?CargoLot.of(getCarried()):FluidUtil.getFluidContained(getCarried())
                    .map(CargoLot::of).orElse(CargoLot.EMPTY);
                if(given.empty()||i>=12&&given.gas()!=(i%2==1)){FreightNet.notice(p,"sealed");return;}
                filter=given.id();
            }else filter=current.id();
            if(filter.isBlank()){FreightNet.notice(p,"sample_hint");return;}
        }else if(choice==2)filter="";
        if(!filter.isBlank()&&!current.empty()&&!current.id().equals(filter)){
            FreightNet.notice(p,"empty_first");return;
        }
        if(!policy.publicLane&&settings.getBoolean("Open")&&!settings.getBoolean("Consent"))return;
        policy.set(i,settings.getInt("Mode"),settings.getInt("Priority"),settings.getInt("Target"),
                settings.getInt("Reserve"),settings.getInt("Batch"),settings.getString("Lane"),filter,settings.getBoolean("Open"));
        tower.setChanged();db.advertise(tower);sync(p,true);
    }
}
