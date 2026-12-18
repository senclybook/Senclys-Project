package plan.sencly.stellaris;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import plan.sencly.Sencly;
import plan.sencly.TieredPower;
import plan.sencly.research.Research;

/**
 * Free-flight No Man's Sky-style 3D Starship entity.
 * Supports planetary VTOL/atmospheric flight, seamless climb past Y=380 into 3D star_space,
 * high-speed Pulse Drive between rendered 3D planets, physical asteroid belts, and atmospheric re-entry landing.
 */
public final class StarshipEntity extends Entity {
    private static final double SEAT_Y = 1.22;
    private static final double SEAT_FORWARD = 0.32;
    public static final int MAX_FUEL = 10_000;
    public static final int DEFAULT_START_FUEL = 3_000;
    private static final int FE_PER_FUEL_UNIT = 50; // Full 200,000 FE cell gives the existing 4,000 fuel.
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
    private float targetYaw, targetPitch;
    // Remember last launch (X, Z) per planet dimension so re-entry returns above the player's own base/outpost!
    private final Map<String, double[]> returnCoords = new LinkedHashMap<>();
    // Client-side smooth interpolation state (60-144 FPS butter-smooth flight!)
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
    }

    public int getFuel() { return entityData.get(DATA_FUEL); }
    public void setFuel(int fuel) { entityData.set(DATA_FUEL, Mth.clamp(fuel, 0, MAX_FUEL)); }
    public boolean isPulseActive() { return entityData.get(DATA_PULSE); }
    public float getDisplaySpeed() { return entityData.get(DATA_SPEED) / 100.0f; }
    public int getReentryTicks() { return entityData.get(DATA_REENTRY); }
    public float getRollDegrees() { return entityData.get(DATA_ROLL) / 10.0f; }
    public boolean isInStarSpace() { return level().dimension().equals(STAR_SPACE_KEY); }
    public boolean isFastOrReentering() {
        return isPulseActive() || getReentryTicks() > 0 || getDisplaySpeed() > 6.5f;
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        this.lerpX = x;
        this.lerpY = y;
        this.lerpZ = z;
        this.lerpYRot = yRot;
        this.lerpXRot = xRot;
        this.lerpSteps = Math.max(1, Math.min(steps, 3));
    }

    void applyPilotInput(byte forward, byte strafe, byte vertical, boolean pulse, float yaw, float pitch) {
        if (!(getFirstPassenger() instanceof ServerPlayer pilot)) return;
        this.inputPilot = pilot.getUUID();
        this.inputForward = (byte) Mth.clamp(forward, -1, 1);
        this.inputStrafe = (byte) Mth.clamp(strafe, -1, 1);
        this.inputVertical = (byte) Mth.clamp(vertical, -1, 1);
        this.inputPulse = pulse;
        this.targetYaw = yaw;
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
        if (wasPilot) clearPilotInput();
    }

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
        ItemStack stack = player.getItemInHand(hand);
        if (!level().isClientSide && player instanceof ServerPlayer sp) {
            String fuelId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            boolean cell = fuelId.equals("sencly:energy_cell");
            int charge = cell ? TieredPower.getCellEnergy(stack) : 0;
            int supplied = cell ? charge / FE_PER_FUEL_UNIT : fuelValue(fuelId);
            if (cell || supplied > 0) {
                int room = MAX_FUEL - getFuel();
                if (room == 0) {
                    Sencly.tell(sp, "星舰燃料舱已满（100%）。");
                    return InteractionResult.CONSUME;
                }
                if (cell && supplied == 0) {
                    Sencly.tell(sp, "工业蓄电池至少需有 " + FE_PER_FUEL_UNIT + " FE 才能为星舰补给。");
                    return InteractionResult.CONSUME;
                }
                if (!cell && supplied > room && !sp.isCreative() && !sp.isShiftKeyDown()) {
                    Sencly.tell(sp, "燃料舱只剩 " + room + " 容量，这一份燃料可补给 " + supplied
                        + "。请换小份燃料，或潜行右键确认加满（多余燃料会损失）。");
                    return InteractionResult.CONSUME;
                }
                int accepted = Math.min(room, supplied);
                if (!sp.isCreative()) {
                    if (cell) {
                        TieredPower.setCellEnergy(stack, charge - accepted * FE_PER_FUEL_UNIT);
                    } else {
                        stack.shrink(1);
                        if (fuelId.equals("stellaris:fuel_bucket")) Sencly.give(sp, new ItemStack(Items.BUCKET));
                    }
                    sp.getInventory().setChanged();
                }
                setFuel(getFuel() + accepted);
                level().playSound(null, blockPosition(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.8f, 1.2f);
                String extra = !cell && !sp.isCreative() && supplied > accepted
                    ? "，未装入的 " + (supplied - accepted) + " 已耗散" : "";
                Sencly.tell(sp, "星舰补给 +" + accepted + extra + "。当前 " + getFuel() + "/" + MAX_FUEL + "。");
                return InteractionResult.CONSUME;
            }
            if (sp.isShiftKeyDown() && stack.isEmpty() && getPassengers().isEmpty()) {
                packIntoInventory(sp);
                return InteractionResult.CONSUME;
            }
            if (getPassengers().isEmpty()) {
                if (sp.startRiding(this) && sp.getVehicle() == this) {
                    StarshipNet.syncPlayer(sp);
                    Sencly.tell(sp, "已进入星舰驾驶舱：W/S 推力 · 鼠标转向 · Space 爬升/脉冲 · G 脉冲引擎 · Ctrl 下降。抬头拉升过 Y=380 即可冲出大气层！");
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
        if (sp.isSpectator() || !sp.mayBuild() || !level().mayInteract(sp, blockPosition())) {
            Sencly.tell(sp, "此区域受保护，无法收纳这艘星际飞船。");
            return;
        }
        // A stowed starship is indivisible. Reserve a real slot rather than dropping
        // it out of an overflowing inventory (especially dangerous during EVA).
        var inventory = sp.getInventory();
        int freeSlot = inventory.getFreeSlot();
        if (freeSlot < 0) {
            Sencly.tell(sp, "背包没有空位，星舰留在原地。");
            return;
        }
        ItemStack shipItem = StarshipItem.createPacked(getFuel(), encodedReturnCoords());
        if (hasCustomName()) shipItem.set(DataComponents.CUSTOM_NAME, getCustomName());
        if (anvilCost > 0) shipItem.set(DataComponents.REPAIR_COST, anvilCost);
        inventory.setItem(freeSlot, shipItem);
        inventory.setChanged();
        level().playSound(null, blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.8f, 1.1f);
        Sencly.tell(sp, "已收纳星际飞船（保留燃料 " + (getFuel() * 100 / MAX_FUEL) + "%）。");
        discard();
    }

    private static int fuelValue(String id) {
        return switch (id) {
            case "stellaris:fuel_bucket" -> 10_000;
            case "sencly:refined_fuel" -> 2_500;
            case "sencly:graphite" -> 1_200;
            case "minecraft:coal_block" -> 1_000;
            default -> 0;
        };
    }

    @Override
    public void tick() {
        super.tick();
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

        // Smooth aerospace orientation following pilot mouse look
        float yawDiff = Mth.wrapDegrees(targetYaw - getYRot());
        setYRot(getYRot() + yawDiff * 0.32f);
        setXRot(Mth.lerp(0.32f, getXRot(), targetPitch));
        float desiredRoll = Mth.clamp(-yawDiff * 1.4f - inputStrafe * 18.0f, -35.0f, 35.0f);
        float nextRoll = Mth.lerp(0.25f, getRollDegrees(), desiredRoll);
        entityData.set(DATA_ROLL, Math.round(nextRoll * 10.0f));

        boolean inSpace = isInStarSpace();
        boolean hasFuel = getFuel() > 0 || pilot.isCreative();
        boolean pulsing = inSpace && inputPulse && hasFuel;
        entityData.set(DATA_PULSE, pulsing);

        Vec3 look = Vec3.directionFromRotation(getXRot(), getYRot()).normalize();
        Vec3 right = new Vec3(-look.z, 0, look.x);
        if (right.lengthSqr() > 1e-4) right = right.normalize();

        Vec3 vel = getDeltaMovement();
        if (inSpace) {
            if (pulsing) {
                Vec3 pulseDir = look;
                // Gentle NMS target lock guidance toward planet under reticle
                var bodies = StarshipNet.serverBodies(pilot.server);
                var locked = StarspaceMath.targetUnderReticle(bodies, getX(), getY(), getZ(), look.x, look.y, look.z, 10.0);
                if (locked.isPresent() && locked.get().landable()) {
                    var target = locked.get();
                    Vec3 toTarget = new Vec3(target.x() - getX(), target.y() - getY(), target.z() - getZ()).normalize();
                    pulseDir = look.scale(0.82).add(toTarget.scale(0.18)).normalize();
                }
                vel = vel.scale(0.86).add(pulseDir.scale(StarspaceMath.pulseThrust(Research.isUnlocked(pilot, Stellaris.TECH_GRAVITY))));
                double maxPulse = Research.isUnlocked(pilot, Stellaris.TECH_GRAVITY)
                    ? 8.5 : StarspaceMath.PULSE_MAX_SPEED;
                if (vel.length() > maxPulse) {
                    vel = vel.normalize().scale(maxPulse);
                }
                if (!pilot.isCreative() && tickCount % 4 == 0) setFuel(getFuel() - 2);
            } else {
                Vec3 accel = Vec3.ZERO;
                if (hasFuel || inputForward <= 0) {
                    accel = accel.add(look.scale(inputForward * 0.16));
                    accel = accel.add(right.scale(inputStrafe * 0.12));
                    accel = accel.add(0, inputVertical * 0.12, 0);
                }
                vel = vel.scale(0.92).add(accel);
                if (vel.length() > StarspaceMath.CRUISE_MAX_SPEED) {
                    vel = vel.normalize().scale(StarspaceMath.CRUISE_MAX_SPEED);
                }
                if (!pilot.isCreative() && accel.lengthSqr() > 1e-4 && tickCount % 16 == 0) {
                    setFuel(getFuel() - 1);
                }
            }
            // Soft altitude envelope in star_space
            if (getY() < StarspaceMath.MIN_SPACE_Y && vel.y < 0) vel = new Vec3(vel.x, 0.2, vel.z);
            if (getY() > StarspaceMath.MAX_SPACE_Y && vel.y > 0) vel = new Vec3(vel.x, -0.2, vel.z);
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
            if (getReentryTicks() > 0 && vel.y > -0.45) {
                vel = new Vec3(vel.x, Math.max(-0.95, vel.y - 0.04), vel.z);
            }
            if (vel.length() > StarspaceMath.PLANET_MAX_SPEED) {
                vel = vel.normalize().scale(StarspaceMath.PLANET_MAX_SPEED);
            }
            if (vel.y > 0.58) vel = new Vec3(vel.x, 0.58, vel.z);
            if (!pilot.isCreative() && accel.lengthSqr() > 1e-4 && tickCount % 12 == 0) {
                setFuel(getFuel() - 1);
            }
        }

        setDeltaMovement(vel);
        move(MoverType.SELF, vel);
        fallDistance = 0.0f;
        pilot.fallDistance = 0.0f;
        entityData.set(DATA_SPEED, (int) Math.round(vel.length() * 20.0 * 100.0));

        // Dimension transitions & space interactions
        if (transitionCooldown == 0 && level() instanceof ServerLevel serverLevel) {
            if (!inSpace && getY() >= StarspaceMath.EXIT_ALTITUDE) {
                tryBreakIntoStarSpace(serverLevel, pilot);
            } else if (inSpace) {
                tickStarSpaceServer(serverLevel, pilot);
            }
        }
    }

    private void tryBreakIntoStarSpace(ServerLevel currentLevel, ServerPlayer pilot) {
        ResourceLocation origin = currentLevel.dimension().location();
        boolean emergency = !pilot.isCreative() && !Stellaris.canDepart(pilot);
        if (emergency && !Stellaris.canEvacuateToSpace(origin, STAR_SPACE_KEY.location())) {
            setDeltaMovement(getDeltaMovement().x, -0.4, getDeltaMovement().z);
            if (warnCooldown == 0) {
                warnCooldown = 60;
                Sencly.tell(pilot, "轨道封锁：尚未解锁「星际航行」科技（按 T 提交研究），无法冲出大气层！");
            }
            return;
        }
        ServerLevel space = pilot.server.getLevel(STAR_SPACE_KEY);
        if (space == null) {
            if (warnCooldown == 0) {
                warnCooldown = 80;
                Sencly.tell(pilot, "恒星系 3D 空域维度（sencly_stellaris:star_space）未加载，请重新进入存档以初始化维度。");
            }
            return;
        }
        var bodies = StarshipNet.serverBodies(pilot.server);
        if (bodies.isEmpty()) {
            setDeltaMovement(getDeltaMovement().x, -0.4, getDeltaMovement().z);
            warnInvalidChart(pilot);
            return;
        }
        String fromDim = currentLevel.dimension().location().toString();
        boolean charted = StarspaceMath.findByDimension(bodies, fromDim).isPresent();
        // Preserve the emergency route out of old and uncharted dimensions. The flight
        // chart cannot land there, so do not present their departure as a return beacon.
        double[] priorBeacon = charted ? returnCoords.put(fromDim, new double[]{getX(), getZ()}) : null;
        var spawn = StarspaceMath.exitSpawnPos(bodies, fromDim);
        // Returning from an off-world planet to space is emergency-free; leaving Overworld burns small launch boost
        boolean fromHome = currentLevel.dimension().equals(Level.OVERWORLD);
        int nextFuel = (fromHome && !pilot.isCreative()) ? Math.max(0, getFuel() - 200) : getFuel();
        boolean launched = false;
        try {
            launched = transferWithPilot(pilot, space, new Vec3(spawn.x(), spawn.y(), spawn.z()), spawn.yaw(), spawn.pitch(), nextFuel, 0);
        } finally {
            if (charted && !launched) {
                if (priorBeacon == null) returnCoords.remove(fromDim);
                else returnCoords.put(fromDim, priorBeacon);
            }
        }
        if (launched) {
            if (emergency) {
                Sencly.tell(pilot, "已紧急撤离。当前队伍未解锁星际航行，可返回母星，暂不能前往其他星球。");
            } else if (charted) {
                Sencly.tell(pilot, "已突破大气层进入「恒星系 3D 实景空域」！准星对准发光星球长按 G（或 W+Space）启动脉冲引擎！");
            } else {
                Sencly.tell(pilot, "已从未收录维度紧急撤离至母星近轨。星图没有返回该维度的航线。");
            }
        }
    }

    private void warnInvalidChart(ServerPlayer player) {
        if (warnCooldown != 0) return;
        warnCooldown = 160;
        Sencly.tell(player, "星系航图不可读，已停用新航线。离开母星的驾驶员可使用 /sencly_stellaris return 紧急返航。");
    }

    // An explicit now-or-never return bypasses the missing chart, not the atomic transfer checks.
    boolean recoverHome(ServerPlayer pilot) {
        if (pilot.getVehicle() != this || getFirstPassenger() != pilot || !(level() instanceof ServerLevel from)
                || !(isInStarSpace() || Stellaris.canEvacuateToSpace(from.dimension().location(), STAR_SPACE_KEY.location()))
                || GalaxyData.usableFlightSeed(pilot.server).isPresent()) return false;
        ServerLevel home = pilot.server.overworld();
        BlockPos spawn = home.getSharedSpawnPos();
        double[] saved = returnCoords.get(Level.OVERWORLD.location().toString());
        if (saved != null && transferWithPilot(pilot, home, new Vec3(saved[0], StarspaceMath.REENTRY_ALTITUDE, saved[1]),
                getYRot(), 18.0f, getFuel(), 90)) return true;
        return transferWithPilot(pilot, home, new Vec3(spawn.getX() + 0.5, StarspaceMath.REENTRY_ALTITUDE, spawn.getZ() + 0.5),
            getYRot(), 18.0f, getFuel(), 90);
    }

    private void tickStarSpaceServer(ServerLevel space, ServerPlayer pilot) {
        var bodies = StarshipNet.serverBodies(pilot.server);

        if (bodies.isEmpty()) {
            warnInvalidChart(pilot);
            return;
        }
        // 1. Sun thermal exclusion zone
        var sun = bodies.get(0);
        double dSun = sun.distanceTo(getX(), getY(), getZ());
        if (dSun < sun.atmoRadius()) {
            Vec3 delta = new Vec3(getX() - sun.x(), getY() - sun.y(), getZ() - sun.z());
            Vec3 away = (delta.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : delta.normalize()).scale(2.2);
            setDeltaMovement(away);
            if (warnCooldown == 0) {
                warnCooldown = 40;
                Sencly.tell(pilot, "警告：接近恒星日冕辐射区，护盾自动偏转航向！");
            }
            return;
        }

        // 2. Lazy deterministic physical asteroid cluster & Solar Orbital Observation Deck placement
        if (tickCount % 20 == 0) {
            if (distanceToSqr(StarspaceMath.DECK_X, StarspaceMath.DECK_Y, StarspaceMath.DECK_Z) <= 320.0 * 320.0) {
                ensureObservationDeck(space);
            }
            var beltData = AsteroidBeltData.get(space);
            var flightSeed = GalaxyData.usableFlightSeed(pilot.server);
            if (flightSeed.isEmpty()) return;
            var clusters = StarspaceMath.asteroidClusters(flightSeed.getAsLong(), bodies);
            for (var c : clusters) {
                if (beltData.isPlaced(c.index())) continue;
                double distSq = distanceToSqr(c.x(), c.y(), c.z());
                if (distSq <= 155.0 * 155.0) {
                    placeAsteroidCluster(space, c, flightSeed.getAsLong());
                    beltData.markPlaced(c.index());
                }
            }
        }

        // 3. Atmospheric re-entry into any landable planet
        var targetOpt = StarspaceMath.reentryTarget(bodies, getX(), getY(), getZ());
        if (targetOpt.isEmpty()) return;
        var target = targetOpt.get();
        ResourceKey<Level> targetKey = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(target.dimensionId()));
        ServerLevel dest = pilot.server.getLevel(targetKey);
        if (dest == null) {
            if (warnCooldown == 0) {
                warnCooldown = 60;
                Sencly.tell(pilot, "目标星球维度 " + target.dimensionId() + " 未就绪（请确认外部 Stellaris 模组已启用）。");
            }
            // Gently deflect outside atmosphere
            Vec3 delta = new Vec3(getX() - target.x(), getY() - target.y(), getZ() - target.z());
            Vec3 out = (delta.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : delta.normalize()).scale(1.6);
            setDeltaMovement(out);
            return;
        }

        // Re-enter directly above this ship's last launch site on that planet if recorded; otherwise near origin/spawn
        double[] saved = returnCoords.get(target.dimensionId());
        double lx, lz;
        if (saved != null) {
            lx = saved[0] + Mth.clamp((getX() - target.x()) * 0.25, -48.0, 48.0);
            lz = saved[1] + Mth.clamp((getZ() - target.z()) * 0.25, -48.0, 48.0);
        } else if (dest.dimension().equals(Level.OVERWORLD)) {
            BlockPos spawn = dest.getSharedSpawnPos();
            lx = spawn.getX() + Mth.clamp((getX() - target.x()) * 0.6, -96.0, 96.0);
            lz = spawn.getZ() + Mth.clamp((getZ() - target.z()) * 0.6, -96.0, 96.0);
        } else {
            lx = Mth.clamp((getX() - target.x()) * 1.4, -180.0, 180.0);
            lz = Mth.clamp((getZ() - target.z()) * 1.4, -180.0, 180.0);
        }
        if (transferWithPilot(pilot, dest, new Vec3(lx, StarspaceMath.REENTRY_ALTITUDE, lz), getYRot(), 18.0f, getFuel(), 90)) {
            Sencly.tell(pilot, "正在再入「" + target.label() + "」大气层"
                + (saved != null ? "（已自动校准回上次起飞基地上空）" : "") + "！请保持姿态减速着陆。");
        }
    }

    /**
     * NMS-style Onboard Mining Laser: breaks solid asteroid/ore blocks up to 44m ahead and beams drops
     * directly into the pilot's inventory (safe: never breaks block entities / factory machines).
     */
    public boolean fireMiningLaser(ServerPlayer pilot) {
        if (!(level() instanceof ServerLevel sl) || laserCooldown > 0) return false;
        if (!pilot.isCreative() && getFuel() < 4) {
            if (warnCooldown == 0) {
                warnCooldown = 40;
                Sencly.tell(pilot, "舰载采矿激光能源不足，请补充星舰燃料。");
            }
            return false;
        }
        laserCooldown = 4;
        if (!pilot.isCreative()) setFuel(getFuel() - 4);

        Vec3 look = Vec3.directionFromRotation(pilot.getXRot(), pilot.getYRot()).normalize();
        Vec3 start = position().add(0, 1.15, 0).add(look.scale(2.2));
        Vec3 end = start.add(look.scale(44.0));
        BlockHitResult hit = sl.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, this));
        Vec3 stop = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : end;

        double dist = start.distanceTo(stop);
        int steps = Math.max(4, Math.min(36, (int) (dist / 1.2)));
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            sl.sendParticles(ParticleTypes.END_ROD,
                Mth.lerp(t, start.x, stop.x), Mth.lerp(t, start.y, stop.y), Mth.lerp(t, start.z, stop.z),
                1, 0.02, 0.02, 0.02, 0.0);
        }
        sl.playSound(null, blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.35f, 1.85f);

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
        // Fit the whole batch, including the companion titanium ore, before consuming the asteroid block.
        int bonusTi = Stellaris.companionTitanium(state.getBlock(), drops, stack -> stack);
        if (bonusTi > 0) drops.add(new ItemStack(StellarisItems.RAW_TITANIUM.get(), bonusTi));
        var inventory = pilot.getInventory();
        var previous = inventory.items.stream().map(ItemStack::copy).toList();
        var cargo = stageLaserCargo(inventory, previous, drops);
        if (cargo == null) {
            if (warnCooldown == 0) {
                warnCooldown = 40;
                Sencly.tell(pilot, "背包装不下全部矿物，矿块没有被开采。");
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

    /**
     * Mid-game Space Warper Hyperdrive Jump (unlocked via Gravity Matrix):
     * consumes 1 sencly:space_warper and warps straight to the outer approach of the locked 3D planet.
     */
    public boolean hyperdriveWarp(ServerPlayer pilot) {
        if (!(level() instanceof ServerLevel sl) || !isInStarSpace() || warpCooldown > 0) return false;
        if (!pilot.isCreative() && !Research.isUnlocked(pilot, Stellaris.TECH_GRAVITY)) {
            Sencly.tell(pilot, "曲速跃迁未解锁：请先在科技树 [T] 点亮「引力矩阵（绿）」！");
            return false;
        }
        Vec3 look = Vec3.directionFromRotation(pilot.getXRot(), pilot.getYRot()).normalize();
        var bodies = StarshipNet.serverBodies(pilot.server);
        if (bodies.isEmpty()) {
            warnInvalidChart(pilot);
            return false;
        }
        var targetOpt = StarspaceMath.targetUnderReticle(bodies, getX(), getY(), getZ(), look.x, look.y, look.z, 16.0);
        if (targetOpt.isEmpty() || !targetOpt.get().landable()) {
            Sencly.tell(pilot, "请先将准星对准一颗可着陆的 3D 行星，再按 [B] 启动空间翘曲跃迁！");
            return false;
        }
        return warpToTarget(pilot, sl, targetOpt.get());
    }

    boolean warpToTarget(ServerPlayer pilot, ServerLevel sl, StarspaceMath.Body target) {
        var targetKey = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(target.dimensionId()));
        if (pilot.server.getLevel(targetKey) == null) {
            Sencly.tell(pilot, "目标星球维度未加载，未消耗空间翘曲器。");
            return false;
        }
        double dist = target.distanceTo(getX(), getY(), getZ());
        if (dist <= target.atmoRadius() + 55.0) {
            Sencly.tell(pilot, "已抵达「" + target.label() + "」近轨区域，无需消耗空间翘曲器。");
            return false;
        }
        if (!pilot.isCreative() && findWarper(pilot).isEmpty()) {
            Sencly.tell(pilot, "背包缺少【空间翘曲器】（sencly:space_warper），无法启动瞬间曲速跃迁！");
            return false;
        }

        Vec3 fromTarget = new Vec3(getX() - target.x(), getY() - target.y(), getZ() - target.z());
        if (fromTarget.lengthSqr() < 1.0) fromTarget = new Vec3(0, 0, 1);
        fromTarget = fromTarget.normalize();
        double arriveDist = target.atmoRadius() + 38.0;
        double destX = target.x() + fromTarget.x * arriveDist;
        double destY = Mth.clamp(target.y() + fromTarget.y * arriveDist, StarspaceMath.MIN_SPACE_Y + 20.0, StarspaceMath.MAX_SPACE_Y - 20.0);
        double destZ = target.z() + fromTarget.z * arriveDist;

        if (!canWarpArrive(sl, new Vec3(destX, destY, destZ), pilot)) {
            Sencly.tell(pilot, "近轨落点被阻挡，请换一条进场航线；未消耗空间翘曲器。");
            return false;
        }
        if (!pilot.isCreative() && !consumeWarper(pilot)) {
            Sencly.tell(pilot, "背包缺少【空间翘曲器】（sencly:space_warper），无法启动瞬间曲速跃迁！");
            return false;
        }

        sl.sendParticles(ParticleTypes.PORTAL, getX(), getY() + 0.8, getZ(), 30, 1.2, 1.0, 1.2, 0.35);
        setPos(destX, destY, destZ);
        setDeltaMovement(fromTarget.scale(-0.6));
        warpCooldown = 60;
        sl.sendParticles(ParticleTypes.END_ROD, destX, destY + 0.8, destZ, 32, 1.4, 1.0, 1.4, 0.12);
        sl.playSound(null, blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0f, 0.85f);
        Sencly.tell(pilot, "✦ 空间翘曲完成：已瞬间跃迁至「" + target.label() + "」近轨（" + Math.round(arriveDist) + "m），向前推进即可再入着陆！");
        return true;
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

    private Vec3 safeTransitArrival(ServerLevel dest, Vec3 intended) {
        for (Vec3 offset : TRANSIT_ARRIVAL_OFFSETS) {
            Vec3 candidate = intended.add(offset);
            // The seated pilot's head extends above the hull's collision shape.
            if (hasArrivalClearance(dest, candidate, 0.85)) return candidate;
        }
        return null;
    }

    private boolean transferWithPilot(ServerPlayer pilot, ServerLevel dest, Vec3 pos, float yaw, float pitch,
                                   int fuel, int reentryTicks) {
        transitionCooldown = 65;
        StarshipEntity nextShip = new StarshipEntity(dest, pos.x, pos.y, pos.z, yaw, fuel);
        Vec3 arrival = nextShip.safeTransitArrival(dest, pos);
        if (arrival == null) {
            Sencly.tell(pilot, "目标空域没有足够空间容纳星舰与乘员，转移已取消。");
            return false;
        }
        nextShip.setPos(arrival.x, arrival.y, arrival.z);
        nextShip.returnCoords.putAll(returnCoords);
        nextShip.setCustomName(getCustomName());
        nextShip.anvilCost = anvilCost;
        nextShip.setXRot(pitch);
        nextShip.targetYaw = yaw;
        nextShip.targetPitch = pitch;
        nextShip.transitionCooldown = 65;
        nextShip.entityData.set(DATA_REENTRY, reentryTicks);
        if (!dest.addFreshEntity(nextShip)) {
            Sencly.tell(pilot, "星舰转移未完成，原舰仍在。");
            return false;
        }
        boolean committed = false;
        transitioning = true;
        var source = pilot.serverLevel();
        try {
            pilot.stopRiding();
            if (pilot.getVehicle() != null) {
                Sencly.tell(pilot, "暂时无法离开原座舱，星舰转移未开始。");
                return false;
            }
            Entity moved = pilot.changeDimension(new DimensionTransition(dest, arrival, Vec3.ZERO, yaw, pitch, DimensionTransition.DO_NOTHING));
            if (moved instanceof ServerPlayer newPilot && newPilot.serverLevel() == dest
                    && newPilot.startRiding(nextShip, true) && newPilot.getVehicle() == nextShip) {
                committed = true;
                discard();
                StarshipNet.syncPlayer(newPilot);
                dest.playSound(null, BlockPos.containing(arrival), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.9f, 0.6f);
            } else {
                if (pilot.serverLevel() != source) {
                    pilot.teleportTo(source, getX(), getY(), getZ(), getYRot(), getXRot());
                }
                if (pilot.serverLevel() == source && pilot.getVehicle() != this) pilot.startRiding(this, true);
                Sencly.tell(pilot, "星舰转移未完成，原舰仍在。");
            }
        } finally {
            transitioning = false;
            if (!committed) nextShip.discard();
        }
        return committed;
    }

    private static final int OBSERVATION_DECK_BIT = 62;

    /**
     * Lazily materializes the physical Solar Orbital Observation Deck (恒星轨道观测站) once per save
     * at (DECK_X, DECK_Y, DECK_Z) overlooking the central Sun & live 3D Dyson Sphere megastructure.
     */
    public static void ensureObservationDeck(ServerLevel space) {
        if (!space.dimension().equals(STAR_SPACE_KEY)) return;
        var beltData = AsteroidBeltData.get(space);
        if (beltData.isPlaced(OBSERVATION_DECK_BIT)) return;

        int bx = (int) Math.round(StarspaceMath.DECK_X);
        int by = (int) Math.round(StarspaceMath.DECK_Y);
        int bz = (int) Math.round(StarspaceMath.DECK_Z);

        BlockState deckTile = Blocks.DEEPSLATE_TILES.defaultBlockState();
        BlockState deckArmor = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState deckBrick = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        BlockState deckSlab = Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState();
        BlockState rail = Blocks.IRON_BARS.defaultBlockState();
        BlockState glass = Blocks.LIGHT_BLUE_STAINED_GLASS_PANE.defaultBlockState();
        BlockState warmLight = Blocks.SHROOMLIGHT.defaultBlockState();
        BlockState cyanLight = Blocks.SEA_LANTERN.defaultBlockState();
        BlockState dysonCasing = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("sencly:dyson_casing"))
            .orElse(Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState();
        BlockState machineCasing = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("sencly:machine_casing"))
            .orElse(Blocks.IRON_BLOCK).defaultBlockState();

        // 1. Starship Landing Pad (13x11 at dz = -14..-4, top at y = by - 1)
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -14; dz <= -4; dz++) {
                boolean rim = Math.abs(dx) == 6 || dz == -14 || dz == -4;
                boolean corner = Math.abs(dx) == 5 && (dz == -13 || dz == -5);
                boolean padH = (Math.abs(dx) == 2 && dz >= -11 && dz <= -7) || (dz == -9 && Math.abs(dx) <= 2);
                BlockState s = corner ? cyanLight : (rim ? dysonCasing : (padH ? machineCasing : deckArmor));
                setDeckBlock(space, bx + dx, by - 1, bz + dz, s);
                if (Math.abs(dx) <= 4 && dz >= -12 && dz <= -6) {
                    setDeckBlock(space, bx + dx, by - 2, bz + dz, deckBrick);
                }
                if (Math.abs(dx) <= 2 && dz >= -10 && dz <= -8) {
                    setDeckBlock(space, bx + dx, by - 3, bz + dz, dysonCasing);
                }
            }
        }

        // 2. Central Solar Observation Catwalk extending south (+Z) toward the Sun & Dyson Sphere
        for (int dz = -3; dz <= 12; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                boolean edge = Math.abs(dx) == 2;
                boolean strip = edge && Math.floorMod(dz, 3) == 0;
                BlockState floor = strip ? warmLight : (edge ? dysonCasing : deckTile);
                setDeckBlock(space, bx + dx, by - 1, bz + dz, floor);
            }
            if (Math.floorMod(dz, 3) == 0) {
                for (int dx = -2; dx <= 2; dx++) {
                    setDeckBlock(space, bx + dx, by - 2, bz + dz, deckArmor);
                }
            }
            // Low safety curbs along walkway edges (keep front & right link open)
            if (dz >= -2 && dz <= 11) {
                setDeckBlock(space, bx + 2, by, bz + dz, (dz % 4 == 0) ? deckSlab : rail);
                if (dz < 1 || dz > 9) {
                    setDeckBlock(space, bx - 2, by, bz + dz, (dz % 4 == 0) ? deckSlab : rail);
                }
            }
        }
        // Front observation prow parapet facing the Sun
        for (int dx = -2; dx <= 2; dx++) {
            setDeckBlock(space, bx + dx, by - 1, bz + 13, (Math.abs(dx) == 1) ? cyanLight : dysonCasing);
            setDeckBlock(space, bx + dx, by, bz + 13, (Math.abs(dx) == 2) ? deckSlab : glass);
        }

        // 3. Stepped Right-Hand Command Wing & Industrial Overhead Gantry Arches (lower-right foreground framing!)
        for (int dz = 0; dz <= 19; dz++) {
            for (int dx = -8; dx <= -3; dx++) {
                boolean outer = dx == -8 || dz == 0 || dz == 19;
                boolean lamp = (dx == -3 || dx == -7) && Math.floorMod(dz, 4) == 2;
                BlockState floor = lamp ? warmLight : (outer ? dysonCasing : deckArmor);
                setDeckBlock(space, bx + dx, by - 1, bz + dz, floor);
                if (dx <= -4 && dz >= 2 && dz <= 17) {
                    setDeckBlock(space, bx + dx, by - 2, bz + dz, deckBrick);
                }
            }
            // Stepped raised engineering ledge on far right (-8..-6)
            if (dz >= 3 && dz <= 18) {
                for (int dx = -8; dx <= -6; dx++) {
                    BlockState top = (dx == -6 && dz % 4 == 2) ? warmLight : (dx == -8 ? dysonCasing : deckTile);
                    setDeckBlock(space, bx + dx, by, bz + dz, top);
                }
            }
        }
        // Two sleek dark-steel overhead gantry arches across the right-hand pier (dz = 8 and dz = 15)
        for (int archZ : new int[]{8, 15}) {
            for (int dy = 0; dy <= 3; dy++) {
                setDeckBlock(space, bx - 3, by + dy, bz + archZ, (dy == 0) ? deckArmor : dysonCasing);
                setDeckBlock(space, bx - 8, by + dy, bz + archZ, (dy == 0) ? deckArmor : dysonCasing);
            }
            for (int dx = -8; dx <= -3; dx++) {
                setDeckBlock(space, bx + dx, by + 3, bz + archZ, (dx == -5 || dx == -6) ? machineCasing : dysonCasing);
                setDeckBlock(space, bx + dx, by + 4, bz + archZ, deckSlab);
            }
        }
        // Longitudinal crane rail connecting the two gantry arches
        for (int dz = 9; dz <= 14; dz++) {
            setDeckBlock(space, bx - 8, by + 3, bz + dz, deckArmor);
            setDeckBlock(space, bx - 3, by + 3, bz + dz, deckSlab);
        }

        beltData.markPlaced(OBSERVATION_DECK_BIT);
    }

    private static void setDeckBlock(ServerLevel space, int x, int y, int z, BlockState state) {
        BlockPos bp = new BlockPos(x, y, z);
        if (!space.isInWorldBounds(bp) || !space.getWorldBorder().isWithinBounds(bp)) return;
        if (space.isEmptyBlock(bp)) {
            space.setBlock(bp, state, 2);
        }
    }

    private static void placeAsteroidCluster(ServerLevel space, StarspaceMath.AsteroidCluster cluster, long seed) {
        Random rng = new Random(seed ^ (cluster.index() * 0x9E3779B97F4A7C15L));
        Block titaniumHost = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("stellaris:moon_desh_ore"))
            .orElse(Blocks.RAW_IRON_BLOCK);
        int rocks = 3 + rng.nextInt(3);
        for (int i = 0; i < rocks; i++) {
            int cx = (int) Math.round(cluster.x() + (rng.nextDouble() - 0.5) * 28.0);
            int cy = (int) Math.round(cluster.y() + (rng.nextDouble() - 0.5) * 14.0);
            int cz = (int) Math.round(cluster.z() + (rng.nextDouble() - 0.5) * 28.0);
            int r = Math.max(2, cluster.radius() - (i == 0 ? 0 : 1 + rng.nextInt(2)));
            for (int dx = -r; dx <= r; dx++) {
                for (int dy = -r; dy <= r; dy++) {
                    for (int dz = -r; dz <= r; dz++) {
                        double dist = Math.sqrt(dx * dx + dy * dy * 1.3 + dz * dz);
                        double jitter = (rng.nextDouble() - 0.5) * 0.9;
                        if (dist + jitter > r) continue;
                        BlockPos bp = new BlockPos(cx + dx, cy + dy, cz + dz);
                        if (!space.isInWorldBounds(bp) || !space.getWorldBorder().isWithinBounds(bp)) continue;
                        Block chosen;
                        double roll = rng.nextDouble();
                        if (dist < r * 0.55 && cluster.titaniumRich() && roll < 0.28) {
                            chosen = titaniumHost;
                        } else if (roll < 0.14) {
                            chosen = Blocks.BLUE_ICE;
                        } else if (roll < 0.24) {
                            chosen = Blocks.DEEPSLATE_IRON_ORE;
                        } else if (roll < 0.28) {
                            chosen = Blocks.AMETHYST_BLOCK;
                        } else {
                            chosen = (roll < 0.65) ? Blocks.COBBLED_DEEPSLATE : Blocks.BASALT;
                        }
                        if (space.isEmptyBlock(bp)
                                && space.getEntitiesOfClass(Entity.class, new net.minecraft.world.phys.AABB(bp).inflate(2.5),
                                    e -> e instanceof StarshipEntity || e instanceof Player).isEmpty()) {
                            space.setBlock(bp, chosen.defaultBlockState(), 2);
                        }
                    }
                }
            }
        }
    }

    private void tickClientParticles() {
        if (getPassengers().isEmpty()) return;
        Vec3 look = Vec3.directionFromRotation(getXRot(), getYRot()).normalize();
        Vec3 back = position().subtract(look.scale(2.0)).add(0, 0.55, 0);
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
        if (getReentryTicks() > 0) {
            Vec3 nose = position().add(look.scale(1.8)).add(0, 0.4, 0);
            for (int i = 0; i < 4; i++) {
                level().addParticle(ParticleTypes.FLAME,
                    nose.x + (random.nextDouble() - 0.5) * 1.4,
                    nose.y + (random.nextDouble() - 0.5) * 0.6,
                    nose.z + (random.nextDouble() - 0.5) * 1.4,
                    0, 0.35, 0);
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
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

    /** Tracks which deterministic asteroid clusters have already been materialized in star_space. */
    static final class AsteroidBeltData extends SavedData {
        private static final String KEY = "sencly_star_space_asteroids";
        private long placedBits;

        AsteroidBeltData() {}

        static AsteroidBeltData get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(
                new Factory<>(AsteroidBeltData::new, AsteroidBeltData::load), KEY);
        }

        boolean isPlaced(int index) {
            return index >= 0 && index < 63 && ((placedBits & (1L << index)) != 0L);
        }

        void markPlaced(int index) {
            if (index < 0 || index >= 63) return;
            placedBits |= (1L << index);
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putLong("PlacedBits", placedBits);
            return tag;
        }

        private static AsteroidBeltData load(CompoundTag tag, HolderLookup.Provider registries) {
            AsteroidBeltData d = new AsteroidBeltData();
            d.placedBits = tag.getLong("PlacedBits");
            return d;
        }
    }
}
