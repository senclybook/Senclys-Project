package plan.sencly;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ChunkTicketLevelUpdatedEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Only belts with work get a scheduled pulse. Visual changes are batched separately per chunk. */
@EventBusSubscriber(modid="sencly")
public final class BeltFlow {
    private BeltFlow(){}
    private static final Map<ServerLevel,Clock> clocks=new IdentityHashMap<>();
    static final class State{
        long due=Long.MAX_VALUE;
        boolean sleeping,running;
        int stalled;
        BlockPos watching;
    }
    private static final class Clock{
        final TreeMap<Long,LinkedHashSet<Machine>> pulses=new TreeMap<>();
        final Long2ObjectOpenHashMap<ReferenceOpenHashSet<Machine>> waiting=new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<Set<BlockPos>> borders=new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<LogisticsTower.TowerBE> ports=new Long2ObjectOpenHashMap<>();
        long last=Long.MIN_VALUE;
        boolean processing;

        void cancel(Machine belt){
            var s=belt.flow;
            if(s.due!=Long.MAX_VALUE){
                var group=pulses.get(s.due);
                if(group!=null&&group.remove(belt)&&group.isEmpty())pulses.remove(s.due);
                s.due=Long.MAX_VALUE;
            }
            if(s.watching!=null){
                long key=s.watching.asLong();
                var group=waiting.get(key);
                if(group!=null&&group.remove(belt)&&group.isEmpty()){
                    waiting.remove(key);
                    long chunk=ChunkPos.asLong(s.watching);
                    var edge=borders.get(chunk);
                    if(edge!=null&&edge.remove(s.watching)&&edge.isEmpty())borders.remove(chunk);
                }
                s.watching=null;
            }
            s.sleeping=false;
        }
        void schedule(Machine belt,long earliest){
            var s=belt.flow;
            if(s.running||belt.isRemoved())return;
            long due=earliest;
            while(!TransportClock.due(due,belt.rate))due++;
            if(s.due<=due)return;
            cancel(belt);
            if(belt.cargo.isEmpty()&&belt.head.isEmpty()&&!belt.extract){s.sleeping=true;return;}
            s.due=due;
            pulses.computeIfAbsent(due,k->new LinkedHashSet<>()).add(belt);
        }
        void watch(ServerLevel world,Machine belt,Direction side,long now){
            var s=belt.flow;
            var at=belt.getBlockPos().relative(side);
            s.sleeping=true;s.watching=at;
            waiting.computeIfAbsent(at.asLong(),k->new ReferenceOpenHashSet<>()).add(belt);
            long chunk=ChunkPos.asLong(at);
            if(chunk!=ChunkPos.asLong(belt.getBlockPos()))
                borders.computeIfAbsent(chunk,k->new HashSet<>()).add(at);
            // Non-belt endpoints (multiblock hatches, double chests, external mod inventories)
            // may change stock without firing a neighbor signal at `at`. Poll gently every 20t
            // while keeping immediate wakeups via `waiting` and 0-tick sleep on belt interiors.
            if(world.hasChunkAt(at)&&!(world.getBlockEntity(at) instanceof Machine other&&other.belt)){
                long fallback=now+20;
                while(!TransportClock.due(fallback,belt.rate))fallback++;
                s.due=fallback;
                pulses.computeIfAbsent(fallback,k->new LinkedHashSet<>()).add(belt);
            }
        }
        void signal(ServerLevel world,BlockPos pos){
            if(waiting.isEmpty())return;
            var receivers=waiting.get(pos.asLong());
            if(receivers==null)return;
            long now=world.getGameTime();
            // Detach before scheduling. A whole backed-up run can drain in the same pulse.
            for(var belt:receivers.toArray(Machine[]::new)){
                cancel(belt);
                belt.flow.stalled=0;
                schedule(belt,now+(belt.lastStep==now||last==now&&!processing?1:0));
            }
        }
        void step(ServerLevel world,Machine belt,long now){
            var s=belt.flow;
            var pos=belt.getBlockPos();
            if(belt.isRemoved()||!world.hasChunkAt(pos)||world.getBlockEntity(pos)!=belt)return;
            if(s.watching!=null)cancel(belt);
            if(!world.shouldTickBlocksAt(ChunkPos.asLong(pos))){
                schedule(belt,now+20);return;
            }
            s.running=true;
            try{belt.tick();}finally{s.running=false;}
            if(belt.isRemoved())return;
            if(belt.head.isEmpty()&&belt.cargo.isEmpty()){
                s.stalled=0;
                if(belt.extract)watch(world,belt,belt.direction().getOpposite(),now);
                else s.sleeping=true;
                return;
            }
            if(!belt.blocked)s.stalled=0;
            else if(++s.stalled>=2){
                watch(world,belt,belt.direction(),now);return;
            }
            schedule(belt,now+1);
        }
        void run(ServerLevel world){
            long now=world.getGameTime();
            if(last==now||!world.tickRateManager().runsNormally())return;
            last=now;processing=true;
            try{
                while(!pulses.isEmpty()&&pulses.firstKey()<=now){
                    var group=pulses.pollFirstEntry();
                    for(var belt:group.getValue()){
                        if(belt.flow.due!=group.getKey())continue;
                        belt.flow.due=Long.MAX_VALUE;
                        // Never replay missed steps after a chunk pause.
                        if(TransportClock.due(now,belt.rate))step(world,belt,now);
                        else schedule(belt,now+1);
                    }
                }
            }finally{processing=false;}
        }
    }
    private static Clock clock(ServerLevel level){return clocks.computeIfAbsent(level,k->new Clock());}
    static void attach(Machine belt){
        if(!(belt.getLevel() instanceof ServerLevel world)||belt.isRemoved())return;
        var driver=clock(world);
        driver.cancel(belt);belt.flow.stalled=0;
        driver.schedule(belt,world.getGameTime());
        driver.signal(world,belt.getBlockPos());
    }
    static void detach(Machine belt){
        if(!(belt.getLevel() instanceof ServerLevel world))return;
        var driver=clocks.get(world);
        if(driver!=null){driver.cancel(belt);driver.signal(world,belt.getBlockPos());}
    }
    static void signal(ServerLevel world,BlockPos changed){
        var driver=clocks.get(world);
        if(driver!=null)driver.signal(world,changed);
    }
    /** Resolve ready belt outputs before splitters consume inputs. Belt-only levels use the post hook. */
    static void beforeMachines(ServerLevel level){
        var driver=clocks.get(level);
        if(driver!=null)driver.run(level);
    }
    @SubscribeEvent public static void finishLevel(LevelTickEvent.Post event){
        if(event.getLevel() instanceof ServerLevel level)beforeMachines(level);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel level){clocks.remove(level);pending.remove(level);}
    }
    private static void resume(ServerLevel level,long chunk){
        var driver=clocks.get(level);
        if(driver==null)return;
        var positions=driver.borders.remove(chunk);
        if(positions!=null)for(var pos:positions)driver.signal(level,pos);
    }
    @SubscribeEvent public static void loaded(ChunkEvent.Load event){
        if(!(event.getLevel() instanceof ServerLevel level))return;
        long chunk=event.getChunk().getPos().toLong();
        level.getServer().execute(()->resume(level,chunk));
    }
    @SubscribeEvent public static void activated(ChunkTicketLevelUpdatedEvent event){
        // Chunks can start ticking again without a load event at simulation distance.
        if(ChunkLevel.isBlockTicking(event.getOldTicketLevel())||!ChunkLevel.isBlockTicking(event.getNewTicketLevel()))return;
        var level=event.getLevel();
        long chunk=event.getChunkPos();
        var holder=event.getChunkHolder();
        if(holder==null)return;
        level.getServer().execute(()->{
            var driver=clocks.get(level);
            if(driver==null||!driver.borders.containsKey(chunk))return;
            holder.getTickingChunkFuture().thenAcceptAsync(result->{
                if(result.isSuccess())resume(level,chunk);
            },level.getServer());
        });
    }
    static void ports(ServerLevel world,LogisticsTower.TowerBE tower,List<BlockPos> old,List<BlockPos> next){
        var driver=clock(world);
        for(var p:old){driver.ports.remove(p.asLong(),tower);driver.signal(world,p);}
        for(var p:next){driver.ports.put(p.asLong(),tower);driver.signal(world,p);}
    }
    private static int batch(ServerLevel world,BlockPos pos){
        if(!world.hasChunkAt(pos))return 0;
        var tower=world.getBlockEntity(pos) instanceof LogisticsTower.TowerBE direct?direct:clock(world).ports.get(pos.asLong());
        return tower!=null&&tower.online()?tower.transferLimit():0;
    }
    static int pullLimit(Machine belt,BlockPos from){
        var level=(ServerLevel)belt.getLevel();
        int source=batch(level,from),dest=batch(level,belt.getBlockPos().relative(belt.direction()));
        return source>0&&dest>0?Math.min(source,dest):Math.max(1,Math.max(source,dest));
    }
    static boolean forward(Machine belt,long time){
        var load=belt.head;
        if(load.getCount()<=1)return belt.push(load,time);
        var level=(ServerLevel)belt.getLevel();
        var to=belt.getBlockPos().relative(belt.direction());
        if(!level.hasChunkAt(to))return false;
        var endpoint=level.getBlockEntity(to);
        if(endpoint instanceof Machine next){
            if(!belt.push(load,time))return false;
            if(next.belt)return true;
            // A splitter or a processor accepts one physical item per successful push.
            load.shrink(1);
        }else{
            var side=endpoint instanceof AbstractFurnaceBlockEntity?Direction.UP:belt.direction().getOpposite();
            var handler=level.getCapability(Capabilities.ItemHandler.BLOCK,to,side);
            if(handler==null)return false;
            // A group from a faster tower can arrive several belts later at a slower one.
            // Cap the whole insertion, including when the helper visits several empty bays.
            int limit=batch(level,to);
            int offered=limit>0?Math.min(limit,load.getCount()):load.getCount();
            var rest=ItemHandlerHelper.insertItemStacked(handler,load.copyWithCount(offered),false);
            int accepted=offered-rest.getCount();
            if(accepted<=0)return false;
            belt.delivered(true);
            if(accepted==load.getCount())return true;
            load.shrink(accepted);
        }
        belt.sync();
        return false;
    }
    private static final int LIMIT=512;
    private static final Map<ServerLevel,Long2ObjectOpenHashMap<ReferenceOpenHashSet<Machine>>> pending=new WeakHashMap<>();
    private static final StreamCodec<RegistryFriendlyByteBuf,Item> ITEM=ByteBufCodecs.registry(Registries.ITEM);
    private record Cell(BlockPos pos,int flags,Item tail,Item head){}
    private record Pulse(ResourceLocation dimension,ChunkPos chunk,long tick,List<Cell> cells) implements CustomPacketPayload {
        static final Type<Pulse> TYPE=new Type<>(ResourceLocation.parse("sencly:belt_flow"));
        @Override public Type<Pulse> type(){return TYPE;}
        void write(RegistryFriendlyByteBuf b){
            b.writeResourceLocation(dimension);b.writeChunkPos(chunk);b.writeLong(tick);b.writeVarInt(cells.size());
            for(var c:cells){
                b.writeByte((c.pos.getX()&15)<<4|c.pos.getZ()&15);
                b.writeShort(c.pos.getY());b.writeByte(c.flags);
                if((c.flags&16)!=0)ITEM.encode(b,c.tail);
                if((c.flags&32)!=0)ITEM.encode(b,c.head);
            }
        }
        static Pulse read(RegistryFriendlyByteBuf b){
            var key=b.readResourceLocation();var chunk=b.readChunkPos();long tick=b.readLong();
            int count=b.readVarInt();
            if(count<0||count>LIMIT)throw new IllegalArgumentException("Invalid belt count");
            var list=new ArrayList<Cell>(count);
            for(int i=0;i<count;i++){
                int xz=b.readUnsignedByte();
                var pos=chunk.getBlockAt(xz>>4,b.readShort(),xz&15);
                int flags=b.readUnsignedByte();
                Item tail=(flags&16)!=0?ITEM.decode(b):Items.AIR;
                Item head=(flags&32)!=0?ITEM.decode(b):Items.AIR;
                list.add(new Cell(pos,flags,tail,head));
            }
            return new Pulse(key,chunk,tick,list);
        }
        void apply(Level world){
            if(!world.dimension().location().equals(dimension)||!world.hasChunk(chunk.x,chunk.z))return;
            for(var cell:cells){
                if(!(world.getBlockEntity(cell.pos) instanceof Machine belt)||!belt.belt)continue;
                int f=cell.flags;
                if((f>>6)!=Integer.numberOfTrailingZeros(belt.rate)-2)continue;
                if(belt.motion==null)belt.motion=new BeltMotion();
                if(!belt.motion.accepts(tick,belt.rate))continue;
                belt.entry=Direction.from2DDataValue(f&3);
                belt.extract=(f&4)!=0;
                belt.blocked=(f&8)!=0;
                belt.cargo=cell.tail==Items.AIR?ItemStack.EMPTY:new ItemStack(cell.tail);
                belt.head=cell.head==Items.AIR?ItemStack.EMPTY:new ItemStack(cell.head);
                belt.motion.record(tick,belt.cargo,belt.head,belt.entry,belt.blocked,belt.rate);
            }
        }
    }
    static void register(RegisterPayloadHandlersEvent event){
        StreamCodec<RegistryFriendlyByteBuf,Pulse> codec=StreamCodec.ofMember(Pulse::write,Pulse::read);
        event.registrar("1").playToClient(Pulse.TYPE,codec,(msg,ctx)->msg.apply(ctx.player().level()));
    }
    static void queue(ServerLevel level,Machine belt){
        var driver=clock(level);
        belt.flow.stalled=0;
        driver.schedule(belt,level.getGameTime()+1);
        driver.signal(level,belt.getBlockPos());
        long key=ChunkPos.asLong(belt.getBlockPos());
        pending.computeIfAbsent(level,k->new Long2ObjectOpenHashMap<>())
                .computeIfAbsent(key,k->new ReferenceOpenHashSet<>()).add(belt);
    }
    static void flush(MinecraftServer server){
        if(pending.isEmpty())return;
        for(var level:server.getAllLevels()){
            var groups=pending.remove(level);
            if(groups==null)continue;
            for(var row:groups.long2ObjectEntrySet()){
                var chunk=new ChunkPos(row.getLongKey());
                if(!level.hasChunk(chunk.x,chunk.z)||level.getChunkSource().chunkMap.getPlayers(chunk,false).isEmpty())continue;
                var cells=new ArrayList<Cell>(Math.min(LIMIT,row.getValue().size()));
                for(var belt:row.getValue()){
                    if(belt.isRemoved()||level.getBlockEntity(belt.getBlockPos())!=belt)continue;
                    if(!simple(belt.cargo)||!simple(belt.head)){
                        level.sendBlockUpdated(belt.getBlockPos(),belt.getBlockState(),belt.getBlockState(),Block.UPDATE_CLIENTS);
                        continue;
                    }
                    int flags=belt.entry.get2DDataValue()|(belt.extract?4:0)|(belt.blocked?8:0)|(!belt.cargo.isEmpty()?16:0)
                        |(!belt.head.isEmpty()?32:0)|((Integer.numberOfTrailingZeros(belt.rate)-2)<<6);
                    cells.add(new Cell(belt.getBlockPos(),flags,belt.cargo.getItem(),belt.head.getItem()));
                    if(cells.size()==LIMIT){send(level,chunk,cells);cells=new ArrayList<>();}
                }
                if(!cells.isEmpty())send(level,chunk,cells);
            }
        }
    }
    private static boolean simple(ItemStack stack){
        // A whole group occupies one visual cell. Keep component-rich cargo on the full codec.
        return stack.isEmpty()||stack.getComponentsPatch().isEmpty();
    }
    private static void send(ServerLevel w,ChunkPos pos,List<Cell> cells){
        PacketDistributor.sendToPlayersTrackingChunk(w,pos,new Pulse(w.dimension().location(),pos,w.getGameTime(),cells));
    }
}
