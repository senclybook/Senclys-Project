package plan.sencly.stellaris;

import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import plan.sencly.*;
import plan.sencly.research.Research;

/** Only a server-side observation of an available body counts for the survey objective. */
final class FlightChart {
    private static final String CHOICE="SenclyCourse";
    private static final Map<ServerPlayer,Long> OPEN=new WeakHashMap<>();
    private FlightChart(){}
    // One registered public front per dimension. Deployments, unlike fronts, belong to a team.
    // Four bits per system cover the eight physical collector sockets.
    record Survey(int visited,int fronts,int deployed,int course) implements CustomPacketPayload {
        static final Type<Survey> TYPE=new Type<>(ResourceLocation.parse("sencly_stellaris:survey"));
        static final StreamCodec<RegistryFriendlyByteBuf,Survey> CODEC=StreamCodec.of((b,m)->{
            b.writeVarInt(m.visited);b.writeVarInt(m.fronts);b.writeVarInt(m.deployed);b.writeByte(m.course);
        },b->new Survey(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readByte()));
        @Override public Type<Survey> type(){return TYPE;}
        boolean landed(int slot){return (visited&(1<<slot))!=0;}
        int posts(int slot){return (fronts>>>slot)&1;}
        int collectors(int system){return (deployed>>>(4*system))&15;}
    }
    static volatile Survey instruments;
    static Survey survey(ServerPlayer p,SectorAtlas atlas){
        int slot=p.getPersistentData().contains(CHOICE)?p.getPersistentData().getInt(CHOICE):-1;
        return survey(p.serverLevel(),Research.teamId(p),atlas,slot);
    }
    static Survey survey(ServerLevel origin,UUID team,SectorAtlas atlas,int slot){
        var server=origin.getServer();
        int visited=0,fronts=0,deployed=0;
        for(var body:atlas.planets()){
            var world=server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(body.dimension())));
            if(world!=null&&Route.get(world).front!=null)fronts|=1<<body.slot();
            if(body.home()||(team!=null&&Research.hasEvent(origin,team,"touchdown_"+body.slot())))visited|=1<<body.slot();
        }
        if(team!=null){
            var sites=OrbitalCollector.Data.get(server);
            for(var star:atlas.stars())deployed|=sites.count(team,star.index())<<(4*star.index());
        }
        return new Survey(visited,fronts,deployed,atlas.active(slot)?slot:-1);
    }
    static void updateInstruments(ServerPlayer p){
        var atlas=WorldAtlas.get(p.server);
        if(atlas!=null)PacketDistributor.sendToPlayer(p,survey(p,atlas));
    }
    record View(long seed,int origin,int pick,int fuel,int available,Survey survey,boolean warp) implements CustomPacketPayload {
        static final Type<View> TYPE=new Type<>(ResourceLocation.parse("sencly_stellaris:flight_chart"));
        static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=StreamCodec.of((b,m)->{
            b.writeLong(m.seed);b.writeByte(m.origin);b.writeByte(m.pick);b.writeVarInt(m.fuel);
            b.writeVarInt(m.available);Survey.CODEC.encode(b,m.survey);b.writeBoolean(m.warp);
        },b->new View(b.readLong(),b.readByte(),b.readByte(),b.readVarInt(),b.readVarInt(),Survey.CODEC.decode(b),b.readBoolean()));
        @Override public Type<View> type(){return TYPE;}
    }
    record Select(int slot) implements CustomPacketPayload {
        static final Type<Select> TYPE=new Type<>(ResourceLocation.parse("sencly_stellaris:plot_course"));
        static final StreamCodec<RegistryFriendlyByteBuf,Select> CODEC=
            StreamCodec.of((b,m)->b.writeByte(m.slot),b->new Select(b.readByte()));
        @Override public Type<Select> type(){return TYPE;}
    }
    static void register(PayloadRegistrar registrar){
        registrar.playToClient(Survey.TYPE,Survey.CODEC,(m,c)->instruments=m);
        registrar.playToClient(View.TYPE,View.CODEC,(m,c)->c.enqueueWork(()->{
            instruments=m.survey();ChartScreen.open(m);
        }));
        registrar.playToServer(Select.TYPE,Select.CODEC,(m,c)->{
            if(c.player() instanceof ServerPlayer p)c.enqueueWork(()->select(p,m.slot));
        });
    }
    static boolean exists(ServerPlayer p,SectorAtlas.Planet body){
        return p.server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(body.dimension())))!=null;
    }
    static void active(ServerPlayer p,int slot){
        p.getPersistentData().putInt(CHOICE,slot);
        if(p.getVehicle() instanceof StarshipEntity)updateInstruments(p);
    }
    static int target(ServerPlayer p,SectorAtlas atlas){
        String origin=p.level().dimension().location().toString();
        int slot=p.getPersistentData().contains(CHOICE)?p.getPersistentData().getInt(CHOICE):-1;
        if(!atlas.active(slot)||origin.equals(SectorAtlas.dimension(slot)))
            return p.level().dimension()==Level.OVERWORLD?1:0;
        return slot;
    }
    private static int origin(ServerPlayer p,SectorAtlas atlas){
        var here=atlas.find(p.level().dimension().location().toString());
        if(here.isPresent())return here.get().slot();
        if(p.level().dimension().equals(StarshipEntity.STAR_SPACE_KEY)){
            return atlas.planets().stream().min(Comparator.comparingDouble(body->p.distanceToSqr(body.x(),body.y(),body.z())))
                .orElseThrow().slot();
        }
        return 0;
    }
    static Component key(String action){return Component.keybind("key.sencly_stellaris."+action);}
    static void tell(ServerPlayer p,String key,Object... args){
        p.sendSystemMessage(Component.translatable("flight.sencly."+key,args));
    }
    private static boolean hasChart(ServerPlayer p){
        return p.isCreative()||p.getVehicle() instanceof StarshipEntity||
            p.getInventory().countItem(StellarisItems.STAR_CHART.get())>0;
    }
    static void open(ServerPlayer p){
        if(p.isSpectator())return;
        if(!p.isCreative()&&!Stellaris.canSurvey(p)){tell(p,"need_survey");return;}
        if(!hasChart(p)){tell(p,"need_chart");return;}
        var atlas=WorldAtlas.get(p.server);
        if(atlas==null){tell(p,"invalid");return;}
        int fuel=-1;
        if(p.getVehicle() instanceof StarshipEntity ship)fuel=ship.getFuel();
        else for(var stack:p.getInventory().items)
            if(stack.is(StellarisItems.STARSHIP.get()))fuel=Math.max(fuel,StarshipItem.readFuel(stack));
        int available=0;
        for(var body:atlas.planets()){
            if(exists(p,body))available|=1<<body.slot();
        }
        OPEN.put(p,p.serverLevel().getGameTime());
        PacketDistributor.sendToPlayer(p,new View(atlas.seed(),origin(p,atlas),target(p,atlas),fuel,available,survey(p,atlas),
            p.isCreative()||Research.isUnlocked(p,Stellaris.TECH_GRAVITY)));
    }
    private static void select(ServerPlayer p,int id){
        if(id==-1&&p.getVehicle() instanceof StarshipEntity){
            if(OPEN.containsKey(p)&&p.serverLevel().getGameTime()-OPEN.get(p)<5)return;
            open(p);return;
        }
        var opened=OPEN.remove(p);
        var atlas=WorldAtlas.get(p.server);
        if(opened==null||p.serverLevel().getGameTime()-opened>6000||p.isSpectator()
            ||atlas==null||!atlas.active(id)||!hasChart(p)||!p.isCreative()&&!Stellaris.canSurvey(p))return;
        var body=atlas.slot(id);
        if(!exists(p,body)){tell(p,"unavailable");return;}
        if(body.system()>0&&!p.isCreative()&&!Research.isUnlocked(p,Stellaris.TECH_GRAVITY)){
            tell(p,"warp_locked");return;
        }
        active(p,id);
        if(id!=0&&body.system()==0&&body.titanium()){
            Research.record(p.serverLevel(),Research.teamId(p),"survey");
        }
        tell(p,"plotted",body.code(),Component.translatable(body.landscape().key()));
    }
}
