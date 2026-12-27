package plan.sencly;

import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.research.Research;

/** Orbit edits address an authenticated controller. Sky updates are sparse and independent of an open desk. */
public final class OrbitNet{
    private OrbitNet(){}
    private record Session(UUID id,UUID team,java.lang.ref.WeakReference<OrbitalUnit> unit,long opened){}
    private record Seen(UUID team,int system,long[] revisions,SkyEpoch.State sky,int announcedStage){}
    private record Observation(SkySurvey survey,SkyEpoch.State milestones){}
    private static final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    private static final Map<ServerPlayer,Seen> seen=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> used=new WeakHashMap<>();
    record View(CompoundTag data) implements CustomPacketPayload{
        static final Type<View> TYPE=new Type<>(ResourceLocation.parse("sencly:orbit_view"));
        static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=StreamCodec.of(
                (b,v)->b.writeNbt(v.data),b->new View(b.readNbt()));
        @Override public Type<View> type(){return TYPE;}
    }
    record Edit(UUID session,long version,int code,int ring,int first,int second,int third) implements CustomPacketPayload{
        static final Type<Edit> TYPE=new Type<>(ResourceLocation.parse("sencly:orbit_edit"));
        static final StreamCodec<RegistryFriendlyByteBuf,Edit> CODEC=StreamCodec.of((b,v)->{
            b.writeUUID(v.session);b.writeLong(v.version);b.writeByte(v.code);b.writeByte(v.ring);
            b.writeInt(v.first);b.writeInt(v.second);b.writeInt(v.third);
        },b->new Edit(b.readUUID(),b.readLong(),b.readByte(),b.readByte(),b.readInt(),b.readInt(),b.readInt()));
        @Override public Type<Edit> type(){return TYPE;}
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent event)->{
            var r=event.registrar("6");
            r.playToClient(View.TYPE,View.CODEC,(m,c)->c.enqueueWork(()->{
                if(m.data==null)return;
                if(m.data.getBoolean("SkyUpdate"))OrbitView.delta(m.data);
                else OrbitScreen.receive(m.data);
            }));
            r.playToServer(Edit.TYPE,Edit.CODEC,(m,c)->{
                if(c.player() instanceof ServerPlayer player)c.enqueueWork(()->handle(player,m));
            });
        });
        NeoForge.EVENT_BUS.addListener(OrbitNet::tick);
        NeoForge.EVENT_BUS.addListener(OrbitNet::commands);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event)->{
            if(event.getEntity() instanceof ServerPlayer player)invalidate(player);
        });
    }
    /** Team and dimension changes invalidate both the sky and any outstanding controller edit. */
    public static void invalidate(ServerPlayer player){
        seen.remove(player);
        sessions.remove(player);
    }
    private static void commands(RegisterCommandsEvent event){
        event.getDispatcher().register(Commands.literal("sencly").then(Commands.literal("orbit")
            .then(Commands.literal("adopt").requires(c->c.hasPermission(2)||c.getPlayer()!=null&&
                c.getServer().isSingleplayerOwner(c.getPlayer().getGameProfile())).executes(ctx->{
                var p=ctx.getSource().getPlayerOrException();
                var data=OrbitData.get(p.server);var atlas=WorldAtlas.get(p.server);var team=Research.teamId(p);
                boolean success=data.writable()&&atlas!=null&&team!=null&&data.ledger.adopt(team,atlas.stars().getFirst(),
                    p.server.overworld().getGameTime());
                if(success)data.setDirty();
                tell(p,success?"adopted":"unclaimable");return success?1:0;
            }))));
    }
    private static void tick(ServerTickEvent.Post e){
        var s=e.getServer();long now=s.overworld().getGameTime();
        var data=OrbitData.get(s);
        data.update(now);
        Map<UUID,Observation> samples=new HashMap<>();
        for(var player:s.getPlayerList().getPlayers()){
            var old=seen.get(player);
            int system=WorldAtlas.system(player.serverLevel(),player.getX());
            // In-space jumps change systems without a dimension event. Refresh those immediately.
            if(old!=null&&old.system==system&&Math.floorMod(now+Objects.hashCode(old.team),20)!=0)continue;
            var team=Research.teamId(player);
            var sample=team==null?null:samples.computeIfAbsent(team,id->observe(player.serverLevel(),id,data,now));
            sync(player,data,team,system,sample);
        }
    }
    static int endpoint(SectorAtlas atlas,FreightAddress address){
        if(atlas==null)return address.world().equals("minecraft:overworld")?0:-1;
        return atlas.system(address.world(),net.minecraft.core.BlockPos.getX(address.pos()));
    }
    private static Observation observe(ServerLevel level,UUID team,OrbitData data,long now){
        var server=level.getServer();
        var collectors=OrbitalCollector.Data.get(server);
        var survey=new SkySurvey(data.writable()?data.ledger:null,team,i->collectors.count(team,i));
        var atlas=WorldAtlas.get(server);
        var freight=FreightNetwork.get(server);
        for(long id:freight.list(team)){
            var flight=freight.ticket(id);
            if(flight!=null)survey.flight(endpoint(atlas,flight.from),endpoint(atlas,flight.to),
                flight.start,flight.finish,now,flight.delay!=FreightTicket.Delay.NONE);
        }
        return new Observation(survey,survey.milestones(event->Research.hasEvent(level,team,event)));
    }
    private static void sync(ServerPlayer p,OrbitData data,UUID team,int system,Observation sample){
        var old=seen.get(p);
        boolean newTeam=old==null||!Objects.equals(old.team,team);
        boolean reset=newTeam||old.system!=system;
        var sky=sample==null?SkyEpoch.State.EMPTY:sample.survey.view(system,sample.milestones);
        int prevAnnounced=newTeam?sky.stage():old.announcedStage;
        long[] revs=reset?new long[SkySurvey.RINGS]:old.revisions;
        var changed=new ListTag();
        if(team!=null&&system>=0)for(int i=0;i<revs.length;i++){
            var ring=data.writable()?data.ledger.get(team,system,i):null;
            long revision=SkySurvey.present(ring)?ring.revision:0;
            if(revision==revs[i])continue;
            revs[i]=revision;
            if(revision!=0)changed.add(OrbitData.layout(ring,false));
            else{
                var removed=new CompoundTag();
                removed.putInt("Ring",i);
                changed.add(removed);
            }
        }
        if(reset||!changed.isEmpty()||!sky.equals(old.sky)){
            var t=new CompoundTag();t.putBoolean("SkyUpdate",true);
            t.putBoolean("Reset",reset);t.putInt("System",system);t.put("Changed",changed);
            t.putInt("SkyStage",sky.stage());t.putInt("SkySat",sky.satellites());
            t.putInt("SkyArc",sky.ringArcs());t.putInt("SkyFlights",sky.activeFlights());
            t.putInt("SkyLanes",sky.visitedLanes());t.putInt("SkySails",sky.sails());
            t.putInt("SkyNodes",sky.builtNodes());t.putInt("SkySlots",sky.totalSlots());
            t.putInt("SkyCollectors",sky.collectors());t.putBoolean("SkyStar",sky.starReactor());
            PacketDistributor.sendToPlayer(p,new View(t));
            int announced=prevAnnounced;
            if(!reset&&sky.stage()>prevAnnounced&&sky.stage()>0){
                announced=sky.stage();
                var stageName=Component.translatable("sky.sencly.stage."+announced);
                Sencly.tell(p,Component.translatable("sky.sencly.advance",announced,stageName));
                p.displayClientMessage(Component.translatable("sky.sencly.advance_bar",announced,stageName),true);
                p.playNotifySound(net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT,
                    net.minecraft.sounds.SoundSource.PLAYERS,0.65f,1.35f);
            }
            seen.put(p,new Seen(team,system,revs,sky,announced));
        }
    }
    static void tell(ServerPlayer p,String key,Object... args){
        p.displayClientMessage(Component.translatable("orbit.sencly."+key,args),true);
    }
    static void open(ServerPlayer p,OrbitalUnit unit){
        if(!unit.access(p)||!unit.formed)return;
        var data=OrbitData.get(p.server);
        var star=OrbitData.star(p.serverLevel(),unit.getBlockPos().getX());
        if(star==null||!data.writable()){tell(p,"no_system");return;}
        var current=new Session(UUID.randomUUID(),unit.ownerTeam,new java.lang.ref.WeakReference<>(unit),p.level().getGameTime());
        sessions.put(p,current);
        show(p,data,current,unit,star,unit.ring,true,"");
    }
    private static void show(ServerPlayer p,OrbitData db,Session ctx,OrbitalUnit unit,SectorAtlas.Star star,int index,
                             boolean opening,String notice){
        var ring=db.project(ctx.team,star,index,true);
        if(ring==null){tell(p,"no_system");return;}
        var view=OrbitData.layout(ring,true);
        view.putLong("Revision",ring.designRevision);
        view.putBoolean("Open",opening);view.putUUID("Session",ctx.id);view.putString("Name",star.code());
        view.putInt("Choices",star.orbits());view.putInt("Linked",unit.ring);view.putInt("Kind",unit.kind.ordinal());
        view.putBoolean("AllowAuto",Research.isUnlocked(p,"automated_sails"));
        view.putBoolean("Relay",Research.isUnlocked(p,"remote_power"));
        view.putBoolean("Old",!db.ledger.unowned.empty());
        view.putString("Notice",notice);
        var stats=new CompoundTag();unit.writeJade(stats);view.put("Machine",stats);
        var path=unit.path;
        view.putIntArray("Path",new int[]{unit.skyClear?1000:0,path.angle(),path.air(),path.distance(),
            path.tracking(),path.signal(),unit.skyClear?path.efficiency():0});
        PacketDistributor.sendToPlayer(p,new View(view));
    }
    private static void handle(ServerPlayer p,Edit m){
        var ctx=sessions.get(p);
        if(ctx==null||!ctx.id.equals(m.session)||!ctx.team.equals(Research.teamId(p)))return;
        var unit=ctx.unit.get();long now=p.level().getGameTime();
        if(unit==null||!unit.access(p)||!unit.formed||now-ctx.opened>12000)return;
        if(m.code!=0&&Objects.equals(used.get(p),now))return;
        if(m.code!=0)used.put(p,now);
        var db=OrbitData.get(p.server);
        var star=OrbitData.star(p.serverLevel(),unit.getBlockPos().getX());
        if(star==null||m.ring<0||m.ring>=star.orbits()||!db.writable())return;
        var ring=db.project(ctx.team,star,m.ring,true);
        if(ring==null)return;
        String message="";
        if(m.code!=0){
            if(!unit.checkAndUpdate(p.serverLevel()).formed())return;
            boolean localAction=m.code==1||m.code==10;
            if(!localAction&&m.version!=ring.designRevision)message="stale";
            else if(m.code!=1&&unit.ring!=m.ring)message="bind_first";
            else message=apply(p,m,unit,ring);
            db.setDirty();
        }
        show(p,db,ctx,unit,star,m.ring,false,message);
    }
    private static void refund(ServerPlayer p,Item item,int count){
        while(count>0){
            int n=Math.min(count,item.getDefaultMaxStackSize());
            Sencly.give(p,new ItemStack(item,n));count-=n;
        }
    }
    private static String apply(ServerPlayer p,Edit m,OrbitalUnit be,DysonLedger.Ring ring){
        switch(m.code){
            case 1->{
                if(be.ring!=m.ring){be.ring=m.ring;be.continuity=be.progress=0;be.setChanged();}
            }
            case 2->{if(!ring.draw(m.first,m.second,m.third))return "fixed";}
            case 3->{if(!ring.designate(m.first,m.second,m.third!=0))return "span";}
            case 4->{
                if(m.second!=0&&!Research.isUnlocked(p,"automated_sails"))return "need_auto";
                ring.target(m.first,m.second!=0);
            }
            case 5->{ring.enabled=!ring.enabled;ring.touchDesign();}
            case 6->{
                var item=ProductionParts.item("service_kit");
                if(!p.isCreative()&&p.getInventory().countItem(item)<=0)return "kit";
                if(!ring.repair(m.first))return "healthy";
                if(!p.isCreative()){
                    for(int i=0;i<p.getInventory().getContainerSize();i++)if(p.getInventory().getItem(i).is(item)){
                        p.getInventory().removeItem(i,1);p.getInventory().setChanged();break;
                    }
                }
                Research.record(p.serverLevel(),be.ownerTeam,"node_repaired");
            }
            case 7->{
                int count=ring.remove(m.first);if(count<0)return "supports";
                refund(p,DysonSwarm.CARRIER_ROCKET.get(),count);
            }
            case 8->refund(p,DysonSwarm.SOLAR_SAIL.get(),ring.recoverSails());
            case 10->{
                if(be.kind!=OrbitalUnit.Kind.RECEIVER||be.ring!=m.ring)return "bind_first";
                if(m.first!=0&&!Research.isUnlocked(p,"antimatter_engineering"))return "need_photons";
                be.photons=m.first!=0;
                be.setChanged();return "saved";
            }
            case 9->{ring.selected=ring.support=-1;ring.extend=false;ring.touchDesign();}
            default->{return "invalid";}
        }
        Research.record(p.serverLevel(),be.ownerTeam,"orbit_design");
        return "saved";
    }
}
