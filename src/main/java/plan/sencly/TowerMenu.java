package plan.sencly;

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
    static final int W=314,H=228,ROWS=4;
    // Paging is local. Physical slots 0..15 and the 36 inventory indices never move on the wire.
    int page;
    boolean details;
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
                @Override public boolean isActive(){
                    return enabled(slot)&&(tower!=null||slot>=CARGO_SLOTS||!details&&slot/ROWS==page);
                }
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
                    if(tower!=null&&slot<CARGO_SLOTS)
                        return Math.max(tower.getItem(slot).getCount(),Math.min(64,tower.bays.rules[slot].target-tower.bays.extra(slot)));
                    return slot==SLOT_DRONES?LogisticsMath.MAX_DRONES:slot==SLOT_VESSELS?LogisticsMath.MAX_VESSELS:64;
                }
            });
        }
        for(int i=0;i<27;i++)addSlot(new Slot(inventory,i+9,8+(i%9)*18,146+i/9*18));
        for(int i=0;i<9;i++)addSlot(new Slot(inventory,i,8+18*i,204));
    }
    static int x(int slot){return slot<CARGO_SLOTS?8:183+33*(slot-CARGO_SLOTS);}
    static int y(int slot){return slot<CARGO_SLOTS?40+25*(slot%ROWS):148;}
    boolean large(){return tower!=null?tower.isInterstellar():view.getBoolean("Large");}
    boolean enabled(int i){
        if(i==SLOT_FILTER)return getSlot(i).hasItem();
        return i>=0&&(i<8||i==SLOT_DRONES||large()&&i<=SLOT_WARP);
    }
    @Override public boolean stillValid(Player p){return tower==null||p instanceof ServerPlayer sp&&tower.access(sp);}
    private int deposit(int slot,ItemStack stack,int requested){
        if(stack.isEmpty()||!tower.canPlaceItem(slot,stack))return 0;
        var lot=CargoLot.of(stack);
        int n=Math.min(Math.min(stack.getCount(),requested),tower.bays.room(slot,lot));
        return n>0&&tower.bays.put(slot,lot.count(n))?n:0;
    }
    @Override public void clicked(int slot,int button,ClickType type,Player player){
        // Vanilla sees only the front stack. Handle deposits that continue behind a full stack.
        if(tower!=null&&slot>=0&&slot<CARGO_SLOTS&&type==ClickType.PICKUP&&(button==0||button==1)
                &&stillValid(player)&&!getCarried().isEmpty()&&ItemStack.isSameItemSameComponents(
                    getCarried(),tower.getItem(slot))){
            var carried=getCarried();
            carried.shrink(deposit(slot,carried,button==1?1:carried.getCount()));
            if(carried.isEmpty())setCarried(ItemStack.EMPTY);
            return;
        }
        super.clicked(slot,button,type,player);
    }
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
                // Fill matching goods first, then an explicitly filtered empty slot, then free space.
                for(int pass=0;pass<3&&!stack.isEmpty();pass++)for(int k=0;k<(large()?12:8)&&!stack.isEmpty();k++){
                    var dest=getSlot(k);
                    if(tower==null){
                        if(pass==0&&dest.mayPlace(stack))moveItemStackTo(stack,k,k+1,false);
                        continue;
                    }
                    int order=dest.hasItem()?0:!tower.bays.rules[k].filter.isEmpty()?1:2;
                    if(order==pass)stack.shrink(deposit(k,stack,stack.getCount()));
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
        t.putInt("Tier",tower.freightTier());t.putInt("Drones",tower.droneCount());t.putInt("Vessels",tower.vesselCount());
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
            r.putInt("Airborne",db.inTransit(address,i));
            if(i<FreightSlots.GOODS&&!policy.filter.isEmpty())
                r.putInt("Proven",FactoryTelemetry.steadyProvenRate(tower.factoryTeam(),policy.filter));
            r.putString("Stock",cargo.id());r.putInt("Count",cargo.amount());
            t.put("Slot"+i,r);
        }
        int hash=t.hashCode();
        if(force||lastHash!=hash){lastHash=hash;FreightNet.showTower(p,containerId,t);}
    }
    void steady(ServerPlayer p,int i,boolean enabled){
        if(!stillValid(p)||tower==null||!tower.bays.enabled(i)||!FreightNetwork.get(p.server).writable())return;
        var policy=tower.bays.rules[i];
        policy.steady(i,enabled,FactoryTelemetry.steadyProvenRate(tower.factoryTeam(),policy.filter));
        tower.setChanged();sync(p,true);
    }
    void configure(ServerPlayer p,int i,CompoundTag settings,long sampleSlot){
        if(!stillValid(p)||tower==null||!tower.bays.enabled(i))return;
        if(tower.bays.outbound[i]>0){FreightNet.notice(p,"busy");sync(p,true);return;}
        var db=FreightNetwork.get(p.server);
        if(!db.writable())return;
        var policy=tower.bays.rules[i];
        int choice=settings.getInt("Sample");
        String filter=policy.filter;
        var current=tower.bays.cargo(i);
        if(choice==1||choice==3){
            if(choice==3&&(sampleSlot<SIZE||sampleSlot>=slots.size()))return;
            var sample=choice==3?getSlot((int)sampleSlot).getItem():getCarried();
            if(!sample.isEmpty()){
                var given=i<12?CargoLot.of(sample):FluidUtil.getFluidContained(sample)
                    .map(CargoLot::of).orElse(CargoLot.EMPTY);
                if(given.empty()||i>=12&&given.gas()!=(i%2==1)){FreightNet.notice(p,"sealed");return;}
                filter=given.id();
            }else filter=choice==3?"":current.id();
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
