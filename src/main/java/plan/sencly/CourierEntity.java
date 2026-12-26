package plan.sencly;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A tracked, unsaved view of the ticket. Destroying this entity cannot mint or lose cargo. */
final class CourierEntity extends Entity{
    private static final DeferredRegister<EntityType<?>> ENTITIES=DeferredRegister.create(Registries.ENTITY_TYPE,"sencly");
    static final Supplier<EntityType<CourierEntity>> TYPE=ENTITIES.register("courier",
        ()->EntityType.Builder.<CourierEntity>of(CourierEntity::new,MobCategory.MISC).sized(1.2f,.9f)
            .noSave().noSummon().clientTrackingRange(8).updateInterval(4).fireImmune().build("sencly:courier"));
    static void register(IEventBus bus){ENTITIES.register(bus);}
    private static final EntityDataAccessor<Integer> MODE=SynchedEntityData.defineId(CourierEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> START=SynchedEntityData.defineId(CourierEntity.class,EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> END=SynchedEntityData.defineId(CourierEntity.class,EntityDataSerializers.LONG);
    private static final EntityDataAccessor<BlockPos> A=SynchedEntityData.defineId(CourierEntity.class,EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<BlockPos> B=SynchedEntityData.defineId(CourierEntity.class,EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Component> INFO=SynchedEntityData.defineId(CourierEntity.class,EntityDataSerializers.COMPONENT);
    private int segment=-1;
    CourierEntity(EntityType<? extends CourierEntity> type,Level level){
        super(type,level);noPhysics=true;setNoGravity(true);setInvulnerable(true);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder data){
        data.define(MODE,0);data.define(START,0L);data.define(END,0L);
        data.define(A,BlockPos.ZERO);data.define(B,BlockPos.ZERO);data.define(INFO,Component.empty());
    }
    @Override protected void readAdditionalSaveData(CompoundTag t){}
    @Override protected void addAdditionalSaveData(CompoundTag t){}
    @Override public void tick(){
        if(level().isClientSide){
            var next=point(0);
            if(distanceToSqr(next)<4096)setPos(next);
        }
    }
    private record Track(ServerLevel level,BlockPos a,BlockPos b,int stage){}
    static void present(MinecraftServer s,FreightTicket t,long now){
        var track=track(s,t,now);
        if(track==null||track.level==null||track.level.players().isEmpty()){
            t.dismiss();return;
        }
        var point=at(track.stage,track.a,track.b,t.start,t.finish,now);
        var cell=BlockPos.containing(point);
        if(track.level.isOutsideBuildHeight(cell)||!track.level.hasChunkAt(cell)||
                !track.level.shouldTickBlocksAt(ChunkPos.asLong(cell))||
                track.level.players().stream().noneMatch(p->p.distanceToSqr(point)<156*156)){
            t.dismiss();return;
        }
        var visual=t.visual;
        if(visual==null||visual.isRemoved()||visual.level()!=track.level||visual.segment!=track.stage){
            t.dismiss();
            visual=new CourierEntity(TYPE.get(),track.level);
            visual.segment=track.stage;
            visual.entityData.set(MODE,track.stage*8+t.vehicle.ordinal());
            visual.entityData.set(A,track.a);visual.entityData.set(B,track.b);
            visual.entityData.set(START,t.start);visual.entityData.set(END,t.finish);
            Component cargo=t.load.empty()?Component.translatable("freight.sencly.empty"):
                Component.translatable("freight.sencly.payload",t.load.title(),t.load.amount(),t.load.liquid()?" mB":"");
            visual.entityData.set(INFO,Component.literal("#"+t.id+" · ").append(cargo));
            visual.moveTo(point.x,point.y,point.z,0,0);
            if(track.level.addFreshEntity(visual))t.visual=visual;
        }else visual.setPos(point);
    }
    private static Track track(MinecraftServer s,FreightTicket t,long now){
        if(t.finish<=now)return null;
        if(t.from.world().equals(t.to.world()))return new Track(t.from.level(s),t.origin,t.destination,0);
        double f=LogisticsMath.progress(t.start,t.finish,now);
        if(f<.22)return new Track(t.from.level(s),t.origin,t.origin.above(140),1);
        if(f>.78)return new Track(t.to.level(s),t.destination.above(140),t.destination,2);
        var atlas=WorldAtlas.get(s);if(atlas==null)return null;
        var first=atlas.find(t.from.world()).orElse(null);var last=atlas.find(t.to.world()).orElse(null);
        if(first==null||last==null)return null;
        var space=s.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(SectorAtlas.SPACE)));
        return new Track(space,BlockPos.containing(first.x(),first.y(),first.z()),
            BlockPos.containing(last.x(),last.y(),last.z()),3);
    }
    private static double ease(double f){f=Math.clamp(f,0,1);return f*f*(3-2*f);}
    private static Vec3 at(int stage,BlockPos a,BlockPos b,long start,long finish,double now){
        double f=finish<=start?1:Math.clamp((now-start)/(finish-start),0,1);
        var from=a.getCenter();var to=b.getCenter();
        if(stage!=0){
            double k=switch(stage){case 1->f/.22;case 2->(f-.78)/.22;default->(f-.22)/.56;};
            if(stage==3)return from.lerp(to,Math.clamp(k,0,1)).add(0,38*Math.sin(Math.PI*k),0);
            return from.lerp(to,ease(k));
        }
        double peak=Math.max(from.y,to.y)+Math.min(51,8+from.distanceTo(to)*.17);
        double h=from.y+(peak-from.y)*ease(f/.24)-(peak-to.y)*ease((f-.76)/.24);
        var line=from.lerp(to,ease((f-.13)/.74));
        return new Vec3(line.x,h,line.z);
    }
    Vec3 point(double partial){
        return at(entityData.get(MODE)/8,entityData.get(A),entityData.get(B),entityData.get(START),
            entityData.get(END),level().getGameTime()+partial);
    }
    Component detail(){
        return entityData.get(INFO).copy().append(" · "+Math.max(0,Math.ceilDiv(entityData.get(END)-level().getGameTime(),20))+" s");
    }
    boolean vessel(){return entityData.get(MODE)%8>=2;}
    boolean shuttle(){return entityData.get(MODE)%8==0;}
    float heading(){
        BlockPos a=entityData.get(A),b=entityData.get(B);
        return (float)(-Math.atan2(b.getX()-a.getX(),b.getZ()-a.getZ())*Mth.RAD_TO_DEG);
    }
}
