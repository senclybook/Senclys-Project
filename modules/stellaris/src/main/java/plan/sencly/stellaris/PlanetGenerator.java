package plan.sencly.stellaris;

import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import plan.sencly.*;
import plan.sencly.SectorAtlas.*;

/** Dimension JSON stores only the fixed slot. The per-save identity is bound on the server thread. */
public final class PlanetGenerator extends ChunkGenerator {
    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> TYPES=
        DeferredRegister.create(Registries.CHUNK_GENERATOR,"sencly_stellaris");
    private static final MapCodec<PlanetGenerator> CODEC=RecordCodecBuilder.mapCodec(i->i.group(
        Codec.intRange(1,SectorAtlas.SLOTS).fieldOf("slot").forGetter(g->g.slot),
        BiomeSource.CODEC.fieldOf("biome_source").forGetter(g->g.biomeSource)
    ).apply(i,PlanetGenerator::new));
    static void register(IEventBus bus){
        TYPES.register("planet",()->CODEC);TYPES.register(bus);
        PlanetStructures.register();
        NeoForge.EVENT_BUS.addListener((LevelEvent.Load e)->{
            if(e.getLevel() instanceof ServerLevel level&&level.getChunkSource().getGenerator() instanceof PlanetGenerator g)
                g.attach(level);
        });
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event)->{
            for(var level:event.getServer().getAllLevels()){
                if(level.getChunkSource().getGenerator() instanceof PlanetGenerator g)g.attach(level);
            }
        });
    }
    private static final int MIN=0,HEIGHT=384;
    private final int slot;
    private volatile Planet planet;
    private final EnumMap<Vein,BlockState> deposits=new EnumMap<>(Vein.class);
    PlanetGenerator(int id,BiomeSource biomes){super(biomes);slot=id;}
    private void attach(ServerLevel level){
        if(planet!=null)return;
        if(!level.dimension().location().toString().equals(SectorAtlas.dimension(slot)))
            throw new IllegalStateException("Planet slot "+slot+" has the wrong dimension key");
        var server=level.getServer();
        if(server.overworld()==null||!server.isSameThread())return;
        var seed=GalaxyData.usableFlightSeed(server);
        if(seed.isEmpty())return;
        for(Vein vein:Vein.values()){
            var block=BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(vein.block())).orElseThrow();
            deposits.put(vein,block.defaultBlockState());
        }
        planet=WorldAtlas.bind(server,seed.getAsLong()).slot(slot);
    }
    @Override protected MapCodec<? extends ChunkGenerator> codec(){return CODEC;}
    @Override public int getMinY(){return MIN;}
    @Override public int getGenDepth(){return HEIGHT;}
    @Override public int getSeaLevel(){return PlanetSurface.SEA;}
    @Override public void spawnOriginalMobs(WorldGenRegion region){}
    @Override public void applyCarvers(WorldGenRegion region,long seed,RandomState state,BiomeManager manager,
                                      StructureManager structures,ChunkAccess chunk,GenerationStep.Carving phase){}
    @Override public void buildSurface(WorldGenRegion region,StructureManager structures,RandomState rng,ChunkAccess chunk){}
    @Override public void applyBiomeDecoration(WorldGenLevel world,ChunkAccess chunk,StructureManager structures){
        PlanetStructures.decorate(world,chunk,planet);
    }
    @Override public void createStructures(RegistryAccess access,ChunkGeneratorStructureState state,StructureManager manager,
            ChunkAccess chunk,StructureTemplateManager templates){}
    @Override public void addDebugScreenInfo(List<String> text,RandomState state,BlockPos pos){
        var p=planet;if(p!=null)text.add(p.code()+" | "+p.landscape()+" | "+p.kelvin()+" K");
    }
    private record Column(Planet p,int height,int surface,int tint,BlockState deposit){
        int top(){return surface+(deposit==null?0:1);}
        BlockState block(int y){
            if(y==surface+1&&deposit!=null)return deposit;
            if(y>surface)return Blocks.AIR.defaultBlockState();
            if(y==0)return Blocks.BEDROCK.defaultBlockState();
            int d=height-y;
            if(d<0)return (p.landscape()==Landscape.GLACIER?Blocks.ICE:Blocks.WATER).defaultBlockState();
            if(d>11)return (y<23?Blocks.DEEPSLATE:Blocks.STONE).defaultBlockState();
            return switch(p.landscape()){
                case GLACIER -> d==0?Blocks.SNOW_BLOCK.defaultBlockState():
                    (d<7?Blocks.PACKED_ICE:Blocks.CALCITE).defaultBlockState();
                case MESA -> (d==0?Blocks.RED_SAND:y%7<2?Blocks.YELLOW_TERRACOTTA:
                    y%7==3?Blocks.BROWN_TERRACOTTA:Blocks.ORANGE_TERRACOTTA).defaultBlockState();
                case RIFT -> (d==0&&tint==0?Blocks.RED_TERRACOTTA:d<3?Blocks.TERRACOTTA:
                    y%5==0?Blocks.TUFF:Blocks.GRANITE).defaultBlockState();
                case SALT -> (d<2?(tint==0?Blocks.DIORITE:Blocks.CALCITE):d==3?Blocks.CLAY:Blocks.SANDSTONE).defaultBlockState();
                case BASALT -> (d<2&&tint==0?Blocks.SMOOTH_BASALT:y%6<2?Blocks.BLACKSTONE:Blocks.BASALT).defaultBlockState();
                case TUNDRA -> (d==0&&height>PlanetSurface.SEA?Blocks.MOSS_BLOCK:d<3?Blocks.COARSE_DIRT:Blocks.TUFF).defaultBlockState();
                default -> Blocks.STONE.defaultBlockState();
            };
        }
    }
    private Column column(int x,int z){
        var profile=planet;
        if(profile==null)throw new IllegalStateException("Unbound flight chart for planet "+slot);
        int h=PlanetSurface.height(profile,x,z);
        int surface=PlanetSurface.hasWater(profile)?Math.max(h,PlanetSurface.SEA):h;
        var vein=PlanetSurface.vein(profile,x,z);
        int tint=(int)(PlanetSurface.field(profile.terrain(),x,z)&7);
        return new Column(profile,h,surface,tint,vein==null||surface>h?null:deposits.get(vein));
    }
    @Override public int getBaseHeight(int x,int z,Heightmap.Types type,LevelHeightAccessor bounds,RandomState rng){
        if(planet==null)return PlanetSurface.LANDING_Y+1;
        var c=column(x,z);
        if(c.height<c.surface&&!type.isOpaque().test(c.block(c.surface)))return c.height+1;
        return c.top()+1;
    }
    @Override public NoiseColumn getBaseColumn(int x,int z,LevelHeightAccessor bounds,RandomState rng){
        var c=column(x,z);
        var array=new BlockState[c.top()+1];
        for(int y=0;y<array.length;y++)array[y]=c.block(y);
        return new NoiseColumn(MIN,array);
    }
    @Override public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender,RandomState rng,StructureManager structures,ChunkAccess chunk){
        BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        var origin=chunk.getPos();
        for(int i=0;i<16;i++)for(int k=0;k<16;k++){
            int x=origin.getMinBlockX()+i,z=origin.getMinBlockZ()+k;
            var c=column(x,z);
            for(int y=0;y<=c.top();y++)chunk.setBlockState(pos.set(x,y,z),c.block(y),false);
            if(c.deposit!=null&&c.deposit.getBlock() instanceof EntityBlock block){
                var cell=block.newBlockEntity(pos.immutable(),c.deposit);
                if(cell!=null)chunk.setBlockEntity(cell);
            }
        }
        Heightmap.primeHeightmaps(chunk,EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG,Heightmap.Types.OCEAN_FLOOR_WG));
        return CompletableFuture.completedFuture(chunk);
    }
}
