package plan.sencly;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registry/renderer compatibility only. Live freight never constructs an entity. */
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
        }else discard();
    }
    Vec3 point(double partial){
        var a=entityData.get(A);var b=entityData.get(B);
        var at=FreightNet.Arc.at(entityData.get(MODE)/8,a.getX()+.5,a.getY()+.5,a.getZ()+.5,
            b.getX()+.5,b.getY()+.5,b.getZ()+.5,entityData.get(START),entityData.get(END),level().getGameTime()+partial);
        return new Vec3(at.x(),at.y(),at.z());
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
