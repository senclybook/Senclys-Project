package plan.sencly.outpost;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import plan.sencly.Sencly;
import plan.sencly.research.Research;

/**
 * Mid-to-late-game outpost defense suite:
 * - Thermal Laser Turret (ammo-free grid power, ramping focus damage against swarms)
 * - Heavy Mortar Silo + HE Shells (26-block indirect splash artillery against heavy guards/overlords)
 * - Planetary Shield Generator (200k FE energy dome recharging up to 5 energy shield layers during raids)
 */
public final class DefenseTurrets {
    private DefenseTurrets() {}

    public static final DeferredBlock<LaserBlock> LASER_BLOCK = ArcSentry.BLOCKS.registerBlock("laser_turret", LaserBlock::new,
        BlockBehaviour.Properties.of().strength(3.5F, 9.0F).sound(SoundType.METAL).noOcclusion().lightLevel(s -> 6).pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<BlockItem> LASER_ITEM = ArcSentry.ITEMS.registerItem("laser_turret",
        p -> new BlockItem(LASER_BLOCK.get(), p) {
            @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> out, TooltipFlag f) {
                out.add(Component.translatable("tip.sencly_outpost.laser").withStyle(ChatFormatting.AQUA));
            }
        });

    public static final DeferredBlock<MortarBlock> MORTAR_BLOCK = ArcSentry.BLOCKS.registerBlock("mortar_silo", MortarBlock::new,
        BlockBehaviour.Properties.of().strength(4.0F, 10.0F).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<BlockItem> MORTAR_ITEM = ArcSentry.ITEMS.registerItem("mortar_silo",
        p -> new BlockItem(MORTAR_BLOCK.get(), p) {
            @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> out, TooltipFlag f) {
                out.add(Component.translatable("tip.sencly_outpost.mortar").withStyle(ChatFormatting.GOLD));
            }
        });

    public static final DeferredItem<Item> HE_SHELL = ArcSentry.ITEMS.registerItem("he_shell",
        p -> new Item(p) {
            @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> out, TooltipFlag f) {
                out.add(Component.translatable("tip.sencly_outpost.he_shell").withStyle(ChatFormatting.GOLD));
            }
        });

    public static final DeferredBlock<ShieldBlock> SHIELD_BLOCK = ArcSentry.BLOCKS.registerBlock("shield_generator", ShieldBlock::new,
        BlockBehaviour.Properties.of().strength(4.0F, 12.0F).sound(SoundType.METAL).noOcclusion().lightLevel(s -> 10).pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<BlockItem> SHIELD_ITEM = ArcSentry.ITEMS.registerItem("shield_generator",
        p -> new BlockItem(SHIELD_BLOCK.get(), p) {
            @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> out, TooltipFlag f) {
                out.add(Component.translatable("tip.sencly_outpost.shield").withStyle(ChatFormatting.AQUA));
            }
        });

    static final Supplier<BlockEntityType<LaserBE>> LASER_TYPE = ArcSentry.TYPES.register("laser_turret",
        () -> BlockEntityType.Builder.of(LaserBE::new, LASER_BLOCK.get()).build(null));
    static final Supplier<BlockEntityType<MortarBE>> MORTAR_TYPE = ArcSentry.TYPES.register("mortar_silo",
        () -> BlockEntityType.Builder.of(MortarBE::new, MORTAR_BLOCK.get()).build(null));
    static final Supplier<BlockEntityType<ShieldBE>> SHIELD_TYPE = ArcSentry.TYPES.register("shield_generator",
        () -> BlockEntityType.Builder.of(ShieldBE::new, SHIELD_BLOCK.get()).build(null));

    static void register(IEventBus bus) {
        bus.addListener((RegisterCapabilitiesEvent e) -> {
            e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, LASER_TYPE.get(), (be, side) -> be);
            e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, MORTAR_TYPE.get(), (be, side) -> be);
            e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MORTAR_TYPE.get(), (be, side) -> be);
            e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SHIELD_TYPE.get(), (be, side) -> be);
        });
    }

    // ---- Thermal Laser Turret ----
    public static final class LaserBlock extends Block implements EntityBlock {
        private static final net.minecraft.world.phys.shapes.VoxelShape BASE = Block.box(0, 0, 0, 16, 9, 16);
        private static final net.minecraft.world.phys.shapes.VoxelShape OUTLINE = net.minecraft.world.phys.shapes.Shapes.or(
            BASE, Block.box(3, 9, 3, 13, 15, 13));
        LaserBlock(Properties p) { super(p); }
        @Override public LaserBE newBlockEntity(BlockPos pos, BlockState state) { return new LaserBE(pos, state); }
        @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState s, net.minecraft.world.level.BlockGetter l, BlockPos p, net.minecraft.world.phys.shapes.CollisionContext c) { return OUTLINE; }
        @Override protected net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(BlockState s, net.minecraft.world.level.BlockGetter l, BlockPos p, net.minecraft.world.phys.shapes.CollisionContext c) { return BASE; }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
            if (!p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (p instanceof ServerPlayer sp && l.getBlockEntity(pos) instanceof LaserBE be) {
                sp.displayClientMessage(Component.translatable("status.sencly_outpost.laser", be.energy, LaserBE.CAPACITY), true);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }

    public static final class LaserBE extends BlockEntity implements IEnergyStorage, plan.sencly.TieredPower.PriorityLoad {
        @Override public int distributionPriority() { return OutpostService.priority(this,RADIUS); }
        private final DefensePolicy.Gate grid=new DefensePolicy.Gate();
        private final DefensePolicy.Patrol patrol=new DefensePolicy.Patrol();
        static final int CAPACITY = 32_000, COST = 350, COOLDOWN = 8, RADIUS = 20;
        private int energy, focusHits;
        private int lastTargetId = -1;
        private long lastShot = Long.MIN_VALUE;

        public LaserBE(BlockPos pos, BlockState state) { super(LASER_TYPE.get(), pos, state); }

        boolean ready() { return !isRemoved() && level != null && !level.hasNeighborSignal(worldPosition) && energy >= COST; }

        boolean engage(ServerLevel level, Raid raid) {
            long now = level.getGameTime();
            if (!ready() || !DefensePolicy.cooled(now,lastShot,
                    COOLDOWN*DefensePolicy.interval(raid.pressure,false,worldPosition.distSqr(raid.front)))
                || !patrol.due(now,raid.waveToken,raid.urgent)) return false;
            Vec3 origin = Vec3.atCenterOf(worldPosition).add(0, 0.32, 0);
            Skimmer target = null;
            for (Skimmer m : raid.mobs) {
                if (!m.isAlive() || m.level() != level || m.invulnerableTime > 10) continue;
                Vec3 aim = m.position().add(0, m.getBbHeight() * 0.5, 0);
                if (aim.distanceToSqr(origin) > RADIUS * RADIUS) continue;
                var clip = level.clip(new ClipContext(origin, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, m));
                if (clip.getType() != HitResult.Type.MISS && !clip.getBlockPos().equals(worldPosition)) continue;
                target = m;
                break;
            }
            if (target == null) { patrol.missed(now,5,raid.signal?10:20); focusHits = 0; lastTargetId = -1; return false; }
            patrol.found();
            int nextFocus = target.getId() == lastTargetId ? Math.min(3, focusHits + 1) : 0;
            float dmg = switch (nextFocus) { case 0 -> 4f; case 1 -> 7f; case 2 -> 11f; default -> 15f; };
            if (!target.hurt(level.damageSources().inFire(), dmg)) return false;
            lastTargetId = target.getId();
            focusHits = nextFocus;
            energy -= COST;
            raid.spent += COST;
            lastShot = now;
            setChanged();

            Vec3 hit = target.position().add(0, target.getBbHeight() * 0.5, 0);
            Vec3 delta = hit.subtract(origin);
            int steps = Math.max(6, (int) (delta.length() * 2.5));
            for (int i = 1; i <= steps; i++) {
                double f = (double) i / steps;
                level.sendParticles(i % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.ELECTRIC_SPARK,
                    origin.x + delta.x * f, origin.y + delta.y * f, origin.z + delta.z * f, 1, 0, 0, 0, 0);
            }
            level.playSound(null, worldPosition, SoundEvents.BLAZE_SHOOT, SoundSource.BLOCKS, 0.45f, 1.55f + focusHits * 0.15f);
            for (var p : raid.nearby(level)) Research.record(level, Research.teamId(p), "laser_defense");
            return true;
        }

        @Override public int receiveEnergy(int n, boolean sim) {
            int gain = Math.min(Math.max(0, n), CAPACITY - energy);
            gain=OutpostService.intake(level,worldPosition,RADIUS,false,grid,gain,sim);
            if (!sim && gain > 0) { energy += gain; setChanged(); }
            return gain;
        }
        @Override public int extractEnergy(int n, boolean sim) { return 0; }
        @Override public int getEnergyStored() { return energy; }
        @Override public int getMaxEnergyStored() { return CAPACITY; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return !isRemoved(); }
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider p) { super.saveAdditional(t, p); t.putInt("FE", energy); }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider p) { super.loadAdditional(t, p); energy = Math.clamp(t.getInt("FE"), 0, CAPACITY); }
    }

    // ---- Heavy Mortar Silo ----
    public static final class MortarBlock extends Block implements EntityBlock {
        MortarBlock(Properties p) { super(p); }
        @Override public MortarBE newBlockEntity(BlockPos pos, BlockState state) { return new MortarBE(pos, state); }
        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos pos, Player p, InteractionHand h, BlockHitResult hit) {
            if (!stack.is(HE_SHELL.get())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (p instanceof ServerPlayer sp && sp.mayBuild() && l.mayInteract(sp, pos) && l.getBlockEntity(pos) instanceof MortarBE be) {
                ItemStack rem = be.insertItem(0, stack, false);
                int taken = stack.getCount() - rem.getCount();
                if (!sp.isCreative()) stack.shrink(taken);
                sp.displayClientMessage(Component.translatable("status.sencly_outpost.mortar", be.shells(), be.energy, MortarBE.CAPACITY), true);
            }
            return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
            if (!p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (p instanceof ServerPlayer sp && l.getBlockEntity(pos) instanceof MortarBE be) {
                if (sp.isShiftKeyDown() && sp.getMainHandItem().isEmpty() && sp.mayBuild() && !be.magazine.isEmpty()) {
                    Sencly.give(sp, be.unload());
                }
                sp.displayClientMessage(Component.translatable("status.sencly_outpost.mortar", be.shells(), be.energy, MortarBE.CAPACITY), true);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected void onRemove(BlockState s, Level l, BlockPos pos, BlockState next, boolean moving) {
            if (!s.is(next.getBlock()) && !l.isClientSide && l.getBlockEntity(pos) instanceof MortarBE be && !be.magazine.isEmpty()) {
                Block.popResource(l, pos, be.unload());
            }
            super.onRemove(s, l, pos, next, moving);
        }
    }

    public static final class MortarBE extends BlockEntity implements IEnergyStorage, IItemHandler, plan.sencly.TieredPower.PriorityLoad {
        @Override public int distributionPriority() { return OutpostService.priority(this,RADIUS); }
        static final int CAPACITY = 32_000, COST = 800, COOLDOWN = 35, RADIUS = 26;
        private final DefensePolicy.Gate grid=new DefensePolicy.Gate();
        private final DefensePolicy.Patrol patrol=new DefensePolicy.Patrol();
        private int energy;
        private ItemStack magazine = ItemStack.EMPTY;
        private long lastShot = Long.MIN_VALUE;

        public MortarBE(BlockPos pos, BlockState state) { super(MORTAR_TYPE.get(), pos, state); }

        int shells() { return magazine.getCount(); }
        ItemStack unload() { ItemStack out = magazine; magazine = ItemStack.EMPTY; setChanged(); return out; }
        boolean ready() { return !isRemoved() && level != null && !level.hasNeighborSignal(worldPosition) && energy >= COST && !magazine.isEmpty(); }

        boolean engage(ServerLevel level, Raid raid) {
            long now = level.getGameTime();
            if (!ready() || !DefensePolicy.cooled(now,lastShot,
                    COOLDOWN*DefensePolicy.interval(raid.pressure,false,worldPosition.distSqr(raid.front)))
                || !patrol.due(now,raid.waveToken,raid.urgent)) return false;
            Vec3 origin = Vec3.atCenterOf(worldPosition).add(0, 1.0, 0);
            Skimmer primary = null;
            for (Skimmer m : raid.mobs) {
                if (!m.isAlive() || m.level() != level || m.invulnerableTime > 10) continue;
                if (m.position().distanceToSqr(origin) <= RADIUS * RADIUS) { primary = m; break; }
            }
            if (primary == null) { patrol.missed(now,5,raid.signal?10:20); return false; }
            patrol.found();
            energy -= COST;
            raid.spent += COST;
            magazine.shrink(1);
            if (magazine.isEmpty()) magazine = ItemStack.EMPTY;
            lastShot = now;
            setChanged();

            Vec3 impact = primary.position().add(0, 0.5, 0);
            // Parabolic tracer arc particles from mortar barrel to impact zone
            for (int i = 0; i <= 14; i++) {
                double f = i / 14.0;
                double arcY = 5.5 * 4.0 * f * (1.0 - f);
                double px = origin.x + (impact.x - origin.x) * f;
                double py = origin.y + (impact.y - origin.y) * f + arcY;
                double pz = origin.z + (impact.z - origin.z) * f;
                level.sendParticles(i == 14 ? ParticleTypes.EXPLOSION : ParticleTypes.CAMPFIRE_COSY_SMOKE, px, py, pz, 1, 0.08, 0.08, 0.08, 0.01);
            }
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, impact.x, impact.y, impact.z, 1, 0, 0, 0, 0);
            level.playSound(null, worldPosition, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.BLOCKS, 0.8f, 0.7f);
            level.playSound(null, BlockPos.containing(impact), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.75f, 1.15f);

            // 4.5-block splash AoE hitting all raid skimmers without breaking terrain blocks
            for (Skimmer m : List.copyOf(raid.mobs)) {
                if (m.isAlive() && m.position().distanceToSqr(impact) <= 4.5 * 4.5) {
                    m.hurt(level.damageSources().explosion(null), 14.0f);
                }
            }
            for (var p : raid.nearby(level)) Research.record(level, Research.teamId(p), "mortar_barrage");
            return true;
        }

        @Override public int receiveEnergy(int n, boolean sim) {
            int gain = Math.min(Math.max(0, n), CAPACITY - energy);
            gain=OutpostService.intake(level,worldPosition,RADIUS,false,grid,gain,sim);
            if (!sim && gain > 0) { energy += gain; setChanged(); }
            return gain;
        }
        @Override public int extractEnergy(int n, boolean sim) { return 0; }
        @Override public int getEnergyStored() { return energy; }
        @Override public int getMaxEnergyStored() { return CAPACITY; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return !isRemoved(); }
        @Override public int getSlots() { return 1; }
        @Override public ItemStack getStackInSlot(int slot) { return magazine; }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean sim) {
            if (!isItemValid(slot, stack)) return stack;
            int room = 64 - magazine.getCount();
            int add = Math.min(room, stack.getCount());
            if (add <= 0) return stack;
            if (!sim) {
                if (magazine.isEmpty()) magazine = stack.copyWithCount(add);
                else magazine.grow(add);
                setChanged();
            }
            return stack.copyWithCount(stack.getCount() - add);
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean sim) { return ItemStack.EMPTY; }
        @Override public int getSlotLimit(int slot) { return 64; }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return slot == 0 && stack.is(HE_SHELL.get()); }
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider p) {
            super.saveAdditional(t, p);
            t.putInt("FE", energy);
            if (!magazine.isEmpty()) t.put("Ammo", magazine.save(p));
        }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider p) {
            super.loadAdditional(t, p);
            energy = Math.clamp(t.getInt("FE"), 0, CAPACITY);
            magazine = t.contains("Ammo") ? ItemStack.parseOptional(p, t.getCompound("Ammo")) : ItemStack.EMPTY;
        }
    }

    // ---- Planetary Shield Generator ----
    public static final class ShieldBlock extends Block implements EntityBlock {
        ShieldBlock(Properties p) { super(p); }
        @Override public ShieldBE newBlockEntity(BlockPos pos, BlockState state) { return new ShieldBE(pos, state); }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
            if (!p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (p instanceof ServerPlayer sp && l.getBlockEntity(pos) instanceof ShieldBE be) {
                sp.displayClientMessage(Component.translatable("status.sencly_outpost.shield", be.energy, ShieldBE.CAPACITY), true);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }

    public static final class ShieldBE extends BlockEntity implements IEnergyStorage, plan.sencly.TieredPower.PriorityLoad {
        @Override public int distributionPriority() { return OutpostService.priority(this,RADIUS); }
        static final int CAPACITY = 200_000, CHARGE_COST = 20_000, RADIUS = 20, MAX_ENERGY_SHIELDS = 5;
        int energy;

        public ShieldBE(BlockPos pos, BlockState state) { super(SHIELD_TYPE.get(), pos, state); }

        boolean chargeShield(ServerLevel level, Raid raid) {
            if (isRemoved() || level.hasNeighborSignal(worldPosition) || energy < CHARGE_COST) return false;
            energy -= CHARGE_COST;
            raid.spent += CHARGE_COST;
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            level.sendParticles(ParticleTypes.END_ROD, worldPosition.getX() + 0.5, worldPosition.getY() + 1.5, worldPosition.getZ() + 0.5,
                16, 1.2, 0.8, 1.2, 0.03);
            level.playSound(null, worldPosition, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.6f, 1.35f);
            for (var p : raid.nearby(level)) Research.record(level, Research.teamId(p), "shield_online");
            return true;
        }

        @Override public int receiveEnergy(int n, boolean sim) {
            int gain = Math.min(Math.max(0, n), CAPACITY - energy);
            if (!sim && gain > 0) {
                int oldBucket = energy / CHARGE_COST;
                energy += gain;
                setChanged();
                if (energy / CHARGE_COST != oldBucket && level instanceof ServerLevel sl) {
                    sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            return gain;
        }
        @Override public int extractEnergy(int n, boolean sim) { return 0; }
        @Override public int getEnergyStored() { return energy; }
        @Override public int getMaxEnergyStored() { return CAPACITY; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return !isRemoved(); }
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider p) { super.saveAdditional(t, p); t.putInt("FE", energy); }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider p) { super.loadAdditional(t, p); energy = Math.clamp(t.getInt("FE"), 0, CAPACITY); }
        @Override public CompoundTag getUpdateTag(HolderLookup.Provider p) { CompoundTag t = new CompoundTag(); t.putInt("FE", energy); return t; }
        @Override public void handleUpdateTag(CompoundTag t, HolderLookup.Provider p) { energy = Math.clamp(t.getInt("FE"), 0, CAPACITY); }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    }
}
