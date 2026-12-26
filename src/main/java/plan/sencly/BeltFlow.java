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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Publish the final visual state of each belt once per tick, only to viewers of its chunk.
 * Chunk starts, parcels and component-bearing stacks retain the ordinary block entity codec. */
final class BeltFlow {
    private BeltFlow(){}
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
        return stack.isEmpty()||stack.getCount()==1&&stack.getComponentsPatch().isEmpty();
    }
    private static void send(ServerLevel w,ChunkPos pos,List<Cell> cells){
        PacketDistributor.sendToPlayersTrackingChunk(w,pos,new Pulse(w.dimension().location(),pos,w.getGameTime(),cells));
    }
}
