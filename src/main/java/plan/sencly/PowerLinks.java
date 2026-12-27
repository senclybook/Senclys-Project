package plan.sencly;

import java.util.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.*;

/** Persistent undirected graph. Only the server selects terminals, bills wire and edits edges. */
final class PowerLinks extends SavedData {
    private static final class PoleNode extends BlockEntity {
        PoleNode(BlockPos p,BlockState state){super(POLE_TYPE.get(),p,state);}
    }
    private static final class Pole extends Block implements EntityBlock {
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new PoleNode(pos,state);}
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos p,Player player,net.minecraft.world.phys.BlockHitResult hit){
            if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if(level instanceof ServerLevel server)player.displayClientMessage(Component.translatable("grid.sencly.pole",
                nearby(server,p,false).size()),true);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        private static final VoxelShape SHAPE=Shapes.or(
            box(4,0,4,12,3,12),box(6,3,6,10,10.5,10),box(5,10.5,5,11,13,11),box(6,13,6,10,14.5,10));
        Pole(Properties properties) { super(properties); }
        @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext ctx) {
            return SHAPE;
        }
    }
    static final DeferredBlock<Block> POLE = Industry.BLOCKS.registerBlock("power_pole", Pole::new,
        BlockBehaviour.Properties.of().strength(2,5).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    private static final java.util.function.Supplier<BlockEntityType<PoleNode>> POLE_TYPE=Industry.TYPES.register("power_pole",
        ()->BlockEntityType.Builder.of(PoleNode::new,POLE.get()).build(null));
    static final DeferredItem<BlockItem> POLE_ITEM = Sencly.ITEMS.registerItem("power_pole",
        p -> ItemHints.block(POLE.get(),p,"power_pole"));
    static final DeferredItem<Item> SPOOL = Sencly.ITEMS.registerItem("wire_spool", p -> new Item(p.stacksTo(1)) {
        @Override public void appendHoverText(ItemStack stack, TooltipContext c, List<Component> out, TooltipFlag f) {
            ItemHints.append(out,"wire_spool");
        }
        @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext c) {
            if (c.getPlayer() instanceof ServerPlayer player) {
                edit(player,c.getClickedPos().immutable());
                sync(player);
            }
            return InteractionResult.sidedSuccess(c.getLevel().isClientSide);
        }
        @Override public InteractionResultHolder<ItemStack> use(Level world, Player player, InteractionHand hand) {
            if (!player.isShiftKeyDown()) return InteractionResultHolder.pass(player.getItemInHand(hand));
            if (player instanceof ServerPlayer sp) {
                starts.remove(sp);
                say(sp,"cancelled");
                sync(sp);
            }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),world.isClientSide);
        }
    });
    static void register(IEventBus bus) {
        bus.addListener(PowerLinks::payload);
        NeoForge.EVENT_BUS.addListener(PowerLinks::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,PowerLinks::broken);
    }
    private static void broken(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel l)) return;
        var graph=get(l);
        BlockPos pos=event.getPos();
        var links=graph.sockets.get(pos);
        if (links!=null) List.copyOf(links).forEach(graph::remove);
        if (!starts.isEmpty()) starts.values().removeIf(s->s.pos.equals(pos)&&s.dimension.equals(l.dimension().location()));
    }
    private static final Factory<PowerLinks> FACTORY = new Factory<>(PowerLinks::new,PowerLinks::load);
    private static PowerLinks get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(FACTORY,"sencly_power_links");
    }
    record Wire(BlockPos a,BlockPos b) {
        Wire { if (a.compareTo(b)>0) { var swap=a; a=b; b=swap; } }
        BlockPos other(BlockPos p) { return p.equals(a)?b:a; }
        double distance(BlockPos p) { return Math.min(p.distSqr(a),p.distSqr(b)); }
    }
    private record Start(ResourceLocation dimension,BlockPos pos,String id) {}
    private static final Map<ServerPlayer,Start> starts = new WeakHashMap<>();
    private final Map<BlockPos,String> ids = new HashMap<>();
    private final Map<BlockPos,LinkedHashSet<Wire>> sockets = new HashMap<>();
    private static final int MAX_SPAN=24, VIEW_RADIUS=96;
    private final Map<Wire,Long> edges = new LinkedHashMap<>();
    private long nextOrder;
    private final Map<Long,Set<Wire>> regions = new HashMap<>();

    // One 64x64 bucket per wire, based on its canonical first endpoint.
    private static long region(int x,int z) {
        return ((long)x<<32) | (z & 0xffffffffL);
    }
    private static long region(Wire w) {
        return region(w.a.getX()>>6,w.a.getZ()>>6);
    }
    private Collection<Wire> candidates(BlockPos p) {
        if (edges.size()<=256) return edges.keySet();
        // If either endpoint is visible, the first is within VIEW_RADIUS + MAX_SPAN.
        // At most 5x5 buckets; only look at in-memory data, never load a chunk.
        int r=VIEW_RADIUS+MAX_SPAN;
        List<Set<Wire>> nearby=new ArrayList<>(25);
        int count=0;
        for (int x=(p.getX()-r)>>6; x<=((p.getX()+r)>>6); x++) {
            for (int z=(p.getZ()-r)>>6; z<=((p.getZ()+r)>>6); z++) {
                var bucket=regions.get(region(x,z));
                if (bucket==null) continue;
                count+=bucket.size();
                if (count>edges.size()/8) return edges.keySet();
                nearby.add(bucket);
            }
        }
        List<Wire> found=new ArrayList<>();
        for (var bucket:nearby) for (Wire w:bucket)
            if (w.distance(p)<=VIEW_RADIUS*VIEW_RADIUS) found.add(w);
        // Preserve original traversal, including stale checks and stable ties at the cap.
        found.sort(Comparator.comparingLong(edges::get));
        return found;
    }

    private static int limit(String id) { return id.equals("sencly:power_pole")?4:1; }
    private boolean free(BlockPos p,String id) {
        return !ids.containsKey(p) || (id.equals(ids.get(p)) && sockets.get(p).size()<limit(id));
    }
    private void add(Wire w,String a,String b) {
        if (edges.putIfAbsent(w,nextOrder)!=null) return;
        nextOrder++;
        regions.computeIfAbsent(region(w),k->new HashSet<>()).add(w);
        ids.put(w.a,a); ids.put(w.b,b);
        sockets.computeIfAbsent(w.a,k->new LinkedHashSet<>()).add(w);
        sockets.computeIfAbsent(w.b,k->new LinkedHashSet<>()).add(w);
    }
    private void remove(Wire w) {
        if (edges.remove(w)==null) return;
        var bucket=regions.get(region(w));
        bucket.remove(w);
        if (bucket.isEmpty()) regions.remove(region(w));
        for (BlockPos p:List.of(w.a,w.b)) {
            var set=sockets.get(p);
            set.remove(w);
            if (set.isEmpty()) { sockets.remove(p); ids.remove(p); }
        }
        setDirty();
    }
    private static PowerLinks load(CompoundTag n, HolderLookup.Provider registry) {
        PowerLinks graph=new PowerLinks();
        for (Tag t:n.getList("Links",Tag.TAG_COMPOUND)) {
            CompoundTag entry=(CompoundTag)t;
            BlockPos a=BlockPos.of(entry.getLong("A")), b=BlockPos.of(entry.getLong("B"));
            String ai=entry.getString("From"), bi=entry.getString("To");
            if (a.compareTo(b)>=0 || a.distSqr(b)>MAX_SPAN*MAX_SPAN || ai.isEmpty() || bi.isEmpty()) continue;
            if (graph.free(a,ai) && graph.free(b,bi)) graph.add(new Wire(a,b),ai,bi);
        }
        return graph;
    }
    @Override public CompoundTag save(CompoundTag n, HolderLookup.Provider registry) {
        ListTag list=new ListTag();
        for (Wire w:edges.keySet()) {
            CompoundTag entry=new CompoundTag();
            entry.putLong("A",w.a.asLong()); entry.putLong("B",w.b.asLong());
            entry.putString("From",ids.get(w.a)); entry.putString("To",ids.get(w.b));
            list.add(entry);
        }
        n.put("Links",list);
        return n;
    }
    private static String id(ServerLevel l,BlockPos p) {
        return BuiltInRegistries.BLOCK.getKey(l.getBlockState(p).getBlock()).toString();
    }
    private static boolean terminal(ServerLevel l,BlockPos p) {
        if (!l.hasChunkAt(p)) return false;
        if (l.getBlockState(p).is(POLE.get())) return true;
        if (l.getBlockState(p).getBlock() instanceof PowerGrid.Cable) return false;
        if (l.getCapability(Capabilities.EnergyStorage.BLOCK,p,null)!=null) return true;
        for (Direction side:Direction.values()) if (l.getCapability(Capabilities.EnergyStorage.BLOCK,p,side)!=null) return true;
        return false;
    }
    private boolean stale(ServerLevel l,BlockPos p) {
        return l.hasChunkAt(p) && !id(l,p).equals(LegacyNames.canonical(ids.getOrDefault(p,"")));
    }
    private void prune(ServerLevel l,BlockPos p) {
        if (sockets.containsKey(p)) for (Wire w:List.copyOf(sockets.get(p)))
            if (stale(l,w.a)||stale(l,w.b)) remove(w);
    }
    private static boolean allowed(ServerPlayer sp,BlockPos p) {
        var l=sp.serverLevel();
        return sp.isAlive() && plan.sencly.multiblock.MultiblockHost.editAllowed(sp,p);
    }
    private static void say(ServerPlayer sp,String key,Object... args) {
        sp.displayClientMessage(Component.translatable("message.sencly.link."+key,args),true);
    }
    private static void edit(ServerPlayer sp,BlockPos p) {
        ServerLevel l=sp.serverLevel();
        if (!allowed(sp,p) || !sp.canInteractWithBlock(p,1.0)) { say(sp,"protected"); return; }
        var graph=get(l);
        graph.prune(l,p);
        if (sp.isShiftKeyDown()) {
            var set=graph.sockets.get(p);
            if (set==null) { say(sp,"empty"); return; }
            var wire=set.getLast();
            if (!allowed(sp,wire.other(p))) { say(sp,"protected"); return; }
            graph.remove(wire);
            say(sp,"removed");
            return;
        }
        if (!terminal(l,p)) { say(sp,"invalid"); return; }
        String target=id(l,p);
        Start start=starts.get(sp);
        // A selected terminal cannot be reused across dimensions or after
        // replacement. Let this valid click become the new starting point.
        if (start!=null && (!start.dimension.equals(l.dimension().location())
            || (l.hasChunkAt(start.pos) && (!start.id.equals(id(l,start.pos)) || !terminal(l,start.pos))))) {
            starts.remove(sp);
            start=null;
        }
        if (start==null) {
            if (!graph.free(p,target)) { say(sp,"full"); return; }
            starts.put(sp,new Start(l.dimension().location(),p,target));
            say(sp,"start");
            return;
        }
        var q=start.pos;
        if (!l.hasChunkAt(q)) {
            say(sp,"gone"); return;
        }
        if (!allowed(sp,q)) { say(sp,"protected"); return; }
        var wire=new Wire(p,q);
        if (p.equals(q)||graph.edges.containsKey(wire)) { say(sp,"duplicate"); return; }
        if (p.distSqr(q)>MAX_SPAN*MAX_SPAN) { say(sp,"far"); return; }
        graph.prune(l,q);
        if (!graph.free(q,start.id)||!graph.free(p,target)) { say(sp,"full"); return; }
        if (!sp.getAbilities().instabuild) {
            int cost=(int)Math.ceil(Math.sqrt(p.distSqr(q))/8);
            var inv=sp.getInventory();
            if (inv.countItem(Sencly.WIRE.get())<cost) { say(sp,"cost",cost); return; }
            for (int i=0; i<inv.getContainerSize()&&cost>0; i++) {
                ItemStack stack=inv.getItem(i);
                if (stack.is(Sencly.WIRE.get())) cost-=inv.removeItem(i,cost).getCount();
            }
            inv.setChanged();
        }
        graph.add(wire,id(l,wire.a),id(l,wire.b));
        graph.setDirty();
        starts.remove(sp);
        say(sp,"done");
        if (!FactoryMute.muted(l,q)) FactoryMute.sound(l,p,FxSounds.WIRE.get(),.24f,1.12f);
        l.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
            p.getX()+.5,p.getY()+1.03,p.getZ()+.5,2,.05,.02,.05,.02);
    }
    private static List<BlockPos> nearby(ServerLevel l,BlockPos at,boolean poles) {
        var result=new ArrayList<BlockPos>();
        for(int x=(at.getX()-5)>>4;x<=((at.getX()+5)>>4);x++)for(int z=(at.getZ()-5)>>4;z<=((at.getZ()+5)>>4);z++){
            var chunk=l.getChunkSource().getChunkNow(x,z);
            if(chunk==null) continue;
            for(var entry:chunk.getBlockEntities().entrySet()){
                var target=entry.getKey();
                if((entry.getValue() instanceof PoleNode)!=poles || at.equals(target) || at.distSqr(target)>25 || entry.getValue().isRemoved()) continue;
                String ns=BuiltInRegistries.BLOCK.getKey(entry.getValue().getBlockState().getBlock()).getNamespace();
                if(!poles && !ns.equals("sencly") && !ns.equals("sencly_outpost"))continue;
                result.add(target);
            }
        }
        return result;
    }

    /** A local transformer-free pole serves a radius of five. Spans between poles still cost wire. */
    static List<BlockPos> reachable(ServerLevel l, BlockPos source) {
        var g=get(l);
        if(!l.hasChunkAt(source))return List.of();
        var result=new LinkedHashSet<BlockPos>();
        Set<BlockPos> seen=new HashSet<>();
        Queue<BlockPos> queue=new ArrayDeque<>();
        seen.add(source); queue.add(source);
        boolean local=GridRouter.outputTier(l.getBlockEntity(source))<=0;
        if(local) for(var pole:nearby(l,source,true))if(seen.add(pole)) queue.add(pole);
        while(!queue.isEmpty()){
            var p=queue.remove();
            if(local&&l.getBlockState(p).is(POLE.get()))result.addAll(nearby(l,p,false));
            g.prune(l,p);
            var links=g.sockets.get(p);
            if(links==null)continue;
            for(Wire wire:links){
                var next=wire.other(p);
                if(!l.hasChunkAt(next)||!seen.add(next))continue;
                if(l.getBlockState(next).is(POLE.get()))queue.add(next);
                else result.add(next);
            }
        }
        result.remove(source);
        return List.copyOf(result);
    }
    static volatile Snapshot latest;
    private static final int MAX_VISIBLE=128;
    record Snapshot(ResourceLocation dimension, List<Wire> wires, Optional<BlockPos> selected) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("sencly","wire_snapshot"));
        static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.ofMember(Snapshot::write,Snapshot::read);
        @Override public Type<Snapshot> type() { return TYPE; }
        private void write(RegistryFriendlyByteBuf b) {
            b.writeResourceLocation(dimension);
            b.writeBoolean(selected.isPresent());
            selected.ifPresent(b::writeBlockPos);
            b.writeByte(wires.size());
            for (var w:wires) { b.writeBlockPos(w.a); b.writeBlockPos(w.b); }
        }
        private static Snapshot read(RegistryFriendlyByteBuf b) {
            var dim=b.readResourceLocation();
            Optional<BlockPos> sel=b.readBoolean()?Optional.of(b.readBlockPos()):Optional.empty();
            int n=b.readUnsignedByte();
            if (n>MAX_VISIBLE) throw new IllegalArgumentException("Invalid wire count");
            List<Wire> wires=new ArrayList<>(n);
            for (int i=0;i<n;i++) wires.add(new Wire(b.readBlockPos(),b.readBlockPos()));
            return new Snapshot(dim,List.copyOf(wires),sel);
        }
    }
    private static void payload(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToClient(Snapshot.TYPE,Snapshot.CODEC,(packet,ctx)->latest=packet);
    }
    private static final Map<ServerPlayer,Snapshot> sent=new WeakHashMap<>();
    private static void tick(PlayerTickEvent.Post e) {
        if (e.getEntity() instanceof ServerPlayer sp && sp.tickCount%20==1) sync(sp);
    }
    private static void sync(ServerPlayer sp) {
        var l=sp.serverLevel();
        var graph=get(l);
        var pos=sp.blockPosition();
        List<Wire> visible=new ArrayList<>(), obsolete=new ArrayList<>();
        for (Wire w:graph.candidates(pos)) {
            if (w.distance(pos)>VIEW_RADIUS*VIEW_RADIUS) continue;
            if (graph.stale(l,w.a)||graph.stale(l,w.b)) obsolete.add(w);
            else if (l.hasChunkAt(w.a)&&l.hasChunkAt(w.b)) visible.add(w);
        }
        obsolete.forEach(graph::remove);
        visible.sort(Comparator.comparingDouble(w->w.distance(pos)));
        var sel=Optional.ofNullable(starts.get(sp)).filter(s->s.dimension.equals(l.dimension().location())).map(Start::pos);
        var snap=new Snapshot(l.dimension().location(),List.copyOf(visible.subList(0,Math.min(MAX_VISIBLE,visible.size()))),sel);
        if (!snap.equals(sent.put(sp,snap))) PacketDistributor.sendToPlayer(sp,snap);
    }
}
