package plan.sencly;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.research.Research;

final class FreightNet{
    static final int PAGE=8;
    private record Desk(UUID token,UUID owner,FreightAddress anchor,int bay,long opened){}
    private static final Map<ServerPlayer,Desk> open=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> last=new WeakHashMap<>();
    record Panel(int window,CompoundTag view) implements CustomPacketPayload{
        static final Type<Panel> TYPE=new Type<>(ResourceLocation.parse("sencly:freight_panel"));
        static final StreamCodec<RegistryFriendlyByteBuf,Panel> CODEC=StreamCodec.of((b,m)->{
            b.writeVarInt(m.window);b.writeNbt(m.view);
        },b->new Panel(b.readVarInt(),b.readNbt()));
        @Override public Type<Panel> type(){return TYPE;}
    }
    /** Only scalars sent by the player. No item data, costs, roles, owners or receipt state can be supplied. */
    record Control(int window,int action,int index,long flight,UUID session,UUID key,UUID from,UUID to,
                   int mode,int weight,int target,int keep,int batch,int flags,String lane) implements CustomPacketPayload{
        static final Type<Control> TYPE=new Type<>(ResourceLocation.parse("sencly:freight_control"));
        static final StreamCodec<RegistryFriendlyByteBuf,Control> CODEC=StreamCodec.of((b,m)->{
            b.writeVarInt(m.window);b.writeByte(m.action);b.writeVarInt(m.index);b.writeLong(m.flight);
            b.writeUUID(m.session);b.writeUUID(m.key);b.writeUUID(m.from);b.writeUUID(m.to);
            b.writeByte(m.mode);b.writeByte(m.weight);b.writeVarInt(m.target);b.writeVarInt(m.keep);
            b.writeVarInt(m.batch);b.writeByte(m.flags);b.writeUtf(m.lane,48);
        },b->new Control(b.readVarInt(),b.readUnsignedByte(),b.readVarInt(),b.readLong(),b.readUUID(),b.readUUID(),
            b.readUUID(),b.readUUID(),b.readByte(),b.readByte(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
            b.readUnsignedByte(),b.readUtf(48)));
        @Override public Type<Control> type(){return TYPE;}
        CompoundTag fields(){
            var s=new CompoundTag();
            s.putInt("Mode",mode);s.putInt("Priority",weight);s.putInt("Target",target);s.putInt("Reserve",keep);
            s.putInt("Batch",batch);s.putString("Lane",lane);s.putInt("Sample",flags&3);
            s.putBoolean("Open",(flags&4)!=0);s.putBoolean("Consent",(flags&8)!=0);
            s.putInt("Quantity",target);s.putBoolean("Remote",(flags&16)!=0);s.putInt("Material",mode);s.putBoolean("Loop",(flags&32)!=0);
            if(!from.equals(ZERO))s.putUUID("Origin",from);
            if(!to.equals(ZERO))s.putUUID("Target",to);
            return s;
        }
    }
    static final UUID ZERO=new UUID(0,0);
    static UUID uuid(CompoundTag t,String key){return t.hasUUID(key)?t.getUUID(key):ZERO;}
    static void send(int window,int action,int index,long flight,CompoundTag s){
        var m=new Control(window,action,index,flight,uuid(s,"Session"),uuid(s,"Key"),uuid(s,"Origin"),uuid(s,"Target"),
            window<0?s.getInt("Material"):s.getInt("Mode"),s.getInt("Priority"),
            window<0?s.getInt("Quantity"):s.getInt("Target"),s.getInt("Reserve"),s.getInt("Batch"),
            s.getInt("Sample")|(s.getBoolean("Open")?4:0)|(s.getBoolean("Consent")?8:0)|(s.getBoolean("Remote")?16:0)|(s.getBoolean("Loop")?32:0),
            LogisticsMath.lane(s.getString("Lane")));
        PacketDistributor.sendToServer(m);
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent event)->{
            var r=event.registrar("7");
            r.playToClient(Panel.TYPE,Panel.CODEC,(m,c)->c.enqueueWork(()->FreightScreen.receive(m)));
            r.playToServer(Control.TYPE,Control.CODEC,(m,c)->{
                if(c.player() instanceof ServerPlayer p)c.enqueueWork(()->handle(p,m));
            });
        });
    }
    static void notice(ServerPlayer p,String key,Object... args){
        p.displayClientMessage(Component.translatable("freight.sencly."+key,args),true);
    }
    static void showTower(ServerPlayer p,int window,CompoundTag tag){
        PacketDistributor.sendToPlayer(p,new Panel(window,tag));
    }
    static void open(ServerPlayer p,UUID focus){
        if(!p.getMainHandItem().is(Sencly.TERMINAL.get())||p.isSpectator())return;
        var db=FreightNetwork.get(p.server);
        if(!db.writable()){notice(p,"readonly");return;}
        var a=focus==null?null:db.orders.docks.get(focus);
        start(p,a,-1);
    }
    private static void start(ServerPlayer p,FreightAddress anchor,int slot){
        var team=Research.teamId(p);
        if(team==null||anchor!=null&&!anchor.team().equals(team))return;
        var desk=new Desk(UUID.randomUUID(),team,anchor,slot,p.level().getGameTime());
        open.put(p,desk);snapshot(p,desk,0,true);
        if(!p.isSpectator())Research.record(p.serverLevel(),desk.owner,"waybill_desk");
    }
    private static void handle(ServerPlayer p,Control m){
        if(p.isSpectator()||!p.isAlive())return;
        long now=p.level().getGameTime();
        if(m.action==0&&Objects.equals(last.get(p),now))return;
        last.put(p,now);
        if(m.window>=0){
            if(!(p.containerMenu instanceof TowerMenu menu)||menu.containerId!=m.window||!menu.stillValid(p)
                    ||!menu.tower.bays.enabled(m.index))return;
            if(m.action==9){
                var a=menu.tower.address();
                if(!menu.getCarried().isEmpty())return;
                p.closeContainer();start(p,a,m.index);
            }else if(m.action==10)menu.configure(p,m.index,m.fields());
            else if(m.action==0)menu.sync(p,true);
            return;
        }
        var desk=open.get(p);
        if(desk==null||!desk.token.equals(m.session)||!desk.owner.equals(Research.teamId(p))
                ||now-desk.opened>12000)return;
        boolean terminal=p.getMainHandItem().is(Sencly.TERMINAL.get());
        if(desk.anchor!=null){
            var a=desk.anchor;
            if(a.level(p.server)!=p.serverLevel()||p.distanceToSqr(a.block().getCenter())>100||
                !plan.sencly.multiblock.MultiblockHost.editAllowed(p,a.block())||!p.mayBuild()||a.resolve(p.server)==null)return;
        }else if(!terminal)return;
        var db=FreightNetwork.get(p.server);
        if(!db.writable()){notice(p,"readonly");return;}
        if(m.action==6){
            if(!db.recall(p.server,desk.owner,m.flight))notice(p,"no_return");
        }else if(m.action==7){
            if(desk.anchor==null||!db.reroute(p.server,desk.owner,m.flight,desk.anchor,desk.bay))notice(p,"no_reroute");
        }else if(m.action==8&&terminal){
            open.remove(p);Industry.survey(p);return;
        }else if(m.action>=1&&m.action<=5&&terminal&&p.mayBuild()){
            var order=db.orders.find(desk.owner,m.key);
            int size=db.orders.forTeam(desk.owner).size();
            boolean paused=order!=null&&order.paused;
            db.orders.action(p.serverLevel(),desk.owner,m.key,m.action,m.fields());
            if(order!=null&&m.action==2&&db.orders.forTeam(desk.owner).size()>size)
                Research.record(p.serverLevel(),desk.owner,"order_copy");
            if(order!=null&&m.action==3&&paused!=order.paused)
                Research.record(p.serverLevel(),desk.owner,"order_pause");
        }
        snapshot(p,desk,m.index,false);
    }
    private static void snapshot(ServerPlayer p,Desk desk,int page,boolean fresh){
        var db=FreightNetwork.get(p.server);
        var t=new CompoundTag();
        t.putUUID("Session",desk.token);t.putBoolean("OpenDesk",fresh);
        t.putBoolean("Terminal",p.getMainHandItem().is(Sencly.TERMINAL.get()));
        if(desk.anchor!=null){
            t.putUUID("Focus",desk.anchor.seal());t.putInt("Bay",desk.bay);
            t.putString("Anchor",desk.anchor.label(p.server));
        }
        var places=new ListTag();
        db.orders.docks.values().stream().filter(a->a.team().equals(desk.owner))
            .sorted(Comparator.comparingDouble(a->a.level(p.server)==p.level()
                ?p.distanceToSqr(a.block().getCenter()):Double.MAX_VALUE)).limit(128).forEach(a->{
                var place=new CompoundTag();
                place.putUUID("Key",a.seal());place.putString("Name",a.label(p.server));
                place.putBoolean("Loader",db.orders.loaders.contains(a.seal()));places.add(place);
            });
        t.put("Places",places);
        var orders=new ListTag();
        for(var order:db.orders.forTeam(desk.owner))orders.add(order.save());
        t.put("Orders",orders);
        var ids=db.list(desk.owner);
        int total=ids.size();
        page=Math.clamp(page,0,Math.max(0,Math.ceilDiv(total,PAGE)-1));
        t.putInt("Page",page);t.putInt("Total",total);
        var flights=new ListTag();int number=0;
        for(long id:ids){
            if(number++<page*PAGE)continue;
            if(flights.size()>=PAGE)break;
            var flight=db.ticket(id);
            if(flight==null||!desk.owner.equals(flight.base.team())&&!desk.owner.equals(flight.to.team()))continue;
            var line=new CompoundTag();
            line.putLong("ID",id);line.putBoolean("Mine",desk.owner.equals(flight.base.team()));
            line.putString("From",flight.from.label(p.server));line.putString("To",flight.to.label(p.server));
            line.putInt("Vehicle",flight.vehicle.ordinal());line.putInt("Leg",flight.leg.ordinal());
            line.putString("Lane",flight.lane);line.putInt("Delay",flight.delay.ordinal());
            line.putLong("Start",flight.start);line.putLong("End",flight.finish);
            line.putString("Item",flight.load.id());line.putBoolean("Fluid",flight.load.liquid());
            line.putInt("Amount",flight.load.amount());flights.add(line);
        }
        t.put("Flights",flights);t.putInt("Quarantine",db.unreadable());
        PacketDistributor.sendToPlayer(p,new Panel(-1,t));
    }
}
