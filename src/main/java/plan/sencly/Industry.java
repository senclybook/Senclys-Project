/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.BlockPos$MutableBlockPos
 *  net.minecraft.core.Holder
 *  net.minecraft.core.Vec3i
 *  net.minecraft.core.registries.Registries
 *  net.minecraft.resources.ResourceKey
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.util.RandomSource
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.Items
 *  net.minecraft.world.level.ItemLike
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.WorldGenLevel
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.Blocks
 *  net.minecraft.world.level.block.EntityBlock
 *  net.minecraft.world.level.block.SoundType
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.entity.BlockEntityType$Builder
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.StateDefinition$Builder
 *  net.minecraft.world.level.block.state.properties.IntegerProperty
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraft.world.level.chunk.LevelChunk
 *  net.minecraft.world.level.levelgen.Heightmap$Types
 *  net.minecraft.world.level.levelgen.feature.Feature
 *  net.minecraft.world.level.levelgen.feature.FeaturePlaceContext
 *  net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration
 *  net.minecraft.world.level.material.PushReaction
 *  net.neoforged.bus.api.IEventBus
 *  net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent
 *  net.neoforged.neoforge.registries.DeferredBlock
 *  net.neoforged.neoforge.registries.DeferredRegister
 *  net.neoforged.neoforge.registries.DeferredRegister$Blocks
 */
package plan.sencly;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import plan.sencly.Machine;
import plan.sencly.MachineBlock;
import plan.sencly.OreCell;
import plan.sencly.Production;
import plan.sencly.Sencly;

final class Industry {
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks((String)"sencly");
    static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create((ResourceKey)Registries.BLOCK_ENTITY_TYPE, (String)"sencly");
    static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create((ResourceKey)Registries.FEATURE, (String)"sencly");
    static final IntegerProperty LEGACY_RESERVE = IntegerProperty.create((String)"reserve", (int)1, (int)32);
    static final DeferredBlock<Deposit> IRON = Industry.ore("iron", Items.RAW_IRON);
    static final DeferredBlock<Deposit> COPPER = Industry.ore("copper", Items.RAW_COPPER);
    static final DeferredBlock<Deposit> COAL = Industry.ore("coal", Items.COAL);
    static final DeferredBlock<MachineBlock> MINER = Industry.machine("miner", false);
    static final DeferredBlock<MachineBlock> BELT = Industry.machine("belt", true);
    static final DeferredBlock<RefinerBlock> REFINER = Industry.refiner("refiner");
    static final Supplier<BlockEntityType<Machine>> MACHINE = TYPES.register("machine", () -> BlockEntityType.Builder.of(Machine::new, (Block[])new Block[]{(Block)MINER.get(), (Block)BELT.get()}).build(null));
    static final Supplier<BlockEntityType<Refiner>> REFINER_TYPE = TYPES.register("refiner", () -> BlockEntityType.Builder.of(Refiner::new, (Block[])new Block[]{(Block)REFINER.get()}).build(null));
    static final Supplier<BlockEntityType<OreCell>> CELL = TYPES.register("deposit", () -> BlockEntityType.Builder.of(OreCell::new, (Block[])new Block[]{(Block)IRON.get(), (Block)COPPER.get(), (Block)COAL.get()}).build(null));

    Industry() {
    }

    static void register(IEventBus iEventBus) {
        FEATURES.register("outcrop", Outcrop::new);
        BLOCKS.register(iEventBus);
        TYPES.register(iEventBus);
        FEATURES.register(iEventBus);
        iEventBus.addListener(Industry::tab);
    }

    static void tab(BuildCreativeModeTabContentsEvent buildCreativeModeTabContentsEvent) {
        String string = buildCreativeModeTabContentsEvent.getTabKey().location().toString();
        if (string.equals("minecraft:redstone_blocks")) {
            buildCreativeModeTabContentsEvent.accept((ItemLike)MINER.get());
            buildCreativeModeTabContentsEvent.accept((ItemLike)BELT.get());
            buildCreativeModeTabContentsEvent.accept((ItemLike)REFINER.get());
            buildCreativeModeTabContentsEvent.accept((ItemLike)Sencly.TERMINAL.get());
        }
        if (string.equals("minecraft:natural_blocks")) {
            buildCreativeModeTabContentsEvent.accept((ItemLike)COPPER.get());
            buildCreativeModeTabContentsEvent.accept((ItemLike)IRON.get());
            buildCreativeModeTabContentsEvent.accept((ItemLike)COAL.get());
        }
    }

    private static DeferredBlock<MachineBlock> machine(String string, boolean bl) {
        DeferredBlock deferredBlock = BLOCKS.registerBlock(string, properties -> new MachineBlock((BlockBehaviour.Properties)properties, bl), BlockBehaviour.Properties.of().strength(1.6f, 4.0f).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
        Sencly.ITEMS.registerSimpleBlockItem((Holder)deferredBlock);
        return deferredBlock;
    }

    private static DeferredBlock<RefinerBlock> refiner(String id) {
        DeferredBlock<RefinerBlock> block = BLOCKS.registerBlock(id, properties -> new RefinerBlock((BlockBehaviour.Properties)properties), BlockBehaviour.Properties.of().strength(1.6f, 4.0f).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
        Sencly.ITEMS.registerSimpleBlockItem((Holder)block);
        return block;
    }

    private static DeferredBlock<Deposit> ore(String string, Item item) {
        DeferredBlock deferredBlock = BLOCKS.registerBlock(string + "_deposit", properties -> new Deposit((BlockBehaviour.Properties)properties, item), BlockBehaviour.Properties.of().strength(3.0f, 3.0f).sound(SoundType.STONE).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));
        Sencly.ITEMS.registerSimpleBlockItem((Holder)deferredBlock);
        return deferredBlock;
    }

    static Map<Deposit, BlockPos> scan(ServerLevel serverLevel, BlockPos blockPos) {
        LinkedHashMap<Deposit, BlockPos> linkedHashMap = new LinkedHashMap<Deposit, BlockPos>();
        Production production = Production.get((Level)serverLevel);
        int n = blockPos.getX();
        int n2 = blockPos.getZ();
        for (int i = n - 64 >> 4; i <= n + 64 >> 4; ++i) {
            for (int j = n2 - 64 >> 4; j <= n2 + 64 >> 4; ++j) {
                LevelChunk levelChunk = serverLevel.getChunkSource().getChunkNow(i, j);
                if (levelChunk == null) continue;
                BlockPos.MutableBlockPos mutableBlockPos = new BlockPos.MutableBlockPos();
                for (int k = i * 16; k < i * 16 + 16; ++k) {
                    for (int i2 = j * 16; i2 < j * 16 + 16; ++i2) {
                        if ((k - n) * (k - n) + (i2 - n2) * (i2 - n2) > 4096) continue;
                        int n3 = levelChunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, k & 0xF, i2 & 0xF);
                        mutableBlockPos.set(k, n3, i2);
                        Object object = levelChunk.getBlockState((BlockPos)mutableBlockPos).getBlock();
                        if (!(object instanceof Deposit)) continue;
                        Deposit deposit = (Deposit)((Object)object);
                        BlockEntity blockEntity = serverLevel.getBlockEntity((BlockPos)mutableBlockPos);
                        if (blockEntity instanceof OreCell && ((OreCell)((Object)(object = (OreCell)blockEntity))).left(production, serverLevel.getGameTime()) == 0 || (object = (BlockPos)linkedHashMap.get((Object)deposit)) != null && !(mutableBlockPos.distSqr((Vec3i)blockPos) < object.distSqr((Vec3i)blockPos))) continue;
                        linkedHashMap.put(deposit, mutableBlockPos.immutable());
                    }
                }
            }
        }
        return linkedHashMap;
    }

    static void survey(ServerPlayer serverPlayer) {
        if (serverPlayer.getCooldowns().isOnCooldown((Item)Sencly.TERMINAL.get())) {
            return;
        }
        serverPlayer.getCooldowns().addCooldown((Item)Sencly.TERMINAL.get(), 20);
        Map<Deposit, BlockPos> map = Industry.scan(serverPlayer.serverLevel(), serverPlayer.blockPosition());
        if (map.isEmpty()) {
            Sencly.tell(serverPlayer, "64 \u683c\u5185\u672a\u53d1\u73b0\u9732\u5929\u77ff\u3002\u8bd5\u7740\u524d\u5f80\u4e3b\u4e16\u754c\u7684\u65b0\u5e73\u539f\u6216\u6c99\u6f20\u3002");
        }
        map.forEach((deposit, blockPos) -> Sencly.tell(serverPlayer, deposit.getName().getString() + "  " + blockPos.toShortString()));
    }

    static final class Deposit
    extends Block
    implements EntityBlock {
        final Item material;

        public OreCell newBlockEntity(BlockPos blockPos, BlockState blockState) {
            return new OreCell(blockPos, blockState);
        }

        Deposit(BlockBehaviour.Properties properties, Item item) {
            super(properties);
            this.material = item;
            this.registerDefaultState((BlockState)this.defaultBlockState().setValue((Property)LEGACY_RESERVE, (Comparable)Integer.valueOf(32)));
        }

        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(new Property[]{LEGACY_RESERVE});
        }
    }

    static final class Outcrop
    extends Feature<NoneFeatureConfiguration> {
        Outcrop() {
            super(NoneFeatureConfiguration.CODEC);
        }

        public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> featurePlaceContext) {
            WorldGenLevel worldGenLevel = featurePlaceContext.level();
            RandomSource randomSource = featurePlaceContext.random();
            for (int i = 0; i < 4; ++i) {
                int n;
                int n2;
                int n3 = (featurePlaceContext.origin().getX() & 0xFFFFFFF0) + 3 + randomSource.nextInt(10);
                if (!this.ground(worldGenLevel.getBlockState(new BlockPos(n3, n2 = worldGenLevel.getHeight(Heightmap.Types.WORLD_SURFACE_WG, n3, n = (featurePlaceContext.origin().getZ() & 0xFFFFFFF0) + 3 + randomSource.nextInt(10)) - 1, n)))) continue;
                int n4 = randomSource.nextInt(5);
                Deposit deposit = (Deposit)((Object)(n4 < 2 ? COPPER : (n4 < 4 ? IRON : COAL)).get());
                int n5 = 0;
                for (int j = -2; j <= 2; ++j) {
                    for (int k = -2; k <= 2; ++k) {
                        BlockPos blockPos;
                        BlockState blockState;
                        int n6;
                        if (j * j + k * k > 1 + randomSource.nextInt(5) || Math.abs((n6 = worldGenLevel.getHeight(Heightmap.Types.WORLD_SURFACE_WG, n3 + j, n + k) - 1) - n2) > 1 || !this.ground(blockState = worldGenLevel.getBlockState(blockPos = new BlockPos(n3 + j, n6, n + k)))) continue;
                        worldGenLevel.setBlock(blockPos, deposit.defaultBlockState(), 2);
                        ++n5;
                    }
                }
                if (n5 <= 0) continue;
                return true;
            }
            return false;
        }

        private boolean ground(BlockState blockState) {
            return blockState.is(Blocks.GRASS_BLOCK) || blockState.is(Blocks.DIRT) || blockState.is(Blocks.STONE) || blockState.is(Blocks.SAND) || blockState.is(Blocks.RED_SAND) || blockState.is(Blocks.GRAVEL) || blockState.is(Blocks.PODZOL) || blockState.is(Blocks.COARSE_DIRT) || blockState.is(Blocks.TERRACOTTA) || blockState.is(Blocks.SNOW_BLOCK) || blockState.is(Blocks.MYCELIUM) || blockState.is(Blocks.MUD) || blockState.is(Blocks.GRANITE) || blockState.is(Blocks.ANDESITE) || blockState.is(Blocks.DIORITE);
        }
    }
}

