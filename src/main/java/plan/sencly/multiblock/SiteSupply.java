package plan.sencly.multiblock;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import plan.sencly.Warehouse;
import plan.sencly.research.Research;

/** Only trusted player slots and linked physical construction crates participate in the commit. */
final class SiteSupply {
    private static final String KEY="SenclyConstruction";
    private static final int LIMIT=4;
    private final ServerPlayer player;
    private final List<Cell> slots=new ArrayList<>();
    private final Map<String,Integer> available=new HashMap<>();
    private final List<Warehouse.Stock> sources=new ArrayList<>();
    private final boolean free;
    private record Cell(Container inv,int index,ItemStack before,ItemStack after){}
    private static String id(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
    private static boolean clean(ItemStack s){return s.getComponentsPatch().isEmpty();}
    private static String loose(String id){
        return id.startsWith("sencly:pallet_")?"sencly:"+id.substring("sencly:pallet_".length()):id;
    }
    private static LinkedHashSet<BlockPos> links(ServerPlayer p){
        var tag=p.getPersistentData().getCompound(KEY);
        var out=new LinkedHashSet<BlockPos>();
        if(tag.getString("World").equals(p.level().dimension().location().toString()))
            for(long n:tag.getLongArray("Crates"))if(out.size()<LIMIT)out.add(BlockPos.of(n));
        return out;
    }
    private static boolean owns(ServerPlayer player,Warehouse.Stock crate){
        CompoundTag n=crate.getPersistentData();
        return !crate.isRemoved()&&crate.getBlockState().is(Warehouse.CRATE.get())
            &&n.hasUUID("BuilderTeam")&&n.getUUID("BuilderTeam").equals(Research.teamId(player))
            &&Construction.mayEdit(player,crate.getBlockPos());
    }
    static void link(ServerPlayer p,BlockPos pos){
        var current=links(p);
        boolean detach=current.remove(pos);
        if(!detach){
            if(!(p.level().getBlockEntity(pos) instanceof Warehouse.Stock stock)||!owns(p,stock)){
                p.displayClientMessage(Component.translatable("build.sencly.claim"),true);return;
            }
            if(current.size()==LIMIT)current.remove(current.iterator().next());
            current.add(pos.immutable());
        }
        var tag=new CompoundTag();
        tag.putString("World",p.level().dimension().location().toString());
        tag.putLongArray("Crates",current.stream().mapToLong(BlockPos::asLong).toArray());
        p.getPersistentData().put(KEY,tag);
        p.displayClientMessage(Component.translatable(detach?"build.sencly.unlinked":"build.sencly.linked",
            pos.toShortString(),current.size(),LIMIT),true);
    }
    SiteSupply(ServerPlayer p,BlockPos origin){
        player=p;free=p.isCreative();
        for(BlockPos pos:links(p)){
            if(!pos.closerThan(origin,48)||!p.serverLevel().hasChunkAt(pos))continue;
            if(p.serverLevel().getBlockEntity(pos) instanceof Warehouse.Stock crate&&owns(p,crate)){
                sources.add(crate);read(crate,crate.getContainerSize());
            }
        }
        read(p.getInventory(),p.getInventory().items.size());
    }
    private void read(Container inv,int size){
        for(int i=0;i<size;i++){
            var stack=inv.getItem(i);
            slots.add(new Cell(inv,i,stack.copy(),stack.copy()));
            if(stack.isEmpty()||!clean(stack))continue;
            String id=id(stack),plain=loose(id);
            available.merge(plain,stack.getCount()*(plain.equals(id)?1:9),Integer::sum);
        }
    }
    Map<String,Integer> available(){return Map.copyOf(available);}
    int crateCount(){return sources.size();}
    boolean reserve(BuildPlanner.Plan plan){
        if(!plan.ready())return false;
        if(free)return true;
        Map<String,Integer> change=new LinkedHashMap<>(plan.excess());
        for(var request:plan.required().entrySet()){
            String key=request.getKey();
            int left=request.getValue();
            for(int scale:new int[]{1,9}){
                for(Cell c:slots){
                    if(left<=0)break;
                    ItemStack stack=c.after();
                    if(stack.isEmpty()||!clean(stack))continue;
                    String id=id(stack);
                    if(scale==1?!key.equals(id):key.equals(id)||!key.equals(loose(id)))continue;
                    int amount=Math.min(stack.getCount(),Math.ceilDiv(left,scale));
                    stack.shrink(amount);left-=amount*scale;
                }
            }
            if(left>0)return false;
            if(left<0)change.merge(key,-left,Integer::sum);
        }
        for(var entry:change.entrySet()){
            var give=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(entry.getKey())));
            if(give.isEmpty())return false;
            int left=entry.getValue();
            for(int pass=0;pass<2;pass++){
                for(int i=0;i<slots.size()&&left>0;i++){
                    var c=slots.get(i);var now=c.after();
                    if(pass==0?now.isEmpty()||!ItemStack.isSameItemSameComponents(now,give):!now.isEmpty())continue;
                    int amount=Math.min(left,Math.min(give.getMaxStackSize(),c.inv.getMaxStackSize(give))-now.getCount());
                    if(amount<=0)continue;
                    if(now.isEmpty())slots.set(i,new Cell(c.inv,c.index,c.before,give.copyWithCount(amount)));
                    else now.grow(amount);
                    left-=amount;
                }
            }
            if(left>0)return false;
        }
        return true;
    }
    boolean current(){
        for(var c:sources)if(!owns(player,c)||!player.level().hasChunkAt(c.getBlockPos())
                ||player.level().getBlockEntity(c.getBlockPos())!=c)return false;
        for(Cell c:slots)if(!ItemStack.matches(c.inv.getItem(c.index),c.before))return false;
        return true;
    }
    /** Deposits dismantled items into linked construction crates first; shrinks {@code stack} by deposited count. */
    void depositToCrates(ItemStack stack){
        if(stack.isEmpty()||sources.isEmpty())return;
        for(var crate:sources){
            if(stack.isEmpty())return;
            if(!owns(player,crate)||!player.level().hasChunkAt(crate.getBlockPos())
                    ||player.level().getBlockEntity(crate.getBlockPos())!=crate)continue;
            boolean changed=false;
            for(int pass=0;pass<2&&!stack.isEmpty();pass++){
                for(int i=0;i<crate.getContainerSize()&&!stack.isEmpty();i++){
                    var cur=crate.getItem(i);
                    if(pass==0){
                        if(cur.isEmpty()||!ItemStack.isSameItemSameComponents(cur,stack))continue;
                        int room=Math.min(cur.getMaxStackSize(),crate.getMaxStackSize(stack))-cur.getCount();
                        if(room<=0)continue;
                        int add=Math.min(room,stack.getCount());
                        cur.grow(add);stack.shrink(add);changed=true;
                    }else if(cur.isEmpty()){
                        int add=Math.min(stack.getMaxStackSize(),Math.min(crate.getMaxStackSize(stack),stack.getCount()));
                        crate.setItem(i,stack.copyWithCount(add));stack.shrink(add);changed=true;
                    }
                }
            }
            if(changed)crate.setChanged();
        }
    }
    void apply(boolean commit){
        if(free)return;
        for(Cell c:slots)if(!ItemStack.matches(c.before,c.after))c.inv.setItem(c.index,(commit?c.after:c.before).copy());
        sources.forEach(Warehouse.Stock::setChanged);
        player.getInventory().setChanged();player.containerMenu.broadcastChanges();
    }
}
