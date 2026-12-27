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
    private static final String SHUTTLE="SenclyShuttle",SERIAL="SenclyShuttleFlight",RECEIPT="SenclyArrival";
    private final FreightNetwork db;
    final Map<UUID,FreightAddress> docks=new LinkedHashMap<>();
    private final Map<UUID,Set<FreightAddress>> teamDocks=new HashMap<>();
    final Set<UUID> loaders=new HashSet<>();
    final Map<UUID,LinkedHashMap<UUID,ShuttleOrder>> books=new LinkedHashMap<>();
    FreightOrders(FreightNetwork db){this.db=db;}
    Collection<FreightAddress> stops(UUID team){
        return Collections.unmodifiableSet(teamDocks.getOrDefault(team,Set.of()));
    }
    void register(FreightAddress address,boolean loader){
        var seal=address.seal();
        var prior=docks.get(seal);
        if(prior!=null&&!prior.equals(address))forget(seal);
        docks.put(seal,address);
        teamDocks.computeIfAbsent(address.team(),key->new LinkedHashSet<>()).add(address);
        if(loader)loaders.add(seal);else loaders.remove(seal);
    }
    Collection<ShuttleOrder> forTeam(UUID team){
        var map=books.get(team);
        return map==null?List.of():map.values();
    }
    ShuttleOrder find(UUID team,UUID key){
        var map=books.get(team);
        return map==null?null:map.get(key);
    }
    /** Arrival and final processing are separate milestones on remote orders. */
    CompoundTag panel(ShuttleOrder order){
        var tag=order.save();
        var flight=db.ticket(order.ticket);
        int signed=order.arrived?order.accepted:0;
        int moving=order.expects(flight)?flight.load.amount():0;
        var lot=SupplyBalance.of(order.loadSize(),signed,signed,moving);
        tag.putInt("Accepted",lot.received());
        tag.putInt("Moving",lot.moving());
        tag.putInt("Missing",lot.missing());
        return tag;
    }
    private ShuttleOrder add(UUID team,ShuttleOrder template){
        if(team==null)return null;
        var list=books.computeIfAbsent(team,u->new LinkedHashMap<>());
        if(list.size()>=MAX)return null;
        var o=new ShuttleOrder(UUID.randomUUID(),team);
        if(template!=null)o.configure(template.spec,template.quantity,template.reserve,template.remote,
                template.origin,template.target,template.repeat);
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
        book.register(address,stock.shuttle());
        db.setDirty();
        if(book.forTeam(team).isEmpty())book.add(team,null);
        var first=book.forTeam(team).iterator().next();
        if(first.mutable()){
            if(stock.shuttle()&&first.origin==null&&!address.seal().equals(first.target))first.endpoints(address.seal(),first.target);
            else if(first.target==null&&!address.seal().equals(first.origin))first.endpoints(first.origin,address.seal());
        }
        if(open)FreightNet.open(p,address.seal());
    }
    void forget(UUID id){
        var old=docks.remove(id);
        if(old==null)return;
        var group=teamDocks.get(old.team());
        if(group!=null&&group.remove(old)&&group.isEmpty())teamDocks.remove(old.team());
        loaders.remove(id);
        for(var order:forTeam(old.team()))if(order.mutable()){
            if(id.equals(order.origin))order.endpoints(null,order.target);
            if(id.equals(order.target))order.endpoints(order.origin,null);
        }
        db.setDirty();
    }
    boolean owns(UUID team,UUID id){var a=docks.get(id);return a!=null&&a.team().equals(team);}
    void action(ServerLevel world,UUID team,UUID key,int option,CompoundTag settings){
        var o=find(team,key);
        if(option==1){add(team,null);return;}
        if(o==null)return;
        switch(option){
            case 2->add(team,o);
            case 3->{if(o.mutable()||o.repeat)o.paused=!o.paused;}
            case 4->{if(o.mutable()||o.arrived)books.get(team).remove(key);}
            case 5->{
                if(!settings.hasUUID("Origin")||!settings.hasUUID("Target"))return;
                UUID a=settings.getUUID("Origin"),b=settings.getUUID("Target");
                if(a.equals(b)||!owns(team,a)||!owns(team,b)||!loaders.contains(a))return;
                var spec=ShuttleSpec.at(world,settings.getInt("Material"));
                if(spec==null||!o.mutable())return;
                o.configure(spec,settings.getInt("Quantity"),settings.getInt("Reserve"),
                        settings.getBoolean("Remote"),a,b,settings.getBoolean("Loop"));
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
        if(team==null||count<1||product.isEmpty())return;
        var book=FreightNetwork.get(world.getServer()).orders;
        for(var o:book.forTeam(team)){
            if(o.paused||!o.mutable()||o.mined>=o.rawGoal()||!product.is(o.spec.raw())
                    ||!near(book.docks.get(o.origin),world,where))continue;
            int n=Math.min(count,o.rawGoal()-o.mined);o.mined+=n;count-=n;book.db.setDirty();
            if(count<=0)return;
        }
    }
    static void smelt(ServerLevel world,UUID team,BlockPos at,ItemStack input,ItemStack output){
        if(team==null||input.isEmpty()||output.isEmpty())return;
        Research.record(world,team,"smelted");
        if(input.is(Items.RAW_IRON)||input.is(Items.RAW_COPPER))
            processed(world,team,at,"",input,1,output);
    }
    static void processed(ServerLevel world,UUID team,BlockPos at,String job,ItemStack input,int count,ItemStack product){
        if(team==null||input.isEmpty()||product.isEmpty()||count<1)return;
        var book=FreightNetwork.get(world.getServer()).orders;
        var tags=stamp(input);
        if(tags.hasUUID(SHUTTLE)){
            var o=book.find(team,tags.getUUID(SHUTTLE));
            if(o==null||!o.arrived||!o.remote||o.complete()||!o.spec.sameProcess(job)
                    ||!input.is(o.spec.raw())||!product.is(o.spec.product()))return;
            if(tags.contains(SERIAL)?o.ticket!=tags.getLong(SERIAL):o.completed>0)return;
            if(!near(o.deliveredAt!=null?o.deliveredAt:book.docks.get(o.target),world,at))return;
            o.made=Math.min(o.rawGoal(),o.made+count);
            book.db.setDirty();
            if(o.complete())book.finish(world,o);
            return;
        }
        for(var o:book.forTeam(team)){
            if(o.paused||o.remote||!o.mutable()||o.made>=o.mined||!o.spec.sameProcess(job)||!product.is(o.spec.product())
                    ||!input.is(o.spec.raw())||!near(book.docks.get(o.origin),world,at))continue;
            int n=Math.min(o.mined-o.made,count);o.made+=n;count-=n;
            book.db.setDirty();if(count==0)return;
        }
    }
    /** Route stamped material to the order it was sent for when several processes accept the same ore. */
    static String requested(ServerLevel world,UUID team,ItemStack feed){
        if(team==null||!feed.has(DataComponents.CUSTOM_DATA))return "";
        var tags=stamp(feed);
        if(!tags.hasUUID(SHUTTLE))return "";
        var o=FreightNetwork.get(world.getServer()).orders.find(team,tags.getUUID(SHUTTLE));
        if(o==null||!o.arrived||o.complete()||o.ticket!=tags.getLong(SERIAL))return "";
        return o.spec.mill()?o.spec.recipe():"smelt";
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
                CustomData.update(DataComponents.CUSTOM_DATA,stack,d->{
                    d.putUUID(SHUTTLE,o.id);d.putLong(SERIAL,t.id);
                });
                return CargoLot.of(stack);
            }
        }
        return t.sample(world)?arrival(world,t.to.team(),lot,t.id):lot;
    }
    /** Test an occupied bay against the components it would actually receive, without issuing proof. */
    CargoLot quote(ServerLevel world,LogisticsMath.Vehicle vehicle,FreightAddress from,FreightAddress to,CargoLot lot){
        return FreightTicket.sample(world,vehicle,from,to,lot)?arrival(world,to.team(),lot,0):lot;
    }
    private CargoLot arrival(ServerLevel world,UUID team,CargoLot lot,long ticket){
        if(Research.hasEvent(world,team,"freight_processed"))return lot;
        var data=stamp(lot.item());
        if(data.contains(RECEIPT)||data.contains("ArrivalOwner"))return lot;
        var queue=awaiting.get(team);
        long receipt=queue==null||queue.isEmpty()?ticket:queue.iterator().next();
        // No prior compatible stamp exists. A new receipt cannot stack with the current goods.
        if(receipt<=0)return CargoLot.EMPTY;
        var stack=lot.item().copy();
        CustomData.update(DataComponents.CUSTOM_DATA,stack,d->{
            d.putLong(RECEIPT,receipt);d.putUUID("ArrivalOwner",team);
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
        if(!order.finish(world.getGameTime()))return;
        if(order.spec.mill())Research.record(world,order.team,"plant_haul");
        if(order.repeat&&order.completed>=3)Research.record(world,order.team,"standing_order");
        db.setDirty();
        Research.record(world,order.team,"short_haul");
        Research.record(world,order.team,order.remote?"process_on_arrival":"process_at_mine");
    }
    void delivered(ServerLevel world,FreightTicket flight){
        var order=find(flight.base.team(),flight.order);
        if(order==null||!order.sign(flight))return;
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
        if(o.complete()){
            if(!o.repeat)return SIGNED;
            if(o.paused)return PAUSED;
            if(s.overworld().getGameTime()<o.renewAt)return RENEW;
            o.renew();db.setDirty();
        }
        if(o.arrived)return LOCAL_PROCESS;
        if(!o.mutable())return LOADED;
        if(o.paused)return PAUSED;
        var a=docks.get(o.origin);var b=docks.get(o.target);
        if(a==null||b==null||a.equals(b)||!loaders.contains(o.origin)
                ||!o.team.equals(a.team())||!o.team.equals(b.team()))return LINK;
        if(!a.world().equals(b.world())||a.distance(b)>LogisticsMath.SHORT_RANGE)return DISTANCE;
        if(!o.spec.equals(ShuttleSpec.at(s.overworld(),o.spec.index())))return RECIPE_CHANGED;
        if(!o.spec.available(s.overworld(),o.team))return RESEARCH;
        if(o.mined<o.rawGoal())return MINING;
        if(!o.remote&&o.made<o.rawGoal())return SMELTING;
        if(!(a.resolve(s) instanceof Warehouse.Stock src)||!(b.resolve(s) instanceof Warehouse.Stock dst))return UNLOADED;
        if(!db.available()||db.activeAt(a)>=1)return IDLE;
        var debit=new ShuttleLoad(src,o);
        if(debit.blocked!=null)return debit.blocked;
        var flight=FreightTicket.shuttle(db.nextId(),a,b,CargoLot.of(debit.load),o.id,s.overworld().getGameTime());
        if(!store(dst,marked(b.level(s),flight).item(),false))return NOSPACE;
        if(!debit.commit())return FILL;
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
            if(a!=null)register(a,row.getBoolean("Loader"));
        }
        for(var t:tag.getList("Orders",Tag.TAG_COMPOUND)){
            var o=ShuttleOrder.load((CompoundTag)t);
            if(o!=null)books.computeIfAbsent(o.team,u->new LinkedHashMap<>()).put(o.id,o);
        }
        for(var t:tag.getList("Awaiting",Tag.TAG_COMPOUND)){
            var row=(CompoundTag)t;if(!row.hasUUID("Team"))continue;
            for(long id:row.getLongArray("Receipts"))if(id>0)
                awaiting.computeIfAbsent(row.getUUID("Team"),k->new LinkedHashSet<>()).add(id);
        }
    }
}
