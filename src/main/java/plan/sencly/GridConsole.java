package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Read-only scope. The client can renew an open session but cannot supply a world or query position. */
final class GridConsole{
    private record Scope(UUID id,ResourceLocation level,BlockPos pos,long until,long refreshed){}
    private static final Map<ServerPlayer,Scope> scopes=new WeakHashMap<>();
    record Sample(CompoundTag tag) implements CustomPacketPayload{
        static final Type<Sample> TYPE=new Type<>(ResourceLocation.parse("sencly:grid_scope"));
        static final StreamCodec<RegistryFriendlyByteBuf,Sample> CODEC=StreamCodec.of(
            (b,v)->b.writeNbt(v.tag),b->new Sample(b.readNbt()));
        @Override public Type<Sample> type(){return TYPE;}
    }
    record Renew(UUID id) implements CustomPacketPayload{
        static final Type<Renew> TYPE=new Type<>(ResourceLocation.parse("sencly:grid_watch"));
        static final StreamCodec<RegistryFriendlyByteBuf,Renew> CODEC=StreamCodec.of(
            (b,v)->b.writeUUID(v.id),b->new Renew(b.readUUID()));
        @Override public Type<Renew> type(){return TYPE;}
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent event)->{
            var r=event.registrar("6");
            r.playToClient(Sample.TYPE,Sample.CODEC,(m,c)->c.enqueueWork(()->GridScreen.receive(m.tag)));
            r.playToServer(Renew.TYPE,Renew.CODEC,(m,c)->{
                if(c.player() instanceof ServerPlayer p)c.enqueueWork(()->{
                    Scope s=scopes.get(p);
                    if(s!=null&&m.id.equals(s.id))send(p,s,false);
                });
            });
        });
        NeoForge.EVENT_BUS.addListener(GridConsole::probe);
    }
    private static void probe(PlayerTickEvent.Post e){
        if(!(e.getEntity() instanceof ServerPlayer player)||player.tickCount%10!=0
                ||!player.getMainHandItem().is(Equipment.PROBE.get()))return;
        if(!(player.pick(player.blockInteractionRange()+.5,1,false) instanceof BlockHitResult hit)
                ||hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK)return;
        var w=player.serverLevel();var pos=hit.getBlockPos();
        if(!w.hasChunkAt(pos)||!(w.getBlockState(pos).getBlock() instanceof PowerGrid.Cable))return;
        var line=GridRouter.network(w,pos);if(line==null)return;
        var m=line.meter;long now=w.getGameTime();
        int use=m.tick>=now-1?m.used:0,loss=m.tick>=now-1?m.loss:0;
        player.displayClientMessage(Component.translatable("grid.sencly.status",
            Component.translatable("grid.sencly."+state(line,now,m.mismatch)),GridPhysics.voltage(line.tier),
            GridPhysics.current(use,line.tier),use,m.rating,loss,line.nodes.size()),true);
    }
    private static String state(GridRouter.Circuit line,long now,boolean mismatch){
        return line.blown?"blown":now<line.meter.tripUntil?"trip":mismatch?"mismatch":line.meter.heat>0?"hot":"normal";
    }
    static void open(ServerPlayer p,BlockPos pos){
        var w=p.serverLevel();
        send(p,new Scope(UUID.randomUUID(),w.dimension().location(),pos.immutable(),w.getGameTime()+100,Long.MIN_VALUE),true);
    }
    private static void send(ServerPlayer p,Scope scope,boolean open){
        var w=p.serverLevel();long now=w.getGameTime();
        if(!open&&scope.refreshed+5>now)return;
        if(!p.isAlive()||now>scope.until||!w.dimension().location().equals(scope.level)
                ||!p.blockPosition().closerThan(scope.pos,10)||!w.hasChunkAt(scope.pos)){
            scopes.remove(p);return;
        }
        var line=GridRouter.network(w,scope.pos);
        if(line==null){scopes.remove(p);return;}
        if(open&&!p.isSpectator())plan.sencly.research.Research.record(w,plan.sencly.research.Research.teamId(p),"scope");
        var m=line.meter;
        // Observe without advancing the fuse or changing a simulated capability.
        var history=m.watch();
        if(m.tick!=Long.MIN_VALUE&&m.tick<now)history.append(m.tick,m.used,m.loss,m.charged,m.discharged,m.solar);
        var data=new CompoundTag();
        data.putUUID("Id",scope.id);data.putBoolean("Open",open);
        data.putIntArray("Flow",history.snapshot(now));
        data.putInt("Band",line.tier);data.putInt("Length",line.nodes.size());
        data.putBoolean("Insulated",line.insulated);
        data.putInt("Heat",m.heat);
        data.putInt("Wait",now<m.tripUntil?(int)(m.tripUntil-now):0);
        data.putBoolean("Severe",GridSettings.get(w).severe);
        var seen=new HashSet<BlockPos>();
        int sinks=0,suppliers=0,watt=0;
        long bank=0,storage=0;
        boolean mismatch=m.mismatch&&m.tick>=now-1;
        var planet=WorldAtlas.planet(w).orElse(null);
        int light=planet==null||planet.home()?1000:planet.surfaceLight();
        for(var link:line.paths(w,scope.pos)){
            var at=link.point();
            if(seen.contains(at)||!w.hasChunkAt(at))continue;
            var be=w.getBlockEntity(at);
            var cap=w.getCapability(Capabilities.EnergyStorage.BLOCK,at,link.face());
            boolean source=be instanceof Substation.Unit unit&&unit.transformer()&&unit.out()==link.face();
            if(!source&&cap==null)continue;
            boolean input=cap!=null&&cap.canReceive(),output=source||cap!=null&&cap.canExtract();
            if(!input&&!output)continue;
            if(input&&GridRouter.inputTier(be)>=0&&GridRouter.inputTier(be)!=line.tier||
                    output&&GridRouter.outputTier(be)>=0&&GridRouter.outputTier(be)!=line.tier){
                mismatch=true;continue;
            }
            seen.add(at);
            if(be instanceof PowerGrid.Bank cell){
                bank+=cell.getEnergyStored();storage+=cell.getMaxEnergyStored();continue;
            }
            if(input)sinks++;
            if(output)suppliers++;
            if(be instanceof TieredPower.SolarBE&&w.dimensionType().hasSkyLight()&&w.canSeeSky(at.above()))
                watt+=Math.round(PowerMath.solarOutput(true,true,w.isRaining(),w.isThundering())*light/1000f);
        }
        data.putInt("Sources",suppliers);data.putInt("Loads",sinks);
        data.putLong("Bank",bank);data.putLong("Storage",storage);
        data.putInt("Daylight",watt);data.putString("State",state(line,now,mismatch));
        GridRouter.diagnose(w,line,p.blockPosition(),data);
        scopes.put(p,new Scope(scope.id,scope.level,scope.pos,now+100,now));
        PacketDistributor.sendToPlayer(p,new Sample(data));
    }
}
