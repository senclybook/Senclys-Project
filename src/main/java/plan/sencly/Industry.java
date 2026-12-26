package plan.sencly;

import static plan.sencly.Words.tr;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

final class Industry {
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("sencly");
    static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,"sencly");
    static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE,"sencly");
    static final IntegerProperty LEGACY_RESERVE = IntegerProperty.create("reserve",1,32);
    static final DeferredBlock<Deposit> IRON=ore("iron",Items.RAW_IRON);
    static final DeferredBlock<Deposit> COPPER=ore("copper",Items.RAW_COPPER);
    static final DeferredBlock<Deposit> COAL=ore("coal",Items.COAL);
    static final DeferredBlock<Deposit> REDSTONE=ore("redstone",Items.REDSTONE);
    // Resolve the optional companion's item only after item registration. No satellite classes in core.
    static final ResourceLocation RAW_TITANIUM=ResourceLocation.parse("sencly_stellaris:raw_titanium");
    static final DeferredBlock<Deposit> TITANIUM=ore("titanium",()->BuiltInRegistries.ITEM.get(RAW_TITANIUM));
    static final DeferredBlock<Deposit> BAND=ore("banded",()->ProductionParts.item("banded_ore"));
    static final DeferredBlock<Deposit> NICKEL=ore("sulfide",()->ProductionParts.item("nickel_sulfide"));
    static final DeferredBlock<Deposit> IRONSAND=ore("ironsand",()->ProductionParts.item("titaniferous_sand"));
    static final DeferredBlock<Deposit> GOLD=ore("auriferous",()->ProductionParts.item("gold_gravel"));
    static final DeferredBlock<Deposit> PRISM=ore("prism",()->ProductionParts.item("prism_schist"));
    static final DeferredBlock<Deposit> FIRE_ICE=ore("fire_ice",()->ProductionParts.item("fire_ice"));
    static final DeferredBlock<Deposit> OPTICAL_GRATING=ore("optical_grating",()->ProductionParts.item("optical_grating"));
    static final DeferredBlock<Deposit> SPINIFORM=ore("spiniform",()->ProductionParts.item("spiniform_crystal"));
    static final DeferredBlock<Deposit> UNIPOLAR=ore("unipolar",()->ProductionParts.item("unipolar_magnet"));
    static final DeferredBlock<Block> GEOTHERMAL_VENT=BLOCKS.registerBlock("geothermal_vent",Block::new,
        Properties.of().strength(4.0f,8.0f).sound(SoundType.BASALT).lightLevel(s->11).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));
    private static final java.util.function.Supplier<net.minecraft.world.item.BlockItem> VENT_ITEM=
        Sencly.ITEMS.registerItem("geothermal_vent",p->ItemHints.block(GEOTHERMAL_VENT.get(),p,"geothermal_vent"));
    static final DeferredBlock<Block> METEORIC=BLOCKS.registerBlock("meteoric_ore",Block::new,
        Properties.of().strength(3.2f,5).sound(SoundType.DEEPSLATE).requiresCorrectToolForDrops());
    private static final java.util.function.Supplier<net.minecraft.world.item.BlockItem> ROCK=
        Sencly.ITEMS.registerItem("meteoric_ore",p->ItemHints.block(METEORIC.get(),p,"meteoric_ore"));
    static final DeferredBlock<Deposit> OIL=ore("oil",()->ProductionParts.item("oil_shale"));
    static final DeferredBlock<MachineBlock> MINER2=machine("miner_mk2",false);
    static final DeferredBlock<MachineBlock> ASSEMBLER=machine("assembler",false);
    static final DeferredBlock<MachineBlock> CRUSHER=machine("crusher",false);
    static final DeferredBlock<MachineBlock> MINER=machine("miner",false);
    static final DeferredBlock<MachineBlock> BELT=machine("belt",true);
    static final DeferredBlock<MachineBlock> TIMING=machine("timing_belt",true);
    static final DeferredBlock<MachineBlock> MAGLEV=machine("maglev_belt",true);
    static final DeferredBlock<MachineBlock> PACKER=machine("pair_loader",false);
    static final DeferredBlock<MachineBlock> UNPACKER=machine("pair_unloader",false);
    static final DeferredBlock<MachineBlock> MINER3=machine("miner_mk3",false);
    static final DeferredBlock<MachineBlock> SMELTER=machine("smelter",false);
    static final DeferredBlock<MachineBlock> DOCK=machine("charging_dock",false);
    static final DeferredBlock<MachineBlock> SORTER=machine("sorter",false);
    static final DeferredBlock<MachineBlock> SPLITTER=machine("splitter",false);
    static final DeferredBlock<MachineBlock> PRIORITY_SPLITTER=machine("priority_splitter",false);
    static final DeferredBlock<MachineBlock> REFINER=machine("refiner",false);
    static final Supplier<BlockEntityType<Machine>> MACHINE=TYPES.register("machine",
        ()->BlockEntityType.Builder.of(Machine::create,MINER.get(),BELT.get(),TIMING.get(),MAGLEV.get(),PACKER.get(),UNPACKER.get(),MINER3.get(),SMELTER.get(),SPLITTER.get(),PRIORITY_SPLITTER.get(),SORTER.get(),CRUSHER.get(),MINER2.get(),ASSEMBLER.get(),DOCK.get(),REFINER.get()).build(null));

    static final Supplier<BlockEntityType<OreCell>> CELL=TYPES.register("deposit",
        ()->BlockEntityType.Builder.of(OreCell::new,IRON.get(),COPPER.get(),COAL.get(),REDSTONE.get(),TITANIUM.get(),BAND.get(),NICKEL.get(),IRONSAND.get(),GOLD.get(),OIL.get(),PRISM.get(),FIRE_ICE.get(),OPTICAL_GRATING.get(),SPINIFORM.get(),UNIPOLAR.get()).build(null));

    static void register(IEventBus bus) {
        BundleStation.init();
        FEATURES.register("outcrop",Outcrop::new);
        BLOCKS.register(bus);
        TYPES.register(bus);
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent e) ->
            e.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,
                MACHINE.get(), (machine, side) -> machine instanceof Assembler a ? a.power : machine.drive));
        FEATURES.register(bus);
    }

    private static DeferredBlock<MachineBlock> machine(String id,boolean belt) {
        var block=BLOCKS.registerBlock(id,p->id.equals("crusher") ? new MachineBlock.Crusher(p) : new MachineBlock(p,belt),
            Properties.of().strength(1.6f,4).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
        Sencly.ITEMS.registerItem(id, p -> ItemHints.block(block.get(), p, id));
        return block;
    }

    private static DeferredBlock<Deposit> ore(String id,Item material) {
        return ore(id,()->material);
    }

    private static DeferredBlock<Deposit> ore(String id,Supplier<Item> material) {
        var block=BLOCKS.registerBlock(id+"_deposit",p->new Deposit(p,material),
            Properties.of().strength(3,3).sound(SoundType.STONE).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));
        Sencly.ITEMS.registerItem(id + "_deposit", p -> ItemHints.block(block.get(), p, id + "_deposit"));
        return block;
    }

    static final class Deposit extends Block implements EntityBlock {
        @Override public OreCell newBlockEntity(BlockPos pos,BlockState state) { return new OreCell(pos,state); }
        private final Supplier<Item> material;
        Item material() { return material.get(); }
        Deposit(Properties p,Supplier<Item> material) {
            super(p);
            this.material=material;
            registerDefaultState(defaultBlockState().setValue(LEGACY_RESERVE,32));
        }
        @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder context) {
            // Breaking a depleted cell must not create a final extra unit after extraction.
            var world=context.getLevel();
            if(context.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof OreCell cell){
                if(cell.left(Production.get(world),world.getGameTime())==0)return List.of();
                return super.getDrops(state,context).stream().map(s->SampleOrigin.harvest(world,cell,s)).toList();
            }
            return super.getDrops(state,context);
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(LEGACY_RESERVE); }
    }

    // A single patch is always one mineral. Confine all writes to the decorating chunk.
    static final class Outcrop extends Feature<NoneFeatureConfiguration> {
        Outcrop() { super(NoneFeatureConfiguration.CODEC); }
        @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
            var level=ctx.level();
            var rng=ctx.random();
            // Sample a few sites so coasts and rough terrain can still get surface minerals.
            for(int attempt=0;attempt<4;attempt++) {
                int x=(ctx.origin().getX() & ~15)+3+rng.nextInt(10);
                int z=(ctx.origin().getZ() & ~15)+3+rng.nextInt(10);
                int y=level.getHeight(Heightmap.Types.WORLD_SURFACE_WG,x,z)-1;
                if(!ground(level.getBlockState(new BlockPos(x,y,z)))) continue;
                int roll=rng.nextInt(32);
                Deposit ore=(roll<8?COPPER:roll<16?IRON:roll<21?COAL:roll<24?REDSTONE:
                    roll<27?BAND:roll<29?NICKEL:roll<30?GOLD:OIL).get();
                int placed=0;
                for(int dx=-2;dx<=2;dx++) for(int dz=-2;dz<=2;dz++) {
                    if(dx*dx+dz*dz>1+rng.nextInt(5)) continue;
                    int h=level.getHeight(Heightmap.Types.WORLD_SURFACE_WG,x+dx,z+dz)-1;
                    if(Math.abs(h-y)>1) continue;
                    BlockPos pos=new BlockPos(x+dx,h,z+dz);
                    var state=level.getBlockState(pos);
                    if(!ground(state)) continue;
                    level.setBlock(pos,ore.defaultBlockState(),2);
                    placed++;
                }
                if(placed>0) return true;
            }
            return false;
        }
        private boolean ground(BlockState state) {
            return state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.DIRT)||state.is(Blocks.STONE)||
                state.is(Blocks.SAND)||state.is(Blocks.RED_SAND)||state.is(Blocks.GRAVEL)||
                state.is(Blocks.PODZOL)||state.is(Blocks.COARSE_DIRT)||state.is(Blocks.TERRACOTTA)||
                state.is(Blocks.SNOW_BLOCK)||state.is(Blocks.MYCELIUM)||state.is(Blocks.MUD)||
                state.is(Blocks.GRANITE)||state.is(Blocks.ANDESITE)||state.is(Blocks.DIORITE);
        }
    }

    // Player-initiated only. Never create or force-load chunks to answer a scan.
    static final int SURVEY_RADIUS = 96;

    static Map<Deposit,BlockPos> scan(ServerLevel level,BlockPos origin) {
        return scan(level,origin,SURVEY_RADIUS,Production.get(level));
    }

    static Map<Deposit,BlockPos> scan(net.minecraft.world.level.Level level,BlockPos origin,int radius,Production rules) {
        Map<Deposit,BlockPos> found=new LinkedHashMap<>();
        int ox=origin.getX(), oz=origin.getZ();
        long now=level.getGameTime();
        long limitSq=(long)radius*radius;
        for(int cx=(ox-radius)>>4;cx<=(ox+radius)>>4;cx++) for(int cz=(oz-radius)>>4;cz<=(oz+radius)>>4;cz++) {
            var chunk=level.getChunkSource().getChunkNow(cx,cz);
            if(chunk==null) continue;
            for(var pos:chunk.getBlockEntitiesPos()) {
                long dx=pos.getX()-ox, dz=pos.getZ()-oz;
                if(dx*dx+dz*dz>limitSq || !level.getWorldBorder().isWithinBounds(pos)) continue;
                if(!(chunk.getBlockState(pos).getBlock() instanceof Deposit d)) continue;
                var be=chunk.getBlockEntity(pos,net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.CHECK);
                if(be instanceof OreCell c && (c.isRemoved() || c.left(rules,now)<=0)) continue;
                var old=found.get(d);
                if(old==null || pos.distSqr(origin)<old.distSqr(origin)) found.put(d,pos.immutable());
            }
        }
        return found;
    }

    static net.minecraft.network.chat.Component compass(int dx,int dz) {
        if(dx==0 && dz==0) return tr("ore.here");
        double angle=Math.toDegrees(Math.atan2(dz,dx));
        if(angle<0) angle+=360;
        return tr("bearing."+(((int)Math.floor((angle+22.5)/45.0)+2)&7));
    }

    static void survey(ServerPlayer p) {
        if(p.getCooldowns().isOnCooldown(Sencly.TERMINAL.get())) return;
        p.getCooldowns().addCooldown(Sencly.TERMINAL.get(),20);
        var level=p.serverLevel();
        var origin=p.blockPosition();
        var rules=Production.get(level);
        var found=scan(level,origin);
        if(found.isEmpty()) {
            Sencly.tell(p,tr("ore.absent",SURVEY_RADIUS,tr(level.dimension()==net.minecraft.world.level.Level.OVERWORLD
                ?"ore.plains":"ore.frontier")));
            return;
        }
        plan.sencly.research.Research.record(level,plan.sencly.research.Research.teamId(p),"mineral_scan");
        long now=level.getGameTime();
        found.entrySet().stream()
            .sorted(java.util.Comparator.comparingDouble(e->e.getValue().distSqr(origin)))
            .forEach(entry->{
                var ore=entry.getKey();
                var pos=entry.getValue();
                int dx=pos.getX()-origin.getX(), dz=pos.getZ()-origin.getZ();
                int dist=(int)Math.round(Math.hypot(dx,dz));
                var line=tr("ore.locate",ore.getName(),compass(dx,dz),dist,pos.toShortString());
                if(level.getBlockEntity(pos) instanceof OreCell c) line.append(" · ").append(c.display(rules,now));
                Sencly.tell(p,line);
            });
    }
}
