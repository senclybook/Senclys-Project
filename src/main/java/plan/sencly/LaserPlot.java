package plan.sencly;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

/** Bounded, read-only geometry shared by the reticle and the server. No connected-block search. */
record LaserPlot(ResourceKey<Level> dimension, BlockPos origin, Direction face, LaserWork.Mode mode,
                 List<Step> steps, int fills) {
    static final TagKey<Block> TERRAIN = TagKey.create(Registries.BLOCK,ResourceLocation.parse("sencly:laser_terrain"));
    private static final TagKey<Block> INDUSTRIAL = TagKey.create(Registries.BLOCK,ResourceLocation.parse("sencly:industrial_blocks"));
    private static final int RELIEF = 2;
    record Step(BlockPos pos, BlockState before, boolean fill) {}
    enum Material { ORE, GROUND, TIMBER, NONE }

    static boolean accessible(Level level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos);
    }

    private static boolean solidGround(BlockState state) {
        return state.is(TERRAIN) && !state.is(INDUSTRIAL) && !state.hasBlockEntity()
            && state.getFluidState().isEmpty() && !state.is(BlockTags.INCORRECT_FOR_DIAMOND_TOOL);
    }

    private static Material material(FieldKit.Extractor tool, BlockState state) {
        if(state.isAir() || state.is(INDUSTRIAL) || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                || state.getBlock() instanceof Industry.Deposit) return Material.NONE;
        if(tool.canMineOre(state)) return Material.ORE;
        if(solidGround(state)) return Material.GROUND;
        if(state.is(BlockTags.LEAVES) && state.hasProperty(LeavesBlock.PERSISTENT)
                && !state.getValue(LeavesBlock.PERSISTENT)) return Material.TIMBER;
        if(state.is(BlockTags.LOGS)) {
            var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if(id.getNamespace().equals("minecraft") && !id.getPath().startsWith("stripped_")
                    && (id.getPath().endsWith("_log") || id.getPath().endsWith("_stem"))) return Material.TIMBER;
        }
        return Material.NONE;
    }

    static boolean accepts(FieldKit.Extractor tool, LaserWork.Mode mode, BlockState state, Direction face) {
        return mode==LaserWork.Mode.GRADE ? face==Direction.UP && solidGround(state) : material(tool,state)!=Material.NONE;
    }

    // A 48-block pulse may reach beyond a low view distance. Stop at the first unloaded chunk.
    private record LoadedView(Level level) implements BlockGetter {
        public int getHeight() { return level.getHeight(); }
        public int getMinBuildHeight() { return level.getMinBuildHeight(); }
        public BlockEntity getBlockEntity(BlockPos pos) { return level.hasChunkAt(pos)?level.getBlockEntity(pos):null; }
        public BlockState getBlockState(BlockPos pos) {
            return level.hasChunkAt(pos)?level.getBlockState(pos):Blocks.BARRIER.defaultBlockState();
        }
        public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    }

    private static BlockHitResult trace(Player p, Vec3 end) {
        var eye=p.getEyePosition();
        BlockGetter view=p.level().hasChunksAt(BlockPos.containing(eye),BlockPos.containing(end))
            ?p.level():new LoadedView(p.level());
        return view.clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.ANY,p));
    }

    static boolean cover(BlockState state) {
        return state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.DEAD_BUSH);
    }

    private static boolean visible(Player p, BlockPos pos, Direction face) {
        // At walking height a ray to the centre would enter the near neighbour in a flat floor.
        var hit=trace(p,Vec3.atCenterOf(pos).relative(face,.499));
        return hit.getType()==HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    static LaserPlot survey(Player p, FieldKit.Extractor tool, LaserWork.Mode mode) {
        if(mode==LaserWork.Mode.POINT || tool.width<3 || (mode==LaserWork.Mode.GRADE && tool.width<5)) return null;
        var level=p.level();
        var hit=trace(p,p.getEyePosition().add(p.getLookAngle().scale(tool.range)));
        var origin=hit.getBlockPos();
        var face=hit.getDirection();
        if(hit.getType()!=HitResult.Type.BLOCK || hit.isInside() || !accessible(level,origin)) return null;
        var center=level.getBlockState(origin);
        if(mode==LaserWork.Mode.GRADE && cover(center)) {
            origin=origin.below();
            if(!accessible(level,origin)) return null;
            center=level.getBlockState(origin);
            face=Direction.UP;
        }
        if(!accepts(tool,mode,center,face)) return null;

        var steps=new ArrayList<Step>();
        int radius=tool.width/2, fills=0;
        var kind=material(tool,center);
        for(int u=-radius;u<=radius;u++) for(int v=-radius;v<=radius;v++) {
            var pos=switch(face.getAxis()) {
                case X -> origin.offset(0,v,u);
                case Y -> origin.offset(u,0,v);
                case Z -> origin.offset(u,v,0);
            };
            if(!accessible(level,pos) || p.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos).relative(face,.499))>tool.range*tool.range) continue;
            if(mode==LaserWork.Mode.GRADE) {
                fills+=grade(p,pos,steps,tool.range);
            } else {
                var state=level.getBlockState(pos);
                if(material(tool,state)!=kind || !safeCut(p,pos,state,false) || !visible(p,pos,face)) continue;
                steps.add(new Step(pos,state,false));
            }
        }
        return new LaserPlot(level.dimension(),origin,face,mode,List.copyOf(steps),fills);
    }

    // Keep the reference layer. Only shave a complete low mound, or build from a solid floor upwards.
    private static int grade(Player p, BlockPos base, List<Step> out, int range) {
        var level=p.level();
        if(!accessible(level,base.above(RELIEF+1)) || !accessible(level,base.below(RELIEF))) return 0;
        var ground=level.getBlockState(base);
        if(solidGround(ground)) {
            int height=0;
            while(height<RELIEF && solidGround(level.getBlockState(base.above(height+1)))) height++;
            // Wild grass counts as a paid cut. Leave crops, flowers and trees rooted.
            if(height<RELIEF && cover(level.getBlockState(base.above(height+1)))) height++;
            if(height==0 || !level.getBlockState(base.above(height+1)).isAir() || !visible(p,base.above(height),Direction.UP)) return 0;
            for(int i=height;i>0;i--) {
                var pos=base.above(i);
                if(p.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))>range*range
                        || !safeCut(p,pos,level.getBlockState(pos),i<height)) return 0;
            }
            for(int i=height;i>0;i--) {
                var pos=base.above(i);
                out.add(new Step(pos,level.getBlockState(pos),false));
            }
        } else if(p.getOffhandItem().is(Items.DIRT) && ground.isAir()
                && level.getBlockState(base.above()).isAir() && level.getBlockState(base.above(2)).isAir() && visible(p,base,Direction.UP)) {
            int depth=1;
            while(depth<RELIEF && level.getBlockState(base.below(depth)).isAir()) depth++;
            var floor=base.below(depth);
            var support=level.getBlockState(floor);
            if(!solidGround(support) || !support.isFaceSturdy(level,floor,Direction.UP)
                    || p.getEyePosition().distanceToSqr(Vec3.atCenterOf(floor.above()))>range*range) return 0;
            for(int i=depth-1;i>=0;i--) if(!level.isUnobstructed(null,
                    Shapes.block().move(base.getX(),base.getY()-i,base.getZ()))) return 0;
            for(int i=depth-1;i>=0;i--) {
                var pos=base.below(i);
                out.add(new Step(pos,level.getBlockState(pos),true));
            }
            return depth;
        }
        return 0;
    }

    private static boolean safeCut(Player p, BlockPos pos, BlockState state, boolean clearingAbove) {
        var level=p.level();
        if(state.getDestroySpeed(level,pos)<0 || new AABB(pos).intersects(p.getBoundingBox().expandTowards(0,-.15,0))) return false;
        if(clearingAbove) return true;
        // Do not remove a foundation under a machine, gravity block or attached decoration.
        var above=pos.above();
        if(!accessible(level,above)) return false;
        var top=level.getBlockState(above);
        return top.isAir() || (top.getFluidState().isEmpty() && !top.hasBlockEntity() && !top.is(INDUSTRIAL)
            && !(top.getBlock() instanceof FallingBlock) && (top.isSolidRender(level,above) || top.is(BlockTags.LEAVES)));
    }
}
