package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import plan.sencly.research.Research;
import static plan.sencly.ShuttleOrder.Status.*;

/** Team dispatch desk. Production advances only at commit sites in drills and furnaces. */
final class FreightOrders{
    static final int RADIUS=32,MAX=48;
    private static final String SHUTTLE="SenclyShuttle",RECEIPT="SenclyArrival";
    private final FreightNetwork db;
    final Map<UUID,FreightAddress> docks=new LinkedHashMap<>();
    final Set<UUID> loaders=new HashSet<>();
    final Map<UUID,LinkedHashMap<UUID,ShuttleOrder>> books=new LinkedHashMap<>();
    FreightOrders(FreightNetwork db){this.db=db;}
    Collection<ShuttleOrder> forTeam(UUID team){
        var map=books.get(team);
        return map==null?List.of():map.values();
    }
    ShuttleOrder find(UUID team,UUID key){
        var map=books.get(team);
        return map==null?null:map.get(key);
    }
    private ShuttleOrder add(UUID team,ShuttleOrder template){
        if(team==null)return null;
        var list=books.computeIfAbsent(team,u->new LinkedHashMap<>());
        if(list.size()>=MAX)return null;
        var o=new ShuttleOrder(UUID.randomUUID(),team);
        if(template!=null)o.configure(template.material,template.quantity,template.reserve,template.remote,
                template.origin,template.target);
        list.put(o.id,o);
        db.setDirty();return o;
    }
    static void recover(ServerPlayer player){
        var team=Research.teamId(player);
        if(team==null)return;
        var network=FreightNetwork.get(player.server);
        if(!network.writable())return;
        var orders=network.orders;
        if(orders.forTeam(team).isEmpty())orders.add(team,null);
        Research.record(player.serverLevel(),team,"black_box");
    }
    static void connect(ServerPlayer p,Warehouse.Stock stock,boolean open){
        var team=Research.teamId(p);
        if(team==null||!stock.hub()||p.isSpectator()||!p.mayBuild()
                ||p.level()!=stock.getLevel()||p.distanceToSqr(stock.getBlockPos().getCenter())>64
                ||!plan.sencly.multiblock.MultiblockHost.editAllowed(p,stock.getBlockPos()))return;
        if(stock.owner()==null){
            stock.getPersistentData().putUUID("BuilderTeam",team);
            stock.setChanged();
        }
        if(!team.equals(stock.owner())){FreightNet.notice(p,"foreign");return;}
        var db=FreightNetwork.get(p.server);
        if(!db.writable()){FreightNet.notice(p,"readonly");return;}
        var book=db.orders;
        Research.record(p.serverLevel(),team,stock.shuttle()?"short_dock":"warehouse_bound");
        var address=FreightAddress.of(stock,team);
        book.docks.put(address.seal(),address);
        if(stock.shuttle())book.loaders.add(address.seal());
        db.setDirty();
        if(book.forTeam(team).isEmpty())book.add(team,null);
        var first=book.forTeam(team).iterator().next();
        if(first.mutable()){
            if(stock.shuttle()&&first.origin==null&&!address.seal().equals(first.target))first.origin=address.seal();
            else if(first.target==null&&!address.seal().equals(first.origin))first.target=address.seal();
        }
        if(open)FreightNet.open(p,address.seal());
    }
    void forget(UUID id){
        if(docks.remove(id)==null)return;
        loaders.remove(id);
        for(var map:books.values())for(var order:map.values())if(order.mutable()){
            if(id.equals(order.origin))order.origin=null;
            if(id.equals(order.target))order.target=null;
        }
        db.setDirty();
    }
    boolean owns(UUID team,UUID id){var a=docks.get(id);return a!=null&&a.team().equals(team);}
    void action(UUID team,UUID key,int option,CompoundTag settings){
        var o=find(team,key);
        if(option==1){add(team,null);return;}
        if(o==null)return;
        switch(option){
            case 2->add(team,o);
            case 3->{if(o.mutable())o.paused=!o.paused;}
            case 4->{if(o.mutable()||o.arrived)books.get(team).remove(key);}
            case 5->{
                if(!settings.hasUUID("Origin")||!settings.hasUUID("Target"))return;
                UUID a=settings.getUUID("Origin"),b=settings.getUUID("Target");
                if(a.equals(b)||!owns(team,a)||!owns(team,b)||!loaders.contains(a))return;
                o.configure(ShuttleOrder.Material.get(settings.getInt("Material")),settings.getInt("Quantity"),
                        settings.getInt("Reserve"),settings.getBoolean("Remote"),a,b);
            }
            default->{return;}
        }
        db.setDirty();
    }
    static boolean near(FreightAddress a,ServerLevel world,BlockPos pos){
        return a!=null&&a.world().equals(world.dimension().location().toString())
            &&pos.distSqr(a.block())<=RADIUS*RADIUS;
    }
    static void mine(ServerLevel world,UUID team,BlockPos where,ItemStack product,int count){
        if(team==null||count<1||!(product.is(Items.RAW_IRON)||product.is(Items.RAW_COPPER)))return;
        var book=FreightNetwork.get(world.getServer()).orders;
        for(var o:book.forTeam(team)){
            if(o.paused||!o.mutable()||o.mined>=o.quantity||!product.is(o.material.raw)
                    ||!near(book.docks.get(o.origin),world,where))continue;
            int n=Math.min(count,o.quantity-o.mined);o.mined+=n;count-=n;book.db.setDirty();
            if(count<=0)return;
        }
    }
    static void smelt(ServerLevel world,UUID team,BlockPos at,ItemStack input,ItemStack output){
        if(team==null||input.isEmpty()||output.isEmpty())return;
        Research.record(world,team,"smelted");
        var book=FreightNetwork.get(world.getServer()).orders;
        var tags=stamp(input);
        if(tags.hasUUID(SHUTTLE)){
            var o=book.find(team,tags.getUUID(SHUTTLE));
            if(o==null||!o.arrived||!o.remote||o.complete()||!input.is(o.material.raw)
                ||!output.is(o.material.product)||!near(book.docks.get(o.target),world,at))return;
            o.made=Math.min(o.quantity,o.made+output.getCount());
            book.db.setDirty();
            if(o.complete())book.finish(world,o);
            return;
        }
        for(var o:book.forTeam(team)){
            if(o.paused||o.remote||!o.mutable()||o.made>=o.mined||!output.is(o.material.product)
                    ||!near(book.docks.get(o.origin),world,at))continue;
            o.made=Math.min(o.mined,o.made+output.getCount());book.db.setDirty();return;
        }
    }
    /** Signatures on inbound lots survive belts, hoppers and world restarts. */
    private static CompoundTag stamp(ItemStack stack){
        var data=stack.get(DataComponents.CUSTOM_DATA);
        return data==null?new CompoundTag():data.copyTag();
    }
    static void consumed(ServerLevel world,UUID team,Iterable<ItemStack> batch){
        if(team==null)return;
        for(var in:batch){
            if(!in.has(DataComponents.CUSTOM_DATA))continue;
            var t=stamp(in);
            if(t.contains(RECEIPT)&&t.hasUUID("ArrivalOwner")&&team.equals(t.getUUID("ArrivalOwner"))
                    &&world.dimension()==net.minecraft.world.level.Level.OVERWORLD
                    &&!SampleOrigin.code(in).isEmpty()){
                var book=FreightNetwork.get(world.getServer()).orders;
                var proof=book.awaiting.get(team);
                if(proof==null||!proof.remove(t.getLong(RECEIPT)))continue;
                book.awaiting.remove(team);book.db.setDirty();
                Research.record(world,team,"freight_processed");return;
            }
        }
    }
    private final Map<UUID,Set<Long>> awaiting=new HashMap<>();
    CargoLot marked(ServerLevel world,FreightTicket t){
        var lot=t.load;
        if(lot.liquid()||lot.empty())return lot;
        if(t.order!=null){
            var o=find(t.base.team(),t.order);
            if(o!=null&&o.remote){
                var stack=lot.item().copy();
                CustomData.update(DataComponents.CUSTOM_DATA,stack,d->d.putUUID(SHUTTLE,o.id));
                return CargoLot.of(stack);
            }
        }
        if(!t.sample(world)||Research.hasEvent(world,t.to.team(),"freight_processed"))return lot;
        // Same stamp on the first demonstration batch. Normal bulk deliveries are left stackable.
        var stack=lot.item().copy();
        var queue=awaiting.get(t.to.team());
        long receipt=queue==null||queue.isEmpty()?t.id:queue.iterator().next();
        CustomData.update(DataComponents.CUSTOM_DATA,stack,d->{
            d.putLong(RECEIPT,receipt);d.putUUID("ArrivalOwner",t.to.team());
        });
        return CargoLot.of(stack);
    }
    void proof(UUID team,CargoLot inbound){
        if(inbound.item().isEmpty())return;
        var tags=stamp(inbound.item());
        if(tags.hasUUID("ArrivalOwner")&&team.equals(tags.getUUID("ArrivalOwner"))&&tags.contains(RECEIPT)){
            awaiting.computeIfAbsent(team,k->new LinkedHashSet<>()).add(tags.getLong(RECEIPT));db.setDirty();
        }
    }
    private void finish(ServerLevel world,ShuttleOrder order){
        order.status=SIGNED;
        Research.record(world,order.team,"short_haul");
        Research.record(world,order.team,order.remote?"process_on_arrival":"process_at_mine");
    }
    void delivered(ServerLevel world,FreightTicket flight){
        var order=find(flight.base.team(),flight.order);
        if(order==null||!order.sign(flight.id))return;
        Research.record(world,order.team,"dock_received");
        if(order.complete())finish(world,order);
        db.setDirty();
    }
    void returned(FreightTicket flight){
        var o=find(flight.base.team(),flight.order);
        if(o!=null&&!o.arrived&&o.ticket==flight.id){o.ticket=0;o.paused=true;o.status=PAUSED;db.setDirty();}
    }
    static boolean store(Warehouse.Stock stock,ItemStack batch,boolean commit){
        int left=batch.getCount();
        List<Integer> slots=new ArrayList<>();
        List<ItemStack> next=new ArrayList<>();
        for(int pass=0;pass<2&&left>0;pass++)for(int i=0;i<stock.getContainerSize()&&left>0;i++){
            var old=stock.getItem(i);
            if(old.isEmpty()==(pass==0)||!old.isEmpty()&&!ItemStack.isSameItemSameComponents(old,batch))continue;
            int n=Math.min(left,Math.min(batch.getMaxStackSize(),stock.getMaxStackSize())-old.getCount());
            if(n<=0)continue;
            slots.add(i);next.add(batch.copyWithCount(old.getCount()+n));left-=n;
        }
        if(left>0)return false;
        if(commit)for(int i=0;i<slots.size();i++)stock.setItem(slots.get(i),next.get(i));
        return true;
    }
    private ShuttleOrder.Status start(MinecraftServer s,ShuttleOrder o){
        if(o.complete())return SIGNED;
        if(o.arrived)return LOCAL_PROCESS;
        if(!o.mutable())return LOADED;
        if(o.paused)return PAUSED;
        var a=docks.get(o.origin);var b=docks.get(o.target);
        if(a==null||b==null||a.equals(b)||!loaders.contains(o.origin))return LINK;
        if(!a.world().equals(b.world())||a.distance(b)>LogisticsMath.SHORT_RANGE)return DISTANCE;
        if(o.mined<o.quantity)return MINING;
        if(!o.remote&&o.made<o.quantity)return SMELTING;
        if(!(a.resolve(s) instanceof Warehouse.Stock src)||!(b.resolve(s) instanceof Warehouse.Stock dst))return UNLOADED;
        int stock=0,fuel=-1;
        for(int i=0;i<src.getContainerSize();i++){
            var stack=src.getItem(i);
            if(stack.is(Items.COAL)||stack.is(Items.CHARCOAL))fuel=i;
            if(stack.is(o.loading())&&stack.getComponentsPatch().isEmpty())stock+=stack.getCount();
        }
        if(stock<o.quantity+o.reserve)return FILL;
        if(fuel<0)return COAL;
        ItemStack batch=new ItemStack(o.loading(),o.quantity);
        var flight=FreightTicket.shuttle(db.nextId(),a,b,CargoLot.of(batch),o.id,s.overworld().getGameTime());
        if(!store(dst,marked(b.level(s),flight).item(),false))return NOSPACE;
        if(!db.available()||db.activeAt(a)>=1)return IDLE;
        for(int i=0,left=o.quantity;i<src.getContainerSize()&&left>0;i++){
            var stack=src.getItem(i);
            if(stack.is(o.loading())&&stack.getComponentsPatch().isEmpty())
                left-=src.removeItem(i,left).getCount();
        }
        src.removeItem(fuel,1);src.setChanged();
        o.ticket=flight.id;db.launch(flight);
        Research.record(a.level(s),o.team,"shuttle_launch");return LOADED;
    }
    void tick(MinecraftServer server){
        for(var group:books.values())for(var o:group.values()){
            var next=start(server,o);
            if(next!=o.status){o.status=next;db.setDirty();}
        }
    }
    void save(CompoundTag tag){
        var addresses=new ListTag();
        for(var a:docks.values()){
            var row=a.save();row.putBoolean("Loader",loaders.contains(a.seal()));addresses.add(row);
        }
        tag.put("Docks",addresses);
        var work=new ListTag();
        for(var map:books.values())for(var o:map.values())work.add(o.save());
        tag.put("Orders",work);
        var list=new ListTag();
        awaiting.forEach((team,ids)->{
            var t=new CompoundTag();t.putUUID("Team",team);
            t.putLongArray("Receipts",ids.stream().mapToLong(Long::longValue).toArray());list.add(t);
        });
        tag.put("Awaiting",list);
    }
    void load(CompoundTag tag){
        for(var t:tag.getList("Docks",Tag.TAG_COMPOUND)){
            var row=(CompoundTag)t;
            var a=FreightAddress.load(row);
            if(a!=null){docks.put(a.seal(),a);if(row.getBoolean("Loader"))loaders.add(a.seal());}
        }
        for(var t:tag.getList("Orders",Tag.TAG_COMPOUND)){
            var o=ShuttleOrder.load((CompoundTag)t);
            if(o!=null)books.computeIfAbsent(o.team,u->new LinkedHashMap<>()).put(o.id,o);
        }
        for(var t:tag.getList("Awaiting",Tag.TAG_COMPOUND)){
            var row=(CompoundTag)t;if(!row.hasUUID("Team"))continue;
            for(long id:row.getLongArray("Receipts"))awaiting.computeIfAbsent(row.getUUID("Team"),k->new LinkedHashSet<>()).add(id);
        }
    }
}
