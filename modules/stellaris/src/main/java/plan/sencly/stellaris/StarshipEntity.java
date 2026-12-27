package plan.sencly.stellaris;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.registries.DeferredRegister;
import plan.sencly.Sencly;
import plan.sencly.research.Research;

/**
 * Pilotable transport with a persistent cargo hold.
 * Supports planetary VTOL/atmospheric flight, seamless climb past Y=380 into 3D star_space,
 * high-speed Pulse Drive between rendered 3D planets, physical asteroid belts, and atmospheric re-entry landing.
 */
public final class StarshipEntity extends Entity {
    // Short-lived, per-entity tickets only. No forced chunks or saved ticket state.
    private static final TicketType<Integer> APPROACH=TicketType.create("sencly_flight",Integer::compare,10);
    private static final double SEAT_Y = 1.22;
    private static final double SEAT_FORWARD = 0.32;
    public static final int MAX_FUEL = 10_000;
    public static final int DEFAULT_START_FUEL = 3_000;
    private final FlightRoute route=new FlightRoute(this);
    public static final ResourceKey<Level> STAR_SPACE_KEY =
        ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(StarspaceMath.STAR_SPACE_ID));

    static final DeferredRegister<EntityType<?>> ENTITIES =
        DeferredRegister.create(Registries.ENTITY_TYPE, "sencly_stellaris");

    public static final Supplier<EntityType<StarshipEntity>> TYPE = ENTITIES.register("starship",
        () -> EntityType.Builder.<StarshipEntity>of(StarshipEntity::new, MobCategory.MISC)
            .sized(5.2f, 2.35f)
            .clientTrackingRange(12)
            .updateInterval(1)
            .fireImmune()
            .build("sencly_stellaris:starship"));

    static void register(IEventBus bus) {
        ENTITIES.register(bus);
    }

    private static final EntityDataAccessor<Integer> DATA_FUEL =
        SynchedEntityData.defineId(StarshipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_PULSE =
        SynchedEntityData.defineId(StarshipEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_SPEED =
        SynchedEntityData.defineId(StarshipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_REENTRY =
        SynchedEntityData.defineId(StarshipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ROLL =
        SynchedEntityData.defineId(StarshipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_MODULES =
        SynchedEntityData.defineId(StarshipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_INTEGRITY =
        SynchedEntityData.defineId(StarshipEntity.class, EntityDataSerializers.INT);

    // Positive warp ticks count up to the jump, negative ticks count down the exit wake.
    // These transient effects and pending charges never enter a ship's saved cargo or NBT.
    private static final EntityDataAccessor<Integer> DATA_IGNITION =
        SynchedEntityData.defineId(StarshipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_WARP =
        SynchedEntityData.defineId(StarshipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_HEAT =
        SynchedEntityData.defineId(StarshipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_GRAVITY =
        SynchedEntityData.defineId(StarshipEntity.class, EntityDataSerializers.BOOLEAN);
    private StarspaceMath.Body warpTarget;
    private int warpCourse;
    private UUID warpPilot;
    private byte inputForward, inputStrafe, inputVertical;
    private boolean inputPulse;
    private int inputFreshTicks;
    private UUID inputPilot;
    private int transitionCooldown;
    private boolean transitioning;
    boolean isTransitioning() { return transitioning; }
    private int warnCooldown;
    private int laserCooldown;
    private int warpCooldown;
    private int anvilCost;
    final ShipHold hold=new ShipHold(this);
    private float targetYaw, targetPitch;
    // Remember last launch (X, Z) per planet dimension so re-entry returns above the player's own base/outpost!
    final Map<String, double[]> returnCoords = new LinkedHashMap<>();
    // Client interpolation for this server-controlled vehicle.
    private boolean pilotedFlight;
    private int lerpSteps;
    private double lerpX, lerpY, lerpZ;
    private double lerpYRot, lerpXRot;

    public StarshipEntity(EntityType<? extends StarshipEntity> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
    }

    public StarshipEntity(Level level, double x, double y, double z, float yaw, int fuel) {
        this(TYPE.get(), level);
        setPos(x, y, z);
        setYRot(yaw);
        this.yRotO = yaw;
        this.targetYaw = yaw;
        setFuel(fuel);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_FUEL, DEFAULT_START_FUEL);
        builder.define(DATA_PULSE, false);
        builder.define(DATA_SPEED, 0);
        builder.define(DATA_REENTRY, 0);
        builder.define(DATA_ROLL, 0);
        builder.define(DATA_MODULES, 0);
        builder.define(DATA_INTEGRITY, 100);
        builder.define(DATA_IGNITION, 0);
        builder.define(DATA_WARP, 0);
        builder.define(DATA_HEAT, 0);
        builder.define(DATA_GRAVITY, false);
    }

    void syncHoldState() {
        int bits = (hold.warpStabilizer ? 1 : 0) | (hold.pulseCannon ? 2 : 0) | (hold.capacity >= 128 ? 4 : 0);
        entityData.set(DATA_MODULES, bits);
        entityData.set(DATA_INTEGRITY, hold.integrity);
    }

    public int maxFuel() { return hold.warpStabilizer ? MAX_FUEL * 2 : MAX_FUEL; }
    public boolean hasWarpStabilizer() { return (entityData.get(DATA_MODULES) & 1) != 0; }
    public boolean hasPulseCannon() { return (entityData.get(DATA_MODULES) & 2) != 0; }
    public boolean hasHeavyHold() { return (entityData.get(DATA_MODULES) & 4) != 0; }
    public int clientMaxFuel() { return hasWarpStabilizer() ? MAX_FUEL * 2 : MAX_FUEL; }
    public int clientIntegrity() { return entityData.get(DATA_INTEGRITY); }
    public int clientMaxIntegrity() { return hasHeavyHold() ? 150 : 100; }
    public int getFuel() { return entityData.get(DATA_FUEL); }
    public void setFuel(int fuel) { entityData.set(DATA_FUEL, Mth.clamp(fuel, 0, maxFuel())); }
    public int ignitionTicks() { return entityData.get(DATA_IGNITION); }
    public int warpTicks() { return entityData.get(DATA_WARP); }
    public float entryHeat() { return Math.max(entityData.get(DATA_HEAT) / 100f, getReentryTicks() / 90f); }
    boolean gravityDrive() { return entityData.get(DATA_GRAVITY); }
    double pulseLimit() { return StarspaceMath.pulseSpeed(gravityDrive(), hasWarpStabilizer()); }
    public boolean isPulseActive() { return entityData.get(DATA_PULSE); }
    public float getDisplaySpeed() { return entityData.get(DATA_SPEED) / 100.0f; }
    public int getReentryTicks() { return entityData.get(DATA_REENTRY); }
    public float getRollDegrees() { return entityData.get(DATA_ROLL) / 10.0f; }
    public boolean isInStarSpace() { return level().dimension().equals(STAR_SPACE_KEY); }
    public boolean isFastOrReentering() {
        return warpTicks()!=0 || isPulseActive() || entryHeat()>0 || getDisplaySpeed()>6.5f;
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        boolean fast=isInStarSpace() && (isPulseActive() || getDisplaySpeed()>150);
        lerpSteps=StarspaceMath.interpolationSteps(distanceToSqr(x,y,z),steps,fast);
        if (lerpSteps==0) {
            setPos(x, y, z);
            setYRot(yRot);
            setXRot(xRot);
            return;
        }
        this.lerpX = x;
        this.lerpY = y;
        this.lerpZ = z;
        this.lerpYRot = yRot;
        this.lerpXRot = xRot;
    }

    void applyPilotInput(byte forward, byte strafe, byte vertical, boolean pulse, float yaw, float pitch) {
        if (!(getFirstPassenger() instanceof ServerPlayer pilot)) return;
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return;
        this.inputPilot = pilot.getUUID();
        this.inputForward = (byte) Mth.clamp(forward, -1, 1);
        this.inputStrafe = (byte) Mth.clamp(strafe, -1, 1);
        this.inputVertical = (byte) Mth.clamp(vertical, -1, 1);
        this.inputPulse = pulse;
        this.targetYaw = Mth.wrapDegrees(yaw);
        this.targetPitch = Mth.clamp(pitch, -80.0f, 80.0f);
        this.inputFreshTicks = 10;
    }

    private void clearPilotInput() {
        inputPilot = null;
        inputFreshTicks = 0;
        inputForward = 0;
        inputStrafe = 0;
        inputVertical = 0;
        inputPulse = false;
        targetYaw = getYRot();
        targetPitch = getXRot();
    }

    @Override
    protected void removePassenger(Entity passenger) {
        boolean wasPilot = passenger == getFirstPassenger();
        super.removePassenger(passenger);
        if (wasPilot) {
            pilotedFlight=false;
            clearPilotInput();
            if (!level().isClientSide) {
                resetDrive();
                entityData.set(DATA_HEAT, 0);
            }
        }
    }

    // During a pulse even an intermediate collision step can enter a section whose
    // blocks are loaded but whose entities have not started ticking. Keep a piloted
    // ship in the entity tracker like its rider. This does not hold any chunk tickets.
    @Override public boolean isAlwaysTicking() { return pilotedFlight; }

    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean canBeCollidedWith() { return true; }
    @Override public boolean isPushable() { return false; }

    /**
     * Flight is server-authoritative (pilot inputs arrive through StarshipNet.ControlInput, then tick() moves the ship).
     * If the local client were treated as the vehicle's controller, vanilla LocalPlayer would keep sending
     * ServerboundMoveVehiclePacket with its un-simulated interpolated position and snap the server ship back every tick,
     * which made the starship appear stuck. Return false so the vanilla vehicle snapshot path stays disabled.
     */
    @Override public boolean isControlledByLocalInstance() { return false; }

    @Override
    public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof LivingEntity living ? living : null;
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        // Safe flat-ground dismount search across all planetary dimensions AND physical star_space decks/asteroids.
        if (level() instanceof ServerLevel planet
                && getReentryTicks() == 0 && getDeltaMovement().horizontalDistanceSqr() <= 0.04 && Math.abs(getDeltaMovement().y) <= .05) {
            var hullFloor = getBoundingBox().move(0, -0.0625, 0);
            var low = BlockPos.containing(hullFloor.minX, hullFloor.minY, hullFloor.minZ);
            var high = BlockPos.containing(hullFloor.maxX, hullFloor.maxY, hullFloor.maxZ);
            if (planet.hasChunksAt(low, high) && !planet.getBlockCollisions(this,getBoundingBox()).iterator().hasNext()
                    && planet.getBlockCollisions(this, hullFloor).iterator().hasNext()) {
                var anchor = BlockPos.containing(getX(), getBoundingBox().minY + 1.0e-4, getZ());
                var standing = passenger.getDimensions(net.minecraft.world.entity.Pose.STANDING);
                int[] heights = {0,-1,1};
                // Start near the hull; consider only ordinary one-block changes in grade.
                for (int ring = 1; ring <= 6; ring++) {
                    for (int dy : heights) {
                        for (int dx = -ring; dx <= ring; dx++) for (int dz = -ring; dz <= ring; dz++) {
                            if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                            var feet = anchor.offset(dx, dy, dz);
                            var support = feet.below();
                            var exit = Vec3.atBottomCenterOf(feet);
                            var body = standing.makeBoundingBox(exit);
                            if (support.getY() < planet.getMinBuildHeight() || body.maxY >= planet.getMaxBuildHeight()
                                    || getBoundingBox().intersects(body) || !planet.getWorldBorder().isWithinBounds(body)) continue;
                            var min = BlockPos.containing(body.minX, body.minY, body.minZ);
                            var max = BlockPos.containing(body.maxX-1.0e-5, body.maxY-1.0e-5, body.maxZ-1.0e-5);
                            if (!planet.hasChunksAt(min.below(), max)) continue;
                            var ground = planet.getBlockState(support);
                            if (!ground.isFaceSturdy(planet,support,net.minecraft.core.Direction.UP) || !ground.getFluidState().isEmpty()
                                    || passenger.getType().isBlockDangerous(ground)) continue;
                            boolean dry = true;
                            for (var occupied : BlockPos.betweenClosed(min,max)) {
                                var state = planet.getBlockState(occupied);
                                if (!state.getFluidState().isEmpty() || passenger.getType().isBlockDangerous(state)) {
                                    dry = false;
                                    break;
                                }
                            }
                            if (dry && planet.noCollision(passenger,body)) return exit;
                        }
                    }
                }
            }
        }
        return super.getDismountLocationForPassenger(passenger);
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        float rad = (float) Math.toRadians(getYRot());
        float fx = -Mth.sin(rad) * (float) SEAT_FORWARD;
        float fz = Mth.cos(rad) * (float) SEAT_FORWARD;
        move.accept(passenger, getX() + fx, getY() + SEAT_Y, getZ() + fz);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved()) return true;
        if (source.getEntity() instanceof ServerPlayer sp && getPassengers().isEmpty() && sp.isShiftKeyDown()) {
            packIntoInventory(sp);
            return true;
        }
        return false;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (hasPassenger(player)) return InteractionResult.PASS;
        ItemStack stack = player.getItemInHand(hand);
        if (!level().isClientSide && player instanceof ServerPlayer sp) {
            if(!hold.claim(sp)){FlightChart.tell(sp,"other");return InteractionResult.FAIL;}
            if(hold.tool(sp,stack))return InteractionResult.CONSUME;
            if(FlightStores.refuel(this,sp,hand))return InteractionResult.CONSUME;
            if (sp.isShiftKeyDown() && stack.isEmpty() && getPassengers().isEmpty()) {
                packIntoInventory(sp);
                return InteractionResult.CONSUME;
            }
            if (getPassengers().isEmpty()) {
                if (sp.startRiding(this) && sp.getVehicle() == this) {
                    StarshipNet.syncPlayer(sp);
                    FlightChart.tell(sp,"boarding",FlightChart.key("chart"),FlightChart.key("pulse_drive"));
                }
                return InteractionResult.CONSUME;
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    void restoreAnvilData(ItemStack stack) {
        setCustomName(stack.get(DataComponents.CUSTOM_NAME));
        anvilCost = stack.getOrDefault(DataComponents.REPAIR_COST, 0);
    }

    void packIntoInventory(ServerPlayer sp) {
        if (isRemoved() || isVehicle()) return;
        if(!hold.claim(sp)){FlightChart.tell(sp,"other");return;}
        if(!hold.isEmpty()){FlightChart.tell(sp,"empty");return;}
        if (sp.isSpectator() || !sp.mayBuild() || !level().mayInteract(sp, blockPosition())) {
            FlightChart.tell(sp,"protected");
            return;
        }
        // A stowed starship is indivisible. Reserve a real slot rather than dropping
        // it out of an overflowing inventory (especially dangerous during EVA).
        var inventory = sp.getInventory();
        int freeSlot = inventory.getFreeSlot();
        if (freeSlot < 0) {
            FlightChart.tell(sp,"full");
            return;
        }
        ItemStack shipItem = StarshipItem.createPacked(getFuel(), encodedReturnCoords(), maxFuel());
        net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,shipItem,hold::save);
        if (hasCustomName()) shipItem.set(DataComponents.CUSTOM_NAME, getCustomName());
        if (anvilCost > 0) shipItem.set(DataComponents.REPAIR_COST, anvilCost);
        inventory.setItem(freeSlot, shipItem);
        inventory.setChanged();
        level().playSound(null, blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.8f, 1.1f);
        FlightChart.tell(sp,"stowed", getFuel()*100/maxFuel());
        discard();
    }

    @Override
    public void tick() {
        super.tick();
        // Enable only from an actual tick: a newly spawned ship must first enter
        // normal tracking, even if the pilot already boarded on a dimension change.
        pilotedFlight=isInStarSpace() && getFirstPassenger() instanceof Player;
        if (transitionCooldown > 0) transitionCooldown--;
        if (warnCooldown > 0) warnCooldown--;
        if (laserCooldown > 0) laserCooldown--;
        if (warpCooldown > 0) warpCooldown--;
        if (level().isClientSide) {
            if (lerpSteps > 0) {
                double nx = getX() + (lerpX - getX()) / lerpSteps;
                double ny = getY() + (lerpY - getY()) / lerpSteps;
                double nz = getZ() + (lerpZ - getZ()) / lerpSteps;
                double dYaw = Mth.wrapDegrees(lerpYRot - getYRot());
                setYRot((float) (getYRot() + dYaw / lerpSteps));
                setXRot((float) (getXRot() + (lerpXRot - getXRot()) / lerpSteps));
                lerpSteps--;
                setPos(nx, ny, nz);
            }
            tickClientParticles();
            return;
        }
        if (getReentryTicks() > 0) {
            entityData.set(DATA_REENTRY, getReentryTicks() - 1);
        }

        ServerPlayer pilot = getFirstPassenger() instanceof ServerPlayer sp ? sp : null;
        if(level() instanceof ServerLevel serverLevel)hold.surface(serverLevel,pilot);
        if(pilot!=null&&!hold.belongs(pilot)&&!isInStarSpace()&&onGround()){
            pilot.stopRiding();clearPilotInput();return;
        }
        if (pilot == null) {
            clearPilotInput();
            entityData.set(DATA_PULSE, false);
            entityData.set(DATA_ROLL, (int) (entityData.get(DATA_ROLL) * 0.8f));
            Vec3 vel = getDeltaMovement();
            if (!isInStarSpace()) {
                vel = new Vec3(vel.x * 0.78, Math.max(-0.35, vel.y - 0.04), vel.z * 0.78);
            } else {
                vel = vel.scale(0.88);
            }
            setDeltaMovement(vel);
            move(MoverType.SELF, vel);
            entityData.set(DATA_SPEED, (int) Math.round(vel.length() * 20.0 * 100.0));
            return;
        }

        if (inputFreshTicks > 0 && pilot.getUUID().equals(inputPilot)) {
            inputFreshTicks--;
        } else {
            // A vacant tick is not guaranteed between pilots; never transfer one
            // player's live thrust or steering target to the next seat occupant.
            clearPilotInput();
        }

        if (warpTarget != null) {
            chargeWarp(pilot, pilot.serverLevel());
            return;
        }
        // Smooth aerospace orientation following pilot mouse look
        float yawDiff = Mth.wrapDegrees(targetYaw - getYRot());
        setYRot(getYRot() + yawDiff * 0.32f);
        setXRot(Mth.lerp(0.32f, getXRot(), targetPitch));
        float nextRoll = StarspaceMath.bank(getRollDegrees(),yawDiff,inputStrafe);
        entityData.set(DATA_ROLL, Math.round(nextRoll * 10.0f));

        boolean inSpace = isInStarSpace();
        boolean hasFuel = getFuel() > 0 || pilot.isCreative();
        boolean waking = warpTicks()<0;
        if (waking) entityData.set(DATA_WARP, warpTicks()+1);
        boolean requested = inSpace && !waking && inputPulse && hasFuel && hold.integrity>=20;
        if (requested && ignitionTicks()==0)
            level().playSound(null, blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, .45f, .75f);
        int charge = requested ? Math.min(StarspaceMath.PULSE_TICKS, ignitionTicks()+1) : 0;
        boolean pulsing = requested && ignitionTicks()==StarspaceMath.PULSE_TICKS;
        entityData.set(DATA_IGNITION, charge);
        entityData.set(DATA_PULSE, pulsing);

        Vec3 look = Vec3.directionFromRotation(getXRot(), getYRot()).normalize();
        Vec3 right = new Vec3(-look.z, 0, look.x);
        if (right.lengthSqr() > 1e-4) right = right.normalize();

        Vec3 vel = getDeltaMovement();
        if (inSpace) {
            if(tickCount%100==0)FlightChart.updateInstruments(pilot);
            var bodies = StarshipNet.serverBodies(pilot.server);
            if (waking) vel = vel.scale(.86);
            else vel = spaceMotion(pilot, bodies, look, right, vel, hasFuel, pulsing);
            // The altitude envelope lies inside the dimension, including the seated pilot.
            double y = Math.clamp(getY()+vel.y, StarspaceMath.MIN_SPACE_Y, StarspaceMath.MAX_SPACE_Y);
            vel = new Vec3(vel.x, y-getY(), vel.z);
        } else {
            // Planetary VTOL & atmospheric flight: W/S drive along the horizon, Space/Ctrl control altitude.
            // (Using the 3D look vector here made W dive into the floor when the camera aimed slightly down.)
            float yawRad = (float) Math.toRadians(getYRot());
            Vec3 flatForward = new Vec3(-Mth.sin(yawRad), 0, Mth.cos(yawRad));
            Vec3 accel = Vec3.ZERO;
            if (hasFuel) {
                accel = accel.add(flatForward.scale(inputForward * 0.12));
                accel = accel.add(right.scale(inputStrafe * 0.10));
                accel = accel.add(0, inputVertical * 0.085, 0);
            } else {
                // Keep the low-thrust glide, and allow controlled loss of altitude without fuel.
                // The player's advertised descent key must remain usable after re-entry effects end.
                accel = accel.add(flatForward.scale(inputForward * 0.04));
                if (inputVertical < 0) accel = accel.add(0, -0.05, 0);
            }
            // Hover stabilization when airborne with no vertical input; gentle descent if grounded/descending
            double drag = onGround() && inputForward == 0 && inputVertical <= 0 ? 0.72 : 0.88;
            vel = vel.scale(drag).add(accel);
            if (!onGround() && inputVertical == 0 && inputForward == 0 && getReentryTicks() == 0) {
                vel = new Vec3(vel.x, vel.y * 0.80, vel.z); // VTOL hover lock
            }
            if (getReentryTicks() > 0) {
                double descent = -.34 - .85 * getReentryTicks()/90.0;
                vel = new Vec3(vel.x, Mth.lerp(.32,vel.y,descent+inputVertical*.14),vel.z);
            }
            if (vel.length() > StarspaceMath.PLANET_MAX_SPEED) {
                vel = vel.normalize().scale(StarspaceMath.PLANET_MAX_SPEED);
            }
            if (vel.y > 0.58) vel = new Vec3(vel.x, 0.58, vel.z);
            if (!pilot.isCreative() && accel.lengthSqr() > 1e-4 && tickCount % 12 == 0) {
                setFuel(getFuel() - 1);
            }
        }

        if(inSpace)vel=route.approachLimit(pilot,vel);
        Vec3 start = position();
        moveHull(pilot, vel, inSpace);
        var actual = position().subtract(start);
        if (inSpace) updateEntryHeat(StarshipNet.serverBodies(pilot.server), actual);
        fallDistance = 0.0f;
        pilot.fallDistance = 0.0f;
        entityData.set(DATA_SPEED, (int) Math.round(actual.length()*2000));

        // Dimension transitions & space interactions
        if (transitionCooldown == 0 && level() instanceof ServerLevel serverLevel) {
            if (!inSpace && getY() >= StarspaceMath.EXIT_ALTITUDE) {
                route.depart(serverLevel,pilot);
            } else if (inSpace) {
                route.spaceTick(serverLevel,pilot);
            }
        }
    }

    private Vec3 spaceMotion(ServerPlayer pilot, List<StarspaceMath.Body> bodies, Vec3 look, Vec3 right,
                              Vec3 vel, boolean hasFuel, boolean pulsing) {
        if (tickCount%20==0 || ignitionTicks()==1)
            entityData.set(DATA_GRAVITY, Research.isUnlocked(pilot,Stellaris.TECH_GRAVITY));
        double maximum = pulseLimit();
        if (pulsing) {
            var locked = StarspaceMath.targetUnderReticle(StarspaceMath.visible(bodies, StarspaceMath.systemOf(getX())),
                getX(),getY(),getZ(),look.x,look.y,look.z,11);
            if (locked.isPresent() && (locked.get().landable() || locked.get().gasGiant())) {
                var b = locked.get();
                var aim = new Vec3(b.x()-getX(),b.y()-getY(),b.z()-getZ()).normalize();
                look = look.lerp(aim,.18).normalize();
            }
            double free = StarspaceMath.clearance(bodies,getX(),getY(),getZ());
            double cap = StarspaceMath.gravityWellCap(free,maximum);
            vel = vel.lerp(look.scale(maximum),StarspaceMath.pulseThrust(gravityDrive()));
            if (vel.lengthSqr()>cap*cap) vel=vel.normalize().scale(cap);
            if (!pilot.isCreative() && tickCount%(hold.warpStabilizer?7:4)==0) setFuel(getFuel()-2);
        } else {
            Vec3 accel = Vec3.ZERO;
            if (hasFuel || inputForward <= 0)
                accel = look.scale(inputForward*.16).add(right.scale(inputStrafe*.14)).add(0,inputVertical*.14,0);
            // Bleed off residual pulse speed instead of clipping to cruise speed in a single tick.
            double cap = Math.max(StarspaceMath.CRUISE_MAX_SPEED,vel.length()*.86);
            vel=vel.scale(.94).add(accel);
            if (vel.lengthSqr()>cap*cap) vel=vel.normalize().scale(cap);
            if (!pilot.isCreative() && accel.lengthSqr()>1e-4 && tickCount%16==0) setFuel(getFuel()-1);
        }
        // Braking is independent of the reticle. Looking around during approach must not turn it off.
        for (var b : bodies) {
            double gap=b.distanceTo(getX(),getY(),getZ())-b.atmoRadius();
            if (gap>=StarspaceMath.APPROACH_RANGE) continue;
            Vec3 axis = new Vec3(b.x()-getX(),b.y()-getY(),b.z()-getZ()).normalize();
            if (b.gasGiant()) gap+=b.atmoRadius()-b.radius()-12;
            vel=vel.subtract(axis.scale(StarspaceMath.braking(gap,vel.dot(axis),maximum)));
        }
        return vel;
    }

    private void updateEntryHeat(List<StarspaceMath.Body> bodies, Vec3 motion) {
        int heat=0;
        for (var body:bodies) {
            if (!body.landable()) continue;
            double d=body.distanceTo(getX(),getY(),getZ());
            double free=d-body.atmoRadius();
            if (free>=StarspaceMath.FRICTION_SHELL) continue;
            // The launch tangent is also inside this shell, but its radial velocity is outward.
            if (motion.dot(new Vec3(body.x()-getX(),body.y()-getY(),body.z()-getZ())) <= .01*d) continue;
            heat = Math.clamp(Math.round(100*(1-free/StarspaceMath.FRICTION_SHELL)),1,100);
            break;
        }
        entityData.set(DATA_HEAT, heat);
    }

    private void moveHull(ServerPlayer pilot, Vec3 vel, boolean inSpace) {
        var world = pilot.serverLevel();
        if (inSpace && vel.lengthSqr()>.001) {
            var path = getBoundingBox().expandTowards(vel);
            var chunks = world.getChunkSource();
            // More than a half-chunk per tick can outrun the moving player ticket. Give the
            // server four ticks of lead time and let a changed course expire automatically.
            if (vel.horizontalDistanceSqr()>64) {
                var ahead=BlockPos.containing(position().add(vel.scale(4)));
                if (world.getWorldBorder().isWithinBounds(ahead))
                    chunks.addRegionTicket(APPROACH,new ChunkPos(ahead),3,getId());
            }
            // Collision queries skip absent chunks. Verify the actual sweep even after a sharp turn.
            for(int x=Mth.floor(path.minX)>>4;x<=Mth.floor(path.maxX)>>4;x++)
                for(int z=Mth.floor(path.minZ)>>4;z<=Mth.floor(path.maxZ)>>4;z++)
                    if(chunks.getChunkNow(x,z)==null) world.getChunk(x,z);
        }
        int steps = inSpace ? Math.max(1,(int)Math.ceil(vel.length()/3.0)) : 1;
        var step = vel.scale(1.0/steps);
        setDeltaMovement(vel);
        for(int i=0;i<steps;i++){
            if (inSpace && world.getBlockCollisions(pilot,pilot.getBoundingBox().expandTowards(step)).iterator().hasNext()) {
                setDeltaMovement(Vec3.ZERO);
                break;
            }
            move(MoverType.SELF,step);
            if (horizontalCollision||verticalCollision) {
                if (horizontalCollision&&vel.horizontalDistanceSqr()>.94) hold.impact(pilot,inSpace?12:6);
                if (verticalCollision&&vel.y<-.89) hold.impact(pilot,5);
                break;
            }
            if (steps>1) positionRider(pilot,Entity::setPos);
        }
        positionRider(pilot,Entity::setPos);
        world.getChunkSource().move(pilot);
    }

    // A lit chunk may enter the send queue after both the hull tick and the watch event.
    // In 1.21.1 TrackedEntity calls this hook immediately before its isChunkTracked check,
    // including checks triggered by player look packets between ticks. Leave vanilla's
    // permission and view-distance checks intact and prioritise only the seated pilot.
    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        if (!super.broadcastToPlayer(player)) return false;
        if (getFirstPassenger() == player && player.level() == level() && isInStarSpace()
                && player.connection != null && player.server.isSameThread()) {
            syncSeatChunk(player);
        }
        return true;
    }

    /**
     * ChunkMap removes even a mounted pilot's ship if its chunk is still pending when
     * tracking is updated. Prioritise only that one already watched, send-ready chunk.
     * No extra view distance, new chunk request or change to other players' queues.
     */
    private void syncSeatChunk(ServerPlayer pilot) {
        ChunkPos pos=chunkPosition();
        var sender=pilot.connection.chunkSender;
        if (!sender.isPending(pos.toLong()) || !pilot.getChunkTrackingView().contains(pos.x,pos.z)) return;
        var world=pilot.serverLevel();
        var chunk=world.getChunkSource().chunkMap.getChunkToSend(pos.toLong());
        if (chunk==null) return;
        var data=new ClientboundLevelChunkWithLightPacket(chunk,world.getLightEngine(),null,null);
        var packet=chunk.getAuxLightManager(pos).sendLightDataTo(data);
        // For a pending entry dropChunk only dequeues it. Never call it for a sent
        // chunk, where it would instead unload the terrain on the client.
        if (!sender.isPending(pos.toLong())) return;
        sender.dropChunk(pilot,pos);
        pilot.connection.send(packet);
        EventHooks.fireChunkSent(pilot,chunk,world);
    }

    boolean recoverHome(ServerPlayer pilot){return route.recover(pilot);}

    /** The beam only extracts valid asteroid material with a clear, protected path. */
    public boolean fireMiningLaser(ServerPlayer pilot) {
        if (!(level() instanceof ServerLevel sl) || laserCooldown > 0 || warpTarget!=null) return false;
        if (!isInStarSpace() && !hold.pulseCannon) return false;
        int cost = hold.warpStabilizer ? 2 : 4;
        if (!pilot.isCreative() && getFuel() < cost) {
            if (warnCooldown == 0) {
                warnCooldown = 40;
                FlightChart.tell(pilot,"laser_low");
            }
            return false;
        }
        laserCooldown = hold.pulseCannon ? 2 : 4;
        if (!pilot.isCreative()) setFuel(getFuel() - cost);

        Vec3 look = Vec3.directionFromRotation(pilot.getXRot(), pilot.getYRot()).normalize();
        Vec3 start = position().add(0, 1.15, 0).add(look.scale(2.2));
        double range = hold.pulseCannon ? 64.0 : 44.0;
        Vec3 end = start.add(look.scale(range));
        BlockHitResult hit = sl.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, this));
        Vec3 stop = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : end;

        // Upgraded Pulse Cannon also engages hostile mobs along the beam!
        if (hold.pulseCannon) {
            var box = new net.minecraft.world.phys.AABB(start, stop).inflate(1.6);
            for (var mob : sl.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, box)) {
                if (!mob.isAlive()) continue;
                Vec3 toMob = mob.position().add(0, mob.getBbHeight() * 0.5, 0).subtract(start);
                double proj = toMob.dot(look);
                if (proj > 0 && proj <= range && toMob.subtract(look.scale(proj)).lengthSqr() <= 3.0) {
                    mob.hurt(sl.damageSources().playerAttack(pilot), 16.0f);
                    sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, mob.getX(), mob.getY() + 0.8, mob.getZ(), 8, 0.3, 0.3, 0.3, 0.05);
                }
            }
        }

        double dist = start.distanceTo(stop);
        int steps = Math.max(4, Math.min(36, (int) (dist / 1.2)));
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            sl.sendParticles(ParticleTypes.END_ROD,
                Mth.lerp(t, start.x, stop.x), Mth.lerp(t, start.y, stop.y), Mth.lerp(t, start.z, stop.z),
                1, 0.02, 0.02, 0.02, 0.0);
        }
        sl.playSound(null, blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.35f, 1.85f);

        // In planetary atmosphere, Pulse Cannon engages hostile mobs without griefing terrain/bases.
        if (!isInStarSpace()) return true;
        if (hit.getType() != HitResult.Type.BLOCK) return false;
        BlockPos pos = hit.getBlockPos();
        if (!sl.mayInteract(pilot, pos)) return false;
        BlockState state = sl.getBlockState(pos);
        if (state.isAir() || state.hasBlockEntity()) return false;
        float hardness = state.getDestroySpeed(sl, pos);
        if (hardness < 0.0f || hardness > 50.0f) return false;
        // Respect the same cancellation path as ordinary mining (claims, game mode and other server rules).
        if (net.neoforged.neoforge.common.CommonHooks.fireBlockBreak(sl, pilot.gameMode.getGameModeForPlayer(), pilot, pos, state)
                .isCanceled()) return false;
        if (!sl.getBlockState(pos).equals(state)) return false;

        var drops = new java.util.ArrayList<>(Block.getDrops(state, sl, pos, null, pilot, new ItemStack(Items.NETHERITE_PICKAXE)));
        // Reserve inventory space before breaking any asteroid.
        var inventory = pilot.getInventory();
        var previous = inventory.items.stream().map(ItemStack::copy).toList();
        var cargo = stageLaserCargo(inventory, previous, drops);
        if (cargo == null) {
            if (warnCooldown == 0) {
                warnCooldown = 40;
                FlightChart.tell(pilot,"no_room");
            }
            return false;
        }
        if (!sl.destroyBlock(pos, false, pilot)) return false;
        for (int slot = 0; slot < cargo.size(); slot++) {
            ItemStack stack = cargo.get(slot);
            if (!ItemStack.matches(previous.get(slot), stack)) inventory.setItem(slot, stack);
        }
        inventory.setChanged();
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
            10, 0.3, 0.3, 0.3, 0.06);
        sl.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 0.65f, 1.35f);
        return true;
    }

    private static List<ItemStack> stageLaserCargo(net.minecraft.world.entity.player.Inventory inventory,
                                                   List<ItemStack> before, List<ItemStack> drops) {
        var simulated = new java.util.ArrayList<ItemStack>(before.size());
        for (var slot : before) simulated.add(slot.copy());
        for (ItemStack drop : drops) {
            int remaining = drop.getCount();
            if (drop.isEmpty()) continue;
            int limit = inventory.getMaxStackSize(drop);
            for (int i = 0; i < simulated.size() && remaining > 0; i++) {
                ItemStack existing = simulated.get(i);
                if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, drop)) continue;
                int accepted = Math.min(remaining, Math.max(0, limit - existing.getCount()));
                existing.grow(accepted);
                remaining -= accepted;
            }
            for (int i = 0; i < simulated.size() && remaining > 0; i++) {
                if (!simulated.get(i).isEmpty()) continue;
                int accepted = Math.min(remaining, limit);
                simulated.set(i, drop.copyWithCount(accepted));
                remaining -= accepted;
            }
            if (remaining > 0) return null;
        }
        return simulated;
    }

    /** Press once to lock and charge. A second press cancels before the debit. */
    public boolean hyperdriveWarp(ServerPlayer pilot) {
        if (!(level() instanceof ServerLevel sl) || !isInStarSpace() || warpCooldown > 0
                || getFirstPassenger()!=pilot) return false;
        if (warpTarget!=null) {
            resetDrive();
            FlightChart.tell(pilot,"warp_cancel");
            return false;
        }
        if (!pilot.isCreative() && !Research.isUnlocked(pilot, Stellaris.TECH_GRAVITY)) {
            FlightChart.tell(pilot,"warp_locked");
            return false;
        }
        Vec3 look = Vec3.directionFromRotation(pilot.getXRot(), pilot.getYRot()).normalize();
        var bodies = StarshipNet.serverBodies(pilot.server);
        if (bodies.isEmpty()) {
            route.warn(pilot,"invalid");
            return false;
        }
        int curSys = StarspaceMath.systemOf(getX());
        var targetOpt = StarspaceMath.targetUnderReticle(
            StarspaceMath.visible(bodies, curSys), getX(), getY(), getZ(), look.x, look.y, look.z, 16.0);
        var atlas=plan.sencly.WorldAtlas.get(pilot.server);
        if(atlas!=null&&pilot.getPersistentData().contains("SenclyCourse")){
            var selected=atlas.find(plan.sencly.SectorAtlas.dimension(FlightChart.target(pilot,atlas)));
            if(selected.isPresent()&&selected.get().system()!=curSys)
                targetOpt=StarspaceMath.findByDimension(bodies,selected.get().dimension());
        }
        if (targetOpt.isEmpty() || !targetOpt.get().landable()) {
            FlightChart.tell(pilot,"choose");
            return false;
        }
        return warpToTarget(pilot, sl, targetOpt.get());
    }

    private void resetDrive() {
        warpTarget=null;
        warpPilot=null;
        entityData.set(DATA_WARP,0);
        entityData.set(DATA_IGNITION,0);
        entityData.set(DATA_PULSE,false);
    }

    private boolean warpReady(ServerPlayer pilot, StarspaceMath.Body target) {
        if (!isInStarSpace() || getFirstPassenger()!=pilot || !target.landable()) return false;
        if (!pilot.isCreative()) {
            if (!Research.isUnlocked(pilot,Stellaris.TECH_GRAVITY)) {
                FlightChart.tell(pilot,"warp_locked");
                return false;
            }
            if (getFuel()<1) {
                FlightChart.tell(pilot,"low_tank",1);
                return false;
            }
            if (findWarper(pilot).isEmpty()) {
                FlightChart.tell(pilot,"need_warper");
                return false;
            }
        }
        var key=ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(target.dimensionId()));
        if (pilot.server.getLevel(key)==null || !StarshipNet.serverBodies(pilot.server).contains(target)) {
            FlightChart.tell(pilot,"unavailable");
            return false;
        }
        return true;
    }

    boolean warpToTarget(ServerPlayer pilot, ServerLevel sl, StarspaceMath.Body target) {
        if (warpTarget!=null || warpCooldown>0 || sl!=level() || !warpReady(pilot,target)) return false;
        if (target.distanceTo(getX(),getY(),getZ())<=target.atmoRadius()+StarspaceMath.WARP_CLEARANCE) {
            FlightChart.tell(pilot,"warp_near",target.label());
            return false;
        }
        resetDrive();
        entityData.set(DATA_HEAT,0);
        warpPilot=pilot.getUUID();
        warpCourse=pilot.getPersistentData().getInt("SenclyCourse");
        warpTarget=target;
        setDeltaMovement(Vec3.ZERO);
        entityData.set(DATA_SPEED,0);
        sl.playSound(null,blockPosition(),SoundEvents.RESPAWN_ANCHOR_CHARGE,SoundSource.PLAYERS,.72f,.55f);
        return true;
    }

    /** Freeze the destination, never reserve cargo. Revalidate the seat, route and exit before debiting. */
    private void chargeWarp(ServerPlayer pilot, ServerLevel sl) {
        if (!pilot.getUUID().equals(warpPilot) || pilot.getPersistentData().getInt("SenclyCourse")!=warpCourse) {
            resetDrive();
            FlightChart.tell(pilot,"warp_cancel");
            return;
        }
        var target=warpTarget;
        if (!warpReady(pilot,target)) {
            resetDrive();
            return;
        }
        var fromTarget = position().subtract(target.x(),target.y(),target.z()).normalize();
        int ticks=warpTicks()+1;
        float face=(float)Math.toDegrees(Math.atan2(fromTarget.x,-fromTarget.z));
        float pitch=(float)Math.toDegrees(Math.asin(fromTarget.y));
        setYRot(getYRot()+Mth.wrapDegrees(face-getYRot())*.28f);
        setXRot(Mth.lerp(.28f,getXRot(),pitch));
        entityData.set(DATA_ROLL,0);
        positionRider(pilot,Entity::setPos);
        if (ticks < StarspaceMath.WARP_TICKS) {
            if (ticks==StarspaceMath.WARP_TICKS-6) {
                var approach=new Vec3(target.x(),target.y(),target.z()).add(
                    fromTarget.scale(target.atmoRadius()+StarspaceMath.WARP_CLEARANCE));
                var point=BlockPos.containing(approach);
                if (sl.getWorldBorder().isWithinBounds(point))
                    sl.getChunkSource().addRegionTicket(APPROACH,new ChunkPos(point),3,getId());
            }
            entityData.set(DATA_WARP,ticks);
            return;
        }
        resetDrive();
        double arriveDist=target.atmoRadius()+StarspaceMath.WARP_CLEARANCE;
        var exit = new Vec3(target.x(),target.y(),target.z()).add(fromTarget.scale(arriveDist));
        if (exit.y<StarspaceMath.MIN_SPACE_Y || exit.y>StarspaceMath.MAX_SPACE_Y ||
                !canWarpArrive(sl,exit,pilot)) {
            FlightChart.tell(pilot,"warp_blocked");
            return;
        }
        if (!pilot.isCreative() && !consumeWarper(pilot)) {
            FlightChart.tell(pilot,"need_warper");
            return;
        }
        sl.sendParticles(ParticleTypes.REVERSE_PORTAL,getX(),getY()+.8,getZ(),36,1.4,.9,1.4,.22);
        setPos(exit.x,exit.y,exit.z);
        setDeltaMovement(fromTarget.scale(-2.4));
        setYRot(face);setXRot(pitch);
        clearPilotInput();
        entityData.set(DATA_WARP,-StarspaceMath.WAKE_TICKS);
        positionRider(pilot,Entity::setPos);
        sl.getChunkSource().move(pilot);
        hasImpulse=true;
        pilot.connection.send(new net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket(this));
        pilot.connection.teleport(pilot.getX(),pilot.getY(),pilot.getZ(),face,pitch);
        StarshipNet.syncPlayer(pilot);
        warpCooldown=60;
        int slot=plan.sencly.SectorAtlas.slot(target.dimensionId());
        if (slot>=0) FlightChart.active(pilot,slot);
        sl.sendParticles(ParticleTypes.END_ROD,exit.x,exit.y+.8,exit.z,32,1.4,1,1.4,.12);
        sl.playSound(null,blockPosition(),SoundEvents.WARDEN_SONIC_BOOM,SoundSource.PLAYERS,.45f,1.25f);
        FlightChart.tell(pilot,"warped",target.label(),Math.round(arriveDist));
    }

    private boolean canWarpArrive(ServerLevel space, Vec3 dest, ServerPlayer pilot) {
        if (!hasArrivalClearance(space, dest, 0)) return false;
        // Only the pilot's footprint needs headroom; leave overhead space beside the seat usable.
        var seated = pilot.getDimensions(pilot.getPose()).makeBoundingBox(dest.add(0, SEAT_Y, 0));
        return !space.getBlockCollisions(pilot, seated).iterator().hasNext();
    }

    private boolean hasArrivalClearance(ServerLevel space, Vec3 dest, double headroom) {
        var hull = getBoundingBox().move(dest.subtract(position())).expandTowards(0, headroom, 0);
        // Upper-atmosphere re-entry legitimately arrives above maxBuildHeight (e.g. Y=335); only guard void floor.
        if (hull.minY < space.getMinBuildHeight()) return false;
        var border = space.getWorldBorder();
        if (hull.minX < border.getMinX() || hull.maxX > border.getMaxX()
                || hull.minZ < border.getMinZ() || hull.maxZ > border.getMaxZ()) return false;
        // Collision queries treat absent chunks as empty. Load the (at most four)
        // footprint chunks so saved stations and asteroid rock cannot be skipped.
        for (int x = Mth.floor(hull.minX) >> 4; x <= (Mth.floor(hull.maxX) >> 4); x++) {
            for (int z = Mth.floor(hull.minZ) >> 4; z <= (Mth.floor(hull.maxZ) >> 4); z++) {
                space.getChunk(x, z);
            }
        }
        return !space.getBlockCollisions(this, hull).iterator().hasNext()
            && space.getEntitiesOfClass(StarshipEntity.class, hull).stream().noneMatch(ship -> ship != this);
    }

    private static ItemStack findWarper(ServerPlayer pilot) {
        var warper = Sencly.WARPER.get();
        // Keep the existing inventory order; use the offhand only as a fallback.
        for (ItemStack stack : pilot.getInventory().items) {
            if (!stack.isEmpty() && stack.is(warper)) return stack;
        }
        ItemStack offhand = pilot.getOffhandItem();
        return offhand.is(warper) ? offhand : ItemStack.EMPTY;
    }

    private static boolean consumeWarper(ServerPlayer pilot) {
        ItemStack stack = findWarper(pilot);
        if (stack.isEmpty()) return false;
        stack.shrink(1);
        pilot.getInventory().setChanged();
        return true;
    }

    static final List<Vec3> TRANSIT_ARRIVAL_OFFSETS = List.of(Vec3.ZERO,
        new Vec3(0, 4, 0), new Vec3(4, 0, 0), new Vec3(-4, 0, 0),
        new Vec3(0, 0, 4), new Vec3(0, 0, -4), new Vec3(0, -4, 0));

    boolean clearDescent(ServerLevel dest,LandingSurvey.Site site){
        var foot=new Vec3(site.x()+.5,site.y(),site.z()+.5);
        var hull=getBoundingBox().move(foot.subtract(position()));
        var column=hull.expandTowards(0,StarspaceMath.REENTRY_ALTITUDE-site.y()+.85,0);
        return dest.getEntitiesOfClass(StarshipEntity.class,column).isEmpty()
            &&!dest.getBlockCollisions(this,column).iterator().hasNext();
    }
    private Vec3 safeTransitArrival(ServerLevel dest, Vec3 intended) {
        // A lateral fallback would bypass the verified landing footprint.
        if(!dest.dimension().equals(STAR_SPACE_KEY))
            return hasArrivalClearance(dest,intended,.85)?intended:null;
        for (Vec3 offset : TRANSIT_ARRIVAL_OFFSETS) {
            Vec3 candidate = intended.add(offset);
            // The seated pilot's head extends above the hull's collision shape.
            if (hasArrivalClearance(dest, candidate, 0.85)) return candidate;
        }
        return null;
    }

    boolean transferWithPilot(ServerPlayer pilot, ServerLevel dest, Vec3 pos, float yaw, float pitch,
                                   int fuel, int reentryTicks) {
        transitionCooldown = 65;
        StarshipEntity nextShip = new StarshipEntity(dest, pos.x, pos.y, pos.z, yaw, 0);
        Vec3 arrival = nextShip.safeTransitArrival(dest, pos);
        if (arrival == null) {
            FlightChart.tell(pilot,"clearance");
            return false;
        }
        nextShip.setPos(arrival.x, arrival.y, arrival.z);
        nextShip.returnCoords.putAll(returnCoords);
        hold.duplicateTo(nextShip.hold);
        nextShip.setFuel(fuel);
        nextShip.setCustomName(getCustomName());
        nextShip.anvilCost = anvilCost;
        nextShip.setXRot(pitch);
        nextShip.targetYaw = yaw;
        nextShip.targetPitch = pitch;
        nextShip.transitionCooldown = 65;
        nextShip.entityData.set(DATA_REENTRY, reentryTicks);
        // Preserve momentum through the airlock without drifting off the verified 9x9 landing column.
        nextShip.setDeltaMovement(reentryTicks > 0 ? new Vec3(0,-1.2,0)
            : Vec3.directionFromRotation(pitch,yaw).scale(1.35).add(0,.28,0));
        if (!dest.addFreshEntity(nextShip)) {
            FlightChart.tell(pilot,"transfer_fail");
            return false;
        }
        boolean committed = false;
        transitioning = true;
        var source = pilot.serverLevel();
        try {
            pilot.stopRiding();
            if (pilot.getVehicle() != null) {
                FlightChart.tell(pilot,"cockpit_lock");
                return false;
            }
            Entity moved = pilot.changeDimension(new DimensionTransition(dest, arrival, Vec3.ZERO, yaw, pitch, DimensionTransition.DO_NOTHING));
            if (moved instanceof ServerPlayer newPilot && newPilot.serverLevel() == dest
                    && newPilot.startRiding(nextShip, true) && newPilot.getVehicle() == nextShip) {
                committed = true;
                nextShip.hold.transferred(source,newPilot);
                discard();
                StarshipNet.syncPlayer(newPilot);
                dest.playSound(null, BlockPos.containing(arrival), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.9f, 0.6f);
            } else {
                if (pilot.serverLevel() != source) {
                    pilot.teleportTo(source, getX(), getY(), getZ(), getYRot(), getXRot());
                }
                if (pilot.serverLevel() == source && pilot.getVehicle() != this) pilot.startRiding(this, true);
                FlightChart.tell(pilot,"transfer_fail");
            }
        } finally {
            transitioning = false;
            if (!committed) nextShip.discard();
        }
        return committed;
    }

    public static void ensureObservationDeck(ServerLevel world){SpaceSites.ensureObservationDeck(world,0);}

    private void tickClientParticles() {
        if (getPassengers().isEmpty()) return;
        Vec3 look = Vec3.directionFromRotation(getXRot(), getYRot()).normalize();
        // Emit behind the interpolated view as well as behind the server position.
        Vec3 nozzle=isInStarSpace() && isPulseActive() ? new Vec3(xo,yo,zo) : position();
        Vec3 back = nozzle.subtract(look.scale(2.0)).add(0, 0.55, 0);
        if (isPulseActive()) {
            for (int i = 0; i < 4; i++) {
                level().addParticle(ParticleTypes.SOUL_FIRE_FLAME,
                    back.x + (random.nextDouble() - 0.5) * 0.7,
                    back.y + (random.nextDouble() - 0.5) * 0.4,
                    back.z + (random.nextDouble() - 0.5) * 0.7,
                    -look.x * 0.6, -look.y * 0.6, -look.z * 0.6);
            }
        } else if (getDisplaySpeed() > 3.0f) {
            level().addParticle(ParticleTypes.ELECTRIC_SPARK,
                back.x + (random.nextDouble() - 0.5) * 0.5, back.y, back.z + (random.nextDouble() - 0.5) * 0.5,
                -look.x * 0.25, -look.y * 0.25, -look.z * 0.25);
        }
        if (entryHeat() > 0) {
            Vec3 nose = position().add(look.scale(3.8)).add(0, 1.2, 0);
            Vec3 wing = Vec3.directionFromRotation(0,getYRot()+90);
            for (int i = 0; i < 1 + 5*entryHeat(); i++) {
                double offset=(1.75+.9*random.nextDouble())*(random.nextBoolean()?1:-1);
                level().addParticle(i%4==0 ? ParticleTypes.FLAME : ParticleTypes.SMALL_FLAME,
                    nose.x + wing.x*offset,
                    nose.y + (random.nextDouble() - 0.5) * 0.6,
                    nose.z + wing.z*offset,
                    -look.x*.56, .12-look.y*.56, -look.z*.56);
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        hold.load(tag);
        if (tag.contains("Fuel")) setFuel(tag.getInt("Fuel"));
        anvilCost = Math.max(0, tag.getInt("AnvilCost"));
        transitionCooldown = tag.getInt("Cooldown");
        entityData.set(DATA_REENTRY, tag.getInt("Reentry"));
        restoreReturnCoords(tag.getCompound("ReturnCoords"));
    }

    void restoreReturnCoords(CompoundTag rc) {
        returnCoords.clear();
            for (String key : rc.getAllKeys()) {
                CompoundTag p = rc.getCompound(key);
                double x = p.getDouble("X"), z = p.getDouble("Z");
                if (ResourceLocation.tryParse(key) != null && p.contains("X") && p.contains("Z")
                        && Double.isFinite(x) && Double.isFinite(z)) returnCoords.put(key, new double[]{x, z});
            }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        hold.save(tag);
        tag.putInt("Fuel", getFuel());
        if (anvilCost > 0) tag.putInt("AnvilCost", anvilCost);
        tag.putInt("Cooldown", transitionCooldown);
        tag.putInt("Reentry", getReentryTicks());
        if (!returnCoords.isEmpty()) tag.put("ReturnCoords", encodedReturnCoords());
    }

    CompoundTag encodedReturnCoords() {
            CompoundTag rc = new CompoundTag();
            returnCoords.forEach((k, v) -> {
                CompoundTag p = new CompoundTag();
                p.putDouble("X", v[0]);
                p.putDouble("Z", v[1]);
                rc.put(k, p);
            });
            return rc;
    }

}
