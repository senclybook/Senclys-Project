package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import plan.sencly.research.*;
import static plan.sencly.Fixture.*;

/** Four hauls. Process the first at the mine, and three successive numbered lots at the warehouse. */
final class OrderProbe {
    private static final BlockPos A=new BlockPos(2,292,3), B=A.east(11);
    private final ServerLevel w;
    private final FreightNetwork db;
    private final FreightOrders orders;
    private final Warehouse.Stock loader,store;
    private final Smelter mine,end;
    private final FreightAddress from,to;
    private ShuttleOrder order;
    private FreightTicket flight;
    private ItemStack first;
    private int stage,ticks,done;
    OrderProbe(ServerLevel level){
        w=level;
        TeamSeed.prepare(w,OTHER,"energy");
        db=FreightNetwork.get(w.getServer());orders=db.orders;
        loader=(Warehouse.Stock)place(w,A,"sencly:handoff");
        store=(Warehouse.Stock)place(w,B,"sencly:warehouse");
        from=bind(loader);to=bind(store);
        orders.loaders.add(from.seal());
        mine=(Smelter)place(w,A.south(2),"sencly:smelter");
        end=(Smelter)place(w,B.south(2),"sencly:smelter");
        mine.operator=end.operator=OTHER;
        mine.loadStack(new ItemStack(Items.COAL));end.loadStack(new ItemStack(Items.COAL));
        loader.setItem(0,new ItemStack(Items.COAL,4));
        loader.setItem(1,new ItemStack(Items.IRON_INGOT,1));
        orders.action(w,OTHER,UUID.randomUUID(),1,new CompoundTag());
        order=orders.forTeam(OTHER).iterator().next();configure(false);
        stock(Items.IRON_INGOT);
        // Holding finished goods cannot satisfy a real production objective.
        orders.tick(w.getServer());
        require(order.mined==0&&order.made==0&&order.ticket==0,"hand-carried order completed");
        loader.removeItem(1,2);
        place(w,A.south(4).below(),"sencly:iron_deposit");
        extract();
    }
    private FreightAddress bind(Warehouse.Stock hub){
        hub.getPersistentData().putUUID("BuilderTeam",OTHER);
        var address=FreightAddress.of(hub,OTHER);
        orders.docks.put(address.seal(),address);
        return address;
    }
    private void configure(boolean remote){
        var settings=new CompoundTag();
        settings.putUUID("Origin",from.seal());settings.putUUID("Target",to.seal());
        settings.putInt("Quantity",2);settings.putInt("Reserve",1);
        settings.putBoolean("Remote",remote);settings.putBoolean("Loop",remote);
        orders.action(w,OTHER,order.id,5,settings);
        require(order.quantity==2&&order.reserve==1&&order.remote==remote,"order configuration");
    }
    private void stock(Item i){require(FreightOrders.store(loader,new ItemStack(i,2),true),"dock full");}
    private void extract(){
        var drill=(Machine)place(w,A.south(4),"sencly:miner");
        drill.operator=OTHER;
        for(int i=0;i<2;i++)require(drill.mine(Production.STANDARD,w.getGameTime()),"test mine");
        require(order.mined==2&&drill.cargo.getCount()==2&&drill.cargo.is(Items.RAW_IRON),"mined bill");
        if(order.remote)require(FreightOrders.store(loader,drill.cargo,true),"handoff stock");
        else require(mine.loadStack(drill.cargo)==2,"local furnace");
        drill.cargo=ItemStack.EMPTY;
        w.removeBlock(A.south(4),false);
    }
    boolean tick(){
        require(++ticks<1200,"order timeout "+stage+" "+order.status+" "+order.mined+"/"+order.made);
        switch(stage){
            case 0 -> {
                if(mine.head.getCount()<2)return false;
                require(order.made==2&&FreightOrders.store(loader,mine.head,true),"smelted units");
                mine.head=ItemStack.EMPTY;stage++;
            }
            case 1 -> {
                if(order.ticket==0)return false;
                flight=db.ticket(order.ticket);
                require(flight!=null&&loader.countItem(order.loading())==1&&loader.countItem(Items.COAL)==3-done,"reserve or fuel");
                stage++;
            }
            case 2 -> {
                if(!order.arrived)return false;
                orders.delivered(w,flight);
                require(store.countItem(order.loading())==2&&order.accepted==2,"duplicate waybill");
                var cargo=store.removeItemNoUpdate(0);
                if(!order.remote){
                    require(order.complete()&&order.completed==1&&order.units==2,"mine-side receipt");
                    orders.action(w,OTHER,order.id,2,new CompoundTag());
                    order=orders.forTeam(OTHER).stream().filter(o->!o.arrived).findFirst().orElseThrow();
                    require(order.mined==0&&order.ticket==0&&order.units==0,"copy cloned credit");
                    configure(true);
                    loader.setItem(2,new ItemStack(Items.RAW_IRON));
                    done++;extract();stage=1;
                }else{
                    require(!order.complete()&&FreightOrders.requested(w,OTHER,cargo).equals("smelt"),"remote routing");
                    if(first==null)first=cargo.copy();
                    else{
                        FreightOrders.smelt(w,OTHER,B,first,new ItemStack(Items.IRON_INGOT));
                        require(order.made==0,"replayed old signature");
                    }
                    require(end.loadStack(cargo)==2,"arrival furnace");
                    stage++;
                }
            }
            case 3 -> {
                if(!order.complete())return false;
                require(order.completed==done&&order.units==2L*done&&end.head.getCount()==2*done,"remote receipt");
                var saved=ShuttleOrder.load(order.save());
                require(saved!=null&&!saved.finish(w.getGameTime())&&!saved.sign(flight),"replayed after reload");
                if(++done==4){
                    for(String proof:List.of("process_at_mine","process_on_arrival","standing_order"))
                        require(Research.hasEvent(w,OTHER,proof),proof);
                    require(loader.countItem(Items.RAW_IRON)==1&&loader.countItem(Items.COAL)==0,"closing count");
                    orders.action(w,OTHER,order.id,3,new CompoundTag());
                    require(order.paused,"pause at cycle boundary");
                    pass("One local order and three repeats at destination, four fuel debits, protected reserve and replay checks");
                    return true;
                }
                stage++;
            }
            case 4 -> {
                if(!order.mutable())return false;
                extract();stage=1;
            }
        }
        return false;
    }
}
