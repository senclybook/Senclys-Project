package plan.senclydocks;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import plan.senclydocks.SiteReadout.*;
import static plan.senclydocks.SiteReadout.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import plan.sencly.multiblock.MultiblockBlueprint;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.*;
import net.neoforged.neoforge.event.level.ChunkEvent;

/** Appearance-only client extension. Read only the controller's synchronized client state. */
@Mod(value=FreightFinish.ID,dist=Dist.CLIENT)
@EventBusSubscriber(modid=FreightFinish.ID,value=Dist.CLIENT)
public final class FreightFinish {
    static final String ID="sencly_docks";
    private static final Direction[] H={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    private static final ModelProperty<BakedModel> OVERRIDE=new ModelProperty<>();
    private static final ConcurrentLinkedQueue<Long> sightings=new ConcurrentLinkedQueue<>();
    private static final Set<Long> known=new HashSet<>();
    private static final Map<Long,Station> rendered=new HashMap<>();
    private static volatile Long2ObjectOpenHashMap<Skin> view=new Long2ObjectOpenHashMap<>();
    private static volatile Catalog catalog=new Catalog(Map.of(),Set.of(),Map.of(),new int[0]);
    private static final Map<Long,Drive> drives=new HashMap<>();
    private static final class Drive {
        volatile boolean running;
        final Set<Long> sections=new HashSet<>();
        final Set<Long> occupied=new HashSet<>();
        void change(Minecraft mc,boolean moving){
            if(moving==running)return;
            running=moving;
            for(long s:sections)mc.levelRenderer.setSectionDirty(SectionPos.x(s),SectionPos.y(s),SectionPos.z(s));
        }
    }
    private static Catalog last;
    private static ClientLevel world;
    private static int ticks;
    private record Cell(int x,int y,int z,Block block,int normal,int[] codes){}
    private record Catalog(Map<Pattern,List<Cell>> patterns, Set<String> sources, Map<Integer,BakedModel> baked,int[] motion){}
    private record Skin(Block block,Direction outward,BakedModel full,BakedModel flush,Drive drive,BakedModel liveFull,BakedModel liveFlush){}
    private static ModelResourceLocation ref(int index){
        return ModelResourceLocation.standalone(ResourceLocation.parse(ID+":block/dock/p"+index));
    }
    private static int number(String s){return Integer.parseInt(s);}
    @SubscribeEvent public static void register(ModelEvent.RegisterAdditional event){
        var patterns=new HashMap<Pattern,List<Cell>>();
        var sources=new HashSet<String>(controllers());
        int[] motion;
        try(var src=new BufferedReader(new InputStreamReader(Objects.requireNonNull(FreightFinish.class.getResourceAsStream("/docks.txt")),StandardCharsets.UTF_8))){
            int count=number(src.readLine());
            motion=Arrays.stream(src.readLine().split(" ")).mapToInt(FreightFinish::number).toArray();
            if(motion.length!=count)throw new IllegalStateException("Invalid lighting table");
            for(int i=0;i<count;i++)event.register(ref(i));
            for(String line;(line=src.readLine())!=null;){
                String[] col=line.split(" ");
                var key=new Pattern(col[0],number(col[1]));
                var block=BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(col[5])).orElseThrow();
                int[] models=new int[8];for(int i=0;i<8;i++)models[i]=number(col[7+i]);
                var c=new Cell(number(col[2]),number(col[3]),number(col[4]),block,number(col[6]),models);
                patterns.computeIfAbsent(key,ignored->new ArrayList<>()).add(c);
                sources.add(col[5]);
            }
        }catch(IOException ex){throw new UncheckedIOException(ex);}
        catalog=new Catalog(patterns,sources,Map.of(),motion);
    }
    @SubscribeEvent public static void bake(ModelEvent.ModifyBakingResult event) {
        var models=event.getModels();var data=catalog;
        var parts=new HashMap<Integer,BakedModel>();
        for(int i=0;i<data.motion.length;i++)parts.put(i,Objects.requireNonNull(models.get(ref(i)),ref(i).toString()));
        for(var key:List.copyOf(models.keySet())){
            String path=key.id().toString();
            if(data.sources.contains(path)&&!key.variant().equals("inventory")){
                models.put(key,new Facade(models.get(key),controllers().contains(path)));
            }
        }
        catalog=new Catalog(data.patterns,data.sources,Map.copyOf(parts),data.motion);
    }
    private static class Facade extends BakedModelWrapper<BakedModel> {
        final boolean controller;
        Facade(BakedModel base,boolean controller){super(base);this.controller=controller;}
        @Override public ModelData getModelData(BlockAndTintGetter w,BlockPos pos,BlockState s,ModelData data){
            if(controller){sightings.add(pos.asLong());return super.getModelData(w,pos,s,data);}
            var node=view.get(pos.asLong());
            if(node==null||s.getBlock()!=node.block)return super.getModelData(w,pos,s,data);
            boolean open=node.full==node.flush||w.getBlockState(pos.relative(node.outward)).isAir();
            var model=node.drive.running?(open?node.liveFull:node.liveFlush):(open?node.full:node.flush);
            return ModelData.of(OVERRIDE,model);
        }
        @Override public List<BakedQuad> getQuads(BlockState s,Direction side,RandomSource rand,ModelData d,RenderType layer){
            var m=d.get(OVERRIDE);
            return m==null?super.getQuads(s,side,rand,d,layer):m.getQuads(s,side,rand,ModelData.EMPTY,layer);
        }
        @Override public ChunkRenderTypeSet getRenderTypes(BlockState s,RandomSource rand,ModelData d){
            var m=d.get(OVERRIDE);
            return m==null?super.getRenderTypes(s,rand,d):m.getRenderTypes(s,rand,ModelData.EMPTY);
        }
    }
    @SubscribeEvent public static void load(ChunkEvent.Load e){
        if(e.getChunk() instanceof LevelChunk chunk&&chunk.getLevel() instanceof ClientLevel)
            for(var entry:chunk.getBlockEntities().entrySet())if(controllers().contains(name(entry.getValue().getBlockState())))sightings.add(entry.getKey().asLong());
    }
    private static void bind(Long2ObjectOpenHashMap<Skin> cells,BlockPos front,Station s,Catalog data){
        var drive=drives.get(front.asLong());
        drive.sections.clear();
        for(var cell:data.patterns.getOrDefault(s.pattern(),List.of())){
            int t=s.turn();
            var full=data.baked.get(cell.codes[t*2]);
            var flush=data.baked.get(cell.codes[t*2+1]);
            if(full==null||flush==null)continue;
            BlockPos p=offset(front,cell.x,cell.y,cell.z,t);
            drive.occupied.add(SectionPos.asLong(p));
            var runningFull=data.baked.get(data.motion[cell.codes[t*2]]);
            var runningFlush=data.baked.get(data.motion[cell.codes[t*2+1]]);
            if(runningFull!=full||runningFlush!=flush)drive.sections.add(SectionPos.asLong(p));
            cells.put(p.asLong(),new Skin(cell.block,cell.normal==4?Direction.UP:H[(cell.normal+t)&3],full,flush,drive,runningFull,runningFlush));
        }
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post ev){
        var mc=Minecraft.getInstance();var level=mc.level;
        if(level!=world){
            world=level;known.clear();rendered.clear();drives.clear();
            view=new Long2ObjectOpenHashMap<>();
            if(level==null)sightings.clear();
            ticks=0;
        }
        if(level==null||++ticks%5!=0)return;
        for(Long key;(key=sightings.poll())!=null;)known.add(key);
        var data=catalog;
        if(data.baked.isEmpty())return;
        boolean reload=data!=last;last=data;
        var dirty=new HashSet<Long>();
        var it=known.iterator();
        while(it.hasNext()){
            long key=it.next();var at=BlockPos.of(key);
            var state=level.hasChunkAt(at)?level.getBlockState(at):null;
            String id=state==null?"":name(state);
            boolean present=controllers().contains(id);
            if(!present)it.remove();
            var prev=rendered.get(key);
            var next=present?inspect(level,at,state,id,reload?null:prev):null;
            if(next!=null&&!data.patterns.containsKey(next.pattern()))next=null;
            if(next!=null){
                var drive=drives.computeIfAbsent(key,k->new Drive());
                drive.change(mc,running(level,at,state,id));
            }
            if(!Objects.equals(prev,next)||(reload&&next!=null)){
                dirty.add(key);
                if(next==null)rendered.remove(key);else rendered.put(key,next);
            }
        }
        if(dirty.isEmpty())return;
        // Publish a stable snapshot to the render workers. A work lamp change never rebuilds the map.
        var sections=new HashSet<Long>();
        var cells=new Long2ObjectOpenHashMap<Skin>(view);
        var affected=new HashSet<Drive>();
        for(long key:dirty){
            var drive=drives.get(key);
            if(drive!=null){
                affected.add(drive);sections.addAll(drive.occupied);drive.occupied.clear();
                if(!rendered.containsKey(key))drives.remove(key);
            }
        }
        cells.values().removeIf(v->affected.contains(v.drive));
        for(long key:dirty)if(rendered.containsKey(key)){
            bind(cells,BlockPos.of(key),rendered.get(key),data);
            sections.addAll(drives.get(key).occupied);
        }
        view=cells;
        for(long s:sections)mc.levelRenderer.setSectionDirty(SectionPos.x(s),SectionPos.y(s),SectionPos.z(s));
    }

    private static boolean running(ClientLevel level,BlockPos at,BlockState state,String id){
        if(id.equals(MultiblockBlueprint.ARTIFICIAL_STAR.controllerId())){
            // A charged buffer can keep the output lamp on even with the reactor shut down.
            var star=level.getBlockEntity(at);
            if(star==null)return false;
            var tag=star.getUpdateTag(level.registryAccess());
            if(tag.contains("CoreGenerating"))return tag.getBoolean("CoreGenerating");
        }
        // Other machines and older cores publish only the general work lamp.
        var action=state.getBlock().getStateDefinition().getProperty("working");
        return action!=null&&Boolean.TRUE.equals(state.getValue(action));
    }
}
