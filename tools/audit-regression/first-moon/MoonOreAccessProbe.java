package plan.sencly.stellaris;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Test-only; called from disposable NeoForge world fixtures, never from a production hook. */
final class MoonOreAccessProbe {
    private static final int FLOOR=4;
    record Plan(List<BlockPos> nativeOre, List<BlockPos> supplemental) {}

    private static boolean ready(ServerLevel w, BlockPos p) {
        return p.getY()>w.getMinBuildHeight() && p.getY()+1<w.getMaxBuildHeight()
            && w.hasChunkAt(p) && w.getWorldBorder().isWithinBounds(p);
    }
    private static boolean walkable(ServerLevel w, BlockPos p) {
        return ready(w,p) && w.isEmptyBlock(p) && w.isEmptyBlock(p.above())
            && w.getBlockState(p.below()).isFaceSturdy(w,p.below(),Direction.UP);
    }
    static Plan plan(ServerLevel world, BlockPos feet, Block ore) {
        if (!world.dimension().location().equals(ResourceLocation.parse("stellaris:moon"))
            || ore==Blocks.AIR || !walkable(world,feet)) return null;
        var existing=new ArrayList<BlockPos>();
        var add=new ArrayList<BlockPos>();
        // Reserve a straight four-block walkway; supplement alongside rather than in the path.
        // Stop at the first obstruction so every access position is actually connected.
        for (int i=1;i<=4;i++) {
            var standing=feet.north(i);
            if (!walkable(world,standing)) break;
            for (var dir:List.of(Direction.WEST,Direction.EAST)) {
                var at=standing.relative(dir);
                if (!ready(world,at)) continue;
                if (world.getBlockState(at).is(ore)) existing.add(at);
                else if (walkable(world,at)) add.add(at);
            }
        }
        if (existing.size()>=FLOOR) return new Plan(List.copyOf(existing),List.of());
        int needed=FLOOR-existing.size();
        if (add.size()<needed) return null; // Never make a partial fallback.
        return new Plan(List.copyOf(existing),List.copyOf(add.subList(0,needed)));
    }
    static boolean apply(ServerLevel world, BlockPos feet, Block ore, Plan expected) {
        // Recheck the complete plan before modifying anything: no stale placements or overwrites.
        if (expected==null || !expected.equals(plan(world,feet,ore))) return false;
        var placed=new ArrayList<BlockPos>();
        for (var at:expected.supplemental) {
            if (!world.setBlock(at,ore.defaultBlockState(),Block.UPDATE_CLIENTS)) {
                for (var rollback:placed) world.setBlock(rollback,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
                return false;
            }
            placed.add(at);
        }
        return true;
    }
    private static void check(boolean ok,String message) {
        if(!ok) throw new AssertionError(message);
    }
    static BlockPos fixtureFeet(ServerLevel moon) {
        return new BlockPos(1112, moon.getMaxBuildHeight()-14, 1112);
    }

    static void verify(ServerLevel moon, Path world) throws IOException {
        var ore=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("stellaris:moon_desh_ore"));
        var feet=fixtureFeet(moon); // Remote disposable fixture in one chunk.
        moon.getChunkAt(feet);
        for (int i=0;i<=4;i++) {
            var row=feet.north(i);
            for(int x=-1;x<=1;x++) {
                var p=row.east(x);
                check(moon.isEmptyBlock(p)&&moon.isEmptyBlock(p.above()),"occupied Moon QA fixture");
                moon.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
            }
        }
        var natural=feet.north().west();
        moon.setBlockAndUpdate(natural,ore.defaultBlockState());
        var protectedBlock=feet.north(2).west();
        moon.setBlockAndUpdate(protectedBlock,Blocks.OBSIDIAN.defaultBlockState());
        var selected=plan(moon,feet,ore);
        check(selected!=null && selected.nativeOre.equals(List.of(natural))
            && selected.supplemental.size()==3,"fallback did not subtract existing visible ore");
        var stale=selected.supplemental.get(0);
        moon.setBlockAndUpdate(stale,Blocks.OBSIDIAN.defaultBlockState());
        check(!apply(moon,feet,ore,selected) && moon.getBlockState(stale).is(Blocks.OBSIDIAN)
            && selected.supplemental.subList(1,3).stream().allMatch(moon::isEmptyBlock),"stale plan modified blocks");
        moon.setBlockAndUpdate(stale,Blocks.AIR.defaultBlockState());

        moon.setBlockAndUpdate(feet.north(),Blocks.OBSIDIAN.defaultBlockState());
        check(plan(moon,feet,ore)==null && FirstMoonEligibility.isArmed(world),
            "failed access preflight spent starter eligibility");
        moon.setBlockAndUpdate(feet.north(),Blocks.AIR.defaultBlockState());
        check(FirstMoonEligibility.consume(world),"could not spend starter eligibility");
        check(apply(moon,feet,ore,selected) && moon.getBlockState(protectedBlock).is(Blocks.OBSIDIAN),
            "fallback failed or replaced occupied block");
        var done=plan(moon,feet,ore);
        check(done!=null && done.nativeOre.size()==4 && done.supplemental.isEmpty()
            && apply(moon,feet,ore,done),"satisfied route tried to supplement twice");
        int drops=0;
        var dropArea=new AABB(feet.north(4).west()).minmax(new AABB(feet.east())).inflate(2);
        var picker=FakePlayerFactory.getMinecraft(moon);
        for(var pos:done.nativeOre)
            Block.dropResources(moon.getBlockState(pos),moon,pos,null,picker,new ItemStack(Items.IRON_PICKAXE));
        var harvested=moon.getEntitiesOfClass(ItemEntity.class,dropArea);
        for(var item:harvested)
            if (item.getItem().is(StellarisItems.RAW_TITANIUM.get())) drops+=item.getItem().getCount();
        harvested.forEach(Entity::discard);
        check(drops==4,"ordinary iron pick did not produce exactly four raw titanium units: "+drops);

        check(moon.getBlockState(stale).is(ore), "chosen supplemental ore was not placed: " + stale);
        moon.setBlockAndUpdate(stale, Blocks.AIR.defaultBlockState());
        check(moon.isEmptyBlock(stale), "could not remove supplemental fixture ore: " + stale);
        Files.writeString(world.resolve("mined-fixture-pos"),Long.toString(stale.asLong()));
        var retry = plan(moon,feet,ore);
        check(retry!=null && retry.supplemental.contains(stale) && !FirstMoonEligibility.consume(world)
            && moon.isEmptyBlock(stale),"repeat claim did not block a refill");
        moon.setBlockAndUpdate(feet.north(),Blocks.OBSIDIAN.defaultBlockState());
        check(plan(moon,feet,ore)==null,"blocked walkway still offered inaccessible ore");
        System.out.println("AUDIT_MOON_FALLBACK_QA_PASS native-first, bounded additive placement, blocked and stale rejection, 4 iron-pick titanium");
    }
}
