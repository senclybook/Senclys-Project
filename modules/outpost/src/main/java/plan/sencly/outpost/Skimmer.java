package plan.sencly.outpost;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Low skimmers follow the ground, so terrain and barriers still matter. Never spawned naturally or saved. */
public final class Skimmer extends Monster {
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(Registries.ENTITY_TYPE,"sencly_outpost");
    static final Supplier<EntityType<Skimmer>> TYPE=TYPES.register("skimmer",()->EntityType.Builder
        .of(Skimmer::new,MobCategory.MONSTER).sized(.94f,1.4f).eyeHeight(.8f)
        .noSave().noSummon().clientTrackingRange(6).updateInterval(2).build("sencly_outpost:skimmer"));
    static final int PATROL=RaidForecast.PATROL, RUNNER=RaidForecast.RUNNER, GUARD=RaidForecast.GUARD,
        LEADER=RaidForecast.LEADER, BREAKER=RaidForecast.BREAKER, OVERLORD=RaidForecast.OVERLORD;
    private static final EntityDataAccessor<Integer> MODEL=SynchedEntityData.defineId(Skimmer.class,EntityDataSerializers.INT);

    private Skimmer(EntityType<? extends Skimmer> type,Level level) { super(type,level); }

    static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener((EntityAttributeCreationEvent e)->e.put(TYPE.get(),Monster.createMonsterAttributes().build()));
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(MODEL,PATROL);
    }
    void model(int index) { entityData.set(MODEL,index); }
    public int model() { return entityData.get(MODEL); }
    @Override protected boolean shouldDropLoot() { return false; }
    @Override protected SoundEvent getHurtSound(DamageSource hit) { return SoundEvents.IRON_GOLEM_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.CHAIN_BREAK; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
}
