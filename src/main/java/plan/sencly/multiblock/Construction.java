package plan.sencly.multiblock;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import plan.sencly.multiblock.BuildPlanner.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.research.*;
import static plan.sencly.multiblock.MultiblockHost.*;

/** Mutations run on the server thread, with the same survey rechecked at confirmation. */
final class Construction {
    private Construction(){}
    static final int ALL=-128;
    static final int RANGE=32;
    private static final Set<ServerLevel> LOCK=Collections.newSetFromMap(new WeakHashMap<>());
    private static final int QUIET=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS;

    static boolean mayEdit(ServerPlayer p,BlockPos pos){
        ServerLevel w=p.serverLevel();
        if(!w.hasChunkAt(pos)||!w.isInWorldBounds(pos)||!w.getWorldBorder().isWithinBounds(pos)
                ||!p.mayBuild()||p.isSpectator()||!w.mayInteract(p,pos))return false;
        return !ModList.get().isLoaded("ftbchunks")||Claims.allows(p,pos);
    }
    private static final class Claims {
        static boolean allows(ServerPlayer p,BlockPos pos){
            var api=dev.ftb.mods.ftbchunks.api.FTBChunksAPI.api();
            return api.isManagerLoaded()&&!api.getManager().shouldPreventInteraction(p,InteractionHand.MAIN_HAND,pos,
                    dev.ftb.mods.ftbchunks.api.Protection.EDIT_AND_INTERACT_BLOCK,null);
        }
    }
    static boolean equipped(ServerPlayer p){
        return p.getMainHandItem().is(MultiblockBlocks.PROJECTOR.get())||p.getOffhandItem().is(MultiblockBlocks.PROJECTOR.get());
    }
    record Options(int version,int tiers,Facing facing,int layer,boolean whole,SitePalette palette){
        Options(int version,int tiers,Facing facing,int layer,boolean whole){
            this(version,tiers,facing,layer,whole,SitePalette.AUTO);
        }
    }
    record Quote(Options options,MultiblockBlueprint bp,SiteSupply supply,Plan plan,String fault,String gate,int baseTier){
        boolean buildable(){return fault.isEmpty()&&plan.ready()&&plan.lines().stream().anyMatch(l->l.state().change());}
    }
    static Quote survey(ServerPlayer p,BlockPos origin,MultiblockHost host,Options selected){
        return survey(p,origin,host,selected,host.refreshNow(p.serverLevel()));
    }
    static Quote survey(ServerPlayer p,BlockPos origin,MultiblockHost host,Options selected,CheckResult result){
        var w=p.serverLevel();
        var current=activeDesign(host);
        var bp=selected.version()==1?host.blueprint().historic():current.version()==1?host.blueprint():current;
        if(bp==null)bp=host.blueprint();
        int count=Math.clamp(selected.tiers(),1,bp.maxTiers());
        Facing face=result.formed()?result.facing():selected.facing();
        List<Integer> levels=bp.layers(count);
        int layer=levels.contains(selected.layer())?selected.layer():levels.getFirst();
        var palette=selected.palette().valid(bp,count)?selected.palette():SitePalette.AUTO;
        // A fitting already installed by a player is only exchangeable as part of a complete, verified structure.
        boolean refit=result.formed()&&result.tiers()==count&&!palette.automatic()&&bp.slotsForTiers(count).stream()
            .anyMatch(s->palette.pinned(s)!=null&&!palette.pinned(s).equals(blockIdAt(w,toBlockPos(s.place(toPos(origin),face)))));
        boolean switching=result.formed()&&(current!=bp||result.tiers()!=count||refit);
        boolean whole=selected.whole()||switching;
        var options=new Options(bp.version(),count,face,layer,whole,palette);
        UUID builder=Research.teamId(p);
        String gate=required(bp,count);
        String fault="";
        if(!mayEdit(p,origin)||!p.isCreative()&&(builder==null||!builder.equals(host.factoryTeam())))fault="claim";
        else if(version(host)>MultiblockBlueprint.VERSION||version(host)<0)fault="version";
        else if(bp.version()==1&&version(host)==2)fault="legacy";
        else if(result.formed()&&current==bp&&count<result.tiers())fault="shrink";
        else if(!p.isCreative()&&!(bp.version()==1&&version(host)==1)
                &&!ProcessAccess.allowed(w,builder,bp.controllerId(),gate))fault="locked";
        var permissions=new HashMap<String,Boolean>();
        var supply=new SiteSupply(p,origin);
        var target=new Site(bp,toPos(origin),face,count);
        var previous=switching?new Site(current,toPos(origin),result.facing(),result.tiers()):null;
        var plan=BuildPlanner.quote(target,previous,whole?null:layer,new Survey(){
            @Override public String blockAt(Pos pos){return blockIdAt(w,toBlockPos(pos));}
            @Override public boolean allowed(Pos pos){return mayEdit(p,toBlockPos(pos));}
            @Override public boolean fits(Pos pos,String material){
                if(!material.startsWith("sencly:"))return false;
                var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(material));
                if(block==Blocks.AIR||block.asItem()==net.minecraft.world.item.Items.AIR)return false;
                var at=toBlockPos(pos);
                return w.isUnobstructed(block.defaultBlockState(),at,net.minecraft.world.phys.shapes.CollisionContext.empty());
            }
            @Override public boolean orientable(Pos pos,Set<Pos> body){
                var at=toBlockPos(pos);var be=w.getBlockEntity(at);
                if(be instanceof MultiblockBlocks.ItemHatchBE h)return h.available(origin)
                    &&(h.manual==null||!body.contains(toPos(at.relative(h.manual))));
                return !(be instanceof MultiblockBlocks.EnergyHatchBE h)||h.available(origin);
            }
            @Override public boolean reusable(Pos pos){
                var be=w.getBlockEntity(toBlockPos(pos));
                if(be==null)return true;
                if(be instanceof MultiblockBlocks.EnergyHatchBE e)return e.emptyForMove()&&e.available(origin);
                return be instanceof MultiblockBlocks.ItemHatchBE i&&i.available(origin)&&i.transferable();
            }
            @Override public boolean canUse(String id){
                return p.isCreative()||permissions.computeIfAbsent(id,m->ProcessAccess.allowed(w,builder,m,""));
            }
        },supply.available(),p.isCreative(),palette);
        if(fault.isEmpty())for(var line:plan.lines()){
            if(line.state()!=State.DENIED||!Boolean.FALSE.equals(permissions.get(line.chosen())))continue;
            gate=ProcessAccess.minimum(line.chosen());
            fault="locked";break;
        }
        if(fault.isEmpty()&&plan.ready()&&!supply.reserve(plan))fault="space";
        if(fault.isEmpty()&&!plan.ready())fault="blocked";
        // An explicit refit must always disclose replacements and refunds, including on the old tier.
        int base=!refit&&BuildPlanner.expandsInPlace(previous,target)?previous.tiers():0;
        return new Quote(options,bp,supply,plan,fault,gate,base);
    }

    static boolean commit(ServerPlayer player,BlockPos origin,MultiblockHost host,Quote displayed){
        var world=player.serverLevel();
        if(!world.getServer().isSameThread()||!equipped(player)||!player.blockPosition().closerThan(origin,RANGE)
                ||!mayEdit(player,origin)||world.getBlockEntity(origin)!=host||world.captureBlockSnapshots
                ||world.restoringBlockSnapshots||!world.capturedBlockSnapshots.isEmpty()||!LOCK.add(world))return false;
        try {
            var actual=survey(player,origin,host,displayed.options);
            if(!actual.buildable()||!actual.options.equals(displayed.options)||!actual.plan.equals(displayed.plan)){
                player.displayClientMessage(Component.translatable("build.sencly.changed"),true);return false;
            }
            return apply(world,player,origin,host,actual);
        }finally{LOCK.remove(world);}
    }

    private static final class Halt extends RuntimeException {}
    private static void require(boolean value){if(!value)throw new Halt();}
    private static boolean apply(ServerLevel w,ServerPlayer actor,BlockPos origin,MultiblockHost host,Quote q){
        var changes=q.plan.changes();
        var undo=new ArrayList<BlockSnapshot>(changes.size());
        boolean inventory=false;
        try{
            require(q.supply.current());
            for(var line:changes){
                var at=toBlockPos(line.pos());
                require(mayEdit(actor,at)&&blockIdAt(w,at).equals(line.old()));
                if(!MultiblockBlueprint.isAir(line.old()))require(!NeoForge.EVENT_BUS.post(
                    new BlockEvent.BreakEvent(w,at,w.getBlockState(at),actor)).isCanceled());
            }
            // Suppress updates until every block and the entire supply reservation have been accepted.
            w.captureBlockSnapshots=true;
            for(var line:changes){
                var at=toBlockPos(line.pos());
                require(w.hasChunkAt(at)&&blockIdAt(w,at).equals(line.old()));
                var next=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(line.chosen())).defaultBlockState();
                require(w.setBlock(at,next,QUIET));
                require(w.getBlockState(at).equals(next));
            }
            w.captureBlockSnapshots=false;
            undo.addAll(w.capturedBlockSnapshots);
            w.capturedBlockSnapshots.clear();
            require(undo.size()==changes.size());
            for(var snapshot:undo)require(!EventHooks.onBlockPlace(actor,snapshot,Direction.UP));
            if(undo.size()>1)require(!EventHooks.onMultiBlockPlace(actor,undo,Direction.UP));
            require(q.supply.current()&&equipped(actor)&&w.getBlockEntity(origin)==host&&mayEdit(actor,origin));
            if(!actor.isCreative()){
                var team=Research.teamId(actor);
                require(team!=null&&team.equals(host.factoryTeam()));
                require(permitted(w,host,q.bp,q.options.tiers));
                for(var id:q.plan.required().keySet())require(ProcessAccess.allowed(w,team,id,""));
            }
            for(var line:q.plan.lines())
                require(blockIdAt(w,toBlockPos(line.pos())).equals(line.state().change()?line.chosen():line.old()));
            if(q.options.whole)require(q.bp.checkOrientation(toPos(origin),q.options.facing,q.options.tiers,
                pos->blockIdAt(w,toBlockPos(pos))).formed());
            inventory=true;
            q.supply.apply(true);
        }catch(RuntimeException failure){
            undo.addAll(w.capturedBlockSnapshots);
            w.capturedBlockSnapshots.clear();
            w.captureBlockSnapshots=false;
            w.restoringBlockSnapshots=true;
            try{
                for(int i=undo.size()-1;i>=0;i--){
                    var snapshot=undo.get(i);
                    if(!snapshot.restore(QUIET)&&!w.getBlockState(snapshot.getPos()).equals(snapshot.getState()))
                        throw new IllegalStateException("Could not restore "+snapshot.getPos(),failure);
                }
                if(inventory)q.supply.apply(false);
            }finally{w.restoringBlockSnapshots=false;}
            if(!(failure instanceof Halt))com.mojang.logging.LogUtils.getLogger().warn("Construction canceled at {}",origin,failure);
            actor.displayClientMessage(Component.translatable("build.sencly.rollback"),true);
            return false;
        }finally{w.captureBlockSnapshots=false;}
        stamp(host,q.bp.version());
        for(var snapshot:undo){
            var at=snapshot.getPos();
            var now=w.getBlockState(at);
            now.onPlace(w,at,snapshot.getState(),false);
            w.markAndNotifyBlock(at,w.getChunkAt(at),snapshot.getState(),now,Block.UPDATE_ALL,512);
        }
        host.refreshNow(w);
        w.playSound(null,origin,SoundEvents.BEACON_ACTIVATE,SoundSource.BLOCKS,.45F,1.4F);
        actor.displayClientMessage(Component.translatable("build.sencly.completed",changes.size()),true);
        return true;
    }

    /** Safely packs all placed structure blocks (except controller) back to linked crates or player inventory. */
    static boolean dismantle(ServerPlayer actor,BlockPos origin,MultiblockHost host){
        return dismantle(actor,origin,host,null);
    }

    static boolean dismantle(ServerPlayer actor,BlockPos origin,MultiblockHost host,Options selected){
        var w=actor.serverLevel();
        if(!w.getServer().isSameThread()||!equipped(actor)||!actor.blockPosition().closerThan(origin,RANGE)
                ||!mayEdit(actor,origin)||w.getBlockEntity(origin)!=host||!LOCK.add(w))return false;
        try{
            var team=Research.teamId(actor);
            if(!actor.isCreative()&&(team==null||!team.equals(host.factoryTeam()))){
                actor.displayClientMessage(Component.translatable("build.sencly.claim"),true);
                return false;
            }
            if(!host.canDismantle()){
                actor.displayClientMessage(Component.translatable("build.sencly.dismantle_busy"),true);
                return false;
            }
            var check=host.refreshNow(w);
            var bp=selected!=null&&selected.version()==1&&host.blueprint().historic()!=null
                ?host.blueprint().historic():activeDesign(host);
            var facing=check.formed()?check.facing():(selected!=null?selected.facing():host.preferredFacing());
            int tiers=check.formed()?check.tiers():(selected!=null?Math.clamp(selected.tiers(),1,bp.maxTiers()):bp.maxTiers());
            var targets=new ArrayList<BlockPos>();
            var drops=new LinkedHashMap<net.minecraft.world.item.Item,Integer>();
            for(var slot:bp.slotsForTiers(tiers)){
                if(!slot.material())continue;
                var at=toBlockPos(slot.place(toPos(origin),facing));
                if(at.equals(origin)||!w.hasChunkAt(at))continue;
                String id=blockIdAt(w,at);
                if(MultiblockBlueprint.isAir(id)||!bp.accepts(slot,id))continue;
                if(!mayEdit(actor,at))continue;
                var be=w.getBlockEntity(at);
                if(be instanceof MultiblockBlocks.ItemHatchBE ih&&!ih.available(origin))continue;
                if(be instanceof MultiblockBlocks.EnergyHatchBE eh&&!eh.available(origin))continue;
                var state=w.getBlockState(at);
                if(NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(w,at,state,actor)).isCanceled())continue;
                targets.add(at);
                var item=state.getBlock().asItem();
                if(item!=net.minecraft.world.item.Items.AIR)drops.merge(item,1,Integer::sum);
            }
            if(targets.isEmpty()){
                actor.displayClientMessage(Component.translatable("build.sencly.dismantle_empty"),true);
                return false;
            }
            var supply=new SiteSupply(actor,origin);
            for(var at:targets){
                w.setBlock(at,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            }
            if(!actor.isCreative()){
                for(var e:drops.entrySet()){
                    int left=e.getValue();
                    int max=e.getKey().getDefaultMaxStackSize();
                    while(left>0){
                        int n=Math.min(left,max);
                        var stack=new net.minecraft.world.item.ItemStack(e.getKey(),n);
                        supply.depositToCrates(stack);
                        if(!stack.isEmpty()&&!actor.addItem(stack))actor.drop(stack,false);
                        left-=n;
                    }
                }
            }
            host.refreshNow(w);
            Research.record(w,team,"site_packed");
            w.playSound(null,origin,SoundEvents.PISTON_CONTRACT,SoundSource.BLOCKS,.6F,1.1F);
            actor.displayClientMessage(Component.translatable("build.sencly.dismantled",targets.size()),true);
            return true;
        }finally{LOCK.remove(w);}
    }
}
